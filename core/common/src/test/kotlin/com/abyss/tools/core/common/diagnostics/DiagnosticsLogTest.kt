package com.abyss.tools.core.common.diagnostics

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * DiagnosticsLog 导出 / 缓冲语义测试（N-EXP-003 回归）。
 *
 * 锚点：record() 同时写内存缓冲与磁盘日志，导出必须去重（同一事件不能
 * 出现两次）；磁盘上仅有的历史事件不能因去重被吞；内存缓冲上限 200。
 */
class DiagnosticsLogTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val diagDir: File get() = File(tmp.root, "diag")

    @Before
    fun setUp() {
        DiagnosticsLog.attachLogDir(diagDir)
        DiagnosticsLog.clear()
    }

    @After
    fun tearDown() {
        DiagnosticsLog.clear()
    }

    private fun occurrences(text: String, needle: String): Int =
        text.split(needle).size - 1

    @Test
    fun `导出合并内存与磁盘并去重 —— 同一事件只出现一次`() {
        DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, "subj", "unique-message-1")
        DiagnosticsLog.warn(DiagnosticsLog.Kind.UPDATE_CHECK, "subj", "unique-message-2")
        val out = File(tmp.root, "export.log")
        assertNotNull(DiagnosticsLog.exportTo(out))
        val text = out.readText()
        assertEquals(1, occurrences(text, "unique-message-1"))
        assertEquals(1, occurrences(text, "unique-message-2"))
        // 两段都存在：内存缓冲段与磁盘日志段（后者已去重为空但仍保留段头）
        assertTrue(text.contains("## 进程内缓冲"))
        assertTrue(text.contains("## 磁盘日志"))
    }

    @Test
    fun `磁盘仅有的历史事件仍保留在导出中`() {
        val logFile = File(diagDir, "abyss-diag.log")
        logFile.parentFile?.mkdirs()
        logFile.appendText("2026-01-01 00:00:00.000 [I] [通用] old :: disk-only-history\n")
        DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, "now", "fresh-message")
        val out = File(tmp.root, "export.log")
        assertNotNull(DiagnosticsLog.exportTo(out))
        val text = out.readText()
        assertTrue(text.contains("disk-only-history"))
        assertEquals(1, occurrences(text, "fresh-message"))
    }

    @Test
    fun `同文本重复事件按次数去重 —— 不吞真实重复`() {
        DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, "same", "dup-msg")
        DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, "same", "dup-msg")
        val out = File(tmp.root, "export.log")
        assertNotNull(DiagnosticsLog.exportTo(out))
        assertEquals(2, occurrences(out.readText(), "dup-msg"))
    }

    @Test
    fun `内存缓冲上限 200 条 —— 超出丢弃最旧`() {
        repeat(250) { i -> DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, "s", "m-$i") }
        val recent = DiagnosticsLog.recent(500)
        assertEquals(200, recent.size)
        assertEquals("m-50", recent.first().message)
        assertEquals("m-249", recent.last().message)
    }
}
