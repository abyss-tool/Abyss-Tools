package com.abyss.tools.core.designsystem.glass

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  N-UI-014 F1 · 可读性守恒：内容感知膜下限（glass 包归口纯函数）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 取证（参考视频《国内各家 App 对 iOS 27 液态玻璃的适配》反面样本
 * D1/D2）：酷安左半玻璃区背景 1:1 透出干扰 Tab 图标；支付宝玻璃栏透出
 * 下层文字与 Tab 叠字 —— 共同根因是膜中心 alpha 过低、叠加有效模糊被
 * 调弱（14dp × intensity × blurScale，E-17 口径）时，玻璃失去「透形
 * 不透字」的守恒。本文件提供自动层下限：
 *
 *  - 输入不回读 GPU（裁决 A）：与 LocalBackgroundGlassAdjustment 同源的
 *    背景统计量（poster 抽帧产出 luma / variance），节流由 SamplePolicy
 *    既有链保证 —— 零新增探针、零新增节流器、零 vendor:backdrop 改动；
 *  - 自动层 ≠ 用户滑杆（裁决 B / E-04）：默认背景 floor = 0f 零干预，
 *    只在不利背景（极端亮度 / 弱模糊 / 高纹理风险）时自动抬升膜中心
 *    alpha —— 不钳位 FEAT-042 滑杆、不改写 SettingsRepository 范围
 *    夹取，「膜浓度 10% 极透」验收原样保留；
 *  - 调用侧合入（E-05）：max() 取在 Glass.kt 的调用侧（AGSL centerAlpha
 *    uniform / 降级对角渐变终点），resolveEdgeMembraneAlpha 的乘积语义
 *    与 GlassOpticsTest 逐字不动；降级档（旧对角渐变 / API 31/32 /
 *    非 CornerBasedShape / OEM shader 编译失败）同样被下限覆盖。
 *
 * 阈值全部为工程起始值（同 LocalGlassPressDeform 起始值纪律），
 * QA-003 真机回归可调（T-17~T-20）。
 */

/**
 * 背景统计注入载体（glass 包归口；feature 层的 PosterExtractor.BackgroundStats
 * 不反向进 designsystem —— N-UI-014 F1 由 AbyssRoot 单点转换 provide，
 * 与 glassAdjustment 同源同批，见 FEAT-042 单点接线纪律）。
 */
data class GlassBackgroundStats(
    /** 背景平均亮度（0..1，poster 抽帧产出）。 */
    val luma: Float,
    /** 背景方差（0..1，纹理密度代理）。 */
    val variance: Float,
) {
    companion object {
        /** 中性回落（未接线处 / 预览 / 单测：零干预，floor 恒 0f）。 */
        val NEUTRAL = GlassBackgroundStats(luma = 0.5f, variance = 0.02f)
    }
}

/**
 * 背景统计 CompositionLocal（N-UI-014 F1）：默认 [GlassBackgroundStats.NEUTRAL]
 * —— 未接线处（core:preview / 单测）不误报。宿主壳在玻璃 locals 装配处
 * 单点 provide（AbyssRoot 862–914 同一 CompositionLocalProvider 批次），
 * 并施 ±0.05 亮度死区滞回（[GLASS_READABILITY_LUMA_DEAD_ZONE]，R1 ——
 * 防采样抖动引起下限闪烁；节流仍由 SamplePolicy 既有链承担）。
 */
val LocalGlassBackgroundStats = compositionLocalOf { GlassBackgroundStats.NEUTRAL }

/** 自动层下限输入的统计死区（N-UI-014 R1 滞回）：|Δ| ≤ 死区不更新。 */
const val GLASS_READABILITY_LUMA_DEAD_ZONE = 0.05f

// ── 工程起始值（Apple 未公布数值，QA-003 真机回归可调）──────────────────

/** 极端亮度边界（AC-01 口径）：luma < 0.1 或 > 0.9 判极端，风险取满。 */
internal const val READABILITY_EXTREME_LUMA_LOW = 0.10f
internal const val READABILITY_EXTREME_LUMA_HIGH = 0.90f

/** 中性亮度带：带内 extremeness 归零，向极端线性衰减（0.1↔0.25 / 0.75↔0.9）。 */
internal const val READABILITY_NEUTRAL_LUMA_LOW = 0.25f
internal const val READABILITY_NEUTRAL_LUMA_HIGH = 0.75f

/** 弱模糊参照（整栏默认 14dp）：有效半径 ≥ 参照时 weakness = 0。 */
internal val READABILITY_REFERENCE_BLUR = 14.dp

/** 纹理风险中性点：variance ≤ 该值时 textureRisk = 0（低纹理背景无叠字风险）。 */
internal const val READABILITY_TEXTURE_NEUTRAL_VARIANCE = 0.35f

