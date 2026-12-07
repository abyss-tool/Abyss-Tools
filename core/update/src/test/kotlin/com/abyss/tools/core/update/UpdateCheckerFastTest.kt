package com.abyss.tools.core.update

import com.abyss.tools.core.common.SemVer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * N-UPD-004 · UpdateChecker 快速链单测（AC-003 / AC-009）：
 *  - 聚合直达优先（跨 3 版只吃 1 跳，FR-012）；
 *  - delta 关闭 = 旧链（直达 + BFS 第一跳，FR-016）；
 *  - 缺 baseSha256/targetSha256 的聚合条目跳过（§5.8）；
 *  - 旧清单（无新字段）解析零破坏（FR-003 双向兼容）。
 */
class UpdateCheckerFastTest {

    private val versionUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/version.json"
    private val patchesUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Tools-Release/main/patches.json"

    /** 聚合窗口清单：v0.1.0 → v0.3.0 直达（无逐跳链可走的场景）。 */
    private val aggregatesOnly = """
        {
          "schema": "abyss-patches-v1",
          "latestTag": "v0.3.0",
          "patches": [],
          "aggregates": [
            {"fromTag": "v0.1.0", "toTag": "v0.3.0", "url": "https://example.com/agg.vcdiff",
             "sizeBytes": 100, "sha256": "${"ab".repeat(32)}",
             "baseSha256": "${"cd".repeat(32)}", "targetSha256": "${"ef".repeat(32)}"}
          ]
        }
    """.trimIndent()

    private fun chainManifest(): String {
        // 旧清单形态（无 aggregates / 无 baseSha256）—— 双向兼容夹具
        return """
            {
              "schema": "abyss-patches-v1",
              "latestTag": "v0.3.0",
              "patches": [
                {"fromTag": "v0.1.0", "toTag": "v0.2.0", "url": "https://example.com/hop1",
                 "sizeBytes": 100, "sha256": "${"01".repeat(32)}"},
                {"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://example.com/hop2",
                 "sizeBytes": 100, "sha256": "${"02".repeat(32)}"}
              ]
            }
        """.trimIndent()
    }

    private fun versionManifest(patchJson: String? = null): String = """
        {
          "schema": "abyss-version-v1",
          "versionName": "0.3.0",
          "versionCode": 3,
          "tag": "v0.3.0",
          "download": {"url": "https://example.com/apk", "sizeBytes": 1000, "sha256": "${"aa".repeat(32)}"},
          ${if (patchJson != null) "\"patch\": $patchJson," else "\"patch\": null,"}
          "commitSha": null
        }
    """.trimIndent()

