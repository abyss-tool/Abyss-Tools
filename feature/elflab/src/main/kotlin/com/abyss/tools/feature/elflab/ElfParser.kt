package com.abyss.tools.feature.elflab

import java.io.IOException

/**
 * ELF 静态解析内核（N-ELF-001，纯 Kotlin 零 Android 依赖 —— 可单测，对齐
 * polyglot / archivelab 的纯 JVM 二进制结构解析纪律）。
 *
 * 诚实边界（与规格 `N-ELF-001` §4 同源，页面文案同步声明）：
 *  - 只做**静态检查**：ELF 头 / 节区 / 程序头 / 动态依赖 / 符号 / 重定位 /
 *    交叉引用 —— 不反汇编、不动态 trace、不做任何脱壳行为；
 *  - 坏输入一律 [Result.failure]（fail-closed）：魔数不符 / class 或字节序
 *    非法 / 无节区且无程序头 → 整体拒绝；**局部降级需明示**：节名表越界 →
 *    该节名显示 `<invalid>` 不中止；截断文件 → 解析到截断点前完整结构并置
 *    [ElfFile.truncated]；
 *  - SHT_RELR / SHT_ANDROID_REL(A) / SHF_COMPRESSED 节**如实标注不解析**
 *    （unsupportedRelocations / compressedSections 上报给页面），不猜；
 *  - 偏移读取按需分块（[ElfReader.readAt]），不整文件入内存 —— 64 MiB 以上
 *    的大文件与小区文件同一套路径（启发式 xref 扫描区段有封顶）。
 */

/** 只读随机访问抽象（实现：SAF ParcelFileDescriptor / 单测字节数组）。 */
interface ElfReader {
    /** 总字节数。 */
    val length: Long

    /** 读取 [offset, offset+size)；越界部分按截断语义处理（返回实得字节数）。 */
    @Throws(IOException::class)
    fun readAt(offset: Long, size: Int): ByteArray
}

/** 单测用：字节数组实现。 */
class ByteArrayElfReader(private val data: ByteArray) : ElfReader {
    override val length: Long get() = data.size.toLong()

    override fun readAt(offset: Long, size: Int): ByteArray {
        if (offset < 0 || offset >= data.size) return ByteArray(0)
        val end = minOf(data.size.toLong(), offset + size).toInt()
        return data.copyOfRange(offset.toInt(), end)
    }
}

object ElfParser {

    // ── 常量表（只登记 Android 侧常见的，未登记的如实给编号）────────

    private val ELF_TYPES = mapOf(
        0 to "NONE", 1 to "REL", 2 to "EXEC", 3 to "DYN", 4 to "CORE",
    )

    private val MACHINES = mapOf(
        3 to "x86", 8 to "MIPS", 40 to "ARM", 62 to "x86-64", 183 to "AArch64", 243 to "RISC-V",
    )

    private val OSABIS = mapOf(
        0 to "SYSV", 3 to "Linux", 6 to "Solaris", 9 to "FreeBSD",
    )

    private val SECTION_TYPES = mapOf(
        0L to "NULL", 1L to "PROGBITS", 2L to "SYMTAB", 3L to "STRTAB", 4L to "RELA", 5L to "HASH",
        6L to "DYNAMIC", 7L to "NOTE", 8L to "NOBITS", 9L to "REL", 10L to "SHLIB", 11L to "DYNSYM",
        14L to "INIT_ARRAY", 15L to "FINI_ARRAY", 16L to "PREINIT_ARRAY", 17L to "GROUP",
        18L to "SYMTAB_SHNDX", 0x6ffffff5L to "GNU_ATTRIBUTES", 0x6ffffff6L to "GNU_HASH",
        0x6ffffffdL to "VERDEF", 0x6ffffffeL to "VERNEED", 0x6fffffffL to "VERSYM",
        19L to "RELR", 0x6fffff01L to "ANDROID_REL", 0x6fffff02L to "ANDROID_RELA",
    )

    /** 明示「不解析、如实标注」的重定位节类型（v1 裁决，不猜）。 */
    private val UNSUPPORTED_RELOC_TYPES = setOf(19L, 0x6fffff01L, 0x6fffff02L)

