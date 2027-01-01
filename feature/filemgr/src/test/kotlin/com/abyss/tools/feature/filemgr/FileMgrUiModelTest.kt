package com.abyss.tools.feature.filemgr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            add("shell 通道只接受无控制字符的绝对路径")
            add("已移入回收站")
            add("已读回验证通过")
        }
        val offenders = texts.filter { forbidden.containsMatchIn(it) }
        assertTrue("出现红线宣称：$offenders", offenders.isEmpty())
    }
}
