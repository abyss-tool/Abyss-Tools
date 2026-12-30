package com.abyss.tools.core.device.identification

/**
 * P9 · `/proc/cpuinfo` 解析内核（N-DPR-001 0.5 FR-013）。
 *
 * 两种布局（合成夹具按公开格式构造，见 CpuinfoParserTest）：
 *  - ARM64：按 `processor : N` 分块，块内 `CPU implementer` / `CPU part` / `CPU architecture`，
 *    尾部 `Hardware`（部分厂商）；
 *  - x86 / x86_64：块内 `vendor_id` / `model name` / `cpu family`。
 *
 * 纪律：只统计、不猜测——无 `processor` 行 → null（调用方按 UNKNOWN 处理）；坏行跳过。
 */
data class CpuinfoResult(
    val coreCount: Int,
    val parts: List<CpuPart>,
    val implementer: String?,
    val vendorId: String?,
    val description: String?,
    val architectureHint: String?,
)

object CpuinfoParser {

    private val KV_LINE = Regex("""^([A-Za-z0-9 _\-]+?)\s*:\s*(.*)$""")
    private const val MAX_SCAN_CHARS = 256 * 1024

    private val PER_BLOCK_KEYS = setOf(
        "cpu implementer", "cpu part", "cpu architecture", "cpu variant", "cpu revision",
        "vendor_id", "model name", "cpu family", "model", "stepping",
    )

    fun parse(raw: String): CpuinfoResult? {
        val text = if (raw.length > MAX_SCAN_CHARS) raw.substring(0, MAX_SCAN_CHARS) else raw
        // 按 "processor" 键切块：每个 processor 行开启一个新块；块内只收核心键。
        // "Hardware" 是 ARM 布局末尾的全局行（不属于任何核心），单独收集。
        val blocks = mutableListOf<Map<String, String>>()
        var current: LinkedHashMap<String, String>? = null
        var hardware: String? = null
        for (line in text.lineSequence()) {
            val m = KV_LINE.matchEntire(line.trim()) ?: continue
            val key = m.groupValues[1].trim().lowercase()
            val value = m.groupValues[2].trim()
            when {
                key == "processor" -> {
                    current = LinkedHashMap()
                    current["processor"] = value
                    blocks += current
                }
                key == "hardware" -> hardware = value.takeIf { it.isNotEmpty() } ?: hardware
                current != null && key in PER_BLOCK_KEYS -> current[key] = value
            }
        }
        if (blocks.isEmpty()) return null

        var implementer: String? = null
        var vendorId: String? = null
        val grouped = LinkedHashMap<Pair<String?, String?>, Int>()
        for (b in blocks) {
            val impl = b["cpu implementer"]?.let(::normalizeHex)
            val part = b["cpu part"]?.let(::normalizeHex)
            if (impl != null && implementer == null) implementer = impl
            if (vendorId == null) vendorId = b["vendor_id"]?.takeIf { it.isNotEmpty() }
            val k = impl to part
            grouped[k] = (grouped[k] ?: 0) + 1
        }
        val parts = grouped.map { (k, n) -> CpuPart(k.first, k.second, n) }
        val description = hardware
            ?: blocks.firstNotNullOfOrNull { b -> b["model name"]?.takeIf { it.isNotEmpty() } }
        val architectureHint = blocks.firstNotNullOfOrNull { b -> b["cpu architecture"]?.takeIf { it.isNotEmpty() } }
        return CpuinfoResult(
            coreCount = blocks.size,
            parts = parts,
            implementer = implementer,
            vendorId = vendorId,
            description = description,
            architectureHint = architectureHint,
        )
    }

    private val HEX_RE = Regex("""^0[xX]([0-9a-fA-F]+)$""")

    /** 规范化十六进制："0x41" / "0x041" → "0x41"；非十六进制原样返回（去空白）。 */
    fun normalizeHex(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val m = HEX_RE.matchEntire(t) ?: return t
        return "0x" + m.groupValues[1].lowercase().trimStart('0').ifEmpty { "0" }
    }
}

/**
 * CPU 部件号 → 核心名（公开的 ARM 架构部件号；**推断**，依据写进 evidence）。
 * 未收录的部件号返回 null（调用方保留原始部件号，不猜名字）。
 */
object CpuCoreNames {

    // ARM 公开部件号（Linux arch/arm64 cputype.h：ARM_CPU_PART_*）；未列出的 32 位-only 核心不在表内。
    private val ARM: Map<String, String> = mapOf(
        "0xd03" to "Cortex-A53", "0xd04" to "Cortex-A35", "0xd05" to "Cortex-A55", "0xd07" to "Cortex-A57",
        "0xd08" to "Cortex-A72", "0xd09" to "Cortex-A73", "0xd0a" to "Cortex-A75", "0xd0b" to "Cortex-A76",
        "0xd0c" to "Neoverse-N1", "0xd0d" to "Cortex-A77", "0xd0e" to "Cortex-A76AE", "0xd40" to "Neoverse-V1",
        "0xd4a" to "Neoverse-E1", "0xd41" to "Cortex-A78",
        "0xd42" to "Cortex-A78AE", "0xd43" to "Cortex-A65", "0xd44" to "Cortex-X1", "0xd46" to "Cortex-A510",
        "0xd47" to "Cortex-A710", "0xd48" to "Cortex-X2", "0xd49" to "Neoverse-N2", "0xd4b" to "Cortex-A78C",
        "0xd4d" to "Cortex-A715", "0xd4e" to "Cortex-X3", "0xd4f" to "Neoverse-V2", "0xd80" to "Cortex-A520",
        "0xd81" to "Cortex-A720", "0xd82" to "Cortex-X4", "0xd85" to "Cortex-X925", "0xd87" to "Cortex-A725",
    )

