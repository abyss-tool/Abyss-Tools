package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 赛博朋克 2077 HUD 字阶：标题 / 标签 / 读数走等宽机器字面，正文保持
 * 常规字面。只改本 HUD 作用域内的 [Typography] 派生，不动 AbyssTheme 的
 * 全局 M3 基线。
 *
 * tabular figures（tnum）用于所有等宽档，保证数字读数逐位对齐；中文由
 * 系统等宽回退族承载（设备无专用等宽中文字体时仍保持稳定字宽）。
 */
internal fun hudTypography(base: Typography): Typography = Typography(
    displayLarge = base.displayLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
    displayMedium = base.displayMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
    displaySmall = base.displaySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = base.headlineLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = base.headlineMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineSmall = base.headlineSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = base.titleLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = base.titleMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.3.sp,
        fontFeatureSettings = "tnum",
    ),
    titleSmall = base.titleSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium,
    bodySmall = base.bodySmall,
    labelLarge = base.labelLarge.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = base.labelMedium.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.7.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = base.labelSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum",
    ),
)
