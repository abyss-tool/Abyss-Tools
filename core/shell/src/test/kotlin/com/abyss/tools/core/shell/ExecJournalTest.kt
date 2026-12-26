package com.abyss.tools.core.shell

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 执行流水与按行切分（输出小窗的数据源）。
 *
 * 断言对象是纯 JVM 的 [ExecJournal] / [LineSplitter] / [execFailureReason]；
 * 真实通道只负责在读取线程上调用它们。
 */
class ExecJournalTest {

    private val events = mutableListOf<ExecEvent>()

    @After
    fun tearDown() {
        ExecJournal.removeListener(collector)
    }

    private val collector: (ExecEvent) -> Unit = { events += it }

    private fun listen() {
        events.clear()
        ExecJournal.addListener(collector)
    }

    private fun lines(): List<String> = events.filterIsInstance<ExecEvent.Line>().map { it.text }

    private fun finished(): ExecEvent.Finished = events.filterIsInstance<ExecEvent.Finished>().single()

    @Test
    fun `一次执行 - 开始 逐行 结束 顺序完整`() {
        listen()
        val runId = ExecJournal.start("echo hi")
        ExecJournal.line(runId, ExecStream.STDOUT, "hi")
        ExecJournal.line(runId, ExecStream.STDERR, "warn")
        ExecJournal.finish(runId, ShellResult(exitCode = 0, stdout = "hi", stderr = "warn"), elapsedMs = 12)

        val started = events[0] as ExecEvent.Started
        assertEquals(runId, started.runId)
        assertEquals("echo hi", started.command)
        val streams = events.filterIsInstance<ExecEvent.Line>().map { it.stream }
        assertEquals(listOf(ExecStream.STDOUT, ExecStream.STDERR), streams)
        val end = finished()
        assertEquals(0, end.exitCode)
        assertNull(end.reason)
        assertNull(end.issue)
        assertFalse(end.linesDropped)
        assertEquals(12, end.elapsedMs)
        assertTrue(events.last() is ExecEvent.Finished)
    }

    @Test
    fun `命令失败 - 给出退出码与人话原因`() {
        listen()
        val runId = ExecJournal.start("cmd missing")
        ExecJournal.finish(
            runId,
            ShellResult(exitCode = 127, stdout = "", stderr = "sh: cmd: inaccessible or not found\n"),
            elapsedMs = 5,
        )
        val end = finished()
        assertEquals(127, end.exitCode)
        assertTrue(end.reason!!.contains("127"))
        assertTrue(end.reason!!.contains("inaccessible or not found"))
        assertNull("命令已执行就不是通道层问题", end.issue)
    }

    @Test
    fun `通道失败 - 带原因归类且没有退出码`() {
        listen()
        val runId = ExecJournal.start("appops get com.example")
        ExecJournal.fail(
            runId,
            ShizukuUnavailableException("Shizuku 未运行"),
            ExecChannelIssue.NOT_RUNNING,
            elapsedMs = 0,
        )
        val end = finished()
        assertNull(end.exitCode)
        assertEquals(ExecChannelIssue.NOT_RUNNING, end.issue)
        assertEquals("Shizuku 未运行", end.error)
        assertEquals("Shizuku 未运行", end.reason)
    }

    @Test
    fun `外层直接拒绝 - 记为开始即结束的一次执行`() {
        listen()
        ExecJournal.reportChannelFailure("settings get global x", "特权通道未就绪", ExecChannelIssue.UNAVAILABLE)
        assertTrue(events.first() is ExecEvent.Started)
        assertEquals("settings get global x", (events[0] as ExecEvent.Started).command)
        val end = finished()
        assertEquals(ExecChannelIssue.UNAVAILABLE, end.issue)
        assertEquals("特权通道未就绪", end.reason)
        assertEquals(2, events.size)
    }

    @Test
    fun `输出行数超过上限 - 停止逐行扇出并如实上报`() {
        listen()
        val runId = ExecJournal.start("logcat -d")
        repeat(ExecJournal.MAX_LINES_PER_RUN + 25) { index ->
            ExecJournal.line(runId, ExecStream.STDOUT, "line $index")
        }
        ExecJournal.finish(runId, ShellResult(exitCode = 0, stdout = "", stderr = ""), elapsedMs = 3)

        assertEquals(ExecJournal.MAX_LINES_PER_RUN, lines().size)
        assertEquals("line 0", lines().first())
        assertEquals("line ${ExecJournal.MAX_LINES_PER_RUN - 1}", lines().last())
        assertTrue(finished().linesDropped)
    }

    @Test
    fun `超长行按上限截断显示`() {
        listen()
        val runId = ExecJournal.start("echo long")
        ExecJournal.line(runId, ExecStream.STDOUT, "x".repeat(ExecJournal.MAX_LINE_CHARS + 50))
        assertEquals(ExecJournal.MAX_LINE_CHARS, lines().single().length)
    }

