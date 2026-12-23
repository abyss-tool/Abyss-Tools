package com.abyss.tools.feature.archivelab

import java.nio.file.FileSystems
import java.nio.file.Paths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 条目安全闸契约：Zip Slip 整档拒绝 + 解压炸弹四道上限 + 链接条目如实计数。 */
class ArchiveEntryGuardTest {

    private fun file(
        name: String,
        size: Long = 16L,
        compressed: Long = 8L,
        kind: EntryKind = EntryKind.REGULAR,
        encrypted: Boolean = false,
    ) = ArchiveEntryInfo(name = name, size = size, compressedSize = compressed, kind = kind, encrypted = encrypted)

    private fun rejectionOf(vararg entries: ArchiveEntryInfo): ArchiveEntryGuard.RejectReason {
        val verdict = ArchiveEntryGuard.verify(entries.toList())
        assertFalse("应当整档拒绝，实为放行", verdict.accepted)
        return checkNotNull(verdict.rejection)
    }

    private fun safe(name: String, isDirectoryEntry: Boolean = false): ArchiveEntryGuard.NameCheck.Safe {
        val check = ArchiveEntryGuard.checkName(name, isDirectoryEntry)
        assertTrue("应判定为安全：$name → $check", check is ArchiveEntryGuard.NameCheck.Safe)
        return check as ArchiveEntryGuard.NameCheck.Safe
    }

    private fun slipped(name: String, kind: ArchiveEntryGuard.ZipSlipKind): ArchiveEntryGuard.NameCheck.Rejected {
        val check = ArchiveEntryGuard.checkName(name, false)
        assertTrue("应判定为拒绝：$name → $check", check is ArchiveEntryGuard.NameCheck.Rejected)
        val rejected = check as ArchiveEntryGuard.NameCheck.Rejected
        assertEquals(kind, rejected.reason.zipSlip)
        assertEquals(ArchiveLabException.Code.PATH_UNSAFE, rejected.reason.code)
        return rejected
    }

    // ── 路径安全 ────────────────────────────────────────────────────────

    @Test
    fun `正常条目名判定为安全且保留相对路径`() {
        assertEquals("a/b/c.txt", safe("a/b/c.txt").relativePath)
        assertFalse(safe("a/b/c.txt").isDirectory)
        assertEquals("dir", safe("dir/").relativePath)
        assertTrue(safe("dir/").isDirectory)
        assertTrue(safe("dir", isDirectoryEntry = true).isDirectory)
        // 含连续两个点但不是独立路径段的名字不是穿越。
        assertEquals("a..b.txt", safe("a..b.txt").relativePath)
        assertEquals("..hidden", safe("..hidden").relativePath)
        assertEquals("x/.../y", safe("x/.../y").relativePath)
        // 多余的分隔符与当前目录段被规范化。
        assertEquals("a/b", safe("./a//b").relativePath)
    }

    @Test
    fun `含上级目录路径段的条目名拒绝`() {
        slipped("../evil.txt", ArchiveEntryGuard.ZipSlipKind.PARENT_SEGMENT)
        slipped("a/../../evil.txt", ArchiveEntryGuard.ZipSlipKind.PARENT_SEGMENT)
        slipped("a/..", ArchiveEntryGuard.ZipSlipKind.PARENT_SEGMENT)
        // 规范化后仍在目录内的 a/../b 也含 .. 段：按规格一律拒绝，不做化简放行。
        slipped("a/../b.txt", ArchiveEntryGuard.ZipSlipKind.PARENT_SEGMENT)
    }

    @Test
    fun `以斜杠开头的条目名拒绝`() {
        slipped("/etc/hosts", ArchiveEntryGuard.ZipSlipKind.ABSOLUTE_PATH)
        slipped("/", ArchiveEntryGuard.ZipSlipKind.ABSOLUTE_PATH)
    }

    @Test
    fun `含反斜杠的条目名拒绝`() {
        slipped("..\\..\\windows\\system32", ArchiveEntryGuard.ZipSlipKind.BACKSLASH)
        slipped("C:\\a.txt", ArchiveEntryGuard.ZipSlipKind.BACKSLASH)
        slipped("a\\b", ArchiveEntryGuard.ZipSlipKind.BACKSLASH)
    }

