package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine

/**
 * P11-B · 统一失败语义（N-RTB-001 FR-021 / 架构规格 §3.5）——密封类 13 态
 * （11 data class + 2 object）。
 *
 * 诚实纪律（PARTIAL / UNKNOWN_STATE）：多步操作逐步记录已应用步骤；读回不可达
 * 如实「不可判定」+ 手动核验提示——**绝不整单报成功 / 失败**。
 *
 * 映射闭合（架构规格 §3.5，`BackendFailureMapping` 单测钉死）：
 *  - 引擎闭环拒绝（阶段 1~8）→ [PrivilegeExecutionEngine.RejectionKind]；
 *  - 通道结果 + 后置验证（阶段 9~10）→ 本类折算终态；
 *  - [ExecutionSession.Outcome] 五态 + INCOMPLETE 语义不变（P4 现役口径零改动）。
 */
sealed interface BackendFailure {

    /** 人话摘要（UI / 审计展示——无命令明文）。 */
    val summary: String

    /** 后端不可用（未安装 / 未激活 / 通道死亡）。 */
    data class Unavailable(override val summary: String) : BackendFailure

    /** 后端在但未授权（授权动作未完成 / 已被撤销）。 */
    data class NotAuthorized(override val summary: String) : BackendFailure

    /** 后端不支持该操作（白名单轴 / 通道轴不匹配）。 */
    data class NotSupported(override val summary: String) : BackendFailure

    /** 设备结构性不适用（档案声明式排除 / 组合层判定不兼容）。 */
    data class DeviceIncompatible(override val summary: String) : BackendFailure

    /** 用户明确拒绝（确认门 / 授权弹窗否认）。 */
    data class Denied(override val summary: String) : BackendFailure

    /** 身份断言不符（读回身份低于操作要求——唯一可信源判据）。 */
    data class IdentityMismatch(val required: String, val asserted: String) : BackendFailure {
        override val summary: String
            get() = "身份断言不符：要求 $required，实际断言 $asserted"
    }

    /** 硬超时（看门狗强杀——退出码不可信）。 */
    data class Timeout(val deadlineMs: Long) : BackendFailure {
        override val summary: String get() = "执行超时（预算 ${deadlineMs}ms）"
    }

    /** 通道错误（binder 死亡 / 连接中断 / 传输异常）。 */
    data class ChannelError(override val summary: String) : BackendFailure

    /** 执行失败（退出码非零 / 输出不可解析——如实，不猜成功）。 */
    data class ExecutionFailed(val exitCode: Int?, override val summary: String) : BackendFailure

    /** 部分成功（多步操作：已应用步骤 + 失败步骤——诚实定位，不整单报）。 */
    data class Partial(val appliedSteps: List<String>, val failedStep: String) : BackendFailure {
        override val summary: String
            get() = "部分成功：已应用 ${appliedSteps.size} 步，失败于「$failedStep」"
    }

    /** 状态未知（读回不可达——不可判定 + 手动核验提示，绝不猜成功/失败）。 */
    data class UnknownState(override val summary: String) : BackendFailure

    /** 同后端并发互斥（在途请求独占——后到请求如实拒绝）。 */
    data object Busy : BackendFailure {
        override val summary: String get() = "该后端已有执行在途（并发请求被拒）"
    }

    /** 已取消（用户主动取消 / 会话回收）。 */
    data object Cancelled : BackendFailure {
        override val summary: String get() = "执行已取消"
    }
}

/** 13 态映射闭合（RejectionKind ↔ BackendFailure ↔ ExecutionSession.Outcome）。 */
object BackendFailureMapping {

    /** 引擎闭环拒绝（阶段 1~8）→ BackendFailure（拒绝原因不吞掉——逐类对应）。 */
    fun fromRejection(kind: PrivilegeExecutionEngine.RejectionKind, detail: String): BackendFailure =
        when (kind) {
            PrivilegeExecutionEngine.RejectionKind.BACKEND_NOT_REGISTERED ->
                BackendFailure.Unavailable("后端未注册：$detail")
            PrivilegeExecutionEngine.RejectionKind.BACKEND_UNAVAILABLE ->
                BackendFailure.Unavailable(detail)
            PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED ->
                BackendFailure.DeviceIncompatible(detail)
            PrivilegeExecutionEngine.RejectionKind.USER_DENIED ->
                BackendFailure.Denied(detail)
            PrivilegeExecutionEngine.RejectionKind.AUTHORIZATION_FAILED ->
                BackendFailure.NotAuthorized(detail)
            PrivilegeExecutionEngine.RejectionKind.IDENTITY_FAILED ->
                BackendFailure.IdentityMismatch(required = "（操作 minElevation）", asserted = "（断言失败）")
            PrivilegeExecutionEngine.RejectionKind.POST_CONDITION_FAILED ->
                BackendFailure.UnknownState(detail)
            // P11-C（F-4）：载荷前置校验拒绝——操作定义不接受该载荷形态
            PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID ->
                BackendFailure.NotSupported(detail)
            // P11-C（F-4）：载荷提交失败（执行面未接线 / su 早退 / 通道异常）
            PrivilegeExecutionEngine.RejectionKind.OPERATION_EXECUTION_FAILED ->
                BackendFailure.ExecutionFailed(exitCode = null, summary = detail)
            PrivilegeExecutionEngine.RejectionKind.BUSY_IN_FLIGHT ->
                BackendFailure.Busy
        }

    /**
     * 通道结果 + 后置验证（阶段 9~10）→ BackendFailure 折算。
     * 五态口径映射：EXIT_ZERO 折算前不得调用（成功路径非 Failure——恒
     * [ExecutionSession.Outcome.VERIFIED] 与引擎闭环，本函数只收敛失败面）。
     */
    fun fromChannelOutcome(
        exitCode: Int?,
        timedOut: Boolean,
        truncated: Boolean,
        postConditionVerified: Boolean,
        budgetDeadlineMs: Long,
        detail: String,
    ): BackendFailure = when {
        timedOut -> BackendFailure.Timeout(deadlineMs = budgetDeadlineMs)
        truncated -> BackendFailure.ChannelError("输出被截断（不完整输出不得当完整成功消费）：$detail")
        exitCode == null -> BackendFailure.ChannelError(detail)
        exitCode != 0 -> BackendFailure.ExecutionFailed(exitCode, detail)
        !postConditionVerified -> BackendFailure.UnknownState(detail)
        else -> BackendFailure.ExecutionFailed(exitCode, detail) // 防御位：非失败不达此函数
    }

    /** BackendFailure → 会话五态折算（P4 现役 Outcome 语义不变）。 */
    fun toOutcome(failure: BackendFailure): ExecutionSession.Outcome = when (failure) {
        is BackendFailure.Partial -> ExecutionSession.Outcome.RETURNED // 部分成功：已返回但未整单验证
        is BackendFailure.UnknownState -> ExecutionSession.Outcome.RETURNED // 状态未知：如实「已返回不可判定」
        else -> ExecutionSession.Outcome.FAILED
    }
}
