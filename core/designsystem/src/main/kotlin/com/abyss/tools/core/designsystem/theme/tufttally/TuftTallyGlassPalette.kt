package com.abyss.tools.core.designsystem.theme.tufttally

import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-016 §4.1 · Tuft Tally 档平涂玻璃色板 —— 玻璃结构性失效（风格卡
 * §7「Don't use blurred shadows, gradients, glass」）。
 *
 * 精修批次（v0.12.x）：从 `glass/GlassPalette.kt` 迁入本包 —— 色值一律
 * 经 [TuftTallyColors] 令牌取（迁入前为散落的 Color(0xFFF8EBE2) /
 * Color(0xFF5E1A1E) 裸值，与令牌层形成双份事实源；迁入后 glass 包不再
 * import 主题包，依赖单向：theme → glass）。
 *
 * 与 [AbyssGlassPalette.Mono] / StompboxGlassPalette 同构的保底注入：
 * 真实消费面在 AbyssGlassSurface 的 tuft 早退分支（实底 + 1.5dp 深红
 * 描边 + 4dp 实心投影边），本色板仅在旁路路径被读取时保证零玻璃质感。
 */
val TuftTallyGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    barTintStart = TuftTallyColors.Canvas.copy(alpha = 0f),
    barTintEnd = TuftTallyColors.Canvas.copy(alpha = 0f),
    rimColor = TuftTallyColors.Ink,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：中性纯黑 + 档内固定
    // 衰减 —— 档内真实投影边走 tuftDropEdge（实心投影边语汇）。
    innerShadowColor = TuftTallyFallbackShadow.Inner,
    ambientShadowColor = TuftTallyFallbackShadow.Ambient,
    spotShadowColor = TuftTallyFallbackShadow.Ambient,
    highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    dropletTint = TuftTallyColors.Ink,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = TuftTallyColors.Ink,
    clearIndicatorAlpha = 0f,
)

/** 保底玻璃阴影常量（本档玻璃结构性失效 —— 值仅在旁路兜底时被读到）。 */
private object TuftTallyFallbackShadow {
    val Inner = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.30f)
    val Ambient = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.40f)
}
