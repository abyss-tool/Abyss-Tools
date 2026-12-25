package com.abyss.tools.feature.elflab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ELF 解析器契约测试（N-ELF-001，纯 JVM）。
 *
 * 夹具纪律（规格 AC-001）：**仓内自产合成夹具** —— 用 [Elf64Fixture] 在测试内
 * 构造已知字段的 ELF64 最小样本（节区 / 符号 / 重定位 / 动态段），逐字段断言；
 * 不引入任何第三方样本或上游素材（净室纪律）。
 */
class ElfParserTest {

    /** 合成夹具：.text + .dynstr + .dynsym + .rela.dyn + .rel.dyn + PT_LOAD/PT_DYNAMIC。 */
    private object Elf64Fixture {
        const val TEXT_OFFSET: Long = 64L * 3 // Ehdr(64) + 2 × Phdr(56)
        const val FUNC_A_VALUE = 0x1000L
        const val FUNC_A_TEXT_EMBED = 0x10 // .text 内埋 st_value 的偏移

        val bytes: ByteArray by lazy { build() }

        private fun build(): ByteArray {
            val textBytes = ByteArray(64)
            var v = FUNC_A_VALUE
            for (i in 0 until 8) {
                textBytes[TEXT_EMBED + i] = (v and 0xff).toByte()
                v = v shr 8
            }

            fun strings(list: List<String>): ByteArray {
                val out = ByteArray(list.sumOf { it.length + 1 } + 1)
                var pos = 1
                list.forEach { s ->
                    s.toByteArray(Charsets.UTF_8).copyInto(out, pos)
                    pos += s.length + 1
                }
                return out
            }

            fun offsets(list: List<String>): List<Int> {
                var pos = 1
                return list.map { s ->
                    val off = pos
                    pos += s.length + 1
                    off
                }
            }

            val dynstrList = listOf("libc.so", "libdemo.so", "func_a", "undef_var")
            val dynstrBytes = strings(dynstrList)
            val dynstrOffs = offsets(dynstrList)

            val dynsymBytes = ByteArray(24 * 3)
            fun sym(slot: Int, nameOff: Int, info: Int, shndx: Int, value: Long, size: Long) {
                val base = slot * 24
                u32(dynsymBytes, base, nameOff.toLong())
                dynsymBytes[base + 4] = info.toByte()
                dynsymBytes[base + 6] = (shndx and 0xff).toByte()
                dynsymBytes[base + 7] = ((shndx shr 8) and 0xff).toByte()
                u64(dynsymBytes, base + 8, value)
                u64(dynsymBytes, base + 16, size)
            }
            sym(0, 0, 0, 0, 0, 0)
            sym(1, dynstrOffs[2], 0x12, 1, FUNC_A_VALUE, 16) // func_a：GLOBAL|FUNC · .text
            sym(2, dynstrOffs[3], 0x11, 0, 0, 0)             // undef_var：GLOBAL|OBJECT · UND

            val relaBytes = ByteArray(24)
            u64(relaBytes, 0, 0x2000)
            u64(relaBytes, 8, (1L shl 32) or 257L) // sym=1 · R_AARCH64_ABS64
            u64(relaBytes, 16, 0)

            val relBytes = ByteArray(16)
            u64(relBytes, 0, 0x2100)
            u64(relBytes, 8, (2L shl 32) or 1025L) // sym=2 · R_AARCH64_GLOB_DAT

            val textOffset = TEXT_OFFSET
            val dynstrOffset = textOffset + textBytes.size
            val dynsymOffset = dynstrOffset + dynstrBytes.size
            val relaOffset = dynsymOffset + dynsymBytes.size
            val relOffset = relaOffset + relaBytes.size
            val dynamicOffset = relOffset + relBytes.size

            val dynamicBytes = ByteArray(4 * 16)
            fun dyn(i: Int, tag: Long, value: Long) {
                u64(dynamicBytes, i * 16, tag)
                u64(dynamicBytes, i * 16 + 8, value)
            }
            dyn(0, 1, dynstrOffs[0].toLong()) // DT_NEEDED libc.so
            dyn(1, 14, dynstrOffs[1].toLong()) // DT_SONAME libdemo.so
            dyn(2, 5, dynstrOffset)            // DT_STRTAB（vaddr == file offset，PT_LOAD 直映射）
            dyn(3, 0, 0)                       // DT_NULL

            val shstrtabList = listOf(
                ".text", ".dynstr", ".dynsym", ".rela.dyn", ".rel.dyn", ".dynamic", ".note.android.ident", ".shstrtab",
            )
            val shstrtabBytes = strings(shstrtabList)
            val shstrtabOffs = offsets(shstrtabList)
            val shstrtabOffset = dynamicOffset + dynamicBytes.size
            val shoff = ((shstrtabOffset + shstrtabBytes.size + 15) / 16) * 16
            val shnum = 9

            val sh = ByteArray(shnum * 64)
            fun sec(slot: Int, nameOff: Long, type: Long, flags: Long, off: Long, size: Long, link: Int, entsize: Long) {
                val base = slot * 64
                u32(sh, base, nameOff)
                u32(sh, base + 4, type)
                u64(sh, base + 8, flags)
                u64(sh, base + 24, off)
                u64(sh, base + 32, size)
                u32(sh, base + 40, link.toLong())
                u64(sh, base + 56, entsize)
            }
            sec(0, 0, 0, 0, 0, 0, 0, 0)
            sec(1, shstrtabOffs[0].toLong(), 1, 0x6, textOffset, textBytes.size.toLong(), 0, 0)
            sec(2, shstrtabOffs[1].toLong(), 3, 0, dynstrOffset, dynstrBytes.size.toLong(), 0, 0)
            sec(3, shstrtabOffs[2].toLong(), 11, 2, dynsymOffset, dynsymBytes.size.toLong(), 2, 24)
            sec(4, shstrtabOffs[3].toLong(), 4, 2, relaOffset, relaBytes.size.toLong(), 3, 24)
            sec(5, shstrtabOffs[4].toLong(), 9, 2, relOffset, relBytes.size.toLong(), 3, 16)
            sec(6, shstrtabOffs[5].toLong(), 6, 3, dynamicOffset, dynamicBytes.size.toLong(), 0, 16)
            sec(7, shstrtabOffs[6].toLong(), 7, 0, 0, 0, 0, 0)
            sec(8, shstrtabOffs[7].toLong(), 3, 0, shstrtabOffset, shstrtabBytes.size.toLong(), 0, 0)

            val out = ByteArray((shoff + sh.size).toInt())
            out[0] = 0x7f; out[1] = 'E'.code.toByte(); out[2] = 'L'.code.toByte(); out[3] = 'F'.code.toByte()
            out[4] = 2; out[5] = 1; out[6] = 1; out[7] = 3
            u16(out, 16, 3)   // ET_DYN
            u16(out, 18, 183) // AArch64
            u64(out, 24, 0x1000)
            u64(out, 32, 64)
            u64(out, 40, shoff)
            u16(out, 52, 64); u16(out, 54, 56); u16(out, 56, 2)
            u16(out, 58, 64); u16(out, 60, shnum); u16(out, 62, 8)
            fun ph(slot: Int, type: Long, off: Long, vaddr: Long, filesz: Long) {
                val base = 64 + slot * 56
                u32(out, base, type)
                u32(out, base + 4, if (slot == 0) 5L else 4L)
                u64(out, base + 8, off)
                u64(out, base + 16, vaddr)
                u64(out, base + 32, filesz)
                u64(out, base + 40, filesz)
            }
            ph(0, 1, 0, 0, out.size.toLong())
            ph(1, 2, dynamicOffset, dynamicOffset, dynamicBytes.size.toLong())
            textBytes.copyInto(out, textOffset.toInt())
            dynstrBytes.copyInto(out, dynstrOffset.toInt())
            dynsymBytes.copyInto(out, dynsymOffset.toInt())
            relaBytes.copyInto(out, relaOffset.toInt())
            relBytes.copyInto(out, relOffset.toInt())
            dynamicBytes.copyInto(out, dynamicOffset.toInt())
            shstrtabBytes.copyInto(out, shstrtabOffset.toInt())
            sh.copyInto(out, shoff.toInt())
            return out
        }

