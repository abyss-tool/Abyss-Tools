// 赛博朋克2077（深渊 HUD 主线）主题规格 —— ARC-014 / N-UI-008 合并批次的
// 「档位知识」归属包。色板本体仍由装配点内侧的 HudTheme wrapper 派生
//（hudColorScheme(accent) 线族分发），本规格在 AbyssTheme 层只提供兜底方案。
package com.abyss.tools.core.designsystem.theme.cyberpunk

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.theme.AbyssDarkColors
import com.abyss.tools.core.designsystem.theme.AbyssLightColors
import com.abyss.tools.core.designsystem.theme.AbyssShapes
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.AbyssTypography
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkAccent
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.designsystem.theme.hud.HudCyberpunkSpecimen

object CyberpunkThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.CYBERPUNK
    override val displayName = "赛博朋克2077"
    override val tagline = "深渊 HUD · 结构线栅格 · 随机界面换装强调色"
    override val usesLiquidGlass = false

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme = if (isDark) AbyssDarkColors else AbyssLightColors

    override fun typography(): Typography = AbyssTypography

    override fun shapes(): Shapes = AbyssShapes

    // HUD 作用域内由 HudGlassSpec 外观变体接管；此处仅保底（与旧 when 分支同构）。
    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette =
        if (isDark) AbyssGlassPalette.Dark else AbyssGlassPalette.Light

    @Composable
    override fun Preview(modifier: Modifier) {
        HudCyberpunkSpecimen(accent = LocalCyberpunkAccent.current)
    }
}
