package com.abyss.tools.core.device.identification

import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.parse.PropParsers
import java.security.MessageDigest

/**
 * P9 · SoC 家族识别（N-DPR-001 0.5 FR-013；**推断**）。
 *
 * 线索优先级：socManufacturer → socModel 形态 → hardware / board / platform 形态。
 * 每条命中的线索都写进 evidence；≥2 条独立线索一致 → 可信度 MEDIUM，单线索 → LOW，无线索 → UNKNOWN。
 * 线索全部来自系统声明值（可被改写），因此结果永远是 INFERRED，不冒充实测。
 */
object SocFamilyRecognizer {

    data class Hints(
        val socManufacturer: String? = null,
        val socModel: String? = null,
        val hardware: String? = null,
        val board: String? = null,
        val platform: String? = null,
    )

    data class Result(val family: SocFamily?, val clues: List<String>)

    private val MANUFACTURER_RULES: List<Pair<Regex, SocFamily>> = listOf(
        Regex("""qualcomm""", RegexOption.IGNORE_CASE) to SocFamily.QUALCOMM_SNAPDRAGON,
        Regex("""mediatek""", RegexOption.IGNORE_CASE) to SocFamily.MEDIATEK,
        Regex("""samsung""", RegexOption.IGNORE_CASE) to SocFamily.SAMSUNG_EXYNOS,
        Regex("""google""", RegexOption.IGNORE_CASE) to SocFamily.GOOGLE_TENSOR,
        Regex("""hisilicon|huawei""", RegexOption.IGNORE_CASE) to SocFamily.HISILICON_KIRIN,
        Regex("""unisoc|spreadtrum""", RegexOption.IGNORE_CASE) to SocFamily.UNISOC,
        Regex("""amlogic""", RegexOption.IGNORE_CASE) to SocFamily.AMLOGIC,
        Regex("""rockchip""", RegexOption.IGNORE_CASE) to SocFamily.ROCKCHIP,
        Regex("""intel""", RegexOption.IGNORE_CASE) to SocFamily.INTEL,
    )

