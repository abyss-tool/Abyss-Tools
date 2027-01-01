package com.abyss.tools.core.anur

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * anur-registry-v1 契约测试（DC-022 §9）：解析器对结构问题 fail-closed、对单条目问题只拒收
 * 该条目；运行时策略逐条复核仓库下发的条目（词法 / 能力表 / 风险重算 / 版本门槛 / 资产白名单）。
 */
class AnurRegistryIndexTest {

    private val goodEntry = buildJsonObject {
        put("id", "com.example.demo")
        put("name", "演示")
        put("version", "1.0.0")
        put("kind", "tool")
        put("category", "system")
        put("summary", "演示条目")
        put("author", buildJsonObject { put("name", "作者"); put("key", "ed25519:l44gPDN+JlziEeotLQa+XaPdNY1yLw1Wgci6SjPSzMc=") })
        put("capabilities", JsonArray(listOf(JsonPrimitive("ui.toast"), JsonPrimitive("settings.global.write"))))
        put("risk", "L1")
        put("minApp", "0.12.80")
        put("official", false)
        put("builtin", false)
        put("source", "https://github.com/example/demo")
        put(
            "download",
            buildJsonObject {
                put("url", "https://github.com/example/demo/releases/download/v1.0.0/demo-1.0.0.anur")
                put("sha256", "a".repeat(64))
                put("sizeBytes", 1024)
            },
        )
        put("publishedAt", "2027-01-01")
    }

    private fun index(vararg modules: JsonElement, extra: Pair<String, JsonElement>? = null): ByteArray {
        val obj = buildJsonObject {
            put("schema", "anur-registry-v1")
            put("registryVersion", "1.0.0")
            put("generatedAt", "2027-01-01T00:00:00Z")
            put("modules", JsonArray(modules.toList()))
            extra?.let { put(it.first, it.second) }
        }
        return obj.toString().toByteArray()
    }

    private fun parsed(bytes: ByteArray): AnurRegistryParseResult.Ok = (AnurRegistryParser.parse(bytes) as AnurRegistryParseResult.Ok)

    @Test
    fun `合法索引解析出条目`() {
        val ok = parsed(index(goodEntry))
        assertEquals(1, ok.index.modules.size)
        assertEquals(listOf("ui.toast", "settings.global.write"), ok.index.modules[0].capabilities)
        assertTrue(ok.rejected.isEmpty())
        assertEquals("2027-01-01T00:00:00Z", ok.index.generatedAt)
    }

    @Test
    fun `结构问题整份拒绝：schema 不符、顶层未知键、modules 非数组、空、超大`() {
        assertTrue(AnurRegistryParser.parse(ByteArray(0)) is AnurRegistryParseResult.Invalid)
        assertTrue(AnurRegistryParser.parse("not json".toByteArray()) is AnurRegistryParseResult.Invalid)
        assertTrue(AnurRegistryParser.parse("[]".toByteArray()) is AnurRegistryParseResult.Invalid)
        assertTrue(AnurRegistryParser.parse(index(goodEntry, extra = "schema" to JsonPrimitive("anur-registry-v2"))) is AnurRegistryParseResult.Invalid)
        assertTrue(AnurRegistryParser.parse(index(goodEntry, extra = "surprise" to JsonPrimitive(1))) is AnurRegistryParseResult.Invalid)
        assertTrue(AnurRegistryParser.parse(ByteArray(AnurRegistryParser.MAX_INDEX_BYTES + 1)) is AnurRegistryParseResult.Invalid)
        val modulesNotArray = """{"schema":"anur-registry-v1","registryVersion":"1","generatedAt":"x","modules":{}}"""
        assertTrue(AnurRegistryParser.parse(modulesNotArray.toByteArray()) is AnurRegistryParseResult.Invalid)
    }

