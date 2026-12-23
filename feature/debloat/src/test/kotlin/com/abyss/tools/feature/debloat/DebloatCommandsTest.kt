package com.abyss.tools.feature.debloat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * `N-DBL-001` 契约测试：命令拼接（包名白名单 + 保留数据口径）/ 列表解析 /
 * 保护名单 / 「已移除可恢复」差集语义 —— 这些**行为**是本模块的契约。
 */
class DebloatCommandsTest {

    private val installedDump = """
        package:com.android.settings
        package:com.vendor.bloat
        package:com.android.systemui

        package:坏行 包名
        random noise
    """.trimIndent()

    private val allDump = """
        package:com.android.settings
        package:com.vendor.bloat
        package:com.android.systemui
        package:com.vendor.removed.app
        package:com.vendor.gone
    """.trimIndent()

    @Test
    fun `卸载命令保留数据且只对当前用户`() {
        assertEquals(
            "pm uninstall -k --user 0 com.vendor.bloat",
            DebloatCommands.uninstallKeepData("com.vendor.bloat"),
        )
    }

    @Test
    fun `恢复命令走 install-existing`() {
        assertEquals(
            "cmd package install-existing --user 0 com.vendor.bloat",
            DebloatCommands.restore("com.vendor.bloat"),
        )
    }

    @Test
    fun `列表与读回命令形态固定`() {
        assertEquals("pm list packages -s --user 0", DebloatCommands.listSystemInstalled())
        assertEquals("pm list packages -s -u --user 0", DebloatCommands.listSystemAll())
        assertEquals("pm list packages --user 0 com.a.b", DebloatCommands.isInstalledQuery("com.a.b"))
    }

    @Test
    fun `非法包名就地拒绝不拼命令`() {
        listOf("com.a.b;rm -rf /", "com.a.b\$(id)", "com.a.b`x`", "", "single", "com.a.b/../c").forEach { bad ->
            try {
                DebloatCommands.uninstallKeepData(bad)
                fail("应拒绝非法包名: $bad")
            } catch (expected: IllegalArgumentException) {
                assertTrue(expected.message!!.contains("非法包名"))
            }
        }
    }

    @Test
    fun `列表解析跳过坏行与非法包名`() {
        val parsed = DebloatCommands.parsePackageList(installedDump)
        assertEquals(setOf("com.android.settings", "com.vendor.bloat", "com.android.systemui"), parsed)
    }

    @Test
    fun `已移除可恢复等于系统全集减已安装集`() {
        val removed = DebloatCommands.removedSystem(
            allSystem = DebloatCommands.parsePackageList(allDump),
            installed = DebloatCommands.parsePackageList(installedDump),
        )
        assertEquals(setOf("com.vendor.removed.app", "com.vendor.gone"), removed)
    }

    @Test
    fun `核心保护名单不可移除`() {
        DebloatCommands.PROTECTED.forEach { pkg ->
            assertFalse("保护名单成员应不可移除: $pkg", DebloatCommands.canRemove(pkg))
        }
        assertTrue(DebloatCommands.PROTECTED.contains("com.android.systemui"))
        assertTrue(DebloatCommands.PROTECTED.contains("android"))
    }

    @Test
    fun `运行期角色与本应用加入额外保护`() {
        assertTrue(DebloatCommands.canRemove("com.vendor.bloat"))
        assertFalse(DebloatCommands.canRemove("com.vendor.bloat", extraProtected = setOf("com.vendor.bloat")))
        assertFalse(DebloatCommands.canRemove("com.abyss.tools", extraProtected = setOf("com.abyss.tools")))
    }

    @Test
    fun `空输入解析为空集合`() {
        assertTrue(DebloatCommands.parsePackageList("").isEmpty())
        assertTrue(DebloatCommands.parsePackageList("\r\n  \n").isEmpty())
    }

    @Test
    fun `包名白名单形态`() {
        assertTrue(DebloatCommands.isValidPackageName("com.a.b"))
        assertTrue(DebloatCommands.isValidPackageName("com.a_b.c2"))
        assertFalse(DebloatCommands.isValidPackageName("com.a b"))
        assertFalse(DebloatCommands.isValidPackageName("android"))
        assertFalse(DebloatCommands.isValidPackageName("com.a.b;ls"))
    }

    @Test
    fun `读回验证口径`() {
        // 卸载后读回应为空集；恢复后读回应含该包
        assertTrue(DebloatCommands.parsePackageList("").isEmpty())
        assertTrue("com.vendor.bloat" in DebloatCommands.parsePackageList("package:com.vendor.bloat\n"))
    }
}