    private val SYM_BINDS = mapOf(0 to "LOCAL", 1 to "GLOBAL", 2 to "WEAK", 10 to "GNU_IFUNC")

    private val SYM_TYPES = mapOf(
        0 to "NOTYPE", 1 to "OBJECT", 2 to "FUNC", 3 to "SECTION", 4 to "FILE", 5 to "COMMON", 6 to "TLS",
    )

    private val PROGRAM_TYPES = mapOf(
        0L to "NULL", 1L to "LOAD", 2L to "DYNAMIC", 3L to "INTERP", 4L to "NOTE",
        6L to "PHDR", 7L to "TLS", 0x6474e550L to "EH_FRAME", 0x6474e551L to "GNU_STACK",
        0x6474e552L to "GNU_RELRO",
    )

    /** AArch64 常见重定位类型（其余如实给编号）。 */
    private val RELOC_TYPES_AARCH64 = mapOf(
        257L to "R_AARCH64_ABS64", 275L to "R_AARCH64_ABS32", 1024L to "R_AARCH64_COPY",
        1025L to "R_AARCH64_GLOB_DAT", 1026L to "R_AARCH64_JUMP_SLOT", 1027L to "R_AARCH64_RELATIVE",
    )

    /** ARM32 常见重定位类型。 */
    private val RELOC_TYPES_ARM = mapOf(
        2L to "R_ARM_ABS32", 17L to "R_ARM_GOT_BREL", 21L to "R_ARM_GLOB_DAT",
        22L to "R_ARM_JUMP_SLOT", 23L to "R_ARM_RELATIVE",
    )

    /** x86-64 常见重定位类型。 */
    private val RELOC_TYPES_X86_64 = mapOf(
        1L to "R_X86_64_64", 6L to "R_X86_64_GLOB_DAT", 7L to "R_X86_64_JUMP_SLOT", 8L to "R_X86_64_RELATIVE",
    )

    private const val PT_LOAD = 1L
    private const val PT_DYNAMIC = 2L
    private const val DT_NULL = 0L
    private const val DT_NEEDED = 1L
    private const val DT_STRTAB = 5L
    private const val DT_SONAME = 14L
    private const val SHT_SYMTAB = 4L
    private const val SHT_DYNSYM = 11L
    private const val SHT_RELA = 4L
    private const val SHT_REL = 9L
    private const val SHF_COMPRESSED = 0x800L
    private const val SHN_UNDEF = 0
    private const val SHN_ABS = 0xfff1
    private const val SHN_COMMON = 0xfff2
    private const val STT_FUNC = 2

    // ── 模型 ────────────────────────────────────────────────────────

    data class Section(
        val index: Int,
        val name: String,
        /** shstrtab 内的名字偏移（命名阶段回填 [name]）。 */
        val nameOffset: Long,
        val typeCode: Long,
        val typeName: String,
        val flags: Long,
        val address: Long,
        val offset: Long,
        val size: Long,
        val link: Int,
        val info: Int,
        val entrySize: Long,
        val compressed: Boolean,
    ) {
        val isSymbolTable: Boolean get() = typeCode == SHT_SYMTAB
        val isDynsym: Boolean get() = typeCode == SHT_DYNSYM
        val isRelocSection: Boolean get() = typeCode == SHT_RELA || typeCode == SHT_REL
    }

    data class Program(
        val typeCode: Long,
        val typeName: String,
        val flags: Long,
        val offset: Long,
        val vaddr: Long,
        val filesz: Long,
        val memsz: Long,
    )

    /** 符号（[table] 区分 dynsym / symtab；[index] 供 xref 关联重定位）。 */
    data class Symbol(
        val table: String,
        val index: Int,
        val name: String,
        val bind: String,
        val type: String,
        val typeCode: Int,
        val value: Long,
        val size: Long,
        val sectionIndex: Int,
        val sectionName: String,
    ) {
        val isFunction: Boolean get() = typeCode == STT_FUNC
    }

    /** 重定位（symbolIndex 经 [table] 与符号表关联；symbolName 已解析）。 */
    data class Reloc(
        val sectionName: String,
        val table: String,
        val offset: Long,
        val typeCode: Long,
        val typeName: String,
        val symbolIndex: Int,
        val symbolName: String?,
        val addend: Long?,
    )