    @Test
    fun `含空字符或空名字的条目名拒绝`() {
        slipped("a\u0000.txt", ArchiveEntryGuard.ZipSlipKind.NUL_CHAR)
        slipped("", ArchiveEntryGuard.ZipSlipKind.EMPTY_NAME)
        // 指向目标目录自身的名字如果是文件条目（无内容可写）同样拒绝。
        slipped(".", ArchiveEntryGuard.ZipSlipKind.EMPTY_NAME)
    }

    @Test
    fun `指向目标目录自身的目录条目是空操作`() {
        val check = ArchiveEntryGuard.checkName("./", isDirectoryEntry = true)
        assertTrue(check is ArchiveEntryGuard.NameCheck.Safe)
        assertEquals("", (check as ArchiveEntryGuard.NameCheck.Safe).relativePath)
        assertTrue(check.isDirectory)
    }

    @Test
    fun `通过判定的名字规范化后都落在目标目录内`() {
        val hostile = listOf(
            "....//....//etc/passwd",
            "..;/etc/passwd",
            "%2e%2e/etc/passwd",
            " /etc/passwd",
            "C:/Windows/win.ini",
            "a/./b/../c",
            "\u0000../x",
            "dir/",
            "./",
        )
        val root = Paths.get("").toAbsolutePath().normalize()
        for (name in hostile) {
            val check = ArchiveEntryGuard.checkName(name, name.endsWith("/"))
            if (check is ArchiveEntryGuard.NameCheck.Safe && check.relativePath.isNotEmpty()) {
                val resolved = FileSystems.getDefault().getPath(check.relativePath).toAbsolutePath().normalize()
                assertTrue("名字逃出目标目录：$name", resolved.startsWith(root))
                assertTrue("名字指向目标目录自身：$name", resolved != root)
            }
        }
    }

    @Test
    fun `拒绝原因是带条目名的人话`() {
        val reason = rejectionOf(file("../../etc/passwd"))
        assertEquals(ArchiveEntryGuard.ZipSlipKind.PARENT_SEGMENT, reason.zipSlip)
        assertTrue(reason.message.contains("../../etc/passwd"))
        assertTrue(reason.message.contains("Zip Slip"))
        // 超长条目名截断后再上屏。
        val longName = rejectionOf(file("../" + "a".repeat(500)))
        assertTrue(longName.message.length < 160)
    }

    // ── 链接条目 ────────────────────────────────────────────────────────

    @Test
    fun `符号链接与硬链接条目跳过并如实计数`() {
        val verdict = ArchiveEntryGuard.verify(
            listOf(
                file("a.txt"),
                file("link", kind = EntryKind.SYMBOLIC_LINK),
                file("hard", kind = EntryKind.HARD_LINK),
                file("fifo", kind = EntryKind.SPECIAL),
                file("b.txt"),
            ),
        )
        assertTrue(verdict.accepted)
        assertEquals(2, verdict.skippedLinks)
        assertEquals(1, verdict.skippedSpecial)
        assertEquals(listOf("a.txt", "b.txt"), verdict.planned.map { it.name })
    }

    @Test
    fun `含加密条目时标记需要密码`() {
        assertTrue(ArchiveEntryGuard.verify(listOf(file("a.zip", encrypted = true))).requiresPassword)
        assertFalse(ArchiveEntryGuard.verify(listOf(file("a.zip"))).requiresPassword)
    }

    // ── 解压炸弹四道闸 ──────────────────────────────────────────────────

    @Test
    fun `条目数超过 2000 即拒绝`() {
        val tooMany = (1..ArchiveEntryGuard.MAX_ENTRIES + 1).map { file("f$it.txt") }
        val reason = rejectionOf(*tooMany.toTypedArray())
        assertEquals(ArchiveLabException.Code.TOO_MANY_ENTRIES, reason.code)
        assertTrue(reason.message.contains("2001"))

        val atLimit = (1..ArchiveEntryGuard.MAX_ENTRIES).map { file("f$it.txt") }
        assertTrue(ArchiveEntryGuard.verify(atLimit).accepted)
    }

