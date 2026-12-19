package com.abyss.tools.feature.downloader.engine

import java.io.ByteArrayInputStream
import java.io.File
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
 * N-DL-005 —— 分场景限速端到端：引擎接纳设备场景单任务限速并真实节流
 * （256 KiB 单块文件，场景 128 KiB/s：首 128 KiB 立即，后 128 KiB 必须等 ~1s）。
 */
class DownloaderEngineSceneRateTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private companion object {
        const val TOTAL = 256 * 1024
        const val SCENE_BPS = 128L * 1024
    }

    private class FakeTransport(private val data: ByteArray) : HttpRangeTransport {
        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
        ): HttpRangeResponse {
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

    private fun newEngine(transport: HttpRangeTransport, dir: File): DownloaderEngine =
        DownloaderEngine(
            transport = transport,
            dataDir = dir,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            config = DownloaderEngine.EngineConfig(threads = 1, backoffBaseMs = 1L),
            random = Random(42),
            ioDispatcher = Dispatchers.IO,
        )

    private fun awaitSettled(engine: DownloaderEngine, taskId: String, timeoutMs: Long = 15_000): TaskSnapshot {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val snapshot = engine.snapshots.value.firstOrNull { it.taskId == taskId }
            if (snapshot != null && !snapshot.state.isActive) return snapshot
            Thread.sleep(20)
        }
        throw AssertionError("任务未在 ${timeoutMs}ms 内到达终态：${engine.snapshots.value}")
    }

    private fun downloadOnce(engine: DownloaderEngine, name: String): Pair<TaskSnapshot, Long> {
        val start = System.currentTimeMillis()
        val task = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/$name.bin"))
        val done = awaitSettled(engine, task.taskId)
        return done to (System.currentTimeMillis() - start)
    }

    @Test
    fun `场景限速真实节流且放开后恢复全速`() {
        val data = ByteArray(TOTAL) { (it % 251).toByte() }

        // 1) 不限速基线（模拟 WiFi + 非省电）
        val fastDir = tmp.newFolder()
        val fastTransport = FakeTransport(data)
        val fastEngine = newEngine(fastTransport, fastDir)
        assertEquals(0L, fastEngine.effectiveTaskBps)
        val (fastDone, fastMs) = downloadOnce(fastEngine, "fast")
        assertEquals(DownloadPhase.COMPLETED, fastDone.state)
        assertEquals(VerifyState.SELF_CONSISTENT, fastDone.verifyState)

        // 2) 场景限速 128 KiB/s（模拟移动网络 / 省电档下发）
        val slowDir = tmp.newFolder()
        val slowTransport = FakeTransport(data)
        val slowEngine = newEngine(slowTransport, slowDir)
        slowEngine.setSceneRateLimit(SCENE_BPS)
        assertEquals(SCENE_BPS, slowEngine.effectiveTaskBps)
        val (slowDone, slowMs) = downloadOnce(slowEngine, "slow")
        assertEquals(DownloadPhase.COMPLETED, slowDone.state)
        assertTrue(
            "限速下载应明显慢于不限速（fast=${fastMs}ms slow=${slowMs}ms）",
            slowMs >= fastMs + 600,
        )
        assertTrue(
            "产物字节一致",
            com.abyss.tools.feature.downloader.engine.ControlFileStore
                .finalFile(slowDir, slowDone.fileName).readBytes().contentEquals(data),
        )

        // 3) 场景解除（回到 WiFi）→ 生效速率归 0，后续任务不受限
        slowEngine.setSceneRateLimit(0L)
        assertEquals(0L, slowEngine.effectiveTaskBps)
        val (againDone, againMs) = downloadOnce(slowEngine, "restored")
        assertEquals(DownloadPhase.COMPLETED, againDone.state)
        assertTrue("放开后应恢复全速（again=${againMs}ms slow=${slowMs}ms）", againMs < 600)
    }

    @Test
    fun `手动限速与场景限速取更严者`() {
        val dir = tmp.newFolder()
        val engine = DownloaderEngine(
            transport = FakeTransport(ByteArray(1024)),
            dataDir = dir,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            config = DownloaderEngine.EngineConfig(threads = 1, perTaskBps = 300L * 1024),
            random = Random(42),
            ioDispatcher = Dispatchers.IO,
        )
        assertEquals("仅手动", 300L * 1024, engine.effectiveTaskBps)

        engine.setSceneRateLimit(2L * 1024 * 1024)
        assertEquals("手动更严 → 手动生效", 300L * 1024, engine.effectiveTaskBps)

        engine.setSceneRateLimit(64L * 1024)
        assertEquals("场景更严 → 场景生效", 64L * 1024, engine.effectiveTaskBps)

        engine.setSceneRateLimit(0L)
        assertEquals("场景解除 → 回手动", 300L * 1024, engine.effectiveTaskBps)
    }
}