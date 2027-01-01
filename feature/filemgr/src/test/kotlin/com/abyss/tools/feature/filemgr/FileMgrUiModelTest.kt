package com.abyss.tools.feature.filemgr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 位置 / 面包屑模型与页面文案红线测试（N-FM-001，纯 JVM）。
 */
class FileMgrUiModelTest {

    // ── 面包屑（FR-002）─────────────────────────────────────────────

    @Test
    fun `shell 面包屑从 root 到当前路径逐段可跳`() {
        val crumbs = FsLocation.Shell("/sdcard/Download/zips").crumbs()
        assertEquals(4, crumbs.size)
        assertEquals("root", crumbs[0].display)
        assertEquals(FsLocation.Shell("/"), crumbs[0].location)
        assertEquals(FsLocation.Shell("/sdcard"), crumbs[1].location)
        assertEquals(FsLocation.Shell("/sdcard/Download"), crumbs[2].location)
        assertEquals(FsLocation.Shell("/sdcard/Download/zips"), crumbs[3].location)
        assertTrue(FsLocation.Shell("/").isRoot())
        assertFalse(FsLocation.Shell("/sdcard").isRoot())
    }

    @Test
    fun `local 面包屑两级展示且根判定正确`() {
        val root = FsLocation.Local("应用数据", "/data/user/0/x/files", "/data/user/0/x/files")
        assertTrue(root.isRoot())
        assertEquals(1, root.crumbs().size)
        assertEquals("应用数据", root.crumbs()[0].display)

        val deep = FsLocation.Local("应用数据", "/data/user/0/x/files", "/data/user/0/x/files/a/b")
        assertFalse(deep.isRoot())
        assertEquals(2, deep.crumbs().size)
        assertEquals(FsLocation.Local("应用数据", "/data/user/0/x/files", "/data/user/0/x/files"), deep.crumbs()[0].location)
    }

    @Test
    fun `saf 面包屑首段可回树根`() {
        val loc = FsLocation.Saf(
            treeUri = "content://tree/primary%3A",
            rootDocId = "primary:",
            segments = listOf("Download", "zips"),
        )
        val crumbs = loc.crumbs()
        assertEquals(3, crumbs.size)
        assertEquals("共享存储", crumbs[0].display)
        assertTrue(crumbs[0].location.isRoot())
        assertEquals(listOf("Download", "zips"), (crumbs[2].location as FsLocation.Saf).segments)
        assertFalse(loc.isRoot())
    }

    @Test
    fun `路径拼接`() {
        assertEquals("/sdcard/a", FileMgrIo.joinShellPath("/sdcard", "a"))
        assertEquals("/sdcard/a", FileMgrIo.joinShellPath("/sdcard/", "a"))
        assertEquals("/a", FileMgrIo.joinShellPath("/", "a"))
    }

    // ── 书签默认表 ─────────────────────────────────────────────────

    @Test
    fun `shell 书签表与可写前缀一致`() {
        assertEquals(listOf("/sdcard", "/data/local/tmp", "/system", "/"), ShellBookmarks.all.map { it.path })
        // 两个可写书签必须真的在 WriteGuard 白名单里（一致性由 CI 钉死）
        ShellBookmarks.all.forEach { bookmark ->
            val decision = WriteGuard.decide(bookmark.path)
            if (bookmark.path == "/sdcard" || bookmark.path == "/data/local/tmp") {
                assertTrue("${bookmark.path} 应可写", decision is WriteGuard.Decision.Allowed)
            } else {
                assertTrue("${bookmark.path} 应只读", decision is WriteGuard.Decision.Denied)
            }
        }
    }

    // ── 页面文案红线（诚实边界，NetOptUiModelTest 同款纪律）──────────

    @Test
    fun `页面文案红线·无绝对化与安全承诺`() {
        val forbidden = Regex("绝不|100%|百分百|完美|极速|保证不误删|彻底清理|绝对安全")
        val texts = buildList {
            addAll(ChannelKind.entries.map { it.label })
            addAll(FmPage.entries.map { it.label })
            addAll(ShellBookmarks.all.map { it.path })
            addAll(ViewMode.entries.map { it.label })
            addAll(FmTypes.Kind.entries.map { it.label })
            addAll(SortKey.entries.map { ViewOptions.sortLabel(it) })
            add("shell 通道只接受无控制字符的绝对路径")
            add("已移入回收站")
            add("已读回验证通过")
        }
        val offenders = texts.filter { forbidden.containsMatchIn(it) }
        assertTrue("出现红线宣称：$offenders", offenders.isEmpty())
    }

