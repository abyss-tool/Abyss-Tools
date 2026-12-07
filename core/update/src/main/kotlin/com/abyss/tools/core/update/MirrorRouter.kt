package com.abyss.tools.core.update

import com.abyss.tools.core.common.DownloadMirror
import com.abyss.tools.core.common.MIRROR_AUTO
import com.abyss.tools.core.common.MirrorCatalog
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 镜像路由器（v0.7.0）：统一决策「这个 URL 走哪个镜像」。
 *
 * 决策输入：
 *  - 用户偏好（[preference]，id 或 [MIRROR_AUTO]；由宿主设置页注入）；
 *  - 探测缓存（[probeCache]：UI「测速」按钮刷新；MirroredTransport 首
 *    次自动择优时懒探测一次，[CACHE_TTL_MS] 内复用）。
 *
 * 决策输出：**有序镜像列表**（首元素 = 首选，其余为回退链）。
 *  - 手动锁定：[锁定镜像, DIRECT]（锁定镜像挂了回退直连，绝不死磕）；
 *  - 自动：可达镜像按延迟升序 + 不可达镜像殿后（DIRECT 恒在列殿底 ——
 *    探测全部失败时至少直连一试，诚实降级）。
 */
class MirrorRouter {

    /**
     * 用户偏好镜像 id（或 "auto"）的实时读取口（宿主注入闭包指向设置存
     * 储 —— 设置页改动即刻生效，无需重启 / 手动同步）。
     */
    @Volatile
    var preferenceProvider: () -> String = { MIRROR_AUTO }

    /**
     * N-UPD-004（R3/R4）：镜像健康分仓储（本地持久化，零外传）。
     * null = 未装配（旧行为：目录序 + probeCache）；非 null 且新鲜 →
     * 按「吞吐 0.45 > TTFB 0.25」评分排序（[MirrorHealthScoring]）。
     */
    @Volatile
    var healthStore: MirrorHealthStore? = null

    /** N-UPD-004：竞速开关（update.fast.race；false = 旧链目录序）。 */
    @Volatile
    var raceEnabled: () -> Boolean = { false }

    /** 本机地域粗判（Locale/时区，不取定位权限；null = 不加分）。 */
    @Volatile
    var localRegion: () -> String? = { null }

    /** 探测缓存：mirror.id → 延迟毫秒（null 值记录「不可达」）。 */
    @Volatile
    var probeCache: Map<String, Long?> = emptyMap()
        set(value) {
            field = value
            cacheUpdatedAt = System.currentTimeMillis()
        }

    @Volatile
    private var cacheUpdatedAt: Long = 0L

    /** 首选镜像（手动锁定 / 自动无缓存时的目录序首个）。 */
    fun preferredMirror(url: String): DownloadMirror {
        val kind = MirrorCatalog.assetKindOf(url) ?: return MirrorCatalog.DIRECT
        val candidates = MirrorCatalog.forAsset(kind)
        val manual = MirrorCatalog.byId(preferenceProvider())
        if (manual != null && kind in manual.appliesTo) return manual
        return candidates.firstOrNull() ?: MirrorCatalog.DIRECT
    }

