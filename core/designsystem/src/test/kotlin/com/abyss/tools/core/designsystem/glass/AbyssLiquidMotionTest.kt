package com.abyss.tools.core.designsystem.glass

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * N-UI-013 液态透镜 —— 运动状态机在**逐帧可控时钟**下的行为单测（纯 JVM，
 * 无 GPU 管线；与 [LiquidLensGeometryTest] 分工：那边钉纯算术，这边钉
 * 「前缘 / 尾缘双弹簧」在时间轴上的真实表现）。
 *
 * 诚实边界：弹簧的观感（Q 弹 / 舒服）需真机（QA-003 通道）；本测试钉死的
 * 是参考视频「iOS 27 液态玻璃」适配观感的**结构性行为**：
 *  1. 点按切换：尾缘滞后于前缘（透镜先拉伸），最终两边都落在目标槽；
 *  2. 弹动档：尾缘过冲目标槽后果冻回弹收拢；平稳档不过冲；
 *  3. 拖动：前缘黏手、尾缘锚在原槽，过中点让位到新槽；松手 round 落位
 *     并回调路由目标；
 *  4. 取消：保守回起点，不回调路由；
 *  5. 长按形变幅度 0 = 功能关闭。
 *
 * 时钟：[BroadcastFrameClock] 逐帧手动送帧（60fps，`sendFrame`），协程
 * 调度用 [Dispatchers.Unconfined] —— 送帧即续体执行，动画在时间上完全确定。
 */
class AbyssLiquidMotionTest {

    private val frameNanos = 16_666_667L

    private class Harness(bounce: Boolean, initial: Int = 0, count: Int = 4) {
        val clock = BroadcastFrameClock()
        val job = Job()
        val scope = CoroutineScope(job + clock + Dispatchers.Unconfined)
        val motion = AbyssLiquidMotion(initial.toFloat(), count, scope, bounce)
        var nowNanos = 0L

        /** 本段内最大可见（钳制后）拉伸量 —— 胶囊真实越过的跨度。 */
        var maxVisibleSpan = 0f
            private set

        /** 送 [frames] 帧（每帧 16.67ms），返回本段内的最大原始拉伸量（未钳制）。 */
        fun step(frames: Int): Float {
            var maxSpan = 0f
            repeat(frames) {
                nowNanos += 16_666_667L
                clock.sendFrame(nowNanos)
                val raw = abs(motion.visualIndex.value - motion.anchorIndex.value)
                maxSpan = maxOf(maxSpan, raw)
                maxVisibleSpan = maxOf(maxVisibleSpan, minOf(raw, MAX_LENS_LAG_SLOTS))
            }
            return maxSpan
        }
    }

    private fun settled(h: Harness, target: Float, tolerance: Float = 0.02f): Boolean =
        abs(h.motion.visualIndex.value - target) < tolerance &&
            abs(h.motion.anchorIndex.value - target) < tolerance

    // ── 1. 点按切换：先拉伸后收拢 ──────────────────────────────────────

    @Test
    fun `select stretches the lens before both edges land on target`() {
        val h = Harness(bounce = false)
        h.motion.select(2)
        val stretch = h.step(40)
        // 前缘 ~250ms 落位，尾缘（阻尼 0.8 / 刚度 120）此时只走到约 2/3 ——
        // 原始滞后在两槽切换下肉眼可见地超过半槽（弹簧面，与上限无关）
        assertTrue("尾缘必须滞后于前缘（原始拉伸量 $stretch）", stretch > 0.5f)
        // N-UI-013 修订（2026-12-23「太长」）：可见滞后钳制在半槽 —— 胶囊最长
        // 1.5 槽宽；两槽切换下钳制真实生效（可见跨度恰达上限后不再增长）
        assertTrue("可见拉伸不越半槽上限（实际 ${h.maxVisibleSpan}）", h.maxVisibleSpan <= MAX_LENS_LAG_SLOTS + 1e-3f)
        assertTrue("钳制必须真实生效（实际 ${h.maxVisibleSpan}）", h.maxVisibleSpan >= MAX_LENS_LAG_SLOTS - 1e-3f)
        h.step(40)
        assertTrue("两边最终都落在目标槽", settled(h, 2f))
        assertEquals("前缘 = 目标", 2f, h.motion.visualIndex.value, 0.02f)
    }

