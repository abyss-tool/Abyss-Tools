package com.abyss.tools.core.statusbar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 条内容快照：Android 侧各数据源（电池广播 / TrafficStats / 媒体会话 / 内存读数）
 * 写入，[BarContent] 据此产出显示内容 —— 覆盖层 / 小组件 / 通知 / 磁贴 / 应用内条
 * 五个显示面共用同一份内容构建（单一事实源，杜绝各面口径不一）。
 * 读不到的值一律用 -1 / NaN 表示「未知」，**不猜**。
 */
data class BarSnapshot(
    val atMs: Long,
    /** java.time 时区 id。 */
    val zone: String,
    val batteryPercent: Int = BatteryArt.UNKNOWN_PERCENT,
    val charging: Boolean = false,
    val net: NetSpeedSample? = null,
    val lyric: String? = null,
    val lyricPlaying: Boolean = false,
    val availableMemBytes: Long = -1,
    /** 本次开机累计流量（TrafficStats 自开机起算，重启归零 —— 诚实口径）。 */
    val bootTrafficBytes: Long = -1,
    val batteryTempCelsius: Float = Float.NaN,
    val batteryVolt: Float = Float.NaN,
    /** 当日农历（官方对照表派生年表换算）；null = 未知，不猜。 */
    val lunar: LunarDate? = null,
) {
    fun date(): LocalDate = Instant.ofEpochMilli(atMs).atZone(ZoneId.of(zone)).toLocalDate()
}

/** 一条状态的显示内容（全部显示面共用）。 */
data class BarContent(
    val clockText: String? = null,
    val meridiem: String? = null,
    val secondZoneText: String? = null,
    val calendarSegments: List<String> = emptyList(),
    val netText: String? = null,
    val batteryPercent: Int = BatteryArt.UNKNOWN_PERCENT,
    /** 文本面用的电量（「82%」/「—」）。 */
    val batteryText: String? = null,
    val batteryLow: Boolean = false,
    /** 充电中（图形面据此画闪电 / 换充电色）。 */
    val charging: Boolean = false,
    val lyricLine: String? = null,
    val lyricScrolling: Boolean = false,
    val customLine: String? = null,
    val customLineScrolling: Boolean = false,
    val countdownText: String? = null,
    val metrics: List<Pair<MetricItem, String>> = emptyList(),
    /** 图标隐藏 = 覆盖层遮罩模式（系统图标位画遮罩）。 */
    val maskSystemIcons: Boolean = false,
) {
    /** 主行：时钟 + 日历 + 第二时区。 */
    val headline: String get() =
        listOfNotNull(clockText, calendarSegments.takeIf { it.isNotEmpty() }?.joinToString(" "), secondZoneText)
            .joinToString(" ")

    /** 次行：网速 / 电量 / 歌词 / 自定义 / 倒计时 / 监控。 */
    val detail: String get() = listOfNotNull(
        netText,
        batteryText,
        customLine,
        countdownText,
        metrics.joinToString(" ") { it.second },
    ).joinToString("  ")

    /** 歌词行（优先级高于次行其余内容；无歌词回落次行）。 */
    val marqueeText: String? get() = lyricLine ?: detail.takeIf { it.isNotEmpty() }
}

/** 内容构建器（纯函数）：契约 + 快照 → 显示内容。 */
object BarContentBuilder {

