package com.abyss.tools.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.LocalAbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.derivedGlassPalette
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelGlassPalette
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelShapes
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelTypography
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelColorScheme
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDarkColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonGlassPalette
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonLightColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonShapes
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonTypography
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDarkColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideGlassPalette
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideLightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideShapes
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideTypography
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.LocalPosyLaurelTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelDarkColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelGlassPalette
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelLightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelShapes
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelTypography
import com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDarkColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxGlassPalette
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxLightColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxShapes
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxTypography
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDarkColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampGlassPalette
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampLightColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampShapes
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampTypography
import com.abyss.tools.core.designsystem.theme.tufttally.LocalTuftTallyTheme
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDarkColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyGlassPalette
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyLightColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyShapes
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyTypography

/**
 * 深渊色板 —— 近黑蓝底 + 冷冽青蓝主色（「深渊之光」隐喻）。
 *
 * v0.9.6：
 *  - 新增 `darkTheme: Boolean?` 参数（null = 跟随系统），支持外观三态；
 *  - 注入 [LocalAbyssGlassPalette]：浅色传 Light 白色液态玻璃色板、
 *    深色传 Dark 深渊色板，修 v0.9.5 白天模式底栏硬编码近黑 Bug。
 */

// N-APR-001 / D-4 · 原始主题下沉：本两表自 core:common 的 BASE 冻结色板
// 逐角色构造（值不变、构造方式同构）；三个引擎级插件仓的 AppearanceContract
// 镜像持有同一份冻结表，任何失败回退 = 原始主题。tools/appearance_scope_gate.py
// A4 + AbyssBaseColorsTest 钉死「本构造处 ↔ 冻结表」零漂移。
private val AbyssDarkColors = darkColorScheme(
    primary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("primary")),
    onPrimary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onPrimary")),
    primaryContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("primaryContainer")),
    onPrimaryContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onPrimaryContainer")),
    secondary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("secondary")),
    onSecondary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onSecondary")),
    secondaryContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("secondaryContainer")),
    onSecondaryContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onSecondaryContainer")),
    tertiary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("tertiary")),
    onTertiary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onTertiary")),
    tertiaryContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("tertiaryContainer")),
    onTertiaryContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onTertiaryContainer")),
    error = Color(AppearanceContract.BASE_DARK_ARGB.getValue("error")),
    onError = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onError")),
    errorContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("errorContainer")),
    onErrorContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onErrorContainer")),
    background = Color(AppearanceContract.BASE_DARK_ARGB.getValue("background")),
    onBackground = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onBackground")),
    surface = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surface")),
    onSurface = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onSurface")),
    surfaceContainerLowest = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surfaceContainerLowest")),
    surfaceContainerLow = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surfaceContainerLow")),
    surfaceContainer = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surfaceContainer")),
    surfaceContainerHigh = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surfaceContainerHigh")),
    surfaceContainerHighest = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surfaceContainerHighest")),
    surfaceVariant = Color(AppearanceContract.BASE_DARK_ARGB.getValue("surfaceVariant")),
    onSurfaceVariant = Color(AppearanceContract.BASE_DARK_ARGB.getValue("onSurfaceVariant")),
    outline = Color(AppearanceContract.BASE_DARK_ARGB.getValue("outline")),
    outlineVariant = Color(AppearanceContract.BASE_DARK_ARGB.getValue("outlineVariant")),
    inverseSurface = Color(AppearanceContract.BASE_DARK_ARGB.getValue("inverseSurface")),
    inverseOnSurface = Color(AppearanceContract.BASE_DARK_ARGB.getValue("inverseOnSurface")),
    inversePrimary = Color(AppearanceContract.BASE_DARK_ARGB.getValue("inversePrimary")),
)

private val AbyssLightColors = lightColorScheme(
    primary = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("primary")),
    onPrimary = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onPrimary")),
    primaryContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("primaryContainer")),
    onPrimaryContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onPrimaryContainer")),
    secondary = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("secondary")),
    onSecondary = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onSecondary")),
    secondaryContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("secondaryContainer")),
    onSecondaryContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onSecondaryContainer")),
    tertiary = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("tertiary")),
    onTertiary = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onTertiary")),
    tertiaryContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("tertiaryContainer")),
    onTertiaryContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onTertiaryContainer")),
    error = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("error")),
    onError = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onError")),
    errorContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("errorContainer")),
    onErrorContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onErrorContainer")),
    background = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("background")),
    onBackground = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onBackground")),
    surface = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surface")),
    onSurface = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onSurface")),
    surfaceContainerLowest = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surfaceContainerLowest")),
    surfaceContainerLow = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surfaceContainerLow")),
    surfaceContainer = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surfaceContainer")),
    surfaceContainerHigh = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surfaceContainerHigh")),
    surfaceContainerHighest = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surfaceContainerHighest")),
    surfaceVariant = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("surfaceVariant")),
    onSurfaceVariant = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("onSurfaceVariant")),
    outline = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("outline")),
    outlineVariant = Color(AppearanceContract.BASE_LIGHT_ARGB.getValue("outlineVariant")),
)

