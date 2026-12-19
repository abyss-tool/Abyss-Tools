package com.abyss.tools.core.designsystem.theme.ivorytide

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * ARC-019 §2 · 象牙潮汐色 → M3 角色 映射（明暗双档 —— 均为风格卡
 * 原生给定，零派生）。
 *
 * 通道纪律与
 * [com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonScheme]
 * 同构：主题装配在 [com.abyss.tools.core.designsystem.theme.AbyssTheme]
 * 的 `when {}` 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读
 * colorScheme role 即自动换象牙潮汐观感，零散改。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `primary = Ink / onPrimary = 白`：墨 = 唯一实心主操作圆（浅档）
 *    —— 深档反转：`primary = 象牙 #F2EEE6 / onPrimary = 墨`（风格卡
 *    dark 节「The primary circle inverts to Ivory with an ink glyph」）；
 *  - `primaryContainer = 白圆钮 / on = 墨`：胶囊白钮位（CapsuleButton
 *    是「controls」的 role 化 —— 图标芯片 / 紧凑药丸底同源）；
 *  - `secondary* = 潮汐聆听色对`：粉蓝副通道（状态回声位）；
 *  - `tertiary* = 潮汐播讲色对`：腮红第三通道；
 *  - `error* = 腮红 deep`：风格卡 §2 语义节「Error: a plain serif
 *    sentence in Ink … No red」—— 错误语汇由陶土腮红正位承担（无红，
 *    on 用墨保证可读）；
 *  - 容器族：纸的暖阶（`lowest = 白 / highest = CardHighest`），卡面
 *    靠发丝线分离（风格卡「no boxes on paper」的 Android 化让步）；
 *  - `outline = Glyph / outlineVariant = Hairline`：细线图标与 1pt
 *    分隔专用。
 */

// ── 派生混色常量（role 容器位专用，装饰件不消费；先于 colorScheme
//    声明 —— 顶层属性按文件序初始化）────────────────────────────────

/** 浅档聆听软底：粉蓝 35% over 纸 ≈ #E6EEF6（secondaryContainer；
 *  on Ink 14.0:1）。 */
internal val IvoryTideListenSoft = Color(0xFFE6EEF6)

/** 浅档腮红软底：腮红 30% over 纸 ≈ #F4E6DD（tertiary/errorContainer；
 *  on #6B3A2A 6.6:1）。 */
internal val IvoryTideBlushSoft = Color(0xFFF4E6DD)

/** 浅档腮红容器深文字：#6B3A2A（on BlushSoft 6.6:1）。 */
internal val IvoryTideBlushInk = Color(0xFF6B3A2A)

/** 深档聆听软底：粉蓝 18% over 夜纸 ≈ #2B3039（on 象牙 11.9:1）。 */
internal val IvoryTideNightListenSoft = Color(0xFF2B3039)

/** 深档聆听容器文字：粉蓝提亮 #CFE0F2。 */
internal val IvoryTideNightListenOn = Color(0xFFCFE0F2)

/** 深档腮红软底：腮红 16% over 夜纸 ≈ #332723。 */
internal val IvoryTideNightBlushSoft = Color(0xFF332723)

/** 深档腮红容器文字：腮红提亮 #F2C4B4。 */
internal val IvoryTideNightBlushOn = Color(0xFFF2C4B4)

/**
 * 浅色档（设计档 —— 风格卡 light 原值全表过线：Ink on Paper 15.71:1 /
 * Reply 5.30:1 / Glyph 4.51:1；潮汐不作文字底色，仅墨字渐隐入潮）。
 */
