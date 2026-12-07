package com.abyss.tools.core.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * N-UPD-004 §5.6 · 断点续传内容身份（R5 收口，补齐 UPD-009 FR-003）。
 *
 * `.part.meta`（app 私有目录，与 `.part` 同目录同生命周期）记录「断点
 * 属于哪份内容」—— 续传验的是**内容身份**（ETag / Last-Modified /
 * assetSha256），不是镜像身份（跨镜像拼接由终局 SHA-256 拦截，永不出
 * 半截 APK 进安装器）。
 */
@Serializable
data class ResumeMeta(
    val schema: String = "abyss-resume-v1",
    /** 断点对应的资产期望摘要（来自本次清单；null = 旧格式无此字段）。 */
    val assetSha256: String? = null,
    val sizeBytes: Long = 0L,
    val etag: String? = null,
    val lastModified: String? = null,
    val mirrorId: String? = null,
    val chunkSize: Long? = null,
    val completedChunks: List<Int> = emptyList(),
    val chunkSha256s: List<String> = emptyList(),
)

/** 元数据存取（坏文件 → null 诚实重下，绝不猜；写原子 tmp → rename）。 */
object ResumeMetaStore {

    private val json = Json { ignoreUnknownKeys = true }

    fun metaFileOf(dest: File): File = File(dest.parentFile, dest.name + ".part.meta")

    fun read(dest: File): ResumeMeta? = runCatching {
        val f = metaFileOf(dest)
        if (!f.exists()) return null
        json.decodeFromString(ResumeMeta.serializer(), f.readText())
    }.getOrNull()

    fun write(dest: File, meta: ResumeMeta) {
        runCatching {
            val f = metaFileOf(dest)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.encodeToString(ResumeMeta.serializer(), meta))
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun clear(dest: File) {
        runCatching { metaFileOf(dest).delete() }
    }
}

/**
 * 内容身份决策表（纯 JVM 可单测，AC-007；扩展 [ResumePlanner] 的 206/200
 * 语义，不改动既有 API）：
 *
 * | 条件 | 决策 |
 * | --- | --- |
 * | 无 meta / meta 解析失败 / assetSha256 与本次清单不符 | RESTART（「断点文件已失效」） |
 * | ETag 或 Last-Modified 与远端不一致 | RESTART（UPD-009 FR-003 落地） |
 * | meta 一致 + 远端 206 + Content-Range 起点 == 已完成长度 | APPEND（跨镜续传成立） |
 * | 远端 200（不支持 Range）/ 416 / 范围歧义 | RESTART（沿用「只认 206」纪律） |
 * | 分片模式：meta 一致 + 206 | PARTIAL_RESUME（仅重下未完成分片） |
 */
sealed interface ResumeDecision {
    data class Restart(val reason: String) : ResumeDecision
    data class Append(val resumeFrom: Long) : ResumeDecision
    data class PartialResume(val pendingChunks: List<Int>, val completedBytes: Long) : ResumeDecision
}

object ResumePlannerV2 {

    fun planWithIdentity(
        meta: ResumeMeta?,
        remoteEtag: String?,
        remoteLastModified: String?,
        assetSha256: String?,
        httpCode: Int,
        partLength: Long,
        chunked: Boolean = false,
    ): ResumeDecision {
        if (meta == null) return ResumeDecision.Restart("无断点元数据（首次下载）")
        if (assetSha256 != null && meta.assetSha256 != null &&
            !meta.assetSha256.equals(assetSha256, ignoreCase = true)
        ) {
            return ResumeDecision.Restart("断点资产摘要与本次清单不符（断点文件已失效）")
        }
        if (meta.etag != null && remoteEtag != null && meta.etag != remoteEtag) {
            return ResumeDecision.Restart("远端 ETag 变更（$remoteEtag ≠ ${meta.etag}）—— 丢弃断点重下")
        }
        if (meta.lastModified != null && remoteLastModified != null &&
            meta.lastModified != remoteLastModified
        ) {
            return ResumeDecision.Restart("远端 Last-Modified 变更 —— 丢弃断点重下")
        }
        if (httpCode != ResumePlanner.HTTP_PARTIAL_CONTENT) {
            // 200（不支持 Range / If-Range 未命中 = 内容已变）/ 416 / 歧义 → 重下
            return ResumeDecision.Restart("响应码 $httpCode 非 206 —— 只认 Range 命中才续传")
        }
        if (chunked && meta.completedChunks.isNotEmpty()) {
            val size = meta.chunkSize ?: return ResumeDecision.Restart("分片断点缺 chunkSize")
            val pending = meta.chunkSha256s.indices.filter { it !in meta.completedChunks }
            // 完成字节数 = 已完成分片数 × 分片大小（末段按 sizeBounds 截断语义）
            val done = (meta.completedChunks.size.toLong() * size).coerceAtMost(meta.sizeBytes)
            return ResumeDecision.PartialResume(pendingChunks = pending, completedBytes = done)
        }
        return ResumeDecision.Append(resumeFrom = partLength)
    }
}