private val AbyssTypography = Typography(
    displayLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 45.sp,
        lineHeight = 52.sp,
    ),
    displaySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 36.sp,
        lineHeight = 44.sp,
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 40.sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 36.sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
    ),
)

/**
 * 十级形状阶梯（M3 Expressive，U1，方案 §4.3）：
 *  - `large 20 → 16`：与信息密集组件的 12dp 卡面拉开 optical roundness 层级；
 *  - 新增 `largeIncreased 20`（中等强调、40dp 胶囊按钮）；
 *  - 新增 `extraLargeIncreased 32`（hero 容器）与 `extraExtraLarge 48`
 *    （极少数 hero 时刻）；
 *  - `full` 为 Shapes 只读属性（默认 CircleShape，非构造参数）—— 按钮 /
 *    chip / 徽章 / Applied 态徽章直接消费 `shapes.full` token（D-2 四通道
 *    之一），不在此重复设置。
 *  嵌套遵守 optical roundness（外半径 − padding ≈ 内半径）；信息密集组件
 * （诊断表 / 终端输出）不得用 28dp 以上圆角（D-3 分层裁决）。
 */
private val AbyssShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

// ── N-APR-001 / D-5 · 主题解析器下沉（宿主 AbyssTheme 与外观快照工厂
//    AppearanceSnapshotFactory 共用同一裁决，杜绝「宿主一套、快照另一套」）──
//    分支顺序与下方 [AbyssTheme] 原内联 when 块逐字同构（mono → stompbox →
//    tuft → posy → ember → ivory → tideLamp → candyWheel → 动态 → 默认），
//    行为零变化；dynamicScheme 由调用方在 Composable / Context 侧预算后传入
//    （解析器本体保持非 Composable，快照工厂与单测可直接调用）。

/** 色板解析：themeId + 明暗 +（可选）预算好的动态取色方案 → ColorScheme。 */
fun resolveAbyssColorScheme(
    themeId: AppearanceThemeId,
    isDark: Boolean,
    dynamicScheme: ColorScheme?,
    candyWheelBody: CandyWheelBody = CandyWheelBody.CYAN,
): ColorScheme = when {
    themeId == AppearanceThemeId.MONO -> AbyssMonoColors
    themeId == AppearanceThemeId.STOMPBOX -> if (isDark) StompboxDarkColors else StompboxLightColors
    themeId == AppearanceThemeId.TUFT -> if (isDark) TuftTallyDarkColors else TuftTallyLightColors
    themeId == AppearanceThemeId.POSY -> if (isDark) PosyLaurelDarkColors else PosyLaurelLightColors
    themeId == AppearanceThemeId.EMBER -> if (isDark) EmberRibbonDarkColors else EmberRibbonLightColors
    themeId == AppearanceThemeId.IVORY -> if (isDark) IvoryTideDarkColors else IvoryTideLightColors
    themeId == AppearanceThemeId.TIDELAMP -> if (isDark) TideLampDarkColors else TideLampLightColors
    themeId == AppearanceThemeId.CANDYWHEEL -> candyWheelColorScheme(candyWheelBody)
    dynamicScheme != null -> dynamicScheme
    else -> if (isDark) AbyssDarkColors else AbyssLightColors
}

/** 字阶解析：themeId → 该档排版（分支序与 AbyssTheme 原内联块同构）。 */
fun resolveAbyssTypography(themeId: AppearanceThemeId): Typography = when {
    themeId == AppearanceThemeId.CANDYWHEEL -> CandyWheelTypography
    themeId == AppearanceThemeId.TIDELAMP -> TideLampTypography
    themeId == AppearanceThemeId.IVORY -> IvoryTideTypography
    themeId == AppearanceThemeId.EMBER -> EmberRibbonTypography
    themeId == AppearanceThemeId.POSY -> PosyLaurelTypography
    themeId == AppearanceThemeId.TUFT -> TuftTallyTypography
    themeId == AppearanceThemeId.STOMPBOX -> StompboxTypography
    else -> AbyssTypography
}

