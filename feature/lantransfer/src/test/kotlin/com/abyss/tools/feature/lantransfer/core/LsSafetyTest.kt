package com.abyss.tools.feature.lantransfer.core

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 路径 / 文件名净化（fail-closed）、IPv4 子网枚举、人话字节。 */
class LsSafetyTest {

    private fun rejected(name: String): Boolean = LsNames.sanitize(name) is LsNames.Sanitized.Rejected

    @Test
    fun `路径穿越与绝对路径一律拒绝`() {
        val bad = listOf(
            "../evil.txt", "..", ".", "...", "a/b", "a\\b", "/etc/passwd", "\\server\\share",
            "C:\\win.ini", "c:/x", "~/.bashrc", "", "   ", "x\u0000y", "x\ny",
        )
        for (name in bad) {
            assertTrue("必须拒绝：$name", rejected(name))
        }
    }

    @Test
    fun `合法文件名原样保留并去掉尾部句点与空格`() {
        val ok = LsNames.sanitize("照片 2026.jpg。 ") as LsNames.Sanitized.Ok
        assertEquals("照片 2026.jpg。", ok.value)
        val plain = LsNames.sanitize("report.pdf") as LsNames.Sanitized.Ok
        assertEquals("report.pdf", plain.value)
        val hidden = LsNames.sanitize(".gitignore") as LsNames.Sanitized.Ok
        assertEquals(".gitignore", hidden.value)
        assertTrue("超长文件名必须拒绝", rejected("x".repeat(LsNames.MAX_LENGTH + 1)))
        assertFalse(rejected("x".repeat(LsNames.MAX_LENGTH)))
        assertEquals(LsNames.MAX_LENGTH, (LsNames.sanitize("x".repeat(LsNames.MAX_LENGTH)) as LsNames.Sanitized.Ok).value.length)
    }

    @Test
    fun `NFD 文件名归一为 NFC`() {
        val nfd = "e\u0301.txt" // e + 组合尖音符（macOS 形态）
        val nfc = "\u00e9.txt"
        val result = LsNames.sanitize(nfd) as LsNames.Sanitized.Ok
        assertEquals(nfc, result.value)
    }

    @Test
    fun `Windows 保留设备名被拒绝`() {
        for (name in listOf("CON", "nul.txt", "AUX", "PRN", "COM1", "lpt9.log")) {
            assertTrue("必须拒绝：$name", rejected(name))
        }
        assertFalse("console 不是保留名", rejected("console.txt"))
    }

