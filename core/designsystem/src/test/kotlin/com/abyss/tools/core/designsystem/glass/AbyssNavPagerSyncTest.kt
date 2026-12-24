package com.abyss.tools.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-016 · 连续画布纯函数面单测（对齐 LiquidLensGeometryTest 纪律）。
 *
 * 覆盖三条不变式：
 *  1. 吸附目标：位置 + 速度外推 → round → 越档上限 → 画布边界
 *    （阈值吸附稳定，快甩至多越一档，不失控长滑）；
 *  2. 测速：回看窗滑动平均（窗内样本斜率，窗外出队，零样本 / 同帧零除
 *     fail-safe 归零）；
 *  3. Token 契约：启动校验 + 邻档常驻参数档位。
 */
class AbyssNavPagerSyncTest {

    // ── resolvePagerSettleTarget ────────────────────────────────────────

    @Test
    fun `静止吸附 - 零速度 round 最近档`() {
        assertEquals(0, resolvePagerSettleTarget(0.4f, 0f, 4))
        assertEquals(1, resolvePagerSettleTarget(0.6f, 0f, 4))
        assertEquals(2, resolvePagerSettleTarget(2.4f, 0f, 4))
        // 半档 tie 朝正无穷（与 roundToInt 同源）
        assertEquals(1, resolvePagerSettleTarget(0.5f, 0f, 4))
    }

    @Test
    fun `惯性外推 - 速度推越阈值档`() {
        // 位置 0.45 + 前向速度外推 0.6 页 → 落 1（惯性越过中点）
        assertEquals(1, resolvePagerSettleTarget(0.45f, 2.4f, 4))
        // 反向速度 → 回弹原档
        assertEquals(0, resolvePagerSettleTarget(0.55f, -2.4f, 4))
    }

    @Test
    fun `越档上限 - 快甩至多越一档`() {
        // 位置 0.4（nearest 0）+ 极速前向外推 10 页 → 上限 1（nearest+1）
        assertEquals(1, resolvePagerSettleTarget(0.4f, 40f, 4))
        // 位置 2.6（nearest 3）+ 极速反向 → 下限 2（nearest−1）
        assertEquals(2, resolvePagerSettleTarget(2.6f, -40f, 4))
        // 位置 1.5（nearest 2，半档 tie 朝正无穷）+ 极速反向 → 下限 1
        assertEquals(1, resolvePagerSettleTarget(1.5f, -40f, 4))
    }

    @Test
    fun `画布边界 - 目标 fail-closed 钳到边界档`() {
        assertEquals(0, resolvePagerSettleTarget(0.1f, -40f, 4))
        assertEquals(3, resolvePagerSettleTarget(2.9f, 40f, 4))
        // 单页画布恒 0
        assertEquals(0, resolvePagerSettleTarget(0f, 40f, 1))
    }

    // ── resolveDragEndTarget（N-UI-016 v2 挂起优先）────────────────────

    @Test
    fun `松手目标 - 拖动窗口挂起的外部目标优先`() {
        // 深链/页内入口在拖动中挂起 → 松手收口应用（不抢占、不丢失）
        assertEquals(3, resolveDragEndTarget(3, 0.4f, 0f, 4))
        assertEquals(0, resolveDragEndTarget(0, 2.9f, 40f, 4))
        // 无挂起 → 惯性外推路径（交由 resolvePagerSettleTarget）
        assertEquals(1, resolveDragEndTarget(null, 0.45f, 2.4f, 4))
        assertEquals(0, resolveDragEndTarget(null, 0.4f, 0f, 4))
    }

    // ── BarDragVelocityTracker ──────────────────────────────────────────

    @Test
    fun `测速 - 回看窗内滑动平均`() {
        val tracker = BarDragVelocityTracker(windowMs = 100L)
        tracker.add(timeMs = 0L, xPx = 0f)
        tracker.add(timeMs = 50L, xPx = 30f)
        tracker.add(timeMs = 100L, xPx = 60f)
        // (60 − 0) / 100 = 0.6 px/ms（手指右移 = forward）
        assertEquals(0.6f, tracker.velocityPxPerMs(), 1e-6f)
    }

    @Test
    fun `测速 - 窗外样本出队`() {
        val tracker = BarDragVelocityTracker(windowMs = 100L)
        tracker.add(timeMs = 0L, xPx = 0f)
        tracker.add(timeMs = 50L, xPx = 500f)
        tracker.add(timeMs = 200L, xPx = 520f)
        // (0,0) 出队；最旧留存样本 (50,500) 作斜率锚 → (520−500)/(200−50)
        // ≈ 0.133 px/ms（锚点保底双样本，防单点零除）
        assertEquals(0.1333f, tracker.velocityPxPerMs(), 1e-3f)
    }

    @Test
    fun `测速 - 零样本与同帧零除 fail-safe 归零`() {
        val empty = BarDragVelocityTracker(windowMs = 100L)
        assertEquals(0f, empty.velocityPxPerMs(), 0f)
        val sameFrame = BarDragVelocityTracker(windowMs = 100L)
        sameFrame.add(timeMs = 10L, xPx = 40f)
        sameFrame.add(timeMs = 10L, xPx = 60f)
        // 同帧时间戳 dt=0 → 归零（不抛、不发散）
        assertEquals(0f, sameFrame.velocityPxPerMs(), 0f)
    }

    @Test
    fun `测速 - reset 清空采样`() {
        val tracker = BarDragVelocityTracker(windowMs = 100L)
        tracker.add(timeMs = 0L, xPx = 0f)
        tracker.add(timeMs = 100L, xPx = 100f)
        assertEquals(1f, tracker.velocityPxPerMs(), 1e-6f)
        tracker.reset()
        assertEquals(0f, tracker.velocityPxPerMs(), 0f)
    }

    // ── AbyssNavPagerTokens ─────────────────────────────────────────────

    @Test
    fun `token 契约 - 启动校验通过`() {
        assertTrue(AbyssNavPagerTokens.validate().isEmpty())
        assertEquals("abyss-nav-pager-v1", AbyssNavPagerTokens.CONTRACT_VERSION)
    }

    @Test
    fun `邻档常驻 - 预组合参数档位钉死`() {
        // BEYOND_VIEWPORT_PAGE_COUNT ∈ {0,1,2}：1 = 拖动全程相邻页常驻
        //（与 VP2 壳 offscreenPageLimit=1 同口径），改值须过全量 CI + 真机
        assertEquals(1, AbyssNavPagerTokens.BEYOND_VIEWPORT_PAGE_COUNT)
    }
}
