package com.abyss.tools.core.designsystem.theme.emberribbon

import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-018 §4.1 · Ember Ribbon 档平涂玻璃色板 —— 玻璃结构性失效。
 *
 * 风格卡的「玻璃」= 白 12% 平涂 + 14% 描边（§2 Glass「white 12% with
 * a 14% stroke, or ultraThinMaterial」）—— 是平涂半透材质语义，非本仓
 * 液态玻璃 blur / lens / 液滴渲染管线。与 Stompbox / Tuft Tally /
 * Posy Laurel 平涂档同构裁决：真实采样结构性关闭，真实消费面在
 * AbyssGlassSurface 的 ember 早退分支（Surface 实底 + 发丝线 + 平涂
 * 玻璃胶囊语汇由分支内直接表达），本色板仅在旁路路径被读取时保证
 * 平涂观感（白 12% tint、零折射、零液滴）。
 */
val EmberRibbonGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    // 平涂玻璃 tint：白 12%（风格卡 §2 Glass 原值语义）
    barTintStart = EmberRibbonColors.Glass,
    barTintEnd = EmberRibbonColors.Glass,
    rimColor = EmberRibbonColors.GlassStroke,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：中性纯黑 + 档内
    // 固定衰减 —— 档内真实辉光走 emberAmberShadow（orange 55% / r16 / y6）。
    innerShadowColor = EmberRibbonFallbackShadow.Inner,
    ambientShadowColor = EmberRibbonFallbackShadow.Ambient,
    spotShadowColor = EmberRibbonFallbackShadow.Ambient,
    highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    dropletTint = EmberRibbonColors.GlassStroke,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = EmberRibbonColors.GlassStroke,
    clearIndicatorAlpha = 0f,
)

/** 保底玻璃阴影常量（本档玻璃结构性失效 —— 值仅在旁路兜底时被读到）。 */
private object EmberRibbonFallbackShadow {
    val Inner = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.30f)
    val Ambient = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.40f)
}
