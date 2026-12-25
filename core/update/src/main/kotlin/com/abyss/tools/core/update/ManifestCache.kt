package com.abyss.tools.core.update

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * N-UPD-006 · 清单协商缓存（`update.fast.index304`，纯 JVM）。
 *
 * 作用：把每份清单最近一次**验签通过**的原始字节与其 ETag 存在应用私有
 * 目录；下次拉取带 `If-None-Match`，服务端回 304 即复用缓存字节 —— 每次
 * 检查更新从「全量下载 patches.json」变成一次几百字节的往返。
 *
 * 信任边界（不新增任何信任面）：
 *  - 缓存只在 [SignedHttpTransport] 同源成对验签**通过后**写入；命中时调用方
 *    仍对「缓存清单字节 × 缓存签名」重新验签（密钥轮换 / 缓存损坏兜底），
 *    不通过即作废缓存、无条件重拉；
 *  - 镜像可以伪造 304 让客户端继续用旧清单，但这与镜像直接回放「旧清单 +
 *    旧签名」是同一能力（同源旧缓存本就验签通过，内容滞旧由下次检查追平，
 *    见 SignedHttpTransport 类注释）；清单的真实性仍只由签名决定；
 *  - 缓存键 = URL 的 SHA-256（镜像改写后的最终 URL），路径不拼接任何远端
 *    字符串；任何读写异常一律按「未命中」处理（缓存是优化，不是依赖）。
 */
class ManifestCache(private val dir: File, private val maxEntryBytes: Int = DEFAULT_MAX_ENTRY_BYTES) {

    /** 一条缓存：ETag + 原始字节。 */
    class Entry(val etag: String, val bytes: ByteArray)

    @Synchronized
    fun get(url: String): Entry? {
        val key = keyOf(url) ?: return null
        return try {
            val etag = File(dir, "$key.etag").takeIf { it.isFile }?.readText(Charsets.UTF_8)?.trim()
            val body = File(dir, "$key.bin")
            if (etag.isNullOrBlank() || !body.isFile || body.length() > maxEntryBytes) {
                null
            } else {
                Entry(etag, body.readBytes())
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    /** 写入缓存（先写临时文件再原子改名，绝不留下半截字节被下次命中）。 */
    @Synchronized
    fun put(url: String, etag: String?, bytes: ByteArray) {
        if (etag.isNullOrBlank() || bytes.isEmpty() || bytes.size > maxEntryBytes) return
        val key = keyOf(url) ?: return
        try {
            if (!dir.isDirectory && !dir.mkdirs()) return
            val body = File(dir, "$key.bin")
            val tmp = File(dir, "$key.bin.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(body)) {
                body.writeBytes(bytes)
                tmp.delete()
            }
            val etagFile = File(dir, "$key.etag")
            val etagTmp = File(dir, "$key.etag.tmp")
            etagTmp.writeText(etag, Charsets.UTF_8)
            if (!etagTmp.renameTo(etagFile)) {
                etagFile.writeText(etag, Charsets.UTF_8)
                etagTmp.delete()
            }
        } catch (_: IOException) {
            // 缓存写入失败不影响主链路（下次仍可全量拉取）
        } catch (_: SecurityException) {
            // 同上
        }
    }

    /** 作废一条缓存（验签不过 / 协商错配时调用）。 */
    @Synchronized
    fun remove(url: String) {
        val key = keyOf(url) ?: return
        listOf("$key.bin", "$key.etag", "$key.bin.tmp", "$key.etag.tmp").forEach {
            runCatching { File(dir, it).delete() }
        }
    }

    /** 条目数（诊断用；只统计字节文件）。 */
    @Synchronized
    fun size(): Int = (dir.listFiles { f -> f.name.endsWith(".bin") }?.size ?: 0)

    private fun keyOf(url: String): String? = runCatching {
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private companion object {
        /** 单份清单缓存上限（与 OkHttpTransport.MAX_TEXT_BYTES 同量级：通道 JSON 均 < 64 KB）。 */
        const val DEFAULT_MAX_ENTRY_BYTES = 2 * 1024 * 1024
    }
}
