package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.Axis
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.AxisVerdict
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.CellVerdict
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine.RejectionKind
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * P11-F · 调度审计持久化与异常保护——调度器 × **真实** [JsonlDispatchAuditJournal] 的集成测试。
 *
 * [PrivilegeSchedulerTest] 以内存替身验证调度器对「审计出口抛出」的处理；这里把真实 JSONL 日志接到
 * 调度器的三个审计位（执行前耐久门 / 回退审计 / 终态审计）上，用磁盘上的行序验证：
 *  - STARTED 行在进入引擎之前**已经在磁盘上**（执行前审计写入）；
 *  - 日志不可写 → 拒绝执行（引擎零进入；存储恢复后可重试）；
 *  - 回退 / 重试行在备选后端被进入之前**已经在磁盘上**（自动回退前审计写入）；日志中途失效 → 该自动动作不执行；
 *  - UnknownState 结果的字段如实落盘；
 *  - 调用方取消造成的「中断」只留 STARTED 行（无伪造终态），之后的追加仍逐行可解码。
 *
 * 纪律：不为通过测试放宽任何审计失败保护——本文件只验证生产代码的 fail-closed 行为。
 */
class DispatchAuditJournalIntegrationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private companion object {
        const val NOW = 1_767_229_200_000L
        const val OP = "identity-probe"
        const val DAEMON = "nexus-daemon-start"
        val DAEMON_PARAMS = mapOf("apkPath" to "/data/app/x/base.apk", "mainClass" to "com.abyss.tools.nexus.NexusMain", "niceName" to "abyss_nexusd")
    }

    /** 可脚本化事实源（与 PrivilegeSchedulerTest 同口径的最小版）。 */
    private class ScriptedFacts(private val list: List<BackendCandidateState>, private val cells: Map<String, CellVerdict>) : BackendFactsProvider {
        override suspend fun candidates(operationId: String): List<BackendCandidateState> = list
        override suspend fun matrixCells(operationId: String): Map<String, CellVerdict> = cells
        override suspend fun reverify(backendId: String, operationId: String): BackendCandidateState? = list.firstOrNull { it.backendId == backendId }
    }

    /** 可脚本化引擎派发器（记录调用；按脚本返回结论；进入时回调供测试观察磁盘）。 */
    private class ScriptedEngine : EngineDispatcher {
        val calls = mutableListOf<String>()
        var script: (String) -> PrivilegeExecutionEngine.ExecutionResult = {
            PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID)
        }
        var onExecute: (suspend () -> Unit)? = null
        override suspend fun execute(
            backendId: String,
            requirement: OperationRequirement,
            payload: com.abyss.tools.core.privilege.backend.rootsu.OperationPayload?,
            confirmation: PrivilegeExecutionEngine.UserConfirmation,
        ): PrivilegeExecutionEngine.ExecutionResult {
            calls += backendId
            // 与真实引擎一致：阶段 6 先征求用户确认（调度器的截止自此刻起算）
            val op = RootOperation.entries.first { it.operationId == requirement.spec.operationId }
            confirmation.confirm(op, backendId)
            onExecute?.invoke()
            return script(backendId)
        }
    }

    private fun cell(backendId: String, op: String = OP): CellVerdict = CellVerdict(
        operationId = op, backendId = backendId,
        axes = Axis.entries.map { a -> AxisVerdict(a, true, false, "ok") },
        state = CellVerdict.State.EXECUTABLE,
    )

    private fun candidate(
        id: String,
        order: Int,
        track: BackendTrack = BackendTrack.EXISTING_ROOT,
        asserted: PrivilegeElevation = PrivilegeElevation.ROOT_UID,
        authorization: AuthorizationState = AuthorizationState.EXECUTION_TIME_USER_ACTION,
        evidenceOp: String = OP,
    ) = BackendCandidateState(
        id, id, track, true, true, true, authorization, true,
        CapabilityEvidence(evidenceOp, CapabilityEvidence.Source.ASSERTED, NOW, null), asserted, true, BackendStatus.AVAILABLE, false, order,
    )

    private fun singleRoot() = ScriptedFacts(listOf(candidate("root-su", 0)), mapOf("root-su" to cell("root-su")))

    /** 主选 shizuku-shell、备选 root-su（同一操作六轴全过——能力等价）。 */
    private fun shellThenRoot() = ScriptedFacts(
        listOf(
            candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, AuthorizationState.GRANTED),
            candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL),
        ),
        mapOf("root-su" to cell("root-su"), "shizuku-shell" to cell("shizuku-shell")),
    )

    private fun scheduler(facts: ScriptedFacts, engine: ScriptedEngine, journal: JsonlDispatchAuditJournal, policy: DispatchPolicy = DispatchPolicy.DEFAULT) =
        PrivilegeScheduler(OperationCatalog.createDefault(), facts, engine, journal.outcomeSink, journal.fallbackSink, DefaultBackendSelector, policy, { NOW }, journal.durabilityGate)

    private fun request(op: String = OP, id: String = "r1", params: Map<String, String> = emptyMap(), allowAlt: Boolean = false) =
        DispatchRequest(operationId = op, params = params, mode = DispatchMode.Auto, requestId = id, allowAlternativeBackends = allowAlt)

    private val pinned = DispatchRequest(operationId = OP, mode = DispatchMode.Pinned("root-su"), requestId = "p1")

    private val confirm = PrivilegeExecutionEngine.UserConfirmation { _, _ -> true }

    private fun rejected(kind: RejectionKind) = PrivilegeExecutionEngine.ExecutionResult.Rejected(null, kind, kind.name, "px-0000000000000001")

    private fun newJournal(): Pair<File, JsonlDispatchAuditJournal> {
        val f = File(tmp.newFolder(), "privilege-dispatch.jsonl")
        return f to JsonlDispatchAuditJournal(f, { NOW })
    }

    /** 磁盘行序（按行类别；回退行没有 outcomeKind，故不按结果类别映射）。 */
    private fun lineKinds(j: JsonlDispatchAuditJournal) = j.readAll().lines.map { it.kind }

    // ── 执行前审计写入 ─────────────────────────────────────────────────────

    @Test fun `started line is durable on disk before the engine is entered`() = runTest {
        val (_, journal) = newJournal()
        var onDiskAtEntry: JsonlDispatchAuditJournal.Readback? = null
        val engine = ScriptedEngine().apply { onExecute = { onDiskAtEntry = journal.readAll() } }
        val r = scheduler(singleRoot(), engine, journal).dispatch(pinned, confirm)
        assertTrue("$r", r is DispatchResult.Success)
        val atEntry = onDiskAtEntry!!
        assertEquals("进入引擎时 STARTED 行已在磁盘", listOf("Started"), atEntry.lines.map { it.outcomeKind })
        assertEquals(false, atEntry.lines.single().executionRequestSent)
        assertEquals("root-su", atEntry.lines.single().selectedBackendId)
        assertEquals(listOf("started", "outcome"), lineKinds(journal))
        assertTrue("终态审计已落盘", r.trace.auditDurable)
    }

    @Test fun `unwritable journal refuses execution before the engine is entered and recovers after storage returns`() = runTest {
        val blocked = File(tmp.newFolder(), "blocked.jsonl").apply { mkdir() } // 同名目录占位：任何追加都必然失败
        val journal = JsonlDispatchAuditJournal(blocked)
        val engine = ScriptedEngine()
        val s = scheduler(singleRoot(), engine, journal)
        val r = s.dispatch(pinned, confirm)
        assertTrue("$r", r is DispatchResult.AuditUnavailable)
        assertEquals("审计不可写：引擎零进入", 0, engine.calls.size)
        assertFalse(r.trace.executionRequestSent)
        assertEquals(SideEffects.NONE, r.trace.sideEffects)
        assertTrue("存储恢复后可重试", r.trace.retryAllowed)
        assertFalse("终态审计同样没能落盘——如实标注", r.trace.auditDurable)
        // 存储恢复（释放占位）后，同一调度器重试即正常执行并落盘：拒绝是可恢复的，不是终局
        assertTrue(blocked.delete())
        val again = s.dispatch(pinned.copy(requestId = "p2"), confirm)
        assertTrue("$again", again is DispatchResult.Success)
        assertEquals("首次尝试被门拒绝（零进入），只有重试进入引擎", listOf("root-su"), engine.calls)
        assertEquals(listOf("started", "outcome"), lineKinds(journal))
    }

    // ── 自动回退 / 重试前审计写入 ─────────────────────────────────────────────

    @Test fun `fallback line is durable on disk before the alternative backend is entered`() = runTest {
        val (_, journal) = newJournal()
        var onDiskAtAlternative: JsonlDispatchAuditJournal.Readback? = null
        val engine = ScriptedEngine()
        engine.script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) }
        engine.onExecute = { if (engine.calls.size == 2) onDiskAtAlternative = journal.readAll() }
        val r = scheduler(shellThenRoot(), engine, journal).dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.Success)
        assertEquals(listOf("shizuku-shell", "root-su"), engine.calls)
        val atAlternative = onDiskAtAlternative!!
        assertEquals("进入备选之前：首次 STARTED + 回退行 + 备选的 STARTED 均已在磁盘", listOf("started", "fallback", "started"), atAlternative.lines.map { it.kind })
        val fallback = atAlternative.lines[1]
        assertEquals("SwitchBackend", fallback.decision)
        assertEquals("shizuku-shell", fallback.fromBackendId)
        assertEquals("root-su", fallback.toBackendId)
        assertEquals("UNAVAILABLE", fallback.cause)
        assertEquals(1, r.trace.fallbacks.size)
        assertEquals(listOf("started", "fallback", "started", "outcome"), lineKinds(journal))
        assertEquals("终态审计如实记录回退数", 1, journal.readAll().lines.last().fallbackCount)
    }

    @Test fun `retry line is durable on disk before the same backend is entered again`() = runTest {
        val (_, journal) = newJournal()
        var entries = 0
        var onDiskAtRetry: JsonlDispatchAuditJournal.Readback? = null
        val engine = ScriptedEngine().apply {
            onExecute = {
                entries++
                if (entries == 1) delay(5_000) else onDiskAtRetry = journal.readAll() // 首次尝试超出截止 → 自动重试
            }
        }
        val s = scheduler(singleRoot(), engine, journal, DispatchPolicy(executionDeadlineMs = 1_000))
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.Success)
        assertEquals(listOf("root-su", "root-su"), engine.calls)
        val atRetry = onDiskAtRetry!!
        assertEquals("重试之前：STARTED + 回退行 + 重试的 STARTED 均已在磁盘", listOf("started", "fallback", "started"), atRetry.lines.map { it.kind })
        val retry = atRetry.lines[1]
        assertEquals("RetrySameBackend", retry.decision)
        assertEquals("root-su", retry.fromBackendId)
        assertEquals(null, retry.toBackendId)
        assertEquals("TIMEOUT", retry.cause)
        assertEquals(1, r.trace.fallbacks.size)
        assertEquals(listOf("started", "fallback", "started", "outcome"), lineKinds(journal))
    }

    @Test fun `journal failing mid-dispatch blocks the automatic fallback and flags the outcome`() = runTest {
        val (file, journal) = newJournal()
        val engine = ScriptedEngine()
        engine.script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) }
        // STARTED 行已落盘、首次尝试在途时，日志文件被同名目录占位（磁盘故障注入）——此后任何追加都失败
        engine.onExecute = {
            file.delete()
            file.mkdir()
        }
        val r = scheduler(shellThenRoot(), engine, journal).dispatch(request(allowAlt = true), confirm)
        assertTrue("审计不可写：备选后端不得被进入", engine.calls.all { it == "shizuku-shell" })
        assertTrue("$r", r is DispatchResult.FallbackRejected)
        assertEquals(0, r.trace.fallbacks.size)
        assertTrue(r.trace.humanDetail.contains("自动回退被拒绝：审计不可写"))
        assertFalse("终态审计也没能落盘——如实标注", r.trace.auditDurable)
    }

    // ── 诚实结果 / 中断一致性 ─────────────────────────────────────────────

    @Test fun `unknown state outcome is journaled with honest fields`() = runTest {
        val (_, journal) = newJournal()
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.OPERATION_EXECUTION_FAILED) } }
        val facts = ScriptedFacts(listOf(candidate("root-su", 0, evidenceOp = DAEMON)), mapOf("root-su" to cell("root-su", DAEMON)))
        val r = scheduler(facts, engine, journal).dispatch(request(op = DAEMON, params = DAEMON_PARAMS), confirm)
        assertTrue("$r", r is DispatchResult.ExecutionStateUnknown)
        val lines = journal.readAll().lines
        assertEquals(listOf("Started", "ExecutionStateUnknown"), lines.map { it.outcomeKind })
        val outcome = lines.last()
        assertEquals(true, outcome.executionRequestSent)
        assertEquals("UNKNOWN", outcome.sideEffects)
        assertEquals("UNKNOWN_STATE", outcome.failureKind)
        assertEquals(DispatchPhase.EXECUTING.name, outcome.phase)
    }

    @Test fun `cancellation mid-execution leaves only a started line and keeps later appends decodable`() = runBlocking {
        val (file, journal) = newJournal()
        val entered = CompletableDeferred<Unit>()
        val engine = ScriptedEngine().apply { onExecute = { entered.complete(Unit); awaitCancellation() } }
        val s = scheduler(singleRoot(), engine, journal)
        val job = launch(Dispatchers.Default) { s.dispatch(pinned, confirm) }
        entered.await()
        job.cancelAndJoin()
        val afterCancel = journal.readAll()
        assertEquals("取消不是调度结论——只留执行前的 STARTED 行，无伪造终态", listOf("Started"), afterCancel.lines.map { it.outcomeKind })
        assertEquals(0, afterCancel.badLines)
        assertFalse("文件保持逐行完整（没有残行）", afterCancel.tornTail)
        // 之后的派发照常追加、逐行可解码（在途互斥已随取消释放）
        engine.onExecute = null
        val again = s.dispatch(pinned.copy(requestId = "p2"), confirm)
        assertTrue("$again", again is DispatchResult.Success)
        assertEquals(listOf("started", "started", "outcome"), lineKinds(journal))
        assertFalse(journal.readAll().tornTail)
        assertEquals(3, file.readLines().size)
    }
}
