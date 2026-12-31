package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.ops.Idempotency
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.Decision
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.FailureClass
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-D · 回退决策表测试（授权书第九步「回退测试」逐项 + 第九步「安全测试」属性断言）。
 */
class FallbackDecisionTableTest {

    private val policy = DispatchPolicy.DEFAULT
    private val equivalent = FallbackDecisionTable.Alternative("shizuku-shell", assertedRank = 1, equivalent = true)
    private val higherRank = FallbackDecisionTable.Alternative("root-su", assertedRank = 3, equivalent = true)
    private val notEquivalent = FallbackDecisionTable.Alternative("shizuku-shell", assertedRank = 1, equivalent = false)
    private val primaryRank = 1

    private fun decide(
        idem: Idempotency = Idempotency.READ_ONLY,
        failure: FailureClass,
        progress: Progress = Progress.NOT_SENT,
        alt: FallbackDecisionTable.Alternative? = equivalent,
        allowed: Boolean = true,
        retries: Int = 0,
        p: DispatchPolicy = policy,
    ) = FallbackDecisionTable.decide(p, idem, failure, progress, primaryRank, alt, allowed, retries)

    // ── 可安全重试的只读操作 ─────────────────────────────────────────────

    @Test fun readOnlyUnavailableBeforeSendSwitchesToEquivalentAlternative() {
        val d = decide(failure = FailureClass.UNAVAILABLE)
        assertTrue(d is Decision.SwitchBackend)
        assertEquals("shizuku-shell", (d as Decision.SwitchBackend).alternative.backendId)
        assertTrue(decide(failure = FailureClass.BUSY) is Decision.SwitchBackend)
    }

    @Test fun readOnlyTimeoutRetriesSameBackendWithinBudgetThenSwitches() {
        assertTrue(decide(failure = FailureClass.TIMEOUT, progress = Progress.SENT_OUTCOME_UNKNOWN) is Decision.RetrySameBackend)
        val exhausted = decide(failure = FailureClass.TIMEOUT, progress = Progress.SENT_OUTCOME_UNKNOWN, retries = 1)
        assertTrue(exhausted is Decision.SwitchBackend)
        assertTrue(decide(failure = FailureClass.CHANNEL_ERROR, progress = Progress.SENT_OUTCOME_UNKNOWN, retries = 1) is Decision.SwitchBackend)
    }

    @Test fun noBudgetMeansNoRetry() {
        val strict = policy.copy(retryBudgetPerBackend = 0)
        val d = decide(failure = FailureClass.TIMEOUT, progress = Progress.SENT_OUTCOME_UNKNOWN, p = strict)
        assertTrue(d is Decision.SwitchBackend)
    }

    // ── 不允许重试 / 回退被拒绝 ───────────────────────────────────────────

    @Test fun policyDisabledRejectsFallback() {
        val d = decide(failure = FailureClass.UNAVAILABLE, p = policy.copy(autoFallbackReadOnly = false))
        assertTrue(d is Decision.FallbackRejected)
    }

    @Test fun userDidNotAllowAlternativesRejectsFallback() {
        val d = decide(failure = FailureClass.UNAVAILABLE, allowed = false)
        assertTrue((d as Decision.FallbackRejected).reason.contains("用户未明确允许"))
    }

    @Test fun higherPrivilegeAlternativeIsRejected() {
        val d = decide(failure = FailureClass.UNAVAILABLE, alt = higherRank)
        val r = d as Decision.FallbackRejected
        assertTrue(r.reason.contains("权限更高"))
    }

    @Test fun nonEquivalentAlternativeIsRejected() {
        val d = decide(failure = FailureClass.UNAVAILABLE, alt = notEquivalent)
        assertTrue((d as Decision.FallbackRejected).reason.contains("不等价"))
    }

    @Test fun noAlternativeMeansNoFallback() {
        val d = decide(failure = FailureClass.UNAVAILABLE, alt = null)
        assertTrue((d as Decision.NoFallback).retryAllowed)
    }

    @Test fun idempotentWriteNeverAutoSwitches() {
        val d = decide(idem = Idempotency.IDEMPOTENT_WRITE, failure = FailureClass.UNAVAILABLE)
        val n = d as Decision.NoFallback
        assertTrue(n.retryAllowed)
        assertFalse(n.manualVerification)
    }

    // ── 有副作用的操作：已发送 / 结果未知 / 部分执行 ─────────────────────

    @Test fun nonIdempotentSentOutcomeUnknownIsTerminalWithManualVerification() {
        for (f in listOf(FailureClass.TIMEOUT, FailureClass.CHANNEL_ERROR, FailureClass.UNAVAILABLE)) {
            val d = decide(idem = Idempotency.NON_IDEMPOTENT_WRITE, failure = f, progress = Progress.SENT_OUTCOME_UNKNOWN)
            val n = d as Decision.NoFallback
            assertTrue(n.manualVerification)
            assertFalse(n.retryAllowed)
            assertTrue(n.reason.contains("结果未知"))
        }
    }

    @Test fun idempotentWriteSentOutcomeUnknownIsNotAutoRetried() {
        val d = decide(idem = Idempotency.IDEMPOTENT_WRITE, failure = FailureClass.TIMEOUT, progress = Progress.SENT_OUTCOME_UNKNOWN)
        val n = d as Decision.NoFallback
        assertTrue(n.manualVerification)
        assertTrue(n.retryAllowed) // 用户可显式重试
    }

    @Test fun partialAndUnknownStateAreTerminalWithManualVerification() {
        for (f in listOf(FailureClass.PARTIAL, FailureClass.UNKNOWN_STATE)) {
            for (idem in Idempotency.entries) {
                val n = decide(idem = idem, failure = f, progress = Progress.RETURNED_FAILED) as Decision.NoFallback
                assertTrue(n.manualVerification)
                assertFalse(n.retryAllowed)
            }
        }
    }

