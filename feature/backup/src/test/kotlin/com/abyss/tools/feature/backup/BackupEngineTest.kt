package com.abyss.tools.feature.backup

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备份引擎纯 JVM 单测：ZipGuard 三道闸（条目名穿越 / 体量护栏 / 根白名单）、
 * manifest 纯编解码 roundtrip 与 anur/ 分区的恢复编排。
 *
 * 为什么不测引擎本体：BackupEngine 触 android.content.Context 与
 * org.json（Android 桩，单测调用即抛 "not mocked"）—— 按仓库纪律把
 * 可单测的判定逻辑全部抽在 ZipGuard / BackupManifestIo（零 Android
 * 依赖），不触 Android 的 [BackupEngine.restoreAnur] 也在这一层测；
 * 引擎侧对两者的接线（Android 侧集成）交由真机验证。
 *
 * 口径：全部 fail-closed —— 每条拒绝路径都必须给出人话错误（可断言），
 * 绝不静默放行。
 */
class BackupEngineTest {

    // ── ZipGuard 第一道闸：条目名（路径穿越 / 绝对路径 / 反斜杠）──────

    @Test
    fun `条目名拒绝路径穿越`() {
        assertNotNull(ZipGuard.entryNameError("../evil.json"))
        assertNotNull(ZipGuard.entryNameError("plugins/../../evil.json"))
        assertNotNull(ZipGuard.entryNameError("plugins/..\\evil.json"))
        // fail-closed 保守口径：文件名里出现 ".." 子串也拒绝（宁可误杀）
        assertNotNull(ZipGuard.entryNameError("plugins/my..file.json"))
    }

    @Test
    fun `条目名拒绝绝对路径与反斜杠形态`() {
        assertNotNull(ZipGuard.entryNameError("/abs/path.json"))
        assertNotNull(ZipGuard.entryNameError("\\server\\share\\evil.json"))
        assertNotNull(ZipGuard.entryNameError("plugins\\evil.json"))
    }

    @Test
    fun `条目名拒绝空名`() {
        assertNotNull(ZipGuard.entryNameError(""))
    }

    @Test
    fun `合法条目名放行`() {
        assertNull(ZipGuard.entryNameError("plugins/abyss-plugin-shell/plugin.json"))
        assertNull(ZipGuard.entryNameError("plugins/abyss-plugin-shell/dex/api.jar"))
        assertNull(ZipGuard.entryNameError("blueprints/night-schedule.json"))
        assertNull(ZipGuard.entryNameError("prefs/abyss_settings.xml"))
        assertNull(ZipGuard.entryNameError("manifest.json"))
    }

    // ── ZipGuard 第二道闸：zip 炸弹体量护栏 ──────────────────────────

    @Test
    fun `体量护栏在上限处放行越界即拒绝`() {
        assertNull(ZipGuard.totalBytesError(ZipGuard.MAX_TOTAL_UNCOMPRESSED_BYTES))
        assertNotNull(ZipGuard.totalBytesError(ZipGuard.MAX_TOTAL_UNCOMPRESSED_BYTES + 1))
        assertNotNull(ZipGuard.totalBytesError(Long.MAX_VALUE))
    }

    @Test
    fun `体量估算信声明尺寸头撒谎走压缩比启发`() {
        // 声明尺寸 > 0：优先信任真值
        assertEquals(1024L, ZipGuard.estimateEntryUncompressedBytes(1024, 100))
        assertEquals(1024L, ZipGuard.estimateEntryUncompressedBytes(1024, 40_000))
        // 声明缺失 / 撒谎（<=0）：compressed × 20 启发
        assertEquals(2000L, ZipGuard.estimateEntryUncompressedBytes(0, 100))
        assertEquals(2000L, ZipGuard.estimateEntryUncompressedBytes(-5, 100))
        assertEquals(0L, ZipGuard.estimateEntryUncompressedBytes(0, 0))
    }

