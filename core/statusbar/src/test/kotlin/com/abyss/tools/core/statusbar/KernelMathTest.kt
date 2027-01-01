package com.abyss.tools.core.statusbar

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 内核各纯函数的数值 / 文本口径（AC-NET-001 / AC-BAT-001 / AC-LYR-001 / AC-THM-001）。 */
class KernelMathTest {

    // ── 网速 ───────────────────────────────────────────────────────────

    @Test
    fun `网速差分：首采样建基线、差分按秒换算、间隔不足忽略`() {
        val sampler = NetSpeedSampler()
        assertNull("首次只建基线", sampler.onTick(1_000, 0, 0))
        val sample = sampler.onTick(3_000, 2_048, 1_024)
        assertEquals(NetSpeedSample(rxBytesPerSec = 1_024, txBytesPerSec = 512, atMs = 3_000), sample)
        assertNull("间隔不足", sampler.onTick(3_100, 4_096, 2_048))
    }

    @Test
    fun `网速差分：不支持与计数回落都不产出，绝不出负数`() {
        val sampler = NetSpeedSampler()
        assertNull(sampler.onTick(1_000, 5_000, 5_000))
        assertNull(sampler.onTick(2_000, 100, 100))
        assertEquals(NetSpeedSample(1_000, 1_000, 3_000), sampler.onTick(3_000, 1_100, 1_100))
        assertNull("UNSUPPORTED（-1）", sampler.onTick(4_000, -1, -1))
        assertNull("重置后重新建基线", sampler.onTick(5_000, 2_000, 2_000))
        assertEquals(NetSpeedSample(1_000, 1_000, 6_000), sampler.onTick(6_000, 3_000, 3_000))
    }

    @Test
    fun `网速文本：单位换算与定点四舍五入`() {
        assertEquals("0KB/s", NetSpeedFormat.text(0, NetUnit.AUTO, 1))
        assertEquals("1KB/s", NetSpeedFormat.text(1_024, NetUnit.AUTO, 1))
        assertEquals("2KB/s", NetSpeedFormat.text(1_536, NetUnit.AUTO, 1))
        assertEquals("1.0MB/s", NetSpeedFormat.text(1_048_576, NetUnit.AUTO, 1))
        assertEquals("1.5MB/s", NetSpeedFormat.text(1_572_864, NetUnit.AUTO, 1))
        assertEquals("2.0MB/s", NetSpeedFormat.text(2_097_152, NetUnit.AUTO, 1))
        assertEquals("1.23MB/s", NetSpeedFormat.text(1_289_748, NetUnit.MBPS, 2))
        assertEquals("512KB/s", NetSpeedFormat.text(524_288, NetUnit.KBPS, 2))
        assertEquals("0KB/s", NetSpeedFormat.text(-5, NetUnit.AUTO, 1))
    }

