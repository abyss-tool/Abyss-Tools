package com.abyss.tools.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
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
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.LocalAbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.derivedGlassPalette

/**
 * 深渊色板 —— 近黑蓝底 + 冷冽青蓝主色（「深渊之光」隐喻）。
 *
 * v0.9.6：
 *  - 新增 `darkTheme: Boolean?` 参数（null = 跟随系统），支持外观三态；
 *  - 注入 [LocalAbyssGlassPalette]：浅色传 Light 白色液态玻璃色板、
 *    深色传 Dark 深渊色板，修 v0.9.5 白天模式底栏硬编码近黑 Bug。
 */

private val AbyssDarkColors = darkColorScheme(
    primary = Color(0xFF7EC8FF),
    onPrimary = Color(0xFF00293D),
    primaryContainer = Color(0xFF0E425F),
    onPrimaryContainer = Color(0xFFCBE5FF),
    secondary = Color(0xFF4FD8EB),
    onSecondary = Color(0xFF00323A),
    secondaryContainer = Color(0xFF0F454F),
    onSecondaryContainer = Color(0xFFB4EBF7),
    tertiary = Color(0xFFB9A6FF),
    onTertiary = Color(0xFF221040),
    tertiaryContainer = Color(0xFF392968),
    onTertiaryContainer = Color(0xFFDCC7FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0A0E13),
    onBackground = Color(0xFFDCE3EA),
    surface = Color(0xFF0F141B),
    onSurface = Color(0xFFDCE3EA),
    surfaceContainerLowest = Color(0xFF090D12),
    surfaceContainerLow = Color(0xFF12171E),
    surfaceContainer = Color(0xFF161C24),
    surfaceContainerHigh = Color(0xFF1C242E),
    surfaceContainerHighest = Color(0xFF27303C),
    surfaceVariant = Color(0xFF1A222D),
    onSurfaceVariant = Color(0xFFB3C0CF),
    outline = Color(0xFF5A6B7D),
    outlineVariant = Color(0xFF2C3743),
    inverseSurface = Color(0xFFDCE3EA),
    inverseOnSurface = Color(0xFF12161C),
    inversePrimary = Color(0xFF1E5F86),
)

private val AbyssLightColors = lightColorScheme(
    primary = Color(0xFF1E5F86),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCBE5FF),
    onPrimaryContainer = Color(0xFF001E2E),
    secondary = Color(0xFF0F6B7A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFB4EBF7),
    onSecondaryContainer = Color(0xFF002027),
    tertiary = Color(0xFF5A43A5),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCC7FF),
    onTertiaryContainer = Color(0xFF17005E),
    error = Color(0xFF93000A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7FAFE),
    onBackground = Color(0xFF101418),
    surface = Color(0xFFFDFCFF),
    onSurface = Color(0xFF101418),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F5FA),
    surfaceContainer = Color(0xFFEAF0F6),
    surfaceContainerHigh = Color(0xFFE4EBF2),
    surfaceContainerHighest = Color(0xFFDEE6EE),
    surfaceVariant = Color(0xFFDEE8F1),
    onSurfaceVariant = Color(0xFF41484F),
    outline = Color(0xFF717881),
    outlineVariant = Color(0xFFC1C7CF),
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

/**
 * ARC-012 D-8：单色（Mono）主题档开关的 CompositionLocal —— 由
 * [AbyssTheme] 注入，组件层（玻璃底栏 / ChipTone / 骨架屏）据此切换
 * 中性映射，业务页零感知。动态（compositionOf）而非 static：设置页
 * 切换开关时整棵树即时重组，不残留旧档色彩。
 */
val LocalMonoTheme = compositionLocalOf { false }

/**
 * 深渊主题（v0.9.6：注入玻璃色板 + 支持外观三态；U1：动效 token 主题化）。
 *
 * @param darkTheme 深浅色：`true`=深色、`false`=浅色、`null`=跟随系统。
 * @param dynamicColor Android 12+ 且用户开启「跟随壁纸取色」时启用 Material You；
 *   玻璃色板同时按动态色派生，保持玻璃质感不丢失主题主色。
 * @param mono ARC-012 D-8：单色主题档（默认关闭，设置页「界面」分区可切）。
 *   开启时 `dynamicColor` 强制失效（零色相优先于壁纸种子色），M3 色板换
 *   [AbyssMonoColors]（全中性 role），玻璃注入 Mono 色板（无 blur / lens，
 *   §4.5）；关闭即回到现有 M3E 玻璃主题 —— 回滚路径即开关本身。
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
    content: @Composable () -> Unit,
) {
    val isDark = darkTheme ?: isSystemInDarkTheme()
    // ARC-012 D-8：Mono 档短路动态取色 —— Android 12+ 也不取壁纸色，
    // 「零彩色」目标优先；关闭 Mono 档时动态取色行为与现状逐字一致。
    val effectiveDynamic = dynamicColor && !mono
    val colorScheme = when {
        mono -> AbyssMonoColors
        effectiveDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> if (isDark) AbyssDarkColors else AbyssLightColors
    }
    // 玻璃色板：Mono 档注入中性实底色板（§4.5：无 blur / 无 lens）；
    // 动态取色档用派生色板；其余固定明暗档色板
    val glassPalette = when {
        mono -> AbyssGlassPalette.Mono
        effectiveDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> derivedGlassPalette(isDark)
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
            typography = AbyssTypography,
            shapes = AbyssShapes,
            content = content,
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
