package com.abyss.tools.feature.downloader.engine

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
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

    /** 伪传输：探测 206 + Range 切片；可注入第 N 次请求的异常响应。 */
    private class FakeTransport(
        val data: ByteArray,
        val etag: String? = "\"v1\"",
    ) : HttpRangeTransport {

        @Volatile
        var requests = 0

        override fun get(
            url: String,
            rangeStart: Long?,
            rangeEndInclusive: Long?,
            ifRange: String?,
        ): HttpRangeResponse {
            requests += 1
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

    /** 守卫型伪传输：先过 guard 再服务，记录每源命中次数（U12）。 */
    private inner class GuardedFakeTransport(
        private val data: ByteArray,
        private val rejectUrlPrefix: String,
    ) : GuardedHttpRangeTransport {

        val hits = HashMap<String, Int>()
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
        var count = 0
        val transport = object : HttpRangeTransport {
            override fun get(
                url: String,
                rangeStart: Long?,
                rangeEndInclusive: Long?,
                ifRange: String?,
            ): HttpRangeResponse {
                count += 1
                // 请求 1 = 探测（ETag v1）；请求 2 = 首个分块 → 200 内容变更（v2）
                if (count == 2 && rangeStart != null) {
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
        assertTrue("200 不得反复触发重启（请求数=${count}）", count < 8)
        assertEquals(
            "控制文件吸收新 validator",
            "\"v2\"",
            ControlFileStore.load(ControlFileStore.controlFile(dir, done.fileName)).etag,
        )
        assertTrue(
            ControlFileStore.finalFile(dir, done.fileName).readBytes().contentEquals(data),
        )
    }
}