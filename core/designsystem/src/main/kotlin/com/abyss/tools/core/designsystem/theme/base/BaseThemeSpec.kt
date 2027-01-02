// BASE（初始 / M3E 液态玻璃）主题规格 —— 唯一允许壁纸动态取色的档位。
// 色板常量仍住在 Theme.kt（appearance_scope_gate A3 钉死 BASE_*_ARGB 引用计数），
// 本规格只做「BASE 档 = 什么」的知识归属。
package com.abyss.tools.core.designsystem.theme.base

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.designsystem.theme.AbyssDarkColors
import com.abyss.tools.core.designsystem.theme.AbyssLightColors
import com.abyss.tools.core.designsystem.theme.AbyssShapes
import com.abyss.tools.core.designsystem.theme.AbyssTypography
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody

object BaseThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.BASE
    override val displayName = "初始主题"
    override val tagline = "M3E 液态玻璃 · 壁纸透光 · 支持动态取色"
    override val usesLiquidGlass = true
    override val allowsDynamicColor = true

    /** LG-ACC-001：强调色选项（经典 = BASE 原色板）。 */
    override val options get() = listOf(
        BaseAccentScheme.option(AppearanceContract.BASE_LIGHT_ARGB.getValue("primary")),
    )

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
        // LG-ACC-001：初始主题强调色（仅固定色板档生效；动态取色档由壁纸做主，不叠加）。
    ): ColorScheme {
        val base = if (isDark) AbyssDarkColors else AbyssLightColors
        if (dynamicScheme != null) return dynamicScheme
        return BaseAccentScheme.resolve(options, isDark, base, AppearanceContract.BASE_LIGHT_ARGB.getValue("primary"))
    }

    override fun typography(): Typography = AbyssTypography

    override fun shapes(): Shapes = AbyssShapes

    // 动态取色档的派生色板是 @Composable（读 MaterialTheme），由宿主 AbyssTheme
    // 在 dynamicScheme 非空时直接派生；本方法只负责固定明暗档。
    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette =
        if (isDark) AbyssGlassPalette.Dark else AbyssGlassPalette.Light
}
