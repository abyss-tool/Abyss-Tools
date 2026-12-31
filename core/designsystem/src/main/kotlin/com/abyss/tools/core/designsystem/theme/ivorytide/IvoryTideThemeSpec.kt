// 象牙潮汐（Ivory Tide）主题规格 —— ARC-019 档位知识归属包。
// 可玩选项「潮水色」：听潮蓝（默认，零变化）/ 说话杏 / 闲潮米。
package com.abyss.tools.core.designsystem.theme.ivorytide

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

object IvoryTideThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.IVORY
    override val displayName = "象牙潮汐"
    override val tagline = "纸面方角 · 衬线嗓音 · 胶囊壳与潮水细线"
    override val usesLiquidGlass = false

    val TIDE = ThemeOptionSpec(
        key = "ivory_tide",
        title = "潮水色",
        defaultChoiceId = "listening",
        choices = listOf(
            ThemeOptionChoice("listening", "听潮蓝", IvoryTideColors.TideListening),
            ThemeOptionChoice("speaking", "说话杏", IvoryTideColors.TideSpeaking),
            ThemeOptionChoice("idle", "闲潮米", IvoryTideColors.TideIdle),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(TIDE)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val base = if (isDark) IvoryTideDarkColors else IvoryTideLightColors
        val choice = TIDE.choice(options)
        if (choice.id == TIDE.defaultChoiceId) return base
        val accent = choice.swatch ?: return base
        return base.withAccentOf(accent)
    }

    override fun typography(): Typography = IvoryTideTypography

    override fun shapes(): Shapes = IvoryTideShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = IvoryTideGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        IvoryTideHeroPreview(modifier = modifier)
    }
}

/**
 * 象牙档专属组件 · 潮水细线：0.8pt 横线 + 中央菱形（潮水色），衬线排版的
 * 章节分隔语汇（风格卡 §5「a 0.8pt rule with a diamond」）。
 */
@Composable
fun IvoryTideRule(modifier: Modifier = Modifier) {
    val tide = IvoryTideThemeSpec.TIDE.choice(LocalThemeOptionValues.current).swatch ?: IvoryTideColors.TideListeningDeep
    Canvas(modifier = modifier.fillMaxWidth().height(8.dp)) {
        val y = size.height / 2f
        val half = 3.dp.toPx()
        drawLine(tide, Offset(0f, y), Offset(size.width / 2f - half * 2f, y), strokeWidth = 0.8.dp.toPx())
        drawLine(tide, Offset(size.width / 2f + half * 2f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
        val cx = size.width / 2f
        val diamond = Path().apply {
            moveTo(cx, y - half)
            lineTo(cx + half, y)
            lineTo(cx, y + half)
            lineTo(cx - half, y)
            close()
        }
        drawPath(diamond, tide)
    }
}
