package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.AdaptationRecordQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.compat.signed.SignedProfileStore
import com.abyss.tools.core.device.compat.signed.SignedCompatProfileVerifier
import com.abyss.tools.core.device.compat.signed.CompatTrustRoot
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendRegistry
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.Axis
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.AxisVerdict
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.CellVerdict
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine.RejectionKind
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * P11-D · 统一权限调度器测试（授权书第九步「调度器测试 / 回退测试 / 安全测试」逐项）。
 * 引擎以脚本化 [EngineDispatcher] 替身接入——调度器的全部判定面（解析 / 选择 / 复核 /
 * 回退 / 结果映射 / 审计 / 去重）均在此验证；真实引擎闭环由既有引擎测试与 CI 模拟器覆盖。
 */
class PrivilegeSchedulerTest {

    private companion object {
        const val NOW = 1_767_229_200_000L
        const val OP = "identity-probe"
        const val DAEMON = "nexus-daemon-start"
    }

    /** 可脚本化事实源。 */
    private class ScriptedFacts(var list: List<BackendCandidateState>, var cells: Map<String, CellVerdict>) : BackendFactsProvider {
        var reverifyOverride: Map<String, BackendCandidateState?> = emptyMap()
        /** 异常注入（事实源自身抛错）。 */
        var matrixCellsThrow: RuntimeException? = null
        var reverifyCalls = 0
        override suspend fun candidates(operationId: String): List<BackendCandidateState> = list
        override suspend fun matrixCells(operationId: String): Map<String, CellVerdict> = matrixCellsThrow?.let { throw it } ?: cells
        var reverifyOps = mutableListOf<String>()
        override suspend fun reverify(backendId: String, operationId: String): BackendCandidateState? {
            reverifyCalls++
            reverifyOps += operationId
            return if (reverifyOverride.containsKey(backendId)) reverifyOverride[backendId] else list.firstOrNull { it.backendId == backendId }
        }
    }

