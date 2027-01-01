package com.abyss.tools.core.shell

import com.abyss.tools.core.shell.NetDiagCommands.NetHealthSnapshot
import com.abyss.tools.core.shell.NetDiagCommands.NetInterface
import com.abyss.tools.core.shell.NetDiagCommands.PrivateDnsMode
import com.abyss.tools.core.shell.NetDiagCommands.PrivateDnsSetting
import com.abyss.tools.core.shell.NetDiagCommands.WifiLinkInfo
import com.abyss.tools.core.shell.NetHealthVerdict.LocalLink
import com.abyss.tools.core.shell.NetHealthVerdict.Suggestion
import com.abyss.tools.core.shell.NetHealthVerdict.Tone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NetHealthVerdict 契约测试：分档阈值、缺项跳过（不拿默认值顶替读数）与
 * 文案红线（规格 §4.1：提示文案不得出现提速 / 加速类宣称）逐条钉死。
 */
class NetHealthVerdictTest {

    private fun wifi(
        rssi: Int? = -48,
        speed: Int? = 866,
        frequency: Int? = 5180,
    ) = WifiLinkInfo(
        rssiDbm = rssi,
        linkSpeedMbps = speed,
        frequencyMhz = frequency,
        standard = null,
        supplicantState = "COMPLETED",
    )

    private fun snapshot(
        wifi: WifiLinkInfo? = null,
        privateDns: PrivateDnsSetting? = null,
        dataSaver: Boolean? = null,
        scanAllowed: Boolean? = null,
    ) = NetHealthSnapshot(
        wifi = wifi,
        privateDns = privateDns,
        dataSaver = dataSaver,
        wifiScanAlwaysAllowed = scanAllowed,
        interfaces = emptyList<NetInterface>(),
        netPolicySupport = null,
        failedProbes = emptyList(),
        truncated = false,
    )

    private fun dns(mode: PrivateDnsMode, host: String? = null) =
        PrivateDnsSetting(mode = mode, specifier = host, explicit = true)

    private fun ids(suggestions: List<Suggestion>): List<String> = suggestions.map { it.id }

    private fun suggestion(suggestions: List<Suggestion>, id: String): Suggestion =
        suggestions.first { it.id == id }

    private val onWifi = LocalLink(type = NetHealthVerdict.LinkType.WIFI, metered = false, vpnActive = false)

    @Test
    fun `读数全缺时不产出任何提示（不拿默认值顶替读数）`() {
        assertTrue(NetHealthVerdict.evaluate(null, null).isEmpty())
        assertTrue(NetHealthVerdict.evaluate(snapshot(), null).isEmpty())
        val unknown = LocalLink(type = NetHealthVerdict.LinkType.UNKNOWN, metered = null, vpnActive = false)
        assertTrue(NetHealthVerdict.evaluate(snapshot(), unknown).isEmpty())
    }

    @Test
    fun `Wi-Fi 信号按阈值分三档`() {
        val good = NetHealthVerdict.evaluate(snapshot(wifi = wifi(rssi = -60)), onWifi)
        assertEquals(Tone.GOOD, suggestion(good, "wifi-rssi").tone)

        val fair = NetHealthVerdict.evaluate(snapshot(wifi = wifi(rssi = -74)), onWifi)
        assertEquals(Tone.FAIR, suggestion(fair, "wifi-rssi").tone)

        val poor = NetHealthVerdict.evaluate(snapshot(wifi = wifi(rssi = -75)), onWifi)
        assertEquals(Tone.POOR, suggestion(poor, "wifi-rssi").tone)
    }

    @Test
    fun `2_4 GHz 频段与低协商速率各出一条提示，5 GHz 不出频段提示`() {
        val old = NetHealthVerdict.evaluate(
            snapshot(wifi = wifi(rssi = -40, speed = 72, frequency = 2437)),
            onWifi,
        )
        assertTrue("wifi-band" in ids(old))
        assertTrue("wifi-speed" in ids(old))

        val modern = NetHealthVerdict.evaluate(snapshot(wifi = wifi(speed = 866)), onWifi)
        assertFalse("wifi-band" in ids(modern))
        assertFalse("wifi-speed" in ids(modern)) // 速率不低
    }

    @Test
    fun `信号偏弱时不出协商速率提示（瓶颈归因到信号）`() {
        val weak = NetHealthVerdict.evaluate(snapshot(wifi = wifi(rssi = -80, speed = 24)), onWifi)
        assertFalse("wifi-speed" in ids(weak))
    }

    @Test
    fun `本机在 Wi-Fi 但诊断未读到读数 → 未读到提示；蜂窝下不出`() {
        val onWifiUnread = NetHealthVerdict.evaluate(snapshot(), onWifi)
        assertEquals(listOf("wifi-unread"), ids(onWifiUnread).filter { it == "wifi-unread" })

        val onCellular = LocalLink(type = NetHealthVerdict.LinkType.CELLULAR, metered = true, vpnActive = false)
        assertTrue(NetHealthVerdict.evaluate(snapshot(), onCellular).isEmpty())
    }

