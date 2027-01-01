package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

/**
 * ARC-016 §2 · 毛线计数色 → M3 角色 映射（明暗双档）。
 *
 * 通道纪律与
 * [com.abyss.tools.core.designsystem.theme.stompbox.StompboxScheme] 同构：
 * 主题装配在 [com.abyss.tools.core.designsystem.theme.AbyssTheme] 的
 * `when {}` 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读
 * colorScheme role 即自动换贴纸观感，零散改。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `primary = Flame / onPrimary = 白`：每屏唯一主操作 = 火焰橙 +
 *    白标签（风格卡「Label on Flame is always white」）；primaryContainer
 *    = Blush / on = Ink：腮红芯片反向表达（图标芯片位）；
 *  - `secondary* = Brick / 白`：砖红次级强调（吉祥物绕线色 role 化）；
 *  - `tertiary* = Sky / Ink`：天空纱线色（内容三色之一上墨字）；
 *  - `error* = Brick / 白`：错误语义走砖红（风格卡禁红绿状态色 ——
 *    oxblood / flame / blush 承担，砖红是 brick 语汇的正位）；
 *  - 容器族：浅色档 Surface 白卡阶梯、`highest = Blush` 供分隔 / 低
 *    强调芯片；深色档全组随画布走深酒红阶梯（风格卡 dark 原生给定）；
 *  - `outline = Ink`：1.5pt 描边即角色（风格卡「Ink 描边一切表面」），
 *    `outlineVariant = Hairline`（卡内 1pt 分隔专用）。
 */
internal val TuftTallyLightColors: ColorScheme = lightColorScheme(
    primary = TuftTallyColors.Flame,
    onPrimary = TuftTallyColors.OnFlame,
    primaryContainer = TuftTallyColors.Blush,
    onPrimaryContainer = TuftTallyColors.Ink,
    secondary = TuftTallyColors.Brick,
    onSecondary = TuftTallyColors.OnFlame,
    secondaryContainer = TuftTallyColors.Blush,
    onSecondaryContainer = TuftTallyColors.Ink,
    tertiary = TuftTallyColors.Sky,
    onTertiary = TuftTallyColors.Ink,
    tertiaryContainer = TuftTallyColors.Sky,
    onTertiaryContainer = TuftTallyColors.Ink,
    error = TuftTallyColors.Brick,
    onError = TuftTallyColors.OnFlame,
    errorContainer = TuftTallyColors.Brick,
    onErrorContainer = TuftTallyColors.OnFlame,
    background = TuftTallyColors.Canvas,
    onBackground = TuftTallyColors.Ink,
    surface = TuftTallyColors.Surface,
    onSurface = TuftTallyColors.Ink,
    surfaceContainerLowest = TuftTallyColors.Canvas,
    surfaceContainerLow = TuftTallyColors.Surface,
    surfaceContainer = TuftTallyColors.Surface,
    surfaceContainerHigh = TuftTallyColors.Surface,
    surfaceContainerHighest = TuftTallyColors.Blush,
    surfaceVariant = TuftTallyColors.Blush,
    onSurfaceVariant = TuftTallyColors.Secondary,
    outline = TuftTallyColors.Ink,
    outlineVariant = TuftTallyColors.Hairline,
    inverseSurface = TuftTallyColors.Ink,
    inverseOnSurface = TuftTallyColors.Canvas,
    inversePrimary = TuftTallyColors.Butter,
)

/**
 * 深色档（风格卡 colors.dark 原生给定）：画布 = 深酒红、卡面 = 深档
 * Surface、ink 翻奶白（描边 / 投影边 / 标题的浅色剪影形态）、
 * outline = 深色 ink（深红描边在深底不可见 —— 翻转保「描边即形状
 * 边界」）、error 提亮 Brick 深档值。
 */
internal val TuftTallyDarkColors: ColorScheme = darkColorScheme(
    primary = TuftTallyNightColors.Flame,
    onPrimary = TuftTallyColors.OnFlame,
    primaryContainer = TuftTallyNightColors.Blush,
    onPrimaryContainer = TuftTallyNightColors.Ink,
    secondary = TuftTallyNightColors.Brick,
    onSecondary = TuftTallyColors.OnFlame,
    secondaryContainer = TuftTallyNightColors.Blush,
    onSecondaryContainer = TuftTallyNightColors.Ink,
    tertiary = TuftTallyNightColors.Sky,
    onTertiary = TuftTallyNightColors.Ink,
    tertiaryContainer = TuftTallyNightColors.Sky,
    onTertiaryContainer = TuftTallyNightColors.Ink,
    error = TuftTallyNightColors.Brick,
    onError = TuftTallyColors.OnFlame,
    errorContainer = TuftTallyNightColors.Brick,
    onErrorContainer = TuftTallyColors.OnFlame,
    background = TuftTallyNightColors.Canvas,
    onBackground = TuftTallyNightColors.Ink,
    surface = TuftTallyNightColors.Surface,
    onSurface = TuftTallyNightColors.Ink,
    surfaceContainerLowest = TuftTallyNightColors.Canvas,
    surfaceContainerLow = TuftTallyNightColors.Surface,
    surfaceContainer = TuftTallyNightColors.Surface,
    surfaceContainerHigh = TuftTallyNightColors.Surface,
    surfaceContainerHighest = TuftTallyNightColors.Blush,
    surfaceVariant = TuftTallyNightColors.Blush,
    onSurfaceVariant = TuftTallyNightColors.Secondary,
    outline = TuftTallyNightColors.Ink,
    outlineVariant = TuftTallyNightColors.Hairline,
    inverseSurface = TuftTallyColors.Canvas,
    inverseOnSurface = TuftTallyColors.Ink,
    inversePrimary = TuftTallyNightColors.Butter,
)
