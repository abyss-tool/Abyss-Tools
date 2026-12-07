package com.abyss.tools.core.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * N-UPD-004 §5.4 · 镜像健康分（本地持久化，零外传，SEC-009）。
 *
 * R3/R4 收口：探测只测 TTFB 的失真 → 健康分同时使用 TTFB（0.25）/
 * 实测吞吐（0.45）/ 成功率（0.20）/ 地域粗判加分（0.10）——「最快镜像」
 * 从此指「最快下载」而非「最快首字节」。每次 [DOWNLOAD_COMPLETED][UpdateEvent.Phase.DOWNLOAD_COMPLETED]
 * 回写实测 R_eff，供下次排序（热路径闭环）。
 *
 * 地域判定只用 Locale / 时区粗判 + 实测 RTT，不申请定位权限（§3.2 非目标）。
 */
@Serializable
data class MirrorHealth(
    val mirrorId: String,
    /** 最近一次探测 TTFB（毫秒；null = 从未探测成功）。 */
    val ttfbMs: Long? = null,
    /** 实测吞吐（KB/s；null = 从未完成过下载）。 */
    val throughputKbps: Long? = null,
    /** 成功率（0.0-1.0；样本数为 0 时保持 1.0 中性）。 */
    val successRate: Double = 1.0,
    val sampleCount: Int = 0,
    /** 地域标签（来自内置目录 / abyss-mirror-index-v1）。 */
    val region: String? = null,
    val updatedAt: Long = 0L,
)

/**
 * 评分纯函数（可单测，AC-004 的裁决核心）：
 * `score = 0.25·norm(ttfb) + 0.45·norm(throughput) + 0.20·successRate + 0.10·regionBonus`
 *  - norm = 相对候选集的 [0,1] 归一（越大越优：吞吐归一化取正比、TTFB 取反比）；
 *  - 不可达（吞吐与 TTFB 均无样本且样本数>0 全失败）→ -1 殿后；
 *  - regionBonus：region 与本机粗判一致 +1（归一后贡献 0.10 权重）。
 */
object MirrorHealthScoring {

    fun score(
        health: MirrorHealth?,
        candidates: Collection<MirrorHealth>,
        localRegion: String?,
    ): Double {
        if (health == null) return 0.0
        if (health.sampleCount > 0 && health.successRate <= 0.0 && health.throughputKbps == null) {
            return -1.0 // 实测全败且无吞吐 → 殿后
        }
        val tt = candidates.mapNotNull { it.ttfbMs }
        val tp = candidates.mapNotNull { it.throughputKbps }
        val ttfbPart = health.ttfbMs?.let { ms ->
            if (tt.isEmpty()) 1.0
            else (tt.max() - ms).coerceAtLeast(0).toDouble() / (tt.max() - tt.min()).coerceAtLeast(1)
        } ?: 0.0
        val tpPart = health.throughputKbps?.let { kbps ->
            if (tp.isEmpty()) 1.0
            else (kbps - tp.min()).coerceAtLeast(0).toDouble() / (tp.max() - tp.min()).coerceAtLeast(1)
        } ?: 0.0
        val regionBonus = if (localRegion != null && health.region == localRegion) 1.0 else 0.0
        return 0.25 * ttfbPart + 0.45 * tpPart + 0.20 * health.successRate + 0.10 * regionBonus
    }

    /** 按健康分降序排序镜像 id（null 健康分 / -1 殿后，其余按目录序）。 */
    fun rank(
        mirrorIds: List<String>,
        health: Map<String, MirrorHealth>,
        localRegion: String?,
    ): List<String> {
        val candidates = mirrorIds.mapNotNull { health[it] }
        return mirrorIds.sortedByDescending { id ->
            score(health[id], candidates, localRegion)
        }
    }
}

/**
 * 健康分本地持久化（JSON 文件，app 私有目录；读档失败 → 空
 * 快照诚实重来，不猜不阻断 —— fail-closed 于「通路」而非「资产」）。
 */