    @Test
    fun `网速行：三种箭头样式与空闲判定`() {
        val sample = NetSpeedSample(1_024, 0, 0)
        assertEquals("↓1KB/s ↑0KB/s", NetSpeedFormat.line(sample, NetUnit.AUTO, 1, NetArrow.UP_DOWN))
        assertEquals("↓1KB/s", NetSpeedFormat.line(sample, NetUnit.AUTO, 1, NetArrow.CHEVRON))
        assertEquals("↑1KB/s", NetSpeedFormat.line(sample.copy(rxBytesPerSec = 0, txBytesPerSec = 1_024), NetUnit.AUTO, 1, NetArrow.CHEVRON))
        assertEquals("1KB/s", NetSpeedFormat.line(sample, NetUnit.AUTO, 1, NetArrow.NONE))
        assertTrue(NetSpeedFormat.isIdle(NetSpeedSample(100, 0, 0), 1_024))
        assertFalse(NetSpeedFormat.isIdle(NetSpeedSample(1_024, 0, 0), 1_024))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `采样间隔必须为正`() {
        NetSpeedSampler(0)
    }

    // ── 电池几何 ───────────────────────────────────────────────────────

    @Test
    fun `电池几何：读数未知不猜 0，五种样式边界`() {
        val known = BatteryArt.geometry(BatteryStyle.CAPSULE, 40f, 16f, 50, charging = false, showPercent = true, percentInside = true, lowThreshold = 20)
        val fill = known!!.fill!!
        val shell = known.shell!!
        assertEquals((shell.width - 16f * 0.24f) * 0.5f, fill.width, 0.01f)
        assertEquals("50", known.percentText)
        assertFalse(known.low)

        val unknown = BatteryArt.geometry(BatteryStyle.CAPSULE, 40f, 16f, BatteryArt.UNKNOWN_PERCENT, false, true, true, 20)!!
        assertNull("读数未知不画填充", unknown.fill)
        assertEquals(BatteryArt.UNAVAILABLE_TEXT, unknown.percentText)
        assertEquals(BatteryArt.UNAVAILABLE_TEXT, BatteryArt.outerPercentText(unknown, BatteryStyle.CAPSULE, true))

        assertTrue(BatteryArt.geometry(BatteryStyle.CAPSULE, 40f, 16f, 20, false, true, true, 20)!!.low)
        assertEquals("82%", BatteryArt.outerPercentText(BatteryArt.geometry(BatteryStyle.CAPSULE, 40f, 16f, 82, false, true, true, 20), BatteryStyle.CAPSULE, false))

        assertNull(BatteryArt.geometry(BatteryStyle.HIDDEN, 40f, 16f, 50, false, true, true, 20))
        assertNull(BatteryArt.geometry(BatteryStyle.PERCENT_ONLY, 40f, 16f, 50, false, true, true, 20)!!.shell)
    }

    @Test
    fun `环形电量：满电 360°、空电保留最小可见弧`() {
        val full = BatteryArt.geometry(BatteryStyle.RING, 20f, 20f, 100, false, false, false, 20)!!
        assertEquals(360f, full.ring!!.sweepDeg, 0.001f)
        val empty = BatteryArt.geometry(BatteryStyle.RING, 20f, 20f, 0, false, false, false, 20)!!
        assertEquals(4f, empty.ring!!.sweepDeg, 0.001f)
        assertNull(full.fill)
        assertNull(BatteryArt.geometry(BatteryStyle.RING, 20f, 20f, -1, false, false, false, 20)!!.ring)
    }

    @Test
    fun `iOS 胶囊：百分比画在图形内时不外置`() {
        val inside = BatteryArt.geometry(BatteryStyle.IOS_PILL, 48f, 14f, 66, charging = true, showPercent = true, percentInside = true, lowThreshold = 20)!!
        assertEquals("66", inside.percentText)
        assertTrue(inside.bolt)
        assertTrue(BatteryArt.percentIsInside(BatteryStyle.IOS_PILL, true))
        assertNull("画在胶囊内 → 不外置", BatteryArt.outerPercentText(inside, BatteryStyle.IOS_PILL, true))
        assertFalse(BatteryArt.percentIsInside(BatteryStyle.CAPSULE, true))
        val outside = BatteryArt.geometry(BatteryStyle.IOS_PILL, 48f, 14f, 66, true, true, false, 20)!!
        assertEquals("66", outside.percentText)
        assertEquals("66%", BatteryArt.outerPercentText(outside, BatteryStyle.IOS_PILL, false))
    }

    @Test
    fun `槽位高度与读数夹取`() {
        assertEquals(0f, BatteryArt.slotHeightFor(BatteryStyle.HIDDEN, 26f), 0.001f)
        assertEquals(13f, BatteryArt.slotHeightFor(BatteryStyle.CAPSULE, 26f), 0.001f)
        assertEquals(BatteryArt.UNKNOWN_PERCENT, BatteryArt.clampPercent(101))
        assertEquals(80, BatteryArt.clampPercent(80))
    }

    // ── 时钟 / 日历 / 农历 ─────────────────────────────────────────────

    @Test
    fun `时钟文本：12 24 小时制、秒、冒号闪烁`() {
        val time = LocalTime.of(15, 4, 5)
        assertEquals("15:04", ClockFormatter.time(time, hour12 = false, showSeconds = false, colonVisible = true))
        assertEquals("3:04", ClockFormatter.time(time, hour12 = true, showSeconds = false, colonVisible = true))
        assertEquals("15:04:05", ClockFormatter.time(time, hour12 = false, showSeconds = true, colonVisible = true))
        assertEquals("15 04", ClockFormatter.time(time, hour12 = false, showSeconds = false, colonVisible = false))
        assertEquals("12:05", ClockFormatter.time(LocalTime.MIDNIGHT.plusMinutes(5), hour12 = true, showSeconds = false, colonVisible = true))
        assertEquals("PM", ClockFormatter.meridiem(time, hour12 = true))
        assertNull(ClockFormatter.meridiem(time, hour12 = false))
    }

    @Test
    fun `冒号闪烁相位：每秒前半秒显示，后半秒留空`() {
        assertTrue(ClockFormatter.colonBlinkVisible(1_000L))
        assertTrue(ClockFormatter.colonBlinkVisible(1_499L))
        assertFalse(ClockFormatter.colonBlinkVisible(1_500L))
        assertFalse(ClockFormatter.colonBlinkVisible(1_999L))
        assertTrue("下一秒重新显示", ClockFormatter.colonBlinkVisible(2_000L))
        assertTrue(ClockFormatter.colonBlinkVisible(0L))
    }

    @Test
    fun `时钟 tick 边界：整秒与整分对齐`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = ZonedDateTime.of(2026, 12, 20, 10, 11, 12, 345_000_000, zone)
        val second = ZonedDateTime.of(2026, 12, 20, 10, 11, 13, 0, zone)
        val minute = ZonedDateTime.of(2026, 12, 20, 10, 12, 0, 0, zone)
        assertEquals(second.toInstant().toEpochMilli(), ClockFormatter.nextBoundaryMs(now.toInstant().toEpochMilli(), zone.id, showSeconds = true))
        assertEquals(minute.toInstant().toEpochMilli(), ClockFormatter.nextBoundaryMs(now.toInstant().toEpochMilli(), zone.id, showSeconds = false))
        assertEquals("UTC+08", ClockFormatter.zoneOffsetShort("Asia/Shanghai", now.toInstant().toEpochMilli()))
        assertEquals("UTC+05:30", ClockFormatter.zoneOffsetShort("Asia/Kolkata", now.toInstant().toEpochMilli()))
    }

