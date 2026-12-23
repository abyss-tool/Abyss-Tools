package com.abyss.tools.feature.archivelab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 运行期字节账本与字节人话化契约。 */
class ExtractBudgetTest {

    @Test
    fun `预算内按条目与总量累计`() {
        val budget = ExtractBudget(maxEntryBytes = 1000, maxTotalBytes = 5000)
        budget.startEntry("a.txt")
        budget.charge(300)
        budget.charge(0)
        budget.charge(700)
        assertEquals(1000L, budget.entryBytes)
        assertEquals(1000L, budget.totalBytes)
        budget.startEntry("b.txt")
        budget.charge(250)
        assertEquals(250L, budget.entryBytes)
        assertEquals(1250L, budget.totalBytes)
        assertEquals("b.txt", budget.entryName)
    }

    @Test
    fun `单条目越界即抛出且账本不前进`() {
        val budget = ExtractBudget(maxEntryBytes = 1000, maxTotalBytes = 5000)
        budget.startEntry("big.bin")
        budget.charge(900)
        val error = assertThrows(ArchiveLabException::class.java) { budget.charge(101) }
        assertEquals(ArchiveLabException.Code.ENTRY_TOO_LARGE, error.code)
        // 越界的那一批不算已写：账本停在 900，便于如实报告。
        assertEquals(900L, budget.entryBytes)
        assertEquals(900L, budget.totalBytes)
    }

    @Test
    fun `总量越界即抛出`() {
        val budget = ExtractBudget(maxEntryBytes = 1000, maxTotalBytes = 1500)
        budget.startEntry("a")
        budget.charge(1000)
        budget.startEntry("b")
        budget.charge(500)
        val error = assertThrows(ArchiveLabException::class.java) {
            budget.startEntry("c")
            budget.charge(1)
        }
        assertEquals(ArchiveLabException.Code.TOTAL_TOO_LARGE, error.code)
        assertEquals(1500L, budget.totalBytes)
        assertTrue(error.message.contains("1.5 KB"))
    }

    @Test
    fun `默认上限与规格一致`() {
        assertEquals(2000, ArchiveEntryGuard.MAX_ENTRIES)
        assertEquals(512L * 1024 * 1024, ArchiveEntryGuard.MAX_ENTRY_BYTES)
        assertEquals(2L * 1024 * 1024 * 1024, ArchiveEntryGuard.MAX_TOTAL_BYTES)
        assertEquals(100.0, ArchiveEntryGuard.MAX_COMPRESSION_RATIO, 0.0)
    }

    @Test
    fun `字节人话化`() {
        assertEquals("0 B", ByteFormat.format(0))
        assertEquals("1023 B", ByteFormat.format(1023))
        assertEquals("1.0 KB", ByteFormat.format(1024))
        assertEquals("1.5 KB", ByteFormat.format(1536))
        assertEquals("100 KB", ByteFormat.format(100L * 1024))
        assertEquals("101 KB", ByteFormat.format(100L * 1024 + 512))
        assertEquals("512 MB", ByteFormat.format(ArchiveEntryGuard.MAX_ENTRY_BYTES))
        assertEquals("2.0 GB", ByteFormat.format(ArchiveEntryGuard.MAX_TOTAL_BYTES))
        assertEquals("大小未知", ByteFormat.format(-1))
        assertEquals("256 MB", ByteFormat.kilobytes(ArchiveEntryGuard.DECODER_MEMORY_LIMIT_KIB))
    }

    @Test
    fun `压缩比人话化`() {
        assertEquals("12.3×", ByteFormat.ratio(12.34))
        assertEquals("100×", ByteFormat.ratio(100.0))
        assertEquals("1234×", ByteFormat.ratio(1234.4))
    }
}
