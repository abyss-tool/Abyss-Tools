package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * N-UI-008 M5.1 · 深渊 HUD 作用域色板（全局覆盖修复）。
 *
 * 背景：M5 之前只给 `AbyssCard` / `Components` / `Glass` 等九处锚点接了
 * HUD 分支，但一级 / 二级 / 三级页面里大量 `Surface` / `Scaffold` /
 * `ListItem` 仍直接消费 `MaterialTheme.colorScheme`，于是「底栏红黑、页面
 * 仍是默认蓝黑」—— 用户反馈的「一级界面 / 二级页面 / 三级页面无法适配」
 * 根因。
 *
 * 修复：`HudTheme` 在 HUD 作用域内以本色板派生一层新的 `MaterialTheme`，
 * 让所有 M3 组件（含未逐个改造的页面）自动获得红黑战术色。隔离纪律不变：
 *  - 只在 `enabled && !mono && !cyber` 时派生；mono / cyber 档优先，HUD
 *    不接管（渲染共存裁决）；
 *  - 派生的是新 `ColorScheme` 实例，**不回写** AbyssTheme 的原实例、不写
 *    任何既有 pref / Local；
 *  - 关闭态 `LocalHudTheme = null` 且不包 `MaterialTheme`，默认路径逐字
 *    不变（AC-1）。
 *
 * 色值全部来自 [HudTokens] 冻结表；容器阶梯用深红黑系（不引入新色相），
 * 保证红 / 青 / 琥珀语义与 §4.1 一致。
 */
fun hudColorScheme(): ColorScheme = darkColorScheme(
    primary = HudTokens.Red,
    onPrimary = HudTokens.Bg,
    primaryContainer = Color(0xFF2A0F14),
    onPrimaryContainer = HudTokens.Text,
    secondary = HudTokens.Cyan,
    onSecondary = HudTokens.Bg,
    secondaryContainer = Color(0xFF0E2A30),
    onSecondaryContainer = HudTokens.Cyan,
    tertiary = HudTokens.Amber,
    onTertiary = HudTokens.Bg,
    tertiaryContainer = Color(0xFF2A1A00),
    onTertiaryContainer = HudTokens.Amber,
    error = HudTokens.Red,
    onError = HudTokens.Text,
    errorContainer = Color(0xFF3A0A10),
    onErrorContainer = HudTokens.Text,
    background = HudTokens.Bg,
    onBackground = HudTokens.Text,
    surface = HudTokens.Surface,
    onSurface = HudTokens.Text,
    surfaceVariant = Color(0xFF1E0A10),
    onSurfaceVariant = HudTokens.TextDim,
    surfaceTint = HudTokens.Red,
    inverseSurface = HudTokens.Text,
    inverseOnSurface = HudTokens.Bg,
    inversePrimary = HudTokens.Red,
    outline = Color(0xFF8A2E38),
    outlineVariant = Color(0xFF3A1218),
    scrim = Color.Black,
    surfaceBright = Color(0xFF2A0F14),
    surfaceDim = HudTokens.Bg,
    surfaceContainerLowest = Color(0xFF07070B),
    surfaceContainerLow = Color(0xFF100609),
    surfaceContainer = HudTokens.Surface,
    surfaceContainerHigh = Color(0xFF1C0A10),
    surfaceContainerHighest = Color(0xFF241016),
)
