package com.abyss.tools.core.common

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * N-ANIM-003 · 六种换页动效的变换数学（纯 JVM，可单测）。
 *
 * 覆盖层（快照位图 + Canvas）唯一的几何来源：本仓纪律「View/绘制层
 * 不得另写插值」（DC-020 §3 对齐）—— 绘制层只消费这里的输出。
 *
 * 口径约定：
 *  - `f01`：单页进度，0..1（出页：0 = 原位 → 1 = 完全离场；
 *    入页：0 = 入场起始 → 1 = 原位就绪）；越界值收口不抛。
 *  - `forward`：true = 切到更高索引 tab（视觉上新页自右入、旧页向左
 *    离场）；false = 反向（RTL 与返回方向由调用方换算后传入）。
 *  - [PageLayerTransform.translationXFrac] 以「页宽分数」计，绘制层
 *    乘以实际宽度；rotationY 为度，正值 = 右半侧向纵深退（透视由
 *    绘制层 android.graphics.Camera 承担，本层不涉透视参数）。
 *
 * 玻璃窗（GLASS）不走通用层变换：页不动、磨砂带扫掠揭页 —— 由
 * [glassSplit] 供带心位置，绘制层按三段（新页 / 磨砂带 / 旧页）分裁。
 */
object PageTransitionMath {

    /** 波浪条带数（绘制层切片粒度；纯绘制常量归口在此）。 */
    const val WAVE_STRIPS: Int = 26

    /** 波浪错峰时延上限（0..0.5；条带间最大起跑时延占全程的比例）。 */
    const val WAVE_STAGGER: Float = 0.35f

    /** 波浪行进正弦起伏幅度（页宽分数；导数保证单调，见单测）。 */
    const val WAVE_BUMP: Float = 0.08f

    /** 玻璃窗磨砂带半宽（页宽分数）。 */
    const val GLASS_BAND_HALF: Float = 0.18f

    /** 玻璃窗预模糊：降采样分母（位图 1/8 侧模糊后放大，模糊半径以降采样域计）。 */
    const val GLASS_BLUR_DOWNSCALE: Int = 8

    /** 玻璃窗预模糊：降采样域模糊半径（等效全尺寸 ≈ 8×radius）。 */
    const val GLASS_BLUR_RADIUS: Int = 4

    /**
     * 层变换参数（绘制层逐字段消费；全部为「分数 / 度」无量纲，
     * 零 Android 依赖 —— 纯 JVM 可单测）。
     */
    data class PageLayerTransform(
        /** 水平平移（页宽分数，正值向右）。 */
        val translationXFrac: Float = 0f,
        /** 绕竖轴旋转角（度；绘制层配 Camera 透视）。 */
        val rotationYDeg: Float = 0f,
        /** 旋转轴心（页宽分数 0=左棱 0.5=中央 1=右棱）。 */
        val pivotXFrac: Float = 0.5f,
        /** 整层透明度 0..1。 */
        val alpha: Float = 1f,
        /**
         * 是否需要不透明背板：3D 对旋 / 波浪类双页有同帧并存区域，
         * 半透页叠放会透出背景成「重影」—— 背板以主题底色铺满层变换
         * 后的整页区域（#231 二级界面不透明语义同构）。
         */
        val opaqueBacking: Boolean = false,
    )

    /** f01 收口：越界 / NaN 防御（fail-closed，不抛）。 */
    private fun clamp01(f01: Float): Float =
        if (f01.isNaN()) 0f else f01.coerceIn(0f, 1f)

    /**
     * 出页变换（旧页离场）：f01 = 0 → 原位；1 → 完全离场。
     * GLASS 出页无独立层变换（页静止，扫掠由 [glassSplit] 揭示）。
     */
    fun outgoing(style: PageTransitionStyle, f01: Float, forward: Boolean): PageLayerTransform {
        val f = clamp01(f01)
        val dir = if (forward) 1f else -1f
        val mirror = if (forward) 0f else 1f
        return when (style) {
            PageTransitionStyle.CLASSIC_SMOOTH ->
                PageLayerTransform(translationXFrac = -dir * f)
            PageTransitionStyle.OUTER_BOX ->
                PageLayerTransform(
                    translationXFrac = 0f,
                    rotationYDeg = dir * 90f * f,
                    pivotXFrac = 0f + mirror,
                    opaqueBacking = true,
                )
            PageTransitionStyle.INNER_BOX ->
                PageLayerTransform(
                    rotationYDeg = dir * 90f * f,
                    pivotXFrac = 1f - mirror,
                    opaqueBacking = true,
                )
            PageTransitionStyle.CROSS_FLIP ->
                PageLayerTransform(
                    rotationYDeg = dir * -90f * f,
                    pivotXFrac = 0.5f,
                    alpha = 1f - 0.5f * f,
                    opaqueBacking = true,
                )
            PageTransitionStyle.WAVE ->
                // 波浪出页层量 = 0：条带级进度由 stripProgress 供给（终值与经典一致）。
                PageLayerTransform(translationXFrac = -dir * eased(f), opaqueBacking = true)
            PageTransitionStyle.GLASS -> PageLayerTransform()
        }
    }

