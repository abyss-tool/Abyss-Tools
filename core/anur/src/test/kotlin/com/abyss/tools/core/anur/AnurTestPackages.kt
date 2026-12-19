package com.abyss.tools.core.anur

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.EdDSAPrivateKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPrivateKeySpec

/**
 * 测试用的作者身份。种子是公开的固定值，任何人都能复算出同一对密钥 ——
 * 它和真实模块的密钥没有任何关系，只用来验证「签名链路本身对不对」。
 */
class AnurTestAuthor(hexSeed: String = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff") {
    val seed: ByteArray = ByteArray(32) { i -> hexSeed.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    private val curve = EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)!!
    private val keySpec = EdDSAPrivateKeySpec(seed, curve)
    private val privateKey = EdDSAPrivateKey(keySpec)

    /** 原始 32 字节公钥的 Base64（公钥的编码就是基点倍数 A 的 32 字节压缩形式）。 */
    val keyBase64: String = java.util.Base64.getEncoder().encodeToString(keySpec.a.toByteArray())

    /** 清单里的写法。 */
    val manifestKey: String get() = AnurSpec.AUTHOR_KEY_PREFIX + keyBase64

    fun sign(payload: ByteArray): ByteArray {
        val engine = EdDSAEngine()
        engine.initSign(privateKey)
        engine.update(payload)
        return engine.sign()
    }
}

/** 一个 ZIP 条目（测试构造用）。 */
class ZEntry(val name: String, val bytes: ByteArray, val stored: Boolean = false)

/**
 * 测试用的 .anur 构造器。和 tools/anur_tool.py 做同样的事，但故意不经过生产代码 ——
 * 生产代码要防的就是「别人打出来的包」，所以测试不能用它自己产出的东西喂自己。
 */
object AnurTestPackages {

    val AUTHOR = AnurTestAuthor()
    val OTHER_AUTHOR = AnurTestAuthor("ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff")

