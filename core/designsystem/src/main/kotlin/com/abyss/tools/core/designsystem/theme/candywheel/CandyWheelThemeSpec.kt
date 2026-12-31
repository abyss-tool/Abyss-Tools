// 糖果转盘（Candy Wheel）主题规格 —— ARC-021 档位知识归属包。
// 机身子档（theme_candy_wheel_body）沿用既有持久化键；本规格新增可玩选项
// 「挂饰」：闪星（默认）/ 珍珠 / 铬环 —— 预览与设置页试玩区消费。
package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.designsystem.glass.AbyssGlassPalette
import com.abyss.tools.core.designsystem.theme.AbyssThemeSpec
import com.abyss.tools.core.designsystem.theme.LocalThemeOptionValues
import com.abyss.tools.core.designsystem.theme.ThemeOptionChoice
import com.abyss.tools.core.designsystem.theme.ThemeOptionSpec
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues

object CandyWheelThemeSpec : AbyssThemeSpec {
    override val id = AppearanceThemeId.CANDYWHEEL
    override val displayName = "糖果转盘"
    override val tagline = "糖果塑料机身 · 近黑显示窗 · 像素字与 200pt 控制环"
    override val usesLiquidGlass = false

    val CHARM = ThemeOptionSpec(
        key = "candy_charm",
        title = "角落挂饰",
        defaultChoiceId = "sparkle",
        choices = listOf(
            ThemeOptionChoice("sparkle", "闪星", Color(0xFFF5D442)),
            ThemeOptionChoice("pearl", "珍珠", Color(0xFFF4F1EC)),
            ThemeOptionChoice("chrome", "铬环", Color(0xFFD8DADD)),
        ),
    )

    override val options: List<ThemeOptionSpec> = listOf(CHARM)

    override fun colorScheme(
        isDark: Boolean,
        dynamicScheme: ColorScheme?,
        candyWheelBody: CandyWheelBody,
        options: ThemeOptionValues,
    ): ColorScheme = candyWheelColorScheme(candyWheelBody)

    override fun typography(): Typography = CandyWheelTypography

    override fun shapes(): Shapes = CandyWheelShapes

    override fun glassPalette(isDark: Boolean, dynamicScheme: ColorScheme?): AbyssGlassPalette = CandyWheelGlassPalette

    @Composable
    override fun Preview(modifier: Modifier) {
        val body = LocalCandyWheelBody.current
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(body.color)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CandyWheelCharm(size = 18.dp)
                Text(text = "UNWIND", style = CandyWheelTypography.titleMedium, color = Color.White)
            }
            // 近黑显示窗：眉标 + 像素大字 + 三格电平
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CandyWheelColors.Window)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = "SCENES", style = CandyWheelTypography.labelSmall, color = CandyWheelColors.WindowSecondary)
                Text(text = "GUNMETAL", style = CandyWheelTypography.titleLarge, color = CandyWheelColors.WindowText)
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(8) { i ->
                        Box(
                            Modifier
                                .size(width = 8.dp, height = 5.dp)
                                .background(if (i < 5) body.tint else CandyWheelColors.WindowHairline),
                        )
                    }
                }
            }
        }
    }
}

/** 糖果转盘档专属组件 · 角落挂饰：闪星 / 珍珠 / 铬环（随「挂饰」选项）。 */
@Composable
fun CandyWheelCharm(modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val charm = CandyWheelThemeSpec.CHARM.choice(LocalThemeOptionValues.current).id
    val color = CandyWheelThemeSpec.CHARM.choice(LocalThemeOptionValues.current).swatch ?: Color(0xFFF5D442)
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        when (charm) {
            "pearl" -> drawCircle(Brush.radialGradient(listOf(Color.White, color, color.copy(alpha = 0.7f))), radius = r)
            "chrome" -> drawCircle(
                Brush.sweepGradient(listOf(Color(0xFFF7F8FA), Color(0xFF9AA0A6), Color(0xFFF7F8FA), Color(0xFFB8BCC2), Color(0xFFF7F8FA))),
                radius = r * 0.9f,
                style = Stroke(width = r * 0.35f),
            )
            else -> {
                val path = Path()
                val cx = center.x
                val cy = center.y
                val inner = r * 0.38f
                for (i in 0 until 8) {
                    val angle = Math.toRadians((i * 45f).toDouble())
                    val rad = if (i % 2 == 0) r else inner
                    val x = cx + (rad * kotlin.math.cos(angle)).toFloat()
                    val y = cy + (rad * kotlin.math.sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, color)
                drawCircle(Color.White.copy(alpha = 0.7f), radius = r * 0.18f, center = Offset(cx, cy))
            }
        }
    }
}
