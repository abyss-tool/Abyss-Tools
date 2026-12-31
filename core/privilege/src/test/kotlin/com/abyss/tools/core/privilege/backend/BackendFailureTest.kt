package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · BackendFailure 13 态 + 三面映射闭合（FR-021 / 架构规格 §3.5）。
 * exhaustive `when` 钉死 13 态（新增态编译期暴露）；映射不吞拒绝原因。
 */
class BackendFailureTest {

    /** 13 态逐一构造（sealed 层级——exhaustive when 保证无缺项无增项）。 */
    @Test fun thirteenStatesExistExactlyOnce() {
        val all: List<BackendFailure> = listOf(
            BackendFailure.Unavailable("u"),
            BackendFailure.NotAuthorized("a"),
            BackendFailure.NotSupported("s"),
            BackendFailure.DeviceIncompatible("d"),
            BackendFailure.Denied("y"),
            BackendFailure.IdentityMismatch("ROOT_UID", "ADB_SHELL"),
            BackendFailure.Timeout(15_000),
            BackendFailure.ChannelError("c"),
            BackendFailure.ExecutionFailed(1, "e"),
            BackendFailure.Partial(listOf("step-1", "step-2"), "step-3"),
            BackendFailure.UnknownState("?"),
            BackendFailure.Busy,
            BackendFailure.Cancelled,
        )
        // exhaustive when：每态映射唯一序号（漏态 / 新态 → 编译失败，13 态封闭可审计）
        fun ordinalOf(f: BackendFailure): Int = when (f) {
            is BackendFailure.Unavailable -> 1
            is BackendFailure.NotAuthorized -> 2
            is BackendFailure.NotSupported -> 3
            is BackendFailure.DeviceIncompatible -> 4
            is BackendFailure.Denied -> 5
            is BackendFailure.IdentityMismatch -> 6
            is BackendFailure.Timeout -> 7
            is BackendFailure.ChannelError -> 8
            is BackendFailure.ExecutionFailed -> 9
            is BackendFailure.Partial -> 10
            is BackendFailure.UnknownState -> 11
            BackendFailure.Busy -> 12
            BackendFailure.Cancelled -> 13
        }
        assertEquals(13, all.size)
        assertEquals((1..13).toSet(), all.map(::ordinalOf).toSet())
    }

    // ---- 诚实纪律：Partial / UnknownState 人话 ----

    @Test fun partialReportsStepsHonestly() {
        val p = BackendFailure.Partial(appliedSteps = listOf("停用", "清除"), failedStep = "回滚")
        assertTrue(p.summary.contains("部分成功"))
        assertTrue(p.summary.contains("已应用 2 步"))
        assertTrue(p.summary.contains("回滚"))
    }

    @Test fun unknownStateNeverGuesses() {
        val u = BackendFailure.UnknownState("读回不可达")
        assertTrue(u.summary.contains("读回不可达"))
    }

    @Test fun identityMismatchSummaryCarriesBothSides() {
        val m = BackendFailure.IdentityMismatch("ROOT_UID", "ADB_SHELL")
        assertTrue(m.summary.contains("ROOT_UID"))
        assertTrue(m.summary.contains("ADB_SHELL"))
    }

    // ---- RejectionKind（引擎十类——P11-C F-4 新增两载荷类）→ BackendFailure 映射闭合 ----