    data class ElfFile(
        val is64: Boolean,
        val littleEndian: Boolean,
        val osabiCode: Int,
        val osabi: String,
        val typeCode: Int,
        val typeName: String,
        val machineCode: Int,
        val machineName: String,
        val entry: Long,
        val flags: Long,
        val sections: List<Section>,
        val programs: List<Program>,
        val symbols: List<Symbol>,
        val relocations: List<Reloc>,
        val needed: List<String>,
        val soname: String?,
        val androidIdent: String?,
        val truncated: Boolean,
        val invalidSectionNames: Boolean,
        /** 明示不解析的重定位节名（SHT_RELR / ANDROID_REL(A)），页面对应标注。 */
        val unsupportedRelocations: List<String>,
        /** SHF_COMPRESSED 节名（v1 不解压，如实标注）。 */
        val compressedSections: List<String>,
    ) {
        val functions: List<Symbol> get() = symbols.filter { it.isFunction }
    }

    // ── 解析入口 ───────────────────────────────────────────────────

    fun parse(reader: ElfReader): Result<ElfFile> = runCatching { parseOrThrow(reader) }

    private fun parseOrThrow(reader: ElfReader): ElfFile {
        val header = reader.readAt(0, 64)
        if (header.size < 16 || header[0] != 0x7f.toByte() || header[1] != 'E'.code.toByte() ||
            header[2] != 'L'.code.toByte() || header[3] != 'F'.code.toByte()
        ) {
            throw IOException("不是 ELF 文件（魔数不符，前四字节 ${header.take(4).joinToString(" ") { (it.toInt() and 0xff).toString(16) }}）")
        }
        val is64 = when (header[4].toInt() and 0xff) {
            1 -> false
            2 -> true
            else -> throw IOException("ELF class 非法：${header[4].toInt() and 0xff}")
        }
        val little = when (header[5].toInt() and 0xff) {
            1 -> true
            2 -> false
            else -> throw IOException("ELF 字节序非法：${header[5].toInt() and 0xff}")
        }
        val osabiCode = header[7].toInt() and 0xff
        val u16 = { off: Int -> unsignedShort(header, off, little) }
        val u32 = { off: Int -> unsignedInt(header, off, little) }
        val u64 = { off: Int -> unsignedLong(header, off, little) }

        val typeCode = u16(16)
        val machineCode = u16(18)
        val entry: Long
        val phoff: Long
        val shoff: Long
        val flags: Long
        val ehsize: Int
        val phentsize: Int
        val phnum: Int
        val shentsize: Int
        val shnum: Int
        val shstrndx: Int
        if (is64) {
            if (header.size < 64) throw IOException("ELF 头被截断（${header.size} 字节）")
            entry = u64(24); phoff = u64(32); shoff = u64(40); flags = u32(48)
            ehsize = u16(52); phentsize = u16(54); phnum = u16(56)
            shentsize = u16(58); shnum = u16(60); shstrndx = u16(62)
        } else {
            if (header.size < 52) throw IOException("ELF 头被截断（${header.size} 字节）")
            entry = u32(24); phoff = u32(28); shoff = u32(32); flags = u32(36)
            ehsize = u16(40); phentsize = u16(42); phnum = u16(44)
            shentsize = u16(46); shnum = u16(48); shstrndx = u16(50)
        }
        if (shnum == 0 && phnum == 0) {
            throw IOException("节数与程序头数均为 0，不是有效的 ELF 结构")
        }

        var isTruncated = false

        // ── 节区头 ───────────────────────────────────────────────────
        val sections = ArrayList<Section>()
        if (shoff in 1 until reader.length && shnum > 0 && shentsize > 0) {
            val whole = shoff + shnum.toLong() * shentsize
            val count = if (whole > reader.length) {
                isTruncated = true
                (((reader.length - shoff) / shentsize).toInt()).coerceAtMost(shnum)
            } else {
                shnum
            }
            for (i in 0 until count) {
                val base = shoff + i.toLong() * shentsize
                val raw = reader.readAt(base, shentsize)
                if (raw.size < shentsize) { isTruncated = true; break }
                sections += parseSectionHeader(raw, is64, little, i)
            }
        } else if (shnum > 0) {
            isTruncated = true
        }

        // ── 节名（shstrtab 越界 → 该节名 <invalid>，不中止整体）──────
        var invalidNames = false
        val strtabBytes: ByteArray?
        if (shstrndx in sections.indices) {
            val st = sections[shstrndx]
            strtabBytes = if (st.offset < reader.length && st.offset + st.size <= reader.length) {
                reader.readAt(st.offset, st.size.toInt().coerceAtLeast(0))
            } else {
                invalidNames = true
                null
            }
        } else {
            invalidNames = sections.isNotEmpty()
            strtabBytes = null
        }
        val namedSections = sections.mapIndexed { idx, s ->
            if (strtabBytes == null) {
                s.copy(name = "<invalid>")
            } else {
                val name = cstringAt(strtabBytes, s.nameOffset)
                if (name == null) invalidNames = true
                s.copy(name = name ?: "<invalid>")
            }
        }

        // ── 程序头 ──────────────────────────────────────────────────
        val programs = ArrayList<Program>()
        if (phoff in 1 until reader.length && phnum > 0 && phentsize > 0) {
            val whole = phoff + phnum.toLong() * phentsize
            val count = if (whole > reader.length) {
                isTruncated = true
                (((reader.length - phoff) / phentsize).toInt()).coerceAtMost(phnum)
            } else {
                phnum
            }
            for (i in 0 until count) {
                val base = phoff + i.toLong() * phentsize
                val raw = reader.readAt(base, phentsize)
                if (raw.size < phentsize) { isTruncated = true; break }
                programs += parseProgramHeader(raw, is64, little)
            }
        } else if (phnum > 0) {
            isTruncated = true
        }

        // ── 符号表（dynsym + symtab，逐表解析并记录 table/index）─────
        val symbols = ArrayList<Symbol>()
        for ((table, wanted) in listOf("dynsym" to SHT_DYNSYM, "symtab" to SHT_SYMTAB)) {
            for (section in namedSections) {
                if (section.typeCode != wanted) continue
                val linked = section.link
                val symStrtab: ByteArray? = if (linked in namedSections.indices) {
                    val st = namedSections[linked]
                    if (st.offset + st.size <= reader.length && st.offset < reader.length) {
                        reader.readAt(st.offset, st.size.toInt().coerceAtLeast(0))
                    } else null
                } else null
                val entsize = if (section.entrySize > 0) section.entrySize
                else if (is64) 24L else 16L
                val count = if (entsize > 0 && section.size in 0..reader.length) {
                    (section.size / entsize).toInt()
                } else 0
                for (i in 0 until count) {
                    val base = section.offset + i * entsize
                    val raw = reader.readAt(base, entsize.toInt())
                    if (raw.size < entsize) { isTruncated = true; break }
                    val sym = parseSymbol(raw, is64, little, i, table, symStrtab, namedSections)
                    symbols += sym
                }
            }
        }

        // ── 重定位表（RELA / REL；RELR 与 ANDROID_REL(A) 明示不解析）──
        val relocations = ArrayList<Reloc>()
        val unsupported = ArrayList<String>()
        for (section in namedSections) {
            if (section.typeCode in UNSUPPORTED_RELOC_TYPES) {
                unsupported += section.name
                continue
            }
            if (!section.isRelocSection) continue
            val linked = section.link
            val linkedTable = tableOf(namedSections, linked)
            val symTab: List<Symbol>? =
                if (linkedTable != "unknown") symbols.filter { it.table == linkedTable } else null
            val entsize = if (section.entrySize > 0) section.entrySize
            else if (is64) if (section.typeCode == SHT_RELA) 24L else 16L
            else if (section.typeCode == SHT_RELA) 12L else 8L
            val count = if (entsize > 0 && section.size in 0..reader.length) (section.size / entsize).toInt() else 0
            for (i in 0 until count) {
                val base = section.offset + i * entsize
                val raw = reader.readAt(base, entsize.toInt())
                if (raw.size < entsize) { isTruncated = true; break }
                val isRela = section.typeCode == SHT_RELA
                val table = linkedTable
                val offset: Long
                val info: Long
                val addend: Long?
                if (is64) {
                    offset = unsignedLong(raw, 0, little)
                    info = unsignedLong(raw, 8, little)
                    addend = if (isRela) signedAddend64(unsignedLong(raw, 16, little)) else null
                } else {
                    offset = unsignedInt(raw, 0, little).toLong()
                    info = unsignedInt(raw, 4, little).toLong()
                    addend = if (isRela) signedAddend32(unsignedInt(raw, 8, little)) else null
                }
                val symIndex = if (is64) (info ushr 32).toInt() else (info ushr 8).toInt()
                val typeCode = if (is64) (info and 0xffffffffL) else (info and 0xffL)
                val symbol = symTab?.firstOrNull { it.index == symIndex && it.table == table }
                relocations += Reloc(
                    sectionName = section.name,
                    table = table,
                    offset = offset,
                    typeCode = typeCode,
                    typeName = relocName(typeCode, machineCode),
                    symbolIndex = symIndex,
                    symbolName = symbol?.name?.takeIf { it.isNotEmpty() },
                    addend = addend,
                )
            }
        }

        // ── 动态段（DT_NEEDED / DT_SONAME 经 PT_LOAD vaddr→offset 映射）──
        var needed = emptyList<String>()
        var soname: String? = null
        val dynamic = programs.firstOrNull { it.typeCode == PT_DYNAMIC }
        if (dynamic != null && dynamic.offset < reader.length) {
            val entrySize = if (is64) 16L else 8L
            val count = (((dynamic.filesz.coerceAtMost(reader.length - dynamic.offset)) / entrySize)).toInt()
            var strtabVaddr = -1L
            val pendingLookups = ArrayList<Pair<Long, Long>>() // tag, strtab offset
            for (i in 0 until count) {
                val base = dynamic.offset + i * entrySize
                val raw = reader.readAt(base, entrySize.toInt())
                if (raw.size < entrySize) { isTruncated = true; break }
                val tag = if (is64) signedAddend64(unsignedLong(raw, 0, little)) else unsignedInt(raw, 0, little).toLong()
                if (tag == DT_NULL) break
                val value = if (is64) unsignedLong(raw, 8, little) else unsignedInt(raw, 4, little).toLong()
                if (tag == DT_STRTAB) strtabVaddr = value
                if (tag == DT_NEEDED || tag == DT_SONAME) pendingLookups += tag to value
            }
            val strtabOffset = vaddrToFileOffset(programs, strtabVaddr)
            if (strtabOffset != null && strtabOffset in 0 until reader.length) {
                needed = pendingLookups.filter { it.first == DT_NEEDED }
                    .mapNotNull { cstringFromFile(reader, strtabOffset + it.second) }
                soname = pendingLookups.firstOrNull { it.first == DT_SONAME }
                    ?.let { cstringFromFile(reader, strtabOffset + it.second) }
            }
        }

        // ── Android 专域：.note.android.ident（存在性 + 原始字）────────
        val androidIdent = namedSections.firstOrNull { it.name == ".note.android.ident" }
            ?.let { note -> readAndroidIdentNote(reader, note) }

        val compressed = namedSections.filter { it.compressed }.map { it.name }

        return ElfFile(
            is64 = is64,
            littleEndian = little,
            osabiCode = osabiCode,
            osabi = OSABIS[osabiCode] ?: "unknown($osabiCode)",
            typeCode = typeCode,
            typeName = ELF_TYPES[typeCode] ?: "unknown($typeCode)",
            machineCode = machineCode,
            machineName = MACHINES[machineCode] ?: "unknown($machineCode)",
            entry = entry,
            flags = flags,
            sections = namedSections,
            programs = programs,
            symbols = symbols,
            relocations = relocations,
            needed = needed,
            soname = soname,
            androidIdent = androidIdent,
            truncated = isTruncated,
            invalidSectionNames = invalidNames,
            unsupportedRelocations = unsupported,
            compressedSections = compressed,
        )
    }

