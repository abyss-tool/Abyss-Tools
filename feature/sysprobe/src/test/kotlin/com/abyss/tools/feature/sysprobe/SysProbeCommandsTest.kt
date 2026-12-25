package com.abyss.tools.feature.sysprobe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 进程监视器解析器契约测试（N-PMON-001，纯 JVM）。
 *
 * 夹具全部 trimIndent 内嵌本文件 —— ps / dumpsys 的输出格式没有稳定契约可
 * 镜像（toybox 版本与 OEM 漂移），夹具按多 ROM 实测形态手写；「按表头定位
 * 列」「坏行跳过计数」「内核线程判定」这些**行为**才是契约，由断言钉死
 * （NetStatsParserTest 同款纪律）。
 */
class SysProbeCommandsTest {

    // ── ps 解析 ─────────────────────────────────────────────────────

    @Test
    fun `ps 解析·toybox 标准七列`() {
        val dump = """
            PID   PPID  UID  NAME            RSS WCHAN            STATE
            1     0     0    init            2616 do_sigtaction   S
            512   2     0    [kworker/0:1H]  0   0               S
            1234  567   10150 com.example.app 34567 binder_thread_reply S
            2345  1234  10150 com.example.app:service 4096 0 S
        """.trimIndent()
        val snapshot = SysProbeCommands.parseProcesses(dump)
        assertEquals(4, snapshot.rows.size)
        assertEquals(0, snapshot.skippedLines)
        assertFalse(snapshot.userColumn)
        val app = snapshot.rows.first { it.name == "com.example.app" }
        assertEquals(1234, app.pid)
        assertEquals(567, app.ppid)
        assertEquals(10150, app.uid)
        assertEquals(34567L, app.rssKb)
        assertTrue(app.looksLikeApp)
        assertFalse(app.isKernel)
        val worker = snapshot.rows.first { it.name == "[kworker/0:1H]" }
        assertTrue(worker.isKernel)
        assertFalse(worker.looksLikeApp)
        val service = snapshot.rows.first { it.name == "com.example.app:service" }
        assertTrue(service.looksLikeApp)
    }

    @Test
    fun `ps 解析·USER 变体八列`() {
        val dump = """
            USER     PID   PPID  UID    NAME            RSS    WCHAN    STATE
            u0_a150  1234  567   10150  com.example.app 34567  0        S
            root     1     0     0      init            2616   0        S
        """.trimIndent()
        val snapshot = SysProbeCommands.parseProcesses(dump)
        assertEquals(2, snapshot.rows.size)
        assertTrue(snapshot.userColumn)
        val app = snapshot.rows.first { it.name == "com.example.app" }
        assertEquals("u0_a150", app.user)
        assertEquals(1234, app.pid)
        assertEquals(10150, app.uid)
    }

    @Test
    fun `ps 解析·CRLF 与坏行跳过计数`() {
        val dump = "PID PPID UID NAME RSS WCHAN STATE\r\n" +
            "1 0 0 init 2616 0 S\r\n" +
            "bad line\r\n" +
            "999 0 0 com.x.y 100\r\n"
        val snapshot = SysProbeCommands.parseProcesses(dump)
        assertEquals(1, snapshot.rows.size)
        assertEquals(2, snapshot.skippedLines)
        assertEquals("init", snapshot.rows[0].name)
    }

    @Test
    fun `ps 解析·无表头或空输出整体拒绝`() {
        val empty = SysProbeCommands.parseProcesses("")
        assertTrue(empty.rows.isEmpty())
        val garbage = SysProbeCommands.parseProcesses("just some text\nwithout header")
        assertTrue(garbage.rows.isEmpty())
        assertTrue(garbage.skippedLines > 0)
    }

    // ── 过滤 ────────────────────────────────────────────────────────

