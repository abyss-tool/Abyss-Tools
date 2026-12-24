package com.abyss.tools.core.designsystem.glass

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * N-UI-015 · 拖动换页纯函数面单测（对齐 LiquidLensGeometryTest 纪律）。
 *
 * 覆盖四条不变式：
 *  1. 吸附对齐：P(k) == k 对一切整数 k（透镜落槽心 ⟺ 页面回正中）；
 *  2. 意图区钳位：|r| < 0.5 槽位内页面静止（等透镜过中点）；
 *  3. 双页平铺：换页段内入页 + 离场偏移互补（零空洞 / 零重叠）；
 *  4. 翻转判定：吸附目标与 AbyssLiquidMotion.endDrag 的 roundToInt
 *     同一条判定线（含半档 tie 行为：朝正无穷，快甩不越档）。
 */
class AbyssNavDragSyncTest {

    // ── resolveNavDragProgress ──────────────────────────────────────────

    @Test
    fun `意图区钳位 - 槽位中点前页面静止`() {
        assertEquals(0f, resolveNavDragProgress(0f))
        assertEquals(0f, resolveNavDragProgress(0.3f))
        // 激活边界本身仍静止（round(0_5) 翻转发生在越过瞬间）
        assertEquals(0f, resolveNavDragProgress(0.5f))
        assertEquals(0f, resolveNavDragProgress(-0.49f))
    }

    @Test
    fun `跟手映射 - 中点后 2 倍灵敏度线性跟进`() {
        assertEquals(0.2f, resolveNavDragProgress(0.6f), 1e-6f)
        assertEquals(0.5f, resolveNavDragProgress(0.75f), 1e-6f)
        assertEquals(1f, resolveNavDragProgress(1f), 1e-6f)
        assertEquals(1.2f, resolveNavDragProgress(1.6f), 1e-6f)
    }

    @Test
    fun `吸附对齐 - 整数槽位锁定`() {
        // P(k) == k：透镜落槽心 ⟺ 页面回正中（松手吸附的落位保证）
        for (k in -4..4) {
            assertEquals(k.toFloat(), resolveNavDragProgress(k.toFloat()), 1e-6f, "k=$k")
        }
        // 意图区起点也锁定（P(k) == k 对意图区整段成立）
        assertEquals(1f, resolveNavDragProgress(1.2f), 1e-6f)
        assertEquals(2f, resolveNavDragProgress(2.4f), 1e-6f)
    }

    @Test
    fun `负向镜像 - 左拖与右拖对称`() {
        assertEquals(-0.2f, resolveNavDragProgress(-0.6f), 1e-6f)
        assertEquals(-1f, resolveNavDragProgress(-1f), 1e-6f)
        for (x in 1..8) {
            val r = x / 10f
            assertEquals(
                resolveNavDragProgress(r),
                -resolveNavDragProgress(-r),
                1e-6f,
                "r=$r",
            )
        }
    }

    @Test
    fun `边界连续 - 激活阈值两侧无跳变`() {
        val below = resolveNavDragProgress(0.4999f)
        val above = resolveNavDragProgress(0.5001f)
        assertEquals(0f, below, 1e-4f)
        assertTrue(abs(above) < 0.001f, "越过中点瞬间位移为 eps 级：$above")
    }

    // ── resolveNavPagerGeometry ─────────────────────────────────────────

    @Test
    fun `静止档 - P 为整数时组合页回正中且离场隐藏`() {
        val rest = resolveNavPagerGeometry(0f, dragStartIndex = 1, itemCount = 5)
        assertEquals(1, rest.liveIndex)
        assertEquals(0f, rest.liveOffsetFraction)
        assertFalse(rest.frozenVisible)

        val next = resolveNavPagerGeometry(1f, dragStartIndex = 1, itemCount = 5)
        assertEquals(2, next.liveIndex)
        assertEquals(0f, next.liveOffsetFraction)
        assertFalse(next.frozenVisible)
    }