    // ── 视图选项（C2-1）──────────────────────────────────────────────

    @Test
    fun `视图选项偏好往返一致且坏值回落默认`() {
        val options = ViewOptions(
            viewMode = ViewMode.GRID,
            sortKey = SortKey.SIZE,
            sortDesc = true,
            foldersFirst = false,
            showHidden = true,
        )
        val prefs = options.toPrefs()
        assertEquals("GRID", prefs[ViewOptions.PREF_VIEW_MODE])
        assertEquals("SIZE", prefs[ViewOptions.PREF_SORT_KEY])
        assertEquals("true", prefs[ViewOptions.PREF_SORT_DESC])
        assertEquals("false", prefs[ViewOptions.PREF_FOLDERS_FIRST])
        assertEquals("true", prefs[ViewOptions.PREF_SHOW_HIDDEN])
        assertEquals(options, ViewOptions.fromPrefs { prefs[it] })

        // 空偏好 / 坏值 → 全部回落默认（不猜）
        assertEquals(ViewOptions.DEFAULT, ViewOptions.fromPrefs { null })
        val bad = ViewOptions.fromPrefs { key ->
            when (key) {
                ViewOptions.PREF_VIEW_MODE -> "TABLE"
                ViewOptions.PREF_SORT_KEY -> "BOGUS"
                else -> null
            }
        }
        assertEquals(ViewMode.LIST, bad.viewMode)
        assertEquals(SortKey.NAME, bad.sortKey)
        assertTrue(bad.foldersFirst)
        assertFalse(bad.showHidden)
    }

    @Test
    fun `可见行先过滤隐藏再按选项排序`() {
        // 名字刻意不依赖大小写策略（契约只对 TYPE 规定不区分大小写）
        val rows = listOf(
            row(".hidden", isDir = false, size = 999, modified = 3000, ref = "c"),
            row("bravo.txt", isDir = false, size = 10, modified = 1000, ref = "a"),
            row("Zdir", isDir = true, size = null, modified = 2000, ref = "d"),
            row("alpha.md", isDir = false, size = 50, modified = 500, ref = "b"),
        )
        val options = ViewOptions(sortKey = SortKey.NAME, foldersFirst = true, showHidden = false)
        assertEquals(listOf("Zdir", "alpha.md", "bravo.txt"), options.visible(rows).map { it.name })
        assertEquals(1, options.hiddenCount(rows))

        // 大小降序：null（目录）视为最小 → 末位
        val bySizeDesc = ViewOptions(sortKey = SortKey.SIZE, sortDesc = true, foldersFirst = false, showHidden = true)
        assertEquals(listOf(".hidden", "alpha.md", "bravo.txt", "Zdir"), bySizeDesc.visible(rows).map { it.name })

        // 类型：md < txt，无扩展名排最后
        val byType = ViewOptions(sortKey = SortKey.TYPE, foldersFirst = false, showHidden = false)
        assertEquals(listOf("alpha.md", "bravo.txt", "Zdir"), byType.visible(rows).map { it.name })
    }

    // ── 选择集（C2-2）────────────────────────────────────────────────

    @Test
    fun `选择集切换与全选取消全选`() {
        var selected = emptySet<String>()
        selected = FmSelection.toggle(selected, "a")
        assertEquals(setOf("a"), selected)
        selected = FmSelection.toggle(selected, "b")
        assertEquals(setOf("a", "b"), selected)
        selected = FmSelection.toggle(selected, "a")
        assertEquals(setOf("b"), selected)

        val rows = listOf(row("x", ref = "1"), row("y", ref = "2"), row("z", ref = "3"))
        selected = FmSelection.allRefs(rows)
        assertEquals(setOf("1", "2", "3"), selected)
        // 再点「全选」= 取消全选
        assertEquals(emptySet<String>(), selected - FmSelection.allRefs(rows))
        // rowsFor 保持列表顺序并忽略已消失的 ref
        assertEquals(listOf("y", "z"), FmSelection.rowsFor(setOf("3", "2", "gone"), rows).map { it.name })
        assertTrue(FmSelection.rowsFor(emptySet(), rows).isEmpty())
    }