        private const val TEXT_EMBED = FUNC_A_TEXT_EMBED

        private fun u16(b: ByteArray, off: Int, v: Int) {
            b[off] = (v and 0xff).toByte(); b[off + 1] = ((v shr 8) and 0xff).toByte()
        }

        private fun u32(b: ByteArray, off: Int, v: Long) {
            for (i in 0 until 4) b[off + i] = ((v shr (8 * i)) and 0xff).toByte()
        }

        private fun u64(b: ByteArray, off: Int, v: Long) {
            for (i in 0 until 8) b[off + i] = ((v shr (8 * i)) and 0xff).toByte()
        }
    }

    // ── AC-001：合成夹具逐字段断言 ───────────────────────────────────

    @Test
    fun `ELF64 合成夹具逐字段断言`() {
        val file = ElfParser.parse(ByteArrayElfReader(Elf64Fixture.bytes)).getOrThrow()
        assertTrue(file.is64)
        assertTrue(file.littleEndian)
        assertEquals("Linux", file.osabi)
        assertEquals("DYN", file.typeName)
        assertEquals("AArch64", file.machineName)
        assertEquals(0x1000L, file.entry)
        assertEquals(9, file.sections.size)
        assertEquals(2, file.programs.size)
        val names = file.sections.map { it.name }
        assertTrue(names.containsAll(listOf(".text", ".dynstr", ".dynsym", ".rela.dyn", ".rel.dyn", ".dynamic", ".shstrtab")))
        val funcA = file.symbols.first { it.name == "func_a" }
        assertEquals("dynsym", funcA.table)
        assertEquals("GLOBAL", funcA.bind)
        assertEquals("FUNC", funcA.type)
        assertEquals(Elf64Fixture.FUNC_A_VALUE, funcA.value)
        assertEquals(16L, funcA.size)
        assertEquals(".text", funcA.sectionName)
        assertEquals("UND", file.symbols.first { it.name == "undef_var" }.sectionName)
        val rela = file.relocations.first { it.sectionName == ".rela.dyn" }
        assertEquals(0x2000L, rela.offset)
        assertEquals("R_AARCH64_ABS64", rela.typeName)
        assertEquals("func_a", rela.symbolName)
        assertEquals(0L, rela.addend)
        val rel = file.relocations.first { it.sectionName == ".rel.dyn" }
        assertEquals("R_AARCH64_GLOB_DAT", rel.typeName)
        assertEquals("undef_var", rel.symbolName)
        assertNull(rel.addend)
        assertEquals(listOf("libc.so"), file.needed)
        assertEquals("libdemo.so", file.soname)
        assertFalse(file.truncated)
        assertFalse(file.invalidSectionNames)
        assertTrue(file.functions.any { it.name == "func_a" })
        assertTrue(file.functions.none { it.name == "undef_var" })
    }

