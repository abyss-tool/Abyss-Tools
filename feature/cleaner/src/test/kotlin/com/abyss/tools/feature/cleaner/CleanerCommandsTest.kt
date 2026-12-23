package com.abyss.tools.feature.cleaner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * `N-CLN-001` 契约测试：命令拼接（包名 / 路径白名单）、分组列表解析、残留判定
 * （保留数据不误判）、占用解析与人话化 —— 这些**行为**是本模块的契约。
 */
class CleanerCommandsTest {

    private val dirsDump = """
        /sdcard/Android/data:
        com.vendor.installed
        com.vendor.orphan
        com.vendor.keptdata

        /sdcard/Android/obb:
        com.vendor.game.orphan
        com.vendor.installed
    """.trimIndent()

    private val knownDump = """
        package:com.vendor.installed
        package:com.vendor.keptdata
        package:com.vendor.systemapp
    """.trimIndent()

    @Test
    fun `只读命令形态固定`() {
        assertEquals("ls -1 /sdcard/Android/data /sdcard/Android/obb", CleanerCommands.listDataDirs())
        assertEquals("pm list packages -u --user 0", CleanerCommands.listKnownPackages())
        assertEquals("find /sdcard -maxdepth 5 -type d -empty", CleanerCommands.findEmptyDirs())
        assertEquals("du -sk /sdcard/*/", CleanerCommands.diskUsage())
    }

    @Test
    fun `分组列表解析按根目录切换`() {
        val dirs = CleanerCommands.parseDataDirs(dirsDump)
        assertEquals(listOf("com.vendor.installed", "com.vendor.orphan", "com.vendor.keptdata"), dirs[CleanerCommands.Section.DATA])
        assertEquals(listOf("com.vendor.game.orphan", "com.vendor.installed"), dirs[CleanerCommands.Section.OBB])
    }

    @Test
    fun `残留等于目录名不在已知包全集里且保留数据不误判`() {
        val corpses = CleanerCommands.corpses(
            dirs = CleanerCommands.parseDataDirs(dirsDump),
            known = CleanerCommands.parsePackageList(knownDump),
        )
        assertEquals(
            setOf(
                CleanerCommands.Corpse("com.vendor.orphan", CleanerCommands.Section.DATA),
                CleanerCommands.Corpse("com.vendor.game.orphan", CleanerCommands.Section.OBB),
            ),
            corpses.toSet(),
        )
        // com.vendor.keptdata 在 -u 全集里（已卸载但保留数据）→ 不是残留
        assertTrue(corpses.none { it.pkg == "com.vendor.keptdata" })
    }

    @Test
    fun `已知包解析跳过坏行`() {
        val known = CleanerCommands.parsePackageList(knownDump + "\nnoise\npackage:bad name\n")
        assertEquals(setOf("com.vendor.installed", "com.vendor.keptdata", "com.vendor.systemapp"), known)
    }

    @Test
    fun `占用解析降序且跳过坏行`() {
        val du = """
            2048	/sdcard/DCIM
            1048576	/sdcard/Download
            bad line
            abc	/sdcard/x
            512 /sdcard/Pictures
        """.trimIndent()
        val usage = CleanerCommands.parseDiskUsage(du)
        assertEquals(listOf("/sdcard/Download", "/sdcard/DCIM", "/sdcard/Pictures"), usage.map { it.path })
        assertEquals(1_048_576L, usage[0].kilobytes)
        assertEquals("Download", usage[0].name)
    }

    @Test
    fun `空目录解析只收安全路径`() {
        val empty = CleanerCommands.parseEmptyDirs("/sdcard/Empty\n/sdcard/../etc\n/data/x\n\n")
        assertEquals(listOf("/sdcard/Empty"), empty)
    }

    @Test
    fun `删除残留目录包名白名单`() {
        assertEquals(
            "rm -rf /sdcard/Android/data/com.vendor.orphan",
            CleanerCommands.removeDataDir(CleanerCommands.Section.DATA, "com.vendor.orphan"),
        )
        assertEquals(
            "/sdcard/Android/obb/com.vendor.game.orphan",
            CleanerCommands.dataDirPath(CleanerCommands.Section.OBB, "com.vendor.game.orphan"),
        )
        try {
            CleanerCommands.removeDataDir(CleanerCommands.Section.DATA, "com.a;rm -rf /")
            fail("应拒绝非法包名")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("非法包名"))
        }
    }

    @Test
    fun `空目录路径白名单拒绝穿越与元字符`() {
        assertEquals("rmdir '/sdcard/Empty Dir'", CleanerCommands.removeEmptyDir("/sdcard/Empty Dir"))
        assertEquals("ls -d '/sdcard/Empty'", CleanerCommands.existsQuery("/sdcard/Empty"))
        listOf(
            "/sdcard/../etc",
            "/data/x",
            "/sdcard/a'b",
            "/sdcard/a;b",
            "/sdcard/a\$b",
            "/sdcard/a\nb",
            "sdcard/relative",
        ).forEach { bad ->
            assertFalse("应判不安全: $bad", CleanerCommands.isSafePath(bad))
            try {
                CleanerCommands.removeEmptyDir(bad)
                fail("应拒绝非法路径: $bad")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message!!.contains("非法路径"))
            }
        }
        assertTrue(CleanerCommands.isSafePath("/sdcard/微信/Video"))
    }

    @Test
    fun `字节人话化`() {
        assertEquals("0 B", CleanerBytes.format(0))
        assertEquals("512 KB", CleanerBytes.format(512))
        assertEquals("1.0 MB", CleanerBytes.format(1024))
        assertEquals("2.0 GB", CleanerBytes.format(2L * 1024 * 1024))
    }
}
