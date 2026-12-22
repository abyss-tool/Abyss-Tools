package com.abyss.tools.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-013 液态透镜 —— 几何 / 弹簧纯函数参数契约单测（纯 JVM，无 GPU
 * 管线；与 [AbyssLiquidMotionTest] 分工：那边钉运动状态机在逐帧时钟下的
 * 行为，这边钉绘制期逐帧调用的纯算术）。
 *
 * 诚实边界：透镜的**渲染观感**需真机 GPU（QA-003 通道）；本测试钉死的是：
 *  1. 静止 = 恰一槽宽（既有 56dp × 槽宽液滴几何零回归）；
 *  2. 拉伸 = 前缘与尾缘之间，左右对称；
 *  3. 可见滞后钳制在 [MAX_LENS_LAG_SLOTS]（胶囊最长 1.5 槽宽 —— N-UI-013
 *     修订：2026-12-23 用户反馈「太长」，上限 1 槽收紧为半槽）；
 *  4. 尾缘锚点 / 拉伸量 / 方向 / 缩放的数学与越界实夹；
 *  5. 交接覆盖度与基础层互补；
 *  6. 弹簧档位数值锚定（弹动开关 = 哪几个数字）。
 */
class LiquidLensGeometryTest {

    private val pad = 10f
    private val slot = 70f
    private val stride = 74f

    // ── 1. 静止几何 ───────────────────────────────────────────────────

    @Test
    fun `lens at rest is exactly one slot wide`() {
        (0..3).forEach { index ->
            val edges = resolveLensEdges(index.toFloat(), index.toFloat(), pad, slot, stride)
            assertEquals("左缘 = 内边距 + 槽位步长 × 索引", pad + index * stride, edges.left, 1e-4f)
            assertEquals("右缘 = 左缘 + 槽宽", pad + index * stride + slot, edges.right, 1e-4f)
        }
    }

    // ── 2. 拉伸几何 ───────────────────────────────────────────────────

    @Test
    fun `lens stretches from trailing slot to leading slot`() {
        // 向右：尾根在第 1 槽，前缘到 1.4（未触上限）—— 胶囊横跨 [1, 1.4 + 槽宽]
        val edges = resolveLensEdges(leading = 1.4f, trailing = 1f, padPx = pad, slotPx = slot, stridePx = stride)
        assertEquals(pad + 1 * stride, edges.left, 1e-4f)
        assertEquals(pad + 1.4f * stride + slot, edges.right, 1e-4f)
        // 恰在上限（滞后 = 半槽）时钳制与自由解析同值 —— 上限边界不突变
        val atCap = resolveLensEdges(leading = 1.5f, trailing = 1f, padPx = pad, slotPx = slot, stridePx = stride)
        assertEquals(pad + 1 * stride, atCap.left, 1e-4f)
        assertEquals(pad + 1.5f * stride + slot, atCap.right, 1e-4f)
    }

    @Test
    fun `lens stretch is symmetric when heading left`() {
        // 向左：前缘 0.6，尾根在第 1 槽 —— 胶囊横跨 [0.6, 1 + 槽宽]
        val edges = resolveLensEdges(leading = 0.6f, trailing = 1f, padPx = pad, slotPx = slot, stridePx = stride)
        assertEquals(pad + 0.6f * stride, edges.left, 1e-4f)
        assertEquals(pad + 1 * stride + slot, edges.right, 1e-4f)
    }

    // ── 3. 可见滞后钳制 ───────────────────────────────────────────────

    @Test
    fun `visible lag is capped at half a slot`() {
        // 0 → 3.2 的长距离切换：尾缘只许落后半个槽位 —— 胶囊 [2.7, 3.2 + 槽宽]
        val edges = resolveLensEdges(leading = 3.2f, trailing = 0f, padPx = pad, slotPx = slot, stridePx = stride)
        assertEquals(pad + 2.7f * stride, edges.left, 1e-4f)
        assertEquals(pad + 3.2f * stride + slot, edges.right, 1e-4f)
        // 向左同理
        val left = resolveLensEdges(leading = 0f, trailing = 3f, padPx = pad, slotPx = slot, stridePx = stride)
        assertEquals(pad, left.left, 1e-4f)
        assertEquals(pad + 0.5f * stride + slot, left.right, 1e-4f)
    }

    @Test
    fun `lens width never exceeds two slots plus spacing over the whole domain`() {
        // 不变式：宽 ∈ [槽宽, 槽宽 + 上限滞后 × 步长]，且左缘恒在右缘左侧
        for (li in 0..40) {
            for (ti in 0..40) {
                val leading = li / 10f
                val trailing = ti / 10f
                val edges = resolveLensEdges(leading, trailing, pad, slot, stride)
                val width = edges.right - edges.left
                assertTrue("宽 $width 下限", width >= slot - 1e-3f)
                assertTrue("宽 $width 上限", width <= slot + MAX_LENS_LAG_SLOTS * stride + 1e-3f)
                assertTrue("左缘不越右缘", edges.left <= edges.right + 1e-3f)
            }
        }
    }

