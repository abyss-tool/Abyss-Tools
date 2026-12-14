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
 * 「指示器与图标的接近度 → 弧光强度 / 中心偏移」与「按压 → 门控」的
 * 数学：
 *  1. 接近度 = 停靠满亮、触碰半径内线性、半径外全灭（只近了才亮）；
 *  2. 按压门控（液态玻璃显示异常修复）= 静止 [TOUCH_RIM_REST_GLOW]
 *     柔和底光、按压满亮、press 越界实夹 —— 停靠静止的「常驻过曝光环」
 *     由它根治（FR-TOUCH-001「停靠态中心柔和底光」的量化落点）；
 *  3. 弧光门控（液态玻璃显示异常修复 · 二轮）= 弧光短带只在按压 /
 *     拖动中亮起、静止恒 0 —— 旧实现弧光与光晕共用静止底光，而弧光带
 *     横向硬边，静止常驻即液滴「中间两道竖线」，由它 + 横向软边根治；
 *  4. 中心偏移：停靠居中（柔和底光），靠近哪侧弧光就在哪侧亮起；
 *  5. 偏移上限 0.35 —— 光晕永远不越出液滴宽度；
 *  6. 零位移默认值锚点（存量用户零回归）。
 */
class AbyssTouchRimTest {

    // ── 1. 接近度：停靠满亮 / 半径内线性 / 半径外全灭 ──────────────────

    @Test
    fun `intensity peaks when docked and dies beyond touch radius`() {
        // 停靠态：最近距离 0 → 接近度满（最终亮度再乘按压门控）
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

    // ── 2. 按压门控：静止柔和底光 / 按压满亮 / 越界实夹 ───────────────

    @Test
    fun `press gate rests at soft glow when idle`() {
        // 停靠静止（press = 0，指尖已离开）：只剩 REST_GLOW 柔和底光
        // —— 旧实现此处恒 1.0 满亮，即「常驻过曝光环」的根因
        assertEquals(TOUCH_RIM_REST_GLOW, touchRimPressGate(0f), 1e-4f)
        assertEquals(0.25f, TOUCH_RIM_REST_GLOW, 1e-4f)
    }

    @Test
    fun `press gate reaches full brightness while pressed`() {
        // 按压 / 拖动中（press = 1，90ms tween 膨胀满档）：满亮
        assertEquals(1f, touchRimPressGate(1f), 1e-4f)
    }

    @Test
    fun `press gate is monotonic and clamps out-of-range press`() {
        // 中途单调线性（回弹 180ms tween 的中间态平滑过渡）
        for (i in 0..10) {
            val p = i / 10f
            val gate = touchRimPressGate(p)
            assertTrue("门控必须落在 [REST_GLOW,1]：press=$p", gate in TOUCH_RIM_REST_GLOW..1f)
            if (i > 0) {
                assertTrue("门控必须随 press 单调不减", gate >= touchRimPressGate((i - 1) / 10f) - 1e-6f)
            }
        }
        // 越界实夹：负值与 >1 不发散（press 是 Animatable，防御性契约）
        assertEquals(TOUCH_RIM_REST_GLOW, touchRimPressGate(-0.5f), 1e-4f)
        assertEquals(1f, touchRimPressGate(1.7f), 1e-4f)
    }

    @Test
    fun `docked idle glow is proximity times rest gate`() {
        // 停靠静止的最终强度 = 接近度(1) × 门控(REST_GLOW) —— 柔和底光
        val dockedIdle = touchRimIntensity(2f, 2) * touchRimPressGate(0f)
        assertEquals(TOUCH_RIM_REST_GLOW, dockedIdle, 1e-4f)
        // 按压停靠 = 接近度(1) × 门控(1) —— 满亮（触碰反馈）
        val dockedPressed = touchRimIntensity(2f, 2) * touchRimPressGate(1f)
        assertEquals(1f, dockedPressed, 1e-4f)
    }

    // ── 2b. 弧光门控（液态玻璃显示异常修复 · 二轮）：静止恒 0 ────────

    @Test
    fun `arc gate is zero when idle`() {
        // 停靠静止（press = 0）：弧光短带一律不画 —— 旧实现此处沿用
        // 0.25 静止底光，硬边矩形常驻即液滴「中间两道竖线」的根因
        assertEquals(0f, touchRimArcGate(0f), 1e-4f)
        // 停靠静止的弧光合成强度恒 0（径向光晕另算，不属本门控）
        assertEquals(0f, touchRimIntensity(2f, 2) * touchRimArcGate(0f), 1e-4f)
    }

    @Test
    fun `arc gate reaches full brightness while pressed and clamps`() {
        // 按压 / 拖动中（press = 1）：弧光满亮 —— 触碰才亮
        assertEquals(1f, touchRimArcGate(1f), 1e-4f)
        // 拖动中的中间态：线性跟随 press（回弹窗口内平滑衰减）
        assertEquals(0.5f, touchRimArcGate(0.5f), 1e-4f)
        // 越界实夹：负值与 >1 不发散（press 是 Animatable，防御性契约）
        assertEquals(0f, touchRimArcGate(-0.5f), 1e-4f)
        assertEquals(1f, touchRimArcGate(1.7f), 1e-4f)
    }

    // ── 3. 中心偏移：停靠居中，靠近哪侧弧光在哪侧亮起 ─────────────────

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

