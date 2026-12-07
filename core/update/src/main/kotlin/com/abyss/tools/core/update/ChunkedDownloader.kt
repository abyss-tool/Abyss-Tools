package com.abyss.tools.core.update

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * N-UPD-004 §5.5 · 多段 Range 分片下载执行器（纯 JVM 可测，AC-006）。
 *
 * 执行语义（ADR-016 §2.2 双层摘要纪律）：
 *  - 64 KiB 探测片先行（代价上界 64 KiB）测单连接吞吐 —— 快（≥阈值）
 *    则整体退回 [HttpTransport.download] 单连接（SINGLE 反例护栏）；
 *  - 每段独立 `.part.<i>` + `Range: bytes=start-end`（经
 *    [HttpTransport.downloadRange]，镜像链自动回退）；
 *  - 每段完成即验 `chunkSha256s[i]`（摘要来自已验签清单 → 分片天然
 *    在信任链内）；坏片只重下该片（退避 200ms×2^n，上限 3 次）；
 *  - 合并顺序固定（RandomAccessFile 预分配 + 逐段拷贝）；
 *  - **合并后仍由调用方强制整包 SHA-256 + sizeBytes 双校验**（UpdateManager
 *    管线不变，ADR-008 不可省）；任一失败 → 清理全部 `.part.*`。
 *
 * 进度聚合单调不回退（各分片已下载字节求和，FR/§5.5 UX 纪律）。
 */
class ChunkedDownloader(
    private val transport: HttpTransport,
    private val concurrency: Int = 4,
    private val speedThresholdKbps: Long = FastDownloadPlanner.DEFAULT_SPEED_THRESHOLD_KBPS,
) {

    sealed interface Outcome {
        /** 分片完成（dest 已合并落盘；调用方仍须整包校验）。 */
        data class Chunked(val chunks: Int, val retriedChunks: Int) : Outcome

        /** 探测判明单连接足够 → 已退回单连接下载（dest 已落盘）。 */
        data class SingleConnection(val reason: String) : Outcome
    }

    /** 探测片大小（≤64 KiB，与镜像竞速探测同口径）。 */
    private val probeBytes = PROBE_BYTES

    suspend fun download(
        url: String,
        dest: File,
        sizeBytes: Long,
        chunkSize: Long,
        chunkSha256s: List<String>,
        onProgress: (readBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Outcome = withContext(Dispatchers.IO) {
        dest.parentFile?.mkdirs()
        val probe = probeThroughput(url, dest, sizeBytes)
        if (probe == null) {
            // 探测失败（无 206 / 网络异常）→ 无法判定吞吐，诚实退回单连接
            cleanupParts(dest)
            transport.download(url, dest, onProgress)
            return@withContext Outcome.SingleConnection("探测片失败（无 206）—— 单连接兜底")
        }
        if (probe >= speedThresholdKbps) {
            // 反例护栏：单连接已够快 —— 整体退回旧链（探测片代价 ≤ 64 KiB）
            cleanupParts(dest)
            transport.download(url, dest, onProgress)
            return@withContext Outcome.SingleConnection(
                "探测吞吐 ${probe} KB/s ≥ 阈值 $speedThresholdKbps KB/s —— 单连接足够",
            )
        }

        val chunkCount = ((sizeBytes + chunkSize - 1) / chunkSize).coerceAtLeast(1).toInt()
        var retried = 0
        val partFiles = (0 until chunkCount).map { i -> partFileOf(dest, i) }
        try {
            // 分批并发（concurrency 上限）：批内 awaitAll，批间顺序推进
            val batches = partFiles.chunked(concurrency)
            for (batch in batches) {
                coroutineScope {
                    batch.map { part ->
                        async { fetchChunkWithRetry(url, part, sizeBytes, chunkSize, chunkSha256s, onProgress) }
                    }.awaitAll()
                }.let { results -> retried += results.count { it > 0 } }
            }
            mergeParts(dest, partFiles, sizeBytes)
            cleanupParts(dest)
            Outcome.Chunked(chunks = chunkCount, retriedChunks = retried)
        } catch (e: Exception) {
            cleanupParts(dest)
            runCatching { dest.delete() }
            throw e
        }
    }

    /** 64 KiB 探测片实测吞吐（KB/s；探测失败 → null = 无法判定 → 不分片）。 */
    private fun probeThroughput(url: String, dest: File, sizeBytes: Long): Long? = runCatching {
        val probeFile = File(dest.parentFile, dest.name + ".probe")
        val started = System.nanoTime()
        val end = (probeBytes - 1).coerceAtMost(sizeBytes - 1)
        transport.downloadRange(url, 0, end, probeFile)
        val wallMs = (System.nanoTime() - started) / 1_000_000
        runCatching { probeFile.delete() }
        if (wallMs <= 0) null
        else probeFile.length() / 1024L * 1000L / wallMs
    }.getOrNull()

    /** 单段下载 + 摘要校验 + 退避重试（坏片只重下该片，返回重试次数）。 */
    private fun fetchChunkWithRetry(
        url: String,
        part: File,
        sizeBytes: Long,
        chunkSize: Long,
        chunkSha256s: List<String>,
        onProgress: (Long, Long) -> Unit,
    ): Int {
        val index = part.name.substringAfterLast(".part.").toInt()
        val start = index.toLong() * chunkSize
        val end = (start + chunkSize - 1).coerceAtMost(sizeBytes - 1)
        val expected = chunkSha256s.getOrNull(index)
        var attempts = 0
        while (true) {
            try {
                transport.downloadRange(url, start, end, part)
                if (expected != null && sha256Of(part) != expected.lowercase()) {
                    throw IOException("分片 $index 摘要不符（坏片重下，退避 ${backoffMs(attempts)}ms）")
                }
                return attempts
            } catch (e: IOException) {
                attempts++
                if (attempts > MAX_RETRIES) throw e
                if (backoffMs(attempts) > 0) Thread.sleep(backoffMs(attempts))
            }
        }
    }

    private fun mergeParts(dest: File, parts: List<File>, sizeBytes: Long) {
        RandomAccessFile(dest, "rw").use { out ->
            out.setLength(0)
            for (part in parts) {
                java.io.FileInputStream(part).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        out.write(buffer, 0, read)
                    }
                }
            }
            if (sizeBytes > 0 && out.length() != sizeBytes) {
                throw IOException("合并后体积 ${out.length()} ≠ 声明 $sizeBytes —— 丢弃全部分片")
            }
        }
    }

    private fun cleanupParts(dest: File) {
        runCatching {
            dest.parentFile?.listFiles()?.forEach { f ->
                if (f.name.startsWith(dest.name + ".part.") || f.name == dest.name + ".probe") {
                    f.delete()
                }
            }
        }
    }

    private fun backoffMs(attempt: Int): Long = 200L shl (attempt - 1).coerceIn(0, 2)

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        java.io.FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PROBE_BYTES: Long = 64L * 1024
        const val MAX_RETRIES = 3
    }
}

private fun partFileOf(dest: File, index: Int): File =
    File(dest.parentFile, "${dest.name}.part.$index")