    // ── 4. 锚点 / 拉伸量 / 方向 / 缩放 ────────────────────────────────

    @Test
    fun `trail anchor is the rounded leading slot and clamped`() {
        assertEquals(0f, resolveTrailAnchor(0.49f, 4), 1e-6f)
        // 过中点即让位到新槽（iOS「过中点吸附」）
        assertEquals(1f, resolveTrailAnchor(0.5f, 4), 1e-6f)
        assertEquals(1f, resolveTrailAnchor(1.2f, 4), 1e-6f)
        // 越界实夹
        assertEquals(0f, resolveTrailAnchor(-2f, 4), 1e-6f)
        assertEquals(3f, resolveTrailAnchor(9f, 4), 1e-6f)
        assertEquals(0f, resolveTrailAnchor(0f, 0), 1e-6f)
    }

    @Test
    fun `span norm saturates at the lag cap`() {
        assertEquals(0f, resolveLensSpanNorm(2f, 2f), 1e-6f)
        // 上限 = 半槽：滞后 0.3 槽 → 归一化 0.6
        assertEquals(0.6f, resolveLensSpanNorm(2.3f, 2f), 1e-6f)
        assertEquals(0.6f, resolveLensSpanNorm(2f, 2.3f), 1e-6f)
        assertEquals(1f, resolveLensSpanNorm(3f, 2f), 1e-6f)
        // 超出上限的滞后在可见面上已钳住 —— 归一化饱和在 1
        assertEquals(1f, resolveLensSpanNorm(3f, 0f), 1e-6f)
    }

    @Test
    fun `direction follows the leading edge`() {
        assertEquals(1f, resolveLensDirection(2.5f, 2f), 1e-6f)
        assertEquals(-1f, resolveLensDirection(1.5f, 2f), 1e-6f)
        assertEquals(0f, resolveLensDirection(2f, 2f), 1e-6f)
    }

    @Test
    fun `scale is identity at rest`() {
        val scale = resolveLensScale(press = 0f, deform = 0f, deformAmplitude = 0.10f, spanNorm = 0f)
        assertEquals(1f, scale.scaleX, 1e-6f)
        assertEquals(1f, scale.scaleY, 1e-6f)
    }

    @Test
    fun `press inflates both axes equally`() {
        val scale = resolveLensScale(press = 1f, deform = 0f, deformAmplitude = 0.10f, spanNorm = 0f)
        assertEquals(1f + LENS_PRESS_BULB, scale.scaleX, 1e-6f)
        assertEquals(1f + LENS_PRESS_BULB, scale.scaleY, 1e-6f)
    }

    @Test
    fun `stretch thins the lens vertically only`() {
        val scale = resolveLensScale(press = 0f, deform = 0f, deformAmplitude = 0.10f, spanNorm = 1f)
        assertEquals(1f, scale.scaleX, 1e-6f)
        assertEquals(1f - LENS_STRETCH_THIN, scale.scaleY, 1e-6f)
    }

    @Test
    fun `long press deform stretches wide and thins`() {
        val scale = resolveLensScale(press = 0f, deform = 1f, deformAmplitude = 0.20f, spanNorm = 0f)
        assertEquals(1.20f, scale.scaleX, 1e-6f)
        assertEquals(1f - 0.20f * LENS_DEFORM_THIN_RATIO, scale.scaleY, 1e-6f)
        // 形变幅度 0 = 功能关闭（设置页滑杆归零）
        val off = resolveLensScale(press = 0f, deform = 1f, deformAmplitude = 0f, spanNorm = 0f)
        assertEquals(1f, off.scaleX, 1e-6f)
        assertEquals(1f, off.scaleY, 1e-6f)
    }

    @Test
    fun `scale clamps out-of-range inputs`() {
        // Animatable 防御性契约：press / deform 越界、幅度越界都不发散
        val scale = resolveLensScale(press = 1.7f, deform = 1.9f, deformAmplitude = 0.9f, spanNorm = 3f)
        val bulb = 1f + LENS_PRESS_BULB
        assertEquals(bulb * 1.25f, scale.scaleX, 1e-6f)
        assertEquals(bulb * (1f - 0.25f * LENS_DEFORM_THIN_RATIO) * (1f - LENS_STRETCH_THIN), scale.scaleY, 1e-6f)
        val negative = resolveLensScale(press = -0.5f, deform = -1f, deformAmplitude = -1f, spanNorm = -1f)
        assertEquals(1f, negative.scaleX, 1e-6f)
        assertEquals(1f, negative.scaleY, 1e-6f)
    }

