package com.abyss.tools.core.statusbar

import java.net.URLEncoder
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 在线歌词（LRCLIB，https://lrclib.net）：免费开放、不需要密钥的歌词库。
 *
 * 这里只有纯函数 —— 拼请求、解析响应、按时长挑出最接近的一版；网络由上层注入，
 * 单测不依赖任何外部服务。
 */
object OnlineLyrics {

    const val HOST = "lrclib.net"
    const val BASE_URL = "https://$HOST"

    /**
     * 时长相差在这个秒数以内才认为是同一首歌。接口的精确查询自带 ±2 秒的口径，
     * 这里略放宽一点是为了容纳「歌曲前后多几秒静音」的版本差异。
     */
    const val DURATION_TOLERANCE_SEC = 3

    private val json = Json { ignoreUnknownKeys = true }

    /** 一首曲子的查询条件：来自媒体会话的歌名、歌手、专辑与时长。 */
    data class Query(val title: String, val artist: String?, val album: String?, val durationSec: Int?) {
        /** 「同一首歌只查一次」的缓存键；歌名为空时不查询。 */
        val key: String?
            get() {
                val name = title.trim()
                if (name.isEmpty()) return null
                return listOf(name, artist?.trim().orEmpty(), album?.trim().orEmpty(), durationSec?.toString().orEmpty())
                    .joinToString("\u0001")
            }
    }

    /** 一条搜索结果。 */
    data class Track(val title: String, val artist: String, val durationSec: Int?, val syncedLyrics: String?) {
        /** 带时间轴的歌词；只有纯歌词、或歌词解析不了时为 null。 */
        val lrc: LrcFile?
            get() = syncedLyrics?.let { raw ->
                (LrcParser.parse(raw, TokenBounds.LYRIC_MAX_CHARS_MAX) as? LrcParse.Ok)?.file
            }
    }

    /** 精确查询：专辑与时长可选，带上命中率更高。响应是一首曲子，查不到是 404。 */
    fun exactUrl(query: Query): String = "$BASE_URL/api/get" + queryString(
        "artist_name" to query.artist,
        "track_name" to query.title,
        "album_name" to query.album,
        "duration" to query.durationSec?.toString(),
    )

    /** 模糊查询：精确查不到时用。响应是一个数组。 */
    fun searchUrl(query: Query): String = "$BASE_URL/api/search" + queryString(
        "artist_name" to query.artist,
        "track_name" to query.title,
    )

    /** `/api/get` 的单曲响应；形态不对返回 null。 */
    fun parseTrack(body: String): Track? = runCatching { toTrack(json.parseToJsonElement(body).jsonObject) }.getOrNull()

    /** `/api/search` 的数组响应（保持服务端返回的顺序）；形态不对返回空列表。 */
    fun parseSearch(body: String): List<Track> = runCatching {
        json.parseToJsonElement(body).jsonArray.mapNotNull { element ->
            runCatching { toTrack(element.jsonObject) }.getOrNull() // 理由：单条候选解析失败只丢弃该候选，不影响其余搜索结果
        }
    }.getOrDefault(emptyList())

    /**
     * 从候选里挑一首：优先带时间轴歌词、且时长对得上的。
     * 不知道时长时取第一条带时间轴歌词的；知道时长但对不上时不猜（宁可没有歌词）。
     */
    fun pick(tracks: List<Track>, durationSec: Int?): Track? {
        val synced = tracks.filter { it.lrc != null }
        if (synced.isEmpty()) return null
        if (durationSec == null) return synced.first()
        return synced
            .filter { it.durationSec != null && abs(it.durationSec - durationSec) <= DURATION_TOLERANCE_SEC }
            // 前置不变量：上一行 filter 已保留 durationSec 非空的候选，此处解引用安全
            .minByOrNull { abs(it.durationSec!! - durationSec) }
    }

    private fun toTrack(obj: kotlinx.serialization.json.JsonObject): Track? {
        val title = obj["trackName"]?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null } ?: return null
        return Track(
            title = title,
            artist = obj["artistName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            durationSec = obj["duration"]?.jsonPrimitive?.intOrNull,
            syncedLyrics = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull,
        )
    }

    private fun queryString(vararg parts: Pair<String, String?>): String {
        val encoded = parts.mapNotNull { (name, value) ->
            value?.trim()?.takeIf { it.isNotEmpty() }?.let { "$name=${encode(it)}" }
        }
        return if (encoded.isEmpty()) "" else "?" + encoded.joinToString("&")
    }

    internal fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
