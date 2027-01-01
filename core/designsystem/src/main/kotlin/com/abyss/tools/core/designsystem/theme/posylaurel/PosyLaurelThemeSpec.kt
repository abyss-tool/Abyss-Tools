// 花环月桂（Posy Laurel）主题规格 —— ARC-017 档位知识归属包。
// 可玩选项「缎带色」：珊瑚（默认，零变化）/ 芍药粉 / 蕨绿。
package com.abyss.tools.core.designsystem.theme.posylaurel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

object PosyLaurelThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.POSY
    override val displayName = "花环月桂"
    override val tagline = "贺卡纸面 · 淡紫柔影 · 缎带标签与圆体字"
    override val usesLiquidGlass = false

    val RIBBON = ThemeOptionSpec(
        key = "posy_ribbon",
        title = "缎带色",
        defaultChoiceId = "coral",
        choices = listOf(
            ThemeOptionChoice("coral", "珊瑚", PosyLaurelColors.Ribbon),
            ThemeOptionChoice("peony", "芍药", Color(0xFFD8468F)),
            ThemeOptionChoice("fern", "蕨绿", Color(0xFF4E9A5E)),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(RIBBON)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val base = if (isDark) PosyLaurelDarkColors else PosyLaurelLightColors
        val choice = RIBBON.choice(options)
        if (choice.id == RIBBON.defaultChoiceId) return base
        val accent = choice.swatch ?: return base
        return base.withAccentOf(accent)
    }

    override fun typography(): Typography = PosyLaurelTypography

    override fun shapes(): Shapes = PosyLaurelShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = PosyLaurelGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        PosyLaurelHeroPreview(modifier = modifier)
    }
}

/** 花环档专属组件 · 缎带标签：全圆角药丸 + 缎带色实底 + 白/墨字（按亮度）。 */
@Composable
fun PosyRibbonTag(text: String, modifier: Modifier = Modifier) {
    val ribbon = PosyLaurelThemeSpec.RIBBON.choice(LocalThemeOptionValues.current).swatch ?: PosyLaurelColors.Ribbon
    val onRibbon = if (ribbon.luminance() > 0.5f) Color(0xFF1F1D24) else Color.White
    Text(
        text = text,
        style = PosyLaurelTypography.labelMedium,
        color = onRibbon,
        modifier = modifier
            .background(ribbon, RoundedCornerShape(percent = 50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
