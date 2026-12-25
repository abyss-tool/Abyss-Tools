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

    /** 条件 GET fake：按 URL 记录 If-None-Match，命中即回 304；统计并发峰值与响应体下发次数。 */
    private class ConditionalFakeTransport(private val bodies: Map<String, String>) : HttpTransport {
        val etags = mutableMapOf<String, String>()
        val requests = mutableListOf<Pair<String, String?>>()
        val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val bodyHits = AtomicInteger()
        val forceNotModified = mutableSetOf<String>()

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
                Thread.sleep(40) // 拉长请求窗口，使并发 / 串行在 maxActive 上可区分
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