    private fun transportOf(version: String, patches: String): HttpTransport = object : HttpTransport {
        override fun get(url: String): String =
            if (url == versionUrl) version else patches
        override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
            dest.writeBytes(ByteArray(10))
        }
    }

    @Test
    fun `聚合直达命中：跨 3 版 1 跳（AC-009）`() = runTest {
        val checker = UpdateChecker(
            transport = transportOf(versionManifest(), aggregatesOnly),
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            fastFlags = { UpdateFastFlags(delta = true) },
        )
        val result = checker.check(SemVer.parse("0.1.0")!!) as UpdateCheckResult.Available
        // 聚合直达：单次下载/合成/安装（不再吃 BFS 第一跳两连跳）
        assertEquals("v0.3.0", result.patch?.toTag)
        assertEquals("https://example.com/agg.vcdiff", result.patch?.url)
        assertTrue(result.patchApplicable)
    }

    @Test
    fun `delta 关闭 → 旧链行为（聚合不可见，BFS 首跳，FR-016）`() = runTest {
        val mixed = """
            {
              "schema": "abyss-patches-v1",
              "latestTag": "v0.3.0",
              "patches": [
                {"fromTag": "v0.1.0", "toTag": "v0.2.0", "url": "https://example.com/hop1",
                 "sizeBytes": 100, "sha256": "${"01".repeat(32)}"},
                {"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://example.com/hop2",
                 "sizeBytes": 100, "sha256": "${"02".repeat(32)}"}
              ],
              "aggregates": [
                {"fromTag": "v0.1.0", "toTag": "v0.3.0", "url": "https://example.com/agg.vcdiff",
                 "sizeBytes": 100, "sha256": "${"ab".repeat(32)}",
                 "baseSha256": "${"cd".repeat(32)}", "targetSha256": "${"ef".repeat(32)}"}
              ]
            }
        """.trimIndent()
        val checker = UpdateChecker(
            transport = transportOf(versionManifest(), mixed),
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            fastFlags = { UpdateFastFlags.LEGACY },
        )
        val result = checker.check(SemVer.parse("0.1.0")!!) as UpdateCheckResult.Available
        // 旧链：BFS 第一跳（v0.1.0 → v0.2.0），聚合不参与
        assertEquals("v0.2.0", result.patch?.toTag)
        assertEquals("https://example.com/hop1", result.patch?.url)
    }

    @Test
    fun `直达 patch 优先于聚合（决策优先级 ①）`() = runTest {
        val direct = """
            {"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://example.com/direct.vcdiff",
             "sizeBytes": 50, "sha256": "${"99".repeat(32)}",
             "baseSha256": "${"cd".repeat(32)}", "targetSha256": "${"ef".repeat(32)}"}
        """.trimIndent()
        val aggForAll = """
            {
              "schema": "abyss-patches-v1",
              "latestTag": "v0.3.0",
              "patches": [],
              "aggregates": [
                {"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://example.com/agg.vcdiff",
                 "sizeBytes": 100, "sha256": "${"ab".repeat(32)}",
                 "baseSha256": "${"cd".repeat(32)}", "targetSha256": "${"ef".repeat(32)}"}
              ]
            }
        """.trimIndent()
        val checker = UpdateChecker(
            transport = transportOf(versionManifest(direct), aggForAll),
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            fastFlags = { UpdateFastFlags(delta = true, batch = true) },
        )
        val result = checker.check(SemVer.parse("0.2.0")!!) as UpdateCheckResult.Available
        assertEquals("https://example.com/direct.vcdiff", result.patch?.url)
    }

    @Test
    fun `缺 baseSha256 的聚合条目跳过（失败语义）`() = runTest {
        val noBase = """
            {
              "schema": "abyss-patches-v1",
              "latestTag": "v0.3.0",
              "patches": [],
              "aggregates": [
                {"fromTag": "v0.1.0", "toTag": "v0.3.0", "url": "https://example.com/agg.vcdiff",
                 "sizeBytes": 100, "sha256": "${"ab".repeat(32)}"}
              ]
            }
        """.trimIndent()
        val checker = UpdateChecker(
            transport = transportOf(versionManifest(), noBase),
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            fastFlags = { UpdateFastFlags(delta = true) },
        )
        val result = checker.check(SemVer.parse("0.1.0")!!) as UpdateCheckResult.Available
        // 摘要缺失 → 跳过聚合 → 无链可走 → 整包（绝不盲合成）
        assertNull(result.patch)
        assertTrue(!result.patchApplicable)
    }

    @Test
    fun `旧清单（无 aggregates 无 baseSha256）零破坏（AC-003）`() = runTest {
        // 旧通道形态：version.json.patch 直达 + 旧 patches.json —— 新客户端解析成功
        val legacyDirect = """
            {"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://example.com/legacy.vcdiff",
             "sizeBytes": 50, "sha256": "${"77".repeat(32)}"}
        """.trimIndent()
        val checker = UpdateChecker(
            transport = transportOf(versionManifest(legacyDirect), chainManifest()),
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            fastFlags = { UpdateFastFlags(batch = true, delta = true) },
        )
        // v0.2.0 → 直达命中；v0.1.0 → BFS 首跳（旧链语义完整保留）
        val fromLatest = checker.check(SemVer.parse("0.2.0")!!) as UpdateCheckResult.Available
        assertEquals("https://example.com/legacy.vcdiff", fromLatest.patch?.url)
        val fromOlder = checker.check(SemVer.parse("0.1.0")!!) as UpdateCheckResult.Available
        assertEquals("v0.2.0", fromOlder.patch?.toTag)
    }

    /** 签名向量（与 SignedHttpTransportTest 同源：meng4117222 首签钥对 "hello"）。 */
    private val helloSig = """
        untrusted comment: signature from abyss release key
        RWRx16ORC4gsd6h6gvEIcMQMu/CJekA15W+OF7wGUHZWYYk/vZZzECHKrw/tfdjVNHZqAJxSr6q6dFBpORzv4UOhpxyv9FiE2gw=
        trusted comment: file:hello.txt
        RWRx16ORC4gsdxu9hpnZrmRmmDjZVnRwJDmq4/QomzQgg+VFHeAOggc5vuNGJnm04F14eoLqRBOp3LGeT/zYW+STbpR/R6Kl8gg=
    """.trimIndent()

    @Test
    fun `batch 开启时事件出口收到 MANIFEST_BATCH_FETCHED（FR-006）`() = runTest {
        // 批量路径需要验签通道；内容用签名向量原文 "hello"（验签必过），
        // 解析失败 → Failed（fail-closed），但批量并发事件已在解析前发出。
        val events = mutableListOf<UpdateEvent>()
        val t = object : HttpTransport {
            override fun get(url: String): String = "hello"
            override fun getBytes(url: String): ByteArray =
                if (url.endsWith(".minisig")) helloSig.toByteArray() else "hello".toByteArray()
            override fun download(url: String, dest: File, onProgress: (Long, Long) -> Unit) {
                throw IOException("unused")
            }
        }
        val checker = UpdateChecker(
            transport = t,
            versionJsonUrl = versionUrl,
            patchesJsonUrl = patchesUrl,
            signedTransport = SignedHttpTransport(t, "manifest"),
            fastFlags = { UpdateFastFlags(batch = true) },
            onEvent = { events += it },
        )
        checker.check(SemVer.parse("0.1.0")!!)
        assertTrue(
            events.any { it.phase == UpdateEvent.Phase.MANIFEST_BATCH_FETCHED },
        )
    }

    @Test
    fun `本地仿真：跨 3 版升级无聚合时 BFS 结果正确（AC-009 后半）`() = runTest {
        val tmp = Files.createTempDirectory("fast-checker").toFile()
        try {
            val checker = UpdateChecker(
                transport = transportOf(versionManifest(), chainManifest()),
                versionJsonUrl = versionUrl,
                patchesJsonUrl = patchesUrl,
                fastFlags = { UpdateFastFlags(delta = true) },
            )
            // v0.2.0 出发：链 v0.2.0 → v0.3.0 一跳即达
            val result = checker.check(SemVer.parse("0.2.0")!!) as UpdateCheckResult.Available
            assertEquals("v0.3.0", result.patch?.toTag)
        } finally {
            tmp.deleteRecursively()
        }
    }
}