/** 形状解析：themeId → 该档圆角阶梯（分支序与 AbyssTheme 原内联块同构）。 */
fun resolveAbyssShapes(themeId: AppearanceThemeId): Shapes = when {
    themeId == AppearanceThemeId.CANDYWHEEL -> CandyWheelShapes
    themeId == AppearanceThemeId.TIDELAMP -> TideLampShapes
    themeId == AppearanceThemeId.IVORY -> IvoryTideShapes
    themeId == AppearanceThemeId.EMBER -> EmberRibbonShapes
    themeId == AppearanceThemeId.POSY -> PosyLaurelShapes
    themeId == AppearanceThemeId.TUFT -> TuftTallyShapes
    themeId == AppearanceThemeId.STOMPBOX -> StompboxShapes
    else -> AbyssShapes
}

/**
 * ARC-012 D-8：单色（Mono）主题档开关的 CompositionLocal —— 由
 * [AbyssTheme] 注入，组件层（玻璃底栏 / ChipTone / 骨架屏）据此切换
 * 中性映射，业务页零感知。动态（compositionOf）而非 static：设置页
 * 切换开关时整棵树即时重组，不残留旧档色彩。
 */
val LocalMonoTheme = compositionLocalOf { false }

/**
 * 合并批次（赛博朋克2077 = 深渊HUD主线）· 赛博强调色 CompositionLocal
 * —— 由 [AbyssTheme] 注入（仅 `cyberpunk = true` 时下发力效值，档外恒
 * EYE_RED 缺省），[com.abyss.tools.core.designsystem.theme.hud.HudTheme]
 * wrapper 在 HUD 作用域内消费（[com.abyss.tools.core.designsystem.theme.hud.hudColorScheme]
 * 线族分发 + 420ms 换装过渡）。随机翻转由
 * [CyberpunkAccentRandomizer]（随机界面随机触发）写入既有
 * `theme_cyberpunk_accent` 持久化键后经本 Local 单通道下发 —— 无第二
 * 数据链。动态（compositionOf）：换装即整树重组 + 结构线 chrome 同步
 * 过渡。
 */
val LocalCyberpunkAccent = compositionLocalOf { CyberpunkAccent.EYE_RED }

