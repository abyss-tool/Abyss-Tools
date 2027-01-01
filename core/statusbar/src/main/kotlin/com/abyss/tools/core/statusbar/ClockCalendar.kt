package com.abyss.tools.core.statusbar

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 时钟文本（纯函数；Android 侧按秒对齐 tick 后调用）。 */
object ClockFormatter {

    fun time(time: LocalTime, hour12: Boolean, showSeconds: Boolean, colonVisible: Boolean): String {
        val sep = if (colonVisible) ":" else " "
        val minute = time.minute.toString().padStart(2, '0')
        return if (hour12) {
            val raw = time.hour % 12
            val hour = if (raw == 0) 12 else raw
            val base = "$hour$sep$minute"
            if (showSeconds) "$base$sep${time.second.toString().padStart(2, '0')}" else base
        } else {
            val base = time.hour.toString().padStart(2, '0') + sep + minute
            if (showSeconds) "$base$sep${time.second.toString().padStart(2, '0')}" else base
        }
    }

    /**
     * 冒号闪烁的相位：每秒的前半秒显示冒号，后半秒留空。
     * 渲染层逐帧据此决定画不画冒号 —— 不依赖供数引擎按半秒重新生成文本。
     */
    fun colonBlinkVisible(nowMs: Long): Boolean = nowMs % 1000L < 500L

    /** 12 小时制的上 / 下午标（24 小时制返回 null）。 */
    fun meridiem(time: LocalTime, hour12: Boolean): String? =
        if (!hour12) null else if (time.hour < 12) "AM" else "PM"

    /** 下一个对齐边界（毫秒时间戳）：秒级显示逐秒 tick，否则对齐到下一整分钟。 */
    fun nextBoundaryMs(nowMs: Long, zone: String, showSeconds: Boolean): Long {
        val zoned = Instant.ofEpochMilli(nowMs).atZone(ZoneId.of(zone))
        val seconds = if (showSeconds) zoned.second else 0
        val base = zoned.toLocalDate().atTime(zoned.hour, zoned.minute, seconds).atZone(zoned.zone)
        val stepMs = if (showSeconds) 1_000L else 60_000L
        return base.toInstant().toEpochMilli() + stepMs
    }

    fun at(nowMs: Long, zone: String): LocalTime = Instant.ofEpochMilli(nowMs).atZone(ZoneId.of(zone)).toLocalTime()

    fun zoneOffsetShort(zoneId: String, atMs: Long): String? = runCatching {
        val totalMinutes = Instant.ofEpochMilli(atMs).atZone(ZoneId.of(zoneId)).offset.totalSeconds / 60
        val sign = if (totalMinutes < 0) "-" else "+"
        val abs = kotlin.math.abs(totalMinutes)
        val hours = (abs / 60).toString().padStart(2, '0')
        val minutes = abs % 60
        "UTC$sign$hours" + if (minutes == 0) "" else ":" + minutes.toString().padStart(2, '0')
    }.getOrNull()
}

/**
 * 农历日期（纯数据 + 命名）。
 */
data class LunarDate(val year: Int, val month: Int, val day: Int, val leap: Boolean) {
    init {
        require(month in 1..12 && day in 1..30) { "农历月日越界：$month-$day" }
    }

    /** 例：「冬月十一」；闰月为「闰二月十五」。 */
    fun text(): String = LunarNaming.text(month, day, leap)

    /** 例：「马年正月初一」。 */
    fun fullText(): String = "${LunarNaming.zodiac(year)}年${text()}"
}

object LunarNaming {
    val MONTH_NAMES = listOf("正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月")
    val DAY_NAMES = listOf(
        "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
    )
    private val ZODIAC = listOf("鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪")

    /** 生肖（以农历年为准；2024 龙 / 2026 马）。 */
    fun zodiac(lunarYear: Int): String = ZODIAC[((lunarYear - 4) % 12 + 12) % 12]

    fun text(month: Int, day: Int, leap: Boolean): String =
        (if (leap) "闰" else "") + MONTH_NAMES.getOrElse(month - 1) { "${month}月" } +
            DAY_NAMES.getOrElse(day - 1) { "${day}日" }
}

/**
 * 农历换算（纯 JVM）：公历 → 农历。
 *
 * 数据表来源：香港天文台《公历与农历日期对照表》逐日文本（1901–2100）经
 * `scripts/gen_lunar_table.py` 机械换算得到的年表（农历日期是客观事实；生成器
 * 以「年表重放 = 官方逐日表」逐日自检）。选型经过（ADR-021 D-5）：
 *  - 凭记忆手敲的通行 hex 表被黄金样本证伪（1946 年起漂移）→ 弃用；
 *  - 平台 ICU `ChineseCalendar` 在 2027-02-06（正月初一）等 12 个年份与官方表不符
 *    （抽样 5592 天错 34 天）→ 弃用；
 *  - 最终以官方逐日表为唯一事实源，单测用官方抽样逐条钉死。
 *
 * 编码：每农历年一个 16 位值 —— bit 0–3 闰月月份（0 = 无）、bit (16 - m) 第 m 月是否
 * 大月（30 天）、bit 16 闰月是否大月。表首项（农历 1900 年）只登记十一、十二两个月的
 * 大小，供 1901 年初日期换算；支持范围 1901-01-01 – 2099-12-31，越界返回 null（不猜）。
 */
