package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

/**
 * ARC-018 §2 · 余烬缎带色 → M3 角色 映射（明暗双档）。
 *
 * 通道纪律与
 * [com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelScheme]
 * 同构：主题装配在 [com.abyss.tools.core.designsystem.theme.AbyssTheme]
 * 的 `when {}` 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读
 * colorScheme role 即自动换缎带观感，零散改。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `primary = Gold / onPrimary = Canvas`：琥珀主操作 —— 药丸与播放
 *    盘为金→橙对角渐变填充 + 暖黑字形（§4 amber pill；实底 role 位取
 *    渐变亮端 Gold，on Gold 12.77:1）；primaryContainer = Orange /
 *    on = Canvas（能量语汇容器位，on Orange 7.64:1）；
 *  - `secondary* = Orange / SurfaceHi`：能量色副通道（波形字形 /
 *    通知点 / 辉光的 role 化）；
 *  - `tertiary* = Coral / 珊瑚洗染`：情感色（红心 / mini player 洗染，
 *    §2「Coral means affection」）；
 *  - `error* = Coral`：风格卡 §6「there is no red or green」—— 错误
 *    语义由珊瑚语汇正位承担（错误非增量状态色，不与金冲突）；
 *  - 容器族：Surface 暖黑阶梯（`lowest = Canvas 深一档 / highest =
 *    SurfaceHi`），卡面靠填充 + 发丝线分离（§2 Hairline）；
 *  - `outline = Secondary / outlineVariant = Hairline`：chevron 与
 *    卡内 1pt 分隔专用（风格卡 §7 禁 row separators —— outlineVariant
 *    仅供组件内描边位）。
 *
 * 深色档为设计档（风格卡 dark 原值全表过线，零修正）；浅色档为派生
 * 回落档（文字位三处 Android 化修正见 Tokens 文件头）。
 */
internal val EmberRibbonDarkColors: ColorScheme = darkColorScheme(
    primary = EmberRibbonColors.Gold,
    onPrimary = EmberRibbonColors.OnAmber,
    primaryContainer = EmberRibbonColors.Orange,
    onPrimaryContainer = EmberRibbonColors.OnAmber,
    secondary = EmberRibbonColors.Orange,
    onSecondary = EmberRibbonColors.OnAmber,
    secondaryContainer = EmberRibbonColors.SurfaceHi,
    onSecondaryContainer = EmberRibbonColors.Text,
    tertiary = EmberRibbonColors.Coral,
    onTertiary = EmberRibbonColors.OnAmber,
    tertiaryContainer = EmberRibbonCoralContainer,
    onTertiaryContainer = EmberRibbonCoralOnContainer,
    error = EmberRibbonColors.Coral,
    onError = EmberRibbonColors.OnAmber,
    errorContainer = EmberRibbonCoralContainer,
    onErrorContainer = EmberRibbonCoralOnContainer,
    background = EmberRibbonColors.Canvas,
    onBackground = EmberRibbonColors.Text,
    surface = EmberRibbonColors.Surface,
    onSurface = EmberRibbonColors.Text,
    surfaceContainerLowest = EmberRibbonCanvasDeep,
    surfaceContainerLow = EmberRibbonSurfaceLow,
    surfaceContainer = EmberRibbonColors.Surface,
    surfaceContainerHigh = EmberRibbonSurfaceHigh,
    surfaceContainerHighest = EmberRibbonColors.SurfaceHi,
    surfaceVariant = EmberRibbonColors.SurfaceHi,
    onSurfaceVariant = EmberRibbonColors.Secondary,
    outline = EmberRibbonColors.Secondary,
    outlineVariant = EmberRibbonColors.Hairline,
    inverseSurface = EmberRibbonColors.Text,
    inverseOnSurface = EmberRibbonColors.Canvas,
    inversePrimary = EmberRibbonColors.Orange,
)

/**
 * 浅色档（Android 化派生）：画布 = 暖纸、卡面 = 白、正文翻暖墨；
 * 金 / 橙 / 珊瑚文字位分别压深为 GoldInk / OrangeInk / CoralInk
 *（Tokens 文件头三处修正）；primary 取 GoldInk（浅底上金 role 的可读
 * 形态），primaryContainer 取金软底 —— 琥珀药丸渐变填充与暖黑标签
 * 由装饰件（EmberAmberButton）直接持有 token，不经 role。
 */