    @Test
    fun `steady trail does not overshoot the target`() {
        val h = Harness(bounce = false)
        h.motion.select(2)
        var maxTrail = 0f
        repeat(80) {
            maxTrail = maxOf(maxTrail, h.motion.anchorIndex.value)
            h.step(1)
        }
        // 阻尼 0.8 的首峰过冲 ≈ 步长的 1.5%（≈ 0.03）—— 肉眼不可辨的「平稳」
        assertTrue("平稳档尾缘不过冲（$maxTrail）", maxTrail <= 2f + 0.05f)
    }

    @Test
    fun `bounce trail overshoots the target and wobbles back`() {
        val h = Harness(bounce = true)
        h.motion.select(2)
        var maxTrail = 0f
        var minAfterPeak = Float.MAX_VALUE
        repeat(120) {
            maxTrail = maxOf(maxTrail, h.motion.anchorIndex.value)
            if (maxTrail > 2.15f) minAfterPeak = minOf(minAfterPeak, h.motion.anchorIndex.value)
            h.step(1)
        }
        // 参考视频里小米运动健康 / 酷安的果冻回弹：尾缘冲过目标槽再弹回
        // 阻尼 0.5 的首峰过冲 ≈ 步长的 16%（≈ 0.32）—— 明显区别于平稳档
        assertTrue("弹动档尾缘必须过冲目标（$maxTrail）", maxTrail > 2.15f)
        assertTrue("过冲后必须回摆（$minAfterPeak）", minAfterPeak < maxTrail - 0.05f)
        assertTrue("最终收敛", settled(h, 2f, tolerance = 0.03f))
    }

    // ── 2. 拖动：黏手 / 锚定 / 过中点让位 ──────────────────────────────