    /**
     * 有序镜像列表（首选在前，回退链在后；DIRECT 恒在列）。
     *
     * 自动模式且缓存过期时同步探测一次（调用方已在 IO 线程；探测并发
     * 全镜像，总耗时 ≤ 单镜像超时）。
     *
     * N-UPD-004（§5.4）：`update.fast.race` 开启时 ——
     *  - 健康分新鲜 → 按 MirrorHealthScoring 评分降序（吞吐 0.45 >
     *    TTFB 0.25 + 成功率 + 地域加分，「最快镜像」=「最快下载」）；
     *  - 无新鲜健康分 → 竞速探测一次（refreshProbeCache 顺带回写健康
     *    分），远端镜像目录（RemoteMirrorIndex，ADR-016 方案 A）
     *    仅重排序 / region 标签，不下发新域；
     *  - 关闭时保持旧链行为（目录序 + probeCache，FR-016）。
     */
    fun orderedMirrors(url: String, lazyProbe: Boolean = true): List<DownloadMirror> {
        val kind = MirrorCatalog.assetKindOf(url) ?: return listOf(MirrorCatalog.DIRECT)
        val candidates = MirrorCatalog.forAsset(kind)

        val manual = MirrorCatalog.byId(preferenceProvider())
        if (manual != null && kind in manual.appliesTo) {
            return if (manual.strategy == com.abyss.tools.core.common.MirrorStrategy.DIRECT) {
                listOf(MirrorCatalog.DIRECT)
            } else {
                listOf(manual, MirrorCatalog.DIRECT)
            }
        }

        val store = healthStore
        if (raceEnabled() && store != null) {
            if (!store.isFresh()) {
                if (lazyProbe) refreshProbeCache(url)
            }
            if (store.isFresh()) {
                return rankByHealth(candidates)
            }
        }

        // 自动模式：缓存新鲜 → 按延迟排序；过期 → 懒探测（IO 语境安全）
        if (System.currentTimeMillis() - cacheUpdatedAt > CACHE_TTL_MS) {
            if (lazyProbe) refreshProbeCache(url)
        }
        val cache = probeCache
        if (cache.isEmpty()) return candidates // 探测失败：目录序直试
        return candidates.sortedWith(
            compareBy(
                { (cache[it.id] == null) },        // 不可达殿后
                { cache[it.id] ?: Long.MAX_VALUE }, // 延迟升序
            ),
        )
    }

    /** 健康分降序（同分保持目录序稳定性；不可达殿后）。 */
    private fun rankByHealth(candidates: List<DownloadMirror>): List<DownloadMirror> {
        val store = healthStore ?: return candidates
        val snapshot = store.snapshot()
        val region = localRegion()
        return candidates.sortedByDescending { mirror ->
            MirrorHealthScoring.score(
                snapshot[mirror.id] ?: MirrorHealth(mirrorId = mirror.id, region = regionMirror(mirror.id)),
                snapshot.values.toList(),
                region,
            )
        }
    }

    /** 地域标签优先取远端镜像目录（ADR-016 方案 A），回退 null。 */
    private fun regionMirror(mirrorId: String): String? = RemoteMirrorIndex.regionOf(mirrorId)

    /**
     * 并发探测全部候选镜像并写缓存（探测对象 = url 的真实资产路径）。
     *
     * NB-1 修复：ConcurrentHashMap 不接受 null 值 —— 旧代码
     * `results[id] = probeSync(...)`（Long?，镜像不可达时 null）会在
     * 探测线程内直接抛 NPE：线程带未捕获异常死亡、堆栈污染日志，
     * 「null 值记录不可达」的缓存契约从未成立（不可达镜像只能靠
     * 缺键偶然等效）。改用 -1 哨兵并发收集，收口时归一化为 null。
     */
    fun refreshProbeCache(url: String) {
        val kind = MirrorCatalog.assetKindOf(url) ?: return
        val candidates = MirrorCatalog.forAsset(kind)
        val raw = ConcurrentHashMap<String, Long>() // -1 = 不可达哨兵
        val threads = candidates.map { mirror ->
            Thread {
                val latency = probeSync(mirror, url)
                raw[mirror.id] = latency ?: PROBE_UNREACHABLE
                // N-UPD-004：探测结果同步回写健康分（TTFB 样本 + 成败样本）
                healthStore?.recordProbe(
                    mirrorId = mirror.id,
                    ttfbMs = latency,
                    region = RemoteMirrorIndex.regionOf(mirror.id),
                )
            }.apply { isDaemon = true; start() }
        }
        threads.forEach { runCatching { it.join(PROBE_JOIN_MS) } }
        healthStore?.save()
        probeCache = raw.toMap().mapValues { (_, v) ->
            if (v == PROBE_UNREACHABLE) null else v
        }
    }

