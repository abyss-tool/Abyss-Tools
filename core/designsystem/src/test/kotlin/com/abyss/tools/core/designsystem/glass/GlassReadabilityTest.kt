package com.abyss.tools.core.designsystem.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-014 液态玻璃观感修复 —— 守恒层参数契约单测（纯 JVM，无 GPU 管线）。
 *
 * 诚实边界（与 GlassOpticsTest 同款纪律）：膜的渲染观感、降级档 chrome 与
 * 双层投影的**视觉结果**需真机（归 QA-003 T-17~T-20）；本测试钉死的是
 * N-UI-014 AC-01~03 的**参数契约**：
 *  1. [resolveReadabilityFloor]：极端亮度抬升、中性背景零干预、弱模糊下限、
 *     对有效半径单调不增、输出域 {0f} ∪ [0.10, 0.28]、异常 fail-open；
 *  2. 对比度守恒：膜下限合成底色（Color.compositeOver + WCAG 2.1 公式，
 *     与 ThemeSchemeContrastTest 同款口径）对 onColor ≥ 4.5:1；
 *  3. [resolveGlassTuningState]：玻璃感联合阈值（浅 0.18 / 深 0.15）与
 *     D3 实底条软上限 0.45 各有可断言用例；SettingsRepository 范围夹取
 *     零改动（由存量契约覆盖，本文件不重测）。
 */
class GlassReadabilityTest {

    // ── 1. AC-01 · resolveReadabilityFloor 纯函数 ─────────────────────

    @Test
    fun `extreme luminance lifts floor to at least 0_22`() {
        for (luma in listOf(0.02f, 0.09f, 0.91f, 0.98f)) {
            for (dark in listOf(false, true)) {
                val floor = resolveReadabilityFloor(luma, 0.02f, 14.dp, dark)
                assertTrue(
                    "极端亮度（<0.1 / >0.9）输出 ≥ 0.22：luma=$luma dark=$dark → $floor",
                    floor >= 0.22f,
                )
            }
        }
    }

    @Test
    fun `neutral background with sufficient blur stays zero`() {
        for (luma in listOf(0.25f, 0.5f, 0.75f)) {
            assertEquals(
                "中性亮度 + 充分模糊（≥14dp）零干预（默认观感零位移）",
                0f,
                resolveReadabilityFloor(luma, 0.1f, 14.dp, darkTheme = false),
                0f,
            )
            assertEquals(0f, resolveReadabilityFloor(luma, 0.1f, 22.dp, darkTheme = true), 0f)
        }
    }

    @Test
    fun `neutral background with weak blur lifts at least 0_10`() {
        // 弱模糊：有效半径被 intensity × blurScale 调低（如 blurScale=0.4 → 5.6dp）。
        val floor = resolveReadabilityFloor(0.5f, 0.1f, 2.dp, darkTheme = false)
        assertTrue("中性亮度 + 弱模糊输出 ≥ 0.10 → $floor", floor >= 0.10f)
    }

    @Test
    fun `floor is monotonically non-increasing in effective blur radius`() {
        // 中性亮度 + 低纹理：单调性由 weakness 单因子驱动（极端亮度会钳到
        // 恒定上限，验不出衰减曲线）。
        var prev = resolveReadabilityFloor(0.5f, 0.1f, 0.dp, darkTheme = false)
        for (radiusDp in listOf(2, 5, 8, 11, 14, 20, 30)) {
            val cur = resolveReadabilityFloor(0.5f, 0.1f, radiusDp.dp, darkTheme = false)
            assertTrue(
                "有效半径增大时输出单调不增：${radiusDp}dp → $cur（prev=$prev）",
                cur <= prev + 1e-6f,
            )
            prev = cur
        }
    }