    @Test
    fun `农历换算：官方逐日表黄金样本 1372 条逐条一致`() {
        val stream = javaClass.getResourceAsStream("/statusbar/lunar_golden.txt")
        assertTrue("黄金样本资源缺失", stream != null)
        var checked = 0
        stream!!.bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
            val parts = line.split(' ')
            val lunar = LunarCalendar.of(LocalDate.parse(parts[0]))
            assertEquals(parts[0], LunarDate(parts[1].toInt(), parts[2].toInt(), parts[3].toInt(), parts[4] == "1"), lunar)
            checked++
        }
        assertTrue("黄金样本过少：$checked", checked >= 1_300)
    }

    @Test
    fun `农历换算：春节与闰月初一（官方对照表事实；ICU 在 2027 年春节算错）`() {
        assertEquals(LunarDate(2024, 1, 1, false), LunarCalendar.of(LocalDate.of(2024, 2, 10)))
        assertEquals(LunarDate(2025, 1, 1, false), LunarCalendar.of(LocalDate.of(2025, 1, 29)))
        assertEquals(LunarDate(2026, 1, 1, false), LunarCalendar.of(LocalDate.of(2026, 2, 17)))
        assertEquals(LunarDate(2027, 1, 1, false), LunarCalendar.of(LocalDate.of(2027, 2, 6)))
        assertEquals(LunarDate(2023, 2, 1, true), LunarCalendar.of(LocalDate.of(2023, 3, 22)))
        assertEquals(LunarDate(2020, 4, 1, true), LunarCalendar.of(LocalDate.of(2020, 5, 23)))
        assertEquals(LunarDate(2025, 6, 1, true), LunarCalendar.of(LocalDate.of(2025, 7, 25)))
        assertEquals(2, LunarCalendar.leapMonth(2023))
        assertEquals(4, LunarCalendar.leapMonth(2020))
        assertEquals(6, LunarCalendar.leapMonth(2025))
        assertEquals(0, LunarCalendar.leapMonth(2024))
        assertEquals(0, LunarCalendar.leapMonth(2026))
        assertEquals(5, LunarCalendar.leapMonth(2028))
        assertEquals(3, LunarCalendar.leapMonth(2031))
    }

    @Test
    fun `农历换算：年初属上一农历年，支持范围外返回 null 不猜`() {
        assertEquals(LunarDate(1900, 11, 11, false), LunarCalendar.of(LocalDate.of(1901, 1, 1)))
        assertEquals(LunarDate(1900, 12, 1, false), LunarCalendar.of(LocalDate.of(1901, 1, 20)))
        assertEquals(LunarDate(1900, 12, 30, false), LunarCalendar.of(LocalDate.of(1901, 2, 18)))
        assertEquals(LunarDate(2099, 1, 1, false), LunarCalendar.of(LocalDate.of(2099, 1, 21)))
        assertNull(LunarCalendar.of(LocalDate.of(1900, 12, 31)))
        assertNull(LunarCalendar.of(LocalDate.of(2100, 1, 1)))
        assertEquals("冬月十二", LunarCalendar.of(LocalDate.of(2026, 12, 20))!!.text())
    }

    @Test
    fun `农历年表自洽：月长之和等于年长，闰月月份在域内`() {
        (1901..2099).forEach { year ->
            val months = (1..12).sumOf { LunarCalendar.monthDays(year, it) } + LunarCalendar.leapDays(year)
            assertEquals("农历 $year 年天数不自洽", LunarCalendar.yearDays(year), months)
            assertTrue(LunarCalendar.yearDays(year) in 353..385)
            assertTrue(LunarCalendar.leapMonth(year) in 0..12)
        }
        assertEquals(73, (1901..2099).count { LunarCalendar.leapMonth(it) != 0 })
    }

    @Test
    fun `农历命名、生肖与越界拒绝`() {
        assertEquals("冬月十一", LunarDate(2026, 11, 11, false).text())
        assertEquals("闰二月初一", LunarDate(2023, 2, 1, true).text())
        assertEquals("正月三十", LunarDate(2026, 1, 30, false).text())
        assertEquals("正月廿三", LunarDate(2026, 1, 23, false).text())
        assertEquals("腊月二十", LunarDate(2026, 12, 20, false).text())
        assertEquals("马年正月初一", LunarDate(2026, 1, 1, false).fullText())
        assertEquals("龙", LunarNaming.zodiac(2024))
        assertEquals("鼠", LunarNaming.zodiac(1900))
        assertEquals("猪", LunarNaming.zodiac(2031))
        assertEquals("13月40日", LunarNaming.text(13, 40, false))
        assertThrows<IllegalArgumentException> { LunarDate(2026, 13, 1, false) }
        assertThrows<IllegalArgumentException> { LunarDate(2026, 1, 31, false) }
        assertThrows<IllegalArgumentException> { LunarDate(2026, 0, 1, false) }
        assertThrows<IllegalArgumentException> { LunarDate(2026, 1, 0, false) }
    }

    @Test
    fun `日期行与倒计时`() {
        val date = LocalDate.of(2026, 12, 20)
        assertEquals("12月20日", CalendarLine.dateText(date, DateStyle.MD))
        assertEquals("20日12月", CalendarLine.dateText(date, DateStyle.DM))
        assertEquals("2026.12.20", CalendarLine.dateText(date, DateStyle.YMD))
        assertEquals("周日", CalendarLine.weekdayText(date))
        val lunar = LunarCalendar.of(date)
        assertEquals(LunarDate(2026, 11, 12, false), lunar)
        assertEquals(listOf("12月20日", "冬月十二"), CalendarLine.segments(date, CalendarTokens(), lunar))
        assertEquals(listOf("12月20日", "周日", "冬月十二"), CalendarLine.segments(date, CalendarTokens(showWeekday = true), lunar))
        assertEquals(listOf("12月20日"), CalendarLine.segments(date, CalendarTokens(showWeekday = false, lunar = false), lunar))
        assertEquals("换算未知不猜", listOf("12月20日"), CalendarLine.segments(date, CalendarTokens(), null))
        assertNull(CalendarLine.lunarText(null))

        assertEquals(5L, CountdownCalculator.daysLeft(date, LocalDate.of(2026, 12, 25)))
        assertEquals("考研 5 天", CountdownCalculator.label("考研", 5))
        assertEquals("考研 今天", CountdownCalculator.label("考研", 0))
        assertEquals("考研 已过 3 天", CountdownCalculator.label("考研", -3))
        assertEquals("倒计时 1 天", CountdownCalculator.label("  ", 1))
    }

    // ── 歌词 ───────────────────────────────────────────────────────────

    @Test
    fun `LRC 解析：多时间戳、元数据、逐字标记、排序`() {
        val raw = """
            [ti:歌名]
            [ar:歌手]
            [al:专辑]
            [00:01.00][00:05.50]第一句
            [00:03]第二句 <00:03.50>逐字
            [00:99.00]坏时间戳行
            纯文本行
            [00:02]第三句
        """.trimIndent()
        val ok = (LrcParser.parse(raw) as LrcParse.Ok).file
        assertEquals("歌名", ok.title)
        assertEquals("歌手", ok.artist)
        assertEquals(
            listOf(LrcLine(1_000, "第一句"), LrcLine(2_000, "第三句"), LrcLine(3_000, "第二句 逐字"), LrcLine(5_500, "第一句")),
            ok.lines,
        )
    }

    @Test
    fun `LRC 解析：offset 与截断、坏输入拒绝`() {
        // offset 是全局标签：正向偏移推迟歌词，负向偏移不得早于 0
        val delayed = (LrcParser.parse("[offset:+500]\n[00:01.00]a") as LrcParse.Ok).file
        assertEquals(listOf(LrcLine(1_500, "a")), delayed.lines)
        val early = (LrcParser.parse("[offset:-2500]\n[00:01.00]a\n[00:03.00]b") as LrcParse.Ok).file
        assertEquals(listOf(LrcLine(0, "a"), LrcLine(500, "b")), early.lines)
        val truncated = (LrcParser.parse("[00:01.00]" + "字".repeat(40)) as LrcParse.Ok).file
        assertEquals(32, truncated.lines.single().text.length)
        val loose = (LrcParser.parse("[00:01.00]" + "字".repeat(40), maxChars = 64) as LrcParse.Ok).file
        assertEquals(40, loose.lines.single().text.length)

        fun reject(message: String) = (LrcParser.parse(message) as LrcParse.Rejected).message
        assertEquals("歌词文件为空", reject("   "))
        assertEquals("没有任何带时间戳的歌词行", reject("只是一段纯文本"))
        assertEquals("没有任何带时间戳的歌词行", reject("[ti:只有元数据]"))
    }

    @Test
    fun `LRC 行数上限与时间轴查找`() {
        val many = (0 until LrcParser.MAX_LINES + 50).joinToString("\n") { "[%02d:%02d]行%d".format(it / 60, it % 60, it) }
        assertEquals(LrcParser.MAX_LINES, (LrcParser.parse(many) as LrcParse.Ok).file.lines.size)
        val lines = listOf(LrcLine(1_000, "a"), LrcLine(5_000, "b"))
        assertEquals(-1, LyricTimeline.indexAt(lines, 999))
        assertEquals(0, LyricTimeline.indexAt(lines, 1_000))
        assertEquals(0, LyricTimeline.indexAt(lines, 4_999))
        assertEquals(1, LyricTimeline.indexAt(lines, 5_000))
        assertEquals("b", LyricTimeline.lineAt(lines, 6_000)?.text)
        assertNull(LyricTimeline.lineAt(lines, 0))
        assertEquals(-1, LyricTimeline.indexAt(emptyList(), 10))
    }

    // ── 内容构建 / 监控格式化 / 图标黑名单 ──────────────────────────────

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
            fail("应当抛出 ${T::class.simpleName}")
        } catch (e: Throwable) {
            assertTrue("异常类型不符：$e", e is T)
        }
    }

    private val fixedMs: Long = ZonedDateTime.of(2026, 12, 20, 15, 4, 5, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()

    private fun content(contract: StatusBarContract, snapshot: BarSnapshot) = BarContentBuilder.build(contract, snapshot)

    @Test
    fun `内容构建：读不到给「—」不猜，空闲网速隐藏`() {
        val contract = StatusBarContract(
            features = FeatureFlags(netSpeed = true, battery = true, clock = false, metrics = true),
            tokens = ThemeTokens(metrics = MetricsTokens(items = listOf(MetricItem.MEMORY, MetricItem.BATTERY_TEMP, MetricItem.BOOT_TRAFFIC, MetricItem.BATTERY_VOLT))),
        )
        val unknown = content(contract, BarSnapshot(atMs = fixedMs, zone = "UTC"))
        assertEquals(BatteryArt.UNAVAILABLE_TEXT, unknown.batteryText)
        assertNull(unknown.netText)
        assertEquals(listOf(MetricItem.MEMORY to "内存—", MetricItem.BATTERY_TEMP to "温度—", MetricItem.BOOT_TRAFFIC to "流量—", MetricItem.BATTERY_VOLT to "电压—"), unknown.metrics)
        assertFalse(unknown.batteryLow)

        val known = content(
            contract,
            BarSnapshot(
                atMs = fixedMs, zone = "UTC", batteryPercent = 15,
                net = NetSpeedSample(2_048, 0, fixedMs),
                availableMemBytes = 3L * 1024 * 1024 * 1024 + 200L * 1024 * 1024,
                bootTrafficBytes = 5L * 1024 * 1024 * 1024,
                batteryTempCelsius = 36.46f, batteryVolt = 4.214f,
            ),
        )
        assertEquals("15%", known.batteryText)
        assertTrue(known.batteryLow)
        assertEquals("↓2KB/s ↑0KB/s", known.netText)
        assertEquals(listOf(MetricItem.MEMORY to "可用3.2G", MetricItem.BATTERY_TEMP to "温度36.5℃", MetricItem.BOOT_TRAFFIC to "流量5.0G", MetricItem.BATTERY_VOLT to "电压4.21V"), known.metrics)

        val idle = content(contract, BarSnapshot(atMs = fixedMs, zone = "UTC", net = NetSpeedSample(100, 0, fixedMs)))
        assertNull("空闲不显示网速", idle.netText)
    }

    @Test
    fun `内容构建：时钟、双时区、日历、倒计时、歌词、遮罩`() {
        val snapshot = BarSnapshot(atMs = fixedMs, zone = "UTC")
        val clock = content(StatusBarContract(features = FeatureFlags(clock = true)), snapshot)
        assertEquals("15:04", clock.clockText)
        assertEquals("15:04", clock.headline)
        val full = content(
            StatusBarContract(
                features = FeatureFlags(clock = true, calendar = true, customText = true),
                tokens = ThemeTokens(
                    clock = ClockTokens(showSeconds = true, secondZone = "Asia/Shanghai"),
                    calendar = CalendarTokens(showWeekday = true),
                ),
                customText = CustomTextConfig(countdown = CountdownConfig(label = "考研", targetDate = "2026-12-25")),
            ),
            snapshot.copy(lyric = "一句歌词", lyricPlaying = true, lunar = LunarCalendar.of(snapshot.date())),
        )
        assertEquals("15:04:05", full.clockText)
        assertEquals("23:04 UTC+08", full.secondZoneText)
        assertEquals(listOf("12月20日", "周日", "冬月十二"), full.calendarSegments)
        assertEquals("考研 5 天", full.countdownText)
        assertNull("未开启歌词不显示", full.lyricLine)

        val lyric = content(
            StatusBarContract(features = FeatureFlags(clock = false, lyrics = true)),
            snapshot.copy(lyric = "一句歌词", lyricPlaying = true),
        )
        assertEquals("一句歌词", lyric.lyricLine)
        assertTrue(lyric.lyricScrolling)
        assertEquals("一句歌词", lyric.marqueeText)
        assertEquals("", lyric.detail)

        val mask = content(
            StatusBarContract(features = FeatureFlags(iconHiding = true), iconHiding = IconHidingConfig(mode = IconHidingMode.OVERLAY_MASK, systemIcons = listOf(SystemIconId.BATTERY))),
            snapshot,
        )
        assertTrue(mask.maskSystemIcons)
        assertFalse(clock.maskSystemIcons)
    }

    @Test
    fun `监控数值格式化：定点、本地化无关`() {
        assertEquals("1.0G", MetricsFormat.bytes(1_073_741_824))
        assertEquals("3.7M", MetricsFormat.bytes(3L * 1024 * 1024 + 700L * 1024))
        assertEquals("1K", MetricsFormat.bytes(1_024))
        assertEquals("0K", MetricsFormat.bytes(-1))
        assertEquals("36.5℃", MetricsFormat.temperature(36.46f))
        assertEquals("4.21V", MetricsFormat.voltage(4.214f))
        assertEquals(BatteryArt.UNAVAILABLE_TEXT, MetricsFormat.temperature(Float.NaN))
        assertEquals("温度—", BarContentBuilder.metricText(MetricItem.BATTERY_TEMP, BarSnapshot(atMs = 0, zone = "UTC")))
    }

    @Test
    fun `图标黑名单：期望值稳定、读回须完全一致、恢复值如实`() {
        assertEquals("battery,wifi", IconBlacklistPlan.csv(setOf(SystemIconId.WIFI, SystemIconId.BATTERY)))
        assertEquals("", IconBlacklistPlan.csv(emptyList()))
        assertTrue(IconBlacklistPlan.parse("null").isEmpty())
        assertTrue(IconBlacklistPlan.parse(null).isEmpty())
        assertTrue(IconBlacklistPlan.matches("wifi,battery", setOf(SystemIconId.BATTERY, SystemIconId.WIFI)))
        assertFalse(IconBlacklistPlan.matches("wifi", setOf(SystemIconId.WIFI, SystemIconId.BATTERY)))
        assertEquals("未生效：电池", IconBlacklistPlan.difference("wifi", setOf(SystemIconId.WIFI, SystemIconId.BATTERY)))
        assertEquals("多出：闹钟", IconBlacklistPlan.difference("wifi,alarm_clock", setOf(SystemIconId.WIFI)))
        assertNull(IconBlacklistPlan.difference("wifi", setOf(SystemIconId.WIFI)))
        assertNull(IconBlacklistPlan.restoreValue("null"))
        assertNull(IconBlacklistPlan.restoreValue(null))
        assertEquals("wifi", IconBlacklistPlan.restoreValue("wifi"))
        assertEquals("未生效：Wi-Fi", IconBlacklistPlan.difference(null, setOf(SystemIconId.WIFI)))
        assertNull(IconBlacklistPlan.difference(null, emptyList()))
    }

    // ── 条内排布 ───────────────────────────────────────────────────────

    @Test
    fun `条内排布：左右贴边、垂直居中、跑马灯取两组之间空档`() {
        val plan = BarLayout.plan(
            widthPx = 360f, heightPx = 26f, paddingPx = 12f, gapPx = 4f, clockAlign = HorizAlign.LEFT,
            leading = listOf(BarItem(BarItemKey.CLOCK, 40f, 14f), BarItem(BarItemKey.DATE, 60f, 12f)),
            trailing = listOf(BarItem(BarItemKey.NET_SPEED, 50f, 11f), BarItem(BarItemKey.BATTERY, 30f, 10f)),
            clock = null, wantMarquee = true, minMarqueePx = 48f,
        )
        assertEquals(BarPlacement(BarItemKey.CLOCK, 12f, 6f, 40f, 14f), plan.leading[0])
        assertEquals(BarPlacement(BarItemKey.DATE, 56f, 7f, 60f, 12f), plan.leading[1])
        assertEquals(BarPlacement(BarItemKey.NET_SPEED, 264f, 7.5f, 50f, 11f), plan.trailing[0])
        assertEquals(BarPlacement(BarItemKey.BATTERY, 318f, 8f, 30f, 10f), plan.trailing[1])
        assertNull(plan.clock)
        val marquee = plan.marquee!!
        assertEquals(120f, marquee.left, 0.001f)
        assertEquals(140f, marquee.width, 0.001f)
        assertEquals(26f * BarLayout.MARQUEE_HEIGHT_FRACTION, marquee.height, 0.001f)
        assertEquals(4, plan.occupied.size)
    }

    @Test
    fun `条内排布：居中时钟时跑马灯取时钟两侧较宽一侧，过窄不产出`() {
        val base = BarLayout.plan(
            widthPx = 360f, heightPx = 26f, paddingPx = 12f, gapPx = 4f, clockAlign = HorizAlign.CENTER,
            leading = listOf(BarItem(BarItemKey.DATE, 60f, 12f)),
            trailing = listOf(BarItem(BarItemKey.BATTERY, 30f, 10f)),
            clock = BarItem(BarItemKey.CLOCK, 40f, 14f), wantMarquee = true, minMarqueePx = 48f,
        )
        assertEquals(160f, base.clock!!.left, 0.001f)
        assertEquals(144f, base.marquee!!.width, 0.001f)
        assertNull("两侧都不够宽 → 不硬塞", BarLayout.plan(360f, 26f, 12f, 4f, HorizAlign.CENTER, emptyList(), emptyList(), null, true, 400f).marquee)
        assertNull("不需要跑马灯", BarLayout.plan(360f, 26f, 12f, 4f, HorizAlign.LEFT, emptyList(), emptyList(), null, false, 48f).marquee)
        val emptyGroups = BarLayout.plan(360f, 26f, 12f, 4f, HorizAlign.LEFT, emptyList(), emptyList(), null, true, 48f).marquee!!
        assertEquals(12f, emptyGroups.left, 0.001f)
        assertEquals(336f, emptyGroups.width, 0.001f)
        assertThrows<IllegalArgumentException> { BarLayout.plan(0f, 26f, 0f, 0f, HorizAlign.LEFT, emptyList(), emptyList(), null, false, 0f) }
    }

    // ── 带禁区排布（N-SBAR-002 R2）────────────────────────────────────────
    //
    // 夹具：宽 360 px、高 26 px、内边距 12、间距 4；禁区 = 左 [0,88] / 右 [264,360] /
    // 居中 [152,208]，安全空档 = [92,148]（56 px）与 [212,260]（48 px）。

    private val zones = listOf(RectPx(0f, 0f, 88f, 26f), RectPx(264f, 0f, 360f, 26f), RectPx(152f, 0f, 208f, 26f))

    private fun planZones(
        leading: List<BarItem> = emptyList(),
        trailing: List<BarItem> = emptyList(),
        clock: BarItem? = null,
        clockAlign: HorizAlign = HorizAlign.LEFT,
        wantMarquee: Boolean = false,
        minMarquee: Float = 48f,
        forbidden: List<RectPx> = zones,
    ) = BarLayout.planWithZones(360f, 26f, 12f, 4f, clockAlign, leading, trailing, clock, wantMarquee, minMarquee, forbidden)

    @Test
    fun `带禁区排布：条目漂移进安全空档而不是贴着原状态栏图标`() {
        val plan = planZones(
            leading = listOf(BarItem(BarItemKey.NET_SPEED, 40f, 11f)),
            trailing = listOf(BarItem(BarItemKey.BATTERY, 20f, 10f)),
        )
        assertEquals(listOf(BarPlacement(BarItemKey.NET_SPEED, 92f, 7.5f, 40f, 11f)), plan.leading)
        assertEquals(listOf(BarPlacement(BarItemKey.BATTERY, 240f, 8f, 20f, 10f)), plan.trailing)
        assertTrue(plan.blocked.isEmpty())
        plan.occupied.forEach { placement ->
            zones.forEach { assertFalse("${placement.key} 压禁区", placement.rect().intersects(it)) }
        }
    }

    @Test
    fun `带禁区排布：放不下逐项进 blocked，不硬塞`() {
        val plan = planZones(leading = listOf(BarItem(BarItemKey.NET_SPEED, 60f, 11f)))
        assertTrue(plan.leading.isEmpty())
        assertEquals(listOf(BarItemKey.NET_SPEED), plan.blocked)
    }

    @Test
    fun `带禁区排布：跑马灯只取空档内剩余且够宽的一段`() {
        assertNull("两段剩余都不够 60 px", planZones(leading = listOf(BarItem(BarItemKey.NET_SPEED, 40f, 11f)), wantMarquee = true, minMarquee = 60f).marquee)
        val marquee = planZones(leading = listOf(BarItem(BarItemKey.NET_SPEED, 40f, 11f)), wantMarquee = true).marquee!!
        assertEquals(212f, marquee.left, 0.001f)
        assertEquals(48f, marquee.width, 0.001f)
        assertEquals(3.9f, marquee.top, 0.001f)
        assertEquals(26f * BarLayout.MARQUEE_HEIGHT_FRACTION, marquee.height, 0.001f)
    }

    @Test
    fun `带禁区排布：居中时钟落在能放下的最宽空档`() {
        val plan = planZones(clock = BarItem(BarItemKey.CLOCK, 40f, 14f), clockAlign = HorizAlign.CENTER)
        assertEquals(100f, plan.clock!!.left, 0.001f)
        assertTrue(plan.blocked.isEmpty())
        val tooWide = planZones(clock = BarItem(BarItemKey.CLOCK, 60f, 14f), clockAlign = HorizAlign.CENTER)
        assertNull(tooWide.clock)
        assertEquals(listOf(BarItemKey.CLOCK), tooWide.blocked)
    }

    @Test
    fun `带禁区排布：无禁区与整条排布一致`() {
        val leading = listOf(BarItem(BarItemKey.CLOCK, 40f, 14f))
        val trailing = listOf(BarItem(BarItemKey.BATTERY, 30f, 10f))
        val classic = BarLayout.plan(360f, 26f, 12f, 4f, HorizAlign.LEFT, leading, trailing, null, true, 48f)
        val zoned = planZones(leading, trailing, wantMarquee = true, forbidden = emptyList())
        assertEquals(classic.copy(blocked = emptyList()), zoned)
        assertEquals(listOf(BarPlacement(BarItemKey.CLOCK, 12f, 6f, 40f, 14f)), zoned.leading)
        assertEquals(listOf(BarPlacement(BarItemKey.BATTERY, 318f, 8f, 30f, 10f)), zoned.trailing)
    }

    @Test
    fun `带禁区排布：两组同空档保持间距，挤不下的一方进 blocked`() {
        // 只剩一块 [92,196] 的空档
        val forbidden = listOf(RectPx(0f, 0f, 88f, 26f), RectPx(200f, 0f, 360f, 26f))
        val fits = planZones(
            leading = listOf(BarItem(BarItemKey.NET_SPEED, 40f, 11f)),
            trailing = listOf(BarItem(BarItemKey.BATTERY, 40f, 10f)),
            forbidden = forbidden,
        )
        assertEquals(BarPlacement(BarItemKey.BATTERY, 156f, 8f, 40f, 10f), fits.trailing.single())
        assertEquals(BarPlacement(BarItemKey.NET_SPEED, 92f, 7.5f, 40f, 11f), fits.leading.single())
        assertTrue(fits.blocked.isEmpty())
        val crowded = planZones(
            leading = listOf(BarItem(BarItemKey.NET_SPEED, 64f, 11f)),
            trailing = listOf(BarItem(BarItemKey.BATTERY, 40f, 10f)),
            forbidden = forbidden,
        )
        assertTrue(crowded.leading.isEmpty())
        assertEquals(listOf(BarItemKey.NET_SPEED), crowded.blocked)
    }

    // ── 预设 ───────────────────────────────────────────────────────────

    @Test
    fun `皮肤预设：切换只换视觉 token，功能与策略保留`() {
        val before = StatusBarContract(
            features = FeatureFlags(netSpeed = true, lyrics = true),
            customText = CustomTextConfig(text = "_keep_"),
            launch = LaunchConfig(maxRetries = 1),
        )
        val after = StatusBarPresets.applyPreset(before, BarPreset.IOS)
        assertEquals(BarPreset.IOS, after.preset)
        assertEquals(HorizAlign.CENTER, after.tokens.clock.align)
        assertEquals(BatteryStyle.IOS_PILL, after.tokens.battery.style)
        assertEquals(before.features, after.features)
        assertEquals(before.customText, after.customText)
        assertEquals(1, after.launch.maxRetries)
        assertEquals(after, StatusBarPresets.applyPreset(before, BarPreset.IOS))
        assertEquals(StatusBarPresets.tokens(BarPreset.VIVO), StatusBarPresets.contract(BarPreset.VIVO).tokens)
        BarPreset.entries.forEach { preset ->
            assertTrue(StatusBarPresets.summary(preset).length in 1..24)
            assertTrue("预设 $preset 不合法：${validateStatusBarContract(StatusBarPresets.contract(preset))}", validateStatusBarContract(StatusBarPresets.contract(preset)).isEmpty())
        }
    }
}
