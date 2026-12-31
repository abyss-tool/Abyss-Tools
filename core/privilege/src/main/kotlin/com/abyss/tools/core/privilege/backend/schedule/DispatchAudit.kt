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
