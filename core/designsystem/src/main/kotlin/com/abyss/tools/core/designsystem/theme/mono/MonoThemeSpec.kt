// 单色（Mono）主题规格 —— ARC-012 单色档的「档位知识」归属包。
// 可玩选项「墨色」：影棚 / 石墨 / 浓墨三档底色（零色相纪律不变）。
package com.abyss.tools.core.designsystem.theme.mono

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.theme.AbyssMonoColors
import com.abyss.tools.core.designsystem.theme.AbyssShapes
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.AbyssTypography
import com.abyss.tools.core.designsystem.theme.LocalThemeOptionValues
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.ThemeOptionChoice
import com.abyss.tools.core.designsystem.theme.ThemeOptionSpec
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody

object MonoThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.MONO
    override val displayName = "单色界面"
    override val tagline = "零色相黑白灰 · 实底分割线 · LED 电平条"
    override val usesLiquidGlass = false

    /** 墨色选项：影棚（默认）/ 石墨 / 浓墨。 */
    val INK = ThemeOptionSpec(
        key = "mono_ink",
        title = "墨色",
        defaultChoiceId = "studio",
        choices = listOf(
            ThemeOptionChoice("studio", "影棚", MonoColors.Bg),
            ThemeOptionChoice("graphite", "石墨", Color(0xFF1E1E1E)),
            ThemeOptionChoice("ink", "浓墨", Color(0xFF08080A)),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(INK)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val choice = INK.choice(options)
        // 默认档 = 原方案逐角色相等（零变化）
        if (choice.id == INK.defaultChoiceId) return AbyssMonoColors
        val ink = choice.swatch ?: return AbyssMonoColors
        // #465：整条色阶由墨色派生（含 Lowest / Highest / Variant），层级不倒置
        return AbyssMonoColors.copy(
            background = ink,
            surface = lerp(ink, Color.White, 0.07f),
            surfaceContainerLowest = ink,
            surfaceContainerLow = lerp(ink, Color.White, 0.04f),
            surfaceContainer = lerp(ink, Color.White, 0.09f),
            surfaceContainerHigh = lerp(ink, Color.White, 0.12f),
            surfaceContainerHighest = lerp(ink, Color.White, 0.16f),
            surfaceVariant = lerp(ink, Color.White, 0.07f),
        )
    }

    override fun typography(): Typography = AbyssTypography

    override fun shapes(): Shapes = AbyssShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = AbyssGlassPalette.Mono

    @Composable
    override fun Preview(modifier: Modifier) {
        val scheme = colorScheme(true, null, CandyWheelBody.CYAN, LocalThemeOptionValues.current)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.background)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MonoLedStrip(level = 0.62f, cells = 8)
                Text(
                    text = "MONOCHROME",
                    style = AbyssTypography.labelSmall,
                    color = MonoColors.OnVariant,
                )
            }
            Text(text = displayName, style = AbyssTypography.titleMedium, color = Color.White)
            Text(text = "零色相 · 白线指示 · 无涟漪", style = AbyssTypography.bodySmall, color = MonoColors.OnVariant)
        }
    }
}

/**
 * 单色档专属组件 · LED 电平条：[cells] 个 6×10dp 方格按 [level] 点亮（白），
 * 未点亮格为轨道灰 —— 仪表盘 / 设置页可复用的零色相进度语汇。
 */
@Composable
fun MonoLedStrip(level: Float, modifier: Modifier = Modifier, cells: Int = 8) {
    val lit = (level.coerceIn(0f, 1f) * cells).toInt()
    Canvas(modifier = modifier.width((cells * 9).dp).height(10.dp)) {
        val cell = 6.dp.toPx()
        val gap = 3.dp.toPx()
        repeat(cells) { i ->
            drawRect(
                color = if (i < lit) MonoColors.On else MonoColors.Track,
                topLeft = Offset(i * (cell + gap), 0f),
                size = androidx.compose.ui.geometry.Size(cell, size.height),
            )
        }
    }
}
