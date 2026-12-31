package com.abyss.tools.core.statusbar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 播放器写进媒体会话的歌词。
 *
 * 平台 `MediaMetadata` 没有公开的歌词键；但不少播放器会按厂商的车载 / 锁屏歌词约定，
 * 把整首带时间轴的歌词、或「当前这一行」写进自定义键。这里只认已知的几组键：
 * 取得到就按时间轴同步，取不到就当没有 —— 不猜，也不拿标题硬凑成歌词。
 */
object SessionLyrics {

    /** 整首歌词所在的键：值要么是 JSON（歌词在 [LYRIC_FIELDS] 某个字段里），要么直接是 LRC 文本。 */
    val WHOLE_KEYS: List<String> = listOf(
        "lyricInfo",
        "android.honor.media.metadata.LYRICS_WHOLE",
        "ucar.media.metadata.LYRICS_WHOLE",
    )

    /** 「当前这一行」所在的键：由播放器自己推进，没有时间轴。 */
    const val LINE_KEY = "ucar.media.metadata.LYRICS_LINE"

    /** 歌词状态所在的键：0 = 正常，1 = 暂无歌词或纯音乐。 */
    const val STATUS_KEY = "ucar.media.metadata.LYRICS_STATUS"
    const val STATUS_UNAVAILABLE = 1L

    /** JSON 里放整首歌词的字段名（按顺序取第一个非空的）。 */
    private val LYRIC_FIELDS = listOf("lyric", "lrc", "lyrics", "syncedLyrics")
    private const val MAX_CHARS = 256 * 1024

    /** 从媒体会话元数据里取到的歌词。 */
    data class Extracted(
        /** 整首带时间轴的歌词；null = 播放器没有提供，或提供了但无法解析。 */
        val lyrics: LrcFile?,
        /** 播放器直接给出的当前歌词行（没有时间轴）；null = 没有。 */
        val line: String?,
    ) {
        val present: Boolean get() = lyrics != null || line != null
    }

    /**
     * 从元数据里提取歌词。
     *
     * @param lookup 按键取字符串（`MediaMetadata::getString`）
     * @param status 按键取歌词状态（`MediaMetadata::getLong`）；取不到传 null
     */
    fun extract(lookup: (String) -> String?, status: Long? = null): Extracted {
        if (status == STATUS_UNAVAILABLE) return Extracted(null, null)
        for (key in WHOLE_KEYS) {
            val lyrics = lookup(key)?.let { parseWhole(it) }
            if (lyrics != null) return Extracted(lyrics, null)
        }
        return Extracted(null, lookup(LINE_KEY)?.let { clean(it) })
    }

    /** 整首歌词文本 → 时间轴：是 JSON 就取歌词字段，否则按 LRC 解析；解析不了返回 null。 */
    fun parseWhole(raw: String): LrcFile? {
        val text = clean(raw) ?: return null
        val body = if (text.startsWith("{")) lyricField(text) ?: return null else text
        return (LrcParser.parse(body, TokenBounds.LYRIC_MAX_CHARS_MAX) as? LrcParse.Ok)?.file
    }

    private fun lyricField(json: String): String? = runCatching {
        val root = Json.parseToJsonElement(json).jsonObject
        if (root["noLyric"]?.jsonPrimitive?.booleanOrNull == true) return null
        LYRIC_FIELDS.firstNotNullOfOrNull { field -> root[field]?.jsonPrimitive?.contentOrNull }
    }.getOrNull() // 理由：歌词字段不是合法 JSON 时按「没有歌词」处理，是可选展示数据

    /** 去掉控制字符（保留换行）并限长；空文本返回 null。 */
    private fun clean(raw: String): String? {
        if (raw.isEmpty() || raw.length > MAX_CHARS) return null
        val text = raw.filterNot { it.isISOControl() && it != '\n' && it != '\r' }.trim()
        return text.ifEmpty { null }
    }
}