    @Test
    fun `体量护栏拦截撒谎头的累计超限`() {
        // 单个条目声明 0 / 压缩 1 MB → 估 20 MB 不足为惧；
        // 四个这种条目即 80 MB > 64 MB → 累计护栏必须点名拒绝
        val perEntry = ZipGuard.estimateEntryUncompressedBytes(0, 1024 * 1024)
        assertEquals(20L * 1024 * 1024, perEntry)
        assertNotNull(ZipGuard.totalBytesError(perEntry * 4))
        assertNull(ZipGuard.totalBytesError(perEntry * 3))
    }

    // ── ZipGuard 第三道闸：根白名单 ──────────────────────────────────

    @Test
    fun `根提取与白名单全放行`() {
        assertEquals("plugins", ZipGuard.rootOf("plugins/a/b/plugin.json"))
        assertEquals("blueprints", ZipGuard.rootOf("blueprints/x.json"))
        assertEquals("prefs", ZipGuard.rootOf("prefs/abyss_settings.xml"))
        assertEquals("manifest.json", ZipGuard.rootOf("manifest.json"))
        assertNull(
            ZipGuard.unexpectedRootError(
                listOf("manifest.json", "plugins", "blueprints", "prefs"),
            ),
        )
    }

    @Test
    fun `未知根被点名拒绝`() {
        val error = ZipGuard.unexpectedRootError(listOf("plugins", "evil", "another-evil"))
        assertNotNull(error)
        assertTrue(error!!.contains("evil"))
    }

    @Test
    fun `RestorePreview 根聚合口径`() {
        // 与引擎 inspectZip 同一口径：条目名 → 顶层根去重 → 白名单判定
        val names = listOf(
            "manifest.json",
            "plugins/a/plugin.json",
            "plugins/b/plugin.json",
            "blueprints/x.json",
            "prefs/abyss_settings.xml",
        )
        val roots = names.map { ZipGuard.rootOf(it) }.distinct().sorted()
        assertEquals(listOf("blueprints", "manifest.json", "plugins", "prefs"), roots)
        assertNull(ZipGuard.unexpectedRootError(roots))
    }

    // ── anur/ 分区（FEAT-048）：根白名单 + 安装包条目判定 ───────────────

    @Test
    fun `anur 根在白名单里，安装包条目只认 modules 直属的_anur_文件`() {
        assertNull(ZipGuard.unexpectedRootError(listOf("anur", "plugins", "blueprints", "prefs", "manifest.json")))
        assertEquals("anur", ZipGuard.rootOf("anur/modules/abc.anur"))
        assertNull(ZipGuard.entryNameError("anur/modules/abc.anur"))
        assertNull(ZipGuard.entryNameError("anur/kv/1f.json"))

        assertTrue(ZipGuard.isAnurModuleEntry("anur/modules/abc.anur"))
        assertFalse("子目录里的不算", ZipGuard.isAnurModuleEntry("anur/modules/sub/abc.anur"))
        assertFalse("索引不是安装包", ZipGuard.isAnurModuleEntry("anur/modules/index.json"))
        assertFalse("模块存储不是安装包", ZipGuard.isAnurModuleEntry("anur/kv/abc.anur"))
        assertFalse("前缀要整个对上", ZipGuard.isAnurModuleEntry("anur/modulesx/abc.anur"))
        assertFalse(ZipGuard.isAnurModuleEntry("anur/modules/.anur"))
    }