    @Test
    fun `条目级问题只拒收该条目：未知键、类型不符、重复 id、非对象`() {
        val withUnknown = JsonObject(goodEntry + ("x-extra" to JsonPrimitive(1)))
        val badType = JsonObject(goodEntry + ("download" to buildJsonObject {
            put("url", "https://github.com/example/demo/releases/download/v1.0.0/demo-1.0.0.anur")
            put("sha256", "a".repeat(64))
            put("sizeBytes", "big")
        }))
        val ok = parsed(index(goodEntry, withUnknown, badType, JsonObject(goodEntry), JsonPrimitive("nope")))
        assertEquals("一条坏条目不影响其他条目", 1, ok.index.modules.size)
        val reasons = ok.rejected.joinToString { "${it.id}:${it.reason}" }
        assertTrue(reasons, ok.rejected.any { it.reason.contains("未知键") })
        assertTrue(reasons, ok.rejected.any { it.reason.contains("类型不符") })
        assertTrue(reasons, ok.rejected.any { it.reason.contains("重复") })
        assertTrue(reasons, ok.rejected.any { it.id == "<非对象>" })
    }

    @Test
    fun `策略放行合规条目`() {
        val entry = parsed(index(goodEntry)).index.modules[0]
        assertNull(AnurRegistryPolicy.validate(entry, hostVersion = "0.12.237"))
        assertNull(AnurRegistryPolicy.validate(entry, hostVersion = null))
    }

    @Test
    fun `策略拒收：版本门槛、风险报低、未知能力、资产白名单、官方命名空间`() {
        val base = parsed(index(goodEntry)).index.modules[0]
        val minApp = base.copy(minApp = "0.13.0")
        assertEquals("需要宿主 ≥ 0.13.0", AnurRegistryPolicy.validate(minApp, hostVersion = "0.12.237"))
        assertNull("不传宿主版本时不做门槛判断", AnurRegistryPolicy.validate(minApp, hostVersion = null))

        val underReported = base.copy(risk = "L0")
        assertTrue(AnurRegistryPolicy.validate(underReported, "0.12.237")!!.contains("风险"))
        assertEquals("L1", AnurRegistryPolicy.highestRisk(base.capabilities))
        assertEquals("L2", AnurRegistryPolicy.highestRisk(listOf("ui.toast", "pkg.hide")))
        assertEquals("L3", AnurRegistryPolicy.highestRisk(listOf("kernel.exec")))

        val unknownCap = base.copy(capabilities = listOf("kernel.exec"), risk = "L3")
        assertTrue(AnurRegistryPolicy.validate(unknownCap, "0.12.237")!!.contains("宿主不认识"))
        val wildcard = base.copy(capabilities = listOf("*"))
        assertNotNull(AnurRegistryPolicy.validate(wildcard, "0.12.237"))

        val http = base.copy(download = base.download.copy(url = "http://github.com/example/demo/releases/download/v1.0.0/demo-1.0.0.anur"))
        assertTrue(AnurRegistryPolicy.validate(http, "0.12.237")!!.contains("https"))
        val evilHost = base.copy(download = base.download.copy(url = "https://evil.example/demo.anur"))
        assertTrue(AnurRegistryPolicy.validate(evilHost, "0.12.237")!!.contains("白名单"))
        val notRelease = base.copy(download = base.download.copy(url = "https://github.com/example/demo/raw/main/demo.anur"))
        assertTrue(AnurRegistryPolicy.validate(notRelease, "0.12.237")!!.contains("Release"))
        val withQuery = base.copy(download = base.download.copy(url = "https://github.com/example/demo/releases/download/v1.0.0/demo-1.0.0.anur?x=1"))
        assertNotNull(AnurRegistryPolicy.validate(withQuery, "0.12.237"))
        val badSha = base.copy(download = base.download.copy(sha256 = "xyz"))
        assertNotNull(AnurRegistryPolicy.validate(badSha, "0.12.237"))
        val tooBig = base.copy(download = base.download.copy(sizeBytes = AnurSpec.MAX_PACKAGE_BYTES + 1))
        assertNotNull(AnurRegistryPolicy.validate(tooBig, "0.12.237"))

        val fakeOfficial = base.copy(id = "abyss.fake.thing")
        assertNotNull(AnurRegistryPolicy.validate(fakeOfficial, "0.12.237"))
        val wrongNamespace = base.copy(official = true)
        assertNotNull(AnurRegistryPolicy.validate(wrongNamespace, "0.12.237"))
        val builtinCommunity = base.copy(builtin = true)
        assertNotNull(AnurRegistryPolicy.validate(builtinCommunity, "0.12.237"))
    }