    // ── 5. 交接覆盖度 ─────────────────────────────────────────────────

    @Test
    fun `handoff alpha is full under the lens and zero outside the soft margin`() {
        val center1 = pad + 1 * stride + slot / 2f
        // 停靠第 1 槽：槽位中心在透镜跨度内 → 取景窗满显
        assertEquals(1f, resolveLensHandoffAlpha(1f, 1f, center1, pad, slot, stride), 1e-5f)
        // 第 0 槽中心距透镜左缘 = 步长（74px）> 软边 0.25 × 74 → 0
        val center0 = pad + 0 * stride + slot / 2f
        assertEquals(0f, resolveLensHandoffAlpha(1f, 1f, center0, pad, slot, stride), 1e-5f)
        // 半槽上限（N-UI-013 修订）：从第 1 槽向第 0 槽拉伸最多滞后半槽 —— 第 0
        // 槽中心只进软边（部分覆盖），不再被满覆盖
        val partial = resolveLensHandoffAlpha(1f, 0f, center0, pad, slot, stride)
        assertTrue("部分覆盖 < 1（实际 $partial）", partial < 1f)
        assertTrue("仍在软边内 > 0.5（实际 $partial）", partial > 0.5f)
        // 覆盖度随跨度单调：未触上限的拉伸覆盖更少
        assertTrue(
            resolveLensHandoffAlpha(1f, 0.7f, center0, pad, slot, stride) < partial,
        )
    }

    @Test
    fun `handoff alpha ramps linearly across the soft margin`() {
        // 槽位中心恰在透镜左缘 → 1；离开半格软边 → 0.5；离开一整格软边 → 0
        val edges = resolveLensEdges(1f, 1f, pad, slot, stride)
        val atEdge = edges.left
        val margin = stride * LENS_HANDOFF_SOFT_SLOTS
        assertEquals(1f, resolveLensHandoffAlpha(1f, 1f, atEdge, pad, slot, stride), 1e-5f)
        assertEquals(
            0.5f,
            resolveLensHandoffAlpha(1f, 1f, atEdge - margin / 2f, pad, slot, stride),
            1e-4f,
        )
        assertEquals(0f, resolveLensHandoffAlpha(1f, 1f, atEdge - margin, pad, slot, stride), 1e-4f)
    }

    @Test
    fun `handoff alpha stays within unit range across the drag span`() {
        for (i in 0..130) {
            val leading = i / 10f
            val trailing = (130 - i) / 10f
            val center = pad + 2 * stride + slot / 2f
            val alpha = resolveLensHandoffAlpha(leading, trailing, center, pad, slot, stride)
            assertTrue("覆盖度 ∈ [0,1]：leading=$leading trailing=$trailing alpha=$alpha", alpha in 0f..1f)
        }
    }

    // ── 6. 弹簧档位锚点 ────────────────────────────────────────────────

    @Test
    fun `lead spring keeps the shipped settle feel in both bounce modes`() {
        // 平稳档 = N-UI-003 R05 现状（存量手感零回归）
        assertEquals(LiquidSpringSpec(0.90f, 420f), resolveLeadSpring(bounce = false))
        // 弹动档 = 旧弹动档原值
        assertEquals(LiquidSpringSpec(0.62f, 380f), resolveLeadSpring(bounce = true))
    }

    @Test
    fun `trail spring is softer than lead when settling and stiffer while dragging`() {
        val smooth = resolveTrailSpring(bounce = false, dragging = false)
        val bouncy = resolveTrailSpring(bounce = true, dragging = false)
        val dragging = resolveTrailSpring(bounce = false, dragging = true)
        assertEquals(LiquidSpringSpec(0.80f, 120f), smooth)
        assertEquals(LiquidSpringSpec(0.50f, 150f), bouncy)
        assertEquals(LiquidSpringSpec(0.80f, 300f), dragging)
        // 拉伸可观感的前提：吸附档尾缘刚度必须明显低于前缘
        assertTrue(smooth.stiffness < resolveLeadSpring(false).stiffness)
        assertTrue(bouncy.stiffness < resolveLeadSpring(true).stiffness)
        // 平稳档尾缘不过冲（阻尼 < 1 才会过冲，0.8 的首峰过冲 < 1.5% 属临界观感）
        assertTrue("平稳档尾缘阻尼必须高于弹动档", smooth.damping > bouncy.damping)
    }

    @Test
    fun `defaults for press deform and rebound are unchanged`() {
        assertEquals(0.10f, DEFAULT_PRESS_DEFORM, 1e-4f)
        assertEquals(0.5f, DEFAULT_REBOUND_DAMPING, 1e-4f)
    }
}