    /**
     * 入页变换（新页进场）：f01 = 0 → 入场起始；1 → 原位就绪。
     * GLASS 入页无独立层变换（扫掠揭示）。
     */
    fun incoming(style: PageTransitionStyle, f01: Float, forward: Boolean): PageLayerTransform {
        val f = clamp01(f01)
        val dir = if (forward) 1f else -1f
        val mirror = if (forward) 0f else 1f
        return when (style) {
            PageTransitionStyle.CLASSIC_SMOOTH ->
                PageLayerTransform(translationXFrac = dir * (1f - f))
            PageTransitionStyle.OUTER_BOX ->
                PageLayerTransform(
                    rotationYDeg = dir * -90f * (1f - f),
                    pivotXFrac = 1f - mirror,
                    opaqueBacking = true,
                )
            PageTransitionStyle.INNER_BOX ->
                PageLayerTransform(
                    rotationYDeg = dir * 90f * (1f - f),
                    pivotXFrac = 0f + mirror,
                    opaqueBacking = true,
                )
            PageTransitionStyle.CROSS_FLIP ->
                PageLayerTransform(
                    rotationYDeg = dir * 90f * (1f - f),
                    pivotXFrac = 0.5f,
                    alpha = 0.5f + 0.5f * f,
                    opaqueBacking = true,
                )
            PageTransitionStyle.WAVE ->
                PageLayerTransform(translationXFrac = dir * (1f - eased(f)), opaqueBacking = true)
            PageTransitionStyle.GLASS -> PageLayerTransform()
        }
    }

    /**
     * 波浪条带进度（0..1）：条带相位 [stripPhase] ∈ 0..1（0 = 首条带）。
     *
     * 错峰：条带起跑时延 = WAVE_STAGGER × stripPhase，行程压缩到
     * （1 − WAVE_STAGGER）；非波浪样式原样返回 f01（绘制层零分支）。
     */
    fun stripProgress(style: PageTransitionStyle, f01: Float, stripPhase: Float): Float {
        val f = clamp01(f01)
        if (style != PageTransitionStyle.WAVE) return f
        val phase = if (stripPhase.isNaN()) 0f else stripPhase.coerceIn(0f, 1f)
        val delayed = f - WAVE_STAGGER * phase
        val squeezed = delayed / (1f - WAVE_STAGGER)
        return clamp01(squeezed)
    }

    /**
     * 波浪条带位移（页宽分数，含正弦起伏）：outgoing 条带向 -dir 侧推进、
     * incoming 自 dir 侧靠拢 —— 同一条带进度同源，绘制层只补方向。
     * 非波浪样式返回 [PageLayerTransform.translationXFrac] 同口径位移。
     */
    fun stripTranslation(
        style: PageTransitionStyle,
        f01: Float,
        stripPhase: Float,
        forward: Boolean,
        entering: Boolean,
    ): Float {
        val dir = if (forward) 1f else -1f
        val p = eased(stripProgress(style, f01, stripPhase))
        return when (style) {
            PageTransitionStyle.WAVE -> if (entering) dir * (1f - p) else -dir * p
            else -> {
                val t = if (entering) incoming(style, f01, forward) else outgoing(style, f01, forward)
                t.translationXFrac
            }
        }
    }

    /**
     * 玻璃窗扫掠分割位（页宽分数）：f01 = 0 → -带半宽（全屏旧页）；
     * 1 → 1 + 带半宽（全屏新页）。非 GLASS 样式语义未定义（不消费）。
     */
    fun glassSplit(style: PageTransitionStyle, f01: Float, forward: Boolean): Float {
        val f = clamp01(f01)
        val span = 1f + 2f * GLASS_BAND_HALF
        val split = f * span - GLASS_BAND_HALF
        return if (forward) split else -split
    }

    /**
     * 行进起伏：p − WAVE_BUMP·sin(2πp) —— 导数 1 − 2π·WAVE_BUMP·cos(2πp)
     * ≥ 1 − 2π×0.08 ≈ 0.5 > 0，单调有界（单测钉死）；触觉上像波浪推挤。
     */
    private fun eased(p: Float): Float = p - WAVE_BUMP * sin(2f * PI.toFloat() * p)

    /** 终态断言用：ease 全程有界且端点不变（f=0→0，f=1→1）。 */
    internal fun easedMonotonicSample(a: Float, b: Float): Boolean {
        val pa = eased(clamp01(a))
        val pb = eased(clamp01(b))
        return pa <= pb
    }

    /** 预留：GLASS 带内高光坡度（cos 包络，绘制层叠加白色渐变用）。 */
    fun glassSheen(splitFrac: Float, xFrac: Float): Float {
        val d = (xFrac - splitFrac) / GLASS_BAND_HALF
        val a = cos(d * PI.toFloat() / 2f)
        return if (a.isNaN()) 0f else a.coerceIn(0f, 1f)
    }
}