/**
 * 深渊主题（v0.9.6：注入玻璃色板 + 支持外观三态；U1：动效 token 主题化）。
 *
 * @param darkTheme 深浅色：`true`=深色、`false`=浅色、`null`=跟随系统。
 * @param dynamicColor Android 12+ 且用户开启「跟随壁纸取色」时启用 Material You；
 *   玻璃色板同时按动态色派生，保持玻璃质感不丢失主题主色。
 * @param mono ARC-012 D-8：单色主题档（默认关闭，设置页「外观」分区可切）。
 *   开启时 `dynamicColor` 强制失效（零色相优先于壁纸种子色），M3 色板换
 *   [AbyssMonoColors]（全中性 role），玻璃注入 Mono 色板（无 blur / lens，
 *   §4.5）；关闭即回到现有 M3E 玻璃主题 —— 回滚路径即开关本身。
 * @param cyberpunk 合并批次（赛博朋克2077 = 深渊HUD主线）：赛博朋克主题档
 *   开关（默认关闭，设置页「外观」分区唯一主题卡，与 mono 互斥 —— 写入侧
 *   经 ThemeFlags「后开者胜」单点裁决）。开启时 `dynamicColor` 强制失效
 *   （主题语义优先于壁纸种子色），强调色经 [LocalCyberpunkAccent] 下发，
 *   由装配点内侧的 HudTheme wrapper 在 HUD 作用域内派生红黑战术色板
 *   （线族随强调色换装 + 420ms 过渡）—— 本层色板保持默认明暗档
 *   （关闭态零漂移不变）；关闭即回到现有主题 —— 回滚路径即开关本身。
 * @param cyberpunkAccent 赛博强调色（默认 [CyberpunkAccent.EYE_RED] 义眼
 *   红）。仅 `cyberpunk = true` 时生效；未知 / 损坏持久化值经
 *   [CyberpunkAccent.parse] fail-closed 回落义眼红档。随机换装由
 *   [CyberpunkAccentRandomizer]（随机界面随机触发）写入既有持久化键，
 *   与设置页展示态同源。
 * @param stompbox ARC-015 D-4：演出海报（Stompbox Gig）主题档 —— 与
 *   mono / cyberpunk 经 [com.abyss.tools.core.common.ThemeFlags] 写入侧
 *   互斥（后开者胜）。开启时：动态取色短路（海报色优先于壁纸种子色）、
 *   色板整档换 [StompboxLightColors]/[StompboxDarkColors]（奶油画布 /
 *   墨描边 / 五张海报色）、排版换 [StompboxTypography]（黑重字阶）、
 *   形状换 [StompboxShapes]（方角阶梯）、玻璃注入 Stompbox 平涂色板
 *   （零 blur / 零 lens，§4.1 结构性失效）；组件层（玻璃面 / 底栏 /
 *   卡 / 章节头 / 行卡）经 [LocalStompboxTheme] 换海报观感。关闭即回
 *   到现有主题 —— 回滚路径即开关本身（档位零改动，关闭态零漂移）。
 * @param tuft ARC-016 D-4：毛线计数（Tuft Tally）主题档 —— 与 mono /
 *   cyberpunk / stompbox 经 [com.abyss.tools.core.common.ThemeFlags]
 *   写入侧互斥（后开者胜）。开启时：动态取色短路（贴纸色优先于壁纸
 *   种子色）、色板整档换 [TuftTallyLightColors]/[TuftTallyDarkColors]
 *   （奶油画布 / 深红描边 / 玫瑰波浪 / 火焰橙）、排版换
 *   [TuftTallyTypography]（Expanded 黑重 + tnum 数字位）、形状换
 *   [TuftTallyShapes]（贴纸圆角阶梯）、玻璃注入 Tuft Tally 平涂色板
 *   （零 blur / 零 lens，§4.1 结构性失效 —— 风格卡禁模糊投影与透明）；
 *   组件层（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）经 [LocalTuftTallyTheme]
 *   换贴纸观感。关闭即回到现有主题 —— 回滚路径即开关本身（档位零
 *   改动，关闭态零漂移）。
 * @param posy ARC-017 D-4：花环月桂（Posy Laurel）主题档 —— 与 mono /
 *   cyberpunk / stompbox / tuft 经 [com.abyss.tools.core.common.ThemeFlags]
 *   写入侧互斥（后开者胜）。开启时：动态取色短路（贺卡色优先于壁纸
 *   种子色）、色板整档换 [PosyLaurelLightColors]/[PosyLaurelDarkColors]
 *  （冷调米白画布 / 无描边白卡 / 珊瑚唯一主操作 / 丁香坐垫）、排版换
 *   [PosyLaurelTypography]（Baloo 2 重圆字阶）、形状换 [PosyLaurelShapes]
 *   （贺卡圆角阶梯）、玻璃注入 Posy Laurel 平涂色板（零 blur / 零
 *   lens，§4.1 结构性失效 —— 白卡靠淡紫柔影分离，风格卡禁描边）；
 *   组件层（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）经 [LocalPosyLaurelTheme]
 *   换贺卡观感。关闭即回到现有主题 —— 回滚路径即开关本身（档位零
 *   改动，关闭态零漂移）。
 *
 * @param ember ARC-018 D-4：余烬缎带（Ember Ribbon）主题档 —— 与
 *   mono / cyberpunk / stompbox / tuft / posy 经
 *   [com.abyss.tools.core.common.ThemeFlags] 写入侧互斥（后开者胜）。
 *   开启时：动态取色短路（缎带色优先于壁纸种子色）、色板整档换
 *   [EmberRibbonDarkColors]（设计档，dark-only 暖黑画布）/
 *   [EmberRibbonLightColors]（派生档暖纸画布）、排版换
 *   [EmberRibbonTypography]（Baloo 2 重圆字阶，800 有名 / 500-600 描述）、
 *   形状换 [EmberRibbonShapes]（缎带圆角阶梯）、玻璃注入 Ember Ribbon
 *   平涂色板（零 blur / 零 lens，结构性失效 —— 风格卡的「玻璃」是
 *   白 12% 平涂 + 14% 描边，非液态玻璃管线）；组件层（玻璃面 / 底栏 /
 *   卡 / 章节头 / 行卡）经 [LocalEmberRibbonTheme] 换余烬缎带观感。
 *   关闭即回到现有主题 —— 回滚路径即开关本身（档位零改动，关闭态
 *   零漂移）。
 *
 * @param ivory ARC-019 D-4：象牙潮汐（Ivory Tide）主题档 —— 与 mono /
 *   cyberpunk / stompbox / tuft / posy / ember 经
 *   [com.abyss.tools.core.common.ThemeFlags] 写入侧互斥（后开者胜）。
 *   开启时：动态取色短路（潮汐色优先于壁纸种子色）、色板整档换
 *   [IvoryTideLightColors]（设计档，暖象牙纸 #FAF8F3 + 墨 #1F1E1B）/
 *   [IvoryTideDarkColors]（夜纸 #17161A + 象牙墨 + 潮汐 70% 发光）
 *   —— 双档均风格卡原生给定、零派生；排版换 [IvoryTideTypography]
 *   （衬线 = 嗓音〔系统 serif〕、无衬线 = 舞台手〔恒 ≤16sp〕）；形状换
 *   [IvoryTideShapes]（纸面无盒 0dp 阶梯 + bar 10dp + 胶囊全圆）；玻璃
 *   注入 Ivory Tide 平涂色板（胶囊壳白 42% 平涂语义，零 blur / 零
 *   lens —— 结构性失效同前五档）；组件层（玻璃面 / 底栏 / 卡 / 章节
 *   头 / 行卡）经 [LocalIvoryTideTheme] 换象牙潮汐观感（底色位 = 纸 +
 *   沙潮）。关闭即回到现有主题 —— 回滚路径即开关本身（档位零改动，
 *   关闭态零漂移）。
 *
 * @param tideLamp ARC-020 D-4：潮灯（Tide Lamp）主题档 —— 与 mono /
 *   cyberpunk / stompbox / tuft / posy / ember / ivory 经
 *   [com.abyss.tools.core.common.ThemeFlags] 写入侧互斥（后开者胜）。
 *   开启时：动态取色短路（潮灯色优先于壁纸种子色）、色板整档换
 *   [TideLampLightColors]（设计档，水色→泡沫白渐变画布 + 奶油卡面
 *   #FBFBF0 + 1.2dp 海玻璃描边 #7CC5D2 + 深青墨字 #0A5B70 + 青蓝
 *   #1E8FA8 + 黄油 #F4DC7A 唯一暖音）/ [TideLampDarkColors]（深水
 *   夜潮三停 + 深青卡面 + 泡沫白字；黄油跨档恒定）—— 双档均风格卡
 *   原生给定、零派生；排版换 [TideLampTypography]（Baloo 2 圆几何
 *   单族，字重做层级，Medium 最轻）；形状换 [TideLampShapes]（卡 14 /
 *   hero 20 / 板钮与图标片 10 / 药丸全圆）；玻璃注入 Tide Lamp 平涂
 *   色板（奶油面 + 描边语义，零 blur / 零 lens —— 结构性失效同前六
 *   档）；组件层（玻璃面 / 底栏 / 卡 / 章节头 / 行卡）经
 *   [LocalTideLampTheme] 换潮灯观感（底色位 = 三停渐变画布）。关闭
 *   即回到现有主题 —— 回滚路径即开关本身（档位零改动，关闭态零漂移）。
 *
 * @param candyWheel ARC-021 D-4：糖果转盘（Candy Wheel）主题档 —— 与
 *   mono / cyberpunk / stompbox / tuft / posy / ember / ivory /
 *   tideLamp 经 [com.abyss.tools.core.common.ThemeFlags] 写入侧互斥
 *   （后开者胜）。开启时：动态取色短路（糖果色优先于壁纸种子色）、
 *   色板整档换 [candyWheelColorScheme]（风格卡原值：机身五选一塑料 +
 *   近黑显示窗 #16161A + 发丝线 #2E2E34 + 环色 accent + 黄 #F5D442
 *   状态唯一 + 珊瑚 #F04848 破坏性唯一 + 石墨 #3A3A3A 保存条 ——
 *   单模设备脸，明暗同值）；排版换 [CandyWheelTypography]（像素等宽
 *   三位 + 系统族小字阶，全大写硬件标签）；形状换 [CandyWheelShapes]
 *   （窗 14 / 框 18 / 行 2 / 设备 44）；玻璃注入 Candy Wheel 平涂
 *   色板（近黑窗实底，零 blur / 零 lens —— 风格卡 §7 封禁毛玻璃）；
 *   组件层经 [LocalCandyWheelTheme] + [LocalCandyWheelBody] 换糖果机
 *   观感（底色位 = 机身画布：颗粒 + 倒角 + 螺丝）。关闭即回到现有
 *   主题 —— 回滚路径即开关本身（档位零改动，关闭态零漂移）。
 * @param candyWheelBody 糖果机身五选一子档（缺省 [CandyWheelBody.CYAN]
 *   青机身）。仅 `candyWheel = true` 时生效；未知 / 损坏持久化值经
 *   [CandyWheelBody.parse] fail-closed 回落青机身（CyberpunkAccent
 *   同构先例）；机身子档经 [LocalCandyWheelBody] 单通道下发 —— 画布 /
 *   卡框 / 底栏环色与设置页机身选择器同一数据链。
 *
 *
 * 合并批次：「赛博朋克2077」与「深渊 HUD」两主题卡合并为
 *   唯一「赛博朋克2077」卡（深渊 HUD 渲染主线）—— 存量
 *   `theme_hud_enabled` 持久化键不再被读取（迁移语义：不猜旧值，回落
 *   即 `theme_cyberpunk` 开关），不发热补丁（资源随 APK 全量发布）。
 *
 * U1（M3 Expressive 改版 §4.4/§4.5）：动效从自写 tween/spring 收敛到
 * `MaterialTheme.motionScheme`（material3 1.5.0 稳定 API）—— 业务组件经
 * `MaterialTheme.motionScheme.fastSpatialSpec()` 等六个 spec 消费，物理
 * 弹簧参数（spatial 过冲 / effects 不过冲）由主题统一供给。
 * `rememberReducedMotion()` 升级为总闸：命中时降级 `MotionScheme.standard()`
 * （直切语义不变），fail-open 策略沿用（动效检测自身绝不能成为新故障源）。
 */
