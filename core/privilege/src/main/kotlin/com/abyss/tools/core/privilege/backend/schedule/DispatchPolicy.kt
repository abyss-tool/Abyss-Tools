package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendTrack

/**
 * P11-D · 调度策略值对象（纯 JVM，构造期校验——策略漂移 = 行为漂移，变更须过评审）。
 *
 * 全部阈值 / 权重 / 自动回退开关收敛于此；单测对回退决策表全组合穷举断言。
 */
data class DispatchPolicy(
    /** 只读操作（READ_ONLY）是否允许**自动**换后端（仅限尚未发出执行请求的 Unavailable / Busy）。 */
    val autoFallbackReadOnly: Boolean = true,
    /** 同后端自动重试预算（只读操作 Timeout / ChannelError；0 = 不自动重试）。 */
    val retryBudgetPerBackend: Int = 1,
    /** 轨道稳定权重（仅影响排序顺序，不影响可行性）。 */
    val stabilityWeights: Map<BackendTrack, Double> = DEFAULT_WEIGHTS,
    /** 平局打破次序（确定性输出）。 */
    val tieBreakOrder: List<BackendTrack> = DEFAULT_TIE_BREAK,
    /** 能力证据有效期（毫秒；null = 仅进程生命周期内有效）。 */
    val capabilityEvidenceTtlMs: Long? = null,
    /**
     * 调度层执行截止（毫秒）：引擎闭环含 su 弹窗等待（60s）与三段读回（15s×3），默认 120s。
     * 超过截止 = **结果未知**（已发出请求）——只读可重试，有副作用须手动核验；绝不猜测成功。
     */
    val executionDeadlineMs: Long = 120_000L,
) {
    init {
        require(retryBudgetPerBackend in 0..MAX_RETRY_BUDGET) { "retryBudgetPerBackend 须在 0..$MAX_RETRY_BUDGET" }
        require(stabilityWeights.keys.containsAll(BackendTrack.entries)) { "stabilityWeights 须覆盖全部轨道：缺 ${BackendTrack.entries - stabilityWeights.keys}" }
        require(stabilityWeights.values.all { it in 0.0..1.0 }) { "stabilityWeights 须在 [0, 1]" }
        require(tieBreakOrder.toSet() == BackendTrack.entries.toSet() && tieBreakOrder.size == BackendTrack.entries.size) {
            "tieBreakOrder 须是全部轨道的一个排列"
        }
        require(capabilityEvidenceTtlMs == null || capabilityEvidenceTtlMs > 0) { "capabilityEvidenceTtlMs 须为正" }
        require(executionDeadlineMs > 0) { "executionDeadlineMs 须为正" }
    }

    companion object {
        const val MAX_RETRY_BUDGET: Int = 3

        /** 默认权重（P11-0 调度与回退规则 §2.4b：shell > root > policy；研究轨道恒 0——仅影响顺序，不影响可行性）。 */
        val DEFAULT_WEIGHTS: Map<BackendTrack, Double> = mapOf(
            BackendTrack.SHELL_CHANNEL to 0.9,
            BackendTrack.EXISTING_ROOT to 0.8,
            BackendTrack.POLICY_DELEGATION to 0.7,
            BackendTrack.TEMPORARY_ROOT_RESEARCH to 0.0,
        )
        val DEFAULT_TIE_BREAK: List<BackendTrack> = listOf(
            BackendTrack.SHELL_CHANNEL,
            BackendTrack.EXISTING_ROOT,
            BackendTrack.POLICY_DELEGATION,
            BackendTrack.TEMPORARY_ROOT_RESEARCH,
        )

        val DEFAULT: DispatchPolicy = DispatchPolicy()
    }
}
