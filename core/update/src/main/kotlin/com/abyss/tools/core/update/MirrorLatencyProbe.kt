package com.abyss.tools.core.update

import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.DownloadMirror
import com.abyss.tools.core.common.MirrorCatalog
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 镜像实测探针（v0.12.196：从「HEAD TTFB」升级为「有界 GET 吞吐」）。
 *
 * 旧测速只发 `HEAD + Range: bytes=0-0` 量 TTFB：国内反代往往握手快但限速，
 * 挂上代理节点后 GitHub 直连握手慢却吞吐高，TTFB 排序会把用户锁死在慢反代，
 * 表现为「测速无效」与「开了节点下载还是国内速度」。
 *
 * 现在对**真实资产路径**发 `GET + Range: bytes=0-<SAMPLE_BYTES-1>`：
 *  - 度量 TTFB（首字节）+ 实际读到的字节数与耗时 → [throughputBps]（字节/秒）；
 *  - [probeAll] 按实测吞吐降序（可达优先，吞吐相同时按 TTFB），与「下载快」
 *    的目标同向；
 *  - 每次请求强制 `Connection: close` + 零保持连接池 + 关闭连接失败重试 ——
 *    绝不复用开启节点之前建立的 TCP 连接，网络切换后下一次测速即真实反映
 *    当前链路；
 *  - 重定向落点同样过 [FetchHostPolicy]（fail-closed，不因测速松动信任锚）。
 *
 * 纯 JVM（OkHttp），单测注入 FakeTransport 零网络验证。
 */
data class MirrorProbeResult(
    val mirror: DownloadMirror,
    /** TTFB（毫秒）；null = 不可达 / 超时 / 非 2xx-3xx。 */
    val latencyMs: Long?,
    /** 实测下载吞吐（字节/秒）；null = 不可达或样本不足。 */
    val throughputBps: Long? = null,
    /** 实际读取的样本字节数。 */
    val bytesRead: Long = 0L,
) {
    val reachable: Boolean get() = latencyMs != null
}

/** 吞吐人话格式（UI 徽章与诊断共用，避免两处单位漂移）。 */
fun formatMirrorSpeed(bps: Long?): String = when {
    bps == null || bps < 0 -> "未测速"
    bps >= 1_000_000 -> String.format(Locale.US, "%.1f MB/s", bps / 1_000_000.0)
    bps >= 1_000 -> "${bps / 1_000} KB/s"
    else -> "$bps B/s"
}

/** 吞吐降序排序（可达优先、吞吐相同时 TTFB 决胜）；纯函数便于单测。 */
fun sortProbeResults(results: List<MirrorProbeResult>): List<MirrorProbeResult> =
    results.sortedWith(
        compareByDescending<MirrorProbeResult> { it.throughputBps ?: -1L }
            .thenBy { it.latencyMs ?: Long.MAX_VALUE },
    )

/** 双形态实测汇总：延迟表 + 吞吐表（UI 与 MirrorRouter 共用，杜绝两处口径漂移）。 */
data class MirrorProbeSnapshot(
    val latencyByMirror: Map<String, Long?> = emptyMap(),
    val speedByMirror: Map<String, Long?> = emptyMap(),
)

/** 双形态并发实测（RELEASE 真实 APK 资产 + RAW 索引），镜像各取其服务形态的值。 */
suspend fun probeMirrorChannels(
    probe: MirrorLatencyProbe = MirrorLatencyProbe(),
): MirrorProbeSnapshot {
    val merged = mutableMapOf<String, MirrorProbeResult>()
    probe.probeAll(AbyssChannels.RELEASE_PROBE_ASSET).forEach { merged[it.mirror.id] = it }
    probe.probeAll(AbyssChannels.PLUGIN_INDEX_JSON).forEach { raw ->
        val existing = merged[raw.mirror.id]
        if (existing == null || (!existing.reachable && raw.reachable)) {
            merged[raw.mirror.id] = raw
        }
    }
    return MirrorProbeSnapshot(
        latencyByMirror = merged.mapValues { it.value.latencyMs },
        speedByMirror = merged.mapValues { it.value.throughputBps },
    )
}

