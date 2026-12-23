package com.abyss.tools.feature.clipboard

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 文本工具契约（N-CLP-001）：单条截断 / 预览压缩 / 时间人话化。 */
class ClipboardTextTest {

    // ── 截断 ───────────────────────────────────────────────────────────

    @Test
    fun `不超上限的文本原样保留`() {
        val raw = "第一行\n第二行\t带 Tab  "
        val clip = ClipboardText.truncate(raw)
        assertEquals(raw, clip.text)
        assertFalse(clip.truncated)
    }

    @Test
    fun `超长文本在上限处截断并标记`() {
        val raw = "x".repeat(ClipboardText.MAX_CHARS + 1)
        val clip = ClipboardText.truncate(raw)
        assertEquals(ClipboardText.MAX_CHARS, clip.text.length)
        assertTrue(clip.truncated)
        assertEquals(ClipboardText.MAX_CHARS, ClipboardText.truncate(raw.take(ClipboardText.MAX_CHARS)).text.length)
    }

    @Test
    fun `截断点不拆开代理对`() {
        // 4999 个 a 之后是一个占两个字符的 emoji：截断点落在代理对中间时应向前让一位。
        val raw = "a".repeat(ClipboardText.MAX_CHARS - 1) + "😀" + "b"
        val clip = ClipboardText.truncate(raw)
        assertTrue(clip.truncated)
        assertEquals(ClipboardText.MAX_CHARS - 1, clip.text.length)
        assertEquals("a".repeat(ClipboardText.MAX_CHARS - 1), clip.text)
        // 结果必须是合法字符串：没有落单的高位代理
        val last = clip.text.last()
        assertFalse(Character.isHighSurrogate(last))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `非正上限被拒绝`() {
        ClipboardText.truncate("abc", maxChars = 0)
    }

    // ── 预览 ───────────────────────────────────────────────────────────

    @Test
    fun `预览把换行与连续空白压成单个空格`() {
        assertEquals("a b c", ClipboardPreview.of("  a\n\tb   c  "))
        assertEquals("中 文", ClipboardPreview.of("中　文"))
        assertEquals("x y", ClipboardPreview.of("x y"))
    }

    @Test
    fun `预览超长时截断并加省略号`() {
        val preview = ClipboardPreview.of("z".repeat(ClipboardPreview.MAX_CHARS + 20))
        assertEquals(ClipboardPreview.MAX_CHARS + 1, preview.length)
        assertTrue(preview.endsWith("…"))
        assertEquals(ClipboardPreview.MAX_CHARS, preview.dropLast(1).length)
    }

    @Test
    fun `预览不超长时不加省略号`() {
        val preview = ClipboardPreview.of("z".repeat(ClipboardPreview.MAX_CHARS))
        assertEquals(ClipboardPreview.MAX_CHARS, preview.length)
        assertFalse(preview.endsWith("…"))
    }

    @Test
    fun `预览的空白文本返回空串`() {
        assertEquals("", ClipboardPreview.of(" \n\t "))
    }

    // ── 时间人话化（固定时区，结果可复现）─────────────────────────────

    private val zone: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        Calendar.getInstance(zone).apply {
            clear()
            set(year, month - 1, day, hour, minute, second)
        }.timeInMillis

    @Test
    fun `一分钟内显示刚刚`() {
        val now = at(2026, 12, 24, 15, 30, 0)
        assertEquals("刚刚", ClipboardTime.format(now - 30_000L, now, zone))
        assertEquals("刚刚", ClipboardTime.format(now, now, zone))
    }

    @Test
    fun `一小时内显示几分钟前`() {
        val now = at(2026, 12, 24, 15, 30, 0)
        assertEquals("1 分钟前", ClipboardTime.format(now - 60_000L, now, zone))
        assertEquals("5 分钟前", ClipboardTime.format(now - 5 * 60_000L, now, zone))
        assertEquals("59 分钟前", ClipboardTime.format(now - 59 * 60_000L, now, zone))
    }

    @Test
    fun `当天更早的时间显示今天加时分`() {
        val now = at(2026, 12, 24, 15, 30, 0)
        assertEquals("今天 09:05", ClipboardTime.format(at(2026, 12, 24, 9, 5), now, zone))
    }

    @Test
    fun `前一天的时间显示昨天加时分`() {
        val now = at(2026, 12, 24, 2, 0, 0)
        assertEquals("昨天 23:45", ClipboardTime.format(at(2026, 12, 23, 23, 45), now, zone))
    }

    @Test
    fun `本年更早的日期显示月日时分`() {
        val now = at(2026, 12, 24, 15, 30, 0)
        assertEquals("03-07 08:09", ClipboardTime.format(at(2026, 3, 7, 8, 9), now, zone))
    }

    @Test
    fun `跨年日期显示完整年月日时分`() {
        val now = at(2026, 12, 24, 15, 30, 0)
        assertEquals("2025-12-31 23:59", ClipboardTime.format(at(2025, 12, 31, 23, 59), now, zone))
    }

    @Test
    fun `跨年的昨天仍显示昨天`() {
        val now = at(2027, 1, 1, 2, 0, 0)
        assertEquals("昨天 23:30", ClipboardTime.format(at(2026, 12, 31, 23, 30), now, zone))
    }

    @Test
    fun `时间未知时给出诚实占位`() {
        val now = at(2026, 12, 24, 15, 30, 0)
        assertEquals(ClipboardTime.UNKNOWN, ClipboardTime.format(0L, now, zone))
        assertEquals(ClipboardTime.UNKNOWN, ClipboardTime.format(-1L, now, zone))
    }
}
