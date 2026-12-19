package com.abyss.tools.feature.downloader.engine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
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
 * N-DL-003 —— 工作窃取的端到端验收（真引擎 + 真实文件系统）。
 *
 * 场景：16 MiB Range 文件、2 线程、单源。首块（[0, 1MiB)）由慢源吐出
 * （每 32 KiB 阻塞 15ms → 首块需 ~0.5s），其余 15 块瞬时完成。
 * 期望：空闲 worker 在领完其余块后从慢块「剩余最多的 INFLIGHT 块」切走
 * 尾半段并自行完成；慢块 worker 越过新边界时钳位收口（不抛异常、不重试），
 * 任务在「单慢块全长」之前收敛，产物字节与源一致，块数 = 名义块数 + 窃取块数。
 */
class DownloaderEngineWorkStealTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private companion object {
        const val TOTAL = 16 * 1024 * 1024
        const val SLOW_READ = 32 * 1024
        const val SLOW_DELAY_MS = 15L
    }

    /** 慢速体：按 32 KiB 切片吐出，每片先睡 [delayMs]。 */
    private class TrickleInputStream(
        private val src: ByteArray,
        private val delayMs: Long,
    ) : InputStream() {
        private var pos = 0

        override fun read(): Int = if (pos < src.size) src[pos++].toInt() and 0xff else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= src.size) return -1
            if (delayMs > 0) Thread.sleep(delayMs)
            val n = minOf(len, SLOW_READ, src.size - pos)
            System.arraycopy(src, pos, b, off, n)
            pos += n
            return n
        }
    }

    /** 首块慢、其余瞬时的伪传输（206 + Content-Range）。 */
    private class SlowHeadTransport(private val data: ByteArray) : HttpRangeTransport {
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
            val slow = rangeStart == 0L
            val body: InputStream = if (slow) TrickleInputStream(slice, SLOW_DELAY_MS) else ByteArrayInputStream(slice)
            return HttpRangeResponse(206, headers, body)
        }
    }

    @Test
    fun `空闲 worker 窃取慢块尾段后任务提前收敛且产物一致`() {
        val dir = tmp.newFolder()
        val data = ByteArray(TOTAL) { (it % 251).toByte() }
        val transport = SlowHeadTransport(data)
        val engine = DownloaderEngine(
            transport = transport,
            dataDir = dir,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            // N-DL-004：本用例只测窃取 → 关闭自适应块大小，避免尾块被合并成 1 块
            config = DownloaderEngine.EngineConfig(
                threads = 2,
                backoffBaseMs = 1L,
                adaptiveChunk = false,
            ),
            random = Random(42),
            ioDispatcher = Dispatchers.IO,
        )
        val started = System.currentTimeMillis()
        val task = engine.submit(
            DownloaderEngine.TaskSpec(url = "https://example.com/steal.bin"),
        )
        val done = awaitSettled(engine, task.taskId)
        val elapsed = System.currentTimeMillis() - started

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertTrue(
            "窃取发生：块数应大于名义 16 块（实际 ${done.chunksTotal}；请求数 ${transport.requests}）",
            done.chunksTotal > 16,
        )
        assertEquals("全部块收口", done.chunksTotal, done.chunksDone)
        assertTrue(
            "应早于慢块全长 0.5s + 余量收敛（实际 ${elapsed}ms）",
            elapsed < 2_000,
        )
        val file = ControlFileStore.finalFile(dir, done.fileName)
        assertTrue("产物存在", file.exists())
        assertTrue("产物字节与源一致", file.readBytes().contentEquals(data))
        val control = ControlFileStore.load(ControlFileStore.controlFile(dir, done.fileName))
        assertEquals(VerifyState.SELF_CONSISTENT.name, control.verifyState)
        // 持久化块表仍是「有序 · 无洞 · 全量覆盖」的合法分割
        assertEquals(TOTAL.toLong(), control.chunks.last().endInclusive + 1)
    }

    @Test
    fun `关掉窃取开关时行为回退为不切块`() {
        val dir = tmp.newFolder()
        val data = ByteArray(TOTAL) { (it % 251).toByte() }
        val transport = SlowHeadTransport(data)
        val engine = DownloaderEngine(
            transport = transport,
            dataDir = dir,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            config = DownloaderEngine.EngineConfig(
                threads = 2,
                backoffBaseMs = 1L,
                stealMinTailBytes = 0L,
                adaptiveChunk = false,
            ),
            random = Random(42),
            ioDispatcher = Dispatchers.IO,
        )
        val task = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/nosteal.bin"))
        val done = awaitSettled(engine, task.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertEquals("关闭开关后块数保持名义 16 块", 16, done.chunksTotal)
        assertTrue(ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data))
    }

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
}