package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.ui.graphics.BlendMode
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette

/**
 * ARC-021 §4.1 · Candy Wheel 档平涂玻璃色板 —— 玻璃结构性失效。
 *
 * 风格卡的材质是模塑糖果塑料 + 近黑显示窗，非本仓液态玻璃 blur /
 * lens / 液滴渲染管线（§7 Don't「Never use frosted blur」—— 直接
 * 封禁毛玻璃）。与 Stompbox / Tuft Tally / Posy Laurel / Ember
 * Ribbon / Ivory Tide / Tide Lamp 平涂档同构裁决：真实采样结构性
 * 关闭，真实消费面在 AbyssGlassSurface 的 candyWheel 早退分支
 *（近黑窗实底 + 1dp 发丝线描边 + 零投影），本色板仅在旁路路径被
 * 读取时保证平涂观感（窗 tint、零折射、零液滴）。
 */
val CandyWheelGlassPalette: AbyssGlassPalette = AbyssGlassPalette(
    // 平涂窗 tint：#16161A（风格卡 colors.light.window 原值语义）
    barTintStart = CandyWheelColors.Window,
    barTintEnd = CandyWheelColors.Window,
    rimColor = CandyWheelColors.WindowHairline,
    // 保底阴影（档内结构性失效，仅旁路读取时兜底）：转盘投影色
    // black 25% —— 档内真实投影走 candyWheelRingShadow 修饰符。
    innerShadowColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.24f),
    ambientShadowColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = CandyWheelDimens.RingShadowAlpha),
    spotShadowColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = CandyWheelDimens.RingShadowAlpha),
    highlightBlendMode = BlendMode.SrcOver,
    dropletTint = CandyWheelColors.WindowHairline,
    dropletIndicatorAlpha = 0f,
    clearDropletTint = CandyWheelColors.WindowHairline,
    clearIndicatorAlpha = 0f,
)
