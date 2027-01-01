package com.abyss.tools.core.privilege.backend.schedule

/**
 * P11-D · 调度审计记录（不含密码 / Token / 私钥 / 敏感用户数据 / 命令内容——
 * 只含标识、枚举名、计数与人话摘要；人话摘要来自调度器自身，不含用户输入）。
 */
data class DispatchAuditRecord(
    val dispatchId: String,
    val operationId: String,
    val outcomeKind: String,
    val phase: DispatchPhase,
    val selectedBackendId: String?,
    val requestedMode: String,
    val selectionReason: String?,
    val rejectedCandidateCount: Int,
    val fallbackCount: Int,
    val executionRequestSent: Boolean,
    val sideEffects: SideEffects,
    val failureKind: FallbackDecisionTable.FailureClass?,
    val durationMs: Long,
    val atEpochMs: Long,
    /** 关联引擎会话（若有）。 */
    val engineSessionId: String?,
)

/** 调度审计出口（:app 装配桥接 DiagnosticsLog + SessionLog；测试注入内存实现）。 */
fun interface DispatchAuditSink {
    fun record(record: DispatchAuditRecord)
}

/** 回退审计（BACKEND_FALLBACK——每次候选切换 / 重试单独落账，P11-0 §4 第 4 条）。 */
fun interface FallbackAuditSink {
    fun record(record: FallbackRecord, dispatchId: String, operationId: String)
}

/**
 * P11-E · 审计不可丢（准入规格 §4「JSONL 写失败即拒绝执行」）：审计出口无法落盘时抛出。
 * 调度器据此在**执行前**拒绝进入引擎（不发出执行请求）；自动重试 / 换后前的回退审计
 * 写失败则不执行该自动动作。消息只含出口自身的描述，不含命令内容或用户输入。
 */
class AuditWriteException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * P11-E · 审计耐久门：调度器在进入已授权执行路径之前调用一次（携带本次尝试的 STARTED 记录）。
 * 实现方必须把记录**同步落盘**后才返回；无法落盘则抛出（推荐 [AuditWriteException]），
 * 调度器据此返回 [DispatchResult.AuditUnavailable]——未发出执行请求。
 * null（未接线）= 不设门，行为与 P11-D 一致（测试 / 旧装配）。
 */
fun interface AuditDurabilityGate {
    fun ensureDurable(started: DispatchAuditRecord)
}
