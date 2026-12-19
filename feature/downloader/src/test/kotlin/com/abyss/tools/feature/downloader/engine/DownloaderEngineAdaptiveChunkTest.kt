package com.abyss.tools.feature.downloader.engine

import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * N-DL-004 —— 自适应块大小的端到端验收（真引擎 + 真实文件系统）。
 *
 * 场景：8 MiB 文件、单线程（静态规划 = 8 × 1 MiB 块）。
 *  - 快链：首块完成后 EWMA 极高 → 目标块长打到上限 8 MiB → 尾部待领区被合并成 1 块，
 *    总块数从 8 坍缩为 2；
 *  - 关掉开关（adaptiveChunk=false）→ 块数保持名义 8；
 *  - 带 chunkSha256s 强校验清单 → 永不重切（块边界必须与清单对齐），块数 8 且 STRONG。
 */
class DownloaderEngineAdaptiveChunkTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private companion object {
        const val TOTAL = 8 * 1024 * 1024
        const val CHUNK = 1024 * 1024
    }

    private class FakeTransport(private val data: ByteArray) : HttpRangeTransport {
        @Volatile
        var requests = 0

        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
        ): HttpRangeResponse {
            requests += 1
            val headers = HashMap<String, List<String>>()
            headers["etag"] = listOf("\"v1\"")
            headers["accept-ranges"] = listOf("bytes")
            if (rangeStart == null) {
                headers["content-length"] = listOf(data.size.toString())
                return HttpRangeResponse(200, headers, ByteArrayInputStream(data))
            }
            val end = minOf(rangeEndInclusive ?: (data.size - 1L), data.size - 1L)
            headers["content-range"] = listOf("bytes $rangeStart-$end/${data.size}")
            val slice = data.copyOfRange(rangeStart.toInt(), end.toInt() + 1)
            return HttpRangeResponse(206, headers, ByteArrayInputStream(slice))
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun newEngine(
        transport: HttpRangeTransport,
        dir: File,
        config: DownloaderEngine.EngineConfig,
    ): DownloaderEngine = DownloaderEngine(
        transport = transport,
        dataDir = dir,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        config = config,
        random = Random(42),
        ioDispatcher = Dispatchers.IO,
    )

    private fun awaitSettled(
        engine: DownloaderEngine,
        taskId: String,
        timeoutMs: Long = 15_000,
    ): TaskSnapshot {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val snapshot = engine.snapshots.value.firstOrNull { it.taskId == taskId }
            if (snapshot != null && !snapshot.state.isActive) return snapshot
            Thread.sleep(20)
        }
        throw AssertionError("任务未在 ${timeoutMs}ms 内到达终态：${engine.snapshots.value}")
    }

    @Test
    fun `快链下尾部待领区被合并为目标块长并少发请求`() {
        val dir = tmp.newFolder()
        val data = ByteArray(TOTAL) { (it % 251).toByte() }
        val transport = FakeTransport(data)
        val engine = newEngine(
            transport, dir,
            DownloaderEngine.EngineConfig(threads = 1, backoffBaseMs = 1L, adaptIntervalMs = 0L),
        )
        val task = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/adapt.bin"))
        val done = awaitSettled(engine, task.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        // 静态规划 8 块（1 MiB）；首块完成后自适应把 7 MiB 待领区合并为 1 块 → 共 2 块
        assertEquals("自适应合并后总块数", 2, done.chunksTotal)
        assertEquals(done.chunksTotal, done.chunksDone)
        assertTrue("产物字节与源一致", ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data))
        // 探测 1 次 + 首块 1 次 + 合并大块 1 次 = 3 次请求（静态规划要 9 次）
        assertEquals("少发请求", 3, transport.requests)
        val control = ControlFileStore.load(ControlFileStore.controlFile(dir, done.fileName))
        assertEquals(VerifyState.SELF_CONSISTENT.name, control.verifyState)
        // 持久化块表：有序 · 无洞 · 全覆盖（[0, 1MiB) + [1MiB, 8MiB)）
        assertEquals(2, control.chunks.size)
        assertEquals(0L, control.chunks[0].start)
        assertEquals(CHUNK - 1L, control.chunks[0].endInclusive)
        assertEquals(CHUNK.toLong(), control.chunks[1].start)
        assertEquals(TOTAL - 1L, control.chunks[1].endInclusive)
    }

    @Test
    fun `关掉自适应开关时保持静态块数`() {
        val dir = tmp.newFolder()
        val data = ByteArray(TOTAL) { (it % 251).toByte() }
        val transport = FakeTransport(data)
        val engine = newEngine(
            transport, dir,
            DownloaderEngine.EngineConfig(
                threads = 1,
                backoffBaseMs = 1L,
                adaptIntervalMs = 0L,
                adaptiveChunk = false,
            ),
        )
        val task = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/static.bin"))
        val done = awaitSettled(engine, task.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertEquals("静态规划 8 块原样保留", 8, done.chunksTotal)
        assertTrue(ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data))
    }

    @Test
    fun `强校验清单任务永不重切块边界`() {
        val dir = tmp.newFolder()
        val data = ByteArray(TOTAL) { (it % 251).toByte() }
        val chunkSha = (0 until TOTAL step CHUNK).map { off ->
            sha256(data.copyOfRange(off, off + CHUNK))
        }
        val transport = FakeTransport(data)
        val engine = newEngine(
            transport, dir,
            DownloaderEngine.EngineConfig(threads = 1, backoffBaseMs = 1L, adaptIntervalMs = 0L),
        )
        val task = engine.submit(
            DownloaderEngine.TaskSpec(
                url = "https://example.com/strong.bin",
                chunkSha256s = chunkSha,
            ),
        )
        val done = awaitSettled(engine, task.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertEquals("清单对齐的 8 块不变", 8, done.chunksTotal)
        assertEquals(VerifyState.STRONG, done.verifyState)
        assertTrue(ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data))
    }
}