// 毛线计数（Tuft Tally）主题规格 —— ARC-016 档位知识归属包。
// 可玩选项「毛线色」：火焰橙（默认，零变化）/ 薄荷绿 / 奶油黄。
package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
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

object TuftTallyThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.TUFT
    override val displayName = "毛线计数"
    override val tagline = "贴纸胶囊 · 深红描边 · 实心投影边 · 缝线分隔"
    override val usesLiquidGlass = false

    val YARN = ThemeOptionSpec(
        key = "tuft_yarn",
        title = "毛线色",
        defaultChoiceId = "flame",
        choices = listOf(
            ThemeOptionChoice("flame", "火焰橙", TuftTallyColors.Flame),
            ThemeOptionChoice("mint", "薄荷绿", Color(0xFF2BB59A)),
            ThemeOptionChoice("butter", "奶油黄", Color(0xFFF2BD2E)),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(YARN)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val base = if (isDark) TuftTallyDarkColors else TuftTallyLightColors
        val choice = YARN.choice(options)
        if (choice.id == YARN.defaultChoiceId) return base
        val accent = choice.swatch ?: return base
        return base.withAccentOf(accent)
    }

    override fun typography(): Typography = TuftTallyTypography

    override fun shapes(): Shapes = TuftTallyShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = TuftTallyGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        TuftTallyHeroPreview(modifier = modifier)
    }
}

/** 当前毛线色（选项值驱动；档外为默认火焰橙）。 */
@Composable
fun tuftYarnColor(): Color =
    TuftTallyThemeSpec.YARN.choice(LocalThemeOptionValues.current).swatch ?: TuftTallyColors.Flame

/**
 * 毛线档专属组件 · 缝线分隔：虚线针脚 + 两端圆结（毛线色），替代实线分隔；
 * [dash] 8dp 针脚 / 5dp 间隔，1.5dp 线宽（风格卡 §5「stitched dividers」）。
 */
@Composable
fun TuftStitchDivider(modifier: Modifier = Modifier, thickness: Dp = 1.5.dp) {
    val yarn = tuftYarnColor()
    val density = LocalDensity.current
    Canvas(modifier = modifier.fillMaxWidth().height(6.dp)) {
        val y = size.height / 2f
        val stroke = thickness.toPx()
        val dash = 8.dp.toPx()
        val gap = 5.dp.toPx()
        var x = 0f
        while (x < size.width) {
            val end = (x + dash).coerceAtMost(size.width)
            drawLine(yarn, Offset(x, y), Offset(end, y), strokeWidth = stroke, cap = StrokeCap.Round)
            x = end + gap
        }
        drawCircle(yarn, radius = with(density) { 2.dp.toPx() }, center = Offset(2.dp.toPx(), y))
        drawCircle(yarn, radius = with(density) { 2.dp.toPx() }, center = Offset(size.width - 2.dp.toPx(), y))
    }
}
