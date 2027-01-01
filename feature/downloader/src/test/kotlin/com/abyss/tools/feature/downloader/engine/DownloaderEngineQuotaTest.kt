package com.abyss.tools.feature.downloader.engine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * N-DL-007 —— 下载目录容量配额与 LRU 清理（端到端：真实文件系统 + 伪传输）。
 */
class DownloaderEngineQuotaTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private companion object {
        const val FILE_BYTES = 600
    }

    private class FakeTransport(
        private val data: ByteArray,
        private val blockFirstRead: CountDownLatch? = null,
        private val releaseRead: CountDownLatch? = null,
        private val gateUrl: String? = null,
    ) : HttpRangeTransport {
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
            val gatedUrl = gateUrl == null || url.contains(gateUrl)
            val stream: InputStream = if (blockFirstRead != null && releaseRead != null && gatedUrl) {
                object : ByteArrayInputStream(slice) {
                    private var gated = false
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (!gated) {
                            gated = true
                            blockFirstRead.countDown()
                            releaseRead.await(10, TimeUnit.SECONDS)
                        }
                        return super.read(b, off, len)
                    }
                }
            } else {
                ByteArrayInputStream(slice)
            }
            return HttpRangeResponse(206, headers, stream)
        }
    }

    private fun data() = ByteArray(FILE_BYTES) { (it % 97).toByte() }

    private fun newEngine(
        dir: File,
        quota: Long,
        transport: HttpRangeTransport = FakeTransport(data()),
    ): DownloaderEngine = DownloaderEngine(
        transport = transport,
        dataDir = dir,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        config = DownloaderEngine.EngineConfig(
            threads = 1,
            backoffBaseMs = 1L,
            adaptiveChunk = false,
            storageQuotaBytes = quota,
        ),
        random = Random(7),
        ioDispatcher = Dispatchers.IO,
    )

    private fun awaitSettled(engine: DownloaderEngine, taskId: String, timeoutMs: Long = 10_000): TaskSnapshot {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val s = engine.snapshots.value.firstOrNull { it.taskId == taskId }
            if (s != null && !s.state.isActive) return s
            Thread.sleep(15)
        }
        throw AssertionError("任务未在 ${timeoutMs}ms 内终态：${engine.snapshots.value.map { it.state }}")
    }

    /**
     * 等待条件成立（配额清理在 COMPLETED 发布之后的 IO 线程里执行 —— 快照可能先见完成、
     * 后见旧件消失；断言前等清理落定，杜绝时序抖动）。
     */
    private fun awaitUntil(timeoutMs: Long = 5_000, what: String = "条件", cond: () -> Boolean) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (cond()) return
            Thread.sleep(15)
        }
        throw AssertionError("等待超时：$what")
    }

    private fun complete(engine: DownloaderEngine, name: String): String {
        val task = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/$name", fileNameOverride = name))
        val done = awaitSettled(engine, task.taskId)
        assertEquals("${name} 应完成", DownloadPhase.COMPLETED, done.state)
        return task.taskId
    }

    @Test
    fun `超配额时完成即按 LRU 清理最久未用的旧完成件`() {
        val dir = tmp.newFolder()
        // 配额 1000：单文件 600 → 第 2 个完成时 1200 超限，清掉最旧的第 1 个
        val engine = newEngine(dir, quota = 1000L)
        val a = complete(engine, "a.bin")
        Thread.sleep(25) // 让 updatedAt 拉开（LRU 判据）
        val b = complete(engine, "b.bin")
        awaitUntil(what = "a 被清掉") { engine.snapshots.value.none { it.taskId == a } }

        val ids = engine.snapshots.value.map { it.taskId }
        assertEquals("只应留下刚完成的 b", listOf(b), ids)
        assertNull("a 的任务行应移除", engine.snapshots.value.firstOrNull { it.taskId == a })
        assertNull("a 的成品应删除", engine.completedFile(a))
        assertFalse(File(dir, "a.bin").exists())
        assertFalse("a 的控制文件应删除", File(dir, "a.bin.abyssdl.json").exists())
        assertNotNull("b 的成品应保留", engine.completedFile(b))
        assertTrue(File(dir, "b.bin").exists())
    }

    @Test
    fun `最近访问过的完成件不被优先清理`() {
        val dir = tmp.newFolder()
        // 配额 1300：A(600)+B(600)=1200 不超；访问 A 后再完成 C(600) → 1800 超
        // → 最久未用的是 B（未访问、完成早于 A 的访问时刻），清 B 后 1200 ✓
        val engine = newEngine(dir, quota = 1300L)
        val a = complete(engine, "a.bin")
        Thread.sleep(25)
        val b = complete(engine, "b.bin")
        Thread.sleep(25)
        assertNotNull("访问 A（打开 / 分享 / 安装都会走 completedFile）", engine.completedFile(a))
        Thread.sleep(25)
        val c = complete(engine, "c.bin")
        awaitUntil(what = "b 被清掉") { engine.snapshots.value.none { it.taskId == b } }

        val ids = engine.snapshots.value.map { it.taskId }.toSet()
        assertEquals("应保留最近访问的 a 与刚完成的 c", setOf(a, c), ids)
        assertFalse("b 的成品应被清", File(dir, "b.bin").exists())
        assertTrue(File(dir, "a.bin").exists())
        assertTrue(File(dir, "c.bin").exists())
    }

    @Test
    fun `活跃任务计入占用但永不清理，完成时清理更旧的完成件`() {
        val dir = tmp.newFolder()
        val blocked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val transport = FakeTransport(data(), blockFirstRead = blocked, releaseRead = release, gateUrl = "busy")
        val engine = newEngine(dir, quota = 1000L, transport = transport)

        // 1) 让一个任务卡在下载中（活跃；.part 已预分配到 600B，计入占用）
        val busy = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/busy.bin", fileNameOverride = "busy.bin")).taskId
        assertTrue("分块读应被门控卡住", blocked.await(5, TimeUnit.SECONDS))
        assertEquals(DownloadPhase.DOWNLOADING, engine.snapshots.value.first { it.taskId == busy }.state)

        // 2) 完成 A（A 不受门控）：总量 = 在途 600 + A 600 = 1200 > 1000，但唯一可清项是刚完成的 A
        //    （受保护）→ 一条都不清；在途 .part 与活跃任务也不得被动
        val a = engine.submit(DownloaderEngine.TaskSpec(url = "https://example.com/a.bin", fileNameOverride = "a.bin")).taskId
        val doneA = awaitSettled(engine, a)
        assertEquals(DownloadPhase.COMPLETED, doneA.state)
        assertTrue("受保护的刚完成件不得被清", File(dir, "a.bin").exists())
        assertEquals("在途任务仍在", DownloadPhase.DOWNLOADING, engine.snapshots.value.first { it.taskId == busy }.state)
        assertTrue("在途 .part 不得被清", File(dir, "busy.bin.abyssdl.part").exists())

        // 3) 放行 busy（更晚完成）：总量 1200 > 1000 → 清更旧的 A，留下刚完成的 busy
        Thread.sleep(30)
        release.countDown()
        assertEquals(DownloadPhase.COMPLETED, awaitSettled(engine, busy).state)
        awaitUntil(what = "a 被清掉") { engine.snapshots.value.none { it.taskId == a } }
        val ids = engine.snapshots.value.map { it.taskId }.toSet()
        assertEquals("应只留 busy", setOf(busy), ids)
        assertFalse("A 的成品应被清", File(dir, "a.bin").exists())
        assertFalse("A 的控制文件应被清", File(dir, "a.bin.abyssdl.json").exists())
        assertTrue(File(dir, "busy.bin").exists())
        assertNotNull(engine.completedFile(busy))
    }

    @Test
    fun `配额为 0 时不做任何清理`() {
        val dir = tmp.newFolder()
        val engine = newEngine(dir, quota = 0L)
        val a = complete(engine, "a.bin")
        val b = complete(engine, "b.bin")
        assertEquals(setOf(a, b), engine.snapshots.value.map { it.taskId }.toSet())
        assertTrue(File(dir, "a.bin").exists())
        assertTrue(File(dir, "b.bin").exists())
    }

    @Test
    fun `手动收紧配额后 enforceQuotaNow 立即收敛`() {
        val dir = tmp.newFolder()
        val engine = newEngine(dir, quota = 0L)
        val a = complete(engine, "a.bin")
        Thread.sleep(25)
        val b = complete(engine, "b.bin")
        assertEquals(setOf(a, b), engine.snapshots.value.map { it.taskId }.toSet())

        engine.setStorageQuota(700L)
        assertEquals(700L, engine.storageQuotaBytes)
        assertEquals("应清理 1 条", 1, engine.enforceQuotaNow())
        assertEquals("留下较新的 b", listOf(b), engine.snapshots.value.map { it.taskId })
        assertFalse(File(dir, "a.bin").exists())
        assertTrue(File(dir, "b.bin").exists())
    }

    @Test
    fun `冷启恢复时按配额清理最旧的完成件`() {
        val dir = tmp.newFolder()
        val first = newEngine(dir, quota = 0L)
        val a = complete(first, "a.bin")
        Thread.sleep(25)
        val b = complete(first, "b.bin")
        assertEquals(setOf(a, b), first.snapshots.value.map { it.taskId }.toSet())

        // 重启：新引擎同目录 + 配额 700 → restoreFromDisk 即清最旧的 a
        val second = newEngine(dir, quota = 700L)
        val restored = second.restoreFromDisk()
        assertEquals("冷启后只剩 b", listOf(b), restored.map { it.taskId })
        assertFalse(File(dir, "a.bin").exists())
        assertFalse("a 的控制文件也应清掉（否则下次冷启又冒出来）", File(dir, "a.bin.abyssdl.json").exists())
        assertTrue(File(dir, "b.bin").exists())
        assertNotNull(second.completedFile(b))
    }
}