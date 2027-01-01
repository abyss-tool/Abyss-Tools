// 演出海报（Stompbox Gig）主题规格 —— ARC-015 档位知识归属包。
// 可玩选项「海报主色」：钴蓝（默认，零变化）/ 番茄红 / 墨黑 —— 只重着色
// primary / tertiary 两族，纸面与墨字不变。
package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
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
import kotlin.math.cos
import kotlin.math.sin

object StompboxThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.STOMPBOX
    override val displayName = "演出海报"
    override val tagline = "黑重宽字距 · 墨描边硬投影 · 旋钮与脚踏语汇"
    override val usesLiquidGlass = false

    val POSTER = ThemeOptionSpec(
        key = "stompbox_poster",
        title = "海报主色",
        defaultChoiceId = "default",
        choices = listOf(
            // #464：默认项 = 方案原值（primary 为墨色），标签如实为「原版」
            ThemeOptionChoice("default", "原版", StompboxColors.Yellow),
            ThemeOptionChoice("tomato", "番茄", StompboxColors.Tomato),
            ThemeOptionChoice("ink", "墨黑", StompboxColors.Ink),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(POSTER)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme {
        val base = if (isDark) StompboxDarkColors else StompboxLightColors
        val choice = POSTER.choice(options)
        // 默认档 = 方案原值（零行为变化）；其余候选项经单色强调落板。
        if (choice.id == POSTER.defaultChoiceId) return base
        val accent = choice.swatch ?: return base
        return base.withAccentOf(accent)
    }

    override fun typography(): Typography = StompboxTypography

    override fun shapes(): Shapes = StompboxShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = StompboxGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        StompboxPosterPreview(modifier = modifier)
    }
}

/**
 * 海报档专属组件 · 旋钮读数：[value] 0..1 映射为 -135°..135° 的指针角，
 * 墨描边 + 荧光黄指针 + 5dp 硬投影（风格卡 §6 直切语义，无渐变）。
 */
@Composable
fun StompboxKnob(value: Float, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 48.dp) {
    val scheme = androidx.compose.material3.MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(size)
            .stompboxHardShadow(CircleShape)
            .clip(CircleShape)
            .background(StompboxColors.Surface)
            .padding(2.dp)
            .clip(CircleShape)
            .background(scheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size - 8.dp)) {
            val angle = Math.toRadians((-135f + value.coerceIn(0f, 1f) * 270f).toDouble())
            val r = this.size.minDimension / 2f
            val start = Offset(center.x + (r * 0.25f * cos(angle)).toFloat(), center.y + (r * 0.25f * sin(angle)).toFloat())
            val end = Offset(center.x + (r * 0.9f * cos(angle)).toFloat(), center.y + (r * 0.9f * sin(angle)).toFloat())
            drawLine(StompboxColors.Yellow, start, end, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
