package com.abyss.tools.core.update

import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.common.UpdateMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * N-UPD-006 · 热索引滚动窗口的客户端语义（纯 JVM，fake transport，无签名）。
 *
 * 发布侧只保留最近 8 个目标版本的腿（tools/publish_release.apply_index_window），
 * 客户端对窗口外基座必须：诚实回退整包 + 说清「为什么没有补丁」，绝不猜链。
 */
class UpdateCheckerWindowTest {

    private val versionUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/version.json"
    private val patchesUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/patches.json"
    private val sha = "c".repeat(64)

    private fun leg(from: String, to: String, size: Long = 9_000_000L) = """
        {"fromTag":"$from","toTag":"$to","url":"https://github.com/x/y/releases/download/$to/abyss-$from-to-$to.vcdiff",
         "sizeBytes":$size,"sha256":"${"d".repeat(64)}","baseSha256":"${"b".repeat(64)}","targetSha256":"$sha"}
    """.trimIndent()

    private val windowedIndex = """
        {"schema":"abyss-patches-v1","latestTag":"v0.12.139",
         "patches":[${(131..138).reversed().joinToString(",") { leg("v0.12.$it", "v0.12.139") }}]}
    """.trimIndent()

    private val version = """
        {"schema":"abyss-version-v1","versionName":"0.12.139","versionCode":308,"tag":"v0.12.139",
         "download":{"url":"https://github.com/x/y/releases/download/v0.12.139/a.apk","sizeBytes":26102006,"sha256":"$sha"}}
    """.trimIndent()

    /**
     * 无镜像语义的 fake transport：按 URL 返回原文并记录请求次数。
     *
     * [hits] 必须是并发容器：批量模式（`UpdateFastFlags(batch = true)`）下
     * [SignedHttpTransport.getSignedBatch] 在多个 IO 线程上并发调用 [get]，
     * 普通 `ArrayList` 的并发 add 会丢更新，令下方 `assertEquals(4, hits.size)` 偶发误报。
     */
    private class RecordingTransport(private val bodies: Map<String, String>) : HttpTransport {
        val hits: MutableList<String> = CopyOnWriteArrayList()
        override fun get(url: String): String {
            hits += url
            return bodies[url] ?: throw IOException("404 not found: $url")
        }

        override fun download(
            url: String,
            dest: File,
            onProgress: (readBytes: Long, totalBytes: Long) -> Unit,
        ) {
            throw IOException("fake transport: download not used in checker tests")
        }
    }

    private fun checker(index: String) = UpdateChecker(
        transport = RecordingTransport(mapOf(versionUrl to version, patchesUrl to index)),
        versionJsonUrl = versionUrl,
        patchesJsonUrl = patchesUrl,
    )

    @Test
    fun `base inside the window resolves a single-hop chain and carries no note`() {
        val result = runBlocking { checker(windowedIndex).check(SemVer.parse("0.12.138")!!, "v0.12.138") }
                as UpdateCheckResult.Available
        assertEquals(1, result.patchChain.size)
        assertEquals("v0.12.139", result.patchChain.single().toTag)
        assertNull(result.chainNote)
    }

    @Test
    fun `oldest window base still reaches latest in one hop`() {
        val result = runBlocking { checker(windowedIndex).check(SemVer.parse("0.12.131")!!, "v0.12.131") }
                as UpdateCheckResult.Available
        assertEquals(listOf("v0.12.131" to "v0.12.139"), result.patchChain.map { it.fromTag to it.toTag })
    }

    @Test
    fun `base outside the window falls back to full apk with an honest out-of-window note`() {
        val result = runBlocking { checker(windowedIndex).check(SemVer.parse("0.12.125")!!, "v0.12.125") }
                as UpdateCheckResult.Available
        assertTrue(result.patchChain.isEmpty())
        assertNull(result.patch)
        assertEquals(UpdateChecker.CHAIN_NOTE_OUT_OF_WINDOW, result.chainNote)

        // PATCH 档：人话原因先说「版本跨度过大」，而不是笼统的「通道暂无补丁」
        val plan = UpdateModeResolver.resolve(UpdateMode.PATCH, result, baseApkAvailable = true)
        assertTrue(plan.isUnavailable)
        assertEquals(UpdateChecker.CHAIN_NOTE_OUT_OF_WINDOW, plan.reason)
    }