    @Test
    fun `anur 分区恢复：安装包逐个重装，被拒绝的点名，模块存储合并`() {
        val tmp = Files.createTempDirectory("backup-anur").toFile()
        try {
            val staging = File(tmp, "staging/anur")
            File(staging, "modules").mkdirs()
            File(staging, "modules/aaa.anur").writeBytes(byteArrayOf(1))
            File(staging, "modules/bbb.anur").writeBytes(byteArrayOf(2))
            File(staging, "modules/index.json").writeText("{}")
            File(staging, "kv").mkdirs()
            File(staging, "kv/1f.json").writeText("{\"id\":\"x\"}")
            val liveKv = File(tmp, "live-kv")
            val installed = ArrayList<ByteArray>()
            val bridge = object : BackupEngine.AnurBridge {
                override fun packages(): List<Pair<String, ByteArray>> = emptyList()
                override fun kvDir(): File = liveKv
                override fun install(bytes: ByteArray): String? {
                    installed += bytes
                    return if (bytes[0] == 1.toByte()) null else "作者签名不成立"
                }
            }

            val notes = ArrayList<String>()
            assertEquals("装上的模块与合并的存储文件都计入", 2, BackupEngine.restoreAnur(staging, bridge, notes))
            assertEquals("每个安装包恰好交给 anurjs 一次，索引不交", 2, installed.size)
            assertEquals(listOf("1f.json"), liveKv.listFiles()!!.map { it.name })
            assertTrue(notes[0], notes[0].contains("anurjs 模块重装 1 个，1 个被拒绝：bbb.anur（作者签名不成立）"))
            assertTrue(notes[1], notes[1].contains("授权与停用状态不随备份迁移"))
            assertTrue(notes[2], notes[2].contains("anur/kv 已合并：1 个文件"))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `anur 分区恢复：没接入 anurjs 只报告不落地，备份里没有 anur 时不啰嗦`() {
        val tmp = Files.createTempDirectory("backup-anur-none").toFile()
        try {
            val staging = File(tmp, "staging/anur")
            File(staging, "modules").mkdirs()
            File(staging, "modules/aaa.anur").writeBytes(byteArrayOf(1))

            val notes = ArrayList<String>()
            assertEquals(0, BackupEngine.restoreAnur(staging, null, notes))
            assertEquals(listOf("备份含 1 个 anurjs 模块，本构建未接入 anurjs，未恢复"), notes)

            val quiet = ArrayList<String>()
            assertEquals(0, BackupEngine.restoreAnur(File(tmp, "staging/没有这个分区"), null, quiet))
            assertTrue("旧备份没有 anur 分区，报告里不该多出话", quiet.isEmpty())
        } finally {
            tmp.deleteRecursively()
        }
    }

    // ── BackupManifestIo：纯编解码 roundtrip 与 fail-closed ───────────

    @Test
    fun `manifest roundtrip 五字段一致`() {
        val manifest = BackupEngine.BackupManifest(
            schema = BackupEngine.SCHEMA,
            appVersion = "0.8.0",
            createdAt = 1730000000000L,
            pluginCount = 3,
            settingsIncluded = true,
        )
        val parsed = BackupManifestIo.parseManifestJson(
            BackupManifestIo.buildManifestJson(manifest),
        ).getOrThrow()
        assertEquals(manifest, parsed)
    }

    @Test
    fun `manifest 模板字段顺序即契约`() {
        val manifest = BackupEngine.BackupManifest(
            schema = BackupEngine.SCHEMA,
            appVersion = "0.8.0",
            createdAt = 1730000000000L,
            pluginCount = 0,
            settingsIncluded = false,
        )
        val json = BackupManifestIo.buildManifestJson(manifest)
        assertTrue(json.contains("\"schema\": \"abyss-backup-v1\""))
        assertTrue(json.contains("\"appVersion\": \"0.8.0\""))
        assertTrue(json.contains("\"createdAt\": 1730000000000"))
        assertTrue(json.contains("\"pluginCount\": 0"))
        assertTrue(json.contains("\"settingsIncluded\": false"))
    }

    @Test
    fun `manifest 拒绝坏 schema`() {
        val evil = BackupEngine.BackupManifest(
            schema = "evil-schema",
            appVersion = "0.8.0",
            createdAt = 1730000000000L,
            pluginCount = 1,
            settingsIncluded = false,
        )
        val result = BackupManifestIo.parseManifestJson(
            BackupManifestIo.buildManifestJson(evil),
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("schema") == true)
    }

    @Test
    fun `manifest 拒绝缺字段`() {
        val broken = """
            {
              "schema": "abyss-backup-v1",
              "appVersion": "0.8.0"
            }
        """.trimIndent()
        val result = BackupManifestIo.parseManifestJson(broken)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("createdAt") == true)
    }

    @Test
    fun `manifest 拒绝非数字 createdAt 与非布尔 settingsIncluded`() {
        val badCreatedAt = """
            {"schema": "abyss-backup-v1", "appVersion": "0.8.0",
             "createdAt": "yesterday", "pluginCount": 1, "settingsIncluded": true}
        """.trimIndent()
        val result1 = BackupManifestIo.parseManifestJson(badCreatedAt)
        assertTrue(result1.isFailure)

        val badBoolean = """
            {"schema": "abyss-backup-v1", "appVersion": "0.8.0",
             "createdAt": 1730000000000, "pluginCount": 1, "settingsIncluded": "maybe"}
        """.trimIndent()
        val result2 = BackupManifestIo.parseManifestJson(badBoolean)
        assertTrue(result2.isFailure)
        assertTrue(result2.exceptionOrNull()?.message?.contains("settingsIncluded") == true)
    }

    @Test
    fun `manifest 拒绝非正 createdAt 与负 pluginCount`() {
        val zeroCreatedAt = """
            {"schema": "abyss-backup-v1", "appVersion": "0.8.0",
             "createdAt": 0, "pluginCount": 1, "settingsIncluded": true}
        """.trimIndent()
        val result1 = BackupManifestIo.parseManifestJson(zeroCreatedAt)
        assertTrue(result1.isFailure)

        val negativeCount = """
            {"schema": "abyss-backup-v1", "appVersion": "0.8.0",
             "createdAt": 1730000000000, "pluginCount": -2, "settingsIncluded": true}
        """.trimIndent()
        val result2 = BackupManifestIo.parseManifestJson(negativeCount)
        assertTrue(result2.isFailure)
    }

    @Test
    fun `manifest 拒绝坏 JSON 整体`() {
        val garbage = "this-is-not-json-at-all"
        assertTrue(BackupManifestIo.parseManifestJson(garbage).isFailure)
    }

    @Test
    fun `manifest 字符串转义 roundtrip（引号与反斜杠）`() {
        val manifest = BackupEngine.BackupManifest(
            schema = BackupEngine.SCHEMA,
            appVersion = "0.8.0-\"nightly\\\\01\"",
            createdAt = 1730000000001L,
            pluginCount = 2,
            settingsIncluded = false,
        )
        val json = BackupManifestIo.buildManifestJson(manifest)
        // 模板确实产出了转义（不是把裸引号塞进 JSON）
        assertTrue(json.contains("\\\""))
        assertTrue(json.contains("\\\\"))
        assertEquals(manifest, BackupManifestIo.parseManifestJson(json).getOrThrow())
    }

    @Test
    fun `manifest 拒绝不认识的转义序列`() {
        val badEscape = """
            {"schema": "abyss-backup-v1", "appVersion": "v\n0_8_0",
             "createdAt": 1730000000000, "pluginCount": 1, "settingsIncluded": true}
        """.trimIndent()
        val result = BackupManifestIo.parseManifestJson(badEscape)
        assertTrue(result.isFailure)
        assertFalse(result.isSuccess)
    }

    @Test
    fun `manifest 解析容忍空白差异（org_json 紧凑形态同构可读）`() {
        // Android 侧 org.json toString() 无空格 —— 纯 JVM 解析口径必须读得懂它
        val compact = """
            {"schema":"abyss-backup-v1","appVersion":"0.8.0",
             "createdAt":1730000000000,"pluginCount":7,"settingsIncluded":true}
        """.trimIndent()
        val parsed = BackupManifestIo.parseManifestJson(compact).getOrThrow()
        assertEquals("0.8.0", parsed.appVersion)
        assertEquals(7, parsed.pluginCount)
        assertEquals(1730000000000L, parsed.createdAt)
        assertTrue(parsed.settingsIncluded)
    }
}