    @Test
    fun `过滤档与搜索`() {
        val rows = listOf(
            SysProbeCommands.PsRow(1, 0, 0, null, "init", 2616, null, "S"),
            SysProbeCommands.PsRow(512, 2, 0, null, "[kworker/0:1H]", 0, null, "S"),
            SysProbeCommands.PsRow(1234, 567, 10150, null, "com.example.app", 34567, null, "S"),
        )
        assertEquals(3, SysProbeCommands.filter(rows, SysProbeCommands.Filter.ALL, "").size)
        assertEquals(1, SysProbeCommands.filter(rows, SysProbeCommands.Filter.APPS, "").size)
        assertEquals(1, SysProbeCommands.filter(rows, SysProbeCommands.Filter.KERNEL, "").size)
        assertEquals(1, SysProbeCommands.filter(rows, SysProbeCommands.Filter.ALL, "example").size)
        assertEquals(1, SysProbeCommands.filter(rows, SysProbeCommands.Filter.ALL, "1234").size)
        assertEquals(0, SysProbeCommands.filter(rows, SysProbeCommands.Filter.ALL, "无匹配").size)
    }

    // ── /proc/meminfo 解析 ─────────────────────────────────────────

    @Test
    fun `proc meminfo 前四行解析`() {
        val dump = """
            MemTotal:       11603400 kB
            MemFree:         1234568 kB
            MemAvailable:    4567890 kB
            Buffers:          234567 kB
            Cached:          1234567 kB
        """.trimIndent()
        val info = SysProbeCommands.parseProcMeminfo(dump)
        assertEquals(11603400L, info.totalKb)
        assertEquals(1234568L, info.freeKb)
        assertEquals(4567890L, info.availableKb)
        assertEquals(234567L, info.buffersKb)
    }

    @Test
    fun `proc meminfo 坏行跳过`() {
        val info = SysProbeCommands.parseProcMeminfo("MemTotal: notanumber kB\nMemFree: 100 kB\n")
        assertNull(info.totalKb)
        assertEquals(100L, info.freeKb)
    }

    // ── dumpsys meminfo 解析 ────────────────────────────────────────

    @Test
    fun `dumpsys meminfo 分项解析`() {
        val dump = """
            Applications Memory Usage (in Kilobytes):
            Uptime: 123456 Awake: 65432

            ** MEMINFO in pid 1234 [com.example.app] **
                               Pss  Private  Private  SwapPss     Rss
                             Total   Dirty    Clean    Dirty    Total
                            ------  ------   ------   ------   ------
              Native Heap   12345    11000      234        0    13000
              Dalvik Heap     678      567       89        0      800
            ...
                    TOTAL PSS:   23456
                                 CPU: 12.3%
                                 Views:       123       ViewRootImpl:        1
                         AppContexts:         4          Activities:         2
        """.trimIndent()
        val detail = SysProbeCommands.parseMemDetail(dump)
        assertEquals(12345L, detail.nativeHeapPss)
        assertEquals(678L, detail.dalvikHeapPss)
        assertEquals(23456L, detail.totalPss)
        assertEquals(123, detail.views)
        assertEquals(1, detail.viewRoots)
        assertEquals(4, detail.appContexts)
        assertEquals(2, detail.activities)
    }

    @Test
    fun `dumpsys meminfo 老版 TOTAL 行形态`() {
        val dump = """
                   Pss  Private
                 Total   Dirty
                ------  ------
              Native Heap   100
              TOTAL PSS:    250
        """.trimIndent()
        val detail = SysProbeCommands.parseMemDetail(dump)
        assertEquals(100L, detail.nativeHeapPss)
        assertEquals(250L, detail.totalPss)
    }

    @Test
    fun `dumpsys meminfo 读不到全部为 null 不猜`() {
        val detail = SysProbeCommands.parseMemDetail("完全无关的输出")
        assertNull(detail.nativeHeapPss)
        assertNull(detail.totalPss)
        assertNull(detail.views)
    }

    // ── 命令形态（钉死）─────────────────────────────────────────────

    @Test
    fun `命令形态钉死`() {
        assertEquals(
            "ps -A -o PID,PPID,UID,NAME,RSS,WCHAN,STATE",
            SysProbeCommands.processList(),
        )
        assertEquals("dumpsys meminfo 1234", SysProbeCommands.meminfoOf(1234))
        assertEquals("cat /proc/meminfo", SysProbeCommands.procMeminfo())
        assertEquals("am force-stop com.example.app", SysProbeCommands.forceStop("com.example.app"))
        assertEquals("pidof com.example.app", SysProbeCommands.pidOf("com.example.app"))
    }

    @Test
    fun `强停包名白名单拒绝注入`() {
        try {
            SysProbeCommands.forceStop("com.example.app; rm -rf /")
            org.junit.Assert.fail("注入样包名必须被拒绝")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("非法"))
        }
    }
}
