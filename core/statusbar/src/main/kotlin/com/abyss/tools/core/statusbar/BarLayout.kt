package com.abyss.tools.core.statusbar

/** 条内条目种类（宽高由 Android 侧用 Paint 量好后交给 [BarLayout] 排布）。 */
enum class BarItemKey(val label: String) {
    CLOCK("时钟"),
    DATE("日期"),
    SECOND_ZONE("第二时区"),
    NET_SPEED("网速"),
    BATTERY("电量"),
    SIGNAL("信号格"),
    WIFI("Wi-Fi"),
    ABYSS_ICON("深渊图标"),
    METRICS("监控"),
}

/** 一个待排布条目（px）。 */
data class BarItem(val key: BarItemKey, val widthPx: Float, val heightPx: Float)

/** 落位结果（px，相对条左上角）。 */
data class BarPlacement(val key: BarItemKey, val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width

    fun rect(): RectPx = RectPx(left, top, right, top + height)
}

/** 跑马灯可用区（歌词 / 自定义文字 / 居中网速）。 */
data class MarqueeBox(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * 一条状态栏的落位结果：
 *  - [leading]：左起贴边（时钟 / 日期 / 第二时区…）；
 *  - [trailing]：右起贴边（图标槽位，顺序即 `icons.order`）；
 *  - [clock]：居中时钟（仅 `clock.align = CENTER`）；
 *  - [marquee]：左右两组之间 / 居中时钟两侧的可用空档（过窄不产出，不硬塞）；
 *  - [blocked]：因禁区 / 空档过窄而未能落位的条目（N-SBAR-002：逐项如实上报，不静默丢）。
 */
data class BarLayoutPlan(
    val leading: List<BarPlacement>,
    val trailing: List<BarPlacement>,
    val clock: BarPlacement?,
    val marquee: MarqueeBox?,
    val blocked: List<BarItemKey> = emptyList(),
) {
    /** 全部占位（含居中时钟），用于命中判定。 */
    val occupied: List<BarPlacement> get() = leading + trailing + listOfNotNull(clock)
}

/**
 * 条内排布（纯函数，JVM 单测）：覆盖层 View / 应用内实时条 / 预览共用同一套几何，
 * 杜绝「预览与真机不一致」。只做「画在哪」，画法由 Android 侧 BarRenderer 负责。
 */
object BarLayout {

    /**
     * 整条排布（无禁区口径）：左右贴边、居中时钟、两组之间取跑马灯空档。
     * 与禁区无关的场景（应用内条 / 预览）用它；覆盖层走 [planWithZones]。
     */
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

    /**
     * 带禁区的排布（N-SBAR-002 R2）：
     *  - 全部 placement 只落安全空档 `S`（[BarGeometry.safeBoxes]）——条目组整体「漂移」
     *    进最近的空档，而不是贴着原状态栏图标硬画；
     *  - 右起组从最右空档的右缘向左排、左起组从最左空档的左缘向右排；当前空档放不下
     *    就换相邻空档，所有空档都放不下 → 进 [BarLayoutPlan.blocked]（逐项如实上报）；
     *  - 跑马灯只取 `S` 内被占位后的剩余空档，且宽 ≥ [minMarqueePx]；
     *  - 无禁区落在条内时与 [plan] 完全一致。
     */
    fun planWithZones(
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
        forbidden: List<RectPx>,
    ): BarLayoutPlan {
        require(widthPx > 0f && heightPx > 0f) { "状态栏尺寸必须为正：${widthPx}x${heightPx}" }
        val bar = RectPx(0f, 0f, widthPx, heightPx)
        val zones = forbidden.mapNotNull { it.clippedTo(bar) }.distinct()
        if (zones.isEmpty()) {
            return plan(widthPx, heightPx, paddingPx, gapPx, clockAlign, leading, trailing, clock, wantMarquee, minMarqueePx)
        }

        val gap = gapPx.coerceAtLeast(0f)
        val pad = paddingPx.coerceAtLeast(0f)
        val boxes = BarGeometry.safeBoxes(widthPx, heightPx, zones, pad, gap)
        val placed = ArrayList<BarPlacement>()
        val blocked = ArrayList<BarItemKey>()
        val minMarquee = minMarqueePx.coerceAtLeast(0f)

        fun topFor(height: Float): Float = ((heightPx - height) / 2f).coerceAtLeast(0f)

        /** 让位判定：候选须完整落在某块安全空档内，且与已落位项保持 gap 间距。 */
        fun fits(candidate: BarPlacement): Boolean =
            boxes.any { it.contains(candidate.rect()) } &&
                placed.none {
                    RectPx(it.left - gap, it.top, it.right + gap, it.top + it.height).intersects(candidate.rect())
                }

        /** 依次尝试候选位（调用方按优先级给出）；全部放不下 → 登记被裁并返回 null。 */
        fun attempt(item: BarItem, proposals: () -> List<BarPlacement>): BarPlacement? {
            if (item.widthPx <= 0f || item.heightPx <= 0f) return null
            val hit = proposals().firstOrNull(::fits)
            if (hit == null) {
                blocked += item.key
                return null
            }
            placed += hit
            return hit
        }

        // ① 右起贴边组：先占最右的空档（右缘对齐），本空档放不下再换更左的空档
        val trail = ArrayList<BarPlacement>()
        var trailCursor: BarPlacement? = null
        trailing.asReversed().forEach { item ->
            val previous = trailCursor
            val hit = attempt(item) {
                val proposals = ArrayList<BarPlacement>()
                if (previous != null) {
                    proposals += BarPlacement(item.key, previous.left - gap - item.widthPx, topFor(item.heightPx), item.widthPx, item.heightPx)
                }
                boxes.asReversed().forEach { box ->
                    proposals += BarPlacement(item.key, box.right - item.widthPx, topFor(item.heightPx), item.widthPx, item.heightPx)
                }
                proposals
            }
            if (hit != null) {
                trail += hit
                trailCursor = hit
            }
        }

        // ② 左起贴边组：从最左的空档左缘向右排（右起组已落位，占位冲突由 fits 拦）
        val lead = ArrayList<BarPlacement>()
        var leadCursor: BarPlacement? = null
        leading.forEach { item ->
            val previous = leadCursor
            val hit = attempt(item) {
                val proposals = ArrayList<BarPlacement>()
                if (previous != null) {
                    proposals += BarPlacement(item.key, previous.right + gap, topFor(item.heightPx), item.widthPx, item.heightPx)
                }
                boxes.forEach { box ->
                    proposals += BarPlacement(item.key, box.left, topFor(item.heightPx), item.widthPx, item.heightPx)
                }
                proposals
            }
            if (hit != null) {
                lead += hit
                leadCursor = hit
            }
        }

        // ③ 居中时钟：优先正中对齐条中心所在的空档，否则取能放下的最宽空档
        val barCenter = widthPx / 2f
        val centered = clock
            ?.takeIf { it.widthPx > 0f && it.heightPx > 0f && clockAlign == HorizAlign.CENTER }
            ?.let { item ->
                val ordered = boxes.sortedWith(
                    compareByDescending<RectPx> { it.left <= barCenter && barCenter <= it.right }.thenByDescending { it.width },
                )
                attempt(item) {
                    ordered.map { box ->
                        val anchor = if (box.left <= barCenter && barCenter <= box.right) barCenter else box.centerX
                        BarPlacement(item.key, anchor - item.widthPx / 2f, topFor(item.heightPx), item.widthPx, item.heightPx)
                    }
                }
            }

        // ④ 跑马灯：各空档扣除已落位占位（含 gap 间距）后的剩余段，取够宽的最宽一段
        val marquee = if (!wantMarquee) {
            null
        } else {
            val marqueeHeight = heightPx * MARQUEE_HEIGHT_FRACTION
            val marqueeTop = topFor(marqueeHeight)
            boxes.map { box ->
                val taken = placed.filter { it.rect().intersects(box) }.sortedBy { it.left }
                var cursor = box.left
                val spans = ArrayList<MarqueeBox>()
                for (placement in taken) {
                    val freeEnd = minOf(placement.left - gap, box.right)
                    if (freeEnd - cursor >= minMarquee) spans += MarqueeBox(cursor, marqueeTop, freeEnd - cursor, marqueeHeight)
                    cursor = maxOf(cursor, placement.right + gap)
                }
                if (box.right - cursor >= minMarquee) spans += MarqueeBox(cursor, marqueeTop, box.right - cursor, marqueeHeight)
                spans
            }.flatten().maxByOrNull { it.width }
        }

        return BarLayoutPlan(
            leading = lead.sortedBy { it.left },
            trailing = trail.sortedBy { it.left },
            clock = centered,
            marquee = marquee,
            blocked = blocked.distinct(),
        )
    }

    /** 跑马灯区高度占条高比例（上下各留 15% 余量，避免贴边被裁）。 */
    const val MARQUEE_HEIGHT_FRACTION = 0.7f
}
