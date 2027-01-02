package com.abyss.tools.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LG-NAV-002 液滴动效模型 —— 纯算术契约单测（固定步长 1/240 s，纯 JVM）。
 *
 * 模型 = 前缘 / 尾缘两个半隐式欧拉弹簧质点 + 触碰冲量质点（LiquidDropMotion.kt）。
 * 诚实边界：逐帧观感与画布联动需真机（QA 通道）；本测试钉死：
 *  1. 前缘临界阻尼：不过冲、收敛到目标；
 *  2. 尾缘滞后 → 运动中出现可见拉伸，静止后归零；
 *  3. 冲量质点：峰值到 1 量级、欠阻尼回弹后衰减到 0；
 *  4. 刚度由频率反推；液感档位的尾缘频率序；
 *  5. 几何：静止恰一槽宽、拉伸对称、面积守恒挤压、槽位中心跨越判定。
 */
class LiquidDropMotionTest {

    private val dt = 1f / 240f

    private fun run(steps: Int, block: (Int) -> Unit) = repeat(steps) { block(it) }

    @Test
    fun `head spring is critically damped`() {
        val profile = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS))
        val particle = DropParticle(0f, 0f)
        var max = 0f
        run(480) { // 2 s
            particle.step(1f, profile.headOmega, profile.headZeta, dt)
            max = maxOf(max, particle.x)
        }
        assertTrue("no overshoot, max=$max", max <= 1f + 1e-5f)
        assertEquals(1f, particle.x, 1e-3f)
        assertEquals(0f, particle.v, 1e-3f)
    }

    @Test
    fun `tail lags behind head then closes`() {
        val profile = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS))
        val head = DropParticle(0f, 0f)
        val tail = DropParticle(0f, 0f)
        var peak = 0f
        run(36) { // 0.15 s
            head.step(1f, profile.headOmega, profile.headZeta, dt)
            tail.step(1f, profile.tailOmega, profile.tailZeta, dt)
            peak = maxOf(peak, kotlin.math.abs(head.x - tail.x))
        }
        assertTrue("visible stretch while moving, peak=$peak", peak > 0.05f)
        run(720) { // 再 3 s
            head.step(1f, profile.headOmega, profile.headZeta, dt)
            tail.step(1f, profile.tailOmega, profile.tailZeta, dt)
        }
        assertEquals(0f, head.x - tail.x, 1e-3f)
        assertEquals(1f, head.x, 1e-3f)
        assertEquals(1f, tail.x, 1e-3f)
    }

    @Test
    fun `bead stretches more than lens and halo less`() {
        fun peakStretch(drop: LiquidDropStyle): Float {
            val profile = resolveMotionProfile(resolveDropSpec(drop))
            val head = DropParticle(0f, 0f)
            val tail = DropParticle(0f, 0f)
            var peak = 0f
            run(36) {
                head.step(1f, profile.headOmega, profile.headZeta, dt)
                tail.step(1f, profile.tailOmega, profile.tailZeta, dt)
                peak = maxOf(peak, kotlin.math.abs(head.x - tail.x))
            }
            return peak
        }
        val lens = peakStretch(LiquidDropStyle.LENS)
        assertTrue(peakStretch(LiquidDropStyle.BEAD) > lens)
        assertTrue(peakStretch(LiquidDropStyle.HALO) < lens)
    }

    @Test
    fun `impact impulse peaks near one and decays`() {
        val profile = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS))
        val impact = DropParticle(0f, IMPACT_VELOCITY_GAIN * profile.impactOmega)
        var peak = 0f
        run(720) {
            impact.step(0f, profile.impactOmega, profile.impactZeta, dt)
            peak = maxOf(peak, impact.x)
        }
        assertTrue("peak=$peak", peak in 0.8f..1.2f)
        assertEquals(0f, impact.x, 1e-4f)
    }

    @Test
    fun `stiffness derives from frequency and profiles order`() {
        val lens = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS))
        assertEquals((2.0 * Math.PI * 2.6).toFloat() * (2.0 * Math.PI * 2.6).toFloat(), lens.headStiffness, 5e-2f)
        assertEquals(LiquidMotionProfile.HEAD_HZ, lens.headHz, 0f)
        val bead = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.BEAD))
        val halo = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.HALO))
        assertTrue("bead tail slowest", bead.tailHz < lens.tailHz && lens.tailHz < halo.tailHz)
        assertEquals(1f, LiquidMotionProfile.HEAD_ZETA, 0f)
        assertEquals(1.6f, LiquidMotionProfile.IMPACT_HZ, 0f)
        // 尾缘刚度更低（更滞后）。
        assertTrue(bead.tailStiffness < lens.tailStiffness && lens.tailStiffness < halo.tailStiffness)
        assertTrue(halo.tailStiffness < halo.headStiffness)
    }

    @Test
    fun `edges at rest are exactly one slot wide and symmetric under stretch`() {
        val pad = 10f
        val slot = 70f
        val stride = 74f
        val rest = resolveDropEdges(1f, 1f, pad, slot, stride)
        assertEquals((pad + stride).toFloat(), rest.left, 1e-6f)
        assertEquals((pad + stride + slot).toFloat(), rest.right, 1e-6f)
        assertEquals(slot, rest.right - rest.left, 1e-6f)
        val right = resolveDropEdges(head = 1.4f, tail = 1f, padPx = pad, slotPx = slot, stridePx = stride)
        val left = resolveDropEdges(head = 1f, tail = 1.4f, padPx = pad, slotPx = slot, stridePx = stride)
        assertEquals(slot + 0.4f * stride, right.right - right.left, 1e-4f)
        assertEquals(right.right - right.left, left.right - left.left, 1e-4f)
        assertEquals(left.left, pad + 1f * stride, 1e-4f)
    }

    @Test
    fun `squash conserves area and impact flattens`() {
        val strideOverSlot = 74f / 70f
        val stretch = 0.4f
        // 守恒只按 35% 折算：宽度增长 = 0.35 × 0.4 × 74/70 = 14.8% → 高度回缩到 1/1.148。
        val squash = resolveDropSquash(stretch, strideOverSlot, impact = 0f)
        assertEquals(1f / 1.148f, squash, 1e-3f)
        assertEquals(1.148f, 1f / squash, 1e-3f)
        assertEquals(0.35f, AREA_CONSERVATION_FRACTION, 0f)
        assertEquals(1f, resolveDropSquash(0f, strideOverSlot, 0f), 1e-6f)
        // 越拉伸越薄；触碰冲量纵向再压；冲量为负（回弹过冲）略拉高。
        assertTrue(resolveDropSquash(0.6f, strideOverSlot, 0f) < squash && squash < 1f)
        assertTrue(resolveDropSquash(stretch, strideOverSlot, 1f) < squash)
        assertTrue(resolveDropSquash(stretch, strideOverSlot, -0.5f) > squash)
        // 越界实夹：拉伸封顶 0.6 槽、冲量封顶 ±1、NaN 视为零。
        assertEquals(resolveDropSquash(MAX_STRETCH_SLOTS, strideOverSlot, 0f), resolveDropSquash(5f, strideOverSlot, 0f), 1e-6f)
        assertEquals(resolveDropSquash(stretch, strideOverSlot, 1f), resolveDropSquash(stretch, strideOverSlot, 7f), 1e-6f)
        assertEquals(1f, resolveDropSquash(Float.NaN, strideOverSlot, Float.NaN), 1e-6f)
        // 拉伸 0.6 槽时高度仍在合理域（不低于 0.8）。
        assertTrue(resolveDropSquash(0.6f, strideOverSlot, 0f) > 0.8f)
    }

    @Test
    fun `slot centre crossing detection`() {
        assertTrue(crossesSlotCentre(0.98f, 1.03f))
        assertTrue(crossesSlotCentre(1.03f, 0.98f))
        assertTrue(crossesSlotCentre(-0.5f, 0.5f))
        assertTrue(crossesSlotCentre(0f, 1f))
        assertFalse(crossesSlotCentre(0.5f, 0.5f))
        assertFalse(crossesSlotCentre(1f, 1.05f))
        assertFalse(crossesSlotCentre(1f, 0.95f))
        assertFalse(crossesSlotCentre(0.2f, 0.6f))
        // 审查 MINOR-1：差 1e-4 到中心的那一帧不留盲窗（单槽点按时尾缘过冲只有 0.005 槽）。
        assertTrue(crossesSlotCentre(0.99996f, 1.00118f))
        assertTrue(crossesSlotCentre(1.00118f, 0.99996f))
        assertTrue(crossesSlotCentre(0.9999f, 1.0f))
        assertFalse(crossesSlotCentre(1.0f, 1.00005f))
        assertFalse(crossesSlotCentre(1.0f, 0.99995f))
    }

    @Test
    fun `settle uses an energy bound with visible thresholds`() {
        val omega = 2f * Math.PI.toFloat() * 1.6f
        // 落位 + 零速：收敛；离目标一个亚像素距离内：收敛。
        assertTrue(dropParticleSettled(DropParticle(1f, 0f), 1f, omega, POSITION_SETTLE_SLOTS))
        assertTrue(dropParticleSettled(DropParticle(1.002f, 0f), 1f, omega, POSITION_SETTLE_SLOTS))
        assertFalse(dropParticleSettled(DropParticle(1.01f, 0f), 1f, omega, POSITION_SETTLE_SLOTS))
        // 速度按 ω 折算：在目标上但残余位移上界 v/ω 超阈值 → 未收敛。
        assertFalse(dropParticleSettled(DropParticle(1f, 1f), 1f, omega, POSITION_SETTLE_SLOTS))
        assertTrue(dropParticleSettled(DropParticle(1f, omega * 0.002f), 1f, omega, POSITION_SETTLE_SLOTS))
        // 冲量阈值宽于位置阈值：残余 0.24% 压扁不可见即算收敛。
        assertTrue(dropParticleSettled(DropParticle(0.015f, 0f), 0f, omega, IMPACT_SETTLE))
        assertFalse(dropParticleSettled(DropParticle(0.03f, 0f), 0f, omega, IMPACT_SETTLE))
        assertTrue(IMPACT_SETTLE > POSITION_SETTLE_SLOTS)
    }

    @Test
    fun `impact gain scales the squash`() {
        // LG-NAV-003 触碰弹性：0 = 不压扁，2 = 加倍；NaN 视为 1；越界实夹。
        val strideOverSlot = 74f / 70f
        val base = resolveDropSquash(0f, strideOverSlot, 1f)
        assertEquals(1f, resolveDropSquash(0f, strideOverSlot, 1f, 0f), 1e-6f)
        assertEquals(base, resolveDropSquash(0f, strideOverSlot, 1f, Float.NaN), 1e-6f)
        val doubled = resolveDropSquash(0f, strideOverSlot, 1f, 2f)
        assertEquals(2f * (1f - base), 1f - doubled, 1e-5f)
        assertEquals(doubled, resolveDropSquash(0f, strideOverSlot, 1f, 9f), 1e-6f)
        assertTrue(doubled < base && base < 1f)
    }

    @Test
    fun `max stretch honours the not too long feedback`() {
        assertEquals(0.6f, MAX_STRETCH_SLOTS, 0f)
        val profile = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.BEAD))
        val head = DropParticle(0f, 0f)
        val tail = DropParticle(0f, 0f)
        var max = 0f
        run(720) { // 3 s：水珠尾缘频率 1 Hz，1 s 时未收敛到 1e-3
            head.step(3f, profile.headOmega, profile.headZeta, dt)
            tail.step(3f, profile.tailOmega, profile.tailZeta, dt)
            val stretch = head.x - tail.x
            if (stretch > MAX_STRETCH_SLOTS) tail.x = head.x - MAX_STRETCH_SLOTS
            max = maxOf(max, head.x - tail.x)
        }
        assertTrue("clamped=$max", max <= MAX_STRETCH_SLOTS + 1e-4f)
        assertEquals(3f, head.x, 1e-3f)
        assertEquals(3f, tail.x, 1e-3f)
    }
}