internal val EmberRibbonLightColors: ColorScheme = lightColorScheme(
    primary = EmberRibbonDayColors.GoldInk,
    onPrimary = EmberRibbonDayColors.Surface,
    primaryContainer = EmberRibbonGoldSoft,
    onPrimaryContainer = EmberRibbonDayColors.GoldInk,
    secondary = EmberRibbonDayColors.OrangeInk,
    onSecondary = EmberRibbonDayColors.Surface,
    secondaryContainer = EmberRibbonDayColors.SurfaceHi,
    onSecondaryContainer = EmberRibbonDayColors.Ink,
    tertiary = EmberRibbonDayColors.CoralInk,
    onTertiary = EmberRibbonDayColors.Surface,
    tertiaryContainer = EmberRibbonCoralSoft,
    onTertiaryContainer = EmberRibbonCoralInkDeep,
    error = EmberRibbonDayColors.CoralInk,
    onError = EmberRibbonDayColors.Surface,
    errorContainer = EmberRibbonCoralSoft,
    onErrorContainer = EmberRibbonCoralInkDeep,
    background = EmberRibbonDayColors.Canvas,
    onBackground = EmberRibbonDayColors.Ink,
    surface = EmberRibbonDayColors.Surface,
    onSurface = EmberRibbonDayColors.Ink,
    surfaceContainerLowest = EmberRibbonDayLowest,
    surfaceContainerLow = EmberRibbonDayColors.SurfaceHi,
    surfaceContainer = EmberRibbonDayColors.Canvas,
    surfaceContainerHigh = EmberRibbonDayHigh,
    surfaceContainerHighest = EmberRibbonDayColors.Hairline,
    surfaceVariant = EmberRibbonDayColors.SurfaceHi,
    onSurfaceVariant = EmberRibbonDayColors.Secondary,
    outline = EmberRibbonDayColors.Tertiary,
    outlineVariant = EmberRibbonDayColors.Hairline,
    inverseSurface = EmberRibbonDayColors.Ink,
    inverseOnSurface = EmberRibbonDayColors.Canvas,
    inversePrimary = EmberRibbonColors.Gold,
)

// ── 派生混色常量（role 容器位专用，装饰件不消费）──────────────────────

/** 深档珊瑚洗染容器：Coral 20% over Surface ≈ #491F20（on #FF8A96 7.3:1）。 */
internal val EmberRibbonCoralContainer = androidx.compose.ui.graphics.Color(0xFF491F20)

/** 深档珊瑚容器上的文字：珊瑚提亮 #FF8A96。 */
internal val EmberRibbonCoralOnContainer = androidx.compose.ui.graphics.Color(0xFFFF8A96)

/** 深档 lowest：画布再压一档 #080504。 */
internal val EmberRibbonCanvasDeep = androidx.compose.ui.graphics.Color(0xFF080504)

/** 深档 low：#17100E（Surface 向画布的过渡阶）。 */
internal val EmberRibbonSurfaceLow = androidx.compose.ui.graphics.Color(0xFF17100E)

/** 深档 high：#221713（Surface 向 SurfaceHi 的过渡阶）。 */
internal val EmberRibbonSurfaceHigh = androidx.compose.ui.graphics.Color(0xFF221713)

/** 浅档金软底：#FFE9C4（primaryContainer；on GoldInk 4.9:1）。 */
internal val EmberRibbonGoldSoft = androidx.compose.ui.graphics.Color(0xFFFFE9C4)

/** 浅档珊瑚软底：#FBDDE0（error/tertiaryContainer）。 */
internal val EmberRibbonCoralSoft = androidx.compose.ui.graphics.Color(0xFFFBDDE0)

/** 浅档珊瑚容器深文字：#8E1F30（on CoralSoft 6.9:1）。 */
internal val EmberRibbonCoralInkDeep = androidx.compose.ui.graphics.Color(0xFF8E1F30)

/** 浅档 lowest：#EFDFCF。 */
internal val EmberRibbonDayLowest = androidx.compose.ui.graphics.Color(0xFFEFDFCF)

/** 浅档 high：#F0E2D4。 */
internal val EmberRibbonDayHigh = androidx.compose.ui.graphics.Color(0xFFF0E2D4)