    // ── 类型判定与命名辅助 ────────────────────────────────────────────

    @Test
    fun `扩展名与类型判定`() {
        assertEquals("txt", FmTypes.extension("a.TXT"))
        assertNull(FmTypes.extension(".bashrc"))
        assertNull(FmTypes.extension("a."))
        assertNull(FmTypes.extension("noext"))
        assertTrue(FmTypes.isHidden(".cache"))
        assertFalse(FmTypes.isHidden("cache"))

        fun kindOf(name: String, isDir: Boolean = false) = FmTypes.kind(row(name, isDir = isDir))
        assertEquals(FmTypes.Kind.FOLDER, kindOf("dir", isDir = true))
        assertEquals(FmTypes.Kind.ARCHIVE, kindOf("a.zip"))
        assertEquals(FmTypes.Kind.ARCHIVE, kindOf("a.TAR.GZ"))
        assertEquals(FmTypes.Kind.APK, kindOf("tool.apk"))
        assertEquals(FmTypes.Kind.IMAGE, kindOf("p.webp"))
        assertEquals(FmTypes.Kind.AUDIO, kindOf("s.flac"))
        assertEquals(FmTypes.Kind.VIDEO, kindOf("v.mkv"))
        assertEquals(FmTypes.Kind.TEXT, kindOf("n.md"))
        assertEquals(FmTypes.Kind.OTHER, kindOf("bin"))
        // 图标键必须是 AbyssIcons 已登记键（防手写漂移炸 UI）
        FmTypes.Kind.entries.forEach { assertTrue(it.iconKey.isNotEmpty()) }
    }

    @Test
    fun `压缩包主名与建议文件名`() {
        assertEquals("a", FmTypes.archiveStem("a.tar.gz"))
        assertEquals("b", FmTypes.archiveStem("b.tbz2"))
        assertEquals("c", FmTypes.archiveStem("c.txz"))
        assertEquals("d", FmTypes.archiveStem("d.zip"))
        assertEquals("e", FmTypes.archiveStem("e.tgz"))
        assertEquals("noext", FmTypes.archiveStem("noext"))

        assertEquals("docs.zip", FmTypes.suggestZipName(listOf(row("docs", isDir = true, ref = "d")), "parent"))
        assertEquals("a.zip", FmTypes.suggestZipName(listOf(row("a.txt", ref = "a")), "parent"))
        assertEquals("parent.zip", FmTypes.suggestZipName(listOf(row("1", ref = "1"), row("2", ref = "2")), "parent"))
        assertEquals("归档.zip", FmTypes.suggestZipName(listOf(row("1", ref = "1"), row("2", ref = "2")), null))
    }

    @Test
    fun `归档条目名三种形态归一`() {
        assertEquals("docs/a.txt", FmTypes.zipEntryName("docs", "/sdcard/docs", "docs/a.txt"))
        assertEquals("docs/a.txt", FmTypes.zipEntryName("docs", "/sdcard/docs", "/sdcard/docs/a.txt"))
        assertEquals("docs/a.txt", FmTypes.zipEntryName("docs", "/sdcard/docs", "a.txt"))
        assertEquals("docs/a.txt", FmTypes.zipEntryName("docs", "/sdcard/docs", "/a.txt"))
        assertEquals("docs/a.txt", FmTypes.zipEntryName("docs", "/sdcard/docs", "docs\\a.txt"))
        assertEquals("docs", FmTypes.zipEntryName("docs", "/sdcard/docs", "docs"))
        // ref 前缀须按段边界匹配：/sdcard/ab 不是 /sdcard/a 的子路径
        assertEquals("docs/ab/c", FmTypes.zipEntryName("docs", "/sdcard/docs", "/sdcard/ab/c"))
    }

    @Test
    fun `八进制校验与归一化`() {
        assertTrue(FmTypes.isOctal("644"))
        assertTrue(FmTypes.isOctal("4755"))
        assertFalse(FmTypes.isOctal("64"))
        assertFalse(FmTypes.isOctal("888"))
        assertFalse(FmTypes.isOctal("0644x"))
        assertEquals("644", FmTypes.normalizeOctal("0644"))
        assertEquals("644", FmTypes.normalizeOctal("644"))
        assertEquals("4755", FmTypes.normalizeOctal("4755"))
    }

