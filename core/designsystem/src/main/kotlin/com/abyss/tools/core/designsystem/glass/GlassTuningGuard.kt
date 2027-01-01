package com.abyss.tools.core.designsystem.glass

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  N-UI-014 F2 · 玻璃感守恒状态（纯函数 + 可断言枚举）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 取证（同批视频反面样本 D3/D5）：小米运动健康栏染色过深、模糊过重被压
 * 成均匀深灰条；五家降级档普遍退化为「磨砂条」。本文件钉死三层阈值
 *（E-21 分层裁决，互不混用）：
 *  1. 玻璃感联合下限 —— 有效模糊半径与膜浓度至少其一达标（防全透失效）；
 *  2. 实底条软上限 —— 染色过深 + 模糊过重时提示（防 D3 压成实底）；
 *  3. F1 自动层下限的生效提示态（CORE-006：守恒层生效必须可见可解释）。
 *
 * 只提示不钳位（裁决 B / E-07）：FEAT-042「膜浓度 10% 极透」验收与
 * SettingsRepository 范围夹取逐字不动；提示态经设置页玻璃卡既有横幅 /
 * StatusChip 通道呈现，用户偏好值零改写。
 *
 * 落点裁决（E-06）：本文件是新载体 —— GlassProfile.kt 的渲染档位枚举
 *（FULL / PAGING_BRIDGE / SAFE）语义零改动，不承载精调提示态。
 */

/**
 * 玻璃调校状态（设置页提示态消费；AC-03 单测可断言）。
 * 优先级：实底条（观感已坏）> 玻璃感联合下限（将失效）> 自动层生效说明；
 * 自动层下限与弱组合告警可同时成立 —— 调用侧按「告警 + autoFloor > 0
 * 独立叠加」呈现（E-07 不静默纪律，见 SettingsScreen 玻璃卡）。
 */
enum class GlassTuningState {
    /** 参数组合健康，无需提示。 */
    ACTIVE,

    /** 玻璃感联合下限未满足：有效模糊与膜浓度双双过低，玻璃接近全透（D1/D2 风险）。 */
    WARN_GLASS_FEEL,

    /** 实底条软上限命中：染色过深 + 模糊过重，玻璃感将失效（D3 风险）。 */
    WARN_SOLID_BAR,

    /** F1 自动可读性下限已生效（不利背景自动抬升膜中心 —— 可见可解释）。 */
    AUTO_FLOOR_ACTIVE,
}

/** 玻璃感联合下限 · 有效模糊半径门槛（工程起始值，QA-003 可调）。 */
internal val GLASS_FEEL_BLUR_FLOOR = 8.dp

/** 玻璃感联合下限 · 浅色白膜浓度门槛（工程起始值）。 */
internal const val GLASS_FEEL_FLOOR_LIGHT = 0.18f

/** 玻璃感联合下限 · 深色黑膜浓度门槛（E-21：黑膜更保守，0.15 < 0.18）。 */
internal const val GLASS_FEEL_FLOOR_DARK = 0.15f

/** 实底条软上限 · 膜浓度阈值（D3，工程起始值）：超过且模糊过重时提示。 */
internal const val GLASS_SOLID_BAR_TINT_ALPHA = 0.45f

/** 实底条软上限 · 有效模糊半径阈值（D3，工程起始值）。 */
internal val GLASS_SOLID_BAR_BLUR_RADIUS = 20.dp

/**
 * 玻璃调校状态解析（N-UI-014 F2 纯函数，GlassReadabilityTest 单测锚点）。
 *
 * @param effectiveBlurRadius 有效模糊半径（blurRadius × intensity × blurScale，
 *  与 F1 同口径）。
 * @param tintAlpha 膜浓度（口径固定 = resolveEdgeMembraneAlpha().edgePeak ——
 *  barTintStart.alpha × tintOpacity × tintScale；勿与 F1 的 centerFloor 混用）。
 * @param darkTheme 明暗档：深色黑膜联合下限更保守（E-21）。
 * @param autoFloor F1 自动层下限（resolveReadabilityFloor 输出；> 0 = 已生效
 *  → AUTO_FLOOR_ACTIVE 说明态，CORE-006 不静默纪律）。
 */
fun resolveGlassTuningState(
    effectiveBlurRadius: Dp,
    tintAlpha: Float,
    darkTheme: Boolean,
    autoFloor: Float = 0f,
): GlassTuningState {
    if (!effectiveBlurRadius.value.isFinite() || !tintAlpha.isFinite()) {
        return GlassTuningState.ACTIVE
    }
    // 1. D3 实底条软上限：染色过深 + 模糊过重（软上限只提示不钳位，E-07）。
    if (tintAlpha > GLASS_SOLID_BAR_TINT_ALPHA && effectiveBlurRadius >= GLASS_SOLID_BAR_BLUR_RADIUS) {
        return GlassTuningState.WARN_SOLID_BAR
    }
    // 2. 玻璃感联合下限（防 D5「磨砂条」/ 全透失效）：有效模糊与膜浓度
    //    至少满足其一。
    val feelFloor = if (darkTheme) GLASS_FEEL_FLOOR_DARK else GLASS_FEEL_FLOOR_LIGHT
    if (effectiveBlurRadius < GLASS_FEEL_BLUR_FLOOR && tintAlpha < feelFloor) {
        return GlassTuningState.WARN_GLASS_FEEL
    }
    // 3. F1 自动层下限生效 → 说明态（可见可解释，不静默抬升）。
    return if (autoFloor > 0f) GlassTuningState.AUTO_FLOOR_ACTIVE else GlassTuningState.ACTIVE
}