    @Test
    fun `私有 DNS：指定主机为良好，其余模式提示可启用，未知模式不猜`() {
        val on = NetHealthVerdict.evaluate(snapshot(privateDns = dns(PrivateDnsMode.HOSTNAME, "dot.pub")), onWifi)
        assertEquals(Tone.GOOD, suggestion(on, "private-dns-on").tone)
        assertFalse("private-dns-off" in ids(on))

        val off = NetHealthVerdict.evaluate(snapshot(privateDns = dns(PrivateDnsMode.OPPORTUNISTIC)), onWifi)
        assertEquals(Tone.FAIR, suggestion(off, "private-dns-off").tone)

        val unknown = NetHealthVerdict.evaluate(snapshot(), onWifi)
        assertTrue(ids(unknown).none { it.startsWith("private-dns") })
    }

    @Test
    fun `流量节省与扫描节流：读数缺省时不出提示`() {
        val saverOn = NetHealthVerdict.evaluate(snapshot(dataSaver = true), onWifi)
        assertEquals("data-saver-on", suggestion(saverOn, "data-saver-on").id)

        val saverOff = NetHealthVerdict.evaluate(snapshot(dataSaver = false), onWifi)
        assertEquals("data-saver-off", suggestion(saverOff, "data-saver-off").id)

        val scan = NetHealthVerdict.evaluate(snapshot(scanAllowed = true), onWifi)
        assertEquals("wifi-scan", suggestion(scan, "wifi-scan").id)

        val none = NetHealthVerdict.evaluate(snapshot(scanAllowed = false), onWifi)
        assertFalse("wifi-scan" in ids(none))
        assertFalse(ids(none).any { it.startsWith("data-saver") })
    }

    @Test
    fun `VPN 隧道事实优先提示`() {
        val vpn = LocalLink(type = NetHealthVerdict.LinkType.VPN, metered = false, vpnActive = true)
        val suggestions = NetHealthVerdict.evaluate(snapshot(), vpn)
        assertEquals("vpn", suggestions.first().id)
    }

    @Test
    fun `提示 id 稳定且同一次评估内不重复（页面列表 key 依赖）`() {
        val suggestions = NetHealthVerdict.evaluate(
            snapshot(
                wifi = wifi(rssi = -80, speed = 24, frequency = 2412),
                privateDns = dns(PrivateDnsMode.OPPORTUNISTIC),
                dataSaver = false,
                scanAllowed = true,
            ),
            LocalLink(type = NetHealthVerdict.LinkType.VPN, metered = null, vpnActive = true),
        )
        val allIds = ids(suggestions)
        assertEquals(allIds.size, allIds.toSet().size)
        assertEquals(
            listOf("vpn", "wifi-rssi", "wifi-band", "private-dns-off", "data-saver-off", "wifi-scan"),
            allIds,
        )
    }

    @Test
    fun `文案红线：全量提示文案无提速宣称`() {
        val forbidden = Regex("提速|加速网络|Boost|Turbo|提升网速|更快的网速|带宽分配|优先供应|增加带宽|扩大带宽")
        val rssis = listOf(null, -40, -60, -70, -75, -90)
        val frequencies = listOf(null, 2412, 5180, 5955)
        val speeds = listOf(null, 24, 72, 866)
        val dnsModes = listOf(null, PrivateDnsMode.OFF, PrivateDnsMode.OPPORTUNISTIC, PrivateDnsMode.HOSTNAME)
        val savers = listOf(null, true, false)
        val scans = listOf(null, true, false)
        val types = NetHealthVerdict.LinkType.entries
        val texts = mutableListOf(NetHealthVerdict.HONEST_NOTE)
        for (rssi in rssis) for (frequency in frequencies) for (speed in speeds) {
            val link = if (rssi == null && frequency == null && speed == null) {
                null
            } else {
                WifiLinkInfo(rssi, speed, frequency, null, null)
            }
            for (mode in dnsModes) for (saver in savers) for (scan in scans) for (type in types) {
                val health = snapshot(
                    wifi = link,
                    privateDns = mode?.let { dns(it, "dot.pub") },
                    dataSaver = saver,
                    scanAllowed = scan,
                )
                val local = LocalLink(type = type, metered = null, vpnActive = type == NetHealthVerdict.LinkType.VPN)
                NetHealthVerdict.evaluate(health, local).forEach { suggestion ->
                    texts += suggestion.title
                    texts += suggestion.detail
                }
            }
        }
        texts += Tone.entries.map { it.label }
        texts += NetHealthVerdict.LinkType.entries.map { it.label }
        val offenders = texts.filter { forbidden.containsMatchIn(it) }
        assertTrue("出现提速宣称：$offenders", offenders.isEmpty())
    }
}