    /** 可脚本化引擎派发器（记录调用；按脚本返回结论）。 */
    private class ScriptedEngine : EngineDispatcher {
        val calls = mutableListOf<String>()
        var script: (String) -> PrivilegeExecutionEngine.ExecutionResult = { PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) }
        var onExecute: (suspend () -> Unit)? = null
        override suspend fun execute(backendId: String, requirement: OperationRequirement, payload: com.abyss.tools.core.privilege.backend.rootsu.OperationPayload?, confirmation: PrivilegeExecutionEngine.UserConfirmation): PrivilegeExecutionEngine.ExecutionResult {
            calls += backendId
            // 与真实引擎一致：阶段 6 先征求用户确认（调度器的截止自此刻起算）
            val op = com.abyss.tools.core.privilege.backend.rootsu.RootOperation.entries.first { it.operationId == requirement.spec.operationId }
            confirmation.confirm(op, backendId)
            onExecute?.invoke()
            return script(backendId)
        }
    }

    private class RecordingAudit : DispatchAuditSink {
        val records = mutableListOf<DispatchAuditRecord>()
        override fun record(record: DispatchAuditRecord) { records += record }
    }

    private class RecordingFallbackAudit : FallbackAuditSink {
        val records = mutableListOf<FallbackRecord>()
        override fun record(record: FallbackRecord, dispatchId: String, operationId: String) { records += record }
    }

    private fun executableCell(backendId: String, archiveReason: String? = null, op: String = OP) = CellVerdict(
        operationId = op, backendId = backendId,
        axes = Axis.entries.map { a ->
            if (a == Axis.ARCHIVE && archiveReason != null) AxisVerdict(a, false, false, archiveReason) else AxisVerdict(a, true, false, "ok")
        },
        state = if (archiveReason == null) CellVerdict.State.EXECUTABLE else CellVerdict.State.NOT_EXECUTABLE,
    )

    private fun candidate(
        id: String = "root-su",
        order: Int = 0,
        track: BackendTrack = BackendTrack.EXISTING_ROOT,
        asserted: PrivilegeElevation = PrivilegeElevation.ROOT_UID,
        registered: Boolean = true,
        initialized: Boolean = true,
        connected: Boolean = true,
        authorization: AuthorizationState = AuthorizationState.EXECUTION_TIME_USER_ACTION,
        supports: Boolean = true,
        evidenceOp: String = OP,
        evidence: CapabilityEvidence? = null,
        compatDeterminable: Boolean = true,
        status: BackendStatus = BackendStatus.AVAILABLE,
        inFlight: Boolean = false,
    ) = BackendCandidateState(id, id, track, registered, initialized, connected, authorization, supports, evidence ?: CapabilityEvidence(evidenceOp, CapabilityEvidence.Source.ASSERTED, NOW, null), asserted, compatDeterminable, status, inFlight, order)

    private fun rejected(kind: RejectionKind, detail: String = kind.name) =
        PrivilegeExecutionEngine.ExecutionResult.Rejected(null, kind, detail, "px-0000000000000001")

    private fun harness(
        facts: ScriptedFacts,
        engine: ScriptedEngine = ScriptedEngine(),
        policy: DispatchPolicy = DispatchPolicy.DEFAULT,
        clock: () -> Long = { NOW },
    ): Triple<PrivilegeScheduler, RecordingAudit, RecordingFallbackAudit> {
        val audit = RecordingAudit()
        val fallbackAudit = RecordingFallbackAudit()
        val scheduler = PrivilegeScheduler(OperationCatalog.createDefault(), facts, engine, audit, fallbackAudit, DefaultBackendSelector, policy, clock)
        return Triple(scheduler, audit, fallbackAudit)
    }

    private fun request(mode: DispatchMode = DispatchMode.Auto, op: String = OP, allowAlt: Boolean = false, id: String = "r1", params: Map<String, String> = emptyMap()) =
        DispatchRequest(operationId = op, params = params, mode = mode, requestId = id, allowAlternativeBackends = allowAlt)

    private val confirm = PrivilegeExecutionEngine.UserConfirmation { _, _ -> true }

    // ── 调度器测试 ────────────────────────────────────────────────────────

    @Test fun singleCandidateExecutesOnceAndAudits() = runTest {
        val facts = ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su")))
        val engine = ScriptedEngine()
        val (s, audit, _) = harness(facts, engine)
        val r = s.dispatch(request(), confirm)
        assertTrue(r is DispatchResult.Success)
        assertEquals(listOf("root-su"), engine.calls)
        assertEquals("root-su", r.trace.selectedBackendId)
        assertTrue(r.trace.executionRequestSent)
        assertEquals(SideEffects.NONE, r.trace.sideEffects)
        assertEquals(1, audit.records.size)
        assertEquals("px-0123456789abcdef", audit.records.single().engineSessionId)
    }

    @Test fun multipleCandidatesPickLowestSufficientAndExecuteOnce() = runTest {
        val facts = ScriptedFacts(
            listOf(candidate("root-su", 0), candidate("shizuku-shell", 1, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)),
            mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")),
        )
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        s.dispatch(request(), confirm)
        assertEquals("只执行首选一次（不因多候选重复执行）", listOf("shizuku-shell"), engine.calls)
    }

    @Test fun noCandidateIsNotSupported() = runTest {
        val (s, _, _) = harness(ScriptedFacts(emptyList(), emptyMap()))
        val r = s.dispatch(request(), confirm)
        assertTrue(r is DispatchResult.NotSupported)
        // F-POST-02：无候选后端（注册表空）→ 结构化失败类型 NOT_SUPPORTED（不猜测成成功类值）
        assertEquals(FallbackDecisionTable.FailureClass.NOT_SUPPORTED, r.trace.failureKind)
    }

    @Test fun capabilityInsufficientBackendIsRejectedWithoutExecution() = runTest {
        val facts = ScriptedFacts(listOf(candidate(supports = false)), mapOf("root-su" to executableCell("root-su")))
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(), confirm)
        assertTrue(r is DispatchResult.CapabilityInsufficient)
        assertEquals(0, engine.calls.size)
        // F-POST-02：能力轴淘汰 → NOT_SUPPORTED（与执行前复核同轴同类）
        assertEquals(FallbackDecisionTable.FailureClass.NOT_SUPPORTED, r.trace.failureKind)
    }

    @Test fun unauthorizedBackendIsRejectedWithoutExecution() = runTest {
        val facts = ScriptedFacts(listOf(candidate(authorization = AuthorizationState.NOT_GRANTED)), mapOf("root-su" to executableCell("root-su")))
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(), confirm)
        assertTrue(r is DispatchResult.NotAuthorized)
        assertEquals(0, engine.calls.size)
        // F-POST-02：未授权淘汰 → NOT_AUTHORIZED
        assertEquals(FallbackDecisionTable.FailureClass.NOT_AUTHORIZED, r.trace.failureKind)
    }

    @Test fun uninitializedAndDisconnectedBackendsAreReported() = runTest {
        val (s1, _, _) = harness(ScriptedFacts(listOf(candidate(initialized = false)), mapOf("root-su" to executableCell("root-su"))))
        val r1 = s1.dispatch(request(), confirm)
        assertTrue(r1 is DispatchResult.BackendNotInitialized)
        // F-POST-02：未初始化淘汰 → UNAVAILABLE（else 轴与复核路径同源）
        assertEquals(FallbackDecisionTable.FailureClass.UNAVAILABLE, r1.trace.failureKind)
        val (s2, _, _) = harness(ScriptedFacts(listOf(candidate(connected = false)), mapOf("root-su" to executableCell("root-su"))))
        val r2 = s2.dispatch(request(id = "r2"), confirm)
        assertTrue(r2 is DispatchResult.ChannelDisconnected)
        assertEquals(FallbackDecisionTable.FailureClass.UNAVAILABLE, r2.trace.failureKind)
    }

    @Test fun userPinnedBackendIsUsedAlone() = runTest {
        val facts = ScriptedFacts(
            listOf(candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED), candidate("root-su", 1)),
            mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")),
        )
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        s.dispatch(request(DispatchMode.Pinned("root-su")), confirm)
        assertEquals(listOf("root-su"), engine.calls)
    }

    @Test fun pinnedModeUnavailableNeverSwitches() = runTest {
        val facts = ScriptedFacts(
            listOf(candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED), candidate("root-su", 1, connected = false)),
            mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")),
        )
        val engine = ScriptedEngine()
        val (s, _, fb) = harness(facts, engine)
        val r = s.dispatch(request(DispatchMode.Pinned("root-su")), confirm)
        assertTrue(r is DispatchResult.ChannelDisconnected)
        assertEquals("钉选不可用：零执行、零回退审计", 0, engine.calls.size)
        assertEquals(0, fb.records.size)
        // F-POST-02（OPEN-7 落地）：PinnedUnavailable 早退携带结构化失败类型（通道断开 → UNAVAILABLE）
        assertEquals(FallbackDecisionTable.FailureClass.UNAVAILABLE, r.trace.failureKind)
    }

    @Test fun unsupportedOperationAndInvalidParamsAreRejected() = runTest {
        val (s, audit, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))))
        val unknown = s.dispatch(request(op = "appops-set"), confirm)
        assertTrue(unknown is DispatchResult.NotSupported)
        // F-POST-02：目录外操作 → NOT_SUPPORTED；审计行同样携带（此前该类早退不带 failureKind）
        assertEquals(FallbackDecisionTable.FailureClass.NOT_SUPPORTED, unknown.trace.failureKind)
        assertEquals(FallbackDecisionTable.FailureClass.NOT_SUPPORTED, audit.records.last().failureKind)
        val invalid = s.dispatch(request(op = "nexus-daemon-start", id = "r2", params = mapOf("apkPath" to "/x/../y")), confirm)
        assertTrue(invalid is DispatchResult.NotSupported)
        // F-POST-02：参数不过 schema → PAYLOAD_INVALID（与引擎载荷校验同口径，不伪装成功类值）
        assertEquals(FallbackDecisionTable.FailureClass.PAYLOAD_INVALID, invalid.trace.failureKind)
        assertEquals(FallbackDecisionTable.FailureClass.PAYLOAD_INVALID, audit.records.last().failureKind)
    }

    @Test fun pinnedModeWithAlternativesIsRejectedWithStableFailureClass() = runTest {
        // F-POST-02：钉选 + 允许备选是矛盾请求（回退只在 Auto 模式）→ FallbackRejected + NOT_SUPPORTED（该组合不被支持）
        val facts = ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su")))
        val (s, audit, _) = harness(facts, ScriptedEngine())
        val r = s.dispatch(request(DispatchMode.Pinned("root-su"), allowAlt = true, id = "rx"), confirm)
        assertTrue(r is DispatchResult.FallbackRejected)
        assertEquals(FallbackDecisionTable.FailureClass.NOT_SUPPORTED, r.trace.failureKind)
        assertEquals(FallbackDecisionTable.FailureClass.NOT_SUPPORTED, audit.records.single().failureKind)
    }

    @Test fun archiveGateFailureIsEligibilityInsufficient() = runTest {
        // 无档案设备：档案轴 NO_PROFILE → 资格不足（EXEMPT 已废止——只读诊断同受资格门）
        val facts = ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su", "无该后端作用域档案（NO_PROFILE——fail-closed）")))
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(), confirm)
        assertTrue(r is DispatchResult.EligibilityInsufficient)
        assertEquals(0, engine.calls.size)
        // F-POST-02：档案轴淘汰 → DEVICE_INCOMPATIBLE（Infeasible 早退与复核路径同轴同类）
        assertEquals(FallbackDecisionTable.FailureClass.DEVICE_INCOMPATIBLE, r.trace.failureKind)
    }

    // ── 执行前复核（授权撤销 / 通道死亡与执行并发） ─────────────────────

    @Test fun authorizationRevokedBeforeExecutionIsNotExecuted() = runTest {
        val facts = ScriptedFacts(listOf(candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)), mapOf("shizuku-shell" to executableCell("shizuku-shell")))
        facts.reverifyOverride = mapOf("shizuku-shell" to candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.NOT_GRANTED))
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(DispatchMode.Pinned("shizuku-shell")), confirm)
        assertTrue(r is DispatchResult.NotAuthorized)
        assertEquals(0, engine.calls.size)
    }

    @Test fun channelDiedBeforeExecutionIsReportedAndFallbackApplies() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        facts.reverifyOverride = mapOf("shizuku-shell" to shell.copy(channelConnected = false))
        val engine = ScriptedEngine()
        val (s, _, fb) = harness(facts, engine)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue(r is DispatchResult.Success)
        assertEquals(listOf("root-su"), engine.calls) // 跳过断开的 shell，在 root 执行
        assertEquals(1, fb.records.size)
        assertEquals("shizuku-shell", fb.records.single().fromBackendId)
        assertEquals("root-su", fb.records.single().toBackendId)
    }

    // ── 回退测试 ──────────────────────────────────────────────────────────

    @Test fun readOnlyUnavailableSwitchesToEquivalentAlternativeWhenUserAllows() = runTest {
        // 等价备选 = 断言等级相同（权限不更高）；排序按轨道权重 shell 先
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val (s, _, fb) = harness(facts, engine)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue(r is DispatchResult.Success)
        assertEquals(listOf("shizuku-shell", "root-su"), engine.calls)
        assertEquals(1, fb.records.size)
        assertEquals(1, r.trace.fallbacks.size)
    }

    @Test fun fallbackWithoutUserConsentIsRejectedNotSilentlySwitched() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(allowAlt = false), confirm)
        assertTrue("不得静默切到 root：$r", r is DispatchResult.FallbackRejected)
        assertEquals(listOf("shizuku-shell"), engine.calls)
    }

    @Test fun higherPrivilegeAlternativeNeverAutoSelected() = runTest {
        // 首选 root（rank 3）失败；备选 shell（rank 1）权限更低可换；反向：若首选 shell 失败而
        // 备选为更高权限的 root，且二者 fit 相同（同一 minElevation）时仍只能按排序——
        // 这里构造 shell 首选、root 备选：identity-probe minElevation=NORMAL_APP，
        // root 的 fit(3) > shell 的 fit(1) → 排序 shell 先；shell 失败后备选 root 权限更高 → 拒绝
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val (s, _, _) = harness(facts, engine)
        // 注意：表格以 elevationFit 比较——shell fit=1，root fit=3 → 备选 root 更高 → FallbackRejected
        val r = s.dispatch(request(allowAlt = true), confirm)
        // shell 的 fit=1 < root 的 fit=3：备选 root 视为「权限更高」→ 回退被拒绝
        assertTrue("备选权限更高须拒绝回退：$r", r is DispatchResult.FallbackRejected)
        assertEquals(listOf("shizuku-shell"), engine.calls)
    }

    @Test fun sentOutcomeUnknownOnNonIdempotentIsTerminalWithoutRetry() = runTest {
        val (s, _, fb) = harness(ScriptedFacts(listOf(candidate(evidenceOp = DAEMON)), mapOf("root-su" to executableCell("root-su", op = DAEMON))), ScriptedEngine().apply { script = { rejected(RejectionKind.OPERATION_EXECUTION_FAILED, "启动命令提交失败") } })
        val r = s.dispatch(request(op = "nexus-daemon-start", params = mapOf("apkPath" to "/data/app/x/base.apk", "mainClass" to "com.abyss.tools.nexus.NexusMain", "niceName" to "abyss_nexusd")), confirm)
        assertTrue(r is DispatchResult.ExecutionStateUnknown)
        assertEquals(SideEffects.UNKNOWN, r.trace.sideEffects)
        assertFalse(r.trace.retryAllowed)
        assertEquals(0, fb.records.size)
    }

    @Test fun userDeniedIsTerminalWithoutRetry() = runTest {
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.USER_DENIED) } }
        val (s, _, fb) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue(r is DispatchResult.UserDenied)
        assertEquals(1, engine.calls.size)
        assertEquals(0, fb.records.size)
    }

    @Test fun readOnlyExecutionFailedIsNotAutoRetried() = runTest {
        var n = 0
        val engine = ScriptedEngine().apply { script = { n++; rejected(RejectionKind.OPERATION_EXECUTION_FAILED) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue(r is DispatchResult.ExecutionFailed)
        assertEquals("执行失败不自动重试", 1, engine.calls.size)
    }

    @Test fun channelDiedAfterFallbackIsRechecked() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val (s, _, _) = harness(facts, engine)
        assertTrue(s.dispatch(request(allowAlt = true), confirm) is DispatchResult.Success)
        // 第二次：root 在复核时通道死亡 → 不得执行
        facts.reverifyOverride = mapOf("root-su" to root.copy(channelConnected = false))
        engine.calls.clear()
        val r = s.dispatch(request(allowAlt = true, id = "r2"), confirm)
        assertTrue("$r", r is DispatchResult.ChannelDisconnected)
        assertFalse("root 死亡后不得执行", engine.calls.contains("root-su"))
        assertEquals("复核按本次操作取事实（两轮各两次）", List(4) { "identity-probe" }, facts.reverifyOps)
    }

    // ── 并发 / 重复请求 ───────────────────────────────────────────────────

    @Test fun duplicateRequestIdReturnsCachedResultWithoutReexecution() = runTest {
        val engine = ScriptedEngine()
        val (s, audit, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val first = s.dispatch(request(id = "same"), confirm)
        val second = s.dispatch(request(id = "same"), confirm)
        assertTrue(second === first)
        assertEquals(1, engine.calls.size)
        assertEquals(1, audit.records.size)
    }

    @Test fun concurrentSameOperationIsRejectedAsBusy() = runTest {
        val gate = CompletableDeferred<Unit>()
        val engine = ScriptedEngine().apply { onExecute = { gate.await() } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val first = async { s.dispatch(request(id = "a"), confirm) }
        // 让首个请求进入执行（在途）
        val second = async { s.dispatch(request(id = "b"), confirm) }
        // 等待 second 完成（应为 Busy），再放行 first
        val r2 = second.await()
        gate.complete(Unit)
        val r1 = first.await()
        assertTrue("并发同操作第二次应 Busy：$r2", r2 is DispatchResult.Busy)
        // F-POST-02：重复请求拒绝（互斥早退）→ BUSY（此前该早退不带 failureKind）
        assertEquals(FallbackDecisionTable.FailureClass.BUSY, r2.trace.failureKind)
        assertTrue(r1 is DispatchResult.Success)
        assertEquals("一次请求不会因多候选而重复执行", 1, engine.calls.size)
    }

    @Test fun deadlineExceededYieldsUnknownStateForSideEffectingOp() = runTest {
        val fastPolicy = DispatchPolicy(executionDeadlineMs = 50)
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(500) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate(evidenceOp = DAEMON)), mapOf("root-su" to executableCell("root-su", op = DAEMON))), engine, fastPolicy)
        val r = s.dispatch(request(op = "nexus-daemon-start", params = mapOf("apkPath" to "/data/app/x/base.apk", "mainClass" to "com.abyss.tools.nexus.NexusMain", "niceName" to "abyss_nexusd")), confirm)
        assertTrue("$r", r is DispatchResult.ExecutionStateUnknown)
        assertEquals(SideEffects.UNKNOWN, r.trace.sideEffects)
        assertTrue(r.trace.executionRequestSent)
        assertFalse(r.trace.retryAllowed)
        assertEquals(FallbackDecisionTable.FailureClass.TIMEOUT, r.trace.failureKind)
    }

    // ── 安全：签名档案不能代替用户确认；设备档案不能代替授权 ─────────────

    @Test fun engineUserDenialIsTerminalEvenWhenEligible() = runTest {
        // 六轴全过也不代替用户确认——用户拒绝由引擎阶段 6 承担，调度器不代答
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.USER_DENIED) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        assertTrue(s.dispatch(request(), confirm) is DispatchResult.UserDenied)
    }

    @Test fun deviceCompatProfileNeverSubstitutesAuthorization() = runTest {
        // 六轴全过（含档案轴通过）但后端未授权 → 仍不执行
        val facts = ScriptedFacts(listOf(candidate(authorization = AuthorizationState.NOT_GRANTED)), mapOf("root-su" to executableCell("root-su")))
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(), confirm)
        assertTrue(r is DispatchResult.NotAuthorized)
        assertEquals(0, engine.calls.size)
    }

    // ── 集成：签名档案 → 组合层 → 矩阵档案轴 → 调度（数据路径打通 L1） ────

    @Test fun signedProfileDataPathUnlocksEligibilityWhileEngineStillGates() = runTest {
        val key = TestMinisignSigner.generate("abyss scheduler test key (TEST ONLY)")
        val keyIdHex = java.util.Base64.getDecoder().decode(key.publicKeyText.lines().last { it.isNotBlank() }).sliceArray(2 until 10).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val trust = CompatTrustRoot.of(listOf(key.publicKeyText), setOf("abyss-test-issuer"))
        val verifier = SignedCompatProfileVerifier(trust)
        val store = SignedProfileStore()
        val profile = com.abyss.tools.core.device.compat.signed.SignedCompatProfile(
            schema = com.abyss.tools.core.device.compat.signed.SignedCompatProfile.SCHEMA_ID,
            profileId = "root-su-google-redfin", revision = 1, issuer = "abyss-test-issuer", issuedAt = "2026-12-01",
            expiresAt = "2027-12-31", adapterId = "root-su", operationScope = listOf("identity-probe"),
            deviceScope = com.abyss.tools.core.device.compat.signed.SignedCompatProfile.DeviceScope(manufacturer = "Google", model = "redfin", apiLevelMin = 30, apiLevelMax = 36),
            verdict = "VERIFIED", evidence = com.abyss.tools.core.device.compat.signed.SignedCompatProfile.Evidence("测试夹具", "HIGH", "2026-11-20"), keyId = keyIdHex,
        )
        val bytes = kotlinx.serialization.json.Json.encodeToString(com.abyss.tools.core.device.compat.signed.SignedCompatProfile.serializer(), profile).toByteArray()
        val accepted = verifier.verify(bytes, TestMinisignSigner.sign(key, bytes), java.time.LocalDate.of(2027, 1, 1), store.index)
        assertTrue(accepted is com.abyss.tools.core.device.compat.signed.SignedProfileVerification.Accepted)
        store.record(accepted)

        val device = DeviceProfile(
            manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin", brand = "google",
            socManufacturer = null, socModel = null, abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
            fingerprint = "google/redfin/redfin:13/T:user/release-keys", kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
            securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING, bootloaderLocked = null, probedAtEpochMs = NOW, fieldNotes = emptyMap(),
        )
        val records = store.compatProfilesFor("identity-probe")
        val verdicts = CompatComposer.compose(device, records, DataSource.RemoteCurrent(1), AdapterRegistryQuery { it == "root-su" }, AdaptationRecordQuery { _, _ -> false }) { NOW }
        val backend = object : PrivilegeBackend {
            override fun metadata() = BackendMetadata("root-su", "1.0.0", BackendTrack.EXISTING_ROOT, "root", listOf("su"), "d", "s", listOf("无"), "低", CompatibilityStatus.THEORETICAL, null, "x")
            override fun checkCompatibility(profile: DeviceProfile, verdict: com.abyss.tools.core.device.compat.CompatVerdict) = true
            override fun requiredCapabilities() = emptySet<com.abyss.tools.core.privilege.NexusCapability>()
            override fun status() = BackendStatus.AVAILABLE
            override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
            override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.ROOT_UID)
            override suspend fun revokeAuthorization() = Result.success(Unit)
            override suspend fun closeSession() = Result.success(Unit)
        }
        val op = OperationCatalog.createDefault().require("identity-probe")
        val input = BackendCapabilityMatrix.MatrixInput(PrivilegeElevation.ROOT_UID, emptySet(), setOf("identity-probe"), false, false, device, verdicts, records, AdapterRegistryQuery { true })
        val cell = BackendCapabilityMatrix.evaluate(backend, op, input)
        assertEquals("有签名档案：六轴全过", CellVerdict.State.EXECUTABLE, cell.state)
        // 无档案（其它操作作用域）→ NO_PROFILE → 资格门拒绝
        val none = BackendCapabilityMatrix.evaluate(backend, op, input.copy(compatVerdicts = emptyList(), compatRecords = emptyList()))
        assertEquals(CellVerdict.State.NOT_EXECUTABLE, none.state)
        // 调度器消费：有证据 → 执行一次；引擎仍是唯一执行入口
        val engine = ScriptedEngine()
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to cell)), engine)
        assertTrue(s.dispatch(request(), confirm) is DispatchResult.Success)
        assertEquals(1, engine.calls.size)
        // 同一份签名档案证据 + 用户拒绝 → 仍不执行：证据只打开资格门，不代替确认
        val denying = ScriptedEngine().apply { script = { rejected(RejectionKind.USER_DENIED) } }
        val (s2, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to cell)), denying)
        val r2 = s2.dispatch(request(id = "deny"), confirm)
        assertTrue("$r2", r2 is DispatchResult.UserDenied)
        assertEquals("引擎被征询（确认由引擎发起）但未执行载荷", 1, denying.calls.size)
    }


    @Test fun authorizationRevokedAfterFallbackIsRechecked() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val (s, _, _) = harness(facts, engine)
        assertTrue(s.dispatch(request(allowAlt = true), confirm) is DispatchResult.Success)
        // 第二次：root 在复核时授权已撤销 → 不执行；授权问题永不自动回退
        facts.reverifyOverride = mapOf("root-su" to root.copy(authorization = AuthorizationState.NOT_GRANTED))
        engine.calls.clear()
        val r = s.dispatch(request(allowAlt = true, id = "r2"), confirm)
        assertTrue("$r", r is DispatchResult.NotAuthorized)
        assertEquals(listOf("shizuku-shell"), engine.calls)
    }

    @Test fun reverifyRechecksCapabilityAndEvidence() = runTest {
        // 复核与选择同口径：后端已不再支持 / 证据仅为声明 → 不执行
        for (bad in listOf(candidate(supports = false), candidate(evidence = CapabilityEvidence(OP, CapabilityEvidence.Source.DECLARED, NOW, null)))) {
            val facts = ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su")))
            facts.reverifyOverride = mapOf("root-su" to bad)
            val engine = ScriptedEngine()
            val (s, _, _) = harness(facts, engine)
            val r = s.dispatch(request(), confirm)
            assertTrue("$bad → $r", r is DispatchResult.CapabilityInsufficient)
            assertEquals(0, engine.calls.size)
        }
    }

    @Test fun reverifyNullBackendIsNotExecuted() = runTest {
        val facts = ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su")))
        facts.reverifyOverride = mapOf("root-su" to null)
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine)
        val r = s.dispatch(request(mode = DispatchMode.Pinned("root-su")), confirm)
        assertTrue("$r", r is DispatchResult.BackendNotInitialized)
        assertEquals(0, engine.calls.size)
    }

    @Test fun fallbackCountOnlyCountsActualRetriesAndSwitches() = runTest {
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.USER_DENIED) } }
        val (s, audit, fb) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue(r is DispatchResult.UserDenied)
        assertEquals(0, r.trace.fallbacks.size)
        assertEquals(0, fb.records.size)
        assertEquals(0, audit.records.single().fallbackCount)
    }

    @Test fun decisionTableRetryHintIsWrittenBackToTrace() = runTest {
        // 决策表 NoFallback(retryAllowed = true) 须体现在轨迹里——选一个自然结果 retryAllowed=false 的类别
        // （BACKEND_NOT_REGISTERED → BackendNotInitialized(retryAllowed=false)；表：无其它可用后端，用户可重试）
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.BACKEND_NOT_REGISTERED) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val r = s.dispatch(request(allowAlt = true), confirm) // 用户允许备选但无备选 → 表：无其它可用后端，可重试
        assertTrue("$r", r is DispatchResult.BackendNotInitialized)
        assertTrue("决策表的可重试提示须回写", r.trace.retryAllowed)
    }

    @Test fun decisionTableManualVerificationHintIsWrittenBack() = runTest {
        // 非幂等写 · 已返回失败 · 执行失败 → 表：须手动核验（自然结果的人话不含该提示）
        val daemonParams = mapOf("apkPath" to "/data/app/x/base.apk", "mainClass" to "com.abyss.tools.nexus.NexusMain", "niceName" to "abyss_nexusd")
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.POST_CONDITION_FAILED) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate(evidenceOp = DAEMON)), mapOf("root-su" to executableCell("root-su", op = DAEMON))), engine)
        val r = s.dispatch(request(mode = DispatchMode.Pinned("root-su"), op = DAEMON, params = daemonParams), confirm)
        assertTrue("$r", r is DispatchResult.ExecutionFailed)
        assertTrue(r.trace.humanDetail.contains("手动核验"))
    }

    @Test fun pinnedResultCarriesFailureKindAndEndStamp() = runTest {
        // 钉选模式不经回退咨询，失败类型仍须进轨迹（否则生产路径审计恒缺）；结束时间以审计时刻为准
        var now = NOW
        val gate = CompletableDeferred<Unit>()
        val engine = ScriptedEngine().apply { onExecute = { gate.await() }; script = { rejected(RejectionKind.USER_DENIED) } }
        val (s, audit, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine) { now }
        val job = async { s.dispatch(request(mode = DispatchMode.Pinned("root-su")), confirm) }
        runCurrent()
        now += 7_000L // 引擎执行期间时钟前进
        gate.complete(Unit)
        val r = job.await()
        assertTrue("$r", r is DispatchResult.UserDenied)
        assertEquals(FallbackDecisionTable.FailureClass.USER_DENIED, r.trace.failureKind)
        assertTrue(r.trace.endedAtEpochMs >= r.trace.startedAtEpochMs)
        assertEquals(7_000L, audit.records.single().durationMs)
    }

    @Test fun retryWaitsForSecondConfirmationWithoutDeadline() = runTest {
        // 只读超时 → 同后端重试 → 引擎再次征询确认：第二轮确认等待同样不计截止
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val answer = CompletableDeferred<Boolean>()
        var prompts = 0
        val slowSecondConfirm = PrivilegeExecutionEngine.UserConfirmation { _, _ -> prompts++; if (prompts >= 2) answer.await() else true }
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(5_000) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, fast)
        val pending = async { s.dispatch(request(), slowSecondConfirm) }
        advanceTimeBy(60_000) // 首轮超时 + 重试预算 → 进入第二轮确认等待
        runCurrent()
        assertEquals("已进入第二轮确认", 2, prompts)
        assertFalse("第二轮确认等待期间不得被判超时", pending.isCompleted)
        answer.complete(true)
        val r = pending.await()
        assertTrue("$r", r is DispatchResult.TimedOut)
    }

    @Test fun readOnlyTimeoutRetriesSameBackendOnceThenReportsTimedOut() = runTest {
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(5_000) } }
        val (s, _, fb) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, fast)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.TimedOut)
        assertEquals("只读：同后端重试 1 次后如实上报", listOf("root-su", "root-su"), engine.calls)
        assertEquals(1, fb.records.size)
        assertEquals("RetrySameBackend", fb.records.single().decision)
        assertTrue(r.trace.retryAllowed)
        assertTrue(r.trace.executionRequestSent)
    }

    @Test fun retryBudgetResetsPerBackend() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(5_000) } }
        val (s, _, fb) = harness(ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell"))), engine, fast)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.TimedOut)
        // shell：重试 1 次 → 换 root（预算重置）：重试 1 次 → 候选耗尽
        assertEquals(listOf("shizuku-shell", "shizuku-shell", "root-su", "root-su"), engine.calls)
        assertEquals(3, fb.records.size)
        assertEquals("RetrySameBackend", fb.records[0].decision)
        assertEquals("SwitchBackend", fb.records[1].decision)
        assertEquals("RetrySameBackend", fb.records[2].decision)
        assertEquals("root-su", r.trace.selectedBackendId) // 轨迹的选中后端 = 实际尝试者
        assertEquals(3, r.trace.fallbacks.size)
    }

    @Test fun pinnedEngineUnavailableNeverSwitchesEvenWithAlternativePresent() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.BACKEND_UNAVAILABLE) } }
        val (s, _, fb) = harness(ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell"))), engine)
        val r = s.dispatch(request(mode = DispatchMode.Pinned("shizuku-shell")), confirm)
        assertTrue("$r", r is DispatchResult.ChannelDisconnected)
        assertEquals("钉选：引擎不可用也不换后端", listOf("shizuku-shell"), engine.calls)
        assertEquals(0, fb.records.size)
        assertEquals(0, r.trace.fallbacks.size)
    }

    @Test fun everyRejectionKindMapsToItsResult() = runTest {
        val expected = mapOf(
            RejectionKind.PREFLIGHT_REJECTED to DispatchResult.EligibilityInsufficient::class,
            RejectionKind.USER_DENIED to DispatchResult.UserDenied::class,
            RejectionKind.AUTHORIZATION_FAILED to DispatchResult.NotAuthorized::class,
            RejectionKind.IDENTITY_FAILED to DispatchResult.CapabilityInsufficient::class,
            RejectionKind.POST_CONDITION_FAILED to DispatchResult.ExecutionFailed::class,
            RejectionKind.OPERATION_PAYLOAD_INVALID to DispatchResult.NotSupported::class,
            RejectionKind.OPERATION_EXECUTION_FAILED to DispatchResult.ExecutionFailed::class,
            RejectionKind.BUSY_IN_FLIGHT to DispatchResult.Busy::class,
            RejectionKind.BACKEND_UNAVAILABLE to DispatchResult.ChannelDisconnected::class,
            RejectionKind.BACKEND_NOT_REGISTERED to DispatchResult.BackendNotInitialized::class,
        )
        assertEquals("全部拒绝类别都有映射期望", RejectionKind.entries.size, expected.size)
        val notSent = setOf(RejectionKind.AUTHORIZATION_FAILED, RejectionKind.PREFLIGHT_REJECTED, RejectionKind.USER_DENIED, RejectionKind.OPERATION_PAYLOAD_INVALID, RejectionKind.BUSY_IN_FLIGHT, RejectionKind.BACKEND_UNAVAILABLE, RejectionKind.BACKEND_NOT_REGISTERED)
        for (kind in RejectionKind.entries) {
            val engine = ScriptedEngine().apply { script = { rejected(kind) } }
            val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
            val r = s.dispatch(request(mode = DispatchMode.Pinned("root-su"), id = kind.name), confirm)
            assertEquals("$kind → $r", expected.getValue(kind), r::class)
            // 仅发起授权请求（su 弹窗）不算发出执行请求；读回命令 / 载荷已提交才算
            assertEquals("$kind sent", kind !in notSent, r.trace.executionRequestSent)
        }
    }

    @Test fun policyDisabledRejectsReadOnlySwitch() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        facts.reverifyOverride = mapOf("shizuku-shell" to shell.copy(channelConnected = false))
        val engine = ScriptedEngine()
        val (s, _, _) = harness(facts, engine, DispatchPolicy(autoFallbackReadOnly = false))
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.FallbackRejected)
        assertEquals(0, engine.calls.size)
    }

    @Test fun cacheEvictsBeyondCapacity() = runTest {
        val engine = ScriptedEngine()
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        repeat(70) { s.dispatch(request(id = "r$it"), confirm) }
        assertEquals(70, engine.calls.size)
        s.dispatch(request(id = "r69"), confirm) // 仍在缓存
        assertEquals(70, engine.calls.size)
        s.dispatch(request(id = "r0"), confirm) // 已被淘汰 → 重新执行
        assertEquals(71, engine.calls.size)
    }

    @Test fun factsProviderExceptionBecomesAuditedTerminalResult() = runTest {
        val facts = ScriptedFacts(listOf(candidate()), emptyMap()).apply { matrixCellsThrow = IllegalStateException("boom /data/secret/path") }
        val engine = ScriptedEngine()
        val (s, audit, _) = harness(facts, engine)
        val r = s.dispatch(request(), confirm)
        assertTrue("$r", r is DispatchResult.ExecutionFailed)
        assertFalse(r.trace.executionRequestSent)
        assertTrue(r.trace.humanDetail.contains("IllegalStateException"))
        assertFalse("异常消息（可能含路径）不进入轨迹", r.trace.humanDetail.contains("secret"))
        assertEquals("ExecutionFailed", audit.records.single().outcomeKind)
        assertEquals(0, engine.calls.size)
    }

    @Test fun engineExceptionAfterConfirmationIsUnknownStateForWrites() = runTest {
        val daemonParams = mapOf("apkPath" to "/data/app/x/base.apk", "mainClass" to "com.abyss.tools.nexus.NexusMain", "niceName" to "abyss_nexusd")
        val engine = ScriptedEngine().apply { onExecute = { throw RuntimeException("engine exploded") } }
        // 写操作：已进入引擎、用户已确认 → 结果未知（不猜失败）
        val (s, audit, _) = harness(ScriptedFacts(listOf(candidate(evidenceOp = DAEMON)), mapOf("root-su" to executableCell("root-su", op = DAEMON))), engine)
        val r = s.dispatch(request(mode = DispatchMode.Pinned("root-su"), op = DAEMON, params = daemonParams), confirm)
        assertTrue("$r", r is DispatchResult.ExecutionStateUnknown)
        assertEquals(SideEffects.UNKNOWN, r.trace.sideEffects)
        assertEquals("ExecutionStateUnknown", audit.records.single().outcomeKind)
        // 只读操作：结果未取得，可重试
        val (s2, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val r2 = s2.dispatch(request(), confirm)
        assertTrue("$r2", r2 is DispatchResult.ExecutionFailed)
        assertTrue(r2.trace.executionRequestSent)
        assertTrue(r2.trace.retryAllowed)
    }

    @Test fun callerCancellationIsNotSwallowed() = runTest {
        val gate = CompletableDeferred<Unit>()
        val engine = ScriptedEngine().apply { onExecute = { gate.await() } }
        val (s, _, audit) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine)
        val job = launch { s.dispatch(request(), confirm) }
        runCurrent()
        job.cancelAndJoin()
        assertEquals("取消不是调度结论——不审计", 0, audit.records.size)
        gate.complete(Unit)
        // 在途互斥已释放：同一调度器上后续同操作请求不被误判 Busy
        assertTrue(s.dispatch(request(id = "after"), confirm) is DispatchResult.Success)
    }

    @Test fun userThinkTimeIsNotBudgetedByDeadline() = runTest {
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val answer = CompletableDeferred<Boolean>()
        val slowConfirm = PrivilegeExecutionEngine.UserConfirmation { _, _ -> answer.await() }
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(5_000) } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, fast)
        val pending = async { s.dispatch(request(), slowConfirm) }
        advanceTimeBy(10_000) // 用户迟迟未确认——截止不起算
        runCurrent()
        assertFalse("等待用户确认期间不得被判超时", pending.isCompleted)
        answer.complete(true)
        val r = pending.await()
        assertTrue("$r", r is DispatchResult.TimedOut) // 确认后截止起算 → 只读超时可重试
        assertEquals(listOf("root-su", "root-su"), engine.calls)
    }

    @Test fun slowConfirmationStillSucceeds() = runTest {
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val slowConfirm = PrivilegeExecutionEngine.UserConfirmation { _, _ -> kotlinx.coroutines.delay(10_000); true }
        val engine = ScriptedEngine()
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, fast)
        val r = s.dispatch(request(), slowConfirm)
        assertTrue("$r", r is DispatchResult.Success)
        assertEquals(null, r.trace.failureKind)
    }

    @Test fun blockingEngineSoftDeadlineNeverOverlaps() = kotlinx.coroutines.runBlocking {
        // 引擎内阻塞式调用不可中断：截止后调度器须等引擎真正退出才返回（绝不与在途执行重叠）
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        // 标记须在阻塞块内设置：取消后 withContext 以 CancellationException 恢复调用方，其后的语句不会执行（引擎内阻塞调用之后的收尾同理——引擎零改动，如实登记）
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Thread.sleep(400); finished.set(true) } } }
        val (s, _, _) = harness(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, DispatchPolicy(executionDeadlineMs = 50))
        val t0 = System.nanoTime()
        val r = s.dispatch(request(), confirm)
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000
        assertTrue("$r", r is DispatchResult.TimedOut)
        assertTrue("软截止：等待引擎退出（实际 ${elapsedMs}ms）", elapsedMs >= 400)
        assertTrue("返回时引擎已退出", finished.get())
    }


    // ── P11-E · 审计不可丢（JSONL 写失败即拒绝执行）─────────────────────

    /** 记录型耐久门：可脚本化抛出；记录调用顺序。 */
    private class ScriptedGate(private val order: MutableList<String> = mutableListOf()) : AuditDurabilityGate {
        val records = mutableListOf<DispatchAuditRecord>()
        var throwOn: (DispatchAuditRecord) -> RuntimeException? = { null }
        override fun ensureDurable(started: DispatchAuditRecord) {
            order += "gate"
            records += started
            throwOn(started)?.let { throw it }
        }
    }

    private class ThrowingAudit : DispatchAuditSink {
        var throwOn: (DispatchAuditRecord) -> RuntimeException? = { null }
        override fun record(record: DispatchAuditRecord) { throwOn(record)?.let { throw it } }
    }

    private class ThrowingFallbackAudit(private val e: RuntimeException = AuditWriteException("disk full")) : FallbackAuditSink {
        var attempts = 0
        override fun record(record: FallbackRecord, dispatchId: String, operationId: String) {
            attempts++
            throw e
        }
    }

    private fun gated(facts: ScriptedFacts, engine: ScriptedEngine, audit: DispatchAuditSink, fallbackAudit: FallbackAuditSink, gate: AuditDurabilityGate?, policy: DispatchPolicy = DispatchPolicy.DEFAULT) =
        PrivilegeScheduler(OperationCatalog.createDefault(), facts, engine, audit, fallbackAudit, DefaultBackendSelector, policy, { NOW }, gate)

    @Test fun auditGateWriteFailureRefusesExecutionBeforeEngineEntry() = runTest {
        val engine = ScriptedEngine()
        val audit = RecordingAudit()
        val gate = ScriptedGate().apply { throwOn = { AuditWriteException("jsonl 不可写") } }
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, audit, RecordingFallbackAudit(), gate)
        val r = s.dispatch(request(DispatchMode.Pinned("root-su")), confirm)
        assertTrue("$r", r is DispatchResult.AuditUnavailable)
        assertFalse("审计不可写：未发出执行请求", r.trace.executionRequestSent)
        assertEquals(SideEffects.NONE, r.trace.sideEffects)
        assertTrue("存储恢复后可重试", r.trace.retryAllowed)
        assertTrue(r.trace.humanDetail.contains("审计不可写"))
        assertEquals("引擎零进入", 0, engine.calls.size)
        assertEquals(DispatchPhase.EXECUTING, r.trace.phase)
        assertEquals("拒绝本身仍经终态审计（出口可用时）", "AuditUnavailable", audit.records.single().outcomeKind)
        assertTrue(r.trace.auditDurable)
    }

    @Test fun auditGateReceivesStartedRecordBeforeEveryEngineEntry() = runTest {
        val order = mutableListOf<String>()
        val engine = ScriptedEngine().apply { script = { id -> order += "engine:$id"; PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val gate = ScriptedGate(order)
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, RecordingAudit(), RecordingFallbackAudit(), gate)
        val r = s.dispatch(request(DispatchMode.Pinned("root-su")), confirm)
        assertTrue("$r", r is DispatchResult.Success)
        assertEquals(listOf("gate", "engine:root-su"), order)
        val started = gate.records.single()
        assertEquals("Started", started.outcomeKind)
        assertEquals("root-su", started.selectedBackendId)
        assertEquals(r.trace.dispatchId, started.dispatchId)
        assertFalse(started.executionRequestSent)
        assertEquals(SideEffects.NONE, started.sideEffects)
    }

    @Test fun auditGateAlsoGuardsAutomaticRetryAttempt() = runTest {
        val order = mutableListOf<String>()
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(5_000) } }
        val gate = ScriptedGate(order)
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, RecordingAudit(), RecordingFallbackAudit(), gate, fast)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.TimedOut)
        assertEquals("每次尝试进入引擎前都先过门", listOf("gate", "gate"), order)
        assertEquals(listOf("root-su", "root-su"), engine.calls)
    }

    @Test fun fallbackAuditWriteFailureBlocksAutomaticRetry() = runTest {
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val engine = ScriptedEngine().apply { onExecute = { kotlinx.coroutines.delay(5_000) } }
        val fb = ThrowingFallbackAudit()
        val audit = RecordingAudit()
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, audit, fb, null, fast)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.TimedOut)
        assertEquals("回退审计写失败 → 不执行自动重试", listOf("root-su"), engine.calls)
        assertEquals("未发生的重试不计数", 0, r.trace.fallbacks.size)
        assertTrue(r.trace.humanDetail.contains("未自动回退：审计不可写"))
        assertEquals("终态审计如实记录回退数 0", 0, audit.records.single().fallbackCount)
        assertEquals(1, fb.attempts)
    }

    @Test fun fallbackAuditWriteFailureBlocksBackendSwitch() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val fb = ThrowingFallbackAudit()
        val s = gated(facts, engine, RecordingAudit(), fb, null)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("尚未发出 → 回退被拒绝即结论：$r", r is DispatchResult.FallbackRejected)
        assertEquals("未切换到备选", listOf("shizuku-shell"), engine.calls)
        assertEquals(0, r.trace.fallbacks.size)
        assertTrue(r.trace.humanDetail.contains("自动回退被拒绝：审计不可写"))
    }

    @Test fun fallbackAuditWriteFailureUsesArbitraryExceptionNotJustAuditWriteException() = runTest {
        // 任何出口异常都意味着审计不可丢——不依赖异常类型（不吞调用方取消：另行验证）
        val engine = ScriptedEngine().apply { script = { rejected(RejectionKind.BACKEND_UNAVAILABLE) } }
        val fb = ThrowingFallbackAudit(IllegalStateException("sink broken"))
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, RecordingAudit(), fb, null)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertEquals(listOf("root-su"), engine.calls)
        assertEquals(0, r.trace.fallbacks.size)
    }

    @Test fun finalAuditWriteFailureKeepsExecutionResultAndFlagsIt() = runTest {
        val audit = ThrowingAudit().apply { throwOn = { AuditWriteException("jsonl 不可写") } }
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), ScriptedEngine(), audit, RecordingFallbackAudit(), null)
        val r = s.dispatch(request(DispatchMode.Pinned("root-su")), confirm)
        assertTrue("执行已发生——终态审计写失败不得吞掉结论", r is DispatchResult.Success)
        assertFalse(r.trace.auditDurable)
        assertTrue(r.trace.humanDetail.contains(AUDIT_NOT_DURABLE_NOTE))
        assertTrue((r as DispatchResult.Success).sessionId.isNotBlank())
    }

    @Test fun auditGateAbsentKeepsP11DBehavior() = runTest {
        val engine = ScriptedEngine()
        val audit = RecordingAudit()
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, audit, RecordingFallbackAudit(), null)
        assertTrue(s.dispatch(request(DispatchMode.Pinned("root-su")), confirm) is DispatchResult.Success)
        assertEquals("无门：仅终态审计一条（与 P11-D 一致）", 1, audit.records.size)
    }

    @Test fun callerCancellationIsNotSwallowedByAuditGate() = runTest {
        val gate = ScriptedGate()
        var cancellations = 0
        gate.throwOn = { if (cancellations++ == 0) kotlinx.coroutines.CancellationException("scope cancelled") else null }
        val engine = ScriptedEngine()
        val audit = RecordingAudit()
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), engine, audit, RecordingFallbackAudit(), gate)
        try {
            s.dispatch(request(DispatchMode.Pinned("root-su"), id = "c1"), confirm)
            fail("调用方取消必须如实传播")
        } catch (e: kotlinx.coroutines.CancellationException) {
            assertEquals("scope cancelled", e.message)
        }
        assertEquals("取消不是调度结论——不审计", 0, audit.records.size)
        assertEquals(0, engine.calls.size)
        // 在途互斥已释放：同一调度器实例上同操作可再次派发（不是 Busy）
        val again = s.dispatch(request(DispatchMode.Pinned("root-su"), id = "c2"), confirm)
        assertTrue("同一实例应可再次派发：$again", again is DispatchResult.Success)
    }

    @Test fun callerCancellationIsNotSwallowedByFallbackAudit() = runTest {
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        val fb = ThrowingFallbackAudit(kotlinx.coroutines.CancellationException("scope cancelled"))
        val s = gated(facts, engine, RecordingAudit(), fb, null)
        try {
            s.dispatch(request(allowAlt = true), confirm)
            fail("调用方取消必须如实传播")
        } catch (e: kotlinx.coroutines.CancellationException) {
            assertEquals("scope cancelled", e.message)
        }
        assertEquals(listOf("shizuku-shell"), engine.calls)
    }

    @Test fun callerCancellationIsNotSwallowedByFinalAudit() = runTest {
        val audit = ThrowingAudit().apply { throwOn = { kotlinx.coroutines.CancellationException("scope cancelled") } }
        val s = gated(ScriptedFacts(listOf(candidate()), mapOf("root-su" to executableCell("root-su"))), ScriptedEngine(), audit, RecordingFallbackAudit(), null)
        try {
            s.dispatch(request(DispatchMode.Pinned("root-su")), confirm)
            fail("调用方取消必须如实传播")
        } catch (e: kotlinx.coroutines.CancellationException) {
            assertEquals("scope cancelled", e.message)
        }
    }

    @Test fun auditGateRefusingSecondAttemptKeepsFallbacksThatActuallyHappened() = runTest {
        // shell 失败（未发出）→ 换 root-su（回退审计已落、切换已发生）→ 第二次尝试被耐久门拒绝
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val engine = ScriptedEngine().apply { script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) } }
        var gateCalls = 0
        val gate = AuditDurabilityGate { if (++gateCalls == 2) throw AuditWriteException("disk full on second attempt") }
        val fb = RecordingFallbackAudit()
        val audit = RecordingAudit()
        val s = gated(facts, engine, audit, fb, gate)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.AuditUnavailable)
        assertEquals(listOf("shizuku-shell"), engine.calls) // root-su 尝试被门拒绝，未进入引擎
        assertEquals("已实际发生的切换不丢失", 1, r.trace.fallbacks.size)
        assertEquals("root-su", r.trace.fallbacks.single().toBackendId)
        assertEquals(1, fb.records.size)
        assertEquals("终态审计回退数与轨迹一致", 1, audit.records.single().fallbackCount)
        assertEquals("AuditUnavailable", audit.records.single().outcomeKind)
    }

    @Test fun fallbackAuditBlockedAfterSentKeepsEarlierFallbacks() = runTest {
        // shell 失败（未发出）→ 换 root-su（切换已审计并发生）→ root-su 已发出后超时 → 重试被审计阻断
        val shell = candidate("shizuku-shell", 0, BackendTrack.SHELL_CHANNEL, PrivilegeElevation.ADB_SHELL, authorization = AuthorizationState.GRANTED)
        val root = candidate("root-su", 1, asserted = PrivilegeElevation.ADB_SHELL)
        val facts = ScriptedFacts(listOf(shell, root), mapOf("root-su" to executableCell("root-su"), "shizuku-shell" to executableCell("shizuku-shell")))
        val fast = DispatchPolicy(executionDeadlineMs = 1_000)
        val engine = ScriptedEngine().apply {
            script = { id -> if (id == "shizuku-shell") rejected(RejectionKind.BACKEND_UNAVAILABLE) else PrivilegeExecutionEngine.ExecutionResult.Success("px-0123456789abcdef", PrivilegeElevation.ROOT_UID) }
        }
        // root-su 上模拟已发出后超时：第二次进入引擎时阻塞超过截止
        var entered = 0
        engine.onExecute = { if (++entered == 2) kotlinx.coroutines.delay(5_000) }
        // 回退审计：第一次（切换）成功落账，第二次（重试）写失败
        var auditWrites = 0
        val fb = FallbackAuditSink { _, _, _ -> if (++auditWrites == 2) throw AuditWriteException("disk full") }
        val s = gated(facts, engine, RecordingAudit(), fb, null, fast)
        val r = s.dispatch(request(allowAlt = true), confirm)
        assertTrue("$r", r is DispatchResult.TimedOut)
        assertEquals(listOf("shizuku-shell", "root-su"), engine.calls) // 重试被阻断：root-su 只执行一次
        assertEquals("已实际发生的切换不丢失", 1, r.trace.fallbacks.size)
        assertEquals("root-su", r.trace.fallbacks.single().toBackendId)
        assertEquals(2, auditWrites)
        assertTrue(r.trace.humanDetail.contains("未自动回退：审计不可写"))
    }


}
