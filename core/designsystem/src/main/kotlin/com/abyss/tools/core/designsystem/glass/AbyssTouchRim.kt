package com.abyss.tools.core.designsystem.glass

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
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
 *  1. `intensity = touchRimIntensity(visualIndex, nearest) × touchRimPressGate(press)`
 *     —— 接近度只在触碰范围（[TOUCH_RIM_RADIUS] 个槽位）内非零；
 *  2. 高光中心按行进方向偏移到靠近图标那一侧（[touchRimCenterBias]）：
 *     偏向最近图标一侧 —— 径向光晕 + 该侧上下渐隐的短弧光（弧光另乘
 *     [touchRimArcGate]，只在按压 / 拖动中亮起，横向软边椭圆渐隐）；
 *  3. `BlendMode.Plus` 加光（Dark 底栏「energizing with light」语义），
 *     父级 `CircleShape` 已裁剪，光晕不溢出液滴胶囊；
 *  4. 颜色与 `resolveEdgeColor` / 整栏 rim 同色温；强度与
 *     `LocalGlassEdgeGlow` 总闸相乘 —— 整条边缘光链关闭时本层一并下线。
 *
 * 按压门控（液态玻璃显示异常修复）：旧实现强度只看接近度 —— 停靠态
 * （visualIndex == nearest）恒满亮，指尖早已离开仍常亮不衰，叠加 4d
 * 流光 / AGSL 高光 / 4e 描边即液滴边缘「常驻过曝光环」（对齐 iOS 原生
 * 液态玻璃：材质对触摸起响应，静止回落克制）。现乘上
 * [touchRimPressGate]：按压 / 拖动中（press→1）满亮，松手回弹窗口内
 * 衰减，停靠静止只剩 [TOUCH_RIM_REST_GLOW] 柔和底光 ——
 * 「停靠态中心柔和底光，行进中按接近度渐亮」的 FR-TOUCH-001 原始
 * 设计意图由此真正成立（旧实现停靠 = 满亮 ≠ 柔和）。
 *
 * 零耗电纪律（与 [AbyssLiquidRim] 同款硬条件）：
 *  - 不用 `infiniteTransition` / `withFrameMillis` 常驻循环；
 *  - motion 状态（visualIndex / press）只在拖动 / 按压回弹时变值，
 *    静止时 State 不写 → draw 不失效 → 零 invalidate；
 *  - 强度（strength × glow）为 0 时直接返回空 `Modifier`，连 draw 节点
 *    都不建 —— 设置页「触碰弧光强度」归零即本层整体下线。
 */

/** 触碰半径：|visualIndex - nearest| 超过它弧光全灭（只近了才亮）。 */
internal const val TOUCH_RIM_RADIUS = 0.65f

/** 弧光中心偏移上限（占液滴宽度比例）。 */
internal const val TOUCH_RIM_BIAS_FRACTION = 0.35f

/**
 * 停靠静止底光保留量（液态玻璃显示异常修复）：按压门控下限 ——
 * 松手回弹后弧光只剩该比例的柔和底光（FR-TOUCH-001「停靠态中心
 * 柔和底光」的量化落点），拖动 / 按压中线性升到满亮。
 */
internal const val TOUCH_RIM_REST_GLOW = 0.25f

/**
 * 弧光门控（液态玻璃显示异常修复 · 二轮）：弧光短带只随按压 / 拖动亮起，
 * 静止停靠一律不画 —— 停靠底光由径向光晕（[TOUCH_RIM_REST_GLOW]）独自
 * 承担。旧实现弧光与光晕共用 [touchRimPressGate] 的 0.25 静止底光，而
 * 弧光带横向是矩形硬边，静止常驻即液滴「中间两道竖线」（2026-12-14
 * 用户反馈，实测带宽恰为 0.30× 液滴宽）—— 弧光回归「触碰才亮」的
 * FR-TOUCH-001 命名语义。
 */
internal fun touchRimArcGate(press: Float): Float = press.coerceIn(0f, 1f)

/**
 * 弧光强度：指示器与最近图标的接近度 —— 停靠 1、触碰半径内线性
 * 渐变、半径外 0（纯函数，[AbyssTouchRimTest] 单测锚点）。
 */
internal fun touchRimIntensity(visualIndex: Float, nearest: Int): Float =
    (1f - abs(visualIndex - nearest) / TOUCH_RIM_RADIUS).coerceIn(0f, 1f)

/**
 * 按压门控（纯函数，[AbyssTouchRimTest] 单测锚点）：
 * `[TOUCH_RIM_REST_GLOW, 1]` 随 press 线性升满 —— 静止 0.25 柔和底光、
 * 按压 / 拖动 1.0 满亮；press 越界值实夹到 [0,1]。
 */
internal fun touchRimPressGate(press: Float): Float =
    TOUCH_RIM_REST_GLOW + (1f - TOUCH_RIM_REST_GLOW) * press.coerceIn(0f, 1f)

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
            // 按压门控：接近度 × press 档位 —— 停靠静止只乘 0.25 柔和底光，
            // 按压 / 拖动中满亮（绘制阶段读 press State，静止零 invalidate）。
            val intensity = touchRimIntensity(visual, nearest) *
                touchRimPressGate(motion.press.value)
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

            // 2) 该侧上下渐隐短弧光（横向软边根治）：窄竖带上下渐隐、
            //    左右同样渐隐至零 —— 旧实现是「竖向渐变矩形」，左右边界
            //    alpha 突变成两道硬竖线，叠加静止 REST_GLOW 常驻即用户
            //    反馈的「中间两道竖线」（液态玻璃显示异常修复 · 二轮）；
            //    且弧光只在按压 / 拖动中亮起（[touchRimArcGate]），静止
            //    停靠底光由 1) 径向光晕独自承担。被父级 CircleShape 裁剪。
            val arcGate = touchRimArcGate(motion.press.value)
            if (arcGate > 0f) {
                val arcIntensity = intensity * arcGate
                val bandWidth = w * 0.30f
                if (bandWidth > 0f && h > 0f) {
                    translate(left = cx - bandWidth / 2f) {
                        // 纵向拉伸的径向渐变：圆形梯度沿 y 轴拉成椭圆，
                        // 四周渐隐到零，矩形边界处不再有亮度台阶
                        // （pivot = Zero：以带左上角为缩放原点）。
                        scale(
                            scaleX = 1f,
                            scaleY = h / bandWidth,
                            pivot = Offset.Zero,
                        ) {
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        rimColor.copy(alpha = 0.50f * arcIntensity),
                                        Color.Transparent,
                                    ),
                                    center = Offset(bandWidth / 2f, bandWidth / 2f),
                                    radius = bandWidth / 2f,
                                ),
                                topLeft = Offset.Zero,
                                size = Size(bandWidth, bandWidth),
                                blendMode = BlendMode.Plus,
                                alpha = alpha,
                            )
                        }
                    }
                }
            }
        }
    }
}
