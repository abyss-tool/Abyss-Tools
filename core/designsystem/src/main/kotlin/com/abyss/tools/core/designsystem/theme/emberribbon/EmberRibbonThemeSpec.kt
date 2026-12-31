// 余烬缎带（Ember Ribbon）主题规格 —— ARC-018 档位知识归属包。
// 可玩选项「余烬色」：琥珀（默认，零变化）/ 珊瑚红 / 苔绿。
package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

object EmberRibbonThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.EMBER
    override val displayName = "余烬缎带"
    override val tagline = "近黑炭底 · 琥珀缎带 · 细描边与余烬点阵"
    override val usesLiquidGlass = false

    val TINT = ThemeOptionSpec(
        key = "ember_tint",
        title = "余烬色",
        defaultChoiceId = "amber",
        choices = listOf(
            ThemeOptionChoice("amber", "琥珀", EmberRibbonColors.Orange),
            ThemeOptionChoice("rose", "珊瑚红", EmberRibbonColors.Coral),
            ThemeOptionChoice("moss", "苔绿", Color(0xFF9BB544)),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(TINT)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val base = if (isDark) EmberRibbonDarkColors else EmberRibbonLightColors
        val choice = TINT.choice(options)
        if (choice.id == TINT.defaultChoiceId) return base
        val accent = choice.swatch ?: return base
        return base.withAccentOf(accent)
    }

    override fun typography(): Typography = EmberRibbonTypography

    override fun shapes(): Shapes = EmberRibbonShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = EmberRibbonGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        EmberRibbonHeroPreview(modifier = modifier)
    }
}

/** 当前余烬色（选项值驱动；档外为默认琥珀）。 */
@Composable
fun emberTintColor(): Color =
    EmberRibbonThemeSpec.TINT.choice(LocalThemeOptionValues.current).swatch ?: EmberRibbonColors.Orange

/**
 * 余烬档专属组件 · 余烬点阵：[count] 颗 6dp 圆点按序渐次变暗（100% → 25%），
 * 余烬色实底 —— 列表尾部 / 卡片脚注的「火渐熄」语汇。
 */
@Composable
fun EmberSparkRow(count: Int, modifier: Modifier = Modifier) {
    val tint = emberTintColor()
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count.coerceIn(1, 12)) { i ->
            val fraction = 1f - (i.toFloat() / count.coerceAtLeast(2)) * 0.75f
            androidx.compose.foundation.layout.Box(
                Modifier
                    .size(if (i == 0) 8.dp else 6.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = fraction)),
            )
        }
    }
}
