package com.abyss.tools.core.designsystem.theme.stompbox

import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-015 §4.1 · Stompbox 档平涂玻璃色板 —— 玻璃结构性失效（零 blur /
 * 零 lens / 零透镜膜）。
 *
 * 精修批次（v0.12.x）：从 `glass/GlassPalette.kt` 迁入本包 —— 色值一律
 * 经 [StompboxColors] 令牌取（迁入前为散落的 Color(0xFF111111) 裸值，
 * 与令牌层形成双份事实源；迁入后 glass 包不再 import 主题包，依赖
 * 单向：theme → glass）。
 *
 * 与 [AbyssGlassPalette.Mono] 同构的保底注入：真实消费面在
 * AbyssGlassSurface 的 stompbox 早退分支（实底 + 墨描边 + 硬投影），
 * 本色板仅在旁路路径被读取时保证零玻璃质感。
 */
val StompboxGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    barTintStart = StompboxColors.Ink.copy(alpha = 0f),
    barTintEnd = StompboxColors.Ink.copy(alpha = 0f),
    rimColor = StompboxColors.Ink,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：中性纯黑 + 档内固定
    // 衰减 —— 档内真实投影走 stompboxHardShadow（硬投影语汇）。
    innerShadowColor = StompboxFallbackShadow.Inner,
    ambientShadowColor = StompboxFallbackShadow.Ambient,
    spotShadowColor = StompboxFallbackShadow.Ambient,
    highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    dropletTint = StompboxColors.Ink,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = StompboxColors.Ink,
    clearIndicatorAlpha = 0f,
)

/** 保底玻璃阴影常量（本档玻璃结构性失效 —— 值仅在旁路兜底时被读到）。 */
private object StompboxFallbackShadow {
    val Inner = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.30f)
    val Ambient = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.40f)
}
