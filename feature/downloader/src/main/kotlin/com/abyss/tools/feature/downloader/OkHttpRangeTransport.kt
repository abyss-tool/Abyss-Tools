package com.abyss.tools.feature.downloader

import com.abyss.tools.feature.downloader.engine.DownloadErrorKind
import com.abyss.tools.feature.downloader.engine.DownloadTransportException
import com.abyss.tools.feature.downloader.engine.GuardedHttpRangeTransport
import com.abyss.tools.feature.downloader.engine.HttpRangeResponse
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request

/**
 * N-DL-002 U11 —— 可切换的 OkHttp 传输实现（HttpRangeTransport 接口零改动）。
 *
 * 相对 [AndroidRangeTransport]（HttpURLConnection）的升级点：
 *  1) 连接池 + HTTP/2 多路复用：同一镜像域的多次 Range 请求复用连接，
 *     省掉每块一次 TCP + TLS 握手（大陆高延迟链路收益最明显）；
 *  2) **手动重定向 + 每跳 hostGuard**：旧实现 `instanceFollowRedirects=true`
 *     且无落点复检，前缀型公共反代可 302 到任意域。这里每跳（含最终落点）
 *     都过宿主注入的白名单，抛异常即 fail-closed，与
 *     core:update/FetchHostPolicy 的语义对齐，但不反向依赖 :core:update；
 *  3) 协议 / TTFB 元数据回填 [HttpRangeResponse]，为源健康度提供先验；
 *  4) close() 经 onClose 触发 Call.cancel()，保留「暂停/取消在途读立即断连」
 *     的引擎语义（不依赖协程取消时序）。
 *
 * 安全默认不变：系统证书校验、零自定义 SSLSocketFactory / HostnameVerifier、
 * 不提供「信任所有证书」开关。切换方式见 DownloaderRepository。
 */
class OkHttpRangeTransport(
    private val userAgent: String,
    /** 宿主注入的 URL 白名单校验；拒绝时抛异常（fail-closed）。null = 不启用。 */
    private val hostGuard: ((String) -> Unit)? = null,
    private val maxRedirects: Int = 5,
) : GuardedHttpRangeTransport {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
        // 重定向必须自己走一遍 hostGuard，故关闭 OkHttp 自动跟随
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(MAX_IDLE_CONNECTIONS, KEEP_ALIVE_MINUTES, TimeUnit.MINUTES))
        .build()

    override fun get(
        url: String,
        rangeStart: Long?,
        rangeEndInclusive: Long?,
        ifRange: String?,
    ): HttpRangeResponse = get(url, rangeStart, rangeEndInclusive, ifRange, null)

    override fun get(
        url: String,
        rangeStart: Long?,
        rangeEndInclusive: Long?,
        ifRange: String?,
        guard: ((String) -> Unit)?,
    ): HttpRangeResponse {
        var current = url
        var hops = 0
        while (true) {
            // 每跳（含首跳与最终落点）都校验，不在白名单内直接抛
            checkChannel(current, guard)
            val builder = Request.Builder()
                .url(current)
                .get()
                .header("User-Agent", userAgent)
            if (rangeStart != null) {
                builder.header("Range", "bytes=$rangeStart-${rangeEndInclusive ?: ""}")
            }
            if (ifRange != null) {
                builder.header("If-Range", ifRange)
            }
            val call = client.newCall(builder.build())
            val started = System.nanoTime()
            val resp = try {
                call.execute()
            } catch (e: Exception) {
                runCatching { call.cancel() }
                throw e
            }
            val ttfbMs = (System.nanoTime() - started) / 1_000_000L

            if (resp.code in REDIRECT_CODES && hops < maxRedirects) {
                val location = resp.header("Location")
                val next = location?.let { resp.request.url.resolve(it) }?.toString()
                resp.close()
                runCatching { call.cancel() }
                if (next.isNullOrBlank()) {
                    throw IllegalStateException("重定向缺少 Location（${resp.code}）")
                }
                current = next
                hops++
                continue
            }
            if (resp.code in REDIRECT_CODES) {
                resp.close()
                runCatching { call.cancel() }
                throw IllegalStateException("重定向超过 $maxRedirects 跳，拒绝请求")
            }

            val headers = HashMap<String, List<String>>()
            resp.headers.toMultimap().forEach { (k, v) -> headers[k.lowercase()] = v }
            val raw: InputStream? = resp.body?.byteStream()
            val body = object : FilterInputStream(raw ?: ByteArrayInputStream(ByteArray(0))) {
                override fun close() {
                    try {
                        super.close()
                    } finally {
                        resp.close()
                        call.cancel()
                    }
                }
            }
            return HttpRangeResponse(
                statusCode = resp.code,
                headers = headers,
                body = body,
                protocol = resp.protocol.toString(), // "h2" / "http/1.1"
                ttfbMs = ttfbMs,
                // 引擎 closeOpenResponses 关 body 时同步断连
                onClose = { call.cancel() },
            )
        }
    }

    /**
     * 守卫异常归一化为 LENGTH_MISMATCH：引擎据此**立即判该源失效并换源**
     * （RetryPolicy 决策表），而不是把「通道被篡改」当连接抖动退避 8 次。
     */
    private fun checkChannel(current: String, guard: ((String) -> Unit)?) {
        runCatching {
            hostGuard?.invoke(current)
            guard?.invoke(current)
        }.onFailure { e ->
            throw DownloadTransportException(
                kind = DownloadErrorKind.LENGTH_MISMATCH,
                statusCode = 0,
                message = "通道守卫拒绝：${e.message ?: "URL 不在白名单"}",
                cause = e,
            )
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_IDLE_CONNECTIONS = 8
        const val KEEP_ALIVE_MINUTES = 5L
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
