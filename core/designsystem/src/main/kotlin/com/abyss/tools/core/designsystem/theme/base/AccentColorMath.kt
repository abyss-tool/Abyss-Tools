package com.abyss.tools.core.designsystem.theme.base

import kotlin.math.pow

/**
 * 初始主题强调色数学（LG-ACC-001）：OKLab / OKLCH 色调算法。
 *
 * 为什么是算法而不是手调色表：负责人要求「要算的地方就用算法计算」。种子色
 * 经 sRGB → 线性 → LMS → OKLab 转到感知均匀的 OKLCH 空间，按明度轴取
 * primary 色族（与 Material You 的 tonal 思路同构），超出色域时在固定
 * 明度 / 色相下二分收敛色度 —— 每个输出色都保证在 sRGB 内，且 on 色按
 * WCAG 对比度计算结果自动取白 / 墨。
 *
 * 矩阵与系数来自 Björn Ottosson 公开的 OKLab 参考实现（sRGB D65）。
 */
internal object AccentColorMath {

    internal data class Linear(val r: Double, val g: Double, val b: Double)

    private fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun linearToSrgb(c: Double): Double =
        if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055

    /** OKLCH：L ∈ 0..1，C 为色度，h 为色相角（度）。 */
    data class Oklch(val l: Double, val c: Double, val h: Double)

    private fun argbToLinear(argb: Long): Linear = Linear(
        srgbToLinear(((argb shr 16) and 0xFF).toDouble() / 255.0),
        srgbToLinear(((argb shr 8) and 0xFF).toDouble() / 255.0),
        srgbToLinear((argb and 0xFF).toDouble() / 255.0),
    )

    /** 线性 sRGB → OKLCH。 */
    fun linearToOklch(lin: Linear): Oklch {
        val l = 0.4122214708 * lin.r + 0.5363325363 * lin.g + 0.0514459929 * lin.b
        val m = 0.2119034982 * lin.r + 0.6806995451 * lin.g + 0.1073969566 * lin.b
        val s = 0.0883024619 * lin.r + 0.2817188376 * lin.g + 0.6299787005 * lin.b
        val l_ = l.toDouble().pow(1.0 / 3.0)
        val m_ = m.toDouble().pow(1.0 / 3.0)
        val s_ = s.toDouble().pow(1.0 / 3.0)
        val L = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_
        val a = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_
        val b = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_
        val h = Math.toDegrees(Math.atan2(b, a)).let { if (it < 0) it + 360.0 else it }
        return Oklch(l = L, c = Math.sqrt(a * a + b * b), h = h)
    }

    /** OKLCH → 线性 sRGB（不裁剪；由调用方判定色域）。 */
    fun oklchToLinear(l: Double, c: Double, hDeg: Double): Linear {
        val a = c * Math.cos(Math.toRadians(hDeg))
        val b = c * Math.sin(Math.toRadians(hDeg))
        val l_ = l + 0.3963377774 * a + 0.2158037573 * b
        val m_ = l - 0.1055613458 * a - 0.0638541728 * b
        val s_ = l - 0.0894841775 * a - 1.2914855480 * b
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        return Linear(
            r = +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
        )
    }

    private fun inGamut(lin: Linear): Boolean =
        lin.r in 0.0..1.0 && lin.g in 0.0..1.0 && lin.b in 0.0..1.0

    /** sRGB ARGB → OKLCH。 */
    fun argbToOklch(argb: Long): Oklch = linearToOklch(argbToLinear(argb))

    /**
     * OKLCH → sRGB ARGB，固定 L / h、二分收敛色度直到落入色域（最多 24 次，
     * 残差 < 1e-4 即停）。返回 alpha 恒为 0xFF。
     */
    fun oklchToArgb(l: Double, c: Double, hDeg: Double): Long {
        var lo = 0.0
        var hi = c
        var best = oklchToLinear(l, 0.0, hDeg)
        repeat(24) {
            val mid = (lo + hi) / 2.0
            val lin = oklchToLinear(l, mid, hDeg)
            if (inGamut(lin)) {
                lo = mid
                best = lin
            } else {
                hi = mid
            }
        }
        fun q(v: Double): Long = Math.round(linearToSrgb(v.coerceIn(0.0, 1.0)) * 255.0)
        return 0xFF000000L or (q(best.r) shl 16) or (q(best.g) shl 8) or q(best.b)
    }

    /** WCAG 相对亮度（线性 sRGB 分量）。 */
    fun relativeLuminance(argb: Long): Double {
        val lin = argbToLinear(argb)
        return 0.2126 * lin.r + 0.7152 * lin.g + 0.0722 * lin.b
    }

    /** WCAG 对比度（1..21）。 */
    fun contrastRatio(a: Long, b: Long): Double {
        val la = relativeLuminance(a) + 0.05
        val lb = relativeLuminance(b) + 0.05
        return maxOf(la, lb) / minOf(la, lb)
    }
}