    fun crc(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    fun json(block: JsonObjectBuilder.() -> Unit): ByteArray =
        buildJsonObject(block).toString().toByteArray(Charsets.UTF_8)

    /** 从 JSON 文本构造一个值（测试里写嵌套结构更顺手）。 */
    fun j(text: String): JsonElement = Json.parseToJsonElement(text)

    /** 从 JSON 文本构造对象（参数覆盖层用）。 */
    fun o(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    fun a(vararg items: String): JsonArray = JsonArray(items.map(::JsonPrimitive))

    fun text(value: String): JsonPrimitive = JsonPrimitive(value)

    /** 一份各项都合法的基础清单，测试按需覆盖字段。 */
    fun manifest(overrides: Map<String, JsonElement> = emptyMap(), drop: Set<String> = emptySet()): ByteArray {
        val full = json {
            put("spec", 1)
            put("id", "com.example.toy.demo")
            put("name", "演示模块")
            put("version", "1.0.0")
            put("kind", "toy")
            put("runtime", "rhino")
            put("entry", "main.js")
            put("capabilities", JsonArray(listOf(JsonPrimitive("ui.toast"), JsonPrimitive("ui.haptic"))))
            put("triggers", JsonArray(listOf(JsonPrimitive("manual"))))
            put(
                "author",
                buildJsonObject {
                    put("name", "测试作者")
                    put("key", AUTHOR.manifestKey)
                },
            )
            put(
                "params",
                buildJsonObject {
                    put(
                        "speed",
                        buildJsonObject {
                            put("type", "int")
                            put("label", "速度")
                            put("default", 5)
                            put("min", 1)
                            put("max", 10)
                            put("step", 1)
                        },
                    )
                    put(
                        "mode",
                        buildJsonObject {
                            put("type", "enum")
                            put("values", JsonArray(listOf(JsonPrimitive("calm"), JsonPrimitive("chaos"))))
                            put("default", "calm")
                        },
                    )
                    put("enabled", buildJsonObject { put("type", "bool"); put("default", true) })
                },
            )
            put(
                "faces",
                JsonArray(
                    listOf(
                        buildJsonObject {
                            put("id", "main")
                            put("mode", "session")
                            put("entry", "main.js")
                        },
                        buildJsonObject {
                            put("id", "quick")
                            put("mode", "action")
                            put("label", "快跑")
                            put("entry", "actions/quick.js")
                            put("params", buildJsonObject { put("speed", 9) })
                        },
                    ),
                ),
            )
            overrides.forEach { (k, v) -> put(k, v) }
        }
        val merged = JsonObject(Json.parseToJsonElement(String(full, Charsets.UTF_8)).jsonObject + overrides)
        return JsonObject(merged.filterKeys { it !in drop }).toString().toByteArray(Charsets.UTF_8)
    }

    val MAIN_JS = "anur.log('info', 'hello'); anur.self = { ready: true };".toByteArray()
    val QUICK_JS = "anur.ui.toast({ text: 'quick' });".toByteArray()

    /** `META-INF/hashes.sha256`（sha256sum 格式，按路径排序）。 */
    fun hashes(files: Map<String, ByteArray>): ByteArray =
        (files.entries.sortedBy { it.key }.joinToString("\n") { (path, bytes) -> "${AnurHashes.sha256Hex(bytes)}  $path" } + "\n")
            .toByteArray(Charsets.UTF_8)

    fun signature(manifest: ByteArray, hashes: ByteArray, author: AnurTestAuthor = AUTHOR): ByteArray =
        author.sign(AnurHashes.signaturePayload(manifest, hashes))

    /**
     * 打一个完整的包。默认带哈希清单与签名；测试可以传 [rawHashes] / [rawSignature]
     * 来构造「被动手脚」的包。
     */
    fun build(
        manifest: ByteArray,
        extra: List<ZEntry> = listOf(ZEntry("main.js", MAIN_JS), ZEntry("actions/quick.js", QUICK_JS)),
        comment: String = AnurSpec.ZIP_COMMENT,
        withHashes: Boolean = true,
        rawHashes: ByteArray? = null,
        rawSignature: ByteArray? = null,
        skipSignature: Boolean = false,
        author: AnurTestAuthor = AUTHOR,
        manifestFirst: Boolean = true,
        manifestStored: Boolean = true,
    ): ByteArray {
        val content = listOf(ZEntry(AnurSpec.MANIFEST_ENTRY, manifest, stored = manifestStored)) + extra
        val hashes = rawHashes ?: hashes(content.associate { it.name to it.bytes })
        val entries = ArrayList<ZEntry>()
        if (manifestFirst) {
            entries.add(content.first())
            entries.addAll(extra)
        } else {
            entries.addAll(extra)
            entries.add(content.first())
        }
        if (withHashes) entries.add(ZEntry(AnurSpec.HASHES_ENTRY, hashes))
        if (!skipSignature) entries.add(ZEntry(AnurSpec.SIG_ENTRY, rawSignature ?: signature(manifest, hashes, author)))
        return zip(entries, comment)
    }

    fun zip(entries: List<ZEntry>, comment: String? = null): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            comment?.let(zos::setComment)
            entries.forEach { e ->
                val entry = ZipEntry(e.name)
                entry.method = if (e.stored) ZipEntry.STORED else ZipEntry.DEFLATED
                if (e.stored) {
                    entry.size = e.bytes.size.toLong()
                    entry.compressedSize = e.bytes.size.toLong()
                    entry.crc = crc(e.bytes)
                }
                zos.putNextEntry(entry)
                zos.write(e.bytes)
                zos.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    /** 签名一个「真正会写系统状态」的模块：声明 settings.global.write，自带 autoRevert。 */
    fun writerManifest(capabilities: List<String> = listOf("settings.global.write")): ByteArray =
        manifest(
            mapOf(
                "capabilities" to JsonArray(capabilities.map(::text)),
                "autoRevert" to JsonPrimitive(120),
                "triggers" to JsonArray(listOf(JsonPrimitive("manual"))),
            ),
        )

    // ── 手工改 ZIP 结构（构造恶意包） ─────────────────────────────────────

    fun u32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or ((b[off + 3].toLong() and 0xFF) shl 24)

    fun put32(b: ByteArray, off: Int, v: Long) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte()
        b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    fun put16(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    fun findEocd(b: ByteArray): Int {
        var i = b.size - 22
        while (i >= 0) {
            if (u32(b, i) == 0x06054b50L) return i
            i--
        }
        error("no EOCD")
    }

    /** 第 index 个条目的中央目录头偏移。 */
    fun centralOffset(b: ByteArray, index: Int): Int {
        val eocd = findEocd(b)
        var pos = u32(b, eocd + 16).toInt()
        repeat(index) {
            val nameLen = (b[pos + 28].toInt() and 0xFF) or ((b[pos + 29].toInt() and 0xFF) shl 8)
            val extraLen = (b[pos + 30].toInt() and 0xFF) or ((b[pos + 31].toInt() and 0xFF) shl 8)
            val commentLen = (b[pos + 32].toInt() and 0xFF) or ((b[pos + 33].toInt() and 0xFF) shl 8)
            pos += 46 + nameLen + extraLen + commentLen
        }
        return pos
    }

    fun localOffset(b: ByteArray, index: Int): Int = u32(b, centralOffset(b, index) + 42).toInt()

    /** 把某个条目的 Unix 文件类型改成 type（10 = 符号链接），host 改成 Unix。 */
    fun withUnixType(b: ByteArray, index: Int, type: Int): ByteArray {
        val out = b.copyOf()
        val cen = centralOffset(out, index)
        put16(out, cen + 4, 0x0314)
        put32(out, cen + 38, (((type shl 12) or 0x1FF).toLong()) shl 16)
        return out
    }

    fun withGeneralFlags(b: ByteArray, index: Int, flags: Int): ByteArray {
        val out = b.copyOf()
        put16(out, centralOffset(out, index) + 8, flags)
        return out
    }

    fun withMethod(b: ByteArray, index: Int, central: Int, local: Int? = null): ByteArray {
        val out = b.copyOf()
        put16(out, centralOffset(out, index) + 10, central)
        local?.let { put16(out, localOffset(out, index) + 8, it) }
        return out
    }

    fun withCrc(b: ByteArray, index: Int, crc: Long): ByteArray {
        val out = b.copyOf()
        put32(out, centralOffset(out, index) + 16, crc)
        put32(out, localOffset(out, index) + 14, crc)
        return out
    }

    /** 本地文件头里的名字与中央目录不一致（归档被拼接 / 改写过）。 */
    fun withLocalNameCorrupted(b: ByteArray, index: Int): ByteArray {
        val out = b.copyOf()
        val local = localOffset(out, index)
        out[local + 30] = (out[local + 30].toInt() + 1).toByte()
        return out
    }

    fun renameEntry(b: ByteArray, index: Int, newName: String): ByteArray {
        // 简化：只支持等长改名
        val out = b.copyOf()
        val cen = centralOffset(out, index)
        val nameLen = (out[cen + 28].toInt() and 0xFF) or ((out[cen + 29].toInt() and 0xFF) shl 8)
        require(newName.length == nameLen) { "renameEntry 只支持等长改名" }
        newName.toByteArray().copyInto(out, cen + 46)
        val local = localOffset(out, index)
        newName.toByteArray().copyInto(out, local + 30)
        return out
    }

    fun parsed(bytes: ByteArray): JsonObject = Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
}
