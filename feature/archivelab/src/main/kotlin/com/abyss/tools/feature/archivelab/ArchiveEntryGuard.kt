package com.abyss.tools.feature.archivelab

import java.nio.file.Paths

/**
 * 条目安全闸（纯 JVM）：解压前对整份清单做一次判定，任一条目不安全即整档拒绝。
 *
 * 两类判定，全部 fail-closed：
 *  1. **Zip Slip**：条目名含 `..` 路径段 / 以 `/` 开头 / 含反斜杠 / 含空字符 /
 *     规范化后落在解压目录之外 → 整档拒绝（不是跳过该条目）；
 *  2. **解压炸弹**：条目数、单条目解压体积、解压总体积、压缩比四道上限，
 *     任一超限即拒绝。声明大小可以造假，所以这里只是预检，真正写盘的每个
 *     字节仍由 [ExtractBudget] 在运行期兜底。
 *
 * 符号链接 / 硬链接 / 设备节点条目不写出（跳过），但如实计数。
 */
object ArchiveEntryGuard {

    /** 条目数上限（文件与目录都计）。 */
    const val MAX_ENTRIES: Int = 2000

    /** 单条目解压体积上限：512 MB。 */
    const val MAX_ENTRY_BYTES: Long = 512L * 1024 * 1024

    /** 解压总体积上限：2 GB。 */
    const val MAX_TOTAL_BYTES: Long = 2L * 1024 * 1024 * 1024

    /** 压缩比上限：超过即判为疑似解压炸弹。 */
    const val MAX_COMPRESSION_RATIO: Double = 100.0

    /**
     * 压缩比判定的最小条目体积 = 总量上限 / 条目数上限（约 1 MiB）。
     *
     * 为什么需要下限：几十 KB 的全零文本文件压缩比轻松破百，却对炸弹风险
     * 毫无贡献。小于该下限的条目即使全部入档，总体积也不会超过总量上限，
     * 所以下限不削弱任何一防炸弹能力，只避免误伤正常压缩包。
     */
    val RATIO_FLOOR_BYTES: Long = MAX_TOTAL_BYTES / MAX_ENTRIES

    /**
     * xz / 7z 解码字典内存上限的封顶值（KiB）：防「声明超大字典」的内存放大攻击。
     * 实际生效的上限见 [decoderMemoryLimitKiB]（随运行时堆大小收紧）。
     */
    const val DECODER_MEMORY_LIMIT_KIB: Int = 256 * 1024

    /**
     * 实际生效的解码字典内存上限（KiB）：不超过运行时最大堆的四分之一，且封顶
     * [DECODER_MEMORY_LIMIT_KIB]。手机堆普遍比桌面 JVM 小，固定 256 MiB 在小堆
     * 设备上会把一次解码变成 OOM，所以按堆收紧；纯 JVM 单测里同样可预期。
     */
    fun decoderMemoryLimitKiB(): Int =
        (Runtime.getRuntime().maxMemory() / 4L / 1024L).toInt().coerceAtMost(DECODER_MEMORY_LIMIT_KIB)

    /** Zip Slip 的具体形态（结构化原因，页面与单测按它分支，不解析文案）。 */
    enum class ZipSlipKind {
        PARENT_SEGMENT,
        ABSOLUTE_PATH,
        BACKSLASH,
        NUL_CHAR,
        ESCAPES_TARGET,
        EMPTY_NAME,
    }

    /** 单条目名的判定结果。 */
    sealed interface NameCheck {
        /** 可写出：[relativePath] 是解压目录内的相对路径（`/` 分隔，无 `..`）；空串表示目标目录自身。 */
        data class Safe(val relativePath: String, val isDirectory: Boolean) : NameCheck

        /** 整档拒绝。 */
        data class Rejected(val reason: RejectReason) : NameCheck
    }

    /** 结构化拒绝原因：稳定 [code] + 可选的 Zip Slip 细分 + 人话 [message]。 */
    data class RejectReason(
        val code: ArchiveLabException.Code,
        val detail: String,
        val zipSlip: ZipSlipKind? = null,
        val entryName: String? = null,
    ) {
        /** 直接上屏的人话原因。 */
        val message: String
            get() = when (zipSlip) {
                ZipSlipKind.PARENT_SEGMENT ->
                    "条目「${quote(entryName)}」含 .. 路径段，疑似路径穿越攻击（Zip Slip），已拒绝整个压缩包"

                ZipSlipKind.ABSOLUTE_PATH ->
                    "条目「${quote(entryName)}」以 / 开头（绝对路径），疑似路径穿越攻击（Zip Slip），已拒绝整个压缩包"

                ZipSlipKind.BACKSLASH ->
                    "条目「${quote(entryName)}」含反斜杠，路径分隔符有歧义，已拒绝整个压缩包"

                ZipSlipKind.NUL_CHAR ->
                    "有条目名含不可见的空字符，压缩包结构异常，已拒绝整个压缩包"

                ZipSlipKind.ESCAPES_TARGET ->
                    "条目「${quote(entryName)}」规范化后落在解压目录之外，已拒绝整个压缩包"

                ZipSlipKind.EMPTY_NAME ->
                    "有空名字的条目，压缩包结构异常，已拒绝整个压缩包"

                null -> detail
            }
    }