    @Test
    fun `单条目超过 512MB 即拒绝`() {
        val limit = 512L * 1024 * 1024
        val reason = rejectionOf(file("big.bin", size = limit + 1, compressed = 1024))
        assertEquals(ArchiveLabException.Code.ENTRY_TOO_LARGE, reason.code)
        assertTrue(reason.message.contains("big.bin"))
        assertTrue(ArchiveEntryGuard.verify(listOf(file("edge.bin", size = limit, compressed = limit))).accepted)
    }

    @Test
    fun `解压总量超过 2GB 即拒绝`() {
        val chunk = 512L * 1024 * 1024
        val five = (1..5).map { file("part$it.bin", size = chunk, compressed = chunk) }
        val reason = rejectionOf(*five.toTypedArray())
        assertEquals(ArchiveLabException.Code.TOTAL_TOO_LARGE, reason.code)

        val four = (1..4).map { file("part$it.bin", size = chunk, compressed = chunk) }
        val verdict = ArchiveEntryGuard.verify(four)
        assertTrue(verdict.accepted)
        assertEquals(2L * 1024 * 1024 * 1024, verdict.declaredTotalBytes)
    }

    @Test
    fun `大条目压缩比超过 100 倍即拒绝`() {
        // 取能被 100 整除的体积，避免整数除法把边界值算偏。
        val size = 100L * 1024 * 1024
        val reason = rejectionOf(file("bomb.bin", size = size, compressed = 512 * 1024))
        assertEquals(ArchiveLabException.Code.SUSPICIOUS_RATIO, reason.code)
        assertTrue(reason.message.contains("解压炸弹"))

        // 恰好 100 倍：不超过上限，放行并记录最大压缩比。
        assertEquals(100.0, size.toDouble() / (size / 100), 0.0)
        val verdict = ArchiveEntryGuard.verify(listOf(file("edge.bin", size = size, compressed = size / 100)))
        assertTrue(verdict.accepted)
        assertEquals(100.0, verdict.maxRatio!!, 0.0001)

        // 压缩后体积为 0 的大条目无法计算压缩比，同样按疑似炸弹拒绝。
        val zero = rejectionOf(file("zero.bin", size = size, compressed = 0))
        assertEquals(ArchiveLabException.Code.SUSPICIOUS_RATIO, zero.code)
    }

    @Test
    fun `小体积高压缩比条目不误伤`() {
        // 4 KiB 全零内容 deflate 后只有十几字节，压缩比数百倍，但体积远低于判定下限。
        val tiny = file("padding.bin", size = 4096, compressed = 11)
        val verdict = ArchiveEntryGuard.verify(listOf(tiny))
        assertTrue(verdict.accepted)
        assertNull(verdict.maxRatio)
        assertEquals(
            ArchiveEntryGuard.MAX_TOTAL_BYTES / ArchiveEntryGuard.MAX_ENTRIES,
            ArchiveEntryGuard.RATIO_FLOOR_BYTES,
        )
    }

    @Test
    fun `声明大小未知的条目留给运行期账本兜底`() {
        val verdict = ArchiveEntryGuard.verify(listOf(file("stream.bin", size = -1, compressed = -1)))
        assertTrue(verdict.accepted)
        assertEquals(1, verdict.unknownSizeEntries)
        assertEquals(0L, verdict.declaredTotalBytes)
        assertNull(ArchiveEntryGuard.compressionRatio(1024, 0))
        assertNull(ArchiveEntryGuard.compressionRatio(-1, 10))
        assertEquals(4.0, ArchiveEntryGuard.compressionRatio(4096, 1024)!!, 0.0001)
    }

    @Test
    fun `路径不安全的优先级高于数量超限`() {
        val entries = (1..ArchiveEntryGuard.MAX_ENTRIES + 1).map { file("f$it.txt") } + file("../evil")
        val reason = rejectionOf(*entries.toTypedArray())
        assertEquals(ArchiveLabException.Code.PATH_UNSAFE, reason.code)
    }
}
