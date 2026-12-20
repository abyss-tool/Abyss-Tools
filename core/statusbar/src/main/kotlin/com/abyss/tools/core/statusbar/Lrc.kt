package com.abyss.tools.core.statusbar

import kotlin.math.max

/** 一行歌词（时间戳 + 文本，已截断到契约 maxChars）。 */
data class LrcLine(val timeMs: Long, val text: String)

data class LrcFile(
    val lines: List<LrcLine>,
    val title: String?,
    val artist: String?,
) {
    init {
        require(lines.size <= LrcParser.MAX_LINES) { "歌词行数超限：${lines.size}" }
    }
}

sealed interface LrcParse {
    data class Ok(val file: LrcFile) : LrcParse
    data class Rejected(val message: String) : LrcParse
}

/**
 * `.lrc` 解析器（纯 JVM，FR-LYR-003）。
 *
 * 支持：`[mm:ss]` / `[mm:ss.xx]` / `[mm:ss.xxx]`、一行多时间戳、元数据
 * `[ti:]` `[ar:]`、`[offset:±ms]`、增强歌词的逐字标记 `<mm:ss.xx>`（剥离）。
 * fail-closed：没有任何带时间戳的歌词行 → 拒绝（不把纯文本当歌词）；
 * 体量上限 [MAX_LINES] 行 / 单行按 maxChars 截断（超长行截断而非拒绝）。
 */
object LrcParser {

    const val MAX_LINES = 5_000
    private val TAG = Regex("""\[([^\[\]]{1,32})]""")
    private val TIME = Regex("""^(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?$""")
    private val WORD_MARK = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")
    private val OFFSET = Regex("""^[+-]\d{1,7}$""")

    fun parse(raw: String, maxChars: Int = 32): LrcParse {
        if (raw.isBlank()) return LrcParse.Rejected("歌词文件为空")
        val limit = maxChars.coerceIn(TokenBounds.LYRIC_MAX_CHARS_MIN, TokenBounds.LYRIC_MAX_CHARS_MAX)
        var offsetMs = 0L
        var title: String? = null
        var artist: String? = null
        val found = ArrayList<LrcLine>()
        for (rawLine in raw.removePrefix("\uFEFF").lineSequence()) {
            if (found.size >= MAX_LINES) break
            val line = rawLine.trimEnd('\r').trim()
            if (line.isEmpty() || !line.startsWith("[")) continue
            // 行首逐个解析标签：时间戳 → 歌词时间点；其余 → 元数据
            var cursor = 0
            var stampCount = 0
            while (cursor < line.length && line[cursor] == '[') {
                val close = line.indexOf(']', cursor + 1)
                if (close < 0) break
                val inner = line.substring(cursor + 1, close)
                val time = TIME.matchEntire(inner)
                if (time != null) {
                    val seconds = time.groupValues[2].toLong()
                    if (seconds > 59) break
                    val fracRaw = time.groupValues[3]
                    val millis = when (fracRaw.length) {
                        0 -> 0L
                        1 -> fracRaw.toLong() * 100
                        2 -> fracRaw.toLong() * 10
                        else -> fracRaw.take(3).toLong()
                    }
                    found.add(LrcLine(time.groupValues[1].toLong() * 60_000 + seconds * 1_000 + millis, ""))
                    stampCount++
                } else {
                    val meta = inner.split(':', limit = 2)
                    val value = meta.getOrNull(1)?.trim()
                    when (meta[0].lowercase()) {
                        "ti" -> title = value?.takeIf { it.isNotEmpty() }
                        "ar" -> artist = value?.takeIf { it.isNotEmpty() }
                        "offset" -> if (value != null && OFFSET.matches(value)) offsetMs = value.toLong()
                        // 其余元数据（al / by / re / tool / length …）忽略
                    }
                }
                cursor = close + 1
            }
            if (stampCount == 0) continue
            val text = WORD_MARK.replace(line.substring(cursor), "").trim().take(limit)
            // 同一行的多个时间戳共享同一段文本：回填到刚才追加的空行
            for (index in found.size - stampCount until found.size) {
                found[index] = found[index].copy(text = text)
            }
        }
        if (found.isEmpty()) return LrcParse.Rejected("没有任何带时间戳的歌词行")
        val lines = found
            .map { it.copy(timeMs = max(0L, it.timeMs + offsetMs)) }
            .sortedBy { it.timeMs }
        return LrcParse.Ok(LrcFile(lines, title, artist))
    }
}

/** 歌词时间轴查找（二分，纯函数）：给定播放位置 → 当前行下标。 */
object LyricTimeline {

    /** 行下标；-1 = 尚在首句之前（诚实显示「暂无」而不是硬塞第一句）。 */
    fun indexAt(lines: List<LrcLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.size - 1
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }

    fun lineAt(lines: List<LrcLine>, positionMs: Long): LrcLine? {
        val index = indexAt(lines, positionMs)
        return if (index < 0) null else lines[index]
    }

    /** 按契约 maxChars 截断（导入已截断，此处兜底导出的越界情况）。 */
    fun clamp(text: String, maxChars: Int): String = text.take(maxChars.coerceIn(1, 512))
}
