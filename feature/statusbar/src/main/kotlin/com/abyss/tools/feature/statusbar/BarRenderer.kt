package com.abyss.tools.feature.statusbar

import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import com.abyss.tools.core.designsystem.theme.StatusBarPalette
import com.abyss.tools.core.statusbar.BarContent
import com.abyss.tools.core.statusbar.BarItem
import com.abyss.tools.core.statusbar.BarItemKey
import com.abyss.tools.core.statusbar.BarSnapshot
import com.abyss.tools.core.statusbar.BarLayout
import com.abyss.tools.core.statusbar.BarLayoutPlan
import com.abyss.tools.core.statusbar.BarContentBuilder
import com.abyss.tools.core.statusbar.BarGeometry
import com.abyss.tools.core.statusbar.BarPlacement
import com.abyss.tools.core.statusbar.BatteryArt
import com.abyss.tools.core.statusbar.ClockFormatter
import com.abyss.tools.core.statusbar.BatteryStyle
import com.abyss.tools.core.statusbar.ColorMode
import com.abyss.tools.core.statusbar.FeatureFlags
import com.abyss.tools.core.statusbar.HorizAlign
import com.abyss.tools.core.statusbar.IconSlot
import com.abyss.tools.core.statusbar.MarqueeBox
import com.abyss.tools.core.statusbar.MarqueeSpeed
import com.abyss.tools.core.statusbar.NetSpeedFormat
import com.abyss.tools.core.statusbar.NetSpeedSample
import com.abyss.tools.core.statusbar.OverlapDecision
import com.abyss.tools.core.statusbar.OverlapItems
import com.abyss.tools.core.statusbar.RectPx
import com.abyss.tools.core.statusbar.SignalStyle
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.TextWeight
import com.abyss.tools.core.statusbar.WifiStyle
import kotlin.math.max
import kotlin.math.min

/** 覆盖层 / 应用内实时条的绘制色（ARGB；语义色全部来自 designsystem 调色板层，零硬编码色值）。 */
internal data class BarColors(
    val text: Int,
    val low: Int,
    val charging: Int,
    /** 遮罩底色；null = 不画遮罩（无法得知宿主状态栏底色时不乱盖）。 */
    val mask: Int?,
    /** 图形描边（与文字同色、降低不透明度）。 */
    val outline: Int,
    /** 内容底色（与文字同色系，按契约的底色不透明度取透明度）。 */
    val pill: Int,
) {
    companion object {
        /**
         * @param night 系统当前是否深色模式（AUTO 档据此取墨色 / 纸白）
         * @param themeInk 应用内实时条可传入宿主主题前景色（HUD / Mono 派生档）
         */
        fun resolve(contract: StatusBarContract, night: Boolean, themeInk: Int? = null): BarColors {
            val palette = contract.tokens.color
            val tint = palette.tintHex?.let { raw -> runCatching { AndroidColor.parseColor(raw) }.getOrNull() }
            val ink = tint ?: when (palette.mode) {
                ColorMode.LIGHT -> StatusBarPalette.InkDark.toArgb()
                ColorMode.DARK -> StatusBarPalette.PaperLight.toArgb()
                ColorMode.HUD_DERIVED, ColorMode.MONO_DERIVED -> themeInk ?: autoInk(night)
                ColorMode.AUTO -> autoInk(night)
            }
            val mask = when {
                tint != null -> tint
                palette.mode == ColorMode.LIGHT -> StatusBarPalette.MaskLight.toArgb()
                palette.mode == ColorMode.DARK -> StatusBarPalette.MaskDark.toArgb()
                // AUTO：无法得知宿主状态栏底色 → 不画遮罩（盖错色块比不盖更糟）
                else -> null
            }
            return BarColors(
                text = withAlpha(ink, palette.opacity),
                low = withAlpha(StatusBarPalette.LowBattery.toArgb(), palette.opacity),
                charging = withAlpha(StatusBarPalette.Charging.toArgb(), palette.opacity),
                mask = mask,
                outline = withAlpha(ink, palette.opacity * StatusBarPalette.OutlineAlpha),
                pill = withAlpha(ink, palette.opacity * contract.tokens.color.pillOpacity.coerceIn(0.0, 1.0)),
            )
        }

        private fun autoInk(night: Boolean): Int =
            if (night) StatusBarPalette.PaperLight.toArgb() else StatusBarPalette.InkDark.toArgb()

        private fun withAlpha(argb: Int, opacity: Double): Int {
            val alpha = (AndroidColor.alpha(argb) * opacity.coerceIn(0.0, 1.0)).toInt().coerceIn(0, 255)
            return (argb and 0x00FFFFFF) or (alpha shl 24)
        }
    }
}

