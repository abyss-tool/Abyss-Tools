package com.abyss.tools.core.shell

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * F-5（P11-C）· su 定位唯一实现回归测试。
 *
 * 登记表 §5「必需回归测试」：PATH 变体 / 空 PATH / 不可读目录；两份原实现
 * （RootBackendAssembly.locateSuPath / RootShellGateway.locateSu）收敛同源
 * 后行为等价（找不到返回 null——不猜、不抛）。
 */
class SuLocatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun dirWithSu(executable: Boolean = true): File =
        tmp.newFolder().apply {
            File(this, "su").apply {
                writeText("#!/system/bin/sh\n")
                setExecutable(executable, false)
            }
        }

    private fun dirWithoutSu(): File = tmp.newFolder()

    @Test
    fun `null PATH 返回 null（不猜默认路径）`() {
        assertNull(SuLocator.locate(pathEnv = null))
    }

    @Test
    fun `空 PATH 与纯分隔符返回 null`() {
        assertNull(SuLocator.locate(pathEnv = ""))
        assertNull(SuLocator.locate(pathEnv = ":"))
        assertNull(SuLocator.locate(pathEnv = "  "))
    }

    @Test
    fun `PATH 首目录含 su 即命中并返回绝对路径`() {
        val dir = dirWithSu()
        val hit = SuLocator.locate(pathEnv = "${dir.absolutePath}:${dirWithoutSu().absolutePath}")
        assertEquals(File(dir, "su").absolutePath, hit)
    }

    @Test
    fun `跳过空段与命中目录之后的段`() {
        val first = dirWithoutSu()
        val hit = dirWithSu()
        val later = dirWithSu() // 第二个 su 不应被报告（首个命中即返回）
        val result = SuLocator.locate(pathEnv = "::${first.absolutePath}::${hit.absolutePath}::${later.absolutePath}::")
        assertEquals(File(hit, "su").absolutePath, result)
    }

    @Test
    fun `无 su 的目录返回 null`() {
        assertNull(SuLocator.locate(pathEnv = dirWithoutSu().absolutePath))
    }

    @Test
    fun `同名不可执行文件不算 su（只认可执行文件）`() {
        val dir = dirWithSu(executable = false)
        assertNull(SuLocator.locate(pathEnv = dir.absolutePath))
    }

    @Test
    fun `不可读目录不抛异常按未找到收敛（fail-closed）`() {
        val dir = dirWithSu()
        val ok = dir.setReadable(false, false) && dir.setExecutable(false, false)
        if (!ok) {
            // 沙箱/CI 权限不允许 chmod 时跳过该断言组（其余用例已覆盖主语义）
            return
        }
        try {
            assertNull(SuLocator.locate(pathEnv = dir.absolutePath))
        } finally {
            dir.setReadable(true, false)
            dir.setExecutable(true, false)
        }
    }

    @Test
    fun `行为等价锚点——双消费面同源（执行面与探测面引用同一实现）`() {
        // 唯一性静态锚 = nexus_invariant_gate I-13（su PATH 枚举只允许出现在
        // SuLocator.kt，第二实现即红——与 F-4 su 执行面单落点同门禁落地）；
        // 此处钉行为面的可测入口。
        val dir = dirWithSu()
        assertTrue(SuLocator.locate(pathEnv = dir.absolutePath)!!.endsWith("su"))
    }
}
