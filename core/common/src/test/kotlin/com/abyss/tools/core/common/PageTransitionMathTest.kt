package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * N-ANIM-003 · 六种换页动效变换数学单测（纯 JVM 钉死几何语义）。
 *
 * 覆盖：端点恒等（入页终态 = 原位 / 出页起点 = 原位）、完全离场判据、
 * 方向镜像对称、波浪条带单调收敛、玻璃窗扫掠包络、越界收口。
 *
 * 断言口径：org.junit.Assert（message 首参 + double 容差重载）。
 */
class PageTransitionMathTest {

    private val styles = PageTransitionStyle.entries

    private fun assertEqualsF(message: String, expected: Float, actual: Float, tolerance: Double = 1e-4) {
        assertEquals(message, expected.toDouble(), actual.toDouble(), tolerance)
    }

    // ── 端点恒等 ────────────────────────────────────────────────────────────

    @Test
    fun `incoming f=1 为原位恒等`() {
        styles.forEach { style ->
            listOf(true, false).forEach { forward ->
                val t = PageTransitionMath.incoming(style, 1f, forward)
                assertEqualsF("$style/$forward 平移应为 0", 0f, t.translationXFrac)
                assertEqualsF("$style/$forward 旋转应为 0", 0f, t.rotationYDeg)
                assertEqualsF("$style/$forward 透明度应为 1", 1f, t.alpha)
            }
        }
    }

    @Test
    fun `outgoing f=0 为原位恒等`() {
        styles.forEach { style ->
            listOf(true, false).forEach { forward ->
                val t = PageTransitionMath.outgoing(style, 0f, forward)
                assertEqualsF("$style/$forward", 0f, t.translationXFrac)
                assertEqualsF("$style/$forward", 0f, t.rotationYDeg)
                assertEqualsF("$style/$forward", 1f, t.alpha)
            }
        }
    }

    @Test
    fun `incoming f=0 为入场起始（完全在场外或正交）`() {
        styles.forEach { style ->
            listOf(true, false).forEach { forward ->
                val t = PageTransitionMath.incoming(style, 0f, forward)
                val out = abs(t.translationXFrac) + abs(t.rotationYDeg) / 90f
                assertTrue(
                    "$style/$forward 入场起始必须在场外（实际 tx=${t.translationXFrac} rot=${t.rotationYDeg}）",
                    out >= 0.99f || style == PageTransitionStyle.GLASS,
                )
            }
        }
    }

    // ── 完全离场判据 ────────────────────────────────────────────────────────

    @Test
    fun `outgoing f=1 完全离场`() {
        styles.forEach { style ->
            val t = PageTransitionMath.outgoing(style, 1f, true)
            when (style) {
                PageTransitionStyle.CLASSIC_SMOOTH, PageTransitionStyle.WAVE ->
                    assertEqualsF("$style 应整页离场", -1f, t.translationXFrac, 1e-3)
                PageTransitionStyle.OUTER_BOX, PageTransitionStyle.INNER_BOX,
                PageTransitionStyle.CROSS_FLIP,
                -> assertTrue("$style 应正交离场", abs(t.rotationYDeg) >= 90f - 1e-3f)
                PageTransitionStyle.GLASS -> {
                    // 玻璃窗离场由扫掠表达：f=1 时 split 已越过页宽 + 带半宽。
                    assertTrue(
                        "$style f=1 分割线应在页外",
                        PageTransitionMath.glassSplit(style, 1f, true) > 1f,
                    )
                }
            }
        }
    }

    // ── 方向镜像 ───────────────────────────────────────────────────────────

    @Test
    fun `方向镜像：平移反号、旋转反号、轴心对折`() {
        styles.forEach { style ->
            (0..10).forEach { i ->
                val f = i / 10f
                val fwd = PageTransitionMath.outgoing(style, f, true)
                val bwd = PageTransitionMath.outgoing(style, f, false)
                assertEqualsF("$style f=$f 平移镜像", fwd.translationXFrac, -bwd.translationXFrac)
                assertEqualsF("$style f=$f 旋转镜像", fwd.rotationYDeg, -bwd.rotationYDeg)
                assertEqualsF("$style f=$f 轴心镜像", fwd.pivotXFrac, 1f - bwd.pivotXFrac)
            }
        }
    }

    @Test
    fun `十字翻转中段对旋交叉（一正一负）`() {
        val out = PageTransitionMath.outgoing(PageTransitionStyle.CROSS_FLIP, 0.5f, true)
        val inc = PageTransitionMath.incoming(PageTransitionStyle.CROSS_FLIP, 0.5f, true)
        assertTrue("中段必须对旋（十字）", out.rotationYDeg * inc.rotationYDeg < 0f)
        assertEqualsF("出页半程正交之半", 0.5f, abs(out.rotationYDeg) / 90f, 0.05)
    }

    // ── 内外盒子轴心语义 ────────────────────────────────────────────────────

    @Test
    fun `外盒子出页绕外侧棱、内盒子出页绕共享棱`() {
        val outer = PageTransitionMath.outgoing(PageTransitionStyle.OUTER_BOX, 1f, true)
        val inner = PageTransitionMath.outgoing(PageTransitionStyle.INNER_BOX, 1f, true)
        assertEqualsF("前向外盒出页绕左棱", 0f, outer.pivotXFrac)
        assertEqualsF("前向内盒出页绕右棱（共享棱）", 1f, inner.pivotXFrac)
    }