    @Test
    fun `换页段 - 入页离场双页平铺互补`() {
        // P=0.5：入页半进、离场半出 —— 双页相接零空洞
        val g = resolveNavPagerGeometry(0.5f, dragStartIndex = 1, itemCount = 5)
        assertEquals(2, g.liveIndex)
        assertEquals(0.5f, g.liveOffsetFraction, 1e-6f)
        assertEquals(1, g.frozenIndex)
        assertEquals(-0.5f, g.frozenOffsetFraction, 1e-6f)
        assertTrue(g.frozenVisible)
        // 平铺互补：入页缘 == 离场缘（间隔恒零）
        assertEquals(
            g.liveOffsetFraction - 1f,
            g.frozenOffsetFraction,
            1e-6f,
        )

        // 反向（左拖）：入页自左侧进、离场向右出
        val back = resolveNavPagerGeometry(-0.5f, dragStartIndex = 1, itemCount = 5)
        assertEquals(0, back.liveIndex)
        assertEquals(-0.5f, back.liveOffsetFraction, 1e-6f)
        assertEquals(1, back.frozenIndex)
        assertEquals(0.5f, back.frozenOffsetFraction, 1e-6f)
        assertTrue(back.frozenVisible)
    }

    @Test
    fun `多段跨越 - 段索引随整数段推进`() {
        // P=1.5：第二段（dragStart+1 → dragStart+2）
        val g = resolveNavPagerGeometry(1.5f, dragStartIndex = 1, itemCount = 5)
        assertEquals(3, g.liveIndex)
        assertEquals(2, g.frozenIndex)
        assertEquals(0.5f, g.liveOffsetFraction, 1e-6f)
        assertEquals(-0.5f, g.frozenOffsetFraction, 1e-6f)
    }

    @Test
    fun `边界防御 - 越界索引钳到边界档不抛`() {
        // u 已被透镜钳在 [0, max]，正常路径不触发；防御性钳位验证
        val edge = resolveNavPagerGeometry(-0.5f, dragStartIndex = 0, itemCount = 5)
        assertEquals(0, edge.liveIndex)
        assertEquals(0, edge.frozenIndex)
        val edge2 = resolveNavPagerGeometry(0.5f, dragStartIndex = 4, itemCount = 5)
        assertEquals(4, edge2.liveIndex)
        assertEquals(4, edge2.frozenIndex)
    }

    // ── resolveNavCommitTarget ──────────────────────────────────────────

    @Test
    fun `吸附目标 - roundToInt 同判定线含 tie 朝正无穷`() {
        assertEquals(0, resolveNavCommitTarget(0, 0.4f, 5))
        // Kotlin roundToInt 半档 tie 朝正无穷（与 endDrag 同源，行为一致即无缝）
        assertEquals(1, resolveNavCommitTarget(0, 0.5f, 5))
        assertEquals(1, resolveNavCommitTarget(0, 0.6f, 5))
        assertEquals(1, resolveNavCommitTarget(2, -0.6f, 5))
        // −0.5 tie 朝正无穷 → 0（回到原档侧）
        assertEquals(2, resolveNavCommitTarget(2, -0.5f, 5))
    }

    @Test
    fun `吸附目标 - 越界 fail-closed 钳到边界档`() {
        assertEquals(4, resolveNavCommitTarget(0, 10f, 5))
        assertEquals(0, resolveNavCommitTarget(4, -10f, 5))
    }

    // ── clampNavProgressToCommitted ─────────────────────────────────────

    @Test
    fun `阻塞钳位 - 夹回组合档一致区间`() {
        // committed = dragStart+1：P 越过 1（翻转前阻塞）→ 夹回 1（回正中）
        assertEquals(1f, clampNavProgressToCommitted(1.2f, 0, 1), 1e-3f)
        // 区间内不动
        assertEquals(0.8f, clampNavProgressToCommitted(0.8f, 0, 1), 1e-6f)
        // c = 0：静止
        assertEquals(0f, clampNavProgressToCommitted(-0.3f, 0, 0))
        // 负向镜像
        assertEquals(-1f, clampNavProgressToCommitted(-1.2f, 0, -1), 1e-3f)
        assertEquals(-0.8f, clampNavProgressToCommitted(-0.8f, 0, -1), 1e-6f)
    }

    // ── AbyssNavDragTokens ─────────────────────────────────────────────

    @Test
    fun `token 契约 - 启动校验通过`() {
        assertTrue(AbyssNavDragTokens.validate().isEmpty())
        assertEquals("abyss-nav-drag-v1", AbyssNavDragTokens.CONTRACT_VERSION)
    }

    @Test
    fun `冻结面 - 激活阈值必须钉在 round 边界`() {
        // ACTIVATION_SLOTS 是结构性冻结项（非调优项）：改值破坏
        // 「翻转 ⟺ 段进出」对齐 —— 单测钉死 0.5
        assertEquals(0.5f, AbyssNavDragTokens.ACTIVATION_SLOTS)
    }
}