    @Test fun nonIdempotentReturnedFailedRequiresManualVerification() {
        val n = decide(idem = Idempotency.NON_IDEMPOTENT_WRITE, failure = FailureClass.EXECUTION_FAILED, progress = Progress.RETURNED_FAILED) as Decision.NoFallback
        assertTrue(n.manualVerification)
        assertTrue(n.retryAllowed)
    }

    // ── 用户拒绝 / 未授权 / 身份 / 兼容 ───────────────────────────────────

    @Test fun userDeniedAndNotAuthorizedNeverAutoFallback() {
        for (f in listOf(FailureClass.USER_DENIED, FailureClass.NOT_AUTHORIZED)) {
            val n = decide(failure = f) as Decision.NoFallback
            assertTrue(n.retryAllowed)
            assertFalse(n.manualVerification)
            assertTrue(n.reason.contains("用户动作"))
        }
    }

    @Test fun identityCapabilityAndCompatFailuresNeverFallback() {
        for (f in listOf(FailureClass.IDENTITY_MISMATCH, FailureClass.NOT_SUPPORTED, FailureClass.DEVICE_INCOMPATIBLE, FailureClass.PAYLOAD_INVALID)) {
            for (idem in Idempotency.entries) {
                for (p in Progress.entries) {
                    val n = decide(idem = idem, failure = f, progress = p) as Decision.NoFallback
                    assertFalse("$f 不得允许自动重试", n.retryAllowed)
                }
            }
        }
    }

    @Test fun cancelledIsTerminalWithoutManualVerification() {
        val n = decide(failure = FailureClass.CANCELLED) as Decision.NoFallback
        assertFalse(n.manualVerification)
        assertFalse(n.retryAllowed)
    }

    @Test fun executionFailedIsNotAutoRetriedButUserMayRetry() {
        val n = decide(failure = FailureClass.EXECUTION_FAILED, progress = Progress.RETURNED_FAILED) as Decision.NoFallback
        assertTrue(n.retryAllowed)
        assertFalse(n.manualVerification)
    }

    // ── 属性：全组合穷举（静默降级即红） ─────────────────────────────────

    @Test fun switchingHappensOnlyForReadOnlyNotSentWithEquivalentLowerOrEqualAlternative() {
        val alternatives = listOf(null, equivalent, higherRank, notEquivalent)
        for (idem in Idempotency.entries) for (f in FailureClass.entries) for (p in Progress.entries) for (alt in alternatives) for (allowed in listOf(true, false)) for (pol in listOf(policy, policy.copy(autoFallbackReadOnly = false))) {
            val d = decide(idem = idem, failure = f, progress = p, alt = alt, allowed = allowed, p = pol)
            if (d is Decision.SwitchBackend) {
                assertTrue("换后端只允许只读：$idem/$f/$p/$alt/$allowed", idem == Idempotency.READ_ONLY)
                assertTrue("换后端只允许未发出或只读重试耗尽：$f/$p", p == Progress.NOT_SENT || f == FailureClass.TIMEOUT || f == FailureClass.CHANNEL_ERROR)
                assertTrue(d.alternative.equivalent)
                assertTrue(d.alternative.assertedRank <= primaryRank)
                assertTrue("用户未允许不得换后端", allowed)
                assertTrue("策略关闭不得换后端", pol.autoFallbackReadOnly)
            }
        }
        // 阳性对照：满足全部闸门时确实发生换后端（防空恒真）
        assertTrue(decide(failure = FailureClass.UNAVAILABLE) is Decision.SwitchBackend)
    }

    @Test fun nonReadOnlyNeverGetsAutomaticActionOnceSent() {
        for (idem in listOf(Idempotency.IDEMPOTENT_WRITE, Idempotency.NON_IDEMPOTENT_WRITE)) {
            for (f in FailureClass.entries) for (p in listOf(Progress.SENT_OUTCOME_UNKNOWN, Progress.RETURNED_FAILED)) {
                val d = decide(idem = idem, failure = f, progress = p)
                assertTrue("非只读 ∧ 已发出 不得自动动作：$idem/$f/$p → $d", d is Decision.NoFallback)
            }
        }
    }

    @Test fun retrySameBackendOnlyForReadOnly() {
        for (idem in Idempotency.entries) for (f in FailureClass.entries) for (p in Progress.entries) {
            val d = decide(idem = idem, failure = f, progress = p)
            if (d is Decision.RetrySameBackend) assertTrue(idem == Idempotency.READ_ONLY)
        }
    }

    // ── 策略值对象校验 ───────────────────────────────────────────────────

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsMissingTrackWeight() {
        DispatchPolicy(stabilityWeights = mapOf(BackendTrack.SHELL_CHANNEL to 1.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsExcessiveRetryBudget() {
        DispatchPolicy(retryBudgetPerBackend = 4)
    }

    @Test(expected = IllegalArgumentException::class)
    fun policyRejectsBadTieBreakPermutation() {
        DispatchPolicy(tieBreakOrder = listOf(BackendTrack.SHELL_CHANNEL, BackendTrack.SHELL_CHANNEL, BackendTrack.EXISTING_ROOT, BackendTrack.POLICY_DELEGATION))
    }

    @Test fun policyDefaultCoversAllTracks() {
        assertEquals(BackendTrack.entries.toSet(), DispatchPolicy.DEFAULT.stabilityWeights.keys)
        assertEquals(BackendTrack.entries.size, DispatchPolicy.DEFAULT.tieBreakOrder.size)
    }
}
