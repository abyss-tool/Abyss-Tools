package com.abyss.tools.core.statusbar

/** 条内条目种类（宽高由 Android 侧用 Paint 量好后交给 [BarLayout] 排布）。 */
enum class BarItemKey { CLOCK, DATE, SECOND_ZONE, NET_SPEED, BATTERY, SIGNAL, WIFI, ABYSS_ICON, METRICS }

/** 一个待排布条目（px）。 */
data class BarItem(val key: BarItemKey, val widthPx: Float, val heightPx: Float)

/** 落位结果（px，相对条左上角）。 */
data class BarPlacement(val key: BarItemKey, val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
}

/** 跑马灯可用区（歌词 / 自定义文字 / 居中网速）。 */
data class MarqueeBox(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * 一条状态栏的落位结果：
 *  - [leading]：左起贴边（时钟 / 日期 / 第二时区…）；
 *  - [trailing]：右起贴边（图标槽位，顺序即 `icons.order`）；
 *  - [clock]：居中时钟（仅 `clock.align = CENTER`）；
 *  - [marquee]：左右两组之间 / 居中时钟两侧的可用空档（过窄不产出，不硬塞）。
 */
data class BarLayoutPlan(
    val leading: List<BarPlacement>,
    val trailing: List<BarPlacement>,
    val clock: BarPlacement?,
    val marquee: MarqueeBox?,
) {
    /** 全部占位（含居中时钟），用于遮罩 / 命中判定。 */
    val occupied: List<BarPlacement> get() = leading + trailing + listOfNotNull(clock)
}

/**
 * 条内排布（纯函数，JVM 单测）：覆盖层 View / 应用内实时条 / 预览共用同一套几何，
 * 杜绝「预览与真机不一致」。只做「画在哪」，画法由 Android 侧 BarRenderer 负责。
 */
object BarLayout {

    fun plan(
        widthPx: Float,
        heightPx: Float,
        paddingPx: Float,
        gapPx: Float,
        clockAlign: HorizAlign,
        leading: List<BarItem>,
        trailing: List<BarItem>,
        clock: BarItem?,
        wantMarquee: Boolean,
        minMarqueePx: Float,
    ): BarLayoutPlan {
        require(widthPx > 0f && heightPx > 0f) { "状态栏尺寸必须为正：${widthPx}x${heightPx}" }
        val leftEdge = paddingPx.coerceAtLeast(0f)
        val rightEdge = (widthPx - paddingPx.coerceAtLeast(0f)).coerceAtLeast(leftEdge)
        val gap = gapPx.coerceAtLeast(0f)

        fun topFor(item: BarItem): Float = ((heightPx - item.heightPx) / 2f).coerceAtLeast(0f)

        var x = leftEdge
        val lead = leading.filter { it.widthPx > 0f && it.heightPx > 0f }.map { item ->
            BarPlacement(item.key, x, topFor(item), item.widthPx, item.heightPx).also { x = it.right + gap }
        }
        var r = rightEdge
        val trail = trailing.asReversed().filter { it.widthPx > 0f && it.heightPx > 0f }.map { item ->
            r -= item.widthPx
            BarPlacement(item.key, r.coerceAtLeast(leftEdge), topFor(item), item.widthPx, item.heightPx).also { r -= gap }
        }.asReversed()

        val centered = clock
            ?.takeIf { it.widthPx > 0f && it.heightPx > 0f && clockAlign == HorizAlign.CENTER }
            ?.let { BarPlacement(BarItemKey.CLOCK, (widthPx - it.widthPx) / 2f, topFor(it), it.widthPx, it.heightPx) }

        val marquee = if (!wantMarquee) {
            null
        } else {
            val leadEnd = lead.lastOrNull()?.right ?: leftEdge
            val trailStart = trail.firstOrNull()?.left ?: rightEdge
            val spans = if (centered != null) {
                listOf(leftEdge to (centered.left - gap), (centered.right + gap) to (trailStart - gap))
            } else {
                // 间距只加在相邻组之间：某一侧没有内容时直接贴内边距
                listOf((if (lead.isEmpty()) leftEdge else leadEnd + gap) to (if (trail.isEmpty()) rightEdge else trailStart - gap))
            }
            val marqueeHeight = heightPx * MARQUEE_HEIGHT_FRACTION
            spans.map { (start, end) ->
                MarqueeBox(start.coerceAtLeast(leftEdge), topFor(BarItem(BarItemKey.CLOCK, 0f, marqueeHeight)), end - start.coerceAtLeast(leftEdge), marqueeHeight)
            }
            .filter { it.width >= minMarqueePx.coerceAtLeast(0f) }
            .maxByOrNull { it.width }
        }
        return BarLayoutPlan(lead, trail, centered, marquee)
    }

    /** 跑马灯区高度占条高比例（上下各留 15% 余量，避免贴边被裁）。 */
    const val MARQUEE_HEIGHT_FRACTION = 0.7f
}