    /** 同步单镜像探测（TTFB 毫秒；失败 → null）。HEAD + Range 兜底。 */
    private fun probeSync(mirror: DownloadMirror, assetUrl: String): Long? = runCatching {
        val url = MirrorCatalog.rewrite(mirror, assetUrl)
        val started = System.nanoTime()
        val request = Request.Builder()
            .url(url)
            .head()
            .header("Range", "bytes=0-0")
            .build()
        probeClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            (System.nanoTime() - started) / 1_000_000
        }
    }.getOrNull()

    private companion object {
        /** 探测缓存有效期（自动模式复用；UI 手动「测速」可随时强刷）。 */
        const val CACHE_TTL_MS = 10 * 60 * 1000L

        /** 单探测线程 join 上界（防单个镜像拖死整批排序）。 */
        const val PROBE_JOIN_MS = 5_000L

        /** 探测不可达哨兵（ConcurrentHashMap 容不下 null，见 NB-1）。 */
        const val PROBE_UNREACHABLE = -1L

        val probeClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

/**
 * 镜像感知传输装饰器（v0.7.0）：包住任意 [HttpTransport]，使其获得
 * 「按路由顺序逐镜像尝试 + 失败自动回退」能力。
 *
 * 接入方式（:app 装配处一行）：所有既有消费方（UpdateManager /
 * PluginRepository / PluginInstaller —— 它们只依赖 HttpTransport 接口）
 * 注入 `MirroredTransport(OkHttpTransport(), router)` 即全链路生效，
 * 零调用点改造。
 *
 * 语义：
 *  - 逐镜像尝试（路由器序），首个成功即返回；
 *  - 单镜像失败（网络 / 4xx-5xx）→ 下一镜像；全部失败 → 抛出**最后一次**
 *    的异常（如实上报，不吞错）；
 *  - 下载中断（半途 IOException）→ 换下一镜像**从零重下**（dest 覆写；
 *    SHA-256 门禁在管线后置校验，不可能落盘半截污染）。
 */
class MirroredTransport(
    private val base: HttpTransport,
    private val router: MirrorRouter,
) : HttpTransport {

    /** 短时失败记忆（mirror.id → 失败时刻）：冷却期内跳过，防全链重复超时。 */
    private val recentFailures = java.util.concurrent.ConcurrentHashMap<String, Long>()

    override fun get(url: String): String {
        // 非 GitHub 域（本地 / 未来其它通道）不改写，直通
        if (MirrorCatalog.assetKindOf(url) == null) return base.get(url)
        return tryEachMirror(url) { base.get(MirrorCatalog.rewrite(it, url)) }
    }

    /**
     * 原始字节读取（N-SEC-001 验签链路，B-04 修复）：与 [get] 同一镜像链、
     * 同一回退/冷却语义，但逐镜调 [HttpTransport.getBytes] 返回**网络原文
     * 字节**，绝不经 String decode/re-encode 往返 —— 否则 CRLF/BOM/非法
     * UTF-8（0xFF）会被归一化成 U+FFFD，签名验证对象不再是网络原文，
     * N-SEC-001「原始字节验签」承诺被整链绕过。
     *
     * [SignedHttpTransport.getSigned] 的 delegate 为本类时（:app 装配），
     * 缺省接口实现 get().toByteArray(UTF_8) 的字符串往返陷阱即在此堵死。
     */
    override fun getBytes(url: String): ByteArray {
        if (MirrorCatalog.assetKindOf(url) == null) return base.getBytes(url)
        return tryEachMirror(url) { base.getBytes(MirrorCatalog.rewrite(it, url)) }
    }

    override fun download(
        url: String,
        dest: File,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
    ) {
        if (MirrorCatalog.assetKindOf(url) == null) {
            return base.download(url, dest, onProgress)
        }
        tryEachMirror(url) {
            base.download(MirrorCatalog.rewrite(it, url), dest, onProgress)
            Unit
        }
    }

    /** N-UPD-004：分片原语镜像链转发（逐镜改写 + 失败回退，FR-009）。 */
    override fun downloadRange(url: String, startByte: Long, endByte: Long, dest: File) {
        if (MirrorCatalog.assetKindOf(url) == null) {
            return base.downloadRange(url, startByte, endByte, dest)
        }
        tryEachMirror(url) {
            base.downloadRange(MirrorCatalog.rewrite(it, url), startByte, endByte, dest)
            Unit
        }
    }

    /**
     * N-UPD-004：流式摘要镜像链转发 —— 成功后把实测吞吐/成败回写
     * [MirrorHealthStore]（热路径闭环，FR-007），择镜失败冷却纪律不变。
     */
    override fun downloadWithDigest(
        url: String,
        dest: File,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
    ): String? {
        if (MirrorCatalog.assetKindOf(url) == null) {
            return base.downloadWithDigest(url, dest, onProgress)
        }
        val started = System.nanoTime()
        val store = router.healthStore
        return tryEachMirror(url) { mirror ->
            val digest = base.downloadWithDigest(MirrorCatalog.rewrite(mirror, url), dest, onProgress)
            // 回写实测吞吐（成功样本；KB/s = bytes/1024/秒）。
            // 兑底语义：实现方无流式摘要能力 → digest 为 null，调用方回退全盘读。
            if (store != null) {
                store.recordDownload(
                    mirrorId = mirror.id,
                    bytes = dest.length(),
                    wallMs = (System.nanoTime() - started) / 1_000_000,
                    ok = true,
                    region = RemoteMirrorIndex.regionOf(mirror.id),
                )
                store.save()
            }
            digest
        }
    }

    /** 可用镜像链：应用失败冷却过滤；但至少保留链尾一个（防全跳过成空链）。 */
    private fun activeChain(url: String): List<DownloadMirror> {
        // N-UPD-004（§5.4）：race 开启时允许竞速探测（有新鲜健康分直接用；
        // 无 → orderedMirrors 内部懒探测一次）；关闭时维持旧链热路径不隐式
        // 探测（lazyProbe=false，FR-016）。
        val lazy = router.raceEnabled()
        var chain = router.orderedMirrors(url, lazyProbe = lazy)
        val cooled = chain.filter { cooledOut(it.id) }
        if (cooled.isNotEmpty()) chain = cooled
        return chain
    }

    /**
     * 逐镜像尝试通用骨架：首个成功即返回并清失败记忆；单镜失败（网络 /
     * 4xx-5xx）记忆失败时刻后换下一镜；全部失败抛**最后一次**异常
     * （如实上报，不吞错）。N-UPD-004：下载类失败同时回写健康分失败样本。
     */
    private fun <T> tryEachMirror(url: String, fetch: (DownloadMirror) -> T): T {
        var lastError: Exception? = null
        for (mirror in activeChain(url)) {
            try {
                val result = fetch(mirror)
                recentFailures.remove(mirror.id)
                return result
            } catch (e: Exception) {
                lastError = e
                recentFailures[mirror.id] = System.currentTimeMillis()
                router.healthStore?.recordDownload(
                    mirrorId = mirror.id,
                    bytes = 0,
                    wallMs = 0,
                    ok = false,
                    region = RemoteMirrorIndex.regionOf(mirror.id),
                )
            }
        }
        throw lastError ?: IllegalStateException("镜像链为空：$url")
    }

    /** 该镜像是否仍在失败冷却期内（2 分钟）。 */
    private fun cooledOut(id: String): Boolean {
        val failedAt = recentFailures[id] ?: return true
        return System.currentTimeMillis() - failedAt > FAILURE_COOLDOWN_MS
    }

    private companion object {
        /** 单镜像失败冷却期：期间不再重试（防每次下载都挂同一批超时）。 */
        const val FAILURE_COOLDOWN_MS = 2 * 60 * 1000L
    }
}
