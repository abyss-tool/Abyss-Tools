package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurHashes
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.common.UiState
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 官方模块仓库客户端（FEAT-048 §7）：索引三态、运行时策略复核、下载字节校验、
 * 装机记录变化后的标记重算。网络全部走假传输，零外部依赖。
 */
class AnurStoreRepositoryTest {

    private class FakeTransport(var index: String) : AnurStoreTransport {
        var failWith: Exception? = null
        var payload: ByteArray = ByteArray(0)
        var failDownload = false
        val indexCalls = mutableListOf<String>()
        val downloads = mutableListOf<String>()

        override fun getIndex(url: String): String {
            indexCalls += url
            failWith?.let { throw it }
            return index
        }

        override fun download(url: String, dest: File, onProgress: (readBytes: Long, totalBytes: Long) -> Unit) {
            if (failDownload) throw IOException("boom")
            downloads += url
            dest.writeBytes(payload)
            onProgress(payload.size.toLong(), payload.size.toLong())
        }
    }

    private fun entry(id: String, official: Boolean, risk: String, caps: List<String>, sizeBytes: Int = 1024, minApp: String = "0.12.80"): kotlinx.serialization.json.JsonObject =
        buildJsonObject {
            put("id", id)
            put("name", if (id.startsWith("abyss.")) "官方示例" else "社区演示")
            put("version", "1.2.0")
            put("kind", "toy")
            put("category", "system")
            put("summary", "摘要")
            put("author", buildJsonObject { put("name", "作者"); put("key", "ed25519:l44gPDN+JlziEeotLQa+XaPdNY1yLw1Wgci6SjPSzMc=") })
            put("capabilities", JsonArray(caps.map { JsonPrimitive(it) }))
            put("risk", risk)
            put("minApp", minApp)
            put("official", official)
            put("builtin", official)
            put("source", "https://github.com/example/demo")
            put(
                "download",
                buildJsonObject {
                    put("url", "https://github.com/example/demo/releases/download/v1.2.0/$id-1.2.0.anur")
                    put("sha256", if (official) "0cb23aa13fa3297f0b3fbd674472f1424c860395bda69bbf8daa43cf4b8f5c08" else "b".repeat(64))
                    put("sizeBytes", sizeBytes)
                },
            )
            put("publishedAt", "2026-12-19")
        }

    private fun indexJson(vararg modules: kotlinx.serialization.json.JsonObject): String = buildJsonObject {
        put("schema", "anur-registry-v1")
        put("registryVersion", "1.0.0")
        put("generatedAt", "2026-12-19T00:00:00Z")
        put("modules", JsonArray(modules.toList()))
    }.toString()

    private fun record(id: String, version: String) = AnurModuleRecord(
        id = id, version = version, name = id, kind = "toy", sha256Hex = "c".repeat(64), builtin = false,
        authorName = "作者", authorKey = "ed25519:l44gPDN+JlziEeotLQa+XaPdNY1yLw1Wgci6SjPSzMc=", sizeBytes = 1, installedAtMs = 0L,
    )

    private class Fixture(val transport: FakeTransport, val dir: File, val store: AnurStoreRepository)

    private fun fixture(
        index: String,
        installed: () -> List<AnurModuleRecord> = { emptyList() },
        host: String? = "0.12.237",
    ): Fixture {
        val transport = FakeTransport(index)
        val dir = Files.createTempDirectory("anur-store").toFile()
        val store = AnurStoreRepository(
            transport = transport,
            indexUrl = "https://raw.githubusercontent.com/abyss-tool/Abyss-Modules/main/registry.json",
            downloadDir = dir,
            hostVersion = { host },
            installed = installed,
        )
        return Fixture(transport, dir, store)
    }

