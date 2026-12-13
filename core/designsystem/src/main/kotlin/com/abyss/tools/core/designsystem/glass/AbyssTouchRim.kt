package com.abyss.tools.core.designsystem.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 4d-2 触碰弧光（FR-TOUCH-001）—— 指示器滑近图标时液滴边缘的触碰高光。
 *
 * 分层纪律（对齐「图标零位移 + 边缘高光」裁决）：触碰反馈只发生在玻璃
 * 材质绘制层 —— 本层画在液滴 4d 流光之上、图标层之下，图标节点零位移、
 * 零缩放、零 alpha 变化。
 *
 * 光学模型（全版本普通 paint，不碰 RuntimeShader / 模糊半径）：
 *  1. `intensity = (1 - |visualIndex - nearest| / 0.65)` —— 只在触碰
 *     范围（[TOUCH_RIM_RADIUS] 个槽位）内亮；停靠态最近距离为 0 → 中心
 *     柔和底光，行进中按接近度渐亮；
 *  2. 高光中心按行进方向偏移到靠近图标那一侧（[touchRimCenterBias]）：
 *     偏向最近图标一侧 —— 径向光晕 + 该侧上下渐隐的短弧光；
 *  3. `BlendMode.Plus` 加光（Dark 底栏「energizing with light」语义），
 *     父级 `CircleShape` 已裁剪，光晕不溢出液滴胶囊；
 *  4. 颜色与 `resolveEdgeColor` / 整栏 rim 同色温；强度与
 *     `LocalGlassEdgeGlow` 总闸相乘 —— 整条边缘光链关闭时本层一并下线。
 *
 * 零耗电纪律（与 [AbyssLiquidRim] 同款硬条件）：
 *  - 不用 `infiniteTransition` / `withFrameMillis` 常驻循环；
 *  - motion 状态只在 draw 阶段读取，静止时 State 不写 → 零 invalidate；
 *  - 强度（strength × glow）为 0 时直接返回空 `Modifier`，连 draw 节点
 *    都不建 —— 设置页「触碰弧光强度」归零即本层整体下线。
 */

/** 触碰半径：|visualIndex - nearest| 超过它弧光全灭（只近了才亮）。 */
internal const val TOUCH_RIM_RADIUS = 0.65f

/** 弧光中心偏移上限（占液滴宽度比例）。 */
internal const val TOUCH_RIM_BIAS_FRACTION = 0.35f

/**
 * 触碰弧光强度：指示器与最近图标的接近度 —— 停靠 1、触碰半径内线性
 * 渐变、半径外 0（纯函数，[AbyssTouchRimTest] 单测锚点）。
 */
internal fun touchRimIntensity(visualIndex: Float, nearest: Int): Float =
    (1f - abs(visualIndex - nearest) / TOUCH_RIM_RADIUS).coerceIn(0f, 1f)

/**
 * 弧光中心偏移（占液滴宽度比例，-0.35..0.35）：按行进方向偏向靠近
 * 图标那一侧 —— 停靠居中（柔和底光），靠近哪侧弧光就在哪侧亮起。
 */
internal fun touchRimCenterBias(visualIndex: Float, nearest: Int): Float =
    ((nearest - visualIndex) / TOUCH_RIM_RADIUS).coerceIn(-1f, 1f) * TOUCH_RIM_BIAS_FRACTION

/**
 * 触碰弧光修饰符：`strength` 取 `LocalGlassTouchRim`（0 = 整层下线），
 * `glow` 取 `LocalGlassEdgeGlow` 总闸，二者相乘为最终输出 alpha。
 */
fun Modifier.abyssTouchRim(
    motion: AbyssLiquidMotion,
    rimColor: Color,
    strength: Float,
    glow: Float,
): Modifier {
    val alpha = (strength.coerceIn(0f, 1f)) * (glow.coerceIn(0f, 1f))
    if (alpha <= 0f) return Modifier
    return drawWithCache {
        onDrawBehind {
            val visual = motion.visualIndex.value
            val nearest = visual.roundToInt().coerceIn(0, motion.itemCount - 1)
            val intensity = touchRimIntensity(visual, nearest)
            if (intensity <= 0f) return@onDrawBehind
            val bias = touchRimCenterBias(visual, nearest)
            val w = size.width
            val h = size.height
            val cx = (w * (0.5f + bias)).coerceIn(w * 0.15f, w * 0.85f)

            // 1) 径向光晕：中心随行进方向偏移，停靠态即中心柔和底光
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        rimColor.copy(alpha = 0.40f * intensity),
                        rimColor.copy(alpha = 0.08f * intensity),
                        Color.Transparent,
                    ),
                    center = Offset(cx, h * 0.5f),
                    radius = w * 0.85f,
                ),
                blendMode = BlendMode.Plus,
                alpha = alpha,
            )

            // 2) 该侧上下渐隐短弧光：窄竖带 + 竖向渐变（上下渐隐），
            //    被父级 CircleShape 裁剪成一段贴边弧光
            val bandWidth = w * 0.30f
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.5f to rimColor.copy(alpha = 0.50f * intensity),
                    1f to Color.Transparent,
                ),
                topLeft = Offset(cx - bandWidth / 2f, 0f),
                size = Size(bandWidth, h),
                blendMode = BlendMode.Plus,
                alpha = alpha,
            )
        }
    }
}
