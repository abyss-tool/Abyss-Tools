package com.abyss.tools.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UPD-004 · 契约新可选字段解析单测（FR-003 双向兼容）：
 *  - 新字段（chunkSize/chunkSha256s/baseSha256/targetSha256/compression/
 *    aggregates）全部可选：新清单解析成功；
 *  - 旧清单（无新字段，channel 夹具）解析零破坏；
 *  - ignoreUnknownKeys 前向兼容锚点不变。
 */
class UpdateModelsFastFieldsTest {

    private fun parseVersion(raw: String): VersionManifest = UpdateParsers.parseVersionManifest(raw)

    @Test
    fun `新字段全部解析（DownloadInfo chunk + PatchInfo 压缩工艺）`() {
        val raw = """
            {
              "schema": "abyss-version-v1",
              "versionName": "0.3.0",
              "versionCode": 3,
              "tag": "v0.3.0",
              "download": {
                "url": "https://example.com/apk",
                "sizeBytes": 14380000,
                "sha256": "${"aa".repeat(32)}",
                "chunkSize": 2097152,
                "chunkSha256s": ["${"01".repeat(32)}", "${"02".repeat(32)}"]
              },
              "patch": {
                "fromTag": "v0.2.0",
                "toTag": "v0.3.0",
                "url": "https://example.com/patch.vcdiff",
                "sizeBytes": 1800000,
                "sha256": "${"bb".repeat(32)}",
                "baseSha256": "${"cc".repeat(32)}",
                "targetSha256": "${"aa".repeat(32)}",
                "compression": "xdelta3-lzma"
              }
            }
        """.trimIndent()
        val manifest = parseVersion(raw)
        assertEquals(2097152L, manifest.download?.chunkSize)
        assertEquals(2, manifest.download?.chunkSha256s?.size)
        assertEquals("xdelta3-lzma", manifest.patch?.compression)
        assertEquals("${"cc".repeat(32)}", manifest.patch?.baseSha256)
    }

    @Test
    fun `旧清单（无新字段）零破坏（AC-003 前半）`() {
        val raw = """
            {
              "schema": "abyss-version-v1",
              "versionName": "0.3.0",
              "versionCode": 3,
              "tag": "v0.3.0",
              "download": {"url": "https://example.com/apk", "sizeBytes": 1000, "sha256": "${"aa".repeat(32)}"},
              "patch": {"fromTag": "v0.2.0", "toTag": "v0.3.0",
                        "url": "https://example.com/p", "sizeBytes": 100, "sha256": "${"bb".repeat(32)}"}
            }
        """.trimIndent()
        val manifest = parseVersion(raw)
        assertEquals(null, manifest.download?.chunkSize)
        assertTrue(manifest.download?.chunkSha256s?.isEmpty() == true)
        assertEquals(null, manifest.patch?.compression)
    }

    @Test
    fun `aggregates 解析 + 旧补丁清单无 aggregates 零破坏`() {
        val withAgg = """
            {
              "schema": "abyss-patches-v1",
              "latestTag": "v0.3.0",
              "patches": [{"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://x/p", "sizeBytes": 1}],
              "aggregates": [{"fromTag": "v0.1.0", "toTag": "v0.3.0", "url": "https://x/agg",
                              "sizeBytes": 2, "sha256": "${"ab".repeat(32)}",
                              "baseSha256": "${"cd".repeat(32)}", "targetSha256": "${"ef".repeat(32)}"}]
            }
        """.trimIndent()
        val manifest = UpdateParsers.parsePatchesManifest(withAgg)
        assertEquals(1, manifest.aggregates.size)
        assertEquals("v0.1.0", manifest.aggregates.first().fromTag)
        assertEquals("${"ef".repeat(32)}", manifest.aggregates.first().targetSha256)

        val legacy = """
            {
              "schema": "abyss-patches-v1",
              "latestTag": "v0.3.0",
              "patches": [{"fromTag": "v0.2.0", "toTag": "v0.3.0", "url": "https://x/p", "sizeBytes": 1}]
            }
        """.trimIndent()
        assertTrue(UpdateParsers.parsePatchesManifest(legacy).aggregates.isEmpty())
    }

    @Test
    fun `通道夹具（DC-010 镜像）携带新字段并被正确解析`() {
        val raw = javaClass.classLoader!!
            .getResourceAsStream("channel/version-available-patch.json")!!
            .readBytes().decodeToString()
        val manifest = parseVersion(raw)
        assertEquals(2097152L, manifest.download?.chunkSize)
        assertTrue((manifest.download?.chunkSha256s?.size ?: 0) >= 2)
        assertEquals("xdelta3-lzma", manifest.patch?.compression)
        assertTrue(!manifest.patch?.baseSha256.isNullOrBlank())
    }
}
