// 潮灯（Tide Lamp）主题规格 —— ARC-020 档位知识归属包。
// 可玩选项「灯色」：琥珀（默认，零变化）/ 海玻璃青 / 潮粉。
package com.abyss.tools.core.designsystem.theme.tidelamp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.LocalThemeOptionValues
import com.abyss.tools.core.designsystem.theme.ThemeOptionChoice
import com.abyss.tools.core.designsystem.theme.ThemeOptionSpec
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.designsystem.theme.withAccentOf

object TideLampThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.TIDELAMP
    override val displayName = "潮灯"
    override val tagline = "奶油灯壳 · 海玻璃描边 · 琥珀灯晕与石板按钮"
    override val usesLiquidGlass = false

    val GLOW = ThemeOptionSpec(
        key = "tide_lamp_glow",
        title = "灯色",
        defaultChoiceId = "amber",
        choices = listOf(
            ThemeOptionChoice("amber", "琥珀", TideLampColors.LampGlow),
            ThemeOptionChoice("sea", "海玻璃", Color(0xFF8FE3D9)),
            ThemeOptionChoice("rose", "潮粉", Color(0xFFF7B9C4)),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(GLOW)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val base = if (isDark) TideLampDarkColors else TideLampLightColors
        val choice = GLOW.choice(options)
        if (choice.id == GLOW.defaultChoiceId) return base
        val accent = choice.swatch ?: return base
        return base.withAccentOf(accent)
    }

    override fun typography(): Typography = TideLampTypography

    override fun shapes(): Shapes = TideLampShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = TideLampGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        TideLampHeroPreview(modifier = modifier)
    }
}

/** 当前灯色（选项值驱动；档外为默认琥珀）。 */
@Composable
fun tideLampGlowColor(): Color =
    TideLampThemeSpec.GLOW.choice(LocalThemeOptionValues.current).swatch ?: TideLampColors.LampGlow

/**
 * 潮灯档专属组件 · 灯晕点：[on] 时灯色实心 + 2.2× 径向灯晕，熄灭时为
 * 奶油壳灰点 —— 状态指示 / 开关行的「灯亮了」语汇（风格卡 §4）。
 */
@Composable
fun TideLampGlowDot(on: Boolean, modifier: Modifier = Modifier, radius: Dp = 6.dp) {
    val glow = tideLampGlowColor()
    Canvas(modifier = modifier.size(radius * 4)) {
        val r = radius.toPx()
        if (on) {
            drawCircle(Brush.radialGradient(colors = listOf(glow.copy(alpha = 0.55f), Color.Transparent)), radius = r * 2.2f)
            drawCircle(glow, radius = r)
        } else {
            drawCircle(TideLampColors.Ink.copy(alpha = 0.18f), radius = r)
        }
        // 灯丝高光（熄灭态不画）
        if (on) drawCircle(Color.White.copy(alpha = 0.6f), radius = r * 0.3f, center = Offset(center.x - r * 0.25f, center.y - r * 0.25f))
    }
}