class MirrorLatencyProbe(
    private val probeTimeoutMs: Long = 5_000,
) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(probeTimeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(probeTimeoutMs * 2, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        // 不复用 / 不重试旧连接：用户从「无节点」切到「有节点」后必须立刻走新链路
        .retryOnConnectionFailure(false)
        .connectionPool(PROBE_POOL)
        .build()

    /**
     * 并发探测一组镜像对同一资产的吞吐。
     *
     * @param assetUrl 真实资产 URL（GitHub 原始形态；镜像各自改写）
     * @param mirrors  待探测镜像（缺省 = 目录中服务该资产形态的全量）
     */
    suspend fun probeAll(
        assetUrl: String,
        mirrors: List<DownloadMirror>? = null,
    ): List<MirrorProbeResult> = coroutineScope {
        val kind = MirrorCatalog.assetKindOf(assetUrl) ?: return@coroutineScope emptyList()
        val candidates = mirrors ?: MirrorCatalog.forAsset(kind)
        candidates
            .map { mirror -> async { probe(mirror, assetUrl) } }
            .awaitAll()
            .let(::sortProbeResults)
    }

    /** 单镜像探测：有界 GET 样本，返回 TTFB + 实测吞吐；绝不抛。 */
    suspend fun probe(mirror: DownloadMirror, assetUrl: String): MirrorProbeResult {
        val kind = MirrorCatalog.assetKindOf(assetUrl) ?: return MirrorProbeResult(mirror, null)
        if (kind !in mirror.appliesTo) return MirrorProbeResult(mirror, null)
        val url = MirrorCatalog.rewrite(mirror, assetUrl)
        return withTimeoutOrNull(probeTimeoutMs * 2) {
            // 可选能力探测：任何网络异常都如实记为「不可达」，不中断下载主链
            runCatching {
                withContext(Dispatchers.IO) {
                    measure(mirror, url)
                }
            }.getOrElse { MirrorProbeResult(mirror, null) }
        } ?: MirrorProbeResult(mirror, null)
    }

    private fun measure(mirror: DownloadMirror, url: String): MirrorProbeResult {
        FetchHostPolicy.check(url)
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=0-${SAMPLE_BYTES - 1}")
            .header("Connection", "close")
            .header("Cache-Control", "no-cache")
            .build()
        val started = System.nanoTime()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use MirrorProbeResult(mirror, null)
            // 重定向落点复检（GET 同样可能被 302 导去恶意域，fail-closed）
            FetchHostPolicy.check(response.request.url.toString())
            val body = response.body ?: return@use MirrorProbeResult(mirror, null)
            var ttfbMs: Long? = null
            var bytesRead = 0L
            body.byteStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                while (bytesRead < SAMPLE_BYTES) {
                    val want = (SAMPLE_BYTES - bytesRead).coerceAtMost(buffer.size.toLong()).toInt()
                    val read = input.read(buffer, 0, want)
                    if (read == -1) break
                    if (read == 0) continue
                    if (ttfbMs == null) {
                        ttfbMs = ((System.nanoTime() - started) / 1_000_000).coerceAtLeast(1L)
                    }
                    bytesRead += read
                    if (System.nanoTime() - started > probeTimeoutMs * 1_000_000L) break
                }
            }
            if (ttfbMs == null || bytesRead <= 0) return@use MirrorProbeResult(mirror, null)
            val elapsedMs = ((System.nanoTime() - started) / 1_000_000).coerceAtLeast(1L)
            val bps = bytesRead * 1_000L / elapsedMs
            MirrorProbeResult(mirror, ttfbMs, bps, bytesRead)
        }
    }

    companion object {
        /** 单次测速最多拉取 256 KB：足够拉出真实吞吐，又不至于把测速变成下载。 */
        const val SAMPLE_BYTES = 256L * 1024L

        /** 探测连接池：零保活，每次测速重新建连，网络切换后不粘在旧路由。 */
        private val PROBE_POOL = ConnectionPool(0, 1, TimeUnit.SECONDS)

        /** 网络变化时由宿主清空探测连接池（与下载连接池同批重置）。 */
        @JvmStatic
        fun resetConnections() {
            PROBE_POOL.evictAll()
        }
    }
}
