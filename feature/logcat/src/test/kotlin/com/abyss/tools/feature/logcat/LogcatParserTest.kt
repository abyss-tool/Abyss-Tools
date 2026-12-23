package com.abyss.tools.feature.logcat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `N-LOG-001` 契约测试：夹具全部以 trimIndent() 内嵌本文件（logcat -v time
 * 的行形态没有跨版本稳定契约可镜像 —— 与 NetStatsParserTest 同口径，夹具按
 * Android 8~14 实测形态手写）。「识别行结构化 / 未识别行原样保留 / raw 逐字节
 * 还原 / 窗口与过滤 / 命令零用户输入面」这些**行为**才是本模块的契约，由
 * 断言钉死。
 */
class LogcatParserTest {

    private val sample = """
        12-24 09:15:32.104 D/WindowManager( 1234): addWindow win=Window{a1b2c3}
        12-24 09:15:32.556 I/chatty  (  987): identical 10 lines
        12-24 09:15:33.001 W/ActivityManager( 1234): Timeout in broadcast BroadcastRecord
        12-24 09:15:33.777 E/AndroidRuntime( 5678): FATAL EXCEPTION: main
        12-24 09:15:34.002 F/DEBUG   (  999): Abort message: 'libbase'
        --------- beginning of main
    """.trimIndent()

    @Test
    fun `识别行四要素结构化（时间级别标签pid）`() {
        val result = LogcatParser.parse(sample)
        // 5 行识别 + 1 行原始（beginning 分隔线）
        assertEquals(6, result.lines.size)
        assertEquals(5, result.parsedCount)

        val first = result.lines[0]
        assertEquals("12-24 09:15:32.104", first.timestamp)
        assertEquals(LogcatParser.Level.DEBUG, first.level)
        assertEquals("WindowManager", first.tag)
        assertEquals(1234, first.pid)
        assertEquals("addWindow win=Window{a1b2c3}", first.message)
    }

    @Test
    fun `标签尾部空格剥除（chatty 形态）且 pid 双空格命中`() {
        val result = LogcatParser.parse(sample)
        val chatty = result.lines[1]
        assertEquals(LogcatParser.Level.INFO, chatty.level)
        assertEquals("chatty", chatty.tag)
        assertEquals(987, chatty.pid)
    }

    @Test
    fun `未识别行原样保留且不计入识别数`() {
        val result = LogcatParser.parse(sample)
        val raw = result.lines[5]
        assertNull(raw.timestamp)
        assertNull(raw.level)
        assertNull(raw.tag)
        assertNull(raw.pid)
        assertEquals("--------- beginning of main", raw.message)
        assertEquals("--------- beginning of main", raw.raw)
    }

    @Test
    fun `raw 字段逐字节还原（导出契约）`() {
        val result = LogcatParser.parse(sample)
        // 导出分享 = joinToString(raw)：重组结果与输入行集合逐字节一致。
        val rebuilt = result.lines.joinToString("\n") { it.raw }
        assertEquals(sample, rebuilt)
    }

    @Test
    fun `空输入返回空结果（fail-closed 不抛）`() {
        val result = LogcatParser.parse("")
        assertTrue(result.lines.isEmpty())
        assertEquals(0, result.parsedCount)
    }

    @Test
    fun `CRLF 行尾剥除（Windows 式换气防御）`() {
        val crlf = "12-24 09:15:32.104 D/Tag( 1): msg\r\n12-24 09:15:32.105 E/Tag( 1): bad\r\n"
        val result = LogcatParser.parse(crlf)
        assertEquals(2, result.lines.size)
        assertEquals("msg", result.lines[0].message)
        assertEquals("bad", result.lines[1].message)
        assertEquals(2, result.parsedCount)
    }

    @Test
    fun `pid 无空格形态同样命中`() {
        val noSpace = "12-24 09:15:32.104 W/Tag(12345): message"
        val result = LogcatParser.parse(noSpace)
        assertEquals(12345, result.lines[0].pid)
        assertEquals(LogcatParser.Level.WARN, result.lines[0].level)
    }

    // ── 过滤契约（LogcatFilter）──────────────────────────────────────

    @Test
    fun `最低级别过滤边界（null 级别原始行只进全部档）`() {
        val result = LogcatParser.parse(sample)
        val all = result.lines.filter { LogcatFilter().matches(it) }
        assertEquals(6, all.size)

        val warnAndUp = result.lines.filter {
            LogcatFilter(minLevel = LogcatParser.Level.WARN).matches(it)
        }
        // W / E / F 三行；I / D 两行与「beginning」原始行（null 级别）全部不可见
        assertEquals(3, warnAndUp.size)
        assertTrue(warnAndUp.all { it.level != null && it.level.ordinal >= LogcatParser.Level.WARN.ordinal })
    }

    @Test
    fun `关键字过滤命中标签或消息（大小写不敏感）`() {
        val result = LogcatParser.parse(sample)
        val byTag = result.lines.filter { LogcatFilter(keyword = "androidruntime").matches(it) }
        assertEquals(1, byTag.size)
        assertEquals(LogcatParser.Level.ERROR, byTag[0].level)

        val byMessage = result.lines.filter { LogcatFilter(keyword = "broadcast").matches(it) }
        assertEquals(1, byMessage.size)
        assertEquals(LogcatParser.Level.WARN, byMessage[0].level)

        val miss = result.lines.filter { LogcatFilter(keyword = "不存在关键字xyz").matches(it) }
        assertTrue(miss.isEmpty())
    }

    @Test
    fun `空白关键字等于不过滤（trim 口径）`() {
        val result = LogcatParser.parse(sample)
        val blank = result.lines.filter { LogcatFilter(keyword = "   ").matches(it) }
        assertEquals(6, blank.size)
    }

    // ── 查询编排契约（LogcatQuery）──────────────────────────────────

    @Test
    fun `dump 命令拼接零用户输入面`() {
        assertEquals(
            "logcat -d -v time -b crash -t 2000",
            LogcatQuery.dump(LogcatQuery.Buffer.CRASH),
        )
        assertEquals(
            "logcat -d -v time -b main -t 500",
            LogcatQuery.dump(LogcatQuery.Buffer.MAIN, tailLines = 500),
        )
    }

    @Test
    fun `缓冲区枚举与命令实参一致`() {
        LogcatQuery.Buffer.entries.forEach { buffer ->
            val command = LogcatQuery.dump(buffer)
            assertTrue("命令应含 -b ${buffer.arg}: $command", command.contains("-b ${buffer.arg} "))
            assertEquals(buffer, LogcatQuery.Buffer.ofArg(buffer.arg))
        }
        assertNull(LogcatQuery.Buffer.ofArg("不存在"))
    }

    @Test
    fun `级别档位序（ordinal 即严重度序）`() {
        val order = listOf(
            LogcatParser.Level.VERBOSE,
            LogcatParser.Level.DEBUG,
            LogcatParser.Level.INFO,
            LogcatParser.Level.WARN,
            LogcatParser.Level.ERROR,
            LogcatParser.Level.FATAL,
        )
        assertEquals(order, LogcatParser.Level.entries.toList())
        assertFalse(LogcatParser.Level.WARN.ordinal < LogcatParser.Level.DEBUG.ordinal)
    }
}