    // Qualcomm 自定义核心（implementer 0x51）；按公开 cpuinfo 常见值归族，不冒充精确核心名。
    private val QUALCOMM: Map<String, String> = mapOf(
        "0x001" to "Kryo", "0x002" to "Kryo", "0x003" to "Kryo（Cortex-A53 系）", "0x004" to "Kryo（Cortex-A53 系）",
        "0x005" to "Kryo（Cortex-A73 系）", "0x201" to "Kryo Gold（Cortex-A73 系）",
        "0x205" to "Kryo Gold（Cortex-A76 系）", "0x211" to "Kryo Silver（Cortex-A55 系）",
        "0x800" to "Kryo Gold（Cortex-A73 系）", "0x801" to "Kryo Silver（Cortex-A53 系）",
        "0x802" to "Kryo Gold（Cortex-A73/A75 系）", "0x803" to "Kryo Silver（Cortex-A53 系）",
        "0x804" to "Kryo Gold（Cortex-A76 系）", "0x805" to "Kryo Silver（Cortex-A55 系）",
        "0xc00" to "Kryo Gold（Cortex-A76 系）", "0xc01" to "Kryo Silver（Cortex-A55 系）",
    )

    private val SAMSUNG: Map<String, String> = mapOf(
        "0x001" to "Exynos M1", "0x002" to "Exynos M2", "0x003" to "Exynos M3", "0x004" to "Exynos M4", "0x005" to "Exynos M5",
    )

    private val IMPLEMENTER_NAMES: Map<String, String> = mapOf(
        "0x41" to "ARM", "0x51" to "Qualcomm", "0x53" to "Samsung", "0x48" to "HiSilicon", "0x4e" to "NVIDIA",
        "0x61" to "Apple", "0x69" to "Intel", "0x46" to "Fujitsu",
    )

    fun implementerName(implementer: String?): String? = implementer?.let { IMPLEMENTER_NAMES[it] }

    /** 核心名；未收录返回 null。 */
    fun name(implementer: String?, part: String?): String? {
        val p = part?.let(CpuinfoParser::normalizeHex) ?: return null
        return when (implementer?.let(CpuinfoParser::normalizeHex)) {
            "0x41" -> ARM[p]
            "0x51" -> QUALCOMM[p]
            "0x53" -> SAMSUNG[p]
            else -> null
        }
    }

    /** 簇的人话："4× Cortex-A55 + 4× Cortex-A78"；未收录部件保留 "0xd0b" 形态。 */
    fun describe(parts: List<CpuPart>): String = parts.joinToString(" + ") { p ->
        val label = name(p.implementer, p.partCode) ?: p.partCode ?: "?"
        "${p.count}× $label"
    }
}

/** Shell 通道 `id` 输出解析（只读命令，用于展示 Shell 身份；解析失败 → null）。 */
object ShellIdParser {
    private val UID = Regex("""\buid=(\d+)(?:\(([^)]*)\))?""")
    private val CONTEXT = Regex("""\bcontext=(\S+)""")

    fun parse(raw: String): ShellIdentity? {
        val uid = UID.find(raw) ?: return null
        return ShellIdentity(
            uid = uid.groupValues[1].toIntOrNull(),
            name = uid.groups[2]?.value,
            selinuxContext = CONTEXT.find(raw)?.groupValues?.get(1),
        )
    }
}

/** 启动环境属性解析（`ro.boot.*` / `ro.debuggable` 族）。 */
object BootStateParser {

    fun verifiedBootState(raw: String?): VerifiedBootState = when (raw?.trim()?.lowercase()) {
        "green" -> VerifiedBootState.GREEN
        "yellow" -> VerifiedBootState.YELLOW
        "orange" -> VerifiedBootState.ORANGE
        "red" -> VerifiedBootState.RED
        else -> VerifiedBootState.UNKNOWN
    }

    /** "1" / "0" → Boolean；其余 null。 */
    fun flag01(raw: String?): Boolean? = when (raw?.trim()) {
        "1" -> true
        "0" -> false
        else -> null
    }

    fun buildType(raw: String?): BuildType? = when (raw?.trim()?.lowercase()) {
        "user" -> BuildType.USER
        "userdebug" -> BuildType.USERDEBUG
        "eng" -> BuildType.ENG
        else -> null
    }

    fun buildTags(raw: String?): BuildTags? {
        val t = raw?.trim()?.lowercase() ?: return null
        if (t.isEmpty()) return null
        return when {
            t.split(' ').contains("release-keys") -> BuildTags.RELEASE_KEYS
            t.split(' ').contains("test-keys") -> BuildTags.TEST_KEYS
            else -> BuildTags.OTHER
        }
    }
}
