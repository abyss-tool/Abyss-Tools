package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-NXS-004 / V-013～V-015：作用域四类拒绝 + spawn 证据语义。 */
class NexusHookPolicyTest {

    private val policy = HookPolicy()

    @Test
    fun `空包名 - EMPTY_PACKAGE`() {
        val decision = policy.evaluate(HookScope(targetPkg = "  "), isSandboxTarget = true, isRunning = false)
        assertEquals(HookDenyReason.EMPTY_PACKAGE, (decision as HookDecision.Denied).reason)
    }

    @Test
    fun `禁止进程四类全覆盖 - FORBIDDEN_PROCESS`() {
        HookScope.DEFAULT_FORBID.forEach { pkg ->
            val decision = policy.evaluate(HookScope(targetPkg = pkg), isSandboxTarget = true, isRunning = false)
            assertEquals("$pkg 应拒绝", HookDenyReason.FORBIDDEN_PROCESS, (decision as HookDecision.Denied).reason)
        }
    }

    @Test
    fun `非沙箱目标 - NOT_SANDBOX`() {
        val decision = policy.evaluate(
            HookScope(targetPkg = "com.example.target"),
            isSandboxTarget = false,
            isRunning = false,
        )
        assertEquals(HookDenyReason.NOT_SANDBOX, (decision as HookDecision.Denied).reason)
    }

    @Test
    fun `已运行进程 - ALREADY_RUNNING`() {
        val decision = policy.evaluate(
            HookScope(targetPkg = "com.example.target"),
            isSandboxTarget = true,
            isRunning = true,
        )
        assertEquals(HookDenyReason.ALREADY_RUNNING, (decision as HookDecision.Denied).reason)
    }

    @Test
    fun `沙箱内未运行 - Allowed`() {
        val scope = HookScope(targetPkg = "com.example.target")
        val decision = policy.evaluate(scope, isSandboxTarget = true, isRunning = false)
        assertTrue(decision is HookDecision.Allowed)
        assertEquals(scope, (decision as HookDecision.Allowed).scope)
    }

    @Test
    fun `禁止进程优先于沙箱判定`() {
        // system_server 即使不在沙箱，也必须先以 FORBIDDEN_PROCESS 拒绝。
        val decision = policy.evaluate(
            HookScope(targetPkg = "system_server"),
            isSandboxTarget = false,
            isRunning = false,
        )
        assertEquals(HookDenyReason.FORBIDDEN_PROCESS, (decision as HookDecision.Denied).reason)
    }

    @Test
    fun `无 marker 且 pid 不存活 - 无证据`() {
        assertFalse(SpawnEvidence.none().hasEvidence)
        assertFalse(SpawnEvidenceEvaluator.verify(SpawnEvidence.none(), nowEpochMs = 100L, startedAtEpochMs = 0L))
    }

    @Test
    fun `marker 或 pid 任一成立 - 有证据`() {
        assertTrue(SpawnEvidence(markerPath = "/data/adb/nexus/marker", pidAlive = false).hasEvidence)
        assertTrue(SpawnEvidence(markerPath = null, pidAlive = true).hasEvidence)
        assertTrue(SpawnEvidenceEvaluator.verify(SpawnEvidence(markerPath = "m", pidAlive = false), 100L, 0L))
    }

    @Test
    fun `超出等待窗口 - 无效证据`() {
        val evidence = SpawnEvidence(markerPath = "m", pidAlive = true, windowMs = 1_500L)
        assertFalse(SpawnEvidenceEvaluator.verify(evidence, nowEpochMs = 1_501L, startedAtEpochMs = 0L))
        assertTrue(SpawnEvidenceEvaluator.verify(evidence, nowEpochMs = 1_500L, startedAtEpochMs = 0L))
    }
}