    @Test
    fun `官方内置示例条目通过策略`() {
        val official = JsonObject(goodEntry + mapOf(
            "id" to JsonPrimitive("abyss.sample.battery"),
            "official" to JsonPrimitive(true),
            "builtin" to JsonPrimitive(true),
            "capabilities" to JsonArray(listOf(JsonPrimitive("ui.toast"), JsonPrimitive("ui.notify"), JsonPrimitive("device.status"))),
            "risk" to JsonPrimitive("L0"),
            "download" to buildJsonObject {
                put("url", "https://github.com/abyss-tool/Abyss-Modules/releases/download/abyss.sample.battery-v1.2.0/abyss.sample.battery-1.2.0.anur")
                put("sha256", "0cb23aa13fa3297f0b3fbd674472f1424c860395bda69bbf8daa43cf4b8f5c08")
                put("sizeBytes", 3327)
            },
        ))
        val entry = parsed(index(official)).index.modules[0]
        assertNull(AnurRegistryPolicy.validate(entry, "0.12.237"))
    }

    @Test
    fun `升级判定只用 SemVer：更高才可更新，读不懂一律不动`() {
        assertTrue(AnurRegistryPolicy.isUpdate("1.0.0", "1.1.0"))
        assertFalse(AnurRegistryPolicy.isUpdate("1.1.0", "1.0.0"))
        assertFalse(AnurRegistryPolicy.isUpdate("1.0.0", "1.0.0"))
        assertFalse(AnurRegistryPolicy.isUpdate("garbage", "1.0.0"))
        assertFalse(AnurRegistryPolicy.isUpdate("1.0.0", "garbage"))
        assertFalse(AnurRegistryPolicy.isUpdate(null, "1.0.0"))
    }

    @Test
    fun `包内清单与条目逐项比对：id / 版本 / 作者公钥逐字相等，能力不得少报`() {
        val entry = parsed(index(goodEntry)).index.modules[0]
        fun manifest(
            id: String = "com.example.demo",
            version: String = "1.0.0",
            key: String = "ed25519:l44gPDN+JlziEeotLQa+XaPdNY1yLw1Wgci6SjPSzMc=",
            caps: List<String> = listOf("ui.toast", "settings.global.write"),
        ) = AnurManifest(
            spec = 1, id = id, name = "演示", version = version, kind = "tool", entry = "main.js",
            capabilities = caps, triggers = listOf("manual"), author = AnurAuthor("作者", key), autoRevert = 60,
        )

        assertNull(AnurRegistryPolicy.packageMismatch(manifest(), entry))
        // 条目可以多登记（超集），包不能少报
        assertNull(AnurRegistryPolicy.packageMismatch(manifest(caps = listOf("ui.toast")), entry))
        assertTrue(AnurRegistryPolicy.packageMismatch(manifest(id = "com.example.other"), entry)!!.contains("id 不一致"))
        assertTrue(AnurRegistryPolicy.packageMismatch(manifest(version = "2.0.0"), entry)!!.contains("版本不一致"))
        assertTrue(AnurRegistryPolicy.packageMismatch(manifest(key = "ed25519:" + "A".repeat(43)), entry)!!.contains("作者公钥"))
        val under = AnurRegistryPolicy.packageMismatch(
            manifest(caps = listOf("ui.toast", "settings.global.write", "pkg.freeze")),
            entry,
        )!!
        assertTrue(under, under.contains("pkg.freeze"))
    }

    @Test
    fun `解析结果可再序列化为同一契约`() {
        val ok = parsed(index(goodEntry))
        val roundTrip = Json.encodeToString(AnurRegistryIndex.serializer(), ok.index)
        assertEquals(ok.index, parsed(roundTrip.toByteArray()).index)
    }
}