    // ── 头部结构解析 ────────────────────────────────────────────────

    private fun parseSectionHeader(raw: ByteArray, is64: Boolean, little: Boolean, index: Int): Section {
        val nameOffset: Long
        val typeCode: Long
        val flags: Long
        val address: Long
        val offset: Long
        val size: Long
        val link: Int
        val info: Int
        val entrySize: Long
        if (is64) {
            nameOffset = unsignedInt(raw, 0, little).toLong()
            typeCode = unsignedInt(raw, 4, little).toLong()
            flags = unsignedLong(raw, 8, little)
            address = unsignedLong(raw, 16, little)
            offset = unsignedLong(raw, 24, little)
            size = unsignedLong(raw, 32, little)
            link = unsignedInt(raw, 40, little).toInt()
            info = unsignedInt(raw, 44, little).toInt()
            entrySize = unsignedLong(raw, 56, little)
        } else {
            nameOffset = unsignedInt(raw, 0, little).toLong()
            typeCode = unsignedInt(raw, 4, little).toLong()
            flags = unsignedInt(raw, 8, little).toLong()
            address = unsignedInt(raw, 12, little).toLong()
            offset = unsignedInt(raw, 16, little).toLong()
            size = unsignedInt(raw, 20, little).toLong()
            link = unsignedInt(raw, 24, little).toInt()
            info = unsignedInt(raw, 28, little).toInt()
            entrySize = unsignedInt(raw, 36, little).toLong()
        }
        return Section(
            index = index,
            name = "", // 命名在 shstrtab 阶段统一回填
            nameOffset = nameOffset,
            typeCode = typeCode,
            typeName = SECTION_TYPES[typeCode] ?: "unknown(0x${typeCode.toString(16)})",
            flags = flags,
            address = address,
            offset = offset,
            size = size,
            link = link,
            info = info,
            entrySize = entrySize,
            compressed = (flags and SHF_COMPRESSED) != 0L,
        )
    }

