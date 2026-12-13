package com.abyss.tools.feature.downloader.engine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * N-DL-002 —— 下载内核升级的验收用例（真 JVM 引擎 + 伪传输 + 真实文件系统）。
 *
 * 覆盖四项「升级必须真兑现」的行为，防止升级点只写在注释里：
 *  1. U5 整文件期望哈希：不符 → fail-closed（不改名 / 保留 .part / UNVERIFIED）；
 *  2. U5 期望哈希相符（大小写 / 空白不敏感）→ 正常改名放行；
 *  3. U2 退避封顶 + 全抖动（第 10 次退避不得越过 30s + 抖动上限）；
 *  4. U12 守卫型传输：白名单拒绝记为 LENGTH_MISMATCH，该源一次即失效、
 *     不进入 8 次退避；未被拒的主源照常完成；
 *  5. U8 200 全量重下后吸收新 ETag，不再带旧 validator 反复重启。
 */
class DownloaderEngineUpgradeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** 伪传输：探测 206 + Range 切片；可注入第 N 次请求的异常响应。
     *
     * 精修批次（Flaky 加固）：requests 改 AtomicInteger —— 旧计数在双
     * worker 并发下非原子（丢失更新），是 U8 偶发红的第一层噪声源。 */
    private class FakeTransport(
        val data: ByteArray,
        val etag: String? = "\"v1\"",
    ) : HttpRangeTransport {

        val requests = AtomicInteger()

        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
        ): HttpRangeResponse {
            requests.incrementAndGet()
            return if (rangeStart == null) {
                response(
                    200,
                    data,
                    mapOf(
                        "Content-Length" to data.size.toString(),
                        "ETag" to (etag ?: ""),
                        "Accept-Ranges" to "bytes",
                    ),
                )
            } else {
                val end = minOf(rangeEndInclusive ?: (data.size - 1L), data.size - 1L)
                val slice = data.copyOfRange(rangeStart.toInt(), end.toInt() + 1)
                response(
                    206,
                    slice,
                    mapOf(
                        "Content-Range" to "bytes $rangeStart-$end/${data.size}",
                        "ETag" to (etag ?: ""),
                        "Accept-Ranges" to "bytes",
                    ),
                )
            }
        }

        fun response(
            code: Int,
            body: ByteArray,
            headers: Map<String, String>,
        ): HttpRangeResponse {
            val headerMap = HashMap<String, List<String>>()
            headers.forEach { (k, v) -> headerMap[k.lowercase()] = listOf(v) }
            return HttpRangeResponse(code, headerMap, ByteArrayInputStream(body))
        }
    }

    /** 守卫型伪传输：先过 guard 再服务，记录每源命中次数（U12 ——
     * 精修批次：hits 改 ConcurrentHashMap，双 worker 并发写不丢账）。 */
    private inner class GuardedFakeTransport(
        private val data: ByteArray,
        private val rejectUrlPrefix: String,
    ) : GuardedHttpRangeTransport {

        val hits = ConcurrentHashMap<String, Int>()
        private val base = FakeTransport(data)

        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
        ): HttpRangeResponse = get(url, rangeStart, rangeEndInclusive, ifRange, null)

        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
            guard: ((String) -> Unit)?,
        ): HttpRangeResponse {
            hits[url] = (hits[url] ?: 0) + 1
            guard?.invoke(url)
            if (url.startsWith(rejectUrlPrefix)) {
                throw DownloadTransportException(
                    kind = DownloadErrorKind.LENGTH_MISMATCH,
                    statusCode = 0,
                    message = "通道守卫拒绝",
                )
            }
            return base.get(url, rangeStart, rangeEndInclusive, ifRange)
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun newEngine(
        transport: HttpRangeTransport,
        dir: File,
        threads: Int = 2,
    ): DownloaderEngine = DownloaderEngine(
        transport = transport,
        dataDir = dir,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        config = DownloaderEngine.EngineConfig(threads = threads, backoffBaseMs = 1L),
        random = Random(42),
        ioDispatcher = Dispatchers.IO,
    )

    private fun awaitSettled(
        engine: DownloaderEngine,
        taskId: String,
        timeoutMs: Long = 10_000,
    ): TaskSnapshot {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            val snapshot = engine.snapshots.value.firstOrNull { it.taskId == taskId }
            if (snapshot != null && !snapshot.state.isActive) return snapshot
            Thread.sleep(20)
        }
        throw AssertionError("任务未在 ${timeoutMs}ms 内到达终态：${engine.snapshots.value}")
    }

    // ── U5：期望哈希不符 fail-closed ──────────────────────────────────

    @Test
    fun `整文件哈希与索引不符时保留 part 且不放行`() {
        val dir = tmp.newFolder()
        val data = ByteArray(300 * 1024) { (it % 251).toByte() }
        val engine = newEngine(FakeTransport(data), dir)
        val snapshot = engine.submit(
            DownloaderEngine.TaskSpec(
                url = "https://example.com/pkg.bin",
                sha256 = "0".repeat(64),
            ),
        )
        val failed = awaitSettled(engine, snapshot.taskId)

        assertEquals(DownloadPhase.FAILED, failed.state)
        assertNotNull("校验失败必须给人话回执", failed.error)
        assertTrue("回执点明哈希不符", failed.error!!.contains("SHA-256"))
        assertEquals(VerifyState.UNVERIFIED, failed.verifyState)
        assertFalse(
            "不得改名放行到安装链路",
            ControlFileStore.finalFile(dir, failed.fileName).exists(),
        )
        assertTrue(
            "保留 .part 供排查与重下",
            ControlFileStore.partFile(dir, failed.fileName).exists(),
        )
        assertFalse(
            "控制文件不记 DONE",
            ControlFileStore.load(ControlFileStore.controlFile(dir, failed.fileName))
                .chunks.all { it.state == "verified" },
        )
    }

    // ── U5：期望哈希相符（大小写 / 空白不敏感）──────────────────────

    @Test
    fun `整文件哈希相符时按索引期望值放行`() {
        val dir = tmp.newFolder()
        val data = ByteArray(300 * 1024) { (it % 251).toByte() }
        val engine = newEngine(FakeTransport(data), dir)
        val expected = "  ${sha256(data).uppercase()}  "
        val snapshot = engine.submit(
            DownloaderEngine.TaskSpec(url = "https://example.com/pkg.bin", sha256 = expected),
        )
        val done = awaitSettled(engine, snapshot.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertEquals(VerifyState.SELF_CONSISTENT, done.verifyState)
        val file = ControlFileStore.finalFile(dir, done.fileName)
        assertTrue(file.exists())
        assertTrue("产物字节与源一致", file.readBytes().contentEquals(data))
        assertEquals(
            sha256(data),
            ControlFileStore.load(ControlFileStore.controlFile(dir, done.fileName)).wholeFileSha256,
        )
    }

    // ── U2：退避封顶 30s + 抖动上限 ─────────────────────────────────

    @Test
    fun `连接级退避在高尝试次数下被封顶`() {
        val random = Random(7)
        // 500 shl attempt：第 6 次起越过 30s 封顶（attempt < MAX_CONNECT_RETRIES 才有退避）
        for (attempt in 5 until RetryPolicy.MAX_CONNECT_RETRIES) {
            val plan = RetryPolicy.decide(DownloadErrorKind.CONNECT, attempt, random)
            assertEquals(RetryPolicy.Decision.RETRY_SAME_SOURCE, plan.decision)
            assertTrue(
                "第 $attempt 次退避不得超过封顶 + 抖动：${plan.backoffMs}",
                plan.backoffMs <= RetryPolicy.BACKOFF_CAP_MS + RetryPolicy.BACKOFF_JITTER_MS,
            )
        }
    }

    // ── U12：守卫拒绝 → 该源一次即失效，不进入退避风暴 ──────────────

    @Test
    fun `通道守卫拒绝的镜像一次即失效且主源照常完成`() {
        val dir = tmp.newFolder()
        val data = ByteArray(300 * 1024) { (it % 251).toByte() }
        val transport = GuardedFakeTransport(data, rejectUrlPrefix = "https://mirror.example.com/")
        val engine = newEngine(transport, dir)
        val snapshot = engine.submit(
            DownloaderEngine.TaskSpec(
                url = "https://example.com/pkg.bin",
                mirrors = listOf("https://mirror.example.com/pkg.bin"),
                hostGuard = { url -> require(url.startsWith("https://")) { "非 https 通道" } },
            ),
        )
        val done = awaitSettled(engine, snapshot.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertEquals(
            "被拒镜像只探测一次，不重试",
            1,
            transport.hits["https://mirror.example.com/pkg.bin"] ?: 0,
        )
        val mirror = done.sources.first { it.url.startsWith("https://mirror") }
        assertTrue("被拒镜像源头标记失效", mirror.dead)
        assertNotNull("失效原因留痕", mirror.rejectReason)
    }

    // ── U8：200 全量重下后吸收新 ETag，不再反复重启 ────────────────

    @Test
    fun `内容变更返回 200 后吸收新 ETag 不再反复重启`() {
        val dir = tmp.newFolder()
        val data = ByteArray(300 * 1024) { (it % 251).toByte() }
        val base = FakeTransport(data)
        val count = AtomicInteger(0)
        val transport = object : HttpRangeTransport {
            override fun get(
                url: String,
                rangeStart: Long?,
                rangeEndInclusive: Long?,
                ifRange: String?,
            ): HttpRangeResponse {
                val seen = count.incrementAndGet()
                // 请求 1 = 探测（ETag v1）；请求 2 = 首个分块 → 200 内容变更（v2）
                if (seen == 2 && rangeStart != null) {
                    return base.response(
                        200,
                        data,
                        mapOf("Content-Length" to data.size.toString(), "ETag" to "\"v2\""),
                    )
                }
                return base.get(url, rangeStart, rangeEndInclusive, ifRange)
            }
        }
        val engine = newEngine(transport, dir)
        val snapshot = engine.submit(DownloaderEngine.TaskSpec("https://example.com/pkg.bin"))
        val done = awaitSettled(engine, snapshot.taskId)

        assertEquals(DownloadPhase.COMPLETED, done.state)
        assertTrue("全量重下如实标注", done.degraded)
        assertTrue("200 不得反复触发重启（请求数=${count.get()}）", count.get() < 8)
        assertEquals(
            "控制文件吸收新 validator",
            "\"v2\"",
            ControlFileStore.load(ControlFileStore.controlFile(dir, done.fileName)).etag,
        )
        assertTrue(
            ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data),
        )
    }

    // ── U8b：并发流式中触发全量重下，旧代 worker 优雅退出 ──────────

    /**
     * Flaky 根因的确定性复现装置（N-DL-002 U8b）：
     *
     * 旧实现在「双 worker 并发流式 + 其中一个 200 全量重下」时序下：
     * 未拿到 200 的 worker 正在流式写块 → 对方 restartTask 已把该块
     * resetAll 归还 PENDING → 下一发 advance 抛 ISE → classify 兜底
     * CONNECT → 重试循环重读 span（PENDING）再抛 ISE → 八次退避耗尽
     * FAIL_TASK —— 即 CI 偶发红灯（时序概率性命中，本地难复现）。
     *
     * 本装置把时序钉死（无 sleep 抽签）：首个 Range 请求 → 200 新 ETag；
     * 另一个 worker 的 206 body 首读**停在门控上**，直到控制文件落盘
     * 新 ETag（restartTask 写盘是同步的）才放行 —— 保证「旧代 worker
     * 流式中，全量重下已完成发号」这一交错 100% 成立。
     */
    private class RestartRaceTransport(
        private val base: FakeTransport,
        private val controlDir: File,
        private val deadlineMs: Long = 10_000,
    ) : HttpRangeTransport {

        private val firstRangeServed = AtomicInteger(0)

        /** 门控：重下发号已落盘（控制文件出现 v2）或流被关闭。 */
        @Volatile
        private var closed = false

        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
        ): HttpRangeResponse {
            // 探测请求（Range 0..512KiB）本身也携带 Range 头，但它不带
            // If-Range（控制文件尚未有 validator）—— 以此区分探测与分块：
            // 探测必须拿到正常 206（否则整档降级单连接，重下分支永不触发）。
            if (ifRange == null) {
                return base.get(url, rangeStart, rangeEndInclusive, null)
            }
            if (firstRangeServed.compareAndSet(0, 1)) {
                // 首个分块请求（携带旧 If-Range v1）→ 200 内容变更（本
                // worker 触发 restartTask）
                return base.response(
                    200,
                    base.data,
                    mapOf("Content-Length" to base.data.size.toString(), "ETag" to "\"v2\""),
                )
            }
            // 其余分块请求：206 切片，但 body 首读停在门控上 —— 直到
            // restartTask 把新 ETag 落盘（发号完成）才放行首字节。
            val slice = sliceOf(rangeStart!!, rangeEndInclusive)
            val headers = mapOf(
                "Content-Range" to "bytes $rangeStart-${slice.size - 1 + rangeStart}/${base.data.size}",
                "ETag" to "\"v2\"",
                "Accept-Ranges" to "bytes",
            )
            val body = GatedSliceStream(slice, ::restartPersisted)
            return HttpRangeResponse(206, headersOf(headers), body)
        }

        private fun sliceOf(rangeStart: Long, rangeEndInclusive: Long?): ByteArray {
            val end = minOf(rangeEndInclusive ?: (base.data.size - 1L), base.data.size - 1L)
            return base.data.copyOfRange(rangeStart.toInt(), end.toInt() + 1)
        }

        private fun restartPersisted(): Boolean {
            // 探测期 / 首写前控制文件不存在 —— runCatching 兼容读到半
            // 写状态（写盘是 tmp → rename 原子替换，不会读到撕坏 JSON）。
            if (closed) return true
            val file = ControlFileStore.listControlFiles(controlDir).firstOrNull() ?: return false
            val control = runCatching { ControlFileStore.load(file) }.getOrNull() ?: return false
            return control.etag == "\"v2\""
        }

        private fun headersOf(headers: Map<String, String>): HashMap<String, List<String>> {
            val map = HashMap<String, List<String>>()
            headers.forEach { (k, v) -> map[k.lowercase()] = listOf(v) }
            return map
        }

        /** 门控切片流：首读等到重下发号落盘；close 即刻放行（防死等）。 */
        private inner class GatedSliceStream(
            private val slice: ByteArray,
            private val gate: () -> Boolean,
        ) : InputStream() {
            private var pos = 0
            private var released = false

            private fun awaitGate() {
                if (released) return
                val start = System.currentTimeMillis()
                while (!gate() && System.currentTimeMillis() - start < deadlineMs) {
                    Thread.sleep(20)
                }
                released = true
            }

            override fun read(): Int {
                awaitGate()
                if (pos >= slice.size) return -1
                return slice[pos++].toInt() and 0xFF
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                awaitGate()
                if (pos >= slice.size) return -1
                val n = minOf(len, slice.size - pos)
                System.arraycopy(slice, pos, b, off, n)
                pos += n
                return n
            }

            override fun close() {
                closed = true
                released = true
            }
        }
    }

    @Test
    fun `并发流式中触发全量重下时旧代 worker 优雅退出不致任务失败`() {
        val dir = tmp.newFolder()
        val data = ByteArray(300 * 1024) { (it % 251).toByte() } // 2 块（256KiB 下限切分）
        val base = FakeTransport(data)
        val transport = RestartRaceTransport(base, dir)
        val engine = newEngine(transport, dir)
        val snapshot = engine.submit(DownloaderEngine.TaskSpec("https://example.com/pkg.bin"))
        val done = awaitSettled(engine, snapshot.taskId)

        assertEquals(
            "旧代流式中被 resetAll 打断后任务必须确定性收敛（U8b 守卫）",
            DownloadPhase.COMPLETED,
            done.state,
        )
        assertTrue("全量重下如实标注", done.degraded)
        assertEquals(
            "新 validator 落盘",
            "\"v2\"",
            ControlFileStore.load(ControlFileStore.controlFile(dir, done.fileName)).etag,
        )
        assertTrue(
            "产物与源一致（新旧字节零拼接）",
            ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data),
        )
    }
}