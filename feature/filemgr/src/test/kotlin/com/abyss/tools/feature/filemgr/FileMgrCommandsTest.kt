package com.abyss.tools.feature.filemgr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 指令编排与解析器契约测试（N-FM-001，纯 JVM）。
 *
 * 夹具全部 trimIndent 内嵌本文件（不落资源文件）—— ls / stat / df 的输出格式
 * 没有稳定契约可镜像（toybox 版本与 OEM 漂移），夹具按多 ROM 实测形态手写；
 * 「红线前缀拒绝」「无名无元数据降级」「批量 1:1 对位」这些**行为**才是本模块
 * 的契约，由断言钉死（netstats / cleaner 同款纪律）。
 */
class FileMgrCommandsTest {

    // ── 命令形态（被 CI 钉死，改动即视为破坏契约）──────────────────

    @Test
    fun `列表命令形态`() {
        assertEquals("ls -1a -F '/sdcard'", FileMgrCommands.listDir("/sdcard"))
        assertEquals("ls -1a -F '/data/user/0'", FileMgrCommands.listDir("/data/user/0"))
    }

    @Test
    fun `stat 批量形态与上限`() {
        assertEquals(
            "stat -c '%F|%a|%s|%Y' '/sdcard/a' '/sdcard/b'",
            FileMgrCommands.statBatch(listOf("/sdcard/a", "/sdcard/b")),
        )
        try {
            FileMgrCommands.statBatch((1..FileMgrCommands.STAT_BATCH_LIMIT + 1).map { "/x/$it" })
            fail("超出批量上限必须拒绝")
        } catch (expected: IllegalArgumentException) {
        }
    }

    @Test
    fun `读回与查询命令形态`() {
        assertEquals("ls -d '/sdcard/Download'", FileMgrCommands.exists("/sdcard/Download"))
        assertEquals("stat -c '%s' '/sdcard/a.mp4'", FileMgrCommands.fileSize("/sdcard/a.mp4"))
        assertEquals("df -P '/data'", FileMgrCommands.diskFree("/data"))
    }