    @Test
    fun `父目录与末段`() {
        assertEquals("/a", FmTypes.parentDir("/a/b"))
        assertEquals("/", FmTypes.parentDir("/"))
        assertEquals("/", FmTypes.parentDir("/a"))
        assertEquals("b", FmTypes.lastSegment("/a/b/"))
        assertEquals("root", FmTypes.lastSegment("/"))
    }

    // ── 自定义书签序列化（C2-6）────────────────────────────────────────

    @Test
    fun `书签引用三通道往返一致`() {
        val shell = FsLocation.Shell("/data/local/tmp")
        assertEquals("/data/local/tmp", FmTypes.bookmarkRef(shell))
        assertEquals(shell, FmTypes.locationFromBookmark(ChannelKind.SHELL, FmTypes.bookmarkRef(shell)))
        // 非法 shell 引用 → null（不猜）
        assertNull(FmTypes.locationFromBookmark(ChannelKind.SHELL, "relative/path"))

        val roots = listOf("应用数据" to FsLocation.Local("应用数据", "/data/user/0/x/files", "/data/user/0/x/files"))
        val local = FsLocation.Local("应用数据", "/data/user/0/x/files", "/data/user/0/x/files/sub")
        assertEquals("/data/user/0/x/files/sub", FmTypes.bookmarkRef(local))
        assertEquals(local, FmTypes.locationFromBookmark(ChannelKind.LOCAL, FmTypes.bookmarkRef(local), roots))
        // 不在任何已知根下 → 以自身为根，标签取末段
        val orphan = FmTypes.locationFromBookmark(ChannelKind.LOCAL, "/tmp/other", roots)
        assertEquals(FsLocation.Local("other", "/tmp/other", "/tmp/other"), orphan)
        assertNull(FmTypes.locationFromBookmark(ChannelKind.LOCAL, "nope"))

        val saf = FsLocation.Saf(
            treeUri = "content://tree/primary%3A",
            rootDocId = "primary:",
            segments = listOf("Download", "zips"),
            docId = "ignored",
            docUri = "ignored",
        )
        assertEquals("content://tree/primary%3A|primary:|Download/zips", FmTypes.bookmarkRef(saf))
        val back = FmTypes.locationFromBookmark(ChannelKind.SAF, FmTypes.bookmarkRef(saf))
        assertEquals(FsLocation.Saf("content://tree/primary%3A", "primary:", listOf("Download", "zips")), back)
        assertNull(FmTypes.locationFromBookmark(ChannelKind.SAF, "broken"))
        assertNull(FmTypes.locationFromBookmark(ChannelKind.SAF, "|primary:|a"))
    }

    @Test
    fun `多件分享 MIME 与冲突改名预告`() {
        val mimeOf: (String) -> String = { if (it.endsWith(".png")) "image/png" else "application/octet-stream" }
        assertEquals("image/png", FmTypes.commonMime(listOf("a.png", "b.png"), mimeOf))
        assertEquals("*/*", FmTypes.commonMime(listOf("a.png", "b.bin"), mimeOf))
        assertEquals("*/*", FmTypes.commonMime(emptyList(), mimeOf))

        assertEquals("", FmTypes.conflictRenameHint(setOf("other"), "a.txt"))
        assertEquals("将保存为：a (1).txt", FmTypes.conflictRenameHint(setOf("a.txt"), "a.txt"))
    }

    @Test
    fun `分析页档位标签`() {
        assertEquals(listOf("10 MB", "50 MB", "100 MB", "500 MB"), FmAnalyzer.MIN_BYTES_TIERS.map { FmAnalyzer.tierLabel(it) })
        assertEquals(10L * 1024 * 1024, FmAnalyzer.DEFAULT_MIN_BYTES)
    }

    private fun row(name: String, isDir: Boolean = false, size: Long? = 1L, modified: Long? = 0L, ref: String) =
        FsRow(name = name, isDir = isDir, executable = false, sizeBytes = size, modeOctal = null, modifiedMs = modified, kind = ChannelKind.LOCAL, ref = ref)
}