    @Test
    fun `同名避让依次编号且隐藏文件整体作主干`() {
        val dir = Files.createTempDirectory("ls-dedupe").toFile()
        try {
            assertEquals(File(dir, "a.txt"), LsNames.uniqueTarget(dir, "a.txt"))
            File(dir, "a.txt").writeText("1")
            assertEquals(File(dir, "a (2).txt"), LsNames.uniqueTarget(dir, "a.txt"))
            File(dir, "a (2).txt").writeText("2")
            assertEquals(File(dir, "a (3).txt"), LsNames.uniqueTarget(dir, "a.txt"))
            File(dir, ".hidden").writeText("h")
            assertEquals(File(dir, ".hidden (2)"), LsNames.uniqueTarget(dir, ".hidden"))
            assertTrue(LsNames.isDirectChild(dir, File(dir, "a.txt")))
            assertFalse(LsNames.isDirectChild(dir, File(dir, "sub/a.txt")))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `IPv4 严格解析`() {
        assertEquals(0xC0A80105.toInt(), LsIpv4.parse("192.168.1.5"))
        assertEquals("192.168.1.5", LsIpv4.format(0xC0A80105.toInt()))
        assertEquals("0.0.0.0", LsIpv4.format(0))
        assertEquals("255.255.255.255", LsIpv4.format(-1))
        assertNull(LsIpv4.parse("192.168.1"))
        assertNull(LsIpv4.parse("192.168.1.256"))
        assertNull(LsIpv4.parse("192.168.01.1"))
        assertNull(LsIpv4.parse("192.168.1.1.1"))
        assertNull(LsIpv4.parse("192.168.1.-1"))
        assertNull(LsIpv4.parse("192.168.1.a"))
        assertNull(LsIpv4.parse("::1"))
        assertNull(LsIpv4.parse("abc"))
        assertTrue(LsIpv4.isSiteLocal(0xC0A80105.toInt()))
        assertTrue(LsIpv4.isSiteLocal(0x0A000001))
        assertTrue(LsIpv4.isSiteLocal(0xAC100001.toInt()))
        assertFalse(LsIpv4.isSiteLocal(0x08080808.toInt()))
        assertFalse(LsIpv4.isSiteLocal(0xAC200001.toInt()))
        assertEquals(1L, LsIpv4.distance(0xC0A80105.toInt(), 0xC0A80106.toInt()))
    }

    @Test
    fun `24 位子网枚举排除网络地址广播地址与本机`() {
        val subnet = LsSubnet(LsIpv4.parse("192.168.1.5")!!, 24)
        val hosts = subnet.candidates(limit = 254)
        assertEquals(253, hosts.size)
        assertFalse(hosts.contains(LsIpv4.parse("192.168.1.0")))
        assertFalse(hosts.contains(LsIpv4.parse("192.168.1.255")))
        assertFalse(hosts.contains(LsIpv4.parse("192.168.1.5")))
        assertEquals(LsIpv4.parse("192.168.1.1"), hosts.first())
        assertEquals(LsIpv4.parse("192.168.1.254"), hosts.last())
        assertEquals(hosts, hosts.sorted())
    }

    @Test
    fun `大子网只取邻近主机且不超过上限`() {
        val self = LsIpv4.parse("10.0.200.7")!!
        val hosts = LsSubnet(self, 16).candidates(limit = 60)
        assertEquals(60, hosts.size)
        assertTrue("全部落在子网内", hosts.all { (it ushr 16) == (self ushr 16) })
        assertFalse(hosts.contains(self))
        assertEquals(hosts.size, hosts.toSet().size)
        // 窗口以本机为中心：最远的主机不会跑到子网另一头。
        assertTrue(hosts.all { LsIpv4.distance(it, self) <= 40 })
        assertEquals(hosts, hosts.sorted())
        // 上限大于主机数时全量返回。
        assertEquals(253, LsSubnet(self, 24).candidates(limit = 1000).size)
    }

    @Test
    fun `31 位与 32 位子网`() {
        val pointToPoint = LsSubnet(LsIpv4.parse("10.0.0.2")!!, 31)
        assertEquals(listOf(LsIpv4.parse("10.0.0.3")), pointToPoint.candidates(limit = 10))
        assertTrue(LsSubnet(LsIpv4.parse("10.0.0.2")!!, 32).candidates(limit = 10).isEmpty())
        assertTrue(LsSubnet(LsIpv4.parse("10.0.0.2")!!, 33).candidates(limit = 10).isEmpty())
        val thirty = LsSubnet(LsIpv4.parse("10.0.0.5")!!, 30)
        assertEquals(listOf(LsIpv4.parse("10.0.0.6")), thirty.candidates(limit = 10))
    }

    @Test
    fun `网卡优先级 Wi-Fi 优先蜂窝垫底`() {
        assertTrue(LsLocalNetwork.rank("wlan0") < LsLocalNetwork.rank("eth0"))
        assertTrue(LsLocalNetwork.rank("eth0") < LsLocalNetwork.rank("dummy0"))
        assertTrue(LsLocalNetwork.rank("dummy0") < LsLocalNetwork.rank("rmnet_data0"))
        assertEquals(LsLocalNetwork.RANK_CELLULAR, LsLocalNetwork.rank("rmnet0"))
        assertEquals(0, LsLocalNetwork.rank("SWLAN1"))
    }

    @Test
    fun `人话字节与指纹展示`() {
        assertEquals("0 B", LsBytes.format(0))
        assertEquals("1023 B", LsBytes.format(1023))
        assertEquals("1.0 KB", LsBytes.format(1024))
        assertEquals("1.5 KB", LsBytes.format(1536))
        assertEquals("2.00 GB", LsBytes.format(LsProtocol.MAX_FILE_BYTES))
        assertEquals("3.5 MB", LsBytes.format(3 * 1024 * 1024 + 512 * 1024))
        assertEquals("1.2 MB", LsBytes.format(1_258_291))
        val fp = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        assertEquals("01234567 89ABCDEF 01234567 89ABCDEF 01234567 89ABCDEF 01234567 89ABCDEF", LsFingerprintFormat.group(fp))
        assertEquals("0123456789ABCDEF", LsFingerprintFormat.short(fp))
        assertEquals("", LsFingerprintFormat.short(null))
        assertEquals("", LsFingerprintFormat.group("  "))
    }
}
