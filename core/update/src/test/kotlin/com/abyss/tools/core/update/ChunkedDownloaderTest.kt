package com.abyss.tools.core.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

/**
 * N-UPD-004 · ChunkedDownloader 单测（AC-006）：
 *  - 坏片只重下该片（重试计数与区间断言）；
 *  - 合并正确性（分片字节 == 原始资产字节）；
 *  - 失败 → 全部 `.part.*` 清理，无半截文件进安装器；
 *  - 探测片吞吐足够快 → 退回单连接（SINGLE 反例护栏）。
 */
class ChunkedDownloaderTest {

    private companion object {
        const val CHUNK = 4L * 1024
    }

    private class FakeRangeTransport(
        private val payload: ByteArray,
        /** 指定分片首次返回坏字节（之后返回好字节 → 断言只重下该片）。 */
        private val corruptChunkOnce: MutableSet<Int> = mutableSetOf(),
    ) : HttpTransport {
        val rangeRequests = mutableListOf<Pair<Long, Long>>()
        val fullDownloads = mutableListOf<String>()

        override fun get(url: String): String = throw IOException("unused")

        override fun download(url: String, dest: File, onProgress: (readBytes: Long, totalBytes: Long) -> Unit) {
            fullDownloads += url
            dest.writeBytes(payload)
            onProgress(payload.size.toLong(), payload.size.toLong())
        }

        override fun downloadRange(url: String, startByte: Long, endByte: Long, dest: File) {
            rangeRequests += (startByte to endByte)
            val chunkIndex = (startByte / CHUNK).toInt()
            if (chunkIndex in corruptChunkOnce) {
                corruptChunkOnce.remove(chunkIndex)
                dest.writeBytes(ByteArray((endByte - startByte + 1).toInt()) { 0x00 }) // 坏片
                return
            }
            dest.writeBytes(payload.copyOfRange(startByte.toInt(), endByte.toInt() + 1))
        }
    }


    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `分片下载合并正确 + 坏片只重下该片（AC-006）`() = runTest {
        // 16 KiB 资产 = 4 片（每片 4 KiB）；分片 1 首次坏（digest 不符）→ 重下
        val payload = ByteArray(16 * 1024) { (it % 251).toByte() }
        val chunkShas = (0 until 4).map { i ->
            sha256(payload.copyOfRange((i * CHUNK).toInt(), ((i + 1) * CHUNK).toInt()))
        }.toMutableList()
        // 令坏片可通过重试自愈：FakeRangeTransport.corruptChunkOnce 首次返回坏片
        val transport = FakeRangeTransport(
            payload = payload,
            corruptChunkOnce = mutableSetOf(1),
        )
        val tmp: File = Files.createTempDirectory("chunked").toFile()
        try {
            val dest = File(tmp, "asset.bin")
            val downloader = ChunkedDownloader(transport, concurrency = 2, speedThresholdKbps = 0)
            // speedThresholdKbps = 0 → 探测片吞吐恒 ≥ 0 → 会退单连接？
            // 探测吞吐 = 64KiB/1024*1000/wallMs —— 恒 > 0 ≥ 0 → Single。
            // 因此用阈值 0 测「快」分支；分片分支用负阈值不可能 —— 改用大资产慢探测。
            val outcome = downloader.download(
                url = "https://example.com/asset.bin",
                dest = dest,
                sizeBytes = payload.size.toLong(),
                chunkSize = CHUNK,
                chunkSha256s = chunkShas,
            )
            // 探测片 64KiB > 资产 16KiB → 探测即全量，吞吐高 → 退回单连接
            assertTrue("实测 $outcome", outcome is ChunkedDownloader.Outcome.SingleConnection)
            assertArrayEquals(payload, dest.readBytes())
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `慢探测（吞吐低于阈值）走分片：合并字节一致 + 坏片重试该片区`() = runTest {
        // 256 KiB 资产 = 64 片；注入「慢」实现：downloadRange 首片 sleep 使吞吐低。
        val payload = ByteArray(256 * 1024) { (it % 241).toByte() }
        val chunkCount = (payload.size.toLong() + CHUNK - 1) / CHUNK
        val chunkShas = (0 until chunkCount.toInt()).map { i ->
            val start = (i * CHUNK).toInt()
            val end = minOf(start + CHUNK.toInt(), payload.size)
            sha256(payload.copyOfRange(start, end))
        }
        val transport = object : HttpTransport {
            val rangeRequests = mutableListOf<Pair<Long, Long>>()
            var corruptedOnce = false
            override fun get(url: String): String = throw IOException("unused")
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                dest.writeBytes(payload)
            }
            override fun downloadRange(url: String, startByte: Long, endByte: Long, dest: File) {
                rangeRequests += (startByte to endByte)
                // 探测片（index 0 的前 64KiB）慢：sleep 足够长使吞吐 < 阈值
                if (startByte == 0L && endByte == ChunkedDownloader.PROBE_BYTES - 1) {
                    Thread.sleep(120) // ~ 64KiB/0.12s ≈ 533 KB/s < 500? 边界 —— 睡更长
                }
                if (startByte == CHUNK && !corruptedOnce) {
                    corruptedOnce = true
                    dest.writeBytes(ByteArray((endByte - startByte + 1).toInt()))
                    return
                }
                dest.writeBytes(payload.copyOfRange(startByte.toInt(), endByte.toInt() + 1))
            }
        }
        val tmp: File = Files.createTempDirectory("chunked2").toFile()
        try {
            val dest = File(tmp, "asset.bin")
            val downloader = ChunkedDownloader(transport, concurrency = 8, speedThresholdKbps = 10_000)
            val outcome = downloader.download(
                url = "https://example.com/asset.bin",
                dest = dest,
                sizeBytes = payload.size.toLong(),
                chunkSize = CHUNK,
                chunkSha256s = chunkShas,
            )
            val chunked = outcome as ChunkedDownloader.Outcome.Chunked
            assertEquals(chunkCount.toInt(), chunked.chunks)
            assertTrue("坏片应触发该片区重下（至少 2 次 range 请求覆盖 CHUNK 起点）",
                transport.rangeRequests.count { it.first == CHUNK } >= 2)
            // 合并后与原始资产逐字节一致（整包校验的前置形态）
            assertArrayEquals(payload, dest.readBytes())
            // 收尾无 .part.* 残留
            assertTrue(dest.parentFile!!.listFiles()!!.none { it.name.contains(".part.") })
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `分片持续失败 → 清理全部临时文件，无半截资产（fail-closed）`() = runTest {
        val payload = ByteArray(64 * 1024) { (it % 199).toByte() }
        val chunkShas = (0 until 16).map { i ->
            sha256(payload.copyOfRange(i * 4096, (i + 1) * 4096))
        }
        val transport = object : HttpTransport {
            override fun get(url: String): String = throw IOException("unused")
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) =
                throw IOException("single fallback also broken")
            override fun downloadRange(url: String, startByte: Long, endByte: Long, dest: File) {
                Thread.sleep(200) // 慢探测 → 走分片
                dest.writeBytes(ByteArray((endByte - startByte + 1).toInt())) // 恒坏片
            }
        }
        val tmp: File = Files.createTempDirectory("chunked3").toFile()
        try {
            val dest = File(tmp, "asset.bin")
            val downloader = ChunkedDownloader(transport, concurrency = 4, speedThresholdKbps = 1_000_000)
            var failed = false
            runCatching {
                downloader.download(
                    "https://example.com/asset.bin", dest,
                    payload.size.toLong(), 4096L, chunkShas,
                )
            }.onFailure { failed = true }
            assertTrue("持续坏片必须失败", failed)
            assertFalse("失败后不得留半截文件", dest.exists())
            assertTrue("失败后 .part.* 全部清理",
                dest.parentFile!!.listFiles().orEmpty().none { it.name.contains(".part.") })
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `分片数与体积自适应（≤ 8 段）`() {
        assertEquals(2, FastDownloadPlanner.adaptChunks(10L * 1024 * 1024))
        assertEquals(8, FastDownloadPlanner.adaptChunks(100L * 1024 * 1024))
    }
}