object LunarCalendar {

    private val TABLE = intArrayOf(
        0x0008, 0x4ae0, 0xa570, 0x54d5, 0xd260, 0xd950, 0x16554, 0x56a0, 0x9ad0, 0x55d2, // 农历 1900–1909
        0x4ae0, 0xa5b6, 0xa4d0, 0xd250, 0x1d255, 0xb540, 0xd6a0, 0xada2, 0x95b0, 0x14977, // 农历 1910–1919
        0x4970, 0xa4b0, 0xb4b5, 0x6a50, 0x6d40, 0x1ab54, 0x2b60, 0x9570, 0x52f2, 0x4970, // 农历 1920–1929
        0x6566, 0xd4a0, 0xea50, 0x16a95, 0x5ad0, 0x2b60, 0x186e3, 0x92e0, 0x1c8d7, 0xc950, // 农历 1930–1939
        0xd4a0, 0x1d8a6, 0xb550, 0x56a0, 0x1a5b4, 0x25d0, 0x92d0, 0xd2b2, 0xa950, 0xb557, // 农历 1940–1949
        0x6ca0, 0xb550, 0x15355, 0x4da0, 0xa5b0, 0x14573, 0x52b0, 0xa9a8, 0xe950, 0x6aa0, // 农历 1950–1959
        0xaea6, 0xab50, 0x4b60, 0xaae4, 0xa570, 0x5260, 0xf263, 0xd950, 0x5b57, 0x56a0, // 农历 1960–1969
        0x96d0, 0x4dd5, 0x4ad0, 0xa4d0, 0xd4d4, 0xd250, 0xd558, 0xb540, 0xb6a0, 0x195a6, // 农历 1970–1979
        0x95b0, 0x49b0, 0xa974, 0xa4b0, 0xb27a, 0x6a50, 0x6d40, 0xaf46, 0xab60, 0x9570, // 农历 1980–1989
        0x4af5, 0x4970, 0x64b0, 0x74a3, 0xea50, 0x6b58, 0x5ac0, 0xab60, 0x96d5, 0x92e0, // 农历 1990–1999
        0xc960, 0xd954, 0xd4a0, 0xda50, 0x7552, 0x56a0, 0xabb7, 0x25d0, 0x92d0, 0xcab5, // 农历 2000–2009
        0xa950, 0xb4a0, 0xbaa4, 0xad50, 0x55d9, 0x4ba0, 0xa5b0, 0x15176, 0x52b0, 0xa930, // 农历 2010–2019
        0x7954, 0x6aa0, 0xad50, 0x5b52, 0x4b60, 0xa6e6, 0xa4e0, 0xd260, 0xea65, 0xd530, // 农历 2020–2029
        0x5aa0, 0x76a3, 0x96d0, 0x4afb, 0x4ad0, 0xa4d0, 0x1d0b6, 0xd250, 0xd520, 0xdd45, // 农历 2030–2039
        0xb5a0, 0x56d0, 0x55b2, 0x49b0, 0xa577, 0xa4b0, 0xaa50, 0x1b255, 0x6d20, 0xada0, // 农历 2040–2049
        0x14b63, 0x9370, 0x49f8, 0x4970, 0x64b0, 0x168a6, 0xea50, 0x6aa0, 0x1a6c4, 0xaae0, // 农历 2050–2059
        0x92e0, 0xd2e3, 0xc960, 0xd557, 0xd4a0, 0xda50, 0x5d55, 0x56a0, 0xa6d0, 0x55d4, // 农历 2060–2069
        0x52d0, 0xa9b8, 0xa950, 0xb4a0, 0xb6a6, 0xad50, 0x55a0, 0xaba4, 0xa5b0, 0x52b0, // 农历 2070–2079
        0xb273, 0x6930, 0x7337, 0x6aa0, 0xad50, 0x14b55, 0x4b60, 0xa570, 0x54e4, 0xd160, // 农历 2080–2089
        0xe968, 0xd520, 0xdaa0, 0x16aa6, 0x56d0, 0x4ae0, 0xa9d4, 0xa2d0, 0xd150, 0xf252, // 农历 2090–2099
    )