    @Test
    fun `刷新成功：官方在前、已装与可更新标记按装机记录计算`() = runBlocking {
        val f = fixture(
            indexJson(
                entry("com.example.demo", official = false, risk = "L0", caps = listOf("ui.toast")),
                entry("abyss.sample.battery", official = true, risk = "L0", caps = listOf("ui.toast", "ui.notify", "device.status")),
            ),
            installed = { listOf(record("com.example.demo", "1.0.0")) },
        )
        val store = f.store
        val catalog = store.refresh().getOrThrow()
        assertEquals(listOf("abyss.sample.battery", "com.example.demo"), catalog.items.map { it.entry.id })
        val demo = catalog.items.first { it.entry.id == "com.example.demo" }
        assertTrue(demo.installed)
        assertEquals("1.0.0", demo.installedVersion)
        assertTrue(demo.updateAvailable)
        assertFalse(catalog.items.first().installed)
        assertTrue(catalog.rejected.isEmpty())
        assertTrue(store.state.value is UiState.Data)
    }

    @Test
    fun `运行时策略拒收的条目不进可安装集合（版本门槛与风险报低）`() = runBlocking {
        val catalog = fixture(
            indexJson(
                entry("com.example.demo", official = false, risk = "L0", caps = listOf("ui.toast")),
                entry("com.example.future", official = false, risk = "L0", caps = listOf("ui.toast"), minApp = "0.13.0"),
                entry("com.example.liar", official = false, risk = "L0", caps = listOf("settings.global.write")),
            ),
        ).store.refresh().getOrThrow()
        assertEquals(listOf("com.example.demo"), catalog.items.map { it.entry.id })
        val reasons = catalog.rejected.joinToString { "${it.id}=${it.reason}" }
        assertTrue(reasons, reasons.contains("com.example.future=需要宿主 ≥ 0.13.0"))
        assertTrue(reasons, reasons.contains("com.example.liar=风险等级与宿主能力表不符"))
    }

    @Test
    fun `签名失败与网络失败折叠为人话错误态`() = runBlocking {
        val signed = fixture(indexJson()).apply { transport.failWith = AnurStoreSignatureException("key#0 验签失败") }
        signed.store.refresh()
        assertTrue((signed.store.state.value as UiState.Error).message.contains("签名校验失败"))

        val offline = fixture(indexJson()).apply { transport.failWith = IOException("timeout") }
        offline.store.refresh()
        assertTrue((offline.store.state.value as UiState.Error).message.contains("暂时无法访问"))

        val broken = fixture("{not json")
        broken.store.refresh()
        assertTrue((broken.store.state.value as UiState.Error).message.contains("JSON"))
    }

    /** 与 [AnurFeaturePkg.build] 产物逐项一致的条目（id / 版本 / 作者公钥 / 能力按需覆盖，用来制造错配）。 */
    private fun entryFor(
        payload: ByteArray,
        id: String = AnurFeaturePkg.ID,
        version: String = "1.0.0",
        key: String = AnurFeaturePkg.authorKey,
        caps: List<String> = listOf("ui.toast"),
    ): kotlinx.serialization.json.JsonObject = buildJsonObject {
        put("id", id)
        put("name", "演示模块")
        put("version", version)
        put("kind", "toy")
        put("category", "toy")
        put("summary", "摘要")
        put("author", buildJsonObject { put("name", "测试作者"); put("key", key) })
        put("capabilities", JsonArray(caps.map { JsonPrimitive(it) }))
        put("risk", com.abyss.tools.core.anur.AnurRegistryPolicy.highestRisk(caps))
        put("minApp", "0.12.80")
        put("official", false)
        put("builtin", false)
        put("source", "https://github.com/example/demo")
        put(
            "download",
            buildJsonObject {
                put("url", "https://github.com/example/demo/releases/download/v1.0.0/demo-1.0.0.anur")
                put("sha256", AnurHashes.sha256Hex(payload))
                put("sizeBytes", payload.size)
            },
        )
        put("publishedAt", "2026-12-19")
    }

