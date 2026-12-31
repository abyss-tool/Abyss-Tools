package com.abyss.tools.core.privilege.backend.ops

/**
 * P11-B · 逐操作执行预算（N-RTB-001 FR-019 / 架构规格 §3.2 `budget` 参数）。
 *
 * 通道层纯传输：超预算由看门狗强杀并如实上报 [ChannelOutcome.timedOut]——
 * 预算不是放行面，只约束单次执行的资源上界。非法值构造即抛（fail-closed，
 * 对齐 ShellExecOptions 纪律）。
 */
data class ExecutionBudget(
    /** 硬超时（毫秒）——超时即强杀，退出码不再可信。 */
    val deadlineMs: Long,
    /** 单流输出上限（字节）——超限截断并如实标注。 */
    val maxOutputBytes: Int,
) {
    init {
        require(deadlineMs > 0) { "deadlineMs 必须为正数：$deadlineMs" }
        require(maxOutputBytes > 0) { "maxOutputBytes 必须为正数：$maxOutputBytes" }
    }

    companion object {
        /** 只读断言类默认预算（毫秒级命令——给足通道往返余量）。 */
        val READONLY_DEFAULT = ExecutionBudget(deadlineMs = 15_000, maxOutputBytes = 64 * 1024)
    }
}
