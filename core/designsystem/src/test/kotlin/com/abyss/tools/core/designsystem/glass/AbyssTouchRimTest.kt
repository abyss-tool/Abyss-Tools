package com.abyss.tools.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * FR-TOUCH-001 触碰弧光纯函数锚点（纯 JVM，无 GPU 管线；与
 * [GlassOpticsTest] / [EdgeLightModelTest] 分工：那边钉光学档与光向契约，
 * 这边钉触碰弧光的几何契约）。
 *
 * 诚实边界：弧光**渲染观感**需真机（QA-003 通道）；本测试钉死的是
 * 「指示器与图标的接近度 → 弧光强度 / 中心偏移」的数学：
 *  1. 强度 = 停靠满亮、触碰半径内线性、半径外全灭（只近了才亮）；
 *  2. 中心偏移：停靠居中（柔和底光），靠近哪侧弧光就在哪侧亮起；
 *  3. 偏移上限 0.35 —— 光晕永远不越出液滴宽度；
 *  4. 零位移默认值锚点（存量用户零回归）。
 */
class AbyssTouchRimTest {

    // ── 1. 强度：停靠满亮 / 半径内线性 / 半径外全灭 ──────────────────

    @Test
    fun `intensity peaks when docked and dies beyond touch radius`() {
        // 停靠态：最近距离 0 → 满亮（中心柔和底光）
        assertEquals(1f, touchRimIntensity(2f, 2), 1e-4f)
        // 触碰半径 0.65 外全灭（只在触碰范围内亮）
        assertEquals(0f, touchRimIntensity(2.7f, 2), 1e-4f)
        assertEquals(0f, touchRimIntensity(1.3f, 2), 1e-4f)
        // 半径内线性：半程 ≈ 0.23
        assertEquals(1f - 0.5f / 0.65f, touchRimIntensity(2.5f, 2), 1e-4f)
    }

    @Test
    fun `intensity stays in unit range across the whole drag span`() {
        // 整个拖动域（含整数边界与越界索引）都不出 [0,1]
        for (i in 0..130) {
            val visual = i / 10f
            val nearest = visual.roundToInt()
            val intensity = touchRimIntensity(visual, nearest)
            assertTrue("强度必须落在 [0,1]：visual=$visual", intensity in 0f..1f)
        }
        // 最近图标为负 / 越界索引：abs 距离同款收敛，不抛异常不发散
        assertEquals(0f, touchRimIntensity(-2f, 0), 1e-4f)
        assertEquals(1f, touchRimIntensity(9f, 9), 1e-4f)
    }

    // ── 2. 中心偏移：停靠居中，靠近哪侧弧光在哪侧亮起 ─────────────────

    @Test
    fun `center bias is zero when docked`() {
        assertEquals(0f, touchRimCenterBias(2f, 2), 1e-4f)
        assertEquals(0f, touchRimCenterBias(0f, 0), 1e-4f)
    }

    @Test
    fun `center bias leans toward the nearest icon side`() {
        // 2.3 档靠近图标 2（左侧）→ 弧光中心左偏（负值）
        assertTrue(touchRimCenterBias(2.3f, 2) < 0f)
        // 2.7 档靠近图标 3（右侧）→ 弧光中心右偏（正值）
        assertTrue(touchRimCenterBias(2.7f, 3) > 0f)
        // 越接近停靠偏移越小（趋于中心柔和底光）：2.3 比 1.9 离图标 2
        // 更远，偏向幅度更大
        assertTrue(
            kotlin.math.abs(touchRimCenterBias(2.3f, 2)) >
                kotlin.math.abs(touchRimCenterBias(1.9f, 2)),
        )
    }

    @Test
    fun `center bias never exceeds the cap fraction`() {
        // 偏移上限 0.35：光晕中心永远不越出液滴宽度
        for (i in -10..30) {
            val visual = i / 10f
            val nearest = visual.roundToInt()
            val bias = touchRimCenterBias(visual, nearest)
            assertTrue("偏移必须落在 ±0.35：visual=$visual", kotlin.math.abs(bias) <= TOUCH_RIM_BIAS_FRACTION + 1e-4f)
        }
    }

    // ── 3. 零位移默认值锚点（FR-TOUCH-001 / FR-TOUCH-002 参数面）──────

    @Test
    fun `touch feedback defaults match the shipped defaults`() {
        // 默认 = 用户目标行为：形变 0.10 / 阻尼 0.5（主源常量锚点；
        // 触碰弧光 0.75 与零位移 true 的初值在 Local* / SharedPreferences
        // 默认参数上，Compose local 的 current 需组合树，不属纯 JVM 面）。
        assertEquals(0.10f, DEFAULT_PRESS_DEFORM, 1e-4f)
        assertEquals(0.5f, DEFAULT_REBOUND_DAMPING, 1e-4f)
    }
}