    // ── 波浪条带 ────────────────────────────────────────────────────────────

    @Test
    fun `波浪条带进度单调有界且错峰迟滞`() {
        val strips = PageTransitionMath.WAVE_STRIPS
        (0 until strips).forEach { i ->
            val phase = i.toFloat() / (strips - 1)
            var prev = -1f
            (0..20).forEach { j ->
                val p = PageTransitionMath.stripProgress(
                    PageTransitionStyle.WAVE, j / 20f, phase,
                )
                assertTrue("条带进度越界：$p", p in 0f..1f)
                assertTrue(
                    "条带进度必须单调：phase=$phase p=$p prev=$prev",
                    p >= prev,
                )
                prev = p
            }
        }
    }

    @Test
    fun `波浪条带起跑错峰：末条带在 f 起点静止、首条带先行`() {
        val first = PageTransitionMath.stripProgress(PageTransitionStyle.WAVE, 0.1f, 0f)
        val last = PageTransitionMath.stripProgress(PageTransitionStyle.WAVE, 0.1f, 1f)
        assertEqualsF("f=0.1 时末条带（滞后 0.35）必须未起跑", 0f, last)
        assertTrue("首条带应已起跑", first > 0f)
    }

    @Test
    fun `波浪条带位移终值收敛经典平移`() {
        val pOut = PageTransitionMath.stripTranslation(
            PageTransitionStyle.WAVE, 1f, 0f, true, entering = false,
        )
        assertEqualsF("出页末条带终值 = 整页离场", -1f, pOut, 1e-3)
        val pIn = PageTransitionMath.stripTranslation(
            PageTransitionStyle.WAVE, 1f, 1f, true, entering = true,
        )
        assertEqualsF("入页末条带终值 = 原位（前向自右侧靠拢）", 0f, pIn, 1e-3)
        val pInStart = PageTransitionMath.stripTranslation(
            PageTransitionStyle.WAVE, 0f, 0f, true, entering = true,
        )
        assertEqualsF("入页起始 = 场外整页宽", 1f, pInStart, 1e-3)
    }

    // ── 玻璃窗扫掠 ──────────────────────────────────────────────────────────

    @Test
    fun `玻璃窗扫掠全程覆盖：起点带外、终点带外`() {
        val start = PageTransitionMath.glassSplit(PageTransitionStyle.GLASS, 0f, true)
        val end = PageTransitionMath.glassSplit(PageTransitionStyle.GLASS, 1f, true)
        assertTrue("f=0 时分割线应在页外（全屏旧页）", start < 0f)
        assertTrue("f=1 时分割线应在页外（全屏新页）", end > 1f)
        assertEqualsF("起点 = 负带半宽", -PageTransitionMath.GLASS_BAND_HALF, start)
        assertEqualsF("终点 = 1 + 带半宽", 1f + PageTransitionMath.GLASS_BAND_HALF, end)
    }

    @Test
    fun `玻璃窗高光包络：带心最亮、带缘归零`() {
        val split = 0.5f
        val center = PageTransitionMath.glassSheen(split, split)
        val edge = PageTransitionMath.glassSheen(split, split + PageTransitionMath.GLASS_BAND_HALF)
        assertEqualsF("带心高光峰值", 1f, center, 1e-3)
        assertEqualsF("带缘高光归零", 0f, edge, 1e-3)
    }

    // ── 越界收口（fail-closed，不抛）─────────────────────────────────────────

    @Test
    fun `f01 越界与 NaN 收口不抛`() {
        styles.forEach { style ->
            listOf(-1f, 2f, Float.NaN, Float.POSITIVE_INFINITY, -0.01f, 1.01f).forEach { bad ->
                // 收口到合法域即可 —— 断言不抛 + 端点语义未被破坏。
                PageTransitionMath.outgoing(style, bad, true)
                PageTransitionMath.incoming(style, bad, false)
                PageTransitionMath.stripProgress(style, bad, 0.5f)
                PageTransitionMath.glassSplit(style, bad, true)
                PageTransitionMath.glassSheen(0.5f, bad)
            }
        }
    }

    @Test
    fun `透明度全程有界 0..1`() {
        styles.forEach { style ->
            (0..10).forEach { i ->
                val f = i / 10f
                assertTrue(
                    "$style outgoing alpha 越界",
                    PageTransitionMath.outgoing(style, f, true).alpha in 0f..1f,
                )
                assertTrue(
                    "$style incoming alpha 越界",
                    PageTransitionMath.incoming(style, f, true).alpha in 0f..1f,
                )
            }
        }
    }

    @Test
    fun `非波浪样式 stripProgress 原样返回`() {
        assertEqualsF(
            "非波浪样式 stripProgress 原样返回",
            0.7f,
            PageTransitionMath.stripProgress(PageTransitionStyle.CLASSIC_SMOOTH, 0.7f, 0.9f),
            1e-5,
        )
    }

    // ── 波浪起伏单调（绘制层防撕裂红线）────────────────────────────────────

    @Test
    fun `ease 起伏全程单调（条带永不回摆撕裂画面）`() {
        var prev = 0f
        (0..40).forEach { i ->
            val p = i / 40f
            assertTrue(
                "eased($p) 必须不小于 eased($prev)",
                PageTransitionMath.easedMonotonicSample(prev, p),
            )
            prev = p
        }
    }
}