    @Test
    fun `执行结束后迟到的行不再扇出`() {
        listen()
        val runId = ExecJournal.start("echo late")
        ExecJournal.finish(runId, ShellResult(exitCode = 0, stdout = "", stderr = ""), elapsedMs = 1)
        ExecJournal.line(runId, ExecStream.STDOUT, "late")
        assertTrue(lines().isEmpty())
    }

    @Test
    fun `监听方抛异常 - 不影响流水与后续监听`() {
        val seen = mutableListOf<ExecEvent>()
        val throwing: (ExecEvent) -> Unit = { error("监听方炸了") }
        val healthy: (ExecEvent) -> Unit = { seen += it }
        ExecJournal.addListener(throwing)
        ExecJournal.addListener(healthy)
        try {
            val runId = ExecJournal.start("echo ok")
            ExecJournal.line(runId, ExecStream.STDOUT, "ok")
            ExecJournal.finish(runId, ShellResult(exitCode = 0, stdout = "ok", stderr = ""), elapsedMs = 1)
        } finally {
            ExecJournal.removeListener(throwing)
            ExecJournal.removeListener(healthy)
        }
        assertEquals(listOf("ok"), seen.filterIsInstance<ExecEvent.Line>().map { it.text })
        assertEquals(3, seen.size)
    }

    @Test
    fun `没有监听 - 不抛错且不留计数`() {
        val before = ExecJournal.listenerCount
        val runId = ExecJournal.start("echo quiet")
        ExecJournal.line(runId, ExecStream.STDOUT, "quiet")
        ExecJournal.finish(runId, ShellResult(exitCode = 0, stdout = "", stderr = ""), elapsedMs = 1)
        assertEquals(before, ExecJournal.listenerCount)
    }

    @Test
    fun `按行切分 - 跨读取块的行与多字节字符不被切断`() {
        val text = "第一行：中文 😀 emoji\nsecond line\r\nthird"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val out = mutableListOf<String>()
        val splitter = LineSplitter { out += it }
        // 每次喂 3 个字节：多字节字符与换行都会被切在块中间
        var offset = 0
        while (offset < bytes.size) {
            val length = minOf(3, bytes.size - offset)
            splitter.onBytes(bytes, offset, length)
            offset += length
        }
        splitter.flush()
        assertEquals(listOf("第一行：中文 😀 emoji", "second line", "third"), out)
    }

    @Test
    fun `按行切分 - 只消费喂入的区间`() {
        val bytes = "IGNORED\nkeep me\nIGNORED".toByteArray()
        val start = bytes.indexOfFirst { it == 'k'.code.toByte() }
        val out = mutableListOf<String>()
        val splitter = LineSplitter { out += it }
        splitter.onBytes(bytes, start, "keep me\n".length)
        splitter.flush()
        assertEquals(listOf("keep me"), out)
    }

    @Test
    fun `按行切分 - 超长行分段扇出而不是无界累积`() {
        val out = mutableListOf<String>()
        val splitter = LineSplitter({ out += it }, maxLineBytes = 16)
        splitter.onBytes("a".repeat(40).toByteArray(), 0, 40)
        splitter.flush()
        // 40 字节 = 16 + 16 + 8：前两段按上限，最后一段是尾部
        assertEquals(listOf(16, 16, 8), out.map { it.length })
    }

    @Test
    fun `失败原因 - 成功与各类失败`() {
        assertNull(execFailureReason(null, timedOut = false, streamAbandoned = false, exitCode = 0, stderrTail = null))
        assertNull("stderr 有内容但退出码为 0 不算失败", execFailureReason(null, false, false, 0, "warning"))
        assertEquals("通道不可用", execFailureReason("通道不可用", timedOut = true, streamAbandoned = true, exitCode = 1, stderrTail = "x"))
        assertTrue(execFailureReason(null, timedOut = true, streamAbandoned = false, exitCode = 137, stderrTail = null)!!.contains("超时"))
        assertTrue(execFailureReason(null, timedOut = false, streamAbandoned = true, exitCode = 0, stderrTail = null)!!.contains("输出不完整"))
        assertTrue(execFailureReason(null, false, false, 127, null)!!.contains("127"))
        assertTrue(execFailureReason(null, false, false, 127, null)!!.contains("找不到这条命令"))
        assertTrue(execFailureReason(null, false, false, 126, null)!!.contains("没有执行权限"))
        assertTrue(execFailureReason(null, false, false, 1, "Permission Denial: no")!!.endsWith("Permission Denial: no"))
        assertTrue(execFailureReason(null, false, false, null, null)!!.contains("没有拿到退出码"))
    }

    @Test
    fun `最后一个非空行`() {
        assertNull(lastNonBlankLine(null))
        assertNull(lastNonBlankLine("  \n\n"))
        assertEquals("b", lastNonBlankLine("a\n  b  \n\n"))
        assertEquals("only", lastNonBlankLine("only"))
    }
}