internal val IvoryTideLightColors: ColorScheme = lightColorScheme(
    primary = IvoryTideColors.Ink,
    onPrimary = IvoryTideColors.OnInk,
    primaryContainer = IvoryTideColors.CapsuleButton,
    onPrimaryContainer = IvoryTideColors.Ink,
    secondary = IvoryTideColors.TideListening,
    onSecondary = IvoryTideColors.Ink,
    secondaryContainer = IvoryTideListenSoft,
    onSecondaryContainer = IvoryTideColors.Ink,
    tertiary = IvoryTideColors.TideSpeaking,
    onTertiary = IvoryTideColors.Ink,
    tertiaryContainer = IvoryTideBlushSoft,
    onTertiaryContainer = IvoryTideBlushInk,
    error = IvoryTideColors.TideSpeakingDeep,
    onError = IvoryTideColors.OnInk,
    errorContainer = IvoryTideBlushSoft,
    onErrorContainer = IvoryTideBlushInk,
    background = IvoryTideColors.Paper,
    onBackground = IvoryTideColors.Ink,
    surface = IvoryTideColors.Paper,
    onSurface = IvoryTideColors.Ink,
    surfaceContainerLowest = IvoryTideColors.CapsuleButton,
    surfaceContainerLow = IvoryTideColors.CardLow,
    surfaceContainer = IvoryTideColors.Card,
    surfaceContainerHigh = IvoryTideColors.CardHigh,
    surfaceContainerHighest = IvoryTideColors.CardHighest,
    surfaceVariant = IvoryTideColors.Card,
    onSurfaceVariant = IvoryTideColors.Secondary,
    outline = IvoryTideColors.Glyph,
    outlineVariant = IvoryTideColors.Hairline,
    inverseSurface = IvoryTideColors.Ink,
    inverseOnSurface = IvoryTideColors.Paper,
    inversePrimary = IvoryTideColors.Paper,
)

/**
 * 深色档（风格卡 dark 原生给定 —— 夜纸 + 象牙墨 + 潮汐 70% 发光；
 * 主操作圆反转：primary = 象牙 / onPrimary = 墨）。
 */
internal val IvoryTideDarkColors: ColorScheme = darkColorScheme(
    primary = IvoryTideNightColors.Ink,
    onPrimary = IvoryTideNightColors.OnInk,
    primaryContainer = IvoryTideNightColors.CapsuleButton,
    onPrimaryContainer = IvoryTideNightColors.Ink,
    secondary = IvoryTideNightColors.TideListening,
    onSecondary = IvoryTideNightColors.Ink,
    secondaryContainer = IvoryTideNightListenSoft,
    onSecondaryContainer = IvoryTideNightListenOn,
    tertiary = IvoryTideNightColors.TideSpeaking,
    onTertiary = IvoryTideNightColors.Ink,
    tertiaryContainer = IvoryTideNightBlushSoft,
    onTertiaryContainer = IvoryTideNightBlushOn,
    error = IvoryTideNightColors.TideSpeakingDeep,
    onError = IvoryTideNightColors.OnInk,
    errorContainer = IvoryTideNightBlushSoft,
    onErrorContainer = IvoryTideNightBlushOn,
    background = IvoryTideNightColors.Paper,
    onBackground = IvoryTideNightColors.Ink,
    surface = IvoryTideNightColors.Paper,
    onSurface = IvoryTideNightColors.Ink,
    surfaceContainerLowest = IvoryTideNightColors.CardLow,
    surfaceContainerLow = IvoryTideNightColors.CardLow,
    surfaceContainer = IvoryTideNightColors.Card,
    surfaceContainerHigh = IvoryTideNightColors.CardHigh,
    surfaceContainerHighest = IvoryTideNightColors.CardHighest,
    surfaceVariant = IvoryTideNightColors.Card,
    onSurfaceVariant = IvoryTideNightColors.Secondary,
    outline = IvoryTideNightColors.Glyph,
    outlineVariant = IvoryTideNightColors.Hairline,
    inverseSurface = IvoryTideNightColors.Ink,
    inverseOnSurface = IvoryTideNightColors.Paper,
    inversePrimary = IvoryTideNightColors.Paper,
)
