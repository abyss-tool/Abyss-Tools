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

    // ── 排序（视图选项：四键 × 升降 × 文件夹优先）──────────────────────

    private fun row(
        name: String,
        isDir: Boolean = false,
        size: Long? = null,
        modified: Long? = null,
    ): FsRow = FsRow(name, isDir, executable = false, sizeBytes = size, modeOctal = null, modifiedMs = modified, kind = ChannelKind.SHELL, ref = "/sdcard/$name")

    @Test
    fun `sortRows 名称升降与大小写`() {
        val rows = listOf(row("b.txt"), row("A.txt"), row("c.txt"), row("a.txt"))
        assertEquals(listOf("A.txt", "a.txt", "b.txt", "c.txt"), FileMgrCommands.sortRows(rows, SortKey.NAME, false, false).map { it.name })
        assertEquals(listOf("c.txt", "b.txt", "A.txt", "a.txt"), FileMgrCommands.sortRows(rows, SortKey.NAME, true, false).map { it.name })
    }

    @Test
    fun `sortRows 大小与修改时间 null 视为最小`() {
        val rows = listOf(row("unknown.txt", size = null), row("big.bin", size = 900), row("small.bin", size = 10))
        assertEquals(
            listOf("unknown.txt", "small.bin", "big.bin"),
            FileMgrCommands.sortRows(rows, SortKey.SIZE, false, false).map { it.name },
        )
        // 降序：null 仍是最小，排到最后。
        assertEquals(
            listOf("big.bin", "small.bin", "unknown.txt"),
            FileMgrCommands.sortRows(rows, SortKey.SIZE, true, false).map { it.name },
        )
        val byTime = listOf(row("old", modified = 100L), row("noTime", modified = null), row("new", modified = 200L))
        assertEquals(
            listOf("noTime", "old", "new"),
            FileMgrCommands.sortRows(byTime, SortKey.MODIFIED, false, false).map { it.name },
        )
        assertEquals(
            listOf("new", "old", "noTime"),
            FileMgrCommands.sortRows(byTime, SortKey.MODIFIED, true, false).map { it.name },
        )
    }

    @Test
    fun `sortRows 类型按扩展名且无扩展名恒排最后`() {
        val rows = listOf(row("README"), row("a.ZIP"), row("b.pdf"), row("notes.txt"), row(".bashrc"), row("trailing."))
        // 扩展名不区分大小写（ZIP → zip）；无扩展名一组保持输入顺序。
        assertEquals(
            listOf("b.pdf", "notes.txt", "a.ZIP", "README", ".bashrc", "trailing."),
            FileMgrCommands.sortRows(rows, SortKey.TYPE, false, false).map { it.name },
        )
        // 降序只反转扩展名序，无扩展名 / 隐藏文件仍在最后。
        assertEquals(
            listOf("a.ZIP", "notes.txt", "b.pdf", "README", ".bashrc", "trailing."),
            FileMgrCommands.sortRows(rows, SortKey.TYPE, true, false).map { it.name },
        )
    }

    @Test
    fun `sortRows 文件夹优先与稳定排序`() {
        val rows = listOf(row("zDir", isDir = true), row("a.txt"), row("aDir", isDir = true), row("b.txt"))
        assertEquals(
            listOf("aDir", "zDir", "a.txt", "b.txt"),
            FileMgrCommands.sortRows(rows, SortKey.NAME, false, true).map { it.name },
        )
        // 不区分大小写时键相同的行保持输入顺序（稳定）。
        val same = listOf(row("B.txt"), row("b.txt"), row("A.txt"), row("a.txt"))
        assertEquals(
            listOf("A.txt", "a.txt", "B.txt", "b.txt"),
            FileMgrCommands.sortRows(same, SortKey.NAME, false, false).map { it.name },
        )
        // foldersFirst=false：目录与文件按键混排。
        assertEquals(
            listOf("a.txt", "aDir", "b.txt", "zDir"),
            FileMgrCommands.sortRows(rows, SortKey.NAME, false, false).map { it.name },
        )
        // 目录按类型排序时没有扩展名：与无扩展名文件同组。
        val mixed = listOf(row("dir.old", isDir = true), row("x.md"))
        assertEquals(listOf("x.md", "dir.old"), FileMgrCommands.sortRows(mixed, SortKey.TYPE, false, false).map { it.name })
    }

    @Test
    fun `sortRows 单行与空列表原样返回`() {
        val empty = emptyList<FsRow>()
        assertEquals(empty, FileMgrCommands.sortRows(empty, SortKey.NAME, true, true))
        val single = listOf(row("only"))
        assertEquals(single, FileMgrCommands.sortRows(single, SortKey.SIZE, true, false))
    }

    // ── 冲突改名 ───────────────────────────────────────────────────

    @Test
    fun `conflictRename 空闲名原样返回`() {
        assertEquals("a.txt", FileMgrCommands.conflictRename(setOf("b.txt"), "a.txt"))
        assertEquals("a.txt", FileMgrCommands.conflictRename(emptySet(), "a.txt"))
    }

    @Test
    fun `conflictRename 序号插在扩展名之前`() {
        assertEquals("a (1).txt", FileMgrCommands.conflictRename(setOf("a.txt"), "a.txt"))
        // 已占用的序号跳过。
        assertEquals("a (3).txt", FileMgrCommands.conflictRename(setOf("a.txt", "a (1).txt", "a (2).txt"), "a.txt"))
        // 只认最后一个扩展名；无扩展名直接追加；点开头隐藏文件不当作扩展名。
        assertEquals("a.tar (1).gz", FileMgrCommands.conflictRename(setOf("a.tar.gz"), "a.tar.gz"))
        assertEquals("Downloads (1)", FileMgrCommands.conflictRename(setOf("Downloads"), "Downloads"))
        assertEquals(".bashrc (1)", FileMgrCommands.conflictRename(setOf(".bashrc"), ".bashrc"))
    }

    // ── 存储分析命令与解析 ───────────────────────────────────────────

    @Test
    fun `大文件与目录占用命令形态及参数收敛`() {
        assertEquals(
            "find '/sdcard' -type f -size +1048576c 2>/dev/null | head -n 50",
            FileMgrCommands.largeFiles("/sdcard", 1_048_576L, 50),
        )
        // 越界数字收敛进合法区间（0 → 1 字节；离谱上限 → 500）。
        assertEquals(
            "find '/sdcard' -type f -size +1c 2>/dev/null | head -n 500",
            FileMgrCommands.largeFiles("/sdcard", 0L, 999_999),
        )
        assertEquals(
            "find '/sdcard' -type f -size +1000000000000c 2>/dev/null | head -n 1",
            FileMgrCommands.largeFiles("/sdcard", Long.MAX_VALUE, 0),
        )
        assertEquals(
            "cd '/sdcard/Download' && du -sk -- * .[!.]* 2>/dev/null | sort -rn | head -n 30",
            FileMgrCommands.dirSizes("/sdcard/Download", 30),
        )
        assertEquals(
            "cd '/sdcard' && du -sk -- * .[!.]* 2>/dev/null | sort -rn | head -n 1",
            FileMgrCommands.dirSizes("/sdcard", -5),
        )
        // 相对路径 / 含控制字符一律拒绝。
        try {
            FileMgrCommands.largeFiles("sdcard", 1L, 1)
            fail("相对路径必须被拒绝")
        } catch (expected: IllegalArgumentException) {
        }
        try {
            FileMgrCommands.dirSizes("/sdcard/evil\nname", 10)
            fail("含换行的路径必须被拒绝")
        } catch (expected: IllegalArgumentException) {
        }
    }

    @Test
    fun `parseSizePaths 单字段与 stat 批量格式都按位置对位`() {
        val paths = listOf("/sdcard/a.bin", "/sdcard/b.bin")
        val single = FileMgrCommands.parseSizePaths("1024\n2048\n", paths).getOrThrow()
        assertEquals(listOf(1024L, 2048L), single.map { it.sizeBytes })
        assertEquals("/sdcard/b.bin", single[1].path)
        val batch = FileMgrCommands.parseSizePaths("regular file|644|10|1735000000\nregular file|600|20|1735000001", paths).getOrThrow()
        assertEquals(listOf(10L, 20L), batch.map { it.sizeBytes })
    }

    @Test
    fun `parseSizePaths 对位失败整批拒收`() {
        val paths = listOf("/sdcard/a.bin", "/sdcard/b.bin")
        assertTrue(FileMgrCommands.parseSizePaths("1", paths).isFailure)
        assertTrue(FileMgrCommands.parseSizePaths("1\n2\n3", paths).isFailure)
        assertTrue(FileMgrCommands.parseSizePaths("abc\n2", paths).isFailure)
        assertTrue(FileMgrCommands.parseSizePaths("-5\n2", paths).isFailure)
        assertTrue(FileMgrCommands.parseSizePaths("regular file|644|bad|1\nregular file|644|2|1", paths).isFailure)
        assertTrue(FileMgrCommands.parseSizePaths("", emptyList()).isFailure)
    }

    @Test
    fun `parseDirSizes 制表符与空格分隔都认且坏行跳过`() {
        val output = "4096\tDownload\n12 my dir\n\tNoSize\nnot-a-number\tX\n\n-4\tNeg\n"
        val rows = FileMgrCommands.parseDirSizes(output)
        assertEquals(listOf("Download" to 4096L, "my dir" to 12L), rows.map { it.path to it.sizeKb })
        // 传入 baseDir 拼回绝对路径。
        val absolute = FileMgrCommands.parseDirSizes("4096\tDownload", baseDir = "/sdcard/")
        assertEquals("/sdcard/Download", absolute.single().path)
        assertTrue(FileMgrCommands.parseDirSizes("").isEmpty())
    }

    // ── chmod 校验 ──────────────────────────────────────────────────

    @Test
    fun `chmod 命令形态与白名单前缀`() {
        assertEquals("chmod 644 '/sdcard/a.txt'", FileMgrCommands.chmod("/sdcard/a.txt", "644"))
        assertEquals("chmod 0755 '/data/local/tmp/run.sh'", FileMgrCommands.chmod("/data/local/tmp/run.sh", "0755"))
        for (red in listOf("/system/build.prop", "/data/misc/x", "/proc/x", "/sdcard/../etc")) {
            try {
                FileMgrCommands.chmod(red, "644")
                fail("非白名单前缀必须被拒绝：$red")
            } catch (expected: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `chmod 非法权限位拒绝`() {
        for (bad in listOf("", "8", "12", "abcd", "00", "12345", "7 7 7", "-1", "0x1")) {
            try {
                FileMgrCommands.chmod("/sdcard/a.txt", bad)
                fail("非法权限位必须被拒绝：$bad")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message.orEmpty().contains("八进制"))
            }
        }
    }
}
