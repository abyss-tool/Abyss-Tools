package com.abyss.tools.core.common

/**
 * 归墟引擎卡的 Provider 矩阵读数（N-NXS-001 M4 · 仪表盘接入）—— 纯 JVM。
 *
 * 只带两个数：七变体里「可用」的数量与总数。它只是**展示 hint**（SHL-006 纪律）：
 * 放行公式仍唯一走 [PrivilegeSnapshot.allows]，这两个数不参与任何判定。
 * 由 app 壳从 `ProviderDetector` 的探测结果映射（dashboard / designsystem 零 shell 依赖）。
 */
data class NexusProviderSummary(
    val available: Int,
    val total: Int,
) {
    /** 可用数钳制在 [0, total]：坏输入不冒充「超过总数的可用」。 */
    val safeAvailable: Int get() = available.coerceIn(0, total.coerceAtLeast(0))

    companion object {
        /** 尚未探测（装配前 / 首帧空窗）：如实为零，不猜。 */
        val UNPROBED = NexusProviderSummary(available = 0, total = 0)
    }
}