/** 跑马灯游标：记住当前行与起播时刻（行内容变化即从右端重新进入）。 */
internal class MarqueeCursor {
    private var key: String? = null
    private var startedAt = 0L

    fun phase(text: String, nowMs: Long, pxPerMs: Double, travelPx: Float): Float {
        if (key != text) {
            key = text
            startedAt = nowMs
        }
        val travelled = ((nowMs - startedAt).coerceAtLeast(0) * pxPerMs).toFloat()
        return if (travelPx <= 0f) 0f else travelled % travelPx
    }
}

/** 一次绘制所需的度量（sp → px 由调用方给出缩放密度）。 */
internal data class BarMetrics(val density: Float, val scaledDensity: Float)

/**
 * 条渲染器：[BarLayout] 算「画在哪」，这里只管「怎么画」。
 * 覆盖层 View 与应用内实时条（Compose Canvas 桥接）共用 —— 两处像素同源，
 * 杜绝「预览与真机不一致」。
 */
internal object BarRenderer {

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isSubpixelText = true }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val rect = RectF()

    /**
     * 一次绘制（覆盖层 View 与应用内实时条共用）。
     *
     * @param decision 重叠裁决：画不画 / 画在哪 / 遮罩画哪只认它，渲染器不再直接读
     *   契约的功能开关与图标隐藏配置（N-SBAR-002 R2–R5）。应用内条传「无占用区」裁决。
     * @param reduceMotion 系统「减少动态效果」或契约 motion.followReduceMotion 关闭滚动
     * @return 本帧落位（供读回断言核对「落位不压禁区、被裁项没被画出」）
     */
    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        metrics: BarMetrics,
        contract: StatusBarContract,
        content: BarContent,
        decision: OverlapDecision,
        colors: BarColors,
        nowMs: Long,
        cursor: MarqueeCursor,
        reduceMotion: Boolean,
    ): BarLayoutPlan {
        val dp = { value: Float -> value * metrics.density }
        val sp = { value: Int -> value * metrics.scaledDensity }
        val plan = layout(width, height, dp, sp, contract, content, decision)

        // 内容底色：垫在落位与跑马灯下面，只画在安全空档里（裁到安全区），不压系统图标
        if (contract.tokens.color.pill) {
            drawPills(
                canvas = canvas,
                width = width,
                height = height,
                plan = plan,
                hasMarqueeText = (content.lyricLine ?: content.customLine)?.isNotEmpty() == true,
                forbidden = decision.forbidden,
                color = colors.pill,
                dp = dp,
            )
        }
        // 遮罩先画：只画裁决给出的可信矩形（用户校准区）；颜色不可信就不画（裁决层已显式降级）
        drawMask(canvas, decision.maskRects, colors)
        drawLeading(canvas, plan, contract, content, colors, sp, nowMs, reduceMotion)
        plan.clock?.let { drawClock(canvas, it, contract, content, colors, sp, nowMs, reduceMotion) }
        drawTrailing(canvas, plan, contract, content, colors, sp, metrics.scaledDensity)
        plan.marquee?.let { box ->
            val fromLyrics = content.lyricLine != null
            val scrolling = if (fromLyrics) content.lyricScrolling else content.customLineScrolling
            drawMarquee(canvas, box, (content.lyricLine ?: content.customLine).orEmpty(), scrolling, nowMs, cursor, colors, sp, dp, reduceMotion, contract)
        }
        return plan
    }

    /**
     * 跑马灯是否需要逐帧动画（文字超宽且未关滚动）：覆盖层 View 据此决定是否
     * `postInvalidateOnAnimation` —— 放得下 / 关滚动 / 减少动态效果时不逐帧重绘（省电）。
     */
    fun isMarqueeActive(
        width: Float,
        height: Float,
        metrics: BarMetrics,
        contract: StatusBarContract,
        content: BarContent,
        decision: OverlapDecision,
        reduceMotion: Boolean,
    ): Boolean {
        if (reduceMotion) return false
        val box = layout(
            width, height,
            { value -> value * metrics.density },
            { value -> value * metrics.scaledDensity },
            contract, content, decision,
        ).marquee ?: return false
        val text = (content.lyricLine ?: content.customLine) ?: return false
        val scrolling = if (content.lyricLine != null) content.lyricScrolling else content.customLineScrolling
        if (!scrolling || text.isEmpty()) return false
        val sizePx = contract.tokens.netSpeed.sizeSp * metrics.scaledDensity
        val usable = (box.width - 4f * metrics.density).coerceAtLeast(0f)
        return measure(text, Typeface.DEFAULT, sizePx) > usable
    }

    /**
     * 冒号闪烁是否需要逐帧动画（开关开启且时钟确实有位置可画）；减少动态效果时不闪。
     * 调用方据此决定是否逐帧重绘，口径与 [isMarqueeActive] 一致。
     */
    fun isColonBlinkActive(
        width: Float,
        height: Float,
        metrics: BarMetrics,
        contract: StatusBarContract,
        content: BarContent,
        decision: OverlapDecision,
        reduceMotion: Boolean,
    ): Boolean {
        if (reduceMotion || !contract.tokens.clock.blinkColon || content.clockText == null) return false
        if (!decision.effectiveFeatures.clock) return false
        val plan = layout(
            width, height,
            { value -> value * metrics.density },
            { value -> value * metrics.scaledDensity },
            contract, content, decision,
        )
        return plan.clock != null || plan.leading.any { it.key == BarItemKey.CLOCK }
    }

    /** 裁决后的条目集合：先量宽再交给 [BarLayout]；被裁决裁掉的条目不进排布。 */
    private fun measureItems(
        width: Float,
        height: Float,
        dp: (Float) -> Float,
        sp: (Int) -> Float,
        contract: StatusBarContract,
        content: BarContent,
        features: FeatureFlags,
    ): OverlapItems {
        val tokens = contract.tokens
        val clockTypeface = typeface(tokens.clock.weight)
        val clockText = content.clockText?.plus(meridiemSuffix(contract, content))
        val clockSize = sp(tokens.clock.sizeSp)
        val clockWidth = clockText?.let { measure(it, clockTypeface, clockSize) } ?: 0f
        val clockHeight = clockSize * LINE_HEIGHT
        val leading = ArrayList<BarItem>()
        val clockOnLeft = content.clockText != null && tokens.clock.align != HorizAlign.CENTER && tokens.clock.align != HorizAlign.RIGHT
        if (clockOnLeft) leading.add(BarItem(BarItemKey.CLOCK, clockWidth, clockHeight))
        val calendarText = content.calendarSegments.joinToString(" ")
        if (calendarText.isNotEmpty()) {
            val size = sp(max(tokens.clock.sizeSp - 1, MIN_SP))
            leading.add(BarItem(BarItemKey.DATE, measure(calendarText, Typeface.DEFAULT, size), size * LINE_HEIGHT))
        }
        val secondZone = content.secondZoneText
        if (secondZone != null) {
            val size = sp(max(tokens.clock.sizeSp - 2, MIN_SP))
            leading.add(BarItem(BarItemKey.SECOND_ZONE, measure(secondZone, Typeface.DEFAULT, size), size * LINE_HEIGHT))
        }
        val netText = content.netText
        val netRight = tokens.netSpeed.align == HorizAlign.RIGHT
        if (!netText.isNullOrEmpty() && !netRight) {
            val size = sp(tokens.netSpeed.sizeSp)
            leading.add(BarItem(BarItemKey.NET_SPEED, measure(netText, Typeface.DEFAULT, size), size * LINE_HEIGHT))
        }

        val trailing = ArrayList<BarItem>()
        val batteryHeight = BatteryArt.slotHeightFor(tokens.battery.style, height)
        val metricsText = content.metrics.joinToString(" ") { it.second }
        // IconSlot（契约层枚举）→ BarItemKey（布局层枚举）同名映射；顺序即 icons.order
        tokens.icons.order.forEach { slot ->
            when (slot) {
                IconSlot.NET_SPEED -> if (!netText.isNullOrEmpty() && netRight) {
                    val size = sp(tokens.netSpeed.sizeSp)
                    trailing.add(BarItem(BarItemKey.NET_SPEED, measure(netText, Typeface.DEFAULT, size), size * LINE_HEIGHT))
                }
                IconSlot.BATTERY -> if (features.battery && tokens.battery.style != BatteryStyle.HIDDEN) {
                    val slotWidth = when (tokens.battery.style) {
                        BatteryStyle.RING -> batteryHeight
                        BatteryStyle.PERCENT_ONLY -> sp(tokens.clock.sizeSp) * 2.2f
                        else -> batteryHeight * 2.2f
                    }
                    trailing.add(BarItem(BarItemKey.BATTERY, slotWidth, batteryHeight))
                }
                IconSlot.SIGNAL -> trailing.add(BarItem(BarItemKey.SIGNAL, dp(14f), dp(12f)))
                IconSlot.WIFI -> trailing.add(BarItem(BarItemKey.WIFI, dp(15f), dp(12f)))
                IconSlot.ABYSS_ICON -> if (features.abyssIcon) {
                    trailing.add(BarItem(BarItemKey.ABYSS_ICON, dp(14f), dp(14f)))
                }
                IconSlot.METRICS -> if (metricsText.isNotEmpty()) {
                    val size = sp(tokens.netSpeed.sizeSp)
                    trailing.add(BarItem(BarItemKey.METRICS, measure(metricsText, Typeface.DEFAULT, size), size * LINE_HEIGHT))
                }
            }
        }
        return OverlapItems(
            widthPx = width,
            heightPx = height,
            paddingPx = dp(tokens.cutout.sidePaddingDp.coerceAtMost(48).toFloat()),
            gapPx = dp(tokens.icons.gapDp.toFloat()),
            clockAlign = tokens.clock.align,
            leading = leading,
            trailing = trailing,
            clock = BarItem(BarItemKey.CLOCK, clockWidth, clockHeight).takeIf { content.clockText != null },
            wantMarquee = content.lyricLine != null || content.customLine != null,
            minMarqueePx = dp(MIN_MARQUEE_DP),
        )
    }

    /** 把被裁决裁掉的条目剔出待排布集合（按 key，与功能开关无关）。 */
    private fun OverlapItems.without(cut: Set<BarItemKey>): OverlapItems =
        copy(
            leading = leading.filter { it.key !in cut },
            trailing = trailing.filter { it.key !in cut },
            clock = clock?.takeIf { it.key !in cut },
        )

    /** 落位：全部 placement 只落裁决给出的安全空档（无占用区的裁决退回整条布局）。 */
    fun layout(
        width: Float,
        height: Float,
        dp: (Float) -> Float,
        sp: (Int) -> Float,
        contract: StatusBarContract,
        content: BarContent,
        decision: OverlapDecision,
    ): BarLayoutPlan {
        val items = measureItems(width, height, dp, sp, contract, content, decision.effectiveFeatures).without(decision.blockedKeys)
        return BarLayout.planWithZones(
            widthPx = items.widthPx,
            heightPx = items.heightPx,
            paddingPx = items.paddingPx,
            gapPx = items.gapPx,
            clockAlign = items.clockAlign,
            leading = items.leading,
            trailing = items.trailing,
            clock = items.clock,
            wantMarquee = items.wantMarquee,
            minMarqueePx = items.minMarqueePx,
            forbidden = decision.forbidden,
        )
    }

    /**
     * 「最小占用」落位输入：与瞬时读数无关（网速取最小典型行、监控取「—」占位、
     * 跑马灯只要求最小宽度）。挂窗前的 R8 判定用它 —— 不拿「此刻恰好空闲无读数」
     * 当成「永远放不下」。
     */
    fun minimalItems(
        width: Float,
        height: Float,
        metrics: BarMetrics,
        contract: StatusBarContract,
        features: FeatureFlags,
    ): OverlapItems {
        val snapshot = BarSnapshot(
            atMs = 0L,
            zone = "UTC",
            net = NetSpeedSample(NetSpeedFormat.KILOBYTE, 0L, 0L),
            lyric = "",
        )
        val content = BarContentBuilder.build(contract.copy(features = features), snapshot)
        return measureItems(
            width, height,
            { value -> value * metrics.density },
            { value -> value * metrics.scaledDensity },
            contract, content, features,
        )
    }

    private fun drawLeading(
        canvas: Canvas,
        plan: BarLayoutPlan,
        contract: StatusBarContract,
        content: BarContent,
        colors: BarColors,
        sp: (Int) -> Float,
        nowMs: Long,
        reduceMotion: Boolean,
    ) {
        textPaint.color = colors.text
        plan.leading.forEach { placement ->
            when (placement.key) {
                BarItemKey.CLOCK -> drawClock(canvas, placement, contract, content, colors, sp, nowMs, reduceMotion)
                BarItemKey.DATE -> drawLine(canvas, content.calendarSegments.joinToString(" "), placement, Typeface.DEFAULT, sp(max(contract.tokens.clock.sizeSp - 1, MIN_SP)), colors.text)
                BarItemKey.SECOND_ZONE -> drawLine(canvas, content.secondZoneText.orEmpty(), placement, Typeface.DEFAULT, sp(max(contract.tokens.clock.sizeSp - 2, MIN_SP)), colors.text)
                BarItemKey.NET_SPEED -> drawLine(canvas, content.netText.orEmpty(), placement, Typeface.DEFAULT, sp(contract.tokens.netSpeed.sizeSp), colors.text)
                else -> Unit
            }
        }
    }

    private fun drawClock(
        canvas: Canvas,
        placement: BarPlacement,
        contract: StatusBarContract,
        content: BarContent,
        colors: BarColors,
        sp: (Int) -> Float,
        nowMs: Long,
        reduceMotion: Boolean,
    ) {
        val text = content.clockText?.plus(meridiemSuffix(contract, content)).orEmpty()
        val face = typeface(contract.tokens.clock.weight)
        val sizePx = sp(contract.tokens.clock.sizeSp)
        val colon = if (contract.tokens.clock.blinkColon && !reduceMotion) text.indexOf(':') else -1
        if (colon < 0 || ClockFormatter.colonBlinkVisible(nowMs)) {
            drawLine(canvas, text, placement, face, sizePx, colors.text)
            return
        }
        // 冒号不显示的半秒：冒号前后两段仍画在原来的位置，宽度不变、不抖动
        if (text.isEmpty() || sizePx <= 0f) return
        textPaint.typeface = face
        textPaint.textSize = sizePx
        textPaint.color = colors.text
        val metrics = textPaint.fontMetrics
        val baseline = placement.top + (placement.height - (metrics.descent + metrics.ascent)) / 2f
        val tailX = placement.left + measure(text.substring(0, colon + 1), face, sizePx)
        canvas.drawText(text, 0, colon, placement.left, baseline, textPaint)
        canvas.drawText(text, colon + 1, text.length, tailX, baseline, textPaint)
    }


    private fun drawTrailing(canvas: Canvas, plan: BarLayoutPlan, contract: StatusBarContract, content: BarContent, colors: BarColors, sp: (Int) -> Float, scaledDensity: Float) {
        val tokens = contract.tokens
        plan.trailing.forEach { placement ->
            when (placement.key) {
                BarItemKey.NET_SPEED -> drawLine(canvas, content.netText.orEmpty(), placement, Typeface.DEFAULT, sp(tokens.netSpeed.sizeSp), colors.text)
                BarItemKey.BATTERY -> drawBattery(canvas, placement, contract, content, colors, scaledDensity)
                BarItemKey.SIGNAL -> drawSignal(canvas, placement, tokens.signal.style, tokens.signal.bars, colors)
                BarItemKey.WIFI -> drawWifi(canvas, placement, tokens.wifi.style, colors)
                BarItemKey.ABYSS_ICON -> drawAbyssGlyph(canvas, placement, colors)
                BarItemKey.METRICS -> drawLine(canvas, content.metrics.joinToString(" ") { it.second }, placement, Typeface.DEFAULT, sp(tokens.netSpeed.sizeSp), colors.text)
                else -> Unit
            }
        }
    }

    /** 时钟右侧的 AM / PM 小标（12 小时制才有）。 */
    private fun meridiemSuffix(contract: StatusBarContract, content: BarContent): String =
        if (contract.tokens.clock.hour12) content.meridiem?.let { " $it" }.orEmpty() else ""

    /** 最接近的中 / 半粗档：平台保证可用的是 sans-serif-medium（不赌 sans-serif-semibold）。 */
    private fun typeface(weight: TextWeight): Typeface = when (weight) {
        TextWeight.NORMAL -> Typeface.DEFAULT
        TextWeight.MEDIUM, TextWeight.SEMI_BOLD -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun measure(text: String, face: Typeface, sizePx: Float): Float {
        textPaint.typeface = face
        textPaint.textSize = sizePx
        return textPaint.measureText(text)
    }

    private fun drawLine(canvas: Canvas, text: String, placement: BarPlacement, face: Typeface, sizePx: Float, color: Int) {
        if (text.isEmpty() || sizePx <= 0f) return
        textPaint.typeface = face
        textPaint.textSize = sizePx
        textPaint.color = color
        val metrics = textPaint.fontMetrics
        val baseline = placement.top + (placement.height - (metrics.descent + metrics.ascent)) / 2f
        canvas.drawText(text, placement.left, baseline, textPaint)
    }

    private fun drawMarquee(
        canvas: Canvas,
        box: MarqueeBox,
        text: String,
        scrolling: Boolean,
        nowMs: Long,
        cursor: MarqueeCursor,
        colors: BarColors,
        sp: (Int) -> Float,
        dp: (Float) -> Float,
        reduceMotion: Boolean,
        contract: StatusBarContract,
    ) {
        if (text.isEmpty()) return
        val sizePx = sp(contract.tokens.netSpeed.sizeSp)
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = sizePx
        textPaint.color = colors.text
        val inset = dp(2f)
        val usable = (box.width - inset * 2).coerceAtLeast(0f)
        val textWidth = textPaint.measureText(text)
        val metrics = textPaint.fontMetrics
        val baseline = box.top + (box.height - (metrics.descent + metrics.ascent)) / 2f
        val left = box.left + inset
        if (!scrolling || reduceMotion || textWidth <= usable) {
            // 静态：超宽截断加省略号（滚动关闭 / 减少动态效果 / 本就放得下）
            canvas.drawText(ellipsize(text, usable), left, baseline, textPaint)
            return
        }
        val pxPerSecond = when (contract.customText.speed) {
            MarqueeSpeed.SLOW -> 24.0
            MarqueeSpeed.NORMAL -> 48.0
            MarqueeSpeed.FAST -> 90.0
        } * dp(1f).toDouble()
        val phase = cursor.phase(text, nowMs, pxPerSecond / 1000.0, textWidth + usable)
        canvas.save()
        canvas.clipRect(left, box.top, left + usable, box.top + box.height)
        canvas.drawText(text, left + usable - phase, baseline, textPaint)
        canvas.restore()
    }

    private fun ellipsize(text: String, maxWidth: Float): String {
        if (textPaint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 0 && textPaint.measureText(text.take(end) + ELLIPSIS) > maxWidth) end--
        return text.take(end).trimEnd() + ELLIPSIS
    }

    private fun drawBattery(canvas: Canvas, placement: BarPlacement, contract: StatusBarContract, content: BarContent, colors: BarColors, scaledDensity: Float) {
        val token = contract.tokens.battery
        // 「充电闪电」关掉只是不画闪电；充电时的配色仍然保留
        val geo = BatteryArt.geometry(
            style = token.style, w = placement.width, h = placement.height,
            percent = content.batteryPercent, charging = content.charging && token.chargingBolt,
            showPercent = token.percent, percentInside = token.percentInside, lowThreshold = token.lowThreshold,
        ) ?: return
        val ox = placement.left
        val oy = placement.top
        // 色彩之外另有形状通道：低电量填充色不同 + 环形弧缩短；充电加闪电
        val fillColor = when {
            content.batteryLow -> colors.low
            content.charging -> colors.charging
            else -> colors.text
        }
        val ringBox = { cx: Float, cy: Float, r: Float ->
            rect.set(ox + cx - r, oy + cy - r, ox + cx + r, oy + cy + r)
        }
        geo.ringTrack?.let { ring ->
            strokePaint.color = colors.outline
            strokePaint.strokeWidth = ring.stroke
            ringBox(ring.cx, ring.cy, ring.radius)
            canvas.drawArc(rect, ring.startDeg, ring.sweepDeg, false, strokePaint)
        }
        geo.ring?.let { ring ->
            strokePaint.color = fillColor
            strokePaint.strokeWidth = ring.stroke
            strokePaint.strokeCap = Paint.Cap.ROUND
            ringBox(ring.cx, ring.cy, ring.radius)
            canvas.drawArc(rect, ring.startDeg, ring.sweepDeg, false, strokePaint)
            strokePaint.strokeCap = Paint.Cap.BUTT
        }
        geo.shell?.let { shell ->
            strokePaint.color = colors.outline
            strokePaint.strokeWidth = max(placement.height * 0.06f, 1f)
            rect.set(ox + shell.left, oy + shell.top, ox + shell.left + shell.width, oy + shell.top + shell.height)
            canvas.drawRoundRect(rect, shell.radius, shell.radius, strokePaint)
            // 电池帽
            val nubHeight = shell.height * 0.4f
            fillPaint.color = colors.outline
            rect.set(
                ox + shell.left + shell.width + strokePaint.strokeWidth,
                oy + shell.top + (shell.height - nubHeight) / 2f,
                ox + shell.left + shell.width + strokePaint.strokeWidth * 2f,
                oy + shell.top + (shell.height + nubHeight) / 2f,
            )
            canvas.drawRoundRect(rect, nubHeight / 2f, nubHeight / 2f, fillPaint)
        }
        geo.fill?.let { fill ->
            fillPaint.color = fillColor
            rect.set(ox + fill.left, oy + fill.top, ox + fill.left + fill.width, oy + fill.top + fill.height)
            canvas.drawRoundRect(rect, fill.radius, fill.radius, fillPaint)
        }
        if (geo.bolt) {
            val cx = ox + (geo.fill?.left ?: 0f) + (geo.fill?.width ?: placement.width) * 0.5f
            val cy = oy + placement.height / 2f
            val h = placement.height * 0.7f
            path.reset()
            path.moveTo(cx - h * 0.18f, cy - h / 2f)
            path.lineTo(cx + h * 0.2f, cy - h * 0.05f)
            path.lineTo(cx + h * 0.02f, cy + h * 0.05f)
            path.lineTo(cx + h * 0.18f, cy + h / 2f)
            path.lineTo(cx - h * 0.2f, cy + h * 0.05f)
            path.lineTo(cx - h * 0.02f, cy - h * 0.05f)
            path.close()
            fillPaint.color = if (geo.fill == null) colors.charging else inverseOf(fillColor)
            canvas.drawPath(path, fillPaint)
        }
        val inside = BatteryArt.percentIsInside(token.style, token.percentInside)
        val text = if (inside) geo.percentText else BatteryArt.outerPercentText(geo, token.style, token.percentInside)
        if (text != null) {
            textPaint.typeface = Typeface.DEFAULT
            textPaint.textSize = max(placement.height * 0.62f, 8f * scaledDensity)
            val width = textPaint.measureText(text)
            val metrics = textPaint.fontMetrics
            val x = if (inside) ox + (geo.shell?.left ?: 0f) + ((geo.shell?.width ?: placement.width) - width) / 2f else ox + placement.width + width * 0.15f
            val baseline = oy + placement.height / 2f - (metrics.descent + metrics.ascent) / 2f
            textPaint.color = when {
                inside -> inverseOf(fillColor)
                content.batteryLow -> colors.low
                else -> colors.text
            }
            canvas.drawText(text, x, baseline, textPaint)
        }
    }

    /** 与填充色明度相反的文字色（色彩不单独表意：内嵌百分比恒可读）。 */
    private fun inverseOf(argb: Int): Int {
        val luminance = (0.299 * AndroidColor.red(argb) + 0.587 * AndroidColor.green(argb) + 0.114 * AndroidColor.blue(argb)).toInt()
        return if (luminance > 128) AndroidColor.BLACK else AndroidColor.WHITE
    }

    /** 装饰信号格（不代表真实信号强度：真实强度需 Shizuku / 电话权限，不在本功能范围）。 */
    private fun drawSignal(canvas: Canvas, placement: BarPlacement, style: SignalStyle, bars: Int, colors: BarColors) {
        val count = bars.coerceIn(3, 5)
        fillPaint.color = colors.text
        if (style == SignalStyle.IOS_DOTS) {
            val radius = placement.height / 7f
            val step = placement.width / count
            for (index in 0 until count) {
                canvas.drawCircle(placement.left + radius + step * index, placement.top + placement.height / 2f, radius, fillPaint)
            }
            return
        }
        val unit = placement.width / (count * 2f - 1f)
        for (index in 0 until count) {
            val barHeight = placement.height * ((index + 1f) / (count + 0.5f))
            val left = placement.left + index * unit * 2f
            rect.set(left, placement.top + placement.height - barHeight, left + unit, placement.top + placement.height)
            val radius = if (style == SignalStyle.OPPO_BARS) unit / 2f else unit / 4f
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
        }
    }

    private fun drawWifi(canvas: Canvas, placement: BarPlacement, style: WifiStyle, colors: BarColors) {
        strokePaint.color = colors.text
        strokePaint.strokeWidth = max(placement.height * 0.13f, 1f)
        strokePaint.strokeCap = Paint.Cap.ROUND
        val cx = placement.left + placement.width / 2f
        val cy = placement.top + placement.height
        val arcs = if (style == WifiStyle.IOS_ARC) 2 else 3
        for (index in 1..arcs) {
            val radius = placement.height * 0.36f * index
            rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(rect, 225f, 90f, false, strokePaint)
        }
        strokePaint.strokeCap = Paint.Cap.BUTT
        fillPaint.color = colors.text
        val dot = if (style == WifiStyle.IOS_ARC) placement.height * 0.22f else placement.height * 0.16f
        canvas.drawCircle(cx, cy - dot, dot, fillPaint)
    }

    /** 深渊之眼：眼形外环 + 瞳孔环 + 中心点（与 ic_stat_abyss 同一几何）。 */
    private fun drawAbyssGlyph(canvas: Canvas, placement: BarPlacement, colors: BarColors) {
        val unit = placement.height / 24f
        val ox = placement.left + (placement.width - placement.height) / 2f
        val oy = placement.top
        path.reset()
        path.moveTo(ox + 12f * unit, oy + 4.6f * unit)
        path.cubicTo(ox + 7.1f * unit, oy + 4.6f * unit, ox + 3.4f * unit, oy + 8.5f * unit, ox + 2.1f * unit, oy + 12f * unit)
        path.cubicTo(ox + 3.4f * unit, oy + 15.5f * unit, ox + 7.1f * unit, oy + 19.4f * unit, ox + 12f * unit, oy + 19.4f * unit)
        path.cubicTo(ox + 16.9f * unit, oy + 19.4f * unit, ox + 20.6f * unit, oy + 15.5f * unit, ox + 21.9f * unit, oy + 12f * unit)
        path.cubicTo(ox + 20.6f * unit, oy + 8.5f * unit, ox + 16.9f * unit, oy + 4.6f * unit, ox + 12f * unit, oy + 4.6f * unit)
        path.close()
        rect.set(ox + 4.2f * unit, oy + 6.6f * unit, ox + 19.8f * unit, oy + 17.4f * unit)
        path.addOval(rect, Path.Direction.CCW)
        path.addCircle(ox + 12f * unit, oy + 12f * unit, 3.8f * unit, Path.Direction.CW)
        path.addCircle(ox + 12f * unit, oy + 12f * unit, 2.2f * unit, Path.Direction.CCW)
        path.fillType = Path.FillType.EVEN_ODD
        fillPaint.color = colors.text
        canvas.drawPath(path, fillPaint)
    }

    /**
     * 图标隐藏 · 覆盖层遮罩（N-SBAR-002 R4）：只画裁决给出的 [maskRects]（用户校准的
     * 占用区），不再按常见 ROM 排布估算槽位 —— 估算当真值正是遮罩盖错位置的根因。
     * 遮罩色不可信（`BarColors.mask == null`）就不画；裁决层已就此给出显式人话。
     */
    /**
     * 内容底色：同一组里挨得近的落位连成一段，每段向外扩一点后裁到安全空档内再画圆角矩形。
     * 裁剪保证底色永远不会伸进系统图标的占用区；跑马灯位只有真有文字时才垫底。
     */
    private fun drawPills(
        canvas: Canvas,
        width: Float,
        height: Float,
        plan: BarLayoutPlan,
        hasMarqueeText: Boolean,
        forbidden: List<RectPx>,
        color: Int,
        dp: (Float) -> Float,
    ) {
        if (width <= 0f || height <= 0f) return
        val boxes = BarGeometry.safeBoxes(width, height, forbidden, 0f, dp(PILL_KEEP_AWAY_DP))
        if (boxes.isEmpty()) return
        val inflateX = dp(PILL_PAD_X_DP)
        val inflateY = dp(PILL_PAD_Y_DP)
        val minPiece = dp(4f)
        fillPaint.color = color
        for (run in pillRuns(plan, hasMarqueeText, dp(PILL_JOIN_GAP_DP))) {
            val padded = RectPx(
                run.left - inflateX,
                max(0f, run.top - inflateY),
                run.right + inflateX,
                min(height, run.bottom + inflateY),
            )
            for (box in boxes) {
                val piece = padded.clippedTo(box) ?: continue
                if (piece.width < minPiece || piece.height <= 0f) continue
                val radius = piece.height / 2f
                rect.set(piece.left, piece.top, piece.right, piece.bottom)
                canvas.drawRoundRect(rect, radius, radius, fillPaint)
            }
        }
    }

    /** 需要垫底色的横向区段：左侧组、居中时钟、右侧组各自合并，跑马灯位单独一段。 */
    private fun pillRuns(plan: BarLayoutPlan, hasMarqueeText: Boolean, joinGap: Float): List<RectPx> {
        val runs = ArrayList<RectPx>()
        for (group in listOf(plan.leading, listOfNotNull(plan.clock), plan.trailing)) {
            var run: RectPx? = null
            for (placement in group.sortedBy { it.left }) {
                val item = placement.rect()
                val current = run
                run = when {
                    current == null -> item
                    item.left - current.right <= joinGap -> RectPx(
                        min(current.left, item.left),
                        min(current.top, item.top),
                        max(current.right, item.right),
                        max(current.bottom, item.bottom),
                    )
                    else -> {
                        runs += current
                        item
                    }
                }
            }
            run?.let { runs += it }
        }
        if (hasMarqueeText) {
            plan.marquee?.let { box -> runs += RectPx(box.left, box.top, box.left + box.width, box.top + box.height) }
        }
        return runs
    }

    private fun drawMask(canvas: Canvas, maskRects: List<RectPx>, colors: BarColors) {
        val mask = colors.mask ?: return
        fillPaint.color = mask
        maskRects.forEach { zone ->
            rect.set(zone.left, zone.top, zone.right, zone.bottom)
            canvas.drawRect(rect, fillPaint)
        }
    }

    /** 跑马灯最小可用宽度（窄于此时不产出，避免来回抖动）。 */
    const val MIN_MARQUEE_DP = 48f
    private const val PILL_PAD_X_DP = 6f
    private const val PILL_PAD_Y_DP = 2f
    private const val PILL_JOIN_GAP_DP = 6f
    private const val PILL_KEEP_AWAY_DP = 2f
    private const val MIN_SP = 8
    private const val LINE_HEIGHT = 1.15f
    private const val ELLIPSIS = "…"
}
