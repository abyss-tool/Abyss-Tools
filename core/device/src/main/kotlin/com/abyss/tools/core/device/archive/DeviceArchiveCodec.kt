package com.abyss.tools.core.device.archive

import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest

/** 文档体（信封内 `document`）：型号档案 + 运行时观测。 */
@kotlinx.serialization.Serializable
data class DeviceArchiveDocument(
    val entries: List<DeviceArchiveEntry> = emptyList(),
    val observations: List<DeviceObservation> = emptyList(),
)

/** 信封：schema / 版本 / 文档版本 / 时间 / 摘要 / 文档体。 */
@kotlinx.serialization.Serializable
data class DeviceArchiveEnvelope(
    val schema: String,
    val schemaVersion: Int,
    val storeRevision: Int,
    val updatedAtEpochMs: Long,
    val digest: String,
    val document: DeviceArchiveDocument,
)

/** 迁移步：`fromVersion → toVersion` 的 JSON 树级纯函数（v1 为首个 schema，尚无生产迁移步）。 */
data class ArchiveMigration(
    val fromVersion: Int,
    val toVersion: Int,
    val migrate: (JsonObject) -> JsonObject,
)

/** 解码结果。 */
sealed interface ArchiveDecodeResult {
    data class Decoded(
        val document: DeviceArchiveDocument,
        val storeRevision: Int,
        val migrationsApplied: List<String>,
        /** 记录级解码失败（未知枚举 / 读数不变量破坏等）——这些记录已从 [document] 剔除，由调用方落事件。 */
        val rejected: List<ConsistencyIssue>,
    ) : ArchiveDecodeResult

    data class Corrupt(val reason: String) : ArchiveDecodeResult
    data class TooNew(val foundVersion: Int, val supportedVersion: Int) : ArchiveDecodeResult
}

/**
 * P10 · abyss-device-archive-v1 编解码（DC-028 §3 / §4）。
 *
 * 完整性：信封摘要 = 文档体规范 JSON（`encodeDefaults`，字段声明序）的 SHA-256——只保证「损坏可检出」，
 * 不是对私有目录写权限攻击者的防护（DC-028 §3 如实声明）。
 *
 * 版本：`schemaVersion` 高于当前 → [ArchiveDecodeResult.TooNew]（调用方只读、不得覆盖）；
 * 低于当前 → 按注册迁移链逐级升版后重算；无路径 → 按损坏处理。
 */
object DeviceArchiveCodec {

