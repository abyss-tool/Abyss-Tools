package com.abyss.tools.core.designsystem.theme.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * LG-ACC-001 · OKLCH 色彩数学单测（纯 JVM）：往返误差 / 中性锚点 / 色域收敛 / WCAG 对比度锚点。
 */
class AccentColorMathTest {

    private fun channelDelta(a: Long, b: Long): Long {
        var worst = 0L
        for (shift in listOf(16, 8, 0)) {
            worst = maxOf(worst, abs(((a shr shift) and 0xFF) - ((b shr shift) and 0xFF)))
        }
        return worst
    }

    @Test
    fun `oklab round trip loses at most one channel step`() {
        val samples = listOf(
            0xFF000000L, 0xFFFFFFFFL, 0xFF2F80EDL, 0xFFD97706L, 0xFF101418L,
            0xFF7EC8FFL, 0xFF1E5F86L, 0xFF123456L, 0xFF808080L, 0xFF00A3A3L,
        )
        for (argb in samples) {
            val oklch = AccentColorMath.argbToOklch(argb)
            val back = AccentColorMath.oklchToArgb(oklch.l, oklch.c, oklch.h)
            assertTrue("$argb -> $back", channelDelta(argb, back) <= 1L)
        }
    }

    @Test
    fun `white is neutral and black is zero`() {
        val white = AccentColorMath.argbToOklch(0xFFFFFFFFL)
        assertEquals(1.0, white.l, 0.01)
        assertTrue(white.c < 0.01)
        val black = AccentColorMath.argbToOklch(0xFF000000L)
        assertEquals(0.0, black.l, 0.01)
        // 色相：正红约 29°，正蓝约 264°（OKLab 参考值量级）。
        assertEquals(29.0, AccentColorMath.argbToOklch(0xFFFF0000L).h, 3.0)
        assertEquals(264.0, AccentColorMath.argbToOklch(0xFF0000FFL).h, 3.0)
    }

    @Test
    fun `gamut mapping keeps lightness and never exceeds requested chroma`() {
        var l = 0.2
        while (l <= 0.91) {
            var hue = 0.0
            while (hue < 360.0) {
                val argb = AccentColorMath.oklchToArgb(l, 0.4, hue)
                val resolved = AccentColorMath.argbToOklch(argb)
                assertTrue("L drift at l=$l h=$hue: ${resolved.l}", abs(resolved.l - l) < 0.02)
                // 色域裁剪只降色度；8 位量化允许 0.01 以内的读回噪声。
                assertTrue("chroma exceeds at l=$l h=$hue: ${resolved.c}", resolved.c <= 0.4 + 0.01)
                hue += 30.0
            }
            l += 0.1
        }
    }

    @Test
    fun `wcag contrast anchors`() {
        assertEquals(21.0, AccentColorMath.contrastRatio(0xFFFFFFFFL, 0xFF000000L), 0.01)
        assertEquals(1.0, AccentColorMath.contrastRatio(0xFFFFFFFFL, 0xFFFFFFFFL), 1e-6)
        // BASE 浅色 primary（#1E5F86）上的白字 ≈ 6.92:1（冻结表量级，防数学漂移）。
        assertEquals(6.92, AccentColorMath.contrastRatio(0xFF1E5F86L, 0xFFFFFFFFL), 0.05)
    }
}
