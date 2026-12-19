package com.abyss.tools.core.designsystem.theme.posylaurel

import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-017 §4.1 · Posy Laurel 档平涂玻璃色板 —— 玻璃结构性失效。
 *
 * 风格卡无玻璃语汇：表面 = 无描边白卡 + 淡紫柔影分离（§4 Cards）、
 * §7 Don't「Don't outline cards」—— blur / 折射 / 液滴全部让位，
 * 与 Stompbox / Tuft Tally 平涂档同构的保底注入。真实消费面在
 * AbyssGlassSurface 的 posy 早退分支（白实底 + posyCardShadow 柔影），
 * 本色板仅在旁路路径被读取时保证零玻璃质感。
 */
val PosyLaurelGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    barTintStart = PosyLaurelColors.Canvas.copy(alpha = 0f),
    barTintEnd = PosyLaurelColors.Canvas.copy(alpha = 0f),
    rimColor = PosyLaurelColors.Hairline,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：中性纯黑 + 档内固定
    // 衰减 —— 档内真实柔影走 posyCardShadow（plum 5% / r16 / y6）。
    innerShadowColor = PosyLaurelFallbackShadow.Inner,
    ambientShadowColor = PosyLaurelFallbackShadow.Ambient,
    spotShadowColor = PosyLaurelFallbackShadow.Ambient,
    highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    dropletTint = PosyLaurelColors.Hairline,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = PosyLaurelColors.Hairline,
    clearIndicatorAlpha = 0f,
)

/** 保底玻璃阴影常量（本档玻璃结构性失效 —— 值仅在旁路兜底时被读到）。 */
private object PosyLaurelFallbackShadow {
    val Inner = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.30f)
    val Ambient = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.40f)
}