/** 自动层下限区间（裁决 B / E-04）：0f = 不启用；启用区间 [0.10, 0.28]。 */
internal const val READABILITY_FLOOR_MIN = 0.10f
internal const val READABILITY_FLOOR_SPAN = 0.18f

/** 浅色白膜下限上限（黑膜更保守的镜像在 [READABILITY_FLOOR_MAX_DARK]）。 */
internal val READABILITY_FLOOR_MAX_LIGHT = 0.28f

/**
 * 深色黑膜下限上限（E-21：黑膜 alpha 越高越易压成均匀实底条 —— 深色档
 * 比 0.28 收敛 0.06，避免下限自身制造 D3）。
 */
internal val READABILITY_FLOOR_MAX_DARK = 0.22f

/**
 * 自动层中心膜 alpha 下限（N-UI-014 F1 纯函数，GlassReadabilityTest 单测锚点）。
 *
 * 风险三因子取最大：extremeness（黑白场高对比穿透）/ weakness（有效模糊
 * 半径 = blurRadius × intensity × blurScale 被调弱）/ textureRisk（文字
 * 密集背景）。risk = 0 → 0f（默认观感零位移，AC-01）；否则线性映射到
 * [READABILITY_FLOOR_MIN, 明暗档上限]。输出恒 ∈ {0f} ∪ [0.10, 0.28]，
 * 且对 effectiveBlurRadius 单调不增。任何非有限输入 fail-open 回落 0f
 * （R1，与 AdaptiveGlass NEUTRAL 回落同纪律 —— 守恒不得成为新崩溃源）。
 *
 * 本函数只出「下限值」，不直接改膜：合入位置在 Glass.kt 调用侧取 max，
 * 纯函数 resolveEdgeMembraneAlpha 与 GlassOpticsTest 断言逐字不动（E-05）。
 */
fun resolveReadabilityFloor(
    /** 背景平均亮度（0..1，来自 playbackState.stats.luma）。 */
    backgroundLuminance: Float,
    /** 背景方差（0..1，来自 playbackState.stats.variance）。 */
    variance: Float,
    /** 有效模糊半径 = style.blurRadius × intensity × blurScale（E-17 口径）。 */
    effectiveBlurRadius: Dp,
    /** 明暗档：深色黑膜下限更保守（E-21）。 */
    darkTheme: Boolean,
): Float {
    if (
        !backgroundLuminance.isFinite() ||
        !variance.isFinite() ||
        !effectiveBlurRadius.value.isFinite()
    ) {
        return 0f
    }
    val luma = backgroundLuminance.coerceIn(0f, 1f)
    val v = variance.coerceIn(0f, 1f)
    // 极端亮度 → 1；中性带内 → 0；向极端线性衰减。
    val extremeness = when {
        luma <= READABILITY_EXTREME_LUMA_LOW || luma >= READABILITY_EXTREME_LUMA_HIGH -> 1f
        luma < READABILITY_NEUTRAL_LUMA_LOW ->
            (READABILITY_NEUTRAL_LUMA_LOW - luma) /
                (READABILITY_NEUTRAL_LUMA_LOW - READABILITY_EXTREME_LUMA_LOW)
        luma > READABILITY_NEUTRAL_LUMA_HIGH ->
            (luma - READABILITY_NEUTRAL_LUMA_HIGH) /
                (READABILITY_EXTREME_LUMA_HIGH - READABILITY_NEUTRAL_LUMA_HIGH)
        else -> 0f
    }
    // 弱模糊：有效半径低于参照值即开始有风险（14dp 满模糊 = 0）。
    val weakness = 1f - (effectiveBlurRadius / READABILITY_REFERENCE_BLUR).coerceIn(0f, 1f)
    // 高纹理（文字密集）背景：方差超过中性点线性升到 1。
    val textureRisk =
        ((v - READABILITY_TEXTURE_NEUTRAL_VARIANCE) / (1f - READABILITY_TEXTURE_NEUTRAL_VARIANCE))
            .coerceIn(0f, 1f)
    val risk = maxOf(extremeness, weakness, textureRisk)
    if (risk <= 0f) return 0f
    val cap = if (darkTheme) READABILITY_FLOOR_MAX_DARK else READABILITY_FLOOR_MAX_LIGHT
    return (READABILITY_FLOOR_MIN + READABILITY_FLOOR_SPAN * risk)
        .coerceIn(READABILITY_FLOOR_MIN, cap)
}

/**
 * WCAG 2.1 对比度工具（N-UI-014 F1 文字对比度守恒）：(亮者 + 0.05) /
 * (暗者 + 0.05)，相对亮度取 [Color.luminance]（Compose 内建的 WCAG 2.1
 * 相对亮度线性化）—— 与 ThemeSchemeContrastTest.contrast 同款口径，
 * 不另造公式；与 AdaptiveGlass.MAX_SCRIM_ALPHA 的 scrim 兜底同口径
 * （AC-02 断言经此函数）。
 */
internal fun glassContrastRatio(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}
