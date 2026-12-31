// BASE（初始 / M3E 液态玻璃）主题规格 —— 唯一允许壁纸动态取色的档位。
// 色板常量仍住在 Theme.kt（appearance_scope_gate A3 钉死 BASE_*_ARGB 引用计数），
// 本规格只做「BASE 档 = 什么」的知识归属。
package com.abyss.tools.core.designsystem.theme.base

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.glass.derivedGlassPalette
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

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme = dynamicScheme ?: if (isDark) AbyssDarkColors else AbyssLightColors

    override fun typography(): Typography = AbyssTypography

    override fun shapes(): Shapes = AbyssShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette =
        if (dynamicScheme != null) {
            derivedGlassPalette(isDark)
        } else if (isDark) {
            AbyssGlassPalette.Dark
        } else {
            AbyssGlassPalette.Light
        }
}
