package com.abyss.tools.core.statusbar

import kotlin.math.max

/** 矩形（px，相对槽位原点）。 */
data class Box2D(val left: Float, val top: Float, val width: Float, val height: Float, val radius: Float)

/** 圆弧（px；角度制，0° = 12 点方向顺时针）。 */
data class Arc2D(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val startDeg: Float,
    val sweepDeg: Float,
    val stroke: Float,
)

/**
 * 电池图形几何：[BatteryArt] 只产出「画在哪」（纯数据），
 * Android 侧拿去 Canvas 绘制 —— 几何断言可 JVM 单测（FR-BAT-004）。
 *
 * @param shell 外壳（PERCENT_ONLY / 未知读数时可为 null）
 * @param fill 电量填充（读数未知时为 null：**不猜 0**）
 * @param bolt 是否画充电闪电
 * @param percentText 百分比文本（null = 不画）
 * @param low 是否处于低电量强调态
 */
data class BatteryGeometry(
    val shell: Box2D?,
    val fill: Box2D?,
    val ringTrack: Arc2D?,
    val ring: Arc2D?,
    val bolt: Boolean,
    val percentText: String?,
    val low: Boolean,
)

object BatteryArt {

    /** 读数不可用哨兵（与 IslandPrefs / BatteryInfo 的 -1 同口径）。 */
    const val UNKNOWN_PERCENT = -1

    const val UNAVAILABLE_TEXT = "—"

    /**
     * 计算电池几何。
     * @param w 槽位宽（px）、h 槽位高（px），均须为正
     * @param percent 0–100 或 [UNKNOWN_PERCENT]
     */
    fun geometry(
        style: BatteryStyle,
        w: Float,
        h: Float,
        percent: Int,
        charging: Boolean,
        showPercent: Boolean,
        percentInside: Boolean,
        lowThreshold: Int,
    ): BatteryGeometry? {
        require(w > 0f && h > 0f) { "电池槽位尺寸必须为正：${w}x${h}" }
        if (style == BatteryStyle.HIDDEN) return null
        val known = percent in 0..100
        val level = if (known) percent / 100f else 0f
        val low = known && percent <= lowThreshold.coerceAtLeast(0)
        val percentText = when {
            !showPercent -> null
            known -> "$percent"
            // 读不到 → 「—」并标诚实说明，不填 0（失败语义）
            else -> UNAVAILABLE_TEXT
        }
        val bolt = charging
        return when (style) {
            BatteryStyle.CAPSULE -> {
                val nub = h * 0.12f
                val bodyW = max(w - nub - h * 0.15f, h * 0.6f)
                val shell = Box2D(0f, h * 0.15f, bodyW, h * 0.7f, h * 0.35f)
                val inset = h * 0.12f
                val innerW = bodyW - inset * 2
                BatteryGeometry(
                    shell = shell,
                    fill = if (known) Box2D(inset, h * 0.27f, max(innerW * level, if (level > 0f) h * 0.08f else 0f), h * 0.46f, h * 0.23f) else null,
                    ringTrack = null,
                    ring = null,
                    bolt = bolt,
                    percentText = percentText,
                    low = low,
                )
            }
            BatteryStyle.RING -> {
                val stroke = max(h * 0.16f, 1f)
                val r = h / 2f - stroke / 2f
                BatteryGeometry(
                    shell = null,
                    fill = null,
                    ringTrack = Arc2D(w / 2f, h / 2f, r, 0f, 360f, stroke),
                    ring = if (known) Arc2D(w / 2f, h / 2f, r, -90f, max(4f, 360f * level), stroke) else null,
                    bolt = bolt,
                    percentText = percentText,
                    low = low,
                )
            }
            BatteryStyle.IOS_PILL -> {
                val nub = h * 0.10f
                val bodyW = max(w - nub - h * 0.12f, h * 0.8f)
                val inset = h * 0.10f
                val innerW = bodyW - inset * 2
                BatteryGeometry(
                    shell = Box2D(0f, 0f, bodyW, h, h / 2f),
                    fill = if (known) Box2D(inset, inset, max(innerW * level, if (level > 0f) h * 0.06f else 0f), h - inset * 2, (h - inset * 2) / 2) else null,
                    ringTrack = null,
                    ring = null,
                    bolt = bolt,
                    // 文本恒产出；画在胶囊内（取反色）还是外置由 percentIsInside / outerPercentText 裁决
                    percentText = percentText,
                    low = low,
                )
            }
            BatteryStyle.PERCENT_ONLY -> BatteryGeometry(
                shell = null,
                fill = null,
                ringTrack = null,
                ring = null,
                bolt = false,
                percentText = percentText ?: UNAVAILABLE_TEXT,
                low = low,
            )
            BatteryStyle.HIDDEN -> null
        }
    }

    /** 百分比是否画在图形内（决定文本取反色 / 前景色）。 */
    fun percentIsInside(style: BatteryStyle, percentInside: Boolean): Boolean =
        style == BatteryStyle.IOS_PILL && percentInside

    /** 外置百分比文本（图形内已有则不再外置）。 */
    fun outerPercentText(geo: BatteryGeometry?, style: BatteryStyle, percentInside: Boolean): String? {
        if (geo == null) return null
        val text = geo.percentText ?: return null
        if (percentIsInside(style, percentInside)) return null
        // 读数不可用时只给「—」，不拼成「—%」
        return if (text == UNAVAILABLE_TEXT) text else "$text%"
    }

    fun clampPercent(raw: Int): Int = if (raw in 0..100) raw else UNKNOWN_PERCENT

    /** 环形电量弧的扫掠角度（单测用）：0–360°。 */
    fun ringSweep(percent: Int): Float = max(4f, 360f * percent.coerceIn(0, 100) / 100f)

    fun slotHeightFor(style: BatteryStyle, barHeightPx: Float): Float = when (style) {
        BatteryStyle.RING -> (barHeightPx * 0.62f).coerceIn(4f, max(barHeightPx - 4f, 4f))
        BatteryStyle.PERCENT_ONLY, BatteryStyle.HIDDEN -> 0f
        else -> (barHeightPx * 0.5f).coerceIn(4f, 18f)
    }
}
