package com.abyss.tools.core.privilege.backend.ops

/**
 * P11-B · 通道纯传输结果（N-RTB-001 FR-020 `executeOperation` 返回口径）。
 *
 * 语义判定（后置验证 / 五态折算 / BackendFailure 归类）**不在此处**——归引擎
 * （架构规格 §3.2 职责边界）。字段与 `RootShellOutcome` 语义镜像、最小化；
 * `truncated` 对齐 ShellResult 的诚实截断位。
 */
data class ChannelOutcome(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    /** 硬超时触发（看门狗强杀——此时退出码不可信）。 */
    val timedOut: Boolean,
    /** 输出超预算被截断（不完整输出不得当完整成功消费）。 */
    val truncated: Boolean,
) {
    /** 退出码零 ∧ 未超时 ∧ 未截断（仍 ≠ 目标已验证——五态口径）。 */
    val exitZero: Boolean get() = !timedOut && !truncated && exitCode == 0
}
