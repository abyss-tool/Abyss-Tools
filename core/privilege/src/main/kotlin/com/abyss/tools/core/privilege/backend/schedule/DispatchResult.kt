package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * P11-D · 统一执行结果（授权书第七步 15 态 + Busy——覆盖成功 / 用户拒绝 / 未授权 /
 * 资格不足 / 不支持 / 能力不足 / 兼容性无法判定 / 后端未初始化 / 通道断开 / 超时 /
 * 已取消 / 执行失败 / 部分成功 / 执行状态未知 / 回退被拒绝）。
 *
 * 每个结果可追溯（[trace]）：原始操作标识 / 本次选择的后端 / 选择理由 / 被拒绝候选的
 * 主要原因 / 执行阶段 / 是否实际发出执行请求 / 是否产生副作用 / 是否允许重试 /
 * 失败类型 / 关联审计信息。**不记录**密码、Token、私钥、敏感用户数据或无必要的命令内容。
 */
sealed interface DispatchResult {
    val trace: DispatchTrace

    data class Success(val sessionId: String, val elevation: PrivilegeElevation, override val trace: DispatchTrace) : DispatchResult
    data class UserDenied(override val trace: DispatchTrace) : DispatchResult
    data class NotAuthorized(override val trace: DispatchTrace) : DispatchResult
    data class EligibilityInsufficient(override val trace: DispatchTrace) : DispatchResult
    data class NotSupported(override val trace: DispatchTrace) : DispatchResult
    data class CapabilityInsufficient(override val trace: DispatchTrace) : DispatchResult
    data class CompatibilityIndeterminate(override val trace: DispatchTrace) : DispatchResult
    data class BackendNotInitialized(override val trace: DispatchTrace) : DispatchResult
    data class ChannelDisconnected(override val trace: DispatchTrace) : DispatchResult
    data class TimedOut(override val trace: DispatchTrace) : DispatchResult
    data class Cancelled(override val trace: DispatchTrace) : DispatchResult
    data class ExecutionFailed(override val trace: DispatchTrace) : DispatchResult
    data class PartialExecution(override val trace: DispatchTrace) : DispatchResult
    data class ExecutionStateUnknown(override val trace: DispatchTrace) : DispatchResult
    data class FallbackRejected(override val trace: DispatchTrace) : DispatchResult

    /** 同操作已有执行在途 / 同一请求重复投递——本次未执行（重复请求防护）。 */
    data class Busy(override val trace: DispatchTrace) : DispatchResult

    /**
     * P11-E · 审计不可写——调度器在进入执行路径之前被耐久门拒绝：**未发出执行请求**、
     * 无副作用、存储恢复后可重试。执行已经发生而终态审计写失败不属于本类别：
     * 那种情况结果照常返回，并以 [DispatchTrace.auditDurable] = false 如实标注。
     */
    data class AuditUnavailable(override val trace: DispatchTrace) : DispatchResult

    /** 结果类别名（审计用）。 */
    val kindName: String get() = this::class.simpleName ?: "Unknown"
}

/**
 * P11-F：终态审计写失败时调度器追加到 [DispatchTrace.humanDetail] 末尾的说明——**唯一事实源**。
 * 展示层需要去重呈现（「审计未落账」另有独立一行）时按本常量识别，不得在别处再抄一份字面量
 * 或用正则猜字符串格式。
 */
const val AUDIT_NOT_DURABLE_NOTE = "（审计未落账）"

/** 副作用可能性（诚实三态）。 */
enum class SideEffects { NONE, POSSIBLE, UNKNOWN }

/** 调度阶段（结果落在哪一步——每一步都有成功 / 拒绝 / 异常 / 未知语义）。 */
enum class DispatchPhase {
    RESOLVING,        // 1-3 解析操作 / 校验目录 / 校验参数
    ELIGIBILITY,      // 4 资格门（六轴矩阵档案轴 = PreFlight 同源；引擎阶段 1 再判）
    COLLECTING,       // 5 收集后端状态
    MATCHING,         // 6 能力匹配
    SELECTING,        // 7 选择后端
    REVERIFYING,      // 8 执行前复核授权 / 通道
    EXECUTING,        // 9 进入已授权执行路径
    AUDITING,         // 10-11 收集结果 / 审计
}

/** 一次调度的完整可追溯记录。 */
data class DispatchTrace(
    val dispatchId: String,
    val operationId: String,
    val requestedMode: DispatchMode,
    val selectedBackendId: String?,
    val selectionReason: String?,
    val rejectedCandidates: List<CandidateRejection>,
    val phase: DispatchPhase,
    val executionRequestSent: Boolean,
    val sideEffects: SideEffects,
    val retryAllowed: Boolean,
    val failureKind: FallbackDecisionTable.FailureClass?,
    val fallbacks: List<FallbackRecord>,
    val auditRef: String,
    val humanDetail: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long,
    /** P11-E：终态审计是否已落盘（false = 执行后审计写失败——结果照常返回，但必须对用户可见）。 */
    val auditDurable: Boolean = true,
)

/** 回退记录（每次候选切换 / 重试如实落账——自动行为对用户可见）。 */
data class FallbackRecord(
    val fromBackendId: String?,
    val toBackendId: String?,
    val cause: FallbackDecisionTable.FailureClass,
    val decision: String,
    val atEpochMs: Long,
)