    private val MODEL_RULES: List<Pair<Regex, SocFamily>> = listOf(
        Regex("""^(sm|sdm|qcs|qm)[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.QUALCOMM_SNAPDRAGON,
        Regex("""^(msm|apq)[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.QUALCOMM_SNAPDRAGON,
        Regex("""^mt[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.MEDIATEK,
        Regex("""(exynos|s5e|universal)""", RegexOption.IGNORE_CASE) to SocFamily.SAMSUNG_EXYNOS,
        Regex("""(tensor|zuma|^gs[0-9]{3})""", RegexOption.IGNORE_CASE) to SocFamily.GOOGLE_TENSOR,
        Regex("""(kirin|^hi[0-9]{4}|balong)""", RegexOption.IGNORE_CASE) to SocFamily.HISILICON_KIRIN,
        Regex("""^(ums|uniso|sc|t)[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.UNISOC,
        Regex("""^(s9|a311|a311d)""", RegexOption.IGNORE_CASE) to SocFamily.AMLOGIC,
        Regex("""^rk[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.ROCKCHIP,
    )

    private val HARDWARE_RULES: List<Pair<Regex, SocFamily>> = listOf(
        Regex("""^(ranchu|goldfish)""", RegexOption.IGNORE_CASE) to SocFamily.VIRTUAL,
        Regex("""^(qcom|msm|sm[0-9]|sdm[0-9]|apq)""", RegexOption.IGNORE_CASE) to SocFamily.QUALCOMM_SNAPDRAGON,
        Regex("""^mt[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.MEDIATEK,
        Regex("""(exynos|universal|s5e)""", RegexOption.IGNORE_CASE) to SocFamily.SAMSUNG_EXYNOS,
        Regex("""(zuma|tensor|gs[0-9]{3})""", RegexOption.IGNORE_CASE) to SocFamily.GOOGLE_TENSOR,
        Regex("""(kirin|hi[0-9]{4})""", RegexOption.IGNORE_CASE) to SocFamily.HISILICON_KIRIN,
        Regex("""^ums[0-9]""", RegexOption.IGNORE_CASE) to SocFamily.UNISOC,
    )

    private val VIRTUAL_HW = Regex("""^(ranchu|goldfish)""")

    fun recognize(h: Hints): Result {
        val clues = mutableListOf<String>()
        var family: SocFamily? = null
        fun vote(label: String, value: String?, rules: List<Pair<Regex, SocFamily>>) {
            val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val hit = rules.firstOrNull { it.first.containsMatchIn(v) } ?: return
            clues += "$label=$v→${hit.second.displayName}"
            if (family == null) family = hit.second
        }
        // 虚拟平台线索（ranchu / goldfish）强于 socManufacturer：模拟器会声明 "Google" 这类真实厂商名
        listOf("hardware" to h.hardware, "board" to h.board).forEach { (label, v) ->
            if (v != null && VIRTUAL_HW.containsMatchIn(v)) {
                clues += "$label=$v→${SocFamily.VIRTUAL.displayName}"
                if (family == null) family = SocFamily.VIRTUAL
            }
        }
        vote("socManufacturer", h.socManufacturer, MANUFACTURER_RULES)
        vote("socModel", h.socModel, MODEL_RULES)
        vote("hardware", h.hardware, HARDWARE_RULES)
        vote("board", h.board, HARDWARE_RULES)
        vote("platform", h.platform, HARDWARE_RULES)
        return Result(family, clues)
    }
}

/** GPU 家族识别（GL 字符串 → 家族；**推断**）。 */
object GpuInfoParser {

    fun family(renderer: String?, vendor: String? = null): GpuFamily? {
        val r = renderer?.lowercase() ?: return null
        val v = vendor?.lowercase().orEmpty()
        val both = "$v $r"
        return when {
            both.contains("adreno") -> GpuFamily.ADRENO
            both.contains("mali") -> GpuFamily.MALI
            both.contains("powervr") || both.contains("imagination") -> GpuFamily.POWERVR
            both.contains("xclipse") -> GpuFamily.XCLIPSE
            both.contains("tegra") -> GpuFamily.TEGRA
            both.contains("intel") -> GpuFamily.INTEL
            both.contains("vivante") -> GpuFamily.VIVANTE
            both.contains("swiftshader") || both.contains("emulator") || both.contains("translator") ||
                both.contains("llvmpipe") -> GpuFamily.SOFTWARE_TRANSLATOR
            r.isNotEmpty() -> GpuFamily.OTHER
            else -> null
        }
    }

    fun evidence(renderer: String?, vendor: String?): String? =
        listOfNotNull(vendor?.takeIf { it.isNotBlank() }?.let { "GL_VENDOR=$it" },
            renderer?.takeIf { it.isNotBlank() }?.let { "GL_RENDERER=$it" }).joinToString("; ").ifEmpty { null }
}

/** 模拟器线索（**推断**；多线索一致 → MEDIUM）。 */
object EmulatorHeuristic {

    fun clues(build: BuildReadings, qemuProp: String?): List<String> {
        val c = mutableListOf<String>()
        if (build.hardware?.lowercase() in setOf("ranchu", "goldfish")) c += "hardware=${build.hardware}"
        if (qemuProp?.trim() == "1") c += "ro.kernel.qemu=1"
        val model = build.model?.lowercase().orEmpty()
        if (model.contains("sdk_gphone") || model.contains("emulator") || model.startsWith("sdk")) c += "model=${build.model}"
        val fp = build.fingerprint?.lowercase().orEmpty()
        if (fp.contains("generic") || fp.contains("emulator") || fp.contains("sdk_gphone")) c += "fingerprint 含 generic/emulator/sdk_gphone"
        return c
    }
}

/**
 * 内核版本多源解析（N-DPR-001 0.5 FR-004）：SHELL `uname -r` → RUNTIME `os.version` → LOCAL_FILE `/proc/version`。
 * 全部不可读 → UNKNOWN；多源在场且不一致 → 取优先级最高者 + note（不改值）。
 */
object KernelResolver {

    fun resolve(
        unameRelease: ReadResult?,
        osVersion: ReadResult?,
        procVersion: ReadResult?,
    ): FieldReading<KernelVersion> {
        data class Cand(val k: KernelVersion, val channel: ReadingChannel, val label: String, val order: Int)

        val candidates = buildList {
            (unameRelease as? ReadResult.Ok)?.let { out ->
                PropParsers.parseKernelVersion(out.stdout)?.let { add(Cand(it, ReadingChannel.SHELL, "uname -r", 0)) }
            }
            (osVersion as? ReadResult.Ok)?.let { out ->
                PropParsers.parseKernelVersion(out.stdout)?.let { add(Cand(it, ReadingChannel.RUNTIME, "os.version", 1)) }
            }
            (procVersion as? ReadResult.Ok)?.let { out ->
                parseProcVersion(out.stdout)?.let { add(Cand(it, ReadingChannel.LOCAL_FILE, "/proc/version", 2)) }
            }
        }.sortedBy { it.order }
        if (candidates.isEmpty()) {
            val why = listOfNotNull(
                (unameRelease as? ReadResult.Fail)?.let { "uname -r：${it.reason}" },
                (osVersion as? ReadResult.Fail)?.let { "os.version：${it.reason}" },
                (procVersion as? ReadResult.Fail)?.let { "/proc/version：${it.reason}" },
            ).joinToString("；").ifEmpty { null }
            return FieldReading.unknown(ReadingChannel.NONE, why ?: "无可读来源")
        }
        val best = candidates.first()
        val distinct = candidates.map { it.k }.distinct()
        val note = if (distinct.size > 1) {
            "多源内核读数不一致（${candidates.joinToString(" / ") { it.label }}），以 ${best.label} 为准"
        } else if (best.order > 0) {
            "取自本地 ${best.label}（特权通道读数缺失或不可解析）"
        } else {
            null
        }
        return FieldReading.measured(best.k, best.channel, Confidence.HIGH, evidence = best.k.raw, note = note)
    }

    /** `/proc/version`："Linux version 6.1.75-android13-4 (build@...) ..." → 版本串。 */
    fun parseProcVersion(raw: String): KernelVersion? {
        val m = Regex("""Linux version\s+(\S+)""").find(raw) ?: return null
        return PropParsers.parseKernelVersion(m.groupValues[1])
    }
}

/** 稳定识别键（N-DPR-001 0.5 FR-014）：只取跨 OTA 稳定维度。 */
object IdentityKey {

    fun normalize(s: String): String = s.trim().lowercase().replace(Regex("""\s+"""), " ")

    /**
     * @return SHA-256(norm(manufacturer)|norm(model)|norm(device)|socFamily) 前 16 位十六进制；
     * manufacturer / model / device 任一缺失或 SoC 家族未知 → null（不猜）。
     */
    fun of(manufacturer: String?, model: String?, device: String?, socFamily: SocFamily?): String? {
        val m = manufacturer?.takeIf { it.isNotBlank() } ?: return null
        val md = model?.takeIf { it.isNotBlank() } ?: return null
        val d = device?.takeIf { it.isNotBlank() } ?: return null
        val f = socFamily?.takeIf { it != SocFamily.UNKNOWN } ?: return null
        val raw = listOf(normalize(m), normalize(md), normalize(d), f.name).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }
}