    // ── AC-002：坏输入拒绝 / 截断与越界的局部降级 ────────────────────

    @Test
    fun `坏魔数整体拒绝并报实际魔数`() {
        val bad = ByteArray(128)
        bad[0] = 'M'.code.toByte(); bad[1] = 'Z'.code.toByte()
        val result = ElfParser.parse(ByteArrayElfReader(bad))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("魔数"))
    }

    @Test
    fun `class 非法拒绝`() {
        val bytes = Elf64Fixture.bytes.copyOf()
        bytes[4] = 9
        assertTrue(ElfParser.parse(ByteArrayElfReader(bytes)).isFailure)
    }

    @Test
    fun `节数与程序头数均为零拒绝`() {
        val bytes = Elf64Fixture.bytes.copyOf()
        u16Set(bytes, 56, 0)
        u16Set(bytes, 60, 0)
        val result = ElfParser.parse(ByteArrayElfReader(bytes))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("节数"))
    }

    @Test
    fun `截断文件置 truncated 且只解析完整结构`() {
        val full = Elf64Fixture.bytes
        val cut = full.copyOf(full.size - 70)
        val file = ElfParser.parse(ByteArrayElfReader(cut)).getOrThrow()
        assertTrue(file.truncated)
        assertTrue(file.sections.size < 9)
        assertEquals("AArch64", file.machineName)
    }

    @Test
    fun `shstrndx 越界时节名标 invalid 不中止`() {
        val bytes = Elf64Fixture.bytes.copyOf()
        u16Set(bytes, 62, 77)
        val file = ElfParser.parse(ByteArrayElfReader(bytes)).getOrThrow()
        assertTrue(file.invalidSectionNames)
        assertTrue(file.sections.isNotEmpty())
        assertTrue(file.sections.all { it.name == "<invalid>" })
    }

    @Test
    fun `零长度输入拒绝`() {
        assertTrue(ElfParser.parse(ByteArrayElfReader(ByteArray(0))).isFailure)
    }

    // ── AC-003：xref 与夹具预置引用表一致 ───────────────────────────

    @Test
    fun `xref 重定位引用与启发式命中与预置一致`() {
        val reader = ByteArrayElfReader(Elf64Fixture.bytes)
        val file = ElfParser.parse(reader).getOrThrow()
        val funcA = file.symbols.first { it.name == "func_a" }
        val xref = ElfXref.find(file, funcA, reader)
        assertEquals(".text", xref.definitionSection)
        assertEquals(1, xref.relocRefs.size)
        assertEquals("R_AARCH64_ABS64", xref.relocRefs[0].typeName)
        assertEquals(
            listOf(Elf64Fixture.TEXT_OFFSET + Elf64Fixture.FUNC_A_TEXT_EMBED),
            xref.heuristicHits,
        )
    }

    @Test
    fun `无值符号不做启发式扫描`() {
        val reader = ByteArrayElfReader(Elf64Fixture.bytes)
        val file = ElfParser.parse(reader).getOrThrow()
        val undefVar = file.symbols.first { it.name == "undef_var" }
        val xref = ElfXref.find(file, undefVar, reader)
        assertTrue(xref.heuristicHits.isEmpty())
        assertEquals(1, xref.relocRefs.size)
    }

    @Test
    fun `symbolsNamed 精确匹配优先`() {
        val file = ElfParser.parse(ByteArrayElfReader(Elf64Fixture.bytes)).getOrThrow()
        assertEquals(1, ElfXref.symbolsNamed(file, "func_a").size)
        assertEquals(1, ElfXref.symbolsNamed(file, "FUNC_A").size)
        assertTrue(ElfXref.symbolsNamed(file, "missing").isEmpty())
    }

    private fun u16Set(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xff).toByte()
        b[off + 1] = ((v shr 8) and 0xff).toByte()
    }
}