    private fun parseProgramHeader(raw: ByteArray, is64: Boolean, little: Boolean): Program {
        val typeCode: Long
        val flags: Long
        val offset: Long
        val vaddr: Long
        val filesz: Long
        val memsz: Long
        if (is64) {
            typeCode = unsignedInt(raw, 0, little).toLong()
            flags = unsignedInt(raw, 4, little).toLong()
            offset = unsignedLong(raw, 8, little)
            vaddr = unsignedLong(raw, 16, little)
            filesz = unsignedLong(raw, 32, little)
            memsz = unsignedLong(raw, 40, little)
        } else {
            typeCode = unsignedInt(raw, 0, little).toLong()
            offset = unsignedInt(raw, 4, little).toLong()
            vaddr = unsignedInt(raw, 8, little).toLong()
            filesz = unsignedInt(raw, 16, little).toLong()
            memsz = unsignedInt(raw, 20, little).toLong()
            flags = unsignedInt(raw, 24, little).toLong()
        }
        return Program(
            typeCode = typeCode,
            typeName = PROGRAM_TYPES[typeCode] ?: "unknown(0x${typeCode.toString(16)})",
            flags = flags,
            offset = offset,
            vaddr = vaddr,
            filesz = filesz,
            memsz = memsz,
        )
    }

