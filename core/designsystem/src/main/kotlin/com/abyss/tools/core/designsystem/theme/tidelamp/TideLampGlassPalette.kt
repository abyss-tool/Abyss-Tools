package com.abyss.tools.core.designsystem.theme.tidelamp

import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-020 §4.1 · Tide Lamp 档平涂玻璃色板 —— 玻璃结构性失效。
 *
 * 风格卡的「玻璃」= 奶油面 + 1.2pt 海玻璃描边的平涂语汇（风格卡 §1
 *「drawn with a 1.2pt sea-glass outline instead of shadow」），非本仓
 * 液态玻璃 blur / lens / 液滴渲染管线。与 Stompbox / Tuft Tally /
 * Posy Laurel / Ember Ribbon / Ivory Tide 平涂档同构裁决：真实采样
 * 结构性关闭，真实消费面在 AbyssGlassSurface 的 tideLamp 早退分支
 *（奶油实底 + 1.2dp 描边 + 零投影），本色板仅在旁路路径被读取时
 * 保证平涂观感（奶油 tint、零折射、零液滴）。
 */
val TideLampGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    // 平涂奶油 tint：Surface #FBFBF0（风格卡 §1 奶油面原值语义）
    barTintStart = TideLampColors.Surface,
    barTintEnd = TideLampColors.Surface,
    rimColor = TideLampColors.Outline,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：底栏软投影色
    // ink 10% —— 档内真实投影走 tideLampTabBarShadow 修饰符。
    innerShadowColor = TideLampFallbackShadow.Inner,
    ambientShadowColor = TideLampFallbackShadow.Ambient,
    spotShadowColor = TideLampFallbackShadow.Ambient,
    highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    dropletTint = TideLampColors.Outline,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = TideLampColors.Outline,
    clearIndicatorAlpha = 0f,
)

/** 保底玻璃阴影常量（本档玻璃结构性失效 —— 值仅在旁路兜底时被读到）。 */
private object TideLampFallbackShadow {
    val Inner = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.24f)
    val Ambient = TideLampColors.Ink.copy(alpha = 0.10f)
}
