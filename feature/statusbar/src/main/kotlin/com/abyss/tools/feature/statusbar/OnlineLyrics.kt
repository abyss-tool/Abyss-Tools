package com.abyss.tools.feature.statusbar

import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.statusbar.LrcFile
import com.abyss.tools.core.statusbar.OnlineLyrics
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 在线歌词仓库：查询与缓存收在一处，覆盖层、应用内条、通知行共用同一份结果。
 *
 * 边界：
 *  - 只在用户于契约里开启 `lyrics.online` 后才工作；关闭时既不查询，也不给出缓存结果；
 *  - 只访问 [OnlineLyrics.HOST]（不跟随跳转到别的域名）；
 *  - 发出去的只有查询用的曲目信息（歌名、歌手、专辑、时长），不带任何设备标识；
 *    歌词只在本进程内使用，不落盘、不写日志；
 *  - 同一首歌只查一次（含「没查到」的结论）；服务端要求限流时按它给的时间停下。
 */
internal object OnlineLyricsStore {

    private data class Entry(val lrc: LrcFile?, val note: String)

    private data class Reply(val code: Int, val body: String, val retryAfterSec: Int?)

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 访问顺序缓存：最近查过的歌留在内存里，切回去不用再查。 */
    private val cache = LinkedHashMap<String, Entry>(32, 0.75f, true)
    private val inflight = mutableSetOf<String>()

    /** 服务端要求限流时，这个时间点之前不再发请求。 */
    private var blockedUntilMs = 0L

    /** 用户是否开启了在线歌词（契约 `lyrics.online`）。 */
    @Volatile var enabled: Boolean = false

    /** 最近一次查询的结论（给功能页回显）；开启后还没查过为 null。 */
    @Volatile var lastNote: String? = null
        private set

    /** 当前这首歌的在线歌词；没开启、还没查完或没查到都返回 null。 */
    fun current(now: LyricsBus.NowPlaying?): LrcFile? {
        if (!enabled) return null
        val key = query(now)?.key ?: return null
        return synchronized(lock) { cache[key]?.lrc }
    }

    /** 曲目变了、或用户刚开启在线歌词时调用；同一首歌的并发请求会合并成一次。 */
    fun request(now: LyricsBus.NowPlaying?) {
        if (!enabled) return
        val query = query(now) ?: return
        val key = query.key ?: return
        synchronized(lock) {
            if (key in cache || !inflight.add(key)) return
        }
        scope.launch {
            val entry = runCatching { fetch(query) }
                .getOrElse { failure ->
                    BarDiagnostics.warn("在线歌词查询失败：${failure.javaClass.simpleName}")
                    Entry(null, "暂时查不到，请稍后再试")
                }
            synchronized(lock) {
                cache[key] = entry
                while (cache.size > MAX_CACHE) {
                    val eldest = cache.keys.first()
                    cache.remove(eldest)
                }
                inflight -= key
                lastNote = entry.note
            }
        }
    }

    /** 清空缓存（关闭在线歌词时调用，内存里不留歌词）。 */
    fun clear() {
        synchronized(lock) {
            cache.clear()
            lastNote = null
        }
    }

    private fun query(now: LyricsBus.NowPlaying?): OnlineLyrics.Query? {
        val current = now ?: return null
        val title = current.title?.trim().orEmpty()
        if (title.isEmpty()) return null
        return OnlineLyrics.Query(
            title = title,
            artist = current.artist,
            album = current.album,
            durationSec = current.durationMs?.takeIf { it > 0 }?.let { (it + 500) / 1_000 }?.toInt(),
        )
    }

    private fun fetch(query: OnlineLyrics.Query): Entry {
        if (System.currentTimeMillis() < blockedUntilMs) return Entry(null, "查询太频繁，稍后会自动重试")
        val exact = get(OnlineLyrics.exactUrl(query))
        if (exact.code == HTTP_OK) {
            OnlineLyrics.parseTrack(exact.body)?.lrc?.let { return Entry(it, "已找到在线歌词") }
        } else if (exact.code == HTTP_TOO_MANY) {
            return Entry(null, rateLimited(exact))
        } else if (exact.code < 0) {
            return Entry(null, "暂时查不到，请检查网络")
        }
        // 精确查不到（404）或只有纯歌词：再按歌名与歌手搜一次，挑时长对得上的
        val search = get(OnlineLyrics.searchUrl(query))
        if (search.code == HTTP_TOO_MANY) return Entry(null, rateLimited(search))
        if (search.code < 0) return Entry(null, "暂时查不到，请检查网络")
        if (search.code != HTTP_OK) return Entry(null, "暂时查不到，请稍后再试")
        val track = OnlineLyrics.pick(OnlineLyrics.parseSearch(search.body), query.durationSec)
            ?: return Entry(null, "没有找到这首歌的歌词")
        return track.lrc?.let { Entry(it, "已找到在线歌词") } ?: Entry(null, "这首歌只有不带头时间的文字，没有可同步的歌词")
    }

    private fun rateLimited(reply: Reply): String {
        val seconds = reply.retryAfterSec ?: DEFAULT_RETRY_SEC
        blockedUntilMs = System.currentTimeMillis() + seconds * 1_000L
        return "歌词库要求稍后再查（${seconds} 秒后自动重试）"
    }

    /** 同步 GET；网络异常返回 code = -1（原因只记异常类名，不记歌词与曲目）。 */
    private fun get(url: String): Reply {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "AbyssTools/${AppInfo.VERSION_NAME} (Android)")
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { it.readNBytesBounded(MAX_BODY_BYTES).toString(Charsets.UTF_8) }.orEmpty()
            Reply(code, body, connection.getHeaderField("Retry-After")?.trim()?.toIntOrNull())
        } catch (_: IOException) {
            Reply(-1, "", null)
        } finally {
            connection?.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesBounded(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            if (out.size() + read > limit) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private const val HTTP_OK = 200
    private const val HTTP_TOO_MANY = 429
    private const val TIMEOUT_MS = 8_000
    private const val MAX_BODY_BYTES = 256 * 1024
    private const val MAX_CACHE = 64
    private const val DEFAULT_RETRY_SEC = 30
}
