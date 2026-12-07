package com.abyss.tools.core.common.background

/**
 * N-BG-008 §5.1 · PKGM 头部快速分类（纯 JVM，零 Android 依赖）。
 *
 * 与 [PkgmContract.decode] 同口径的头域判定（magicLen ∈ [8,64] / `PKGM`
 * 魔数 / 版本 ASCII 数字），但**只做分类，不代替全量契约校验**：
 *  - 扫描阶段每个候选只读 [PROBE_BYTES]（32）字节，分类成功 ≠ 契约通过；
 *  - 版本域可读部分必须全为 ASCII 数字；完整域超出探读窗口时不猜格式，
 *    标记 `needsFullDecode` 交由预览阶段 [PkgmContract.decode] 定夺
 *    （FR-006 / 风险登记「PKGM 版本演进」条）；
 *  - entryCount 域仅在探读窗口内完整可读时提取（伪代码口径
 *    `4 + L + 4 ≤ head.size`），否则返回 null（不读不足的字节、
 *    不静默截断）。
 *
 * 真实样本头（`3422426571.mpkg`，附录 A）：
 * `08 00 00 00 50 4B 47 4D 30 30 31 39 3F 00 00 00`
 * = magicLen 8 / `PKGM` / `0019` / entryCount 63。
 */
object MpkgSignature {

    /** 容器魔数（与 [PkgmContract.MAGIC] 同值）。 */
    const val MAGIC = "PKGM"

    /** magicLen 域下限（`PKGM` + 4 位版本）。 */
    const val MAGIC_LEN_MIN = 8

    /** magicLen 域上限（与 [PkgmContract.decode] 同口径）。 */
    const val MAGIC_LEN_MAX = 64

    /** 扫描阶段头部探读长度（与 SourceResolver.HEAD_BYTES 同值）。 */
    const val PROBE_BYTES = 32

    /**
     * 疑似 PKGM 头（FR-006）：
     *  1. head ≥ 8 字节（magicLen 域 + 魔数域可读）；
     *  2. magicLen ∈ [8, 64]；
     *  3. head[4..7] == "PKGM"；
     *  4. 版本域（head[8 .. 4+L)）**可读部分**全为 ASCII 数字
     *     （完整校验由契约解码承担）。
     *
     * true = 疑似 PKGM；false = 不命中（绝不代表「不是包」）。
     */
    fun isPkgmHead(head: ByteArray): Boolean {
        if (head.size < 8) return false
        val len = u32le(head, 0)
        if (len < MAGIC_LEN_MIN || len > MAGIC_LEN_MAX) return false
        for (i in 0 until MAGIC.length) {
            if (head[4 + i] != MAGIC[i].code.toByte()) return false
        }
        val versionEnd = minOf(4 + len.toInt(), head.size)
        for (i in 8 until versionEnd) {
            val c = head[i].toInt() and 0xFF
            if (c < '0'.code || c > '9'.code) return false
        }
        return true
    }

    /**
     * 版本号（如 "0019"，仅展示，不做行为分支）：
     * 版本域完整落在探读窗口内才返回，否则 null（不猜）。
     */
    fun pkgmVersion(head: ByteArray): String? {
        if (head.size < 8) return null
        val len = u32le(head, 0)
        if (len < MAGIC_LEN_MIN || len > MAGIC_LEN_MAX) return null
        if (head.size < 4 + len) return null
        return String(head, 8, (len - MAGIC.length).toInt(), Charsets.US_ASCII)
    }

    /**
     * 条目数（扫描列表徽标数据）：entryCount 域完整落在探读窗口内
     * （`4 + L + 4 ≤ head.size`）且在 [1, MAX_ENTRIES] 内才返回，
     * 否则 null（待校验语义，由预览阶段契约解码定夺）。
     */
    fun pkgmEntryCount(head: ByteArray): Int? {
        if (head.size < 8) return null
        val len = u32le(head, 0)
        if (len < MAGIC_LEN_MIN || len > MAGIC_LEN_MAX) return null
        val domainStart = 4 + len.toInt()
        if (domainStart + 4 > head.size) return null
        val count = u32le(head, domainStart)
        return if (count in 1..PkgmContract.MAX_ENTRIES.toLong()) count.toInt() else null
    }

    /**
     * 32 字节探读窗口不足以覆盖 entryCount 域（`4 + L + 4 > head.size`）
     * → true：扫描列表标「待校验」，预览时由 [PkgmContract.decode] 定夺。
     */
    fun needsFullDecode(head: ByteArray): Boolean {
        if (!isPkgmHead(head)) return false
        val len = u32le(head, 0)
        return 4 + len + 4 > head.size
    }

    // ── 内部工具 ─────────────────────────────────────────────────────

    private fun u32le(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}