    @Test
    fun `outputs are either zero or within 0_10 to 0_28`() {
        for (lumaIdx in 0..10) {
            for (varianceIdx in 0..10) {
                for (radiusDp in listOf(0, 4, 14, 24)) {
                    for (dark in listOf(true, false)) {
                        val floor = resolveReadabilityFloor(
                            lumaIdx / 10f,
                            varianceIdx / 10f,
                            radiusDp.dp,
                            dark,
                        )
                        assertTrue(
                            "输出 ∈ {0f} ∪ [0.10, 0.28]：$floor",
                            floor == 0f || (floor >= 0.10f - 1e-6f && floor <= 0.28f + 1e-6f),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `dark theme cap is more conservative than light`() {
        // E-21：黑膜 alpha 越高越易压成均匀实底条 —— 深色档上限 0.22 < 浅色 0.28。
        assertEquals(0.28f, resolveReadabilityFloor(0.05f, 0.02f, 14.dp, darkTheme = false), 1e-4f)
        assertEquals(0.22f, resolveReadabilityFloor(0.05f, 0.02f, 14.dp, darkTheme = true), 1e-4f)
    }

    @Test
    fun `non-finite inputs fail open to zero`() {
        assertEquals(0f, resolveReadabilityFloor(Float.NaN, 0.5f, 14.dp, false), 0f)
        assertEquals(0f, resolveReadabilityFloor(0.5f, Float.NaN, 14.dp, false), 0f)
        assertEquals(0f, resolveReadabilityFloor(0.5f, 0.1f, Dp.Unspecified, false), 0f)
    }

    // ── 2. AC-02 · 对比度守恒（合成底色 ≥ 4.5:1）──────────────────────
    //
    // 口径：膜色（palette 单一事实源）按下限 alpha 经 Color.compositeOver
    // 铺在极端亮度背景上 → 对 onColor 断言 WCAG 对比度 ≥ 4.5:1；与
    // AdaptiveGlass.MAX_SCRIM_ALPHA 的 scrim 兜底同口径（跨方向极端
    //（亮背景深色档 / 暗背景浅色档）由 scrim 路径兜底，不在此重复断言）。

    @Test
    fun `light theme keeps on-color contrast on extreme bright background`() {
        val background = Color(0xFFFFFFFF)
        val onColor = Color(0xFF1D1B20) // M3 浅色档 onSurface 同族深字
        val floor = resolveReadabilityFloor(0.98f, 0.02f, 14.dp, darkTheme = false)
        val composited = AbyssGlassPalette.Light.barTintStart
            .copy(alpha = floor)
            .compositeOver(background)
        assertTrue(
            "浅色档极端亮背景合成底色对比度 ${glassContrastRatio(onColor, composited)} ≥ 4.5:1",
            glassContrastRatio(onColor, composited) >= 4.5f,
        )
    }

    @Test
    fun `dark theme keeps on-color contrast on extreme dark background`() {
        val background = Color(0xFF000000)
        val onColor = Color(0xFFE6E1E9) // M3 深色档 onSurface 同族浅字
        val floor = resolveReadabilityFloor(0.02f, 0.02f, 14.dp, darkTheme = true)
        val composited = AbyssGlassPalette.Dark.barTintStart
            .copy(alpha = floor)
            .compositeOver(background)
        assertTrue(
            "深色档极端暗背景合成底色对比度 ${glassContrastRatio(onColor, composited)} ≥ 4.5:1",
            glassContrastRatio(onColor, composited) >= 4.5f,
        )
    }

    @Test
    fun `floor stays within scrim envelope`() {
        // 与 AdaptiveGlass.MAX_SCRIM_ALPHA 兜底同口径：下限不越 scrim 上限。
        assertTrue(READABILITY_FLOOR_MAX_LIGHT <= AdaptiveGlass.MAX_SCRIM_ALPHA)
        assertTrue(READABILITY_FLOOR_MAX_DARK <= AdaptiveGlass.MAX_SCRIM_ALPHA)
    }

    @Test
    fun `contrast helper matches wcag black-white anchor`() {
        // WCAG 2.1 基准对：纯黑 / 纯白 = 21:1（公式口径自检）。
        assertEquals(21f, glassContrastRatio(Color.Black, Color.White), 0.01f)
    }

    // ── 3. AC-03 · resolveGlassTuningState 玻璃感状态 ────────────────

    @Test
    fun `weak tuning combo warns glass feel`() {
        // AC-03 钉死场景：blurScale=0.4 且 tintOpacity=0.1（有效半径 14×0.4=5.6dp）
        val edgePeak = resolveEdgeMembraneAlpha(AbyssGlassPalette.Light, tintOpacity = 0.1f, tintScale = 1f).edgePeak
        val state = resolveGlassTuningState(5.6.dp, edgePeak, darkTheme = false)
        assertTrue("弱组合非 ACTIVE：$state", state != GlassTuningState.ACTIVE)
        assertEquals("命中玻璃感联合下限", GlassTuningState.WARN_GLASS_FEEL, state)
    }

    @Test
    fun `healthy tuning combo stays active`() {
        val edgePeak = resolveEdgeMembraneAlpha(AbyssGlassPalette.Light, tintOpacity = 1f, tintScale = 1f).edgePeak
        assertEquals(
            GlassTuningState.ACTIVE,
            resolveGlassTuningState(14.dp, edgePeak, darkTheme = false),
        )
    }

    @Test
    fun `glass feel thresholds differ for light and dark`() {
        // 浅色白膜 0.18 / 深色黑膜 0.15（E-21：深色更保守）—— 0.16 临界样本。
        assertEquals(
            GlassTuningState.WARN_GLASS_FEEL,
            resolveGlassTuningState(5.dp, 0.16f, darkTheme = false),
        )
        assertEquals(
            GlassTuningState.ACTIVE,
            resolveGlassTuningState(5.dp, 0.16f, darkTheme = true),
        )
    }

    @Test
    fun `solid bar soft cap hits on deep tint plus heavy blur`() {
        // D3 实底条软上限 0.45：染色过深 + 模糊过重（20dp）双条件取与。
        assertEquals(
            GlassTuningState.WARN_SOLID_BAR,
            resolveGlassTuningState(20.dp, 0.5f, darkTheme = false),
        )
        assertEquals(
            "只深不重不告警",
            GlassTuningState.ACTIVE,
            resolveGlassTuningState(14.dp, 0.5f, darkTheme = false),
        )
        assertEquals(
            "只重不深不告警",
            GlassTuningState.ACTIVE,
            resolveGlassTuningState(20.dp, 0.44f, darkTheme = false),
        )
    }

    @Test
    fun `auto floor surfaces as explainable state`() {
        assertEquals(
            "自动层下限生效 → 说明态（CORE-006 不静默）",
            GlassTuningState.AUTO_FLOOR_ACTIVE,
            resolveGlassTuningState(14.dp, 0.38f, darkTheme = false, autoFloor = 0.2f),
        )
        assertEquals(
            "弱组合告警优先于说明态（调用侧独立叠加 autoFloor 提示）",
            GlassTuningState.WARN_GLASS_FEEL,
            resolveGlassTuningState(5.dp, 0.03f, darkTheme = false, autoFloor = 0.2f),
        )
    }

    @Test
    fun `tuning thresholds pinned for regression`() {
        // 工程起始值锚点（QA-003 真机回归可调，调整须同步修订本锚点）。
        assertEquals(8.dp, GLASS_FEEL_BLUR_FLOOR)
        assertEquals(0.18f, GLASS_FEEL_FLOOR_LIGHT)
        assertEquals(0.15f, GLASS_FEEL_FLOOR_DARK)
        assertEquals(0.45f, GLASS_SOLID_BAR_TINT_ALPHA)
        assertEquals(20.dp, GLASS_SOLID_BAR_BLUR_RADIUS)
    }

    @Test
    fun `readability constants pinned for regression`() {
        assertEquals(0.05f, GLASS_READABILITY_LUMA_DEAD_ZONE)
        assertEquals(14.dp, READABILITY_REFERENCE_BLUR)
        assertEquals(0.10f, READABILITY_FLOOR_MIN)
        assertEquals(0.18f, READABILITY_FLOOR_SPAN)
        assertEquals(0.28f, READABILITY_FLOOR_MAX_LIGHT)
        assertEquals(0.22f, READABILITY_FLOOR_MAX_DARK)
        // 背景统计注入载体的中性回落锚点（未接线处 floor 恒 0f 的前提）。
        assertEquals(0.5f, GlassBackgroundStats.NEUTRAL.luma)
        assertEquals(0.02f, GlassBackgroundStats.NEUTRAL.variance)
        assertEquals(
            0f,
            resolveReadabilityFloor(
                GlassBackgroundStats.NEUTRAL.luma,
                GlassBackgroundStats.NEUTRAL.variance,
                14.dp,
                darkTheme = false,
            ),
            0f,
        )
    }
}
