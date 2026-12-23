package com.abyss.tools.feature.clipboard

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * 剪贴板文本的三件纯函数工具（零 Android 依赖，可单测）：单条截断、预览压缩、
 * 时间人话化。
 */
object ClipboardText {

    /**
     * 单条文本上限（字符数）。两处共用：用户服务推送前截断（Binder 事务有
     * ~1MB 上限，整文件级文本不能原样过 Binder），应用进程落盘前再收口一次。
     * 取 5000：命令 / 链接 / 验证码 / 代码片段都在其内，最坏 200 条 × 5000 字符
     * 的落盘体量仍在数 MB 以内。
     */
    const val MAX_CHARS = 5_000

    /** 截断结果：[text] 为收口后的文本，[truncated] 表示原文被裁掉过。 */
    data class Clip(val text: String, val truncated: Boolean)

    /**
     * 截断到 [MAX_CHARS] 个字符。不改动任何其它字符（换行 / 空白原样保留 ——
     * 「点击复制回剪贴板」必须还原用户复制的内容）。
     * 截断点落在代理对（emoji 等增补字符）中间时向前让一位，不产生半个字符。
     */
    fun truncate(raw: String, maxChars: Int = MAX_CHARS): Clip {
        require(maxChars > 0) { "maxChars must be positive: $maxChars" }
        if (raw.length <= maxChars) return Clip(raw, truncated = false)
        var cut = maxChars
        if (raw[cut - 1].isHighSurrogate() && raw[cut].isLowSurrogate()) {
            cut -= 1
        }
        return Clip(raw.substring(0, cut), truncated = true)
    }
}

/**
 * 列表预览：换行与连续空白压成单个空格，超过 [MAX_CHARS] 截断并加省略号。
 * 预览只用于展示，完整内容仍以条目原文为准。
 */
object ClipboardPreview {

    /** 预览字符上限。 */
    const val MAX_CHARS = 120

    private val whitespace = Regex("[\\s\\u00A0\\u3000]+")

    /** 压缩空白并截断；空白文本返回空串（不显示占位假内容）。 */
    fun of(text: String, maxChars: Int = MAX_CHARS): String {
        require(maxChars > 0) { "maxChars must be positive: $maxChars" }
        val collapsed = whitespace.replace(text, " ").trim()
        if (collapsed.length <= maxChars) return collapsed
        var cut = maxChars
        if (collapsed[cut - 1].isHighSurrogate() && collapsed[cut].isLowSurrogate()) {
            cut -= 1
        }
        return collapsed.substring(0, cut) + "…"
    }
}

/**
 * 时间人话化：一分钟内「刚刚」，一小时内「N 分钟前」，其后按「今天 / 昨天 /
 * 本年 / 跨年」逐级给出绝对时间。时区显式入参（单测固定时区，结果可复现）。
 */
object ClipboardTime {

    private const val MINUTE_MS = 60_000L
    private const val HOUR_MS = 3_600_000L

    /** 时间未知（非正值）时的诚实占位。 */
    const val UNKNOWN = "时间未知"

    fun format(
        epochMs: Long,
        nowEpochMs: Long,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (epochMs <= 0L) return UNKNOWN
        val elapsed = nowEpochMs - epochMs
        if (elapsed >= 0L && elapsed < MINUTE_MS) return "刚刚"
        if (elapsed >= MINUTE_MS && elapsed < HOUR_MS) return "${elapsed / MINUTE_MS} 分钟前"

        val then = Calendar.getInstance(zone).apply { timeInMillis = epochMs }
        val now = Calendar.getInstance(zone).apply { timeInMillis = nowEpochMs }
        val clock = two(then.get(Calendar.HOUR_OF_DAY)) + ":" + two(then.get(Calendar.MINUTE))
        return when {
            sameDay(then, now) -> "今天 $clock"
            sameDay(then, daysAgo(now, 1)) -> "昨天 $clock"
            then.get(Calendar.YEAR) == now.get(Calendar.YEAR) ->
                two(then.get(Calendar.MONTH) + 1) + "-" + two(then.get(Calendar.DAY_OF_MONTH)) + " $clock"
            else -> SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply {
                this.timeZone = zone
            }.format(Date(epochMs))
        }
    }

    private fun sameDay(a: Calendar, b: Calendar): Boolean =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

    private fun daysAgo(base: Calendar, days: Int): Calendar =
        (base.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -days) }

    private fun two(value: Int): String = if (value < 10) "0$value" else value.toString()
}