@Composable
fun AbyssTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    mono: Boolean = false,
    cyberpunk: Boolean = false,
    cyberpunkAccent: CyberpunkAccent = CyberpunkAccent.EYE_RED,
    stompbox: Boolean = false,
    tuft: Boolean = false,
    posy: Boolean = false,
    ember: Boolean = false,
    ivory: Boolean = false,
    tideLamp: Boolean = false,
    candyWheel: Boolean = false,
    candyWheelBody: CandyWheelBody = CandyWheelBody.CYAN,
    content: @Composable () -> Unit,
) {
    val isDark = darkTheme ?: isSystemInDarkTheme()
    // ARC-012 D-8 / ARC-014 D-2：主题档短路动态取色 —— Android 12+ 也不取
    // 壁纸色，「主题语义优先于壁纸种子色」；关闭两档时动态取色行为与现状
    // 逐字一致。mono 分支顺序在 cyberpunk 之前：互斥裁决已在写入侧保证至多
    // 一档开启，此顺序仅为持久化层被外部写入坏值时的确定性兜底。
    val effectiveDynamic = dynamicColor && !mono && !cyberpunk
    // ARC-015 D-2：stompbox 档同口径短路动态取色 —— hud_global_coverage_lint
    // C3 门禁钉死上行裁决表达式（逐字保留），档位短路在派生 val 接力：
    // 裁决语义不变仅加档（三个主题档全部优先于壁纸种子色）。
    val effectiveDynamicResolved = effectiveDynamic && !stompbox
    // ARC-016 D-2：tuft 档同口径短路动态取色 —— 派生 val 二级接力
    //（裁决语义不变仅加档，四个主题档全部优先于壁纸种子色）。
    val effectiveDynamicTuft = effectiveDynamicResolved && !tuft
    // ARC-017 D-2：posy 档同口径短路动态取色 —— 派生 val 三级接力
    //（裁决语义不变仅加档，五个主题档全部优先于壁纸种子色）。
    val effectiveDynamicPosy = effectiveDynamicTuft && !posy
    // ARC-018 D-2：ember 档同口径短路动态取色 —— 派生 val 四级接力
    //（裁决语义不变仅加档，六个主题档全部优先于壁纸种子色）。
    val effectiveDynamicEmber = effectiveDynamicPosy && !ember
    // ARC-019 D-2：ivory 档同口径短路动态取色 —— 派生 val 五级接力
    //（裁决语义不变仅加档，七个主题档全部优先于壁纸种子色）。
    val effectiveDynamicIvory = effectiveDynamicEmber && !ivory
    // ARC-020 D-2：tideLamp 档同口径短路动态取色 —— 派生 val 六级接力
    //（裁决语义不变仅加档，八个主题档全部优先于壁纸种子色）。
    val effectiveDynamicTideLamp = effectiveDynamicIvory && !tideLamp
    // ARC-021 D-2：candyWheel 档同口径短路动态取色 —— 派生 val 七级接力
    //（裁决语义不变仅加档，九个主题档全部优先于壁纸种子色）。
    val effectiveDynamicCandyWheel = effectiveDynamicTideLamp && !candyWheel
    // 合并批次：cyberpunk 档不再在本层换色板 —— 渲染主线在装配点内侧的
    // HudTheme wrapper（HUD 作用域内派生 hudColorScheme(accent) 线族色板，
    // 详见 hud/HudTheme.kt）；本层仅保留「主题语义优先于壁纸种子色」的
    // 动态取色短路（effectiveDynamic 裁决，第 22 步门禁 C3 锚点同源）。
    // N-APR-001 / D-5：色板裁决下沉至 resolveAbyssColorScheme（与快照工厂
    // 同源）；动态取色方案在本 Composable 侧预算（需要 LocalContext），
    // 分支顺序与语义与原内联 when 块逐字同构（零行为变化）。
    val themeId = AppearanceContract.themeIdOf(
        mono, cyberpunk, stompbox, tuft, posy, ember, ivory, tideLamp, candyWheel,
    )
    val dynamicScheme = if (effectiveDynamicCandyWheel && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        null
    }
    val targetScheme = resolveAbyssColorScheme(
        themeId = themeId,
        isDark = isDark,
        dynamicScheme = dynamicScheme,
        candyWheelBody = candyWheelBody,
    )
    val colorScheme = targetScheme
    // 玻璃色板：Mono 档注入中性实底色板（§4.5：无 blur / 无 lens）；赛博
    // 档（HUD 主线）不注入特化色板 —— 玻璃开关与外观参数保持用户原值，
    // HUD 作用域内由 HudGlassSpec 外观变体接管观感（AC-11 隔离裁决）；
    // 动态取色档用派生色板；其余固定明暗档色板。
    val glassPalette = when {
        mono -> AbyssGlassPalette.Mono
        // ARC-015：海报档平涂色板（玻璃结构性失效，AbyssGlassSurface 早退
        // 分支消费；精修批次迁入主题包 —— StompboxGlassPalette，色值全
        // 令牌化）。
        stompbox -> StompboxGlassPalette
        // ARC-016：毛线计数档平涂色板（同构保底注入；风格卡 §7 禁模糊 /
        // 禁透明 —— 贴纸档无玻璃语汇；精修批次迁入 TuftTallyGlassPalette）。
        tuft -> TuftTallyGlassPalette
        // ARC-017：花环月桂档平涂色板（同构保底注入；白卡靠淡紫柔影分离，
        // 风格卡 §4/§7 无玻璃语汇 —— blur / 折射 / 液滴全部让位）。
        posy -> PosyLaurelGlassPalette
        // ARC-018：余烬缎带档平涂色板（同构保底注入；风格卡的「玻璃」是
        // 白 12% 平涂 + 14% 描边〔§2〕，非液态玻璃管线 —— 真实观感由
        // AbyssGlassSurface ember 早退分支表达）。
        ember -> EmberRibbonGlassPalette
        // ARC-019：象牙潮汐档平涂色板（同构保底注入；风格卡的「玻璃」是
        // 胶囊壳白 42% 平涂 + 1pt 白 70% 描边〔§4〕，非液态玻璃管线 ——
        // 真实观感由 AbyssGlassSurface ivory 早退分支与 IvoryTideCapsule
        // 系列表达）。
        ivory -> IvoryTideGlassPalette
        // ARC-020：潮灯档平涂色板（同构保底注入；风格卡的「玻璃」是
        // 奶油面 + 1.2pt 海玻璃描边的平涂语汇〔§1「drawn with a 1.2pt
        // sea-glass outline instead of shadow」〕，非液态玻璃管线 ——
        // 真实观感由 AbyssGlassSurface tideLamp 早退分支表达）。
        tideLamp -> TideLampGlassPalette
        // ARC-021：糖果转盘档平涂色板（同构保底注入；风格卡 §7 直接
        // 封禁毛玻璃〔「Never use frosted blur」〕—— 近黑窗实底 +
        // 发丝线分层，真实观感由 AbyssGlassSurface candyWheel 早退
        // 分支表达）。
        candyWheel -> CandyWheelGlassPalette
        effectiveDynamicCandyWheel && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> derivedGlassPalette(isDark)
        else -> if (isDark) AbyssGlassPalette.Dark else AbyssGlassPalette.Light
    }
    // 动效方案（U1）：物理弹簧体系取代 duration/easing；reduced motion 总闸
    val motionScheme = if (rememberReducedMotion()) {
        MotionScheme.standard()
    } else {
        MotionScheme.expressive()
    }
    CompositionLocalProvider(
        LocalMonoTheme provides mono,
        // ARC-015 D-4：演出海报档注入通道（与 LocalMonoTheme 同构 —— 组件
        // 层据此换海报观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalStompboxTheme provides stompbox,
        // ARC-016 D-4：毛线计数档注入通道（四档同构 —— 组件层据此换
        // 贴纸观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalTuftTallyTheme provides tuft,
        // ARC-017 D-4：花环月桂档注入通道（五档同构 —— 组件层据此换
        // 贺卡观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalPosyLaurelTheme provides posy,
        // ARC-018 D-4：余烬缎带档注入通道（六档同构 —— 组件层据此换
        // 缎带观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalEmberRibbonTheme provides ember,
        // ARC-019 D-4：象牙潮汐档注入通道（七档同构 —— 组件层据此换
        // 潮汐观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalIvoryTideTheme provides ivory,
        // ARC-020 D-4：潮灯档注入通道（八档同构 —— 组件层据此换潮灯
        // 观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalTideLampTheme provides tideLamp,
        // ARC-021 D-4：糖果转盘档注入通道（九档同构 —— 组件层据此换
        // 糖果机观感，业务页零感知；动态 compositionOf 即时重组）。
        LocalCandyWheelTheme provides candyWheel,
        // ARC-021 D-4：机身子档单通道下发（画布 / 卡框 / 底栏环色与
        // 设置页机身选择器同一数据链；档外恒 CYAN 缺省）。
        LocalCandyWheelBody provides candyWheelBody,
        // 合并批次：强调色总线（随机翻转 / 展示态更新经同一 Local 下发，
        // HudTheme wrapper 消费线族分发；档外恒 EYE_RED 缺省）。
        LocalCyberpunkAccent provides if (cyberpunk) cyberpunkAccent else CyberpunkAccent.EYE_RED,
        LocalAbyssGlassPalette provides glassPalette,
        // N-UI-002 FR-002：语义间距 / 尺寸 token 注入（static —— 纯常量，
        // 不随三档切换，业务页经 LocalAbyssSpacing / LocalAbyssDimens 消费，
        // 替代散落的 dp 字面量梯度）；三档判定式与下方 LocalContentColor
        // 语义零改动。
        LocalAbyssSpacing provides AbyssSpacing,
        LocalAbyssDimens provides AbyssDimens,
        // N-UI-001 D-03：信息文字底色兼底 —— material3 的 LocalContentColor
        // 缺省是纯黑，深色 / Mono 档页面底色近黑时，未显式取色的 Text/Icon
        // 会黑底黑字近乎不可见（截图缺陷根因）。主题层统一提供 onSurface，
        // 与各页显式取色双保险；业务组件显式 color 的优先级不变。
        LocalContentColor provides colorScheme.onSurface,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            // AbyssTheme 本层保持 M3 基线；HUD 主线的等宽标题 / 标签字阶
            // 与直角阶梯由 HudTheme wrapper 在 HUD 作用域内派生，关闭态
            // 零漂移（N-UI-008 §4.2/§4.3）。
            // ARC-015 D-3 唯一例外：stompbox 档在本层整档替换排版（黑重
            // 字阶）与形状（方角阶梯）—— 海报字语汇是档位核心（风格卡
            // §3「width does the hierarchy」），不换字即不换档。
            // ARC-016 D-3 同构例外：tuft 档整档换贴纸字阶（Expanded 黑重
            // + tnum）与贴纸圆角阶梯（风格卡 §3 同源裁决）。
            // ARC-017 D-3 同构例外：posy 档整档换贺卡字阶（Baloo 2 重圆）
            // 与贺卡圆角阶梯（风格卡 §3 同源裁决 —— 「heavy rounded type」
            // 不换字即不换档）。
            // ARC-019 D-3 同构例外：ivory 档整档换衬线字阶（系统 serif
            // = 嗓音 + sans = 舞台手）与纸面方角阶梯（风格卡 §3/§5 同源
            // 裁决 —— 「The serif is the voice」不换字即不换档）。
            typography = resolveAbyssTypography(themeId),
            shapes = resolveAbyssShapes(themeId),
            content = {
                // 固定深/浅色主题也可能与系统模式相反：按真实画布亮度
                // 同步系统栏图标，避免浅色模式 + 深色画布出现黑图标。
                AbyssSystemBarIcons(colorScheme.background)
                content()
            },
        )
    }
}