    const val SCHEMA = "abyss-device-archive-v1"
    const val SCHEMA_VERSION = 1

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = true
        prettyPrint = false
    }

    fun encode(document: DeviceArchiveDocument, storeRevision: Int, updatedAtEpochMs: Long): String {
        val envelope = DeviceArchiveEnvelope(
            schema = SCHEMA,
            schemaVersion = SCHEMA_VERSION,
            storeRevision = storeRevision,
            updatedAtEpochMs = updatedAtEpochMs,
            digest = documentDigest(document),
            document = document,
        )
        return json.encodeToString(envelope)
    }

    /**
     * @param migrations 注册的迁移链（按 fromVersion 匹配）。
     * @param targetVersion 目标 schema 版本（默认当前版本；仅供迁移链单测注入更高目标——生产调用方不传）。
     */
    fun decode(
        text: String,
        migrations: List<ArchiveMigration> = emptyList(),
        targetVersion: Int = SCHEMA_VERSION,
    ): ArchiveDecodeResult {
        val root: JsonElement = try {
            json.parseToJsonElement(text)
        } catch (e: SerializationException) {
            return ArchiveDecodeResult.Corrupt("结构坏 JSON：${e.message}")
        }
        val obj = root as? JsonObject ?: return ArchiveDecodeResult.Corrupt("根节点不是对象")
        val schema = obj.stringField("schema") ?: return ArchiveDecodeResult.Corrupt("缺少 schema 字段")
        if (schema != SCHEMA) return ArchiveDecodeResult.Corrupt("schema 应为 $SCHEMA，实际 $schema")
        val version = obj.intField("schemaVersion") ?: return ArchiveDecodeResult.Corrupt("schemaVersion 缺失或非整数")
        if (version > targetVersion) return ArchiveDecodeResult.TooNew(version, targetVersion)
        if (version < 1) return ArchiveDecodeResult.Corrupt("schemaVersion 非正：$version")
        val storeRevision = obj.intField("storeRevision") ?: return ArchiveDecodeResult.Corrupt("storeRevision 缺失或非整数")
        if (storeRevision <= 0) return ArchiveDecodeResult.Corrupt("storeRevision 非正：$storeRevision")
        if (obj.longField("updatedAtEpochMs") == null) return ArchiveDecodeResult.Corrupt("updatedAtEpochMs 缺失或非整数")
        val storedDigest = obj.stringField("digest") ?: return ArchiveDecodeResult.Corrupt("缺少 digest 字段")
        val documentElement = obj["document"] as? JsonObject ?: return ArchiveDecodeResult.Corrupt("缺少 document 对象")

        // ① 完整性：先按原字节语义复核摘要（迁移之前——摘要是针对落盘时的文档体计算的）
        val recomputed = documentDigest(documentElement)
        if (!recomputed.equals(storedDigest, ignoreCase = true)) {
            return ArchiveDecodeResult.Corrupt("信封摘要不符（存储损坏或被改动）")
        }

        // ② 迁移：逐级升版（v1 为首个版本，通常零步）
        var current = version
        var migrated = documentElement
        val applied = mutableListOf<String>()
        while (current < targetVersion) {
            val step = migrations.firstOrNull { it.fromVersion == current }
                ?: return ArchiveDecodeResult.Corrupt("schemaVersion $current 无迁移路径至 $targetVersion")
            migrated = try {
                step.migrate(migrated)
            } catch (e: Exception) {
                return ArchiveDecodeResult.Corrupt("迁移 $current → ${step.toVersion} 失败：${e.message}")
            }
            if (step.toVersion <= current) return ArchiveDecodeResult.Corrupt("迁移步 $current → ${step.toVersion} 不前进")
            applied += "$current → ${step.toVersion}"
            current = step.toVersion
        }

        // ③ 记录级类型化解码：逐条解码，单条失败（未知枚举 / 读数不变量破坏 / 结构不符）只排除该条，
        //    不连坐整份文档（DC-028 §8 记录级排除）
        val rejected = mutableListOf<ConsistencyIssue>()
        val entries = mutableListOf<DeviceArchiveEntry>()
        val observations = mutableListOf<DeviceObservation>()
        val entriesElement = migrated["entries"] as? JsonArray ?: return ArchiveDecodeResult.Corrupt("document.entries 缺失或不是数组")
        val observationsElement = migrated["observations"] as? JsonArray ?: return ArchiveDecodeResult.Corrupt("document.observations 缺失或不是数组")
        for ((index, element) in entriesElement.withIndex()) {
            val obj = element as? JsonObject
            if (obj == null) {
                rejected += ConsistencyIssue("entries[$index]", "不是对象")
                continue
            }
            val entry = try {
                json.decodeFromJsonElement(DeviceArchiveEntry.serializer(), obj)
            } catch (e: SerializationException) {
                rejected += ConsistencyIssue(obj.stringField("entryId") ?: "entries[$index]", "结构不符：${e.message}")
                null
            } catch (e: IllegalArgumentException) {
                rejected += ConsistencyIssue(obj.stringField("entryId") ?: "entries[$index]", "读数不变量被破坏：${e.message}")
                null
            } ?: continue
            // 记录摘要按原始 JSON 树复核（contentDigest 置空）：条目内新增未知字段（前向兼容）不会误判为损坏
            val digestElement = JsonObject(obj + ("contentDigest" to JsonPrimitive("")))
            if (entry.contentDigest != sha256Hex(json.encodeToString(JsonObject.serializer(), digestElement))) {
                rejected += ConsistencyIssue(entry.entryId, "contentDigest 不符")
            } else {
                entries += entry
            }
        }
        for ((index, element) in observationsElement.withIndex()) {
            val obj = element as? JsonObject
            if (obj == null) {
                rejected += ConsistencyIssue("observations[$index]", "不是对象")
                continue
            }
            val observation = try {
                json.decodeFromJsonElement(DeviceObservation.serializer(), obj)
            } catch (e: SerializationException) {
                rejected += ConsistencyIssue(obj.stringField("observationId") ?: "observations[$index]", "结构不符：${e.message}")
                null
            } catch (e: IllegalArgumentException) {
                rejected += ConsistencyIssue(obj.stringField("observationId") ?: "observations[$index]", "读数不变量被破坏：${e.message}")
                null
            } ?: continue
            observations += observation
        }
        return ArchiveDecodeResult.Decoded(DeviceArchiveDocument(entries, observations), storeRevision, applied, rejected)
    }

    /** 文档体摘要（写入侧）。 */
    fun documentDigest(document: DeviceArchiveDocument): String = sha256Hex(json.encodeToString(document))

    /** 文档体摘要（读取侧：对解析后的 JSON 树按同一规范重编码）。 */
    private fun documentDigest(element: JsonObject): String =
        sha256Hex(json.encodeToString(JsonObject.serializer(), element))

    /** 条目内容摘要：其余字段规范 JSON 的 SHA-256（`contentDigest` 置空后计算）。 */
    fun entryDigest(entry: DeviceArchiveEntry): String = sha256Hex(json.encodeToString(entry.copy(contentDigest = "")))

    /** 登记内容指纹：观测读数（剔除 id / 时间 / 归属）+ 型号档案稳定读数的摘要（同进程去重依据）。 */
    fun observationFingerprint(obs: DeviceObservation, stableFingerprintInput: String): String = sha256Hex(
        json.encodeToString(obs.copy(observationId = "", entryId = "", observedAtEpochMs = 0L)) + "#" + stableFingerprintInput,
    )

    /** 观测 id：SHA-256(entryId|deviceDigest|observedAtEpochMs|apiLevel|provenance) 前 16 位（含归属，跨档案不碰撞）。 */
    fun observationId(entryId: String, deviceDigest: String, observedAtEpochMs: Long, apiLevel: Int?, provenance: ArchiveProvenance): String =
        sha256Hex("$entryId|$deviceDigest|$observedAtEpochMs|$apiLevel|${provenance.name}").take(16)

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun JsonObject.stringField(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.intField(name: String): Int? =
        (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toIntOrNull()

    private fun JsonObject.longField(name: String): Long? =
        (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toLongOrNull()
}