    @Test
    fun `写命令形态与红名单拒绝`() {
        assertEquals("mkdir '/sdcard/新目录'", FileMgrCommands.mkdir("/sdcard/新目录"))
        assertEquals("mv '/sdcard/a' '/sdcard/b'", FileMgrCommands.move("/sdcard/a", "/sdcard/b"))
        assertEquals("rm -rf '/sdcard/a'", FileMgrCommands.remove("/sdcard/a"))
        assertEquals("cp -r '/sdcard/a' '/sdcard/b'", FileMgrCommands.copyTree("/sdcard/a", "/sdcard/b"))
        // 红线前缀显式拒绝（fail-closed，不是运行时才碰壁）
        for (red in listOf("/proc/x", "/sys/x", "/system/x", "/vendor/x", "/product/x", "/odm/x", "/dev/x")) {
            try {
                FileMgrCommands.mkdir(red)
                fail("红线前缀必须被静态拒绝：$red")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message!!.contains("拒绝"))
            }
        }
        // 只读前缀（shell uid 不可写）同样静态拒绝
        try {
            FileMgrCommands.mkdir("/data/misc")
            fail("非白名单前缀必须被拒绝")
        } catch (expected: IllegalArgumentException) {
        }
        // .. 段不提供写入（字符串前缀匹配挡不住路径语义逃逸，显式拒绝）
        try {
            FileMgrCommands.mkdir("/sdcard/../..")
            fail("含 .. 的写入路径必须被拒绝")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains(".."))
        }
    }

    @Test
    fun `搜索与分块命令形态（注入面收敛）`() {
        val command = FileMgrCommands.findNames("/sdcard", "a; rm -rf /")
        assertTrue(command.startsWith("find '/sdcard' -maxdepth ${FileMgrCommands.FIND_MAX_DEPTH}"))
        assertTrue(command.contains("grep -iF -- 'a; rm -rf /'"))
        assertTrue(command.endsWith("|| true"))
        assertEquals(
            "dd if='/sdcard/a' bs=${FileMgrCommands.SHELL_IO_CHUNK_BYTES} skip=0 count=1 2>/dev/null | base64",
            FileMgrCommands.readChunk("/sdcard/a", 0),
        )
    }

    @Test
    fun `条目名白名单`() {
        assertTrue(FileMgrCommands.isLegalEntryName("新文件夹"))
        assertTrue(FileMgrCommands.isLegalEntryName("a b.txt"))
        assertFalse(FileMgrCommands.isLegalEntryName(""))
        assertFalse(FileMgrCommands.isLegalEntryName("."))
        assertFalse(FileMgrCommands.isLegalEntryName(".."))
        assertFalse(FileMgrCommands.isLegalEntryName("a/b"))
        assertFalse("名".repeat(256).let(FileMgrCommands::isLegalEntryName))
    }

    // ── ls 解析（多 ROM 形态）──────────────────────────────────────

    @Test
    fun `ls 解析·toybox 标准形态`() {
        val fixture = """
            .
            ..
            Android/
            Download/
            a.txt
            run.sh*
            link@
            pipe.fifo|
        """.trimIndent()
        val entries = FileMgrCommands.parseLs(fixture)
        assertEquals(6, entries.size)
        val byName = entries.associateBy { it.name }
        assertTrue(byName.getValue("Android").isDir)
        assertTrue(byName.getValue("run.sh").isExecutable)
        assertTrue(byName.getValue("link").isSymlink)
        assertEquals('|', byName.getValue("pipe.fifo").marker)
        assertEquals(null, byName.getValue("a.txt").marker)
    }

    @Test
    fun `ls 解析·空目录与空白输出`() {
        assertTrue(FileMgrCommands.parseLs("").isEmpty())
        assertTrue(FileMgrCommands.parseLs("\n\n").isEmpty())
    }

    @Test
    fun `ls 解析·CRLF 与空格名`() {
        val fixture = "my dir/\r\nplain file\r\n"
        val entries = FileMgrCommands.parseLs(fixture)
        assertEquals(2, entries.size)
        assertTrue(entries[0].isDir)
        assertEquals("plain file", entries[1].name)
    }

    // ── stat 批量解析（1:1 对位）────────────────────────────────────

    @Test
    fun `stat 解析·标准批量`() {
        val output = """
            directory|755|4096|1735000000
            regular file|-|1024|1735000001
        """.trimIndent()
        val fields = FileMgrCommands.parseStatBatch(output, expectedCount = 2).getOrThrow()
        assertTrue(fields[0].isDirectory)
        assertEquals(755.toString(), fields[0].modeOctal)
        assertEquals(1024L, fields[1].sizeBytes)
    }

    @Test
    fun `stat 解析·行数不符整批拒收`() {
        val result = FileMgrCommands.parseStatBatch("regular file|644|10|1", expectedCount = 2)
        assertTrue(result.isFailure)
    }

    @Test
    fun `stat 解析·坏行整批拒收`() {
        assertTrue(FileMgrCommands.parseStatBatch("broken-line", 1).isFailure)
        assertTrue(FileMgrCommands.parseStatBatch("regular file|644|NaN|1", 1).isFailure)
        assertTrue(FileMgrCommands.parseStatBatch("regular file|644|10|bad", 1).isFailure)
    }

    // ── df 解析 ─────────────────────────────────────────────────────

    @Test
    fun `df 解析·POSIX 两行形态`() {
        val fixture = """
            Filesystem   1024-blocks     Used Available Capacity Mounted on
            /data        116050996 80232116  35818880      70% /data
        """.trimIndent()
        val rows = FileMgrCommands.parseDf(fixture)
        assertEquals(1, rows.size)
        val row = rows[0]
        assertEquals("/data", row.filesystem)
        assertEquals(116050996L, row.totalKb)
        assertEquals(80232116L, row.usedKb)
        assertEquals(35818880L, row.availKb)
    }

    @Test
    fun `df 解析·坏行跳过不猜`() {
        val fixture = """
            Filesystem   1024-blocks     Used Available Capacity Mounted on
            not-a-df-line
            /data        999999    1    2    3% /data
        """.trimIndent()
        assertEquals(1, FileMgrCommands.parseDf(fixture).size)
    }

    // ── 搜索结果解析 ────────────────────────────────────────────────

    @Test
    fun `find 结果·绝对路径过滤与上限`() {
        val paths = (1..600).joinToString("\n") { "/sdcard/file-$it" } + "\n\nrelative-not-abs\n"
        val parsed = FileMgrCommands.parseFindPaths(paths)
        assertEquals(FileMgrCommands.FIND_RESULT_CAP, parsed.size)
        assertTrue(parsed.all { it.startsWith("/") })
    }

    // ── WriteGuard 裁决（FR-005 红线，穷举钉死）────────────────────

    @Test
    fun `WriteGuard 白名单前缀与段边界`() {
        assertTrue(WriteGuard.decide("/sdcard") is WriteGuard.Decision.Allowed)
        assertTrue(WriteGuard.decide("/sdcard/") is WriteGuard.Decision.Allowed)
        assertTrue(WriteGuard.decide("/storage/emulated/0/Download/a") is WriteGuard.Decision.Allowed)
        assertTrue(WriteGuard.decide("/data/local/tmp/x") is WriteGuard.Decision.Allowed)
        // 段边界：tmp2 不在白名单
        assertTrue(WriteGuard.decide("/data/local/tmp2") is WriteGuard.Decision.Denied)
        assertTrue(WriteGuard.decide("/data/local") is WriteGuard.Decision.Denied)
        assertTrue(WriteGuard.decide("/storage/emulated") is WriteGuard.Decision.Denied)
    }

    @Test
    fun `WriteGuard 红线前缀给明确理由`() {
        val decision = WriteGuard.decide("/system/build.prop")
        assertTrue(decision is WriteGuard.Decision.Denied)
        assertTrue((decision as WriteGuard.Decision.Denied).reason.contains("只读系统分区"))
    }

    @Test
    fun `FsBytes 人话化边界`() {
        assertEquals("0 B", FsBytes.format(0))
        assertEquals("512 B", FsBytes.format(512))
        assertEquals("1.0 KB", FsBytes.format(1024))
        assertEquals("1.5 MB", FsBytes.format(1024 * 1024 + 512 * 1024))
    }
}
