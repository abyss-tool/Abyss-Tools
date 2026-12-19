package com.abyss.tools.core.designsystem.theme.ivorytide

import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-019 §4.1 · Ivory Tide 档平涂玻璃色板 —— 玻璃结构性失效。
 *
 * 风格卡的「玻璃」= 胶囊壳的平涂半透材质（白 42% 填充 + 1pt 白 70%
 * 描边，§4 The Capsule；深档白 8%）—— 是纸面上的半透语汇，非本仓
 * 液态玻璃 blur / lens / 液滴渲染管线。与 Stompbox / Tuft Tally /
 * Posy Laurel / Ember Ribbon 平涂档同构裁决：真实采样结构性关闭，
 * 真实消费面在 AbyssGlassSurface 的 ivory 早退分支（纸面实底 + 发丝
 * 线 + 胶囊壳语汇由 IvoryTideCapsule 系列直接表达），本色板仅在旁路
 * 路径被读取时保证平涂观感（白 42% tint、零折射、零液滴）。
 */
val IvoryTideGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    // 平涂胶囊壳 tint：白 42%（风格卡 §4 The Capsule 原值语义）
    barTintStart = IvoryTideColors.CapsuleShell,
    barTintEnd = IvoryTideColors.CapsuleShell,
    rimColor = IvoryTideColors.CapsuleShellStroke,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：胶囊投影色
    // #3A4250 @ 10% —— 档内真实投影走 ivoryCapsuleShadow 修饰符。
    innerShadowColor = IvoryTideFallbackShadow.Inner,
    ambientShadowColor = IvoryTideFallbackShadow.Ambient,
    spotShadowColor = IvoryTideFallbackShadow.Ambient,
    highlightBlendMode = androidx.compose.ui.graphics.BlendMode.SrcOver,
    dropletTint = IvoryTideColors.CapsuleShellStroke,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = IvoryTideColors.CapsuleShellStroke,
    clearIndicatorAlpha = 0f,
)

/** 保底玻璃阴影常量（本档玻璃结构性失效 —— 值仅在旁路兜底时被读到）。 */
private object IvoryTideFallbackShadow {
    val Inner = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.24f)
    val Ambient = IvoryTideColors.CapsuleShadow
}
