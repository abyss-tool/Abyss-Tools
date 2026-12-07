package com.abyss.tools.core.update

import com.abyss.tools.core.common.MirrorCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * N-UPD-004 §5.2 · abyss-mirror-index-v1 契约模型（DC-010 夹具镜像）。
 *
 * ADR-016 方案 A：本清单**只用于排序 / 上下线 / region 标签**，不下发
 * 新下载域 —— 条目只允许引用 [MirrorCatalog] 已登记的镜像 id（引用未
 * 登记 id → 整份清单拒绝，回退内置目录）；验签 / TTL 过期 / 解析失败
 * 同样回退内置（fail-closed 于「通路」而非「资产」，不阻断更新）。
 */
@Serializable
data class MirrorIndexEntry(
    val id: String,
    val region: String = "global",
    val priority: Int = 100,
    val strategy: String,
    val prefix: String? = null,
    val swapHost: String? = null,
    val appliesTo: List<String> = emptyList(),
)

@Serializable
data class MirrorIndexManifest(
    val schema: String = "abyss-mirror-index-v1",
    val generatedAt: String? = null,
    val ttlSeconds: Long = DEFAULT_TTL_SECONDS,
    val mirrors: List<MirrorIndexEntry> = emptyList(),
) {
    companion object {
        const val DEFAULT_TTL_SECONDS: Long = 86_400
    }
}

object MirrorIndexParser {

    private val json = Json { ignoreUnknownKeys = true }

    /** 严格解析 + 信任边界裁决：任何未登记 id / 坏 strategy → null（整份拒绝）。 */
    fun parse(raw: String): MirrorIndexManifest? = runCatching {
        val manifest = json.decodeFromString(MirrorIndexManifest.serializer(), raw)
        if (manifest.schema != "abyss-mirror-index-v1") return null
        if (manifest.ttlSeconds < 0) return null
        manifest.mirrors.forEach { entry ->
            if (MirrorCatalog.byId(entry.id) == null) return null
            val knownStrategy = MirrorCatalog.byId(entry.id)?.strategy?.name
            if (knownStrategy != null && entry.strategy != knownStrategy) return null
        }
        manifest
    }.getOrNull()
}

/**
 * 远端镜像目录进程级 holder（[com.abyss.tools.core.shell.SessionLogHub]
 * 同构：UpdateChecker 快速路径验签成功后 update，MirrorRouter 在
 * `update.fast.race` 开启时消费排序 —— 装配面最小化）。
 */
object RemoteMirrorIndex {

    @Volatile
    private var index: MirrorIndexManifest? = null

    @Volatile
    private var appliedAt: Long = 0L

    fun update(manifest: MirrorIndexManifest?, now: Long = System.currentTimeMillis()) {
        index = manifest
        appliedAt = now
    }

    fun current(): MirrorIndexManifest? = index

    /** TTL 判定（generatedAt 无法解析 → 视为过期，诚实回退内置目录）。 */
    fun isFresh(now: Long = System.currentTimeMillis()): Boolean {
        val m = index ?: return false
        val ttlMs = m.ttlSeconds * 1000
        return now - appliedAt <= ttlMs
    }

    /** region 标签查询（未登记 → null = 不加分）。 */
    fun regionOf(mirrorId: String): String? =
        index?.mirrors?.firstOrNull { it.id == mirrorId }?.region
}
