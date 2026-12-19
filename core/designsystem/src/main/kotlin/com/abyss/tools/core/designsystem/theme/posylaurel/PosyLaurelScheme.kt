package com.abyss.tools.core.designsystem.theme.posylaurel

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

/**
 * ARC-017 §2 · 花环月桂色 → M3 角色 映射（明暗双档）。
 *
 * 通道纪律与
 * [com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyScheme]
 * 同构：主题装配在 [com.abyss.tools.core.designsystem.theme.AbyssTheme]
 * 的 `when {}` 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读
 * colorScheme role 即自动换贺卡观感，零散改。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `primary = CoralAction / onPrimary = 白`：每屏唯一主操作 = 珊瑚
 *    按钮 + 白标签（§4「Coral button … white 17pt semibold label」；
 *    底色 Android 化修正 #E9576B 保 3:1 大字线）；primaryContainer =
 *    CoralSoft / on = Ink：徽章芯片反向表达；
 *  - `secondary* = Lilac / Plum`：丁香次级强调（坐垫 / hero 卡底 /
 *    健康区间带 role 化 —— 其上文字恒 Plum，§2「Never coral text on
 *    lilac; use plum」）；
 *  - `tertiary* = Sunny / SunnyInk`：向阳三色内容位（吉祥物 / 今日柱
 *    / 徽章）；onTertiary 深色 ink 固定（亮黄底上唯墨字可读 10.6:1）；
 *  - `error* = CoralDeep / 白`：错误语义走珊瑚深色（§7「Don't use
 *    saturated green/red for health states」—— Ribbon 红禁用于按钮 /
 *    文字 / 图表，错误位由 coral-deep 语汇正位承担）；
 *  - 容器族：浅色档 Surface 白卡阶梯、`highest = Hairline` 供分隔 /
 *    低强调芯片；深色档全组随画布走深紫黑阶梯（风格卡 dark 原生给定）；
 *  - `outline = Tertiary`：§7 禁卡描边 —— outline 仅供组件内描边位
 *    （chevron / 轴标 / 未记录日字母语汇），`outlineVariant = Hairline`
 *    卡内 1pt 分隔专用。
 */
internal val PosyLaurelLightColors: ColorScheme = lightColorScheme(
    primary = PosyLaurelColors.CoralAction,
    onPrimary = PosyLaurelColors.OnCoral,
    primaryContainer = PosyLaurelColors.CoralSoft,
    onPrimaryContainer = PosyLaurelColors.Ink,
    secondary = PosyLaurelColors.Lilac,
    onSecondary = PosyLaurelColors.Plum,
    secondaryContainer = PosyLaurelColors.LilacSoft,
    onSecondaryContainer = PosyLaurelColors.Plum,
    tertiary = PosyLaurelColors.Sunny,
    onTertiary = PosyLaurelColors.Ink,
    tertiaryContainer = PosyLaurelColors.SunnySoft,
    onTertiaryContainer = PosyLaurelColors.SunnyInk,
    error = PosyLaurelColors.CoralDeep,
    onError = PosyLaurelColors.OnCoral,
    errorContainer = PosyLaurelColors.CoralSoft,
    onErrorContainer = PosyLaurelColors.Ink,
    background = PosyLaurelColors.Canvas,
    onBackground = PosyLaurelColors.Ink,
    surface = PosyLaurelColors.Surface,
    onSurface = PosyLaurelColors.Ink,
    surfaceContainerLowest = PosyLaurelColors.Canvas,
    surfaceContainerLow = PosyLaurelColors.Surface,
    surfaceContainer = PosyLaurelColors.Surface,
    surfaceContainerHigh = PosyLaurelColors.Surface,
    surfaceContainerHighest = PosyLaurelColors.Hairline,
    surfaceVariant = PosyLaurelColors.LilacSoft,
    onSurfaceVariant = PosyLaurelColors.Secondary,
    outline = PosyLaurelColors.Tertiary,
    outlineVariant = PosyLaurelColors.Hairline,
    inverseSurface = PosyLaurelColors.Ink,
    inverseOnSurface = PosyLaurelColors.Canvas,
    inversePrimary = PosyLaurelColors.Coral,
)

/**
 * 深色档（风格卡 colors.dark 原生给定）：画布 = 深紫黑、卡面 = 深档
 * Surface、ink 翻亮白紫（标题 / 数值的浅色剪影形态）、coral-deep 派生
 * 档提亮 #FF9BA8（on surface 8.11:1，文字位无需修正）、plum 翻丁香亮
 * 色（丁香上的文字翻浅紫剪影）、按钮底沿用 CoralAction（on 深画布
 * 5.2:1 高可见）。
 */
internal val PosyLaurelDarkColors: ColorScheme = darkColorScheme(
    primary = PosyLaurelColors.CoralAction,
    onPrimary = PosyLaurelColors.OnCoral,
    primaryContainer = PosyLaurelNightColors.CoralSoft,
    onPrimaryContainer = PosyLaurelNightColors.Ink,
    secondary = PosyLaurelNightColors.Lilac,
    onSecondary = PosyLaurelNightColors.Plum,
    secondaryContainer = PosyLaurelNightColors.LilacSoft,
    onSecondaryContainer = PosyLaurelNightColors.Plum,
    tertiary = PosyLaurelColors.Sunny,
    onTertiary = PosyLaurelColors.Ink,
    tertiaryContainer = PosyLaurelNightColors.SunnySoft,
    onTertiaryContainer = PosyLaurelNightColors.SunnyInk,
    error = PosyLaurelNightColors.CoralDeep,
    onError = PosyLaurelColors.Ink,
    errorContainer = PosyLaurelNightColors.CoralSoft,
    onErrorContainer = PosyLaurelNightColors.CoralDeep,
    background = PosyLaurelNightColors.Canvas,
    onBackground = PosyLaurelNightColors.Ink,
    surface = PosyLaurelNightColors.Surface,
    onSurface = PosyLaurelNightColors.Ink,
    surfaceContainerLowest = PosyLaurelNightColors.Canvas,
    surfaceContainerLow = PosyLaurelNightColors.Surface,
    surfaceContainer = PosyLaurelNightColors.Surface,
    surfaceContainerHigh = PosyLaurelNightColors.Surface,
    surfaceContainerHighest = PosyLaurelNightColors.Hairline,
    surfaceVariant = PosyLaurelNightColors.LilacSoft,
    onSurfaceVariant = PosyLaurelNightColors.Secondary,
    outline = PosyLaurelNightColors.Tertiary,
    outlineVariant = PosyLaurelNightColors.Hairline,
    inverseSurface = PosyLaurelNightColors.Ink,
    inverseOnSurface = PosyLaurelNightColors.Canvas,
    inversePrimary = PosyLaurelColors.Coral,
)