    /** 通过判定、待写出的条目。 */
    data class PlannedEntry(
        val name: String,
        val relativePath: String,
        val isDirectory: Boolean,
    )

    /**
     * 整档判定结果。
     *
     * [accepted] 为 false 时 [rejection] 必非空，调用方不得开始解压。
     */
    data class GuardVerdict(
        val planned: List<PlannedEntry>,
        val rejection: RejectReason?,
        val skippedLinks: Int,
        val skippedSpecial: Int,
        val declaredTotalBytes: Long,
        val unknownSizeEntries: Int,
        val maxRatio: Double?,
        val requiresPassword: Boolean,
    ) {
        val accepted: Boolean
            get() = rejection == null
    }

    /** 对整份条目清单做预检：路径安全 → 条目数 → 单条目体积 → 总体积 → 压缩比。 */
    fun verify(entries: List<ArchiveEntryInfo>): GuardVerdict {
        val planned = ArrayList<PlannedEntry>(entries.size)
        var skippedLinks = 0
        var skippedSpecial = 0
        var requiresPassword = false

        for (entry in entries) {
            requiresPassword = requiresPassword || entry.encrypted
            when (entry.kind) {
                EntryKind.SYMBOLIC_LINK, EntryKind.HARD_LINK -> {
                    skippedLinks++
                    continue
                }

                EntryKind.SPECIAL -> {
                    skippedSpecial++
                    continue
                }

                EntryKind.REGULAR, EntryKind.DIRECTORY -> Unit
            }
            when (val check = checkName(entry.name, entry.isDirectory)) {
                is NameCheck.Rejected -> return verdictOf(
                    planned = emptyList(),
                    rejection = check.reason,
                    skippedLinks = skippedLinks,
                    skippedSpecial = skippedSpecial,
                    requiresPassword = requiresPassword,
                )

                is NameCheck.Safe ->
                    if (check.relativePath.isNotEmpty()) {
                        planned += PlannedEntry(
                            name = entry.name,
                            relativePath = check.relativePath,
                            isDirectory = check.isDirectory,
                        )
                    }
            }
        }

        if (entries.size > MAX_ENTRIES) {
            return rejectAll(
                ArchiveLabException.Code.TOO_MANY_ENTRIES,
                "条目数 ${entries.size} 超过上限 $MAX_ENTRIES，已拒绝解压（防解压炸弹）",
                requiresPassword,
            )
        }

        var total = 0L
        var unknown = 0
        var maxRatio: Double? = null
        for (entry in entries) {
            if (entry.kind != EntryKind.REGULAR) continue
            if (entry.size < 0) {
                unknown++
                continue
            }
            if (entry.size > MAX_ENTRY_BYTES) {
                return rejectAll(
                    ArchiveLabException.Code.ENTRY_TOO_LARGE,
                    "条目「${quote(entry.name)}」解压后 ${ByteFormat.format(entry.size)}，" +
                        "超过单条目上限 ${ByteFormat.format(MAX_ENTRY_BYTES)}，已拒绝解压",
                    requiresPassword,
                )
            }
            total = saturatedAdd(total, entry.size)
            if (total > MAX_TOTAL_BYTES) {
                return rejectAll(
                    ArchiveLabException.Code.TOTAL_TOO_LARGE,
                    "解压总量 ${ByteFormat.format(total)} 超过上限 " +
                        "${ByteFormat.format(MAX_TOTAL_BYTES)}，已拒绝解压（防解压炸弹）",
                    requiresPassword,
                )
            }
            // 压缩比只对达到下限体积的条目判定（见 RATIO_FLOOR_BYTES 注释）。
            if (entry.size >= RATIO_FLOOR_BYTES && entry.compressedSize == 0L) {
                return rejectAll(
                    ArchiveLabException.Code.SUSPICIOUS_RATIO,
                    "条目「${quote(entry.name)}」解压后 ${ByteFormat.format(entry.size)} 而压缩后体积为 0，" +
                        "疑似解压炸弹，已拒绝解压",
                    requiresPassword,
                )
            }
            val ratio = compressionRatio(entry.size, entry.compressedSize)
            if (ratio != null && entry.size >= RATIO_FLOOR_BYTES) {
                if (ratio > (maxRatio ?: 0.0)) maxRatio = ratio
                if (ratio > MAX_COMPRESSION_RATIO) {
                    return rejectAll(
                        ArchiveLabException.Code.SUSPICIOUS_RATIO,
                        "条目「${quote(entry.name)}」压缩比 ${ByteFormat.ratio(ratio)} 超过上限 " +
                            "${ByteFormat.ratio(MAX_COMPRESSION_RATIO)}，疑似解压炸弹，已拒绝解压",
                        requiresPassword,
                    )
                }
            }
        }

        return GuardVerdict(
            planned = planned,
            rejection = null,
            skippedLinks = skippedLinks,
            skippedSpecial = skippedSpecial,
            declaredTotalBytes = total,
            unknownSizeEntries = unknown,
            maxRatio = maxRatio,
            requiresPassword = requiresPassword,
        )
    }

