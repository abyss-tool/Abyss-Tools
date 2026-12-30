package com.abyss.tools.feature.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** P8-E · 拆分后纯函数行为基线：rootLabel / sanitizeFileName / initialLetter / 时间格式化。 */
class BackupHelpersTest {

    @Test
    fun rootLabel_已知根目录映射中文标签() {
        assertEquals("清单", rootLabel("manifest.json"))
        assertEquals("插件", rootLabel("plugins"))
        assertEquals("蓝图", rootLabel("blueprints"))
        assertEquals("设置", rootLabel("prefs"))
        assertEquals("anurjs 模块", rootLabel("anur"))
    }

    @Test
    fun rootLabel_未知根目录原样透传() {
        assertEquals("custom-root", rootLabel("custom-root"))
    }

    @Test
    fun sanitizeFileName_非法字符逐个替换为下划线() {
        assertEquals("a_b_c.zip", sanitizeFileName("a b/c.zip"))
        assertEquals("____.txt", sanitizeFileName("我的文件.txt"))
        assertEquals("keep-1.0_2.zip", sanitizeFileName("keep-1.0 2.zip"))
    }

    @Test
    fun sanitizeFileName_合法字符原样保留() {
        assertEquals("Abyss-Tools_0.12.177.zip", sanitizeFileName("Abyss-Tools_0.12.177.zip"))
    }

    @Test
    fun initialLetter_首字母大写_空值问号兜底() {
        assertEquals("A", initialLetter("app"))
        assertEquals("Z", initialLetter("  zip "))
        assertEquals("?", initialLetter(""))
    }

    @Test
    fun formatTimestamp_未知时间给未知文案() {
        assertEquals("未知", formatTimestamp(0L))
        assertEquals("未知", formatTimestamp(-1L))
    }

    @Test
    fun formatTimestamp_人话格式形状() {
        val out = formatTimestamp(1_767_145_920_000L) // 2026-01-01T00:00Z 附近（本地时区）
        assertTrue("形状不符: $out", Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}""").matches(out))
    }

    @Test
    fun formatClock_时分秒形状() {
        val out = formatClock(1_767_145_920_000L)
        assertTrue("形状不符: $out", Regex("""\d{2}:\d{2}:\d{2}""").matches(out))
    }

    @Test
    fun formatClock_与SimpleDateFormat同值() {
        val ms = 1_767_145_920_000L
        assertEquals(
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms)),
            formatClock(ms),
        )
    }
}