    @Test
    fun `drag keeps leading glued to finger and trail anchored before midpoint`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        h.motion.onDrag(0.3f)
        h.step(12)
        assertEquals("前缘黏手", 0.3f, h.motion.visualIndex.value, 1e-4f)
        assertEquals("尾缘锚在原槽（未过中点不让位）", 0f, h.motion.anchorIndex.value, 0.01f)
        assertTrue("拖动中", h.motion.isDragging.value)
    }

    @Test
    fun `trail yields to the next slot once the leading edge crosses midpoint`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        h.motion.onDrag(0.75f)
        val before = h.motion.anchorIndex.value
        h.step(12)
        // iOS「过中点即吸附」：锚点让位到第 1 槽，尾缘用跟随弹簧追过去
        assertTrue("让位前尾缘仍在原槽（$before）", before < 0.01f)
        assertTrue("尾缘必须追向新槽（${h.motion.anchorIndex.value}）", h.motion.anchorIndex.value > 0.5f)
        assertEquals("前缘仍黏手", 0.75f, h.motion.visualIndex.value, 1e-4f)
    }

    @Test
    fun `trail spring only restarts when the anchor slot changes`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        // 同槽内连续微动：锚点不变 → 尾缘弹簧不重启（每帧重启永远追不上）
        repeat(20) { i ->
            h.motion.onDrag(0.01f)
            h.step(1)
            assertEquals("锚点未变则尾缘纹丝不动", 0f, h.motion.anchorIndex.value, 1e-4f)
        }
    }

    @Test
    fun `drag clamps leading edge to the slot range`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        h.motion.onDrag(-5f)
        assertEquals(0f, h.motion.visualIndex.value, 1e-4f)
        h.motion.onDrag(50f)
        assertEquals(3f, h.motion.visualIndex.value, 1e-4f)
        // 极端拖拽下可见滞后被钳住（胶囊最长 1.5 槽宽）—— 钳制发生在解析层
        val edges = resolveLensEdges(
            h.motion.visualIndex.value, h.motion.anchorIndex.value, padPx = 10f, slotPx = 70f, stridePx = 74f,
        )
        assertTrue("胶囊最长 1.5 槽宽", edges.right - edges.left <= 70f + MAX_LENS_LAG_SLOTS * 74f + 1e-3f)
    }

    // ── 3. 松手 / 取消 ────────────────────────────────────────────────

    @Test
    fun `release past midpoint settles on the next slot and reports it`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        h.motion.onDrag(0.75f)
        h.step(4)
        var reported: Int? = null
        h.motion.endDrag { reported = it }
        assertTrue("吸附中", h.motion.isSettling.value)
        h.step(40)
        assertEquals("停哪落哪：round(0.75) = 1", 1, reported)
        assertTrue("拖动已结束", !h.motion.isDragging.value)
        assertTrue("吸附窗口关闭", !h.motion.isSettling.value)
        assertTrue("两边落位", settled(h, 1f))
    }

    @Test
    fun `release before midpoint returns to the origin slot`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        h.motion.onDrag(0.3f)
        h.step(2)
        var reported: Int? = null
        h.motion.endDrag { reported = it }
        h.step(40)
        assertEquals(0, reported)
        assertTrue(settled(h, 0f))
    }

    @Test
    fun `release never flings by velocity - fast swipe stops where it is`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        // 快甩两格半仍停在 1（N-UI-003 R05：禁用动量外推）
        h.motion.onDrag(1.4f)
        var reported: Int? = null
        h.motion.endDrag { reported = it }
        h.step(40)
        assertEquals(1, reported)
        assertTrue(settled(h, 1f))
    }

    @Test
    fun `cancel drag returns to drag origin without committing a route`() {
        val h = Harness(bounce = false)
        h.motion.beginDrag()
        h.motion.onDrag(0.8f)
        h.step(2)
        h.motion.cancelDrag()
        h.step(60)
        assertTrue("回起点", settled(h, h.motion.dragFromIndex.value.toFloat()))
        assertTrue(!h.motion.isDragging.value && !h.motion.isSettling.value)
    }

    @Test
    fun `select during motion retargets both edges immediately`() {
        val h = Harness(bounce = false)
        h.motion.select(3)
        h.step(4)
        val mid = h.motion.visualIndex.value
        h.motion.select(1)
        h.step(60)
        assertTrue("前缘曾向 3 走过（$mid）", mid > 0.5f)
        assertTrue(settled(h, 1f))
    }

    // ── 4. 按压 / 长按形变 ─────────────────────────────────────────────

    @Test
    fun `long press with zero amplitude is a no-op`() {
        val h = Harness(bounce = false)
        h.motion.deformAmplitude = 0f
        h.motion.beginLongPressDeform()
        h.step(20)
        assertEquals(0f, h.motion.deform.value, 1e-5f)
    }

    @Test
    fun `press inflates and releases back`() {
        val h = Harness(bounce = false)
        h.motion.onPress()
        h.step(12)
        assertEquals(1f, h.motion.press.value, 0.05f)
        h.motion.releasePress()
        h.step(20)
        assertEquals(0f, h.motion.press.value, 0.05f)
    }

    // ── 5. 初始态 ─────────────────────────────────────────────────────

    @Test
    fun `motion starts at rest on the initial slot`() {
        val h = Harness(bounce = false, initial = 2)
        assertEquals(2f, h.motion.visualIndex.value, 0f)
        assertEquals(2f, h.motion.anchorIndex.value, 0f)
        assertEquals(0f, h.motion.stretch.value, 0f)
        assertEquals(0f, h.motion.velocity.value, 0f)
        // 静止零 invalidate 纪律的锚点：初始 select 到原地不产生任何位移
        h.motion.select(2)
        h.step(10)
        assertEquals(2f, h.motion.visualIndex.value, 0f)
        assertEquals(2f, h.motion.anchorIndex.value, 0f)
    }

    @Test
    fun `stretch and velocity states are derived from the two edges`() {
        val h = Harness(bounce = false)
        h.motion.select(2)
        // 向右行进：velocity 为正，量值 = 拉伸量
        var sawPositive = false
        repeat(20) {
            h.step(1)
            val span = h.motion.stretch.value
            val v = h.motion.velocity.value
            if (v > 0.1f) sawPositive = true
            assertEquals("有向拉伸 = 拉伸量 × 方向", span, abs(v), 1e-4f)
        }
        assertTrue("向右行进 velocity 为正", sawPositive)
    }
}