/**
 * N-WP-004 · 背景平面激活时的容器半透明化（「不透明的地方太多」修复）。
 *
 * 只调整**容器填充**角色（surface 家族 / surfaceVariant / secondary·
 * tertiaryContainer / surfaceContainer 五档），文字（on*）与主色 /
 * 反色角色零改动。N-WP-005 把默认 alpha 从 0.78 收到 **0.55**：旧值
 * 透出率仅 22%，叠加蒙层后与实底几乎不可区分（用户五轮反馈「不透明
 * 的地方太多」仍复现）；0.55 下壁纸透出 45%，文字对比度由容器底色 +
 * 蒙层（可调，默认 0.1）双保险，壁纸语义优先。无背景平面时不调用
 * （视觉零变化）。这是 U2③「内容容器必须透明」层级语义的推广：
 * 容器从「不透明实底」降为「玻璃式半透」，壁纸从卡片下透出。
 */
fun ColorScheme.translucentBackdropSurfaces(alpha: Float = 0.55f): ColorScheme = copy(
    surface = surface.copy(alpha = alpha),
    surfaceVariant = surfaceVariant.copy(alpha = alpha),
    surfaceContainer = surfaceContainer.copy(alpha = alpha),
    surfaceContainerLow = surfaceContainerLow.copy(alpha = alpha),
    surfaceContainerLowest = surfaceContainerLowest.copy(alpha = alpha),
    surfaceContainerHigh = surfaceContainerHigh.copy(alpha = alpha),
    surfaceContainerHighest = surfaceContainerHighest.copy(alpha = alpha),
    secondaryContainer = secondaryContainer.copy(alpha = alpha),
    tertiaryContainer = tertiaryContainer.copy(alpha = alpha),
)