class MirrorHealthStore(private val file: File? = null) {

    @Volatile
    private var snapshot: Map<String, MirrorHealth> = emptyMap()

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    @Serializable
    private data class StoreFile(val schema: String = "abyss-mirror-health-v1", val mirrors: List<MirrorHealth> = emptyList())

    fun load() {
        val f = file ?: return
        runCatching {
            if (!f.exists()) return
            val store = json.decodeFromString(StoreFile.serializer(), f.readText())
            snapshot = store.mirrors.associateBy { it.mirrorId }
        } // 坏文件 → 保留空快照（诚实重来；诊断侧由调用方记录）
    }

    fun save() {
        val f = file ?: return
        runCatching {
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.encodeToString(StoreFile.serializer(), StoreFile(mirrors = snapshot.values.toList())))
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun snapshot(): Map<String, MirrorHealth> = snapshot

    fun isFresh(ttlMs: Long = DEFAULT_TTL_MS, now: Long = System.currentTimeMillis()): Boolean {
        if (snapshot.isEmpty()) return false
        val newest = snapshot.values.maxOfOrNull { it.updatedAt } ?: 0L
        return now - newest <= ttlMs
    }

    /** 探测回写（TTFB 样本；null = 不可达 → 失败样本）。 */
    @Synchronized
    fun recordProbe(mirrorId: String, ttfbMs: Long?, region: String? = null, now: Long = System.currentTimeMillis()) {
        val prev = snapshot[mirrorId] ?: MirrorHealth(mirrorId = mirrorId, region = region)
        val next = if (ttfbMs == null) {
            prev.copy(
                successRate = rollingFailure(prev),
                sampleCount = prev.sampleCount + 1,
                region = region ?: prev.region,
                updatedAt = now,
            )
        } else {
            prev.copy(
                ttfbMs = ttfbMs,
                successRate = rollingSuccess(prev),
                sampleCount = prev.sampleCount + 1,
                region = region ?: prev.region,
                updatedAt = now,
            )
        }
        snapshot = snapshot + (mirrorId to next)
    }

    /** 下载完成回写（热路径闭环，FR-007）：实测吞吐 KB/s = bytes/1024/秒。 */
    @Synchronized
    fun recordDownload(
        mirrorId: String,
        bytes: Long,
        wallMs: Long,
        ok: Boolean,
        region: String? = null,
        now: Long = System.currentTimeMillis(),
    ) {
        val prev = snapshot[mirrorId] ?: MirrorHealth(mirrorId = mirrorId, region = region)
        val kbps = if (wallMs > 0 && bytes > 0) (bytes / 1024L * 1000L / wallMs) else null
        val next = prev.copy(
            throughputKbps = kbps ?: prev.throughputKbps,
            successRate = if (ok) rollingSuccess(prev) else rollingFailure(prev),
            sampleCount = prev.sampleCount + 1,
            region = region ?: prev.region,
            updatedAt = now,
        )
        snapshot = snapshot + (mirrorId to next)
    }

    private fun rollingSuccess(prev: MirrorHealth): Double =
        (prev.successRate * prev.sampleCount.coerceAtLeast(0).coerceAtMost(MAX_SAMPLES) + 1.0) /
            (prev.sampleCount.coerceAtLeast(0).coerceAtMost(MAX_SAMPLES) + 1.0)

    private fun rollingFailure(prev: MirrorHealth): Double =
        (prev.successRate * prev.sampleCount.coerceAtLeast(0).coerceAtMost(MAX_SAMPLES)) /
            (prev.sampleCount.coerceAtLeast(0).coerceAtMost(MAX_SAMPLES) + 1.0)

    companion object {
        const val DEFAULT_TTL_MS: Long = 10 * 60 * 1000L
        const val MAX_SAMPLES = 32
    }
}
