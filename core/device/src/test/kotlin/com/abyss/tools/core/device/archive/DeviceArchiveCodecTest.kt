package com.abyss.tools.core.device.archive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * P10 · abyss-device-archive-v1 编解码矩阵（DC-028 §3 / §8 / §9）：夹具即契约镜像——
 * 合法清单可解码且一致；逐类坏输入按矩阵 fail-closed；迁移链机制（目标版本注入）可验证。
 */
class DeviceArchiveCodecTest {

    private val treeJson = Json

    private fun fixture(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("device-archive/$name")!!.readBytes().decodeToString()

    private fun encodeTree(obj: JsonObject): String = treeJson.encodeToString(JsonObject.serializer(), obj)

    /** 两条全键 + 一条弱键 + 三条观测的合法档案（经真实注册表产出）。 */
    private fun sample(): Pair<DeviceArchiveDocument, String> {
        val store = MemStore()
        DeviceArchiveRegistry(store, clockMs = { 1_000L }).recordObservation(device())
        DeviceArchiveRegistry(store, clockMs = { 2_000L }).recordObservation(
            device(manufacturer = "Samsung", model = "SM-S918B", device = "dm3q", socManufacturer = "Samsung", socModel = "s5e9925", hardware = "s5e9925"),
        )
        DeviceArchiveRegistry(store, clockMs = { 3_000L }).recordObservation(
            device(socManufacturer = null, socModel = null, hardware = null, model = "Mystery"),
        )
        return store.document() to store.text!!
    }

    @Test fun encodeDecodeRoundTripPreservesEveryField() {
        val (doc, text) = sample()
        val decoded = DeviceArchiveCodec.decode(text) as ArchiveDecodeResult.Decoded
        assertEquals(doc, decoded.document)
        assertEquals(3, decoded.document.entries.size)
        assertEquals(3, decoded.document.observations.size)
        assertEquals(3, decoded.storeRevision)
        assertTrue(decoded.migrationsApplied.isEmpty())
        assertTrue(DeviceArchiveRules.checkDocument(decoded.document).isEmpty())
    }

    @Test fun unknownTopLevelFieldIsIgnoredForForwardCompatibility() {
        val (_, text) = sample()
        val tree = treeJson.parseToJsonElement(text).jsonObject
        val extended = JsonObject(tree + ("futureField" to JsonPrimitive("x")))
        val decoded = DeviceArchiveCodec.decode(encodeTree(extended))
        assertTrue(decoded.toString(), decoded is ArchiveDecodeResult.Decoded)
        assertEquals(3, (decoded as ArchiveDecodeResult.Decoded).document.entries.size)
    }

    @Test fun unknownFieldInsideDocumentAcceptedWhenDigestRecomputed() {
        val (_, text) = sample()
        val tree = treeJson.parseToJsonElement(text).jsonObject
        val doc = tree["document"]!!.jsonObject
        val extendedDoc = JsonObject(doc + ("anotherFuture" to JsonPrimitive(1)))
        val rebuilt = JsonObject(
            tree + mapOf(
                "document" to extendedDoc,
                "digest" to JsonPrimitive(treeJson.sha256(extendedDoc)),
            ),
        )
        val decoded = DeviceArchiveCodec.decode(encodeTree(rebuilt))
        assertTrue(decoded.toString(), decoded is ArchiveDecodeResult.Decoded)
    }

    @Test fun fixtureValidV1DecodesCleanly() {
        val decoded = DeviceArchiveCodec.decode(fixture("valid-v1.json")) as ArchiveDecodeResult.Decoded
        assertEquals(3, decoded.document.entries.size)
        assertEquals(3, decoded.document.observations.size)
        assertTrue(DeviceArchiveRules.checkDocument(decoded.document).isEmpty())
    }

    @Test fun fixturesBadInputsAreRejectedByMatrix() {
        fun corrupt(name: String, expect: String) {
            val r = DeviceArchiveCodec.decode(fixture(name))
            assertTrue("$name → $r", r is ArchiveDecodeResult.Corrupt)
            assertTrue("$name → $r", (r as ArchiveDecodeResult.Corrupt).reason.contains(expect))
        }
        corrupt("bad-schema.json", "schema")
        corrupt("bad-json.json", "JSON")
        corrupt("corrupt-digest.json", "摘要")
        corrupt("bad-revision.json", "storeRevision")
        val tooNew = DeviceArchiveCodec.decode(fixture("too-new.json")) as ArchiveDecodeResult.TooNew
        assertEquals(99, tooNew.foundVersion)
        assertEquals(DeviceArchiveCodec.SCHEMA_VERSION, tooNew.supportedVersion)
    }

    @Test fun tamperedDocumentFailsDigest() {
        val (_, text) = sample()
        val tree = treeJson.parseToJsonElement(text).jsonObject
        val emptied = JsonObject(tree + ("document" to JsonObject(emptyMap())))
        val r = DeviceArchiveCodec.decode(encodeTree(emptied))
        assertTrue(r.toString(), r is ArchiveDecodeResult.Corrupt)
        assertTrue((r as ArchiveDecodeResult.Corrupt).reason.contains("摘要"))
    }

    @Test fun migrationChainAppliesRegisteredStepsInOrder() {
        val (_, text) = sample()
        val tree = treeJson.parseToJsonElement(text).jsonObject
        val v1 = JsonObject(tree + ("schemaVersion" to JsonPrimitive(1)))
        val textV1 = encodeTree(v1)
        val steps = listOf(
            ArchiveMigration(1, 2) { obj -> JsonObject(obj + ("entries" to obj["entries"]!!)) },
            ArchiveMigration(2, 3) { obj -> obj },
        )
        val r = DeviceArchiveCodec.decode(textV1, migrations = steps, targetVersion = 3) as ArchiveDecodeResult.Decoded
        assertEquals(listOf("1 → 2", "2 → 3"), r.migrationsApplied)
        // 缺步 → 无迁移路径 → 按损坏处理
        val missing = DeviceArchiveCodec.decode(textV1, migrations = steps.drop(1), targetVersion = 3)
        assertTrue((missing as ArchiveDecodeResult.Corrupt).reason.contains("迁移路径"))
    }

    @Test fun migrationStepMustMoveForward() {
        val (_, text) = sample()
        val stuck = DeviceArchiveCodec.decode(text, migrations = listOf(ArchiveMigration(1, 1) { it }), targetVersion = 2)
        assertTrue(stuck.toString(), stuck is ArchiveDecodeResult.Corrupt)
        assertTrue((stuck as ArchiveDecodeResult.Corrupt).reason.contains("不前进"))
    }

    @Test fun observationFingerprintIgnoresIdTimeAndOwner() {
        val identity = DeviceArchiveRules.resolveIdentity(device())
        val a = DeviceArchiveRules.buildObservation(device(), identity, ArchiveProvenance.LOCAL_OBSERVED, 1L, "1.0")
        val b = a.copy(observationId = "zzz", entryId = "other", observedAtEpochMs = 999L)
        assertEquals(DeviceArchiveCodec.observationFingerprint(a, "s"), DeviceArchiveCodec.observationFingerprint(b, "s"))
        val c = a.copy(appVersion = "2.0")
        assertTrue(DeviceArchiveCodec.observationFingerprint(a, "s") != DeviceArchiveCodec.observationFingerprint(c, "s"))
        // 稳定读数变化（同观测内容）同样是新登记
        assertTrue(DeviceArchiveCodec.observationFingerprint(a, "s") != DeviceArchiveCodec.observationFingerprint(a, "t"))
    }

    private fun Json.sha256(element: JsonObject): String =
        DeviceArchiveCodec.sha256Hex(encodeToString(JsonObject.serializer(), element))

    /** 夹具生成入口：设置环境变量 `ABYSS_ARCHIVE_FIXTURE_OUT=<path>` 时写出合法 v1 档案（CI 不设 → 只断言形态）。 */
    @Test fun generatorWritesValidFixtureWhenRequested() {
        val (_, text) = sample()
        assertTrue(text.startsWith("{\"schema\":\"abyss-device-archive-v1\""))
        val out = System.getenv("ABYSS_ARCHIVE_FIXTURE_OUT") ?: return
        File(out).writeText(text)
    }
}