    /**
     * 单条目名判定。目录条目以 `/` 结尾（或读取器已判定为目录）；`./` 与 `.`
     * 这类指向目标目录自身的目录条目视为空操作。
     */
    fun checkName(rawName: String, isDirectoryEntry: Boolean): NameCheck {
        if (rawName.isEmpty()) return rejected(ZipSlipKind.EMPTY_NAME, rawName)
        if (rawName.indexOf('\u0000') >= 0) return rejected(ZipSlipKind.NUL_CHAR, rawName)
        if (rawName.indexOf('\\') >= 0) return rejected(ZipSlipKind.BACKSLASH, rawName)

        // 绝对路径判定要在剥尾部斜杠之前做：条目名 "/" 本身就是以 / 开头。
        if (rawName.startsWith('/')) return rejected(ZipSlipKind.ABSOLUTE_PATH, rawName)
        val body = rawName.trimEnd('/')

        val segments = body.split('/')
        if (segments.any { it == ".." }) return rejected(ZipSlipKind.PARENT_SEGMENT, rawName)

        val relative = segments.filter { it.isNotEmpty() && it != "." }.joinToString("/")
        if (relative.isEmpty()) {
            return if (isDirectoryEntry || rawName.endsWith("/")) {
                NameCheck.Safe(relativePath = "", isDirectory = true)
            } else {
                rejected(ZipSlipKind.EMPTY_NAME, rawName)
            }
        }

        // 兜底不变式：即便上面的规则被后人改坏，规范化后的真实路径也绝不允许
        // 落在目标目录之外（独立于具体规则的第二道防线）。
        val escaped = !resolveInsideRoot(relative)
        if (escaped) return rejected(ZipSlipKind.ESCAPES_TARGET, rawName)

        return NameCheck.Safe(relativePath = relative, isDirectory = isDirectoryEntry || rawName.endsWith("/"))
    }

    /** 压缩比 = 解压后 / 压缩后；任一大小未知或压缩后为 0 时无法计算，返回 null。 */
    fun compressionRatio(size: Long, compressedSize: Long): Double? {
        if (size < 0 || compressedSize <= 0) return null
        return size.toDouble() / compressedSize.toDouble()
    }

    private fun resolveInsideRoot(relative: String): Boolean {
        val root = Paths.get("").toAbsolutePath().normalize()
        val resolved = root.resolve(relative).normalize()
        return resolved != root && resolved.startsWith(root)
    }

    private fun saturatedAdd(current: Long, add: Long): Long {
        val sum = current + add
        return if (sum < 0) Long.MAX_VALUE else sum
    }

    private fun rejected(kind: ZipSlipKind, name: String): NameCheck.Rejected = NameCheck.Rejected(
        RejectReason(
            code = ArchiveLabException.Code.PATH_UNSAFE,
            zipSlip = kind,
            entryName = name,
            detail = "",
        ),
    )

    private fun rejectAll(code: ArchiveLabException.Code, detail: String, requiresPassword: Boolean): GuardVerdict =
        verdictOf(
            planned = emptyList(),
            rejection = RejectReason(code = code, detail = detail),
            skippedLinks = 0,
            skippedSpecial = 0,
            requiresPassword = requiresPassword,
        )

    private fun verdictOf(
        planned: List<PlannedEntry>,
        rejection: RejectReason?,
        skippedLinks: Int,
        skippedSpecial: Int,
        requiresPassword: Boolean,
    ): GuardVerdict = GuardVerdict(
        planned = planned,
        rejection = rejection,
        skippedLinks = skippedLinks,
        skippedSpecial = skippedSpecial,
        declaredTotalBytes = 0L,
        unknownSizeEntries = 0,
        maxRatio = null,
        requiresPassword = requiresPassword,
    )

    /** 上屏用的条目名：过长时截断，避免一条恶意超长名字撑爆横幅。 */
    private fun quote(name: String?): String {
        val value = name ?: ""
        return if (value.length > 80) value.take(80) + "…" else value
    }
}