    /** 由契约 + 快照构建显示内容（纯函数）。 */
    fun build(contract: StatusBarContract, snapshot: BarSnapshot): BarContent {
        val flags = contract.features
        val tokens = contract.tokens
        val time = ClockFormatter.at(snapshot.atMs, snapshot.zone)
        val clock = if (flags.clock) {
            val token = tokens.clock
            ClockFormatter.time(time, token.hour12, token.showSeconds, colonVisible = true)
        } else {
            null
        }
        val meridiem = if (flags.clock) ClockFormatter.meridiem(time, tokens.clock.hour12) else null
        val secondZoneId = tokens.clock.secondZone
        val secondZone = secondZoneId
            ?.takeIf { flags.clock }
            ?.let { zone ->
                runCatching { ClockFormatter.at(snapshot.atMs, zone) }
                    .getOrNull()
                    ?.let { ClockFormatter.time(it, tokens.clock.hour12, false, colonVisible = true) }
            }
        val zoneSuffix = secondZoneId?.let { ClockFormatter.zoneOffsetShort(it, snapshot.atMs) }
        val calendar = if (flags.calendar) CalendarLine.segments(snapshot.date(), tokens.calendar, snapshot.lunar) else emptyList()
        val netText = if (flags.netSpeed) {
            val token = tokens.netSpeed
            snapshot.net
                ?.takeUnless { token.hideWhenIdle && NetSpeedFormat.isIdle(it, token.idleThresholdBytes) }
                ?.let { NetSpeedFormat.line(it, token.unit, token.decimals, token.arrow) }
        } else {
            null
        }
        val batteryText = if (flags.battery && tokens.battery.style != BatteryStyle.HIDDEN) {
            if (snapshot.batteryPercent in 0..100) "${snapshot.batteryPercent}%" else BatteryArt.UNAVAILABLE_TEXT
        } else {
            null
        }
        val lyric = snapshot.lyric.takeIf { flags.lyrics }
        val customText = contract.customText.text.trim()
        val customLine = customText.takeIf { flags.customText && it.isNotEmpty() }
        val countdown = contract.customText.countdown.targetDate
            ?.takeIf { flags.customText }
            ?.let { raw ->
                val target = runCatching { LocalDate.parse(raw) }.getOrNull()
                target?.let { CountdownCalculator.label(contract.customText.countdown.label, CountdownCalculator.daysLeft(snapshot.date(), it)) }
            }
        val metrics = if (flags.metrics) {
            tokens.metrics.items.map { item -> item to BarContentBuilder.metricText(item, snapshot) }
        } else {
            emptyList()
        }
        return BarContent(
            clockText = clock,
            meridiem = meridiem,
            secondZoneText = secondZone?.let { text -> if (zoneSuffix == null) text else "$text $zoneSuffix" },
            calendarSegments = calendar,
            netText = netText,
            batteryPercent = snapshot.batteryPercent,
            batteryText = batteryText,
            batteryLow = snapshot.batteryPercent in 0..tokens.battery.lowThreshold,
            charging = snapshot.charging,
            lyricLine = lyric,
            lyricScrolling = flags.lyrics && snapshot.lyricPlaying &&
                tokens.motion.lyricScroll == LyricScroll.MARQUEE && contract.lyrics.render == LyricRender.MARQUEE,
            customLine = customLine,
            customLineScrolling = customLine != null && tokens.motion.lyricScroll == LyricScroll.MARQUEE,
            countdownText = countdown,
            metrics = metrics,
            maskSystemIcons = flags.iconHiding && contract.iconHiding.mode == IconHidingMode.OVERLAY_MASK,
        )
    }

    /**
     * 覆盖层专用（N-SBAR-002）：按 [OverlapDecision.effectiveFeatures] 裁剪后构建 ——
     * 禁「契约说画、渲染器照画」。遮罩不再由内容位决定（`maskRects` 只来自裁决）。
     * `effectiveFeatures` 是帧内裁决，纯函数**不回写契约**（契约是用户配置真相源）。
     */
    fun buildEffective(contract: StatusBarContract, snapshot: BarSnapshot, decision: OverlapDecision): BarContent =
        build(contract.copy(features = decision.effectiveFeatures), snapshot).copy(maskSystemIcons = false)

    /** 监控项文本（读不到 → 「—」，不猜 0）。 */
    fun metricText(item: MetricItem, snapshot: BarSnapshot): String = when (item) {
        MetricItem.MEMORY -> if (snapshot.availableMemBytes >= 0) "可用${MetricsFormat.bytes(snapshot.availableMemBytes)}" else "内存—"
        MetricItem.BOOT_TRAFFIC -> if (snapshot.bootTrafficBytes >= 0) "流量${MetricsFormat.bytes(snapshot.bootTrafficBytes)}" else "流量—"
        MetricItem.BATTERY_TEMP -> if (snapshot.batteryTempCelsius.isNaN()) "温度—" else "温度" + MetricsFormat.temperature(snapshot.batteryTempCelsius)
        MetricItem.BATTERY_VOLT -> if (snapshot.batteryVolt.isNaN()) "电压—" else "电压" + MetricsFormat.voltage(snapshot.batteryVolt)
    }
}

/** 监控数值格式化（定点、本地化无关：小数点恒为 "."，单位固定）。 */
object MetricsFormat {
    private const val KB = 1024L
    private const val MB = KB * 1024
    private const val GB = MB * 1024
    private val powersOfTen = longArrayOf(1, 10, 100, 1000)

    /** 字节数 → 人类可读（1 GB 以上按 GB，否则 MB / KB）。 */
    fun bytes(bytes: Long): String {
        val value = bytes.coerceAtLeast(0)
        return when {
            value >= GB -> fixed(value, GB, 1) + "G"
            value >= MB -> fixed(value, MB, 1) + "M"
            else -> (value / KB).toString() + "K"
        }
    }

    /** 电池温度：0.1℃ 精度。 */
    fun temperature(celsius: Float): String =
        if (celsius.isNaN()) BatteryArt.UNAVAILABLE_TEXT else fixed((celsius * 100).toLong(), 100, 1) + "℃"

    /** 电压：0.01V 精度。 */
    fun voltage(volt: Float): String =
        if (volt.isNaN()) BatteryArt.UNAVAILABLE_TEXT else fixed((volt * 1000).toLong(), 1000, 2) + "V"

    /** 定点四舍五入：value ÷ unit 保留 decimals 位（不依赖浮点格式化的本地化差异）。 */
    private fun fixed(value: Long, unit: Long, decimals: Int): String {
        val scale = powersOfTen[decimals.coerceIn(0, 3)]
        val rounded = (value * scale + unit / 2) / unit
        val whole = rounded / scale
        if (decimals == 0) return whole.toString()
        return "$whole." + (rounded % scale).toString().padStart(decimals, '0')
    }
}