    @Test fun rejectionMappingCoversAllKinds() {
        for (kind in PrivilegeExecutionEngine.RejectionKind.entries) {
            val f = BackendFailureMapping.fromRejection(kind, "detail")
            // exhaustive 断言：每类拒绝各有归属，无吞原因
            assertTrue(f.summary.isNotEmpty())
            when (kind) {
                PrivilegeExecutionEngine.RejectionKind.BACKEND_NOT_REGISTERED ->
                    assertTrue(f is BackendFailure.Unavailable)
                PrivilegeExecutionEngine.RejectionKind.BACKEND_UNAVAILABLE ->
                    assertTrue(f is BackendFailure.Unavailable)
                PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED ->
                    assertTrue(f is BackendFailure.DeviceIncompatible)
                PrivilegeExecutionEngine.RejectionKind.USER_DENIED ->
                    assertTrue(f is BackendFailure.Denied)
                PrivilegeExecutionEngine.RejectionKind.AUTHORIZATION_FAILED ->
                    assertTrue(f is BackendFailure.NotAuthorized)
                PrivilegeExecutionEngine.RejectionKind.IDENTITY_FAILED ->
                    assertTrue(f is BackendFailure.IdentityMismatch)
                PrivilegeExecutionEngine.RejectionKind.POST_CONDITION_FAILED ->
                    assertTrue(f is BackendFailure.UnknownState)
                // P11-C（F-4）：载荷前置校验拒绝 → NotSupported（操作定义不接受该载荷）
                PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID ->
                    assertTrue(f is BackendFailure.NotSupported)
                // P11-C（F-4）：载荷提交失败 → ExecutionFailed（执行面未接线 / su 早退）
                PrivilegeExecutionEngine.RejectionKind.OPERATION_EXECUTION_FAILED ->
                    assertTrue(f is BackendFailure.ExecutionFailed)
                PrivilegeExecutionEngine.RejectionKind.BUSY_IN_FLIGHT ->
                    assertEquals(BackendFailure.Busy, f)
            }
        }
    }

    // ---- 通道结果 → BackendFailure 折算 ----

    @Test fun channelOutcomeFolding() {
        // 超时（退出码不可信）
        assertTrue(
            BackendFailureMapping.fromChannelOutcome(0, timedOut = true, truncated = false, postConditionVerified = true, budgetDeadlineMs = 15_000, detail = "x")
                is BackendFailure.Timeout,
        )
        // 截断（不完整输出不得当成功）
        assertTrue(
            BackendFailureMapping.fromChannelOutcome(0, timedOut = false, truncated = true, postConditionVerified = true, budgetDeadlineMs = 1, detail = "x")
                is BackendFailure.ChannelError,
        )
        // 通道异常（无退出码）
        assertTrue(
            BackendFailureMapping.fromChannelOutcome(null, timedOut = false, truncated = false, postConditionVerified = true, budgetDeadlineMs = 1, detail = "x")
                is BackendFailure.ChannelError,
        )
        // 非零退出
        val failed = BackendFailureMapping.fromChannelOutcome(7, false, false, true, 1, "x")
        assertTrue(failed is BackendFailure.ExecutionFailed)
        assertEquals(7, (failed as BackendFailure.ExecutionFailed).exitCode)
        // 退出码零但后置未验证（绝不猜成功）
        assertTrue(
            BackendFailureMapping.fromChannelOutcome(0, timedOut = false, truncated = false, postConditionVerified = false, budgetDeadlineMs = 1, detail = "x")
                is BackendFailure.UnknownState,
        )
    }

    // ---- BackendFailure → 会话五态折算（P4 Outcome 语义不变）----

    @Test fun outcomeFoldingPreservesP4Semantics() {
        assertEquals(ExecutionSession.Outcome.FAILED, BackendFailureMapping.toOutcome(BackendFailure.Unavailable("x")))
        assertEquals(ExecutionSession.Outcome.FAILED, BackendFailureMapping.toOutcome(BackendFailure.Timeout(1)))
        assertEquals(ExecutionSession.Outcome.FAILED, BackendFailureMapping.toOutcome(BackendFailure.Denied("x")))
        // 诚实态：Partial / UnknownState → RETURNED（已返回但未整单验证——绝不整单报成功/失败）
        assertEquals(ExecutionSession.Outcome.RETURNED, BackendFailureMapping.toOutcome(BackendFailure.Partial(listOf("a"), "b")))
        assertEquals(ExecutionSession.Outcome.RETURNED, BackendFailureMapping.toOutcome(BackendFailure.UnknownState("x")))
    }
}
