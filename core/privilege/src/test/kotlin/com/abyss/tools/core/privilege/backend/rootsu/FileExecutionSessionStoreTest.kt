package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * QA-015（P4 批次）· 会话 JSONL 存储矩阵（N-RTB-001 FR-013，任务书 §七）：
 * 落盘可靠 / 并发写不损坏 / INCOMPLETE 不误记成功 / 坏行坏枚举 fail-closed
 * 恢复 / 无敏感明文。全部纯 JVM（无真机依赖）。
 */
class FileExecutionSessionStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = FileExecutionSessionStore(tmp.newFile("privilege-sessions.jsonl"))

    private fun successSession(id: String = "px-0000000000000001") = ExecutionSession(
        sessionId = id,
        operationId = RootOperation.IDENTITY_PROBE.operationId,
        backendId = RootSuBackend.BACKEND_ID,
        deviceDigestShort = "01234567",
        startedAtEpochMs = 1_767_052_800_000L,
        endedAtEpochMs = 1_767_052_810_000L,
        endPhase = PrivilegeEnginePhase.AUTHORIZED,
        userAuthorized = true,
        outcome = ExecutionSession.Outcome.VERIFIED,
        elevation = PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX,
        backendReturnSummary = "身份断言通过",
        postCondition = ExecutionSession.PostCondition.VERIFIED,
        errorKind = null,
        errorDetail = null,
        anomaly = null,
    )

    private fun incompleteSession() = successSession("px-0000000000000002").copy(
        endedAtEpochMs = null,
        endPhase = null,
        outcome = ExecutionSession.Outcome.INCOMPLETE,
        elevation = null,
        postCondition = ExecutionSession.PostCondition.UNVERIFIED,
    )

    private fun failedSession() = successSession("px-0000000000000003").copy(
        endPhase = PrivilegeEnginePhase.PERMISSION_DENIED,
        outcome = ExecutionSession.Outcome.FAILED,
        elevation = null,
        backendReturnSummary = null,
        postCondition = ExecutionSession.PostCondition.NOT_APPLICABLE,
        errorKind = ExecutionSession.ErrorKind.USER_DENIED,
        errorDetail = "用户拒绝了本次操作",
        userAuthorized = false,
    )

    // ---- 落盘 / 读档 ----

    @Test
    fun roundTripPreservesAllFields() {
        val file = tmp.newFile("privilege-sessions.jsonl")
        val store = FileExecutionSessionStore(file)
        store.append(successSession())
        store.append(failedSession())
        // 新实例读同一文件（进程重启语义）
        val reloaded = FileExecutionSessionStore(file)
        val recent = reloaded.recent(10)
        assertEquals(2, recent.size)
        assertEquals("px-0000000000000003", recent[0].sessionId) // 新到旧
        val ok = recent[1]
        assertEquals(ExecutionSession.Outcome.VERIFIED, ok.outcome)
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, ok.elevation)
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, ok.endPhase)
        assertEquals(ExecutionSession.PostCondition.VERIFIED, ok.postCondition)
        val failed = recent[0]
        assertEquals(ExecutionSession.ErrorKind.USER_DENIED, failed.errorKind)
        assertEquals("用户拒绝了本次操作", failed.errorDetail)
        assertFalse(failed.userAuthorized)
    }

    @Test
    fun recentLimitsAndOrdersNewestFirst() {
        val store = store()
        repeat(5) { i ->
            store.append(successSession("px-000000000000000${i}"))
        }
        val recent = store.recent(2)
        assertEquals(listOf("px-0000000000000004", "px-0000000000000003"), recent.map { it.sessionId })
    }

    @Test
    fun appendFailureIsReportedNotSwallowed() {
        val dir = tmp.newFolder("no-write")
        val file = dir.resolve("sessions.jsonl")
        file.createNewFile()
        file.setWritable(false)
        val r = FileExecutionSessionStore(file).append(successSession())
        // 只读文件系统语义：写失败如实 failure（UI 标注「本次未记入」）
        if (!file.canWrite()) {
            assertTrue(r.isFailure)
        }
        file.setWritable(true)
    }

    // ---- INCOMPLETE 恢复（应用退出后不误记成功） ----

    @Test
    fun incompleteSessionsRecoverAsIncomplete() {
        val store = store()
        store.append(incompleteSession())
        store.append(successSession())
        val recovered = store.recoverIncomplete()
        assertEquals(1, recovered.size)
        assertEquals(ExecutionSession.Outcome.INCOMPLETE, recovered[0].outcome)
        assertEquals("px-0000000000000002", recovered[0].sessionId)
    }

    // ---- 坏行 / 坏枚举 fail-closed ----

    @Test
    fun badJsonLinesAreSkippedNotFatal() {
        val file = tmp.newFile("s.jsonl")
        val store = FileExecutionSessionStore(file)
        store.append(successSession())
        file.appendText("not json at all\n{\"sessionId\":1}\n\n")
        val reloaded = FileExecutionSessionStore(file)
        assertEquals(1, reloaded.recent(10).size)
        assertTrue(reloaded.recoverIncomplete().isEmpty())
    }

    @Test
    fun bogusEnumNamesDowngradeFailClosed() {
        val file = tmp.newFile("s.jsonl")
        file.appendText(
            """
            {"sessionId":"px-0000000000000009","operationId":"identity-probe","backendId":"root-su","deviceDigestShort":"01234567","startedAtEpochMs":1,"endedAtEpochMs":null,"endPhase":"BOGUS_PHASE","userAuthorized":true,"outcome":"SUCCESS","elevation":"FULL_ROOT","backendReturnSummary":null,"postCondition":"VERIFIED_BOGUS","errorKind":"NOPE","errorDetail":null,"anomaly":"WEIRD"}
            """.trimIndent() + "\n",
        )
        val store = FileExecutionSessionStore(file)
        val s = store.recent(10).single()
        // 坏枚举名全部降级：未完成 / 未验证 / null——绝不猜成成功或更高等级
        assertEquals(ExecutionSession.Outcome.INCOMPLETE, s.outcome)
        assertEquals(ExecutionSession.PostCondition.UNVERIFIED, s.postCondition)
        assertEquals(null, s.elevation)
        assertEquals(null, s.endPhase)
        assertEquals(null, s.errorKind)
        assertEquals(null, s.anomaly)
    }

    // ---- 并发写不损坏 ----

    @Test
    fun concurrentAppendsKeepJsonlIntact() {
        val file = tmp.newFile("s.jsonl")
        val store = FileExecutionSessionStore(file)
        val threads = 8
        val perThread = 25
        val ready = CountDownLatch(threads)
        val go = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        repeat(threads) { t ->
            pool.submit {
                ready.countDown()
                go.await()
                repeat(perThread) { i ->
                    store.append(successSession("px-" + "%016d".format(t * 1000 + i)))
                }
            }
        }
        ready.await()
        go.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS))
        val reloaded = FileExecutionSessionStore(file)
        assertEquals(threads * perThread, reloaded.recent(Int.MAX_VALUE).size) // 行数完整 = 无交错损坏
    }

    // ---- F1 修复回归：初始 INCOMPLETE 行 + 终态覆盖口径（独立最终审查）----

    @Test
    fun initialIncompleteRowRecoveredWhenTerminalMissing() {
        // 引擎闭环开启即落 INCOMPLETE 初始行；终态行永不到达（崩溃 / 取消）——
        // 恢复扫描按末次记录命中「未完成」，绝不误记成功
        val file = tmp.newFile("s.jsonl")
        val store = FileExecutionSessionStore(file)
        store.append(successSession("px-000000000000000a").copy(endPhase = null, endedAtEpochMs = null, outcome = ExecutionSession.Outcome.INCOMPLETE, elevation = null, userAuthorized = false, postCondition = ExecutionSession.PostCondition.UNVERIFIED))
        val reloaded = FileExecutionSessionStore(file)
        val recovered = reloaded.recoverIncomplete()
        assertEquals(1, recovered.size)
        assertEquals(ExecutionSession.Outcome.INCOMPLETE, recovered[0].outcome)
        assertEquals("px-000000000000000a", recovered[0].sessionId)
        // recent 同样按末次口径展示这条未完成
        assertEquals(1, reloaded.recent(10).size)
    }

    @Test
    fun terminalRowSupersedesInitialIncomplete() {
        // 同 sessionId：初始 INCOMPLETE 行 → 终态 VERIFIED 行。
        // 读取口径 = 末次记录：recent 只显终态；recoverIncomplete 不再命中
        val file = tmp.newFile("s.jsonl")
        val store = FileExecutionSessionStore(file)
        store.append(successSession("px-000000000000000b").copy(endPhase = null, endedAtEpochMs = null, outcome = ExecutionSession.Outcome.INCOMPLETE, elevation = null, userAuthorized = false, postCondition = ExecutionSession.PostCondition.UNVERIFIED))
        store.append(successSession("px-000000000000000b"))
        val reloaded = FileExecutionSessionStore(file)
        assertEquals(2, file.readLines().size) // 两行原始记录
        val recent = reloaded.recent(10)
        assertEquals(1, recent.size) // 末次口径去重
        assertEquals(ExecutionSession.Outcome.VERIFIED, recent[0].outcome)
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, recent[0].endPhase)
        assertTrue(reloaded.recoverIncomplete().isEmpty())
    }

    @Test
    fun recentOrdersBySessionStartWithLastRecordWins() {
        val file = tmp.newFile("s.jsonl")
        val store = FileExecutionSessionStore(file)
        // 会话 A（先开启）与 B（后开启）各带初始行 + 终态行——新到旧 = B, A
        for (id in listOf("px-000000000000000c", "px-000000000000000d")) {
            store.append(successSession(id).copy(endPhase = null, endedAtEpochMs = null, outcome = ExecutionSession.Outcome.INCOMPLETE, elevation = null, userAuthorized = false, postCondition = ExecutionSession.PostCondition.UNVERIFIED))
            store.append(successSession(id))
        }
        val recent = store.recent(10)
        assertEquals(listOf("px-000000000000000d", "px-000000000000000c"), recent.map { it.sessionId })
        assertTrue(recent.all { it.outcome == ExecutionSession.Outcome.VERIFIED })
    }

    // ---- 无敏感明文 ----

    @Test
    fun serializedFormContainsNoCommandPlaintext() {
        val file = tmp.newFile("s.jsonl")
        FileExecutionSessionStore(file).append(successSession())
        FileExecutionSessionStore(file).append(failedSession())
        val raw = file.readText()
        listOf("id -Z", "grep CapEff", "su -c", "/proc/self/status").forEach { forbidden ->
            assertTrue("落盘不得含命令明文：$forbidden", !raw.contains(forbidden))
        }
        assertTrue(raw.contains("identity-probe")) // 操作 id 是登记事实（保留）
    }
}
