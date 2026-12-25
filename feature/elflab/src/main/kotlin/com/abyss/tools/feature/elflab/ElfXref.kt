package com.abyss.tools.feature.elflab

import java.io.IOException

/**
 * 交叉引用查询（N-ELF-001 FR-006，纯 Kotlin —— 可单测）。
 *
 * 两路证据、如实分列（页面同步声明，绝不混为一谈）：
 *  - **重定位引用**（确定性）：符号在重定位表里被 r_info 引用的全部位置；
 *  - **.text 字面地址扫描**（启发式）：可执行节里 8 字节（64 位）/ 4 字节
 *    （32 位）对齐窗口等于符号 st_value 的命中偏移 —— 明确标注
 *    「启发式，非反汇编」。扫描区段单节封顶 [HEURISTIC_SCAN_CAP_BYTES]。
 */
object ElfXref {

    /** 启发式扫描的单节封顶（大节只扫前 8 MiB，命中数如实展示）。 */
    const val HEURISTIC_SCAN_CAP_BYTES: Long = 8L * 1024 * 1024

    /** 启发式命中数上限（超出截断并在 [heuristicTruncated] 标记）。 */
    const val HEURISTIC_HITS_CAP = 200

    data class Xref(
        val symbol: ElfParser.Symbol,
        /** 定义所在节（UND / ABS / COMMON 或节名）。 */
        val definitionSection: String,
        /** 重定位引用（确定性证据）。 */
        val relocRefs: List<ElfParser.Reloc>,
        /** 启发式命中（可执行节内的文件偏移）。 */
        val heuristicHits: List<Long>,
        val heuristicTruncated: Boolean,
    )

    /** 按名查符号（dynsym 与 symtab 同名都算，先精确匹配后大小写不敏感）。 */
    fun symbolsNamed(file: ElfParser.ElfFile, name: String): List<ElfParser.Symbol> =
        file.symbols.filter { it.name == name }.ifEmpty {
            file.symbols.filter { it.name.equals(name, ignoreCase = true) }
        }

    fun find(
        file: ElfParser.ElfFile,
        symbol: ElfParser.Symbol,
        reader: ElfReader,
        includeHeuristic: Boolean = true,
    ): Xref {
        val relocRefs = file.relocations.filter { it.symbolIndex == symbol.index && it.table == symbol.table }
        val hits = ArrayList<Long>()
        var truncatedHits = false
        if (includeHeuristic && symbol.value != 0L && symbol.sectionIndex != 0) {
            val executable = file.sections.filter { (it.flags and 0x4L) != 0L && it.typeCode == 1L }
            val window = if (file.is64) 8 else 4
            for (section in executable) {
                if (section.name == ".text" || executable.size == 1) {
                    val scanSize = minOf(section.size, HEURISTIC_SCAN_CAP_BYTES)
                    var offset = 0L
                    val chunk = ByteArray(64 * 1024)
                    while (offset < scanSize && !truncatedHits) {
                        val want = minOf(chunk.size.toLong(), scanSize - offset).toInt()
                        val raw = try {
                            reader.readAt(section.offset + offset, want)
                        } catch (error: IOException) {
                            break
                        }
                        if (raw.isEmpty()) break
                        var i = 0
                        while (i + window <= raw.size) {
                            val value = if (file.is64) {
                                var v = 0L
                                for (b in 7 downTo 0) v = (v shl 8) or (raw[i + b].toLong() and 0xff)
                                v
                            } else {
                                var v = 0L
                                for (b in 3 downTo 0) v = (v shl 8) or (raw[i + b].toLong() and 0xff)
                                v
                            }
                            if (value == symbol.value) {
                                hits += section.offset + offset + i
                                if (hits.size >= HEURISTIC_HITS_CAP) {
                                    truncatedHits = true
                                    break
                                }
                            }
                            i += window
                        }
                        offset += raw.size
                    }
                    break // 只扫首个可执行节（.text 语义），其余节字面引用率极低
                }
            }
        }
        return Xref(
            symbol = symbol,
            definitionSection = symbol.sectionName,
            relocRefs = relocRefs,
            heuristicHits = hits,
            heuristicTruncated = truncatedHits,
        )
    }
}
