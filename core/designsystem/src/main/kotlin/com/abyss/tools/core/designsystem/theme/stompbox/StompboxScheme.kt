package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

/**
 * ARC-015 §2 · 海报色 → M3 角色 映射（明暗双档）。
 *
 * 通道纪律与 [com.abyss.tools.core.designsystem.theme.hud.hudColorScheme]
 * 同构：主题装配在 [com.abyss.tools.core.designsystem.theme.AbyssTheme]
 * 的 `when {}` 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读
 * colorScheme role 即自动换海报观感，零散改。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `primary = Ink`、`onPrimary = Yellow`：主操作 slab = 墨色底 + 荧光黄
 *    标签（风格卡「Yellow 是 action 色 —— label on black slabs」）；
 *  - `primaryContainer = Yellow / onPrimaryContainer = Ink`：黄底 chip/卡
 *    反向表达；
 *  - `secondary* = Cobalt / White`：钴蓝海报场与眉标；
 *  - `tertiary* / error* = Tomato / Ink`：番茄红 + 墨字（风格卡：除钴蓝
 *    外的海报色上一律墨字）；
 *  - 容器族：浅色档 Canvas→White 阶梯（卡白底），`highest = Steel` 供
 *    分隔/chip 低强调；深色档 Lowest=墨（贴画布）其余恒白（海报不翻面）。
 */
internal val StompboxLightColors: ColorScheme = lightColorScheme(
    primary = StompboxColors.Ink,
    onPrimary = StompboxColors.Yellow,
    primaryContainer = StompboxColors.Yellow,
    onPrimaryContainer = StompboxColors.Ink,
    secondary = StompboxColors.Cobalt,
    onSecondary = StompboxColors.Surface,
    secondaryContainer = StompboxColors.Cobalt,
    onSecondaryContainer = StompboxColors.Surface,
    tertiary = StompboxColors.Tomato,
    onTertiary = StompboxColors.Ink,
    tertiaryContainer = StompboxColors.Tomato,
    onTertiaryContainer = StompboxColors.Ink,
    error = StompboxColors.Tomato,
    onError = StompboxColors.Ink,
    errorContainer = StompboxColors.Tomato,
    onErrorContainer = StompboxColors.Ink,
    background = StompboxColors.Canvas,
    onBackground = StompboxColors.Ink,
    surface = StompboxColors.Surface,
    onSurface = StompboxColors.Ink,
    surfaceContainerLowest = StompboxColors.Canvas,
    surfaceContainerLow = StompboxColors.Surface,
    surfaceContainer = StompboxColors.Surface,
    surfaceContainerHigh = StompboxColors.Surface,
    surfaceContainerHighest = StompboxColors.Steel,
    surfaceVariant = StompboxColors.Surface,
    onSurfaceVariant = StompboxColors.Secondary,
    outline = StompboxColors.Ink,
    outlineVariant = StompboxColors.Steel,
    inverseSurface = StompboxColors.Ink,
    inverseOnSurface = StompboxColors.Canvas,
    inversePrimary = StompboxColors.Yellow,
)

/**
 * 深色档（ARC-015 §2 Android 化扩展）：画布 = 墨墙、卡面恒白、次级
 * 文字 = 钢灰、outline 翻钢灰（墨描边在墨墙上不可见，白卡上的墨描边
 * 不受影响 —— 描边永远画在白卡自身的轮廓上）。
 *
 * 精修批次修 Bug：`onSurfaceVariant` 回落 [StompboxColors.Secondary]
 * —— 旧值取 NightColors.Secondary（钢灰 #D9D9D9），但深色档
 * `surfaceVariant` 恒白（海报不翻面），钢灰落在白卡上仅 1.41:1
 * （近乎白底白字）；「钢灰提亮」本意是墨墙画布上的次级文字，但那个
 * 职责位是 onBackground（已取奶油 Canvas），白卡上的次级文字两档
 * 同用 #5A574F（7.21:1）。守护断言见 ThemeSchemeContrastTest。
 */
internal val StompboxDarkColors: ColorScheme = darkColorScheme(
    primary = StompboxColors.Ink,
    onPrimary = StompboxColors.Yellow,
    primaryContainer = StompboxColors.Yellow,
    onPrimaryContainer = StompboxColors.Ink,
    secondary = StompboxColors.Cobalt,
    onSecondary = StompboxColors.Surface,
    secondaryContainer = StompboxColors.Cobalt,
    onSecondaryContainer = StompboxColors.Surface,
    tertiary = StompboxColors.Tomato,
    onTertiary = StompboxColors.Ink,
    tertiaryContainer = StompboxColors.Tomato,
    onTertiaryContainer = StompboxColors.Ink,
    error = StompboxColors.Tomato,
    onError = StompboxColors.Ink,
    errorContainer = StompboxColors.Tomato,
    onErrorContainer = StompboxColors.Ink,
    background = StompboxNightColors.Canvas,
    onBackground = StompboxColors.Canvas,
    surface = StompboxColors.Surface,
    onSurface = StompboxColors.Ink,
    surfaceContainerLowest = StompboxNightColors.Canvas,
    surfaceContainerLow = StompboxColors.Surface,
    surfaceContainer = StompboxColors.Surface,
    surfaceContainerHigh = StompboxColors.Surface,
    surfaceContainerHighest = StompboxColors.Steel,
    surfaceVariant = StompboxColors.Surface,
    onSurfaceVariant = StompboxColors.Secondary,
    outline = StompboxColors.Steel,
    outlineVariant = StompboxColors.Secondary,
    inverseSurface = StompboxColors.Canvas,
    inverseOnSurface = StompboxColors.Ink,
    inversePrimary = StompboxColors.Yellow,
)
