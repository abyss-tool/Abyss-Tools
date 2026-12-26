package com.abyss.tools.feature.shizukukit

import com.abyss.tools.core.shell.ProviderId
import com.abyss.tools.core.shell.ProviderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 归墟控制台纯逻辑：激活矩阵六通道（步骤 / 命令 / 未验证标识）、
 * 诊断文本（不含命令明文，V-020）、复制反馈文案。
 */
class NexusConsoleLogicTest {

    private val adbCommand = "adb shell 'env -u CLASSPATH /system/bin/app_process'"

    // ── 激活矩阵 ────────────────────────────────────────────────────

    @Test
    fun `六通道齐全且全部未验证`() {
        val channels = NexusConsoleLogic.activationChannels(adbCommand)
        assertEquals(6, channels.size)
        assertEquals(
            listOf("Root", "无线调试", "电脑 ADB", "浏览器", "OTG", "开机自启"),
            channels.map { it.channel },
        )
        assertTrue(channels.none { it.verified })
        assertTrue(channels.all { it.statusLabel == "未验证" })
        assertTrue(channels.all { it.steps.isNotEmpty() })
    }

    @Test
    fun `shell 身份通道末步携带同一激活命令`() {
        val channels = NexusConsoleLogic.activationChannels(adbCommand).associateBy { it.channel }
        assertEquals(adbCommand, channels.getValue("无线调试").steps.last().command)
        assertEquals(adbCommand, channels.getValue("电脑 ADB").steps.last().command)
        assertEquals(adbCommand, channels.getValue("浏览器").steps.last().command)
        assertEquals(adbCommand, channels.getValue("OTG").steps.last().command)
    }

    @Test
    fun `Root 与开机自启不携带可复制命令`() {
        val channels = NexusConsoleLogic.activationChannels(adbCommand).associateBy { it.channel }
        assertTrue(channels.getValue("Root").steps.all { it.command == null })
        assertTrue(channels.getValue("开机自启").steps.all { it.command == null })
        assertTrue(channels.getValue("开机自启").detail.contains("待验证"))
    }

    // ── 诊断文本 ────────────────────────────────────────────────────

    @Test
    fun `诊断文本覆盖相位与运行事实`() {
        val state = NexusConsoleState(
            phase = "Ready",
            binderAlive = true,
            uid = 2000,
            capabilities = listOf("REMOTE_BINDER", "NEW_PROCESS"),
            note = "abyss_nexus Binder 在线",
            providers = listOf(
                provider(ProviderId.ABYSS_NEXUS, ProviderStatus.AVAILABLE),
                provider(ProviderId.SHIZUKU, ProviderStatus.NEED_AUTH),
            ),
            adbCommand = adbCommand,
            audit = listOf(NexusAuditRow(atMs = 1L, text = "grant issued")),
        )
        val text = NexusConsoleLogic.diagnosticsText(state)
        assertTrue(text.contains("phase=Ready"))
        assertTrue(text.contains("binder=alive"))
        assertTrue(text.contains("uid=2000"))
        assertTrue(text.contains("caps=REMOTE_BINDER|NEW_PROCESS"))
        assertTrue(text.contains("ABYSS_NEXUS:AVAILABLE"))
        assertTrue(text.contains("audit=1"))
    }

    @Test
    fun `诊断文本不含命令明文`() {
        val state = NexusConsoleState(
            phase = "Idle",
            binderAlive = false,
            uid = null,
            capabilities = emptyList(),
            note = null,
            providers = emptyList(),
            adbCommand = adbCommand,
        )
        val text = NexusConsoleLogic.diagnosticsText(state)
        assertFalse(text.contains("adb shell"))
        assertFalse(text.contains("app_process"))
        assertFalse(text.contains("-Djava.class.path"))
        assertTrue(text.contains("uid=unknown"))
        assertTrue(text.contains("caps=none"))
    }

    // ── 复制反馈 ────────────────────────────────────────────────────

    @Test
    fun `复制按钮文案双向回落`() {
        assertEquals("复制命令", NexusConsoleLogic.commandCopyLabel(copied = false))
        assertEquals("已复制", NexusConsoleLogic.commandCopyLabel(copied = true))
        assertEquals("复制诊断信息", NexusConsoleLogic.diagnosticsCopyLabel(copied = false))
        assertEquals("已复制诊断", NexusConsoleLogic.diagnosticsCopyLabel(copied = true))
    }

    private fun provider(id: ProviderId, status: ProviderStatus) = com.abyss.tools.core.shell.ProviderState(
        id = id,
        status = status,
        caps = emptySet(),
    )

    @Test
    fun `无线调试配对码必须是 6 位数字`() {
        assertTrue(WirelessDebugGuide.validCode("123456"))
        assertFalse(WirelessDebugGuide.validCode("12345"))
        assertFalse(WirelessDebugGuide.validCode("1234567"))
        assertFalse(WirelessDebugGuide.validCode("12345a"))
        assertFalse(WirelessDebugGuide.validCode(" 12345"))
        assertEquals("请输入配对码", WirelessDebugGuide.codeError(""))
        assertEquals("配对码是 6 位数字", WirelessDebugGuide.codeError("12345"))
        assertNull(WirelessDebugGuide.codeError("000000"))
    }

    @Test
    fun `无线调试地址解析与命令拼接`() {
        assertEquals("192.168.1.5" to 37845, WirelessDebugGuide.parseAddress("192.168.1.5:37845"))
        assertEquals("fe80::1" to 40000, WirelessDebugGuide.parseAddress("[fe80::1]:40000"))
        assertNull(WirelessDebugGuide.parseAddress("192.168.1.5"))
        assertNull(WirelessDebugGuide.parseAddress("192.168.1.5:0"))
        assertNull(WirelessDebugGuide.parseAddress("192.168.1.5:70000"))
        assertNull(WirelessDebugGuide.parseAddress(":37845"))
        assertNull(WirelessDebugGuide.parseAddress("fe80::1:40000"))
        assertNull(WirelessDebugGuide.parseAddress("192.168.1.5 :37845"))
        assertEquals("adb pair 192.168.1.5:37845 123456", WirelessDebugGuide.pairCommand("192.168.1.5:37845", "123456"))
        assertEquals("adb pair [fe80::1]:40000 123456", WirelessDebugGuide.pairCommand("[fe80::1]:40000", "123456"))
        assertEquals("", WirelessDebugGuide.pairCommand("bad", "123456"))
        assertEquals("adb connect 192.168.1.5:40312", WirelessDebugGuide.connectCommand("192.168.1.5:40312"))
        assertEquals("地址格式应为 IP:端口", WirelessDebugGuide.addressError("abc"))
        assertNull(WirelessDebugGuide.addressError("1.2.3.4:5555"))
    }

    @Test
    fun `无线调试自 Android 11 起可用`() {
        assertFalse(WirelessDebugGuide.supported(29))
        assertTrue(WirelessDebugGuide.supported(30))
        assertTrue(WirelessDebugGuide.IN_APP_PAIRING_NOTE.contains("原生库"))
    }
}