    @Test
    fun `下载的包先核对字节数与 SHA-256，不符即拒并清理缓存`() = runBlocking {
        val payload = AnurFeaturePkg.build(AnurFeaturePkg.manifest(capabilities = listOf("ui.toast")))
        val good = entryFor(payload)
        val f = fixture(indexJson(good)).apply { transport.payload = payload }
        val store = f.store
        val entry = store.refresh().getOrThrow().items.single().entry

        val fetched = store.fetchPackage(entry)
        assertTrue(fetched is AnurPackageResult.Fetched)
        assertEquals(1, f.transport.downloads.size)
        assertTrue("读入内存后缓存目录不留包文件", f.dir.listFiles { file -> file.name.endsWith(".anur") }!!.isEmpty())

        // 篡改载荷（字节数相同、内容不同）：SHA-256 不符
        f.transport.payload = payload.copyOf().also { it[0] = 'X'.code.toByte() }
        val tampered = store.fetchPackage(entry)
        assertTrue((tampered as AnurPackageResult.Failed).reason.contains("校验"))

        // 声明字节数不符：下载不完整
        val shortEntry = entry.copy(download = entry.download.copy(sizeBytes = entry.download.sizeBytes + 1, sha256 = "d".repeat(64)))
        val short = store.fetchPackage(shortEntry)
        assertTrue((short as AnurPackageResult.Failed).reason.contains("不完整"))

        // 传输层异常
        f.transport.failDownload = true
        val failed = store.fetchPackage(entry)
        assertTrue((failed as AnurPackageResult.Failed).reason.contains("下载失败"))
    }

    @Test
    fun `包内清单与仓库条目不一致一律拒绝（仓库侧 P3、P4 的宿主复刻）`() = runBlocking {
        val payload = AnurFeaturePkg.build(
            AnurFeaturePkg.manifest(capabilities = listOf("ui.toast", "settings.global.write"), autoRevert = 60),
        )
        val f = fixture(indexJson(entryFor(payload, caps = listOf("ui.toast", "settings.global.write")))).apply { transport.payload = payload }
        val store = f.store
        assertTrue(store.refresh().getOrThrow().items.isNotEmpty())

        suspend fun reasonOf(e: com.abyss.tools.core.anur.AnurRegistryEntry): String =
            (store.fetchPackage(e) as AnurPackageResult.Failed).reason

        // 一致 → 放行（基线：证明下面的拒绝都来自错配，而不是夹具本身）
        assertTrue(store.fetchPackage(store.refresh().getOrThrow().items.single().entry) is AnurPackageResult.Fetched)

        val base = store.refresh().getOrThrow().items.single().entry
        assertTrue(reasonOf(base.copy(id = "com.example.other")).contains("模块 id 不一致"))
        assertTrue(reasonOf(base.copy(version = "9.9.9")).contains("版本不一致"))
        assertTrue(reasonOf(base.copy(author = base.author.copy(key = "ed25519:l44gPDN+JlziEeotLQa+XaPdNY1yLw1Wgci6SjPSzMc=")))
            .contains("作者公钥与登记不一致"))
        // 包声明了条目没登记的能力（少报）→ 拒
        assertTrue(reasonOf(base.copy(capabilities = listOf("ui.toast"))).contains("未登记的能力"))
        // 条目多登记（ capabilities 超集）是允许的，但 risk 要与重算一致，由策略另行把关
        assertTrue(store.fetchPackage(base.copy(capabilities = listOf("ui.toast", "settings.global.write", "ui.notify"))) is AnurPackageResult.Fetched)
    }

    @Test
    fun `字节对得上但不是合法 ANUR-1 包时拒绝，不交给安装链`() = runBlocking {
        val payload = "ANUR-PAYLOAD".toByteArray()
        val f = fixture(indexJson(entryFor(payload))).apply { transport.payload = payload }
        val result = f.store.refresh().getOrThrow().items.single().entry.let { f.store.fetchPackage(it) }
        assertTrue((result as AnurPackageResult.Failed).reason.contains("包无法读取"))
    }

    @Test
    fun `装机记录变化后只重算标记不重新拉索引`() = runBlocking {
        var installed: List<AnurModuleRecord> = emptyList()
        val f = fixture(indexJson(entry("com.example.demo", official = false, risk = "L0", caps = listOf("ui.toast"))), installed = { installed })
        val store = f.store
        store.refresh().getOrThrow()
        assertFalse((store.state.value as UiState.Data).value.items.single().installed)
        installed = listOf(record("com.example.demo", "1.2.0"))
        store.reconcile()
        val item = (store.state.value as UiState.Data).value.items.single()
        assertTrue(item.installed)
        assertFalse(item.updateAvailable)
        assertEquals("没有重新拉索引", 1, f.transport.indexCalls.size)
    }
}
