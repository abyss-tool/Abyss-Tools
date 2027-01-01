package com.abyss.tools.core.update

import com.abyss.tools.core.common.security.SignatureVerificationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * N-UPD-006 · 清单协商缓存 / 批量并发验签单测（纯 JVM，条件 GET fake transport）。
 *
 * 签名向量与 [SignedHttpTransportTest] 同源（首签钥对 "hello" 的固定 detached
 * 签名）—— 传输层只关心「字节对是否原样验签」，清单内容本身不在被测面。
 *
 * 信任锚不降一寸的可验证断言：
 *  - 双 304 才复用缓存，且复用前对缓存字节对**重新验签**；
 *  - 单 304（清单新 × 签名旧或反之）绝不拼对验签，按源失败处理；
 *  - 缓存字节被本地篡改 → 复用失败 → 作废缓存 → 无条件重拉；
 *  - 开关关闭时即使配有缓存也从不读缓存（行为 == 基线）；
 *  - 批量模式任一份验签失败 → 整批 fail-closed，不返回部分结果。
 */
class SignedHttpTransportFastTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val helloSig = """
        untrusted comment: signature from abyss release key
        RWRx16ORC4gsd6h6gvEIcMQMu/CJekA15W+OF7wGUHZWYYk/vZZzECHKrw/tfdjVNHZqAJxSr6q6dFBpORzv4UOhpxyv9FiE2gw=
        trusted comment: file:hello.txt
        RWRx16ORC4gsdxu9hpnZrmRmmDjZVnRwJDmq4/QomzQgg+VFHeAOggc5vuNGJnm04F14eoLqRBOp3LGeT/zYW+STbpR/R6Kl8gg=
    """.trimIndent()

    private val versionUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/version.json"
    private val patchesUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/patches.json"

    /**
     * 条件 GET fake：按 URL 记录 If-None-Match，命中即回 304；统计并发峰值与响应体下发次数。
     *
     * 线程安全：[getSignedBatch] 会在多个 `Dispatchers.IO` 线程上并发调用
     * [getBytesConditional]，所以这里的记录结构必须是并发容器。普通 `ArrayList` /
     * `LinkedHashMap` 的并发写入会丢更新——2026-12-31 main CI 红灯即此因
     * （4 次请求只记到 3 次，`assertEquals(4, requests.size)` 误报；生产代码无误）。
     * 回归钉：用例 `request log never loses a record under concurrent conditional gets`。
     *
     * @param delayMs 单次请求的模拟时延；批量峰值并发用例用默认值拉开窗口，压力用例传 0。
     */
    private class ConditionalFakeTransport(
        private val bodies: Map<String, String>,
        private val delayMs: Long = 40,
    ) : HttpTransport {
        val etags = ConcurrentHashMap<String, String>()
        val requests: MutableList<Pair<String, String?>> = CopyOnWriteArrayList()
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val bodyHits = AtomicInteger()
        val forceNotModified: MutableSet<String> = ConcurrentHashMap.newKeySet()

        override fun get(url: String): String = String(getBytes(url))

        override fun getBytes(url: String): ByteArray {
            requests += url to null
            return bodies[url]?.toByteArray() ?: throw IOException("404 not found: $url")
        }

        override fun getBytesConditional(url: String, etag: String?): ConditionalGet {
            requests += url to etag
            val now = active.incrementAndGet()
            maxActive.updateAndGet { maxOf(it, now) }
            try {
                Thread.sleep(delayMs) // 拉长请求窗口，使并发 / 串行在 maxActive 上可区分
                val body = bodies[url] ?: throw IOException("404 not found: $url")
                val current = etags.getOrPut(url) { "\"etag-${url.hashCode().toUInt()}\"" }
                if (url in forceNotModified || (etag != null && etag == current)) {
                    return ConditionalGet(304, current, ByteArray(0))
                }
                bodyHits.incrementAndGet()
                return ConditionalGet(200, current, body.toByteArray())
            } finally {
                active.decrementAndGet()
            }
        }

        override fun download(
            url: String,
            dest: File,
            onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
        ) {
            throw IOException("fake transport: download not used in signed-manifest tests")
        }
    }

    /** 锁定直连的单源路由器（协商缓存路径要求 mirrorRouter 非空）。 */
    private fun directRouter(): MirrorRouter = MirrorRouter().apply {
        preferenceProvider = { "direct" }
        probeCache = emptyMap()
    }

    private fun signed(
        transport: HttpTransport,
        cache: ManifestCache?,
        flags: UpdateFastFlags,
    ) = SignedHttpTransport(
        transport, "version.json", null, directRouter(), cache,
    ) { flags }

    // ── 批量并发验签（update.fast.batch）────────────────────────────────

    @Test
    fun `batch fetches manifests concurrently and returns all verified texts`() {
        val t = ConditionalFakeTransport(
            mapOf(
                versionUrl to "hello", "$versionUrl.minisig" to helloSig,
                patchesUrl to "hello", "$patchesUrl.minisig" to helloSig,
            ),
        )
        val result = signed(t, null, UpdateFastFlags.OFF).getSignedBatch(listOf(versionUrl, patchesUrl))
        assertEquals(mapOf(versionUrl to "hello", patchesUrl to "hello"), result)
        assertEquals(4, t.requests.size)
        assertTrue(
            "清单之间必须并发（单份内部仍成对串行）：实测峰值并发 ${t.maxActive.get()}",
            t.maxActive.get() >= 2,
        )
    }

    @Test
    fun `request log never loses a record under concurrent conditional gets`() {
        // 回归钉（2026-12-31 main CI 红灯根因）：getSignedBatch 在多个 IO 线程上并发调用替身，
        // 替身的请求记录若退回非并发容器，并发 add 会丢更新——上一用例的
        // `assertEquals(4, requests.size)` 就会以 expected:<4> but was:<3> 误报。
        // 这里直接以多线程压测替身的记录面，不依赖 getSignedBatch 的调度时序。
        // 压测检出本质上是概率性的（独立审查复测：记录器退回 ArrayList 时多次运行均能检出，
        // 但并非每次）；下方结构断言保证退回非并发容器时必红。
        val threads = 8
        val perThread = 6_000
        val t = ConditionalFakeTransport(mapOf(versionUrl to "hello"), delayMs = 0)
        val gate = CountDownLatch(1)
        val workerFailures = ConcurrentLinkedQueue<Throwable>()
        val workers = (1..threads).map {
            Thread {
                try {
                    check(gate.await(30, TimeUnit.SECONDS)) { "起跑门超时" }
                    repeat(perThread) { t.getBytesConditional(versionUrl, null) }
                } catch (e: Throwable) {
                    // 工作线程的异常不会让 JUnit 失败，必须带回主线程断言
                    workerFailures += e
                }
            }.apply { start() }
        }
        gate.countDown()
        workers.forEach { it.join() }
        assertTrue("工作线程异常：$workerFailures", workerFailures.isEmpty())

        assertTrue(
            "请求记录器必须是 java.util.concurrent 并发容器（批量路径多 IO 线程并发写入）",
            t.requests.javaClass.name.startsWith("java.util.concurrent."),
        )
        assertEquals("并发条件 GET 的每一次请求都必须被记录", threads * perThread, t.requests.size)
        assertEquals("每次请求都应下发响应体", threads * perThread, t.bodyHits.get())
        assertTrue(t.requests.all { it == versionUrl to null })
    }

    @Test
    fun `batch fails closed when any manifest signature is invalid`() {
        val t = ConditionalFakeTransport(
            mapOf(
                versionUrl to "hello", "$versionUrl.minisig" to helloSig,
                patchesUrl to "tampered", "$patchesUrl.minisig" to helloSig,
            ),
        )
        try {
            signed(t, null, UpdateFastFlags.OFF).getSignedBatch(listOf(versionUrl, patchesUrl))
            fail("任一份验签失败必须整批 fail-closed")
        } catch (e: SignatureVerificationException) {
            assertTrue(e.message!!.contains("全部失败"))
        }
    }

    @Test
    fun `sequential getSigned stays sequential when batch is not used`() {
        val t = ConditionalFakeTransport(
            mapOf(versionUrl to "hello", "$versionUrl.minisig" to helloSig),
        )
        val s = signed(t, null, UpdateFastFlags.OFF)
        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals("逐份拉取不应跨清单并发", 1, t.maxActive.get())
    }

    // ── 清单协商缓存（update.fast.index304）─────────────────────────────

    @Test
    fun `index304 reuses verified pair on double 304 without downloading bodies`() {
        val t = ConditionalFakeTransport(
            mapOf(versionUrl to "hello", "$versionUrl.minisig" to helloSig),
        )
        val cache = ManifestCache(tmp.newFolder("manifest-cache"))
        val s = signed(t, cache, UpdateFastFlags(index304 = true))

        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals(2, t.bodyHits.get())
        assertTrue("首次请求不带 If-None-Match", t.requests.all { it.second == null })

        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals(
            "双 304 命中：不应再下发任何响应体",
            2,
            t.bodyHits.get(),
        )
        val conditional = t.requests.takeLast(2)
        assertTrue("第二次请求必须携带 ETag", conditional.all { it.second != null })
        assertEquals(2, cache.size())
    }

    @Test
    fun `index304 off never reads or writes cache even when configured`() {
        val t = ConditionalFakeTransport(
            mapOf(versionUrl to "hello", "$versionUrl.minisig" to helloSig),
        )
        val cache = ManifestCache(tmp.newFolder("manifest-cache"))
        val s = signed(t, cache, UpdateFastFlags.OFF)
        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals("开关关闭：每次都全量拉取", 4, t.bodyHits.get())
        assertEquals("开关关闭：不写缓存", 0, cache.size())
        assertTrue(t.requests.all { it.second == null })
    }

    @Test
    fun `single 304 verifies the coherent pair without refetching the unchanged side`() {
        val t = ConditionalFakeTransport(
            mapOf(versionUrl to "hello", "$versionUrl.minisig" to helloSig),
        )
        val cache = ManifestCache(tmp.newFolder("manifest-cache"))
        val s = signed(t, cache, UpdateFastFlags(index304 = true))
        assertEquals("hello", s.getSigned(versionUrl))
        val hitsBefore = t.bodyHits.get()

        // 服务端签名文件换了字节（ETag 变化）而清单未变：清单 304 × 签名 200。
        // 缓存清单（服务端确认仍是最新）× 新签名构成同一时刻的连贯字节对 —— 直接
        // 验签通过，只重新下发签名一份，不整对重拉。
        t.etags["$versionUrl.minisig"] = "\"etag-rotated\""
        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals("只重新下发签名一份", hitsBefore + 1, t.bodyHits.get())
        assertEquals(2, cache.size())
    }

    @Test
    fun `origin answering 304 to an unconditional request is treated as source failure`() {
        val t = ConditionalFakeTransport(
            mapOf(versionUrl to "hello", "$versionUrl.minisig" to helloSig),
        )
        val cacheDir = tmp.newFolder("manifest-cache-skew")
        val cache = ManifestCache(cacheDir)
        val s = signed(t, cache, UpdateFastFlags(index304 = true))
        assertEquals("hello", s.getSigned(versionUrl))

        // 缓存清单被篡改（复用验签不过 → 本源无条件重拉），而源对无条件请求
        // 仍回 304（行为异常）—— 必须按源失败 fail-closed，绝不返回任何未验签字节。
        cacheDir.listFiles { f -> f.name.endsWith(".bin") }!!.first { f ->
            String(f.readBytes()) == "hello"
        }.writeBytes("hellX".toByteArray())
        t.forceNotModified += setOf(versionUrl, "$versionUrl.minisig")
        try {
            s.getSigned(versionUrl)
            fail("源行为异常（无条件请求回 304）必须按源失败 fail-closed")
        } catch (e: SignatureVerificationException) {
            assertTrue(e.message!!.contains("协商缓存错配"))
        }
    }

    @Test
    fun `tampered cache bytes are rejected and refetched unconditionally`() {
        val t = ConditionalFakeTransport(
            mapOf(versionUrl to "hello", "$versionUrl.minisig" to helloSig),
        )
        val cacheDir = tmp.newFolder("manifest-cache")
        val cache = ManifestCache(cacheDir)
        val s = signed(t, cache, UpdateFastFlags(index304 = true))
        assertEquals("hello", s.getSigned(versionUrl))
        assertEquals(2, t.bodyHits.get())

        // 本地缓存清单被改 1 字节（仍带原 ETag → 服务端照常回 304）
        cacheDir.listFiles { f -> f.name.endsWith(".bin") }!!.first { f ->
            String(f.readBytes()) == "hello"
        }.writeBytes("hellX".toByteArray())

        val hitsBefore = t.bodyHits.get()
        assertEquals("缓存不可信时必须无条件重拉并重新验签", "hello", s.getSigned(versionUrl))
        assertEquals("重拉会重新下发响应体", hitsBefore + 2, t.bodyHits.get())
        val tail = t.requests.takeLast(2)
        assertTrue(
            "作废缓存后的重拉不得再带 If-None-Match",
            tail.all { it.second == null },
        )
    }
}