    private fun parseSymbol(
        raw: ByteArray,
        is64: Boolean,
        little: Boolean,
        index: Int,
        table: String,
        strtab: ByteArray?,
        sections: List<Section>,
    ): Symbol {
        val nameOffset: Long
        val value: Long
        val size: Long
        val info: Int
        val shndx: Int
        if (is64) {
            nameOffset = unsignedInt(raw, 0, little).toLong()
            info = raw[4].toInt() and 0xff
            shndx = unsignedShort(raw, 6, little)
            value = unsignedLong(raw, 8, little)
            size = unsignedLong(raw, 16, little)
        } else {
            nameOffset = unsignedInt(raw, 0, little).toLong()
            value = unsignedInt(raw, 4, little).toLong()
            size = unsignedInt(raw, 8, little).toLong()
            info = raw[12].toInt() and 0xff
            shndx = unsignedShort(raw, 14, little)
        }
        val name = strtab?.let { cstringAt(it, nameOffset) } ?: ""
        val bind = info ushr 4
        val type = info and 0xf
        val sectionName = when (shndx) {
            SHN_UNDEF -> "UND"
            SHN_ABS -> "ABS"
            SHN_COMMON -> "COMMON"
            else -> sections.getOrNull(shndx)?.name ?: "<invalid>"
        }
        return Symbol(
            table = table,
            index = index,
            name = name,
            bind = SYM_BINDS[bind] ?: "unknown($bind)",
            type = SYM_TYPES[type] ?: "unknown($type)",
            typeCode = type,
            value = value,
            size = size,
            sectionIndex = shndx,
            sectionName = sectionName,
        )
    }

