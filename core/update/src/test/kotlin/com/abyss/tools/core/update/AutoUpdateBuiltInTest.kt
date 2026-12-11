package com.abyss.tools.core.update

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

/**
 * N-UPD-004 v2（v0.12.17）· 更新加速内置化单测：
 *  - AUTO 哨兵五链常开（装配侧唯一注入值）；
 *  - 批量清单拉取传输层失败 → 自动回退逐份验签拉取（验签纪律不降级）；
 *  - 批量路径验签失败 → 回退路径复现失败，fail-closed 不被兜底掩盖；
 *  - 补丁下载缓存命中秒回（预热补丁 → 安装管线零重付流量）；
 *  - 条件式分片自动检测：≥ 8 MiB 自动进探测（方案事件落诊断），
 *    小资产不进分片路径（体积门槛诚实生效）；
 *  - prefetchBest 方案自动检测：补丁链优先 / 无链整包 / 门槛不满足零动作。
 */
private val versionUrl =
    "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/version.json"
private val patchesUrl =
    "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/patches.json"

/** 签名向量（与 SignedHttpTransportTest 同源：meng4117222 首签钥对 "hello"）。 */
private val helloSig = """
    untrusted comment: signature from abyss release key
    RWRx16ORC4gsd6h6gvEIcMQMu/CJekA15W+OF7wGUHZWYYk/vZZzECHKrw/tfdjVNHZqAJxSr6q6dFBpORzv4UOhpxyv9FiE2gw=
    trusted comment: file:hello.txt
    RWRx16ORC4gsdxu9hpnZrmRmmDjZVnRwJDmq4/QomzQgg+VFHeAOggc5vuNGJnm04F14eoLqRBOp3LGeT/zYW+STbpR/R6Kl8gg=
""".trimIndent()

class AutoUpdateBuiltInTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sha256Of(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    // ── AUTO 哨兵 ────────────────────────────────────────────────────

    @Test
    fun `AUTO 五链常开（装配侧唯一注入值）`() {
        val auto = UpdateFastFlags.AUTO
        assertTrue(auto.batch)
        assertTrue(auto.race)
        assertTrue(auto.chunk)
        assertTrue(auto.delta)
        assertTrue(auto.prefetch)
        // LEGACY 锚点仍在（旧链测试依赖，两个发布版本后按 ADR 纪律删除）
        assertFalse(UpdateFastFlags.LEGACY.batch)
        assertFalse(UpdateFastFlags.LEGACY.race)
        assertFalse(UpdateFastFlags.LEGACY.chunk)
        assertFalse(UpdateFastFlags.LEGACY.delta)
        assertFalse(UpdateFastFlags.LEGACY.prefetch)
    }

    // ── 批量清单拉取：传输失败自动回退 ───────────────────────────────
    // （URL 与签名向量见文件级 companion-free 常量区 —— 嵌套类直接访问。）

    /** 计数传输：patches.json 网络层失败（模拟批量并发时的瞬时故障）。 */
    private class BurstFailTransport : HttpTransport {
        var versionFetches = 0
        var versionSigFetches = 0
        override fun getBytes(url: String): ByteArray = when {
            url == patchesUrl -> throw IOException("burst reset（模拟批量并发瞬时故障）")
            url.endsWith(".minisig") -> { versionSigFetches++; helloSig.toByteArray() }
            url == versionUrl -> { versionFetches++; "hello".toByteArray() }
            else -> throw IOException("unknown url: $url")
        }
        override fun get(url: String): String = String(getBytes(url), Charsets.UTF_8)
        override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
            throw IOException("unused")
        }
    }

    @Test
    fun `批量拉取传输失败 - 自动回退逐份验签拉取`() = runTest {
        val events = mutableListOf<UpdateEvent>()
        val t = BurstFailTransport()
        val checker = UpdateChecker(
            transport = t,
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            signedTransport = SignedHttpTransport(t, "version.json"),
            fastFlags = { UpdateFastFlags.AUTO },
            onEvent = { events += it },
        )
        val result = checker.check(com.abyss.tools.core.common.SemVer.parse("0.1.0")!!)
        // "hello" 不是合法 version.json → Failed（fail-closed），但关键在于
        // 回退路径确实执行：事件流里留下了回退原因，且 version.json 至少
        // 被逐份回退拉取过一次。批量阶段是否已拉到 version.json 不做断言
        //（getSignedBatch 内 async 竞态：任一清单失败即取消兄弟协程，
        // 版本清单可能尚未发出 GET —— 计数在 1~2 之间浮动，属正常语义）。
        assertTrue(result is UpdateCheckResult.Failed)
        assertTrue("逐份回退必须实际拉取过 version.json", t.versionFetches >= 1)
        val fallback = events.firstOrNull { it.extra.containsKey("fallbackReason") }
        assertNotNull("必须留下批量回退事件（可观测）", fallback)
        assertTrue(fallback!!.extra.getValue("fallbackReason").contains("批量拉取失败"))
    }

    @Test
    fun `批量路径验签失败 - 回退路径复现失败，绝不放松验签`() = runTest {
        // version.json 的 .minisig 返回坏签名 → 批量路径验签失败；回退路径
        // 逐份重拉必须复现同样的失败（fail-closed，不存在「批量失败放松
        // 验签」的窗口）。
        val t = object : HttpTransport {
            var versionFetches = 0
            override fun getBytes(url: String): ByteArray = when {
                url.endsWith(".minisig") -> "not-a-valid-minisign-signature".toByteArray()
                url == versionUrl -> { versionFetches++; "hello".toByteArray() }
                else -> "hello".toByteArray()
            }
            override fun get(url: String): String = String(getBytes(url), Charsets.UTF_8)
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                throw IOException("unused")
            }
        }
        val checker = UpdateChecker(
            transport = t,
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            signedTransport = SignedHttpTransport(t, "version.json"),
            fastFlags = { UpdateFastFlags.AUTO },
        )
        val result = checker.check(com.abyss.tools.core.common.SemVer.parse("0.1.0")!!)
        // 坏签名必须 fail-closed，且失败必须来自验签门禁（不是被兑底
        // 掩盖的其它异常）；逐份回退是否重拉过 version.json 不做严格计数
        //（批量 async 取消竞态，见上一用例说明 —— 回退路径语义已由该
        // 用例的 fallbackReason 事件证明）。
        assertTrue("坏签名必须 fail-closed", result is UpdateCheckResult.Failed)
        assertTrue(
            "失败必须来自验签门禁（SignatureVerificationException），实测：${(result as UpdateCheckResult.Failed).error}",
            (result as UpdateCheckResult.Failed).error is
                com.abyss.tools.core.common.security.SignatureVerificationException,
        )
    }

    // ── 补丁下载缓存命中（预热 → 安装零重付）─────────────────────────

    @Test
    fun `补丁缓存命中秒回 - 第二次下载零流量`() = runTest {
        val payload = "vcdiff-patch-payload".toByteArray()
        val sha = sha256Of(payload)
        val transport = object : HttpTransport {
            var downloads = 0
            override fun get(url: String): String = throw IOException("unused")
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                downloads++
                dest.writeBytes(payload)
            }
        }
        val m = UpdateManager(
            transport = transport,
            versionJsonUrl = "https://example.com/version.json",
            cacheDir = tmp.root.resolve("cache"),
            fastFlags = { UpdateFastFlags.AUTO },
        )
        val patch = PatchInfo(
            url = "https://example.com/abyss-v0.1.0-to-v0.2.0.vcdiff",
            fromTag = "v0.1.0", toTag = "v0.2.0",
            sizeBytes = payload.size.toLong(), sha256 = sha,
        )
        val first = m.downloadPatch(patch).getOrThrow()
        assertEquals(1, transport.downloads)
        val second = m.downloadPatch(patch).getOrThrow()
        assertEquals("缓存命中不得重付流量", 1, transport.downloads)
        assertEquals(first.canonicalPath, second.canonicalPath)
        // 坏缓存自愈：摘要不符 → 重新下载
        first.writeBytes("corrupted".toByteArray())
        m.downloadPatch(patch).getOrThrow()
        assertEquals("坏缓存必须重新下载", 2, transport.downloads)
    }

    // ── 条件式分片自动检测 ───────────────────────────────────────────

    private class AutoChunkTransport(private val payload: ByteArray) : HttpTransport {
        var wholeDownloads = 0
        var rangeDownloads = 0
        override fun get(url: String): String = throw IOException("unused")
        override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
            wholeDownloads++
            dest.writeBytes(payload)
        }
        override fun downloadRange(url: String, startByte: Long, endByte: Long, dest: File) {
            rangeDownloads++
            // 探测片确定性失败（无 206 语义）→ 自动裁决退单连接。快分支
            //（实测吞吐 ≥ 阈值 → 单连接）由 ChunkedDownloaderTest 阈值 0
            // 用例覆盖 —— 此处不依赖壁钟计时，杜绝容器 I/O 抖动导致的
            // 假阴性（实测吞吐偶发低于阈值 → 误走分片合并 → 摘要不符）。
            throw IOException("no Range support（探测片确定性失败）")
        }
    }

    @Test
    fun `大资产自动进分片探测 - 方案事件落诊断（自动裁决单连接）`() = runTest {
        val payload = "apk-payload".toByteArray()
        val sha = sha256Of(payload)
        val t = AutoChunkTransport(payload)
        val events = mutableListOf<UpdateEvent>()
        val m = UpdateManager(
            transport = t,
            versionJsonUrl = "https://example.com/version.json",
            cacheDir = tmp.root.resolve("cache"),
            fastFlags = { UpdateFastFlags.AUTO },
            onEvent = { events += it },
        )
        // ≥ 8 MiB 且清单未声明 chunkSize —— v2 内置：仍进 ChunkedDownloader
        // 探测（入口不再要求清单声明分片）；探测片无 Range 支持自动退单连接。
        val info = DownloadInfo(
            url = "https://example.com/abyss-0.12.17.apk",
            sizeBytes = 9L * 1024 * 1024,
            sha256 = sha,
        )
        val file = m.downloadVerifiedApk(info).getOrThrow()
        assertTrue(file.exists())
        assertTrue("探测片必须发出（自动检测依据实测而非猜测）", t.rangeDownloads >= 1)
        assertEquals("探测失败自动退单连接（兜底纪律）", 1, t.wholeDownloads)
        val scheme = events.firstOrNull { it.extra.containsKey("autoScheme") }
        assertNotNull("自动选型结果必须落事件（可观测）", scheme)
        assertTrue(
            "探测失败应自动裁决单连接，实测：${scheme!!.extra.getValue("autoScheme")}",
            scheme.extra.getValue("autoScheme").startsWith("single"),
        )
    }

    @Test
    fun `小资产不进分片路径 - 体积门槛诚实生效`() = runTest {
        val payload = "tiny".toByteArray()
        val t = AutoChunkTransport(payload)
        val events = mutableListOf<UpdateEvent>()
        val m = UpdateManager(
            transport = t,
            versionJsonUrl = "https://example.com/version.json",
            cacheDir = tmp.root.resolve("cache"),
            fastFlags = { UpdateFastFlags.AUTO },
            onEvent = { events += it },
        )
        val info = DownloadInfo(
            url = "https://example.com/abyss-small.apk",
            sizeBytes = payload.size.toLong(),
            sha256 = sha256Of(payload),
        )
        m.downloadVerifiedApk(info).getOrThrow()
        assertEquals("小资产不应发探测片（< 8 MiB 门槛）", 0, t.rangeDownloads)
        assertTrue("小资产不应产生分片选型事件", events.none { it.extra.containsKey("autoScheme") })
        assertEquals("单连接直下一次", 1, t.wholeDownloads)
    }

    // ── prefetchBest 方案自动检测 ────────────────────────────────────

    @Test
    fun `预热方案自动检测 - 补丁链优先，无链才整包，门槛不满足零动作`() = runTest {
        val apkPayload = "whole-apk-payload".toByteArray()
        val hopPayload = "hop-patch-payload".toByteArray()
        val apkUrl = "https://example.com/abyss.apk"
        val hop1Url = "https://example.com/hop1.vcdiff"
        val hop2Url = "https://example.com/hop2.vcdiff"
        val transport = object : HttpTransport {
            val downloads = mutableMapOf<String, Int>()
            override fun get(url: String): String = throw IOException("unused")
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                downloads[url] = (downloads[url] ?: 0) + 1
                dest.writeBytes(
                    when (url) {
                        hop1Url, hop2Url -> hopPayload
                        else -> apkPayload
                    },
                )
            }
        }
        val m = UpdateManager(
            transport = transport,
            versionJsonUrl = "https://example.com/version.json",
            cacheDir = tmp.root.resolve("cache"),
            fastFlags = { UpdateFastFlags.AUTO },
        )
        val hops = listOf(
            PatchInfo(
                url = hop1Url, fromTag = "v0.1.0", toTag = "v0.2.0",
                sizeBytes = hopPayload.size.toLong(), sha256 = sha256Of(hopPayload),
            ),
            PatchInfo(
                url = hop2Url, fromTag = "v0.2.0", toTag = "v0.3.0",
                sizeBytes = hopPayload.size.toLong(), sha256 = sha256Of(hopPayload),
            ),
        )
        val wholeInfo = DownloadInfo(apkUrl, apkPayload.size.toLong(), sha256Of(apkPayload))
        val original = PrefetchScheduler.currentConditions
        try {
            // ① 门槛满足 + 补丁链可用 → 只预热补丁（下载量最小方案优先）
            PrefetchScheduler.currentConditions = {
                PrefetchScheduler.Conditions(enabled = true, wifi = true, batteryPct = 90, lowPower = false)
            }
            PrefetchScheduler.prefetchBest(m, wholeInfo, hops)
            assertEquals("两跳补丁各下载一次", 2, transport.downloads.values.sum())
            assertEquals(1, transport.downloads[hop1Url])
            assertEquals(1, transport.downloads[hop2Url])
            assertFalse("补丁链可用时不得预热整包（下载量最小优先）", transport.downloads.containsKey(apkUrl))

            // ② 门槛满足 + 无补丁链 → 预热整包
            PrefetchScheduler.prefetchBest(m, wholeInfo, emptyList())
            assertEquals("整包预热恰好一次", 1, transport.downloads[apkUrl])

            // ③ 门槛不满足（非 WiFi）→ 零后台动作
            PrefetchScheduler.currentConditions = {
                PrefetchScheduler.Conditions(enabled = true, wifi = false, batteryPct = 90, lowPower = false)
            }
            val before = transport.downloads.values.sum()
            PrefetchScheduler.prefetchBest(m, wholeInfo, hops)
            assertEquals("非 WiFi 零后台动作", before, transport.downloads.values.sum())
        } finally {
            PrefetchScheduler.currentConditions = original
        }
    }
}