    private const val TABLE_BASE_YEAR = 1900
    private val BASE_DATE: LocalDate = LocalDate.of(1901, 2, 19)
    private val PARTIAL_MONTH11_START: LocalDate = LocalDate.of(1900, 12, 22)
    private val MIN_DATE: LocalDate = LocalDate.of(1901, 1, 1)
    private val MAX_DATE: LocalDate = LocalDate.of(2099, 12, 31)

    fun leapMonth(lunarYear: Int): Int = info(lunarYear) and 0xf

    fun leapDays(lunarYear: Int): Int {
        val leap = leapMonth(lunarYear)
        return when {
            leap == 0 -> 0
            info(lunarYear) and 0x10000 != 0 -> 30
            else -> 29
        }
    }

    fun monthDays(lunarYear: Int, month: Int): Int = if (info(lunarYear) and (0x10000 shr month) != 0) 30 else 29

    fun yearDays(lunarYear: Int): Int {
        var sum = 348
        var bit = 0x8000
        while (bit > 0x8) {
            if (info(lunarYear) and bit != 0) sum++
            bit = bit shr 1
        }
        return sum + leapDays(lunarYear)
    }

    private fun info(lunarYear: Int): Int = TABLE[lunarYear - TABLE_BASE_YEAR]

    /** 公历 → 农历；支持范围外返回 null（不猜）。 */
    fun of(date: LocalDate): LunarDate? {
        if (date.isBefore(MIN_DATE) || date.isAfter(MAX_DATE)) return null
        if (date.isBefore(BASE_DATE)) {
            // 年初仍属农历 1900 年的十一 / 十二月
            val fromMonth11 = (date.toEpochDay() - PARTIAL_MONTH11_START.toEpochDay()).toInt()
            val month11Length = if (TABLE[0] and (1 shl 4) != 0) 30 else 29
            return if (fromMonth11 < month11Length) {
                LunarDate(1900, 11, fromMonth11 + 1, leap = false)
            } else {
                LunarDate(1900, 12, fromMonth11 - month11Length + 1, leap = false)
            }
        }
        // offset = 距当年正月初一的天数，逐农历年累减
        var offset = (date.toEpochDay() - BASE_DATE.toEpochDay()).toInt()
        var lunarYear = BASE_DATE.year
        while (offset >= yearDays(lunarYear)) {
            offset -= yearDays(lunarYear)
            lunarYear++
        }
        // 农历年内：正月…腊月顺序推进，闰月紧随同名月份之后（闰二月 = 二月之后）
        val leap = leapMonth(lunarYear)
        for (month in 1..12) {
            val length = monthDays(lunarYear, month)
            if (offset < length) return LunarDate(lunarYear, month, offset + 1, leap = false)
            offset -= length
            if (leap == month) {
                val leapLength = leapDays(lunarYear)
                if (offset < leapLength) return LunarDate(lunarYear, month, offset + 1, leap = true)
                offset -= leapLength
            }
        }
        // 年表自洽（生成器逐日自检），正常不可达；万一到达也不猜 —— 返回 null
        return null
    }
}

/** 倒计时日（考研 / 节假日等「还有 N 天」）。 */
object CountdownCalculator {
    fun daysLeft(today: LocalDate, target: LocalDate): Long = target.toEpochDay() - today.toEpochDay()

    /** 「考研 12 天」/「考研 今天」/「考研 已过 3 天」。 */
    fun label(name: String, daysLeft: Long): String {
        val prefix = name.trim().ifEmpty { "倒计时" }
        return when {
            daysLeft == 0L -> "$prefix 今天"
            daysLeft > 0 -> "$prefix $daysLeft 天"
            else -> "$prefix 已过 ${-daysLeft} 天"
        }
    }
}

/** 日期行片段（公历 / 星期 / 农历，按开关拼接）。 */
object CalendarLine {
    private val WEEKDAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun dateText(date: LocalDate, style: DateStyle): String = when (style) {
        DateStyle.MD -> "${date.monthValue}月${date.dayOfMonth}日"
        DateStyle.DM -> "${date.dayOfMonth}日${date.monthValue}月"
        DateStyle.YMD -> "${date.year}.${date.monthValue}.${date.dayOfMonth}"
    }

    fun weekdayText(date: LocalDate): String = WEEKDAYS[date.dayOfWeek.value - 1]

    /** 农历片段：换算结果为 null（平台不支持的年代）→ 不显示，不猜。 */
    fun lunarText(lunar: LunarDate?): String? = lunar?.text()

    fun segments(date: LocalDate, tokens: CalendarTokens, lunar: LunarDate? = null): List<String> = buildList {
        if (tokens.showDate) add(dateText(date, tokens.dateStyle))
        if (tokens.showWeekday) add(weekdayText(date))
        if (tokens.lunar) lunarText(lunar)?.let { add(it) }
    }
}