    @Test
    fun `base with edges that cannot reach latest is reported as unreachable not out-of-window`() {
        // v0.12.131 有出边（→ v0.12.132），但 v0.12.132 之后没有任何腿到 latest
        val broken = """
            {"schema":"abyss-patches-v1","latestTag":"v0.12.139",
             "patches":[${leg("v0.12.131", "v0.12.132")}]}
        """.trimIndent()
        val result = runBlocking { checker(broken).check(SemVer.parse("0.12.131")!!, "v0.12.131") }
                as UpdateCheckResult.Available
        assertTrue(result.patchChain.isEmpty())
        assertEquals(UpdateChecker.CHAIN_NOTE_UNREACHABLE, result.chainNote)
    }

    @Test
    fun `no patches index configured means no note`() {
        val transport = RecordingTransport(mapOf(versionUrl to version))
        val result = runBlocking {
            UpdateChecker(transport, versionUrl).check(SemVer.parse("0.12.138")!!, "v0.12.138")
        } as UpdateCheckResult.Available
        assertTrue(result.patchChain.isEmpty())
        assertNull(result.chainNote)
        // 未配置 patches.json 读取点时不得凭空请求索引
        assertEquals(listOf(versionUrl), transport.hits)
    }

    @Test
    fun `bfs visit cap aligns with the publish-side index window`() {
        // 与 tools/validate_patch_channel.py 的 MAX_CHAIN_NODES 镜像（32）：
        // 窗口 = 最近 8 个目标版本 × 每版 ≤ 8 条腿，节点数远小于上限。
        assertEquals(32, UpdateChecker.MAX_CHAIN_NODES)
        assertTrue(UpdateChecker.MAX_CHAIN_NODES >= 8 * 2)
    }

    @Test
    fun `batch flag fetches version and patches in one batch and fails closed on bad json`() = runBlocking {
        // 批量验签只能拿到同一份已签名原文（"hello"，首签钥固定向量）—— 解析必然失败，
        // 但请求面可证：开关开启时 version.json 与 patches.json 同批拉取（4 次请求），
        // 关闭时先拉 version.json 即解析失败（2 次请求），不会再去拉 patches.json。
        val helloSig = """
            untrusted comment: signature from abyss release key
            RWRx16ORC4gsd6h6gvEIcMQMu/CJekA15W+OF7wGUHZWYYk/vZZzECHKrw/tfdjVNHZqAJxSr6q6dFBpORzv4UOhpxyv9FiE2gw=
            trusted comment: file:hello.txt
            RWRx16ORC4gsdxu9hpnZrmRmmDjZVnRwJDmq4/QomzQgg+VFHeAOggc5vuNGJnm04F14eoLqRBOp3LGeT/zYW+STbpR/R6Kl8gg=
        """.trimIndent()

        fun transport() = RecordingTransport(
            mapOf(
                versionUrl to "hello", "$versionUrl.minisig" to helloSig,
                patchesUrl to "hello", "$patchesUrl.minisig" to helloSig,
            ),
        )

        val on = transport()
        val batched = UpdateChecker(SignedHttpTransport(on, "version.json"), versionUrl, patchesUrl) {
            UpdateFastFlags(batch = true)
        }.check(SemVer.parse("0.12.138")!!, "v0.12.138")
        assertTrue(batched is UpdateCheckResult.Failed)
        assertEquals(4, on.hits.size)

        val off = transport()
        val sequential = UpdateChecker(SignedHttpTransport(off, "version.json"), versionUrl, patchesUrl).check(
            SemVer.parse("0.12.138")!!, "v0.12.138",
        )
        assertTrue(sequential is UpdateCheckResult.Failed)
        assertEquals(2, off.hits.size)
    }
}
