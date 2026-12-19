package com.abyss.tools.feature.anur

import com.abyss.tools.core.anur.AnurHashes
import com.abyss.tools.core.anur.AnurSpec
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import net.i2p.crypto.eddsa.EdDSAEngine
import net.i2p.crypto.eddsa.EdDSAPrivateKey
import net.i2p.crypto.eddsa.spec.EdDSANamedCurveTable
import net.i2p.crypto.eddsa.spec.EdDSAPrivateKeySpec

/**
 * feature 层测试用的 .anur 构造器（与 core:anur 的测试夹具同构但独立 ——
 * 生产代码防的就是「别人打出来的包」，测试不能用生产代码自己的产物喂自己）。
 * 种子是公开的固定值，只验证签名链路。
 */
object AnurFeaturePkg {

    const val ID = "com.example.toy.demo"

    private val seed = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"
    private val privateKey = EdDSAPrivateKey(
        EdDSAPrivateKeySpec(ByteArray(32) { i -> seed.substring(i * 2, i * 2 + 2).toInt(16).toByte() }, EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)),
    )
    val authorKey: String =
        "ed25519:" + java.util.Base64.getEncoder().encodeToString(
            EdDSAPrivateKeySpec(ByteArray(32) { i -> seed.substring(i * 2, i * 2 + 2).toInt(16).toByte() }, EdDSANamedCurveTable.getByName(EdDSANamedCurveTable.ED_25519)).a.toByteArray(),
        )

    private fun sign(payload: ByteArray): ByteArray {
        val engine = EdDSAEngine()
        engine.initSign(privateKey)
        engine.update(payload)
        return engine.sign()
    }

    /** 会话入口：只注册动作（不订阅 —— 订阅要声明 bus.subscribe，由需要的用例自己给）。 */
    const val MAIN_JS = """
        var seen = null;
        anur.action("quick", function (a) { return "ran:" + a.speed; });
        anur.action("boom", function () { throw new Error("炸了"); });
        anur.action("write", function () { anur.cap("settings.global.write", { key: "mode", value: "night" }); return "wrote"; });
        anur.action("peek", function () { return JSON.stringify(seen); });
    """

    /** 会话入口（带订阅）：总线用例用。 */
    const val BUS_MAIN_JS = """
        var seen = null;
        anur.action("peek", function () { return JSON.stringify(seen); });
        anur.on("tick", function (p) { seen = p; return "ok"; });
    """

    /** 会话入口（顶层调一次 L0 能力）：间隔 / 广播 / 开机触发用例用，跑没跑一眼可见。 */
    const val INTERVAL_MAIN_JS = """anur.cap("ui.toast", { text: "tick" });"""

    /** 清单参数（int + enum）：卡片控件回写与深链 / 卡带参数清洗用例用。 */
    const val PARAMS = """{"level":{"type":"int","label":"档位","min":0,"max":3,"step":1,"default":1},"mode":{"type":"enum","values":["省电","均衡","性能"],"default":"均衡"}}"""

    /** 会话入口（回读当前参数与降级标记）：参数回写 / 降级链用例用。 */
    const val PARAM_MAIN_JS =
        """anur.action("peek", function () { return String(anur.self.params.level) + "|" + anur.self.params.mode; });
anur.action("self", function () { return String(anur.self.degraded) + "|" + String(anur.self.missing) + "|" + String(anur.self.degradeReason) + "|" + String(anur.self.face); });"""

    fun manifest(
        capabilities: List<String> = listOf("ui.toast", "ui.haptic"),
        triggers: List<String> = listOf("manual"),
        autoRevert: Int? = 60,
        selftest: Boolean = false,
        params: String = "",
        ui: String = "",
        fallback: String = "",
        instances: String = "",
    ): ByteArray {
        val json = buildString {
            append("""{"spec":1,"id":"$ID","name":"演示模块","version":"1.0.0","kind":"toy","runtime":"rhino","entry":"main.js",""")
            if (params.isNotEmpty()) append(""""params":$params,""")
            if (ui.isNotEmpty()) append(""""ui":$ui,""")
            if (instances.isNotEmpty()) append(""""instances":$instances,""")
            if (fallback.isNotEmpty()) append(""""fallback":$fallback,""")
            append(""""capabilities":${capabilities.joinToString(",", "[", "]") { "\"$it\"" }},""")
            append(""""triggers":${triggers.joinToString(",", "[", "]") { "\"$it\"" }},""")
            append(""""author":{"name":"测试作者","key":"$authorKey"},""")
            if (autoRevert != null) append(""""autoRevert":$autoRevert,""")
            if (selftest) append(""""selftest":"selftest.js",""")
            append(""""faces":[{"id":"main","mode":"session","entry":"main.js"},{"id":"quick","mode":"action","label":"快跑","entry":"main.js"}]}""")
        }
        return json.toByteArray(Charsets.UTF_8)
    }

    fun selftestJs(): ByteArray = """({ ok: true, checks: [{ name: "读设置", state: "ok" }] });""".toByteArray()

    fun build(manifest: ByteArray, extra: Map<String, ByteArray> = mapOf("main.js" to MAIN_JS.toByteArray())): ByteArray {
        val entries = LinkedHashMap<String, ByteArray>()
        entries[AnurSpec.MANIFEST_ENTRY] = manifest
        entries.putAll(extra)
        val hashes = (entries.entries.sortedBy { it.key }
            .joinToString("\n") { (path, bytes) -> "${AnurHashes.sha256Hex(bytes)}  $path" } + "\n")
            .toByteArray(Charsets.UTF_8)
        val signature = sign(AnurHashes.signaturePayload(manifest, hashes))

        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            fun put(name: String, bytes: ByteArray, stored: Boolean) {
                val entry = ZipEntry(name)
                if (stored) {
                    entry.method = ZipEntry.STORED
                    entry.size = bytes.size.toLong()
                    entry.compressedSize = bytes.size.toLong()
                    val crc = java.util.zip.CRC32().apply { update(bytes) }
                    entry.crc = crc.value
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
            put(AnurSpec.MANIFEST_ENTRY, manifest, stored = true)
            extra.forEach { (name, bytes) -> put(name, bytes, stored = false) }
            put(AnurSpec.HASHES_ENTRY, hashes, stored = false)
            put(AnurSpec.SIG_ENTRY, signature, stored = false)
            zos.setComment(AnurSpec.ZIP_COMMENT)
        }
        return bos.toByteArray()
    }
}