    // ── 工具 ───────────────────────────────────────────────────────

    private fun tableOf(sections: List<Section>, index: Int): String {
        val section = sections.getOrNull(index) ?: return "unknown"
        return when {
            section.isSymbolTable -> "symtab"
            section.isDynsym -> "dynsym"
            else -> "unknown"
        }
    }

    private fun vaddrToFileOffset(programs: List<Program>, vaddr: Long): Long? {
        if (vaddr < 0) return null
        return programs.firstOrNull { p ->
            p.typeCode == PT_LOAD && vaddr >= p.vaddr && vaddr < p.vaddr + p.filesz
        }?.let { p -> p.offset + (vaddr - p.vaddr) }
    }

    private fun cstringFromFile(reader: ElfReader, offset: Long): String? {
        if (offset !in 0 until reader.length) return null
        val chunk = reader.readAt(offset, 256)
        val end = chunk.indexOf(0.toByte())
        val bytes = if (end >= 0) chunk.copyOf(end) else chunk
        return String(bytes, Charsets.UTF_8)
    }

    private fun cstringAt(table: ByteArray, offset: Long): String? {
        if (offset < 0 || offset >= table.size) return null
        var end = offset.toInt()
        while (end < table.size && table[end] != 0.toByte()) end++
        return String(table.copyOfRange(offset.toInt(), end), Charsets.UTF_8)
    }

    private fun readAndroidIdentNote(reader: ElfReader, section: Section): String? {
        if (section.offset + section.size > reader.length) return "存在（内容越界）"
        val head = reader.readAt(section.offset, 16)
        if (head.size < 12) return "存在（内容截断）"
        val little = true // ident note 固定按小端读；损坏如实退「存在」
        val descsz = unsignedInt(head, 4, little).toInt()
        if (descsz < 4) return "存在（desc ${descsz} 字节）"
        val desc = reader.readAt(section.offset + 12, minOf(descsz, 16))
        if (desc.size < 4) return "存在（desc 截断）"
        val version = unsignedInt(desc, 0, little)
        val ndk = if (desc.size >= 8) unsignedInt(desc, 4, little) else null
        return buildString {
            append("存在（version $version")
            if (ndk != null && ndk > 0) append(" · NDK r$ndk")
            append("）")
        }
    }

    private fun relocName(typeCode: Long, machine: Int): String = when (machine) {
        183 -> RELOC_TYPES_AARCH64[typeCode]
        40 -> RELOC_TYPES_ARM[typeCode]
        62 -> RELOC_TYPES_X86_64[typeCode]
        else -> null
    } ?: "type $typeCode"

    private fun unsignedShort(b: ByteArray, off: Int, little: Boolean): Int {
        val v0 = b[off].toInt() and 0xff
        val v1 = b[off + 1].toInt() and 0xff
        return if (little) (v1 shl 8) or v0 else (v0 shl 8) or v1
    }

    private fun unsignedInt(b: ByteArray, off: Int, little: Boolean): Long {
        var value = 0L
        if (little) {
            for (i in 3 downTo 0) value = (value shl 8) or (b[off + i].toLong() and 0xff)
        } else {
            for (i in 0..3) value = (value shl 8) or (b[off + i].toLong() and 0xff)
        }
        return value
    }

    private fun unsignedLong(b: ByteArray, off: Int, little: Boolean): Long {
        var value = 0L
        if (little) {
            for (i in 7 downTo 0) value = (value shl 8) or (b[off + i].toLong() and 0xff)
        } else {
            for (i in 0..7) value = (value shl 8) or (b[off + i].toLong() and 0xff)
        }
        return value
    }

    private fun signedAddend64(raw: Long): Long = raw
    private fun signedAddend32(raw: Long): Long = raw
}
