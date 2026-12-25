package com.abyss.tools.core.shell

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NetDiagCommands 契约测试：解析器对夹具的行为逐条钉死（读不到即 null 的
 * fail-closed 契约、分区 / 域过滤、命令常量白名单）。夹具按 Android 8~13 的
 * 实测形态手写 —— dump 没有稳定契约可镜像，**行为**才是本模块的契约。
 */
class NetDiagCommandsTest {

    // ── 命令面（常量白名单，零拼接输入）────────────────────────────────

    @Test
    fun `只读命令是常量白名单`() {
        assertEquals("dumpsys wifi", NetDiagCommands.dumpWifi())
        assertEquals("ip addr show", NetDiagCommands.ipAddrShow())
        assertEquals("cmd netpolicy help", NetDiagCommands.netPolicyHelp())
        assertEquals("cmd netpolicy get restrict-background", NetDiagCommands.getRestrictBackground())
        assertEquals("settings get global private_dns_mode", NetDiagCommands.readPrivateDnsMode())
        assertEquals("settings get global private_dns_specifier", NetDiagCommands.readPrivateDnsSpecifier())
        assertEquals("settings get global wifi_scan_always_enabled", NetDiagCommands.readWifiScanAlwaysEnabled())
        assertEquals("cmd netpolicy get uid-policy 10123", NetDiagCommands.getUidPolicy(10123))
        assertThrows(IllegalArgumentException::class.java) { NetDiagCommands.getUidPolicy(-1) }
    }

    // ── 私有 DNS ─────────────────────────────────────────────────────

    @Test
    fun `私有 DNS 模式解析：未设即系统默认自动，未知值不猜`() {
        assertEquals(NetDiagCommands.PrivateDnsMode.OFF, NetDiagCommands.PrivateDnsMode.parse("off"))
        assertEquals(NetDiagCommands.PrivateDnsMode.OFF, NetDiagCommands.PrivateDnsMode.parse(" OFF\r\n"))
        assertEquals(
            NetDiagCommands.PrivateDnsMode.OPPORTUNISTIC,
            NetDiagCommands.PrivateDnsMode.parse("opportunistic"),
        )
        assertEquals(
            NetDiagCommands.PrivateDnsMode.OPPORTUNISTIC,
            NetDiagCommands.PrivateDnsMode.parse("null"),
        )
        assertEquals(NetDiagCommands.PrivateDnsMode.HOSTNAME, NetDiagCommands.PrivateDnsMode.parse("hostname"))
        assertNull(NetDiagCommands.PrivateDnsMode.parse(""))
        assertNull(NetDiagCommands.PrivateDnsMode.parse("vendor-mode"))
    }

    @Test
    fun `私有 DNS 设置聚合：主机名仅在指定主机模式下带出`() {
        val hostname = NetDiagCommands.parsePrivateDns("hostname", "dns.alidns.com")
        assertEquals(NetDiagCommands.PrivateDnsMode.HOSTNAME, hostname?.mode)
        assertEquals("dns.alidns.com", hostname?.specifier)
        assertTrue(hostname?.explicit == true)

        // 自动模式不消费主机名：即便残留旧主机名也不带出
        val opportunistic = NetDiagCommands.parsePrivateDns("opportunistic", "dot.pub")
        assertEquals(NetDiagCommands.PrivateDnsMode.OPPORTUNISTIC, opportunistic?.mode)
        assertNull(opportunistic?.specifier)
        assertTrue(opportunistic?.explicit == true)

        val unset = NetDiagCommands.parsePrivateDns("null", "null")
        assertEquals(NetDiagCommands.PrivateDnsMode.OPPORTUNISTIC, unset?.mode)
        assertFalse(unset?.explicit ?: true)

        assertNull(NetDiagCommands.parsePrivateDns("vendor-mode", "null"))
    }

    // ── Wi-Fi 链路读数 ─────────────────────────────────────────────────

    /** Android 11+ 常规形态（mWifiInfo 单行）。 */
    private val wifiDump11 = """
        Wifi is enabled
        mWifiInfo SSID: "Abyss-5G", BSSID: aa:bb:cc:dd:ee:ff, MAC: 02:00:00:00:00:00, Supplicant state: COMPLETED, Wi-Fi standard: 6, RSSI: -48, Link speed: 866Mbps, Frequency: 5180MHz, Net ID: 0, Metered hint: false, Score: 60
        mWifiInfo rssi -48, ssid "Abyss-5G"
        RSSI: -2147483648
    """.trimIndent()

    @Test
    fun `Wi-Fi 读数解析：Android 11 形态五要素齐全`() {
        val link = NetDiagCommands.parseWifiLink(wifiDump11)
        assertNotNull(link)
        assertEquals(-48, link?.rssiDbm)
        assertEquals(866, link?.linkSpeedMbps)
        assertEquals(5180, link?.frequencyMhz)
        assertEquals("Wi‑Fi 6", link?.standard)
        assertEquals("COMPLETED", link?.supplicantState)
        assertEquals("5 GHz", link?.band)
    }

    @Test
    fun `Wi-Fi 读数解析：Android 8 老形态（Link 与带空格频率）`() {
        val link = NetDiagCommands.parseWifiLink(
            "mWifiInfo SSID: <Abyss>, BSSID: aa, MAC: 02, Supplicant state: COMPLETED, " +
                "RSSI: -71, Link: 72 Mbps, Frequency: 2437 MHz, Net ID: 0, Metered hint: false, score: 60",
        )
        assertEquals(-71, link?.rssiDbm)
        assertEquals(72, link?.linkSpeedMbps)
        assertEquals(2437, link?.frequencyMhz)
        assertEquals("2.4 GHz", link?.band)
        assertNull(link?.standard) // 老系统没有代际行，不猜
    }

    @Test
    fun `Wi-Fi 读数解析：未连接与全占位值一律 null`() {
        assertNull(NetDiagCommands.parseWifiLink("Wifi is enabled\nWifiInfo: SSID: <none>, BSSID: <none>"))
        // 首个 RSSI 是系统占位大数（未连接），其后没有合法值 → 读不到
        assertNull(NetDiagCommands.parseWifiLink("RSSI: -2147483648 Link speed: 0Mbps"))
        // 占位值之后的合法值才算读到
        val link = NetDiagCommands.parseWifiLink("RSSI: -2147483648\nRSSI: -55 Frequency: 2412MHz")
        assertEquals(-55, link?.rssiDbm)
    }

    @Test
    fun `频段与代际判定`() {
        assertEquals("2.4 GHz", NetDiagCommands.WifiLinkInfo.bandOf(2412))
        assertEquals("5 GHz", NetDiagCommands.WifiLinkInfo.bandOf(5745))
        assertEquals("6 GHz", NetDiagCommands.WifiLinkInfo.bandOf(5955))
        assertNull(NetDiagCommands.WifiLinkInfo.bandOf(60360)) // 60 GHz 不在三个常见频段内
        assertEquals("Wi‑Fi 6", NetDiagCommands.standardLabel(6, 5180))
        assertEquals("Wi‑Fi 6E", NetDiagCommands.standardLabel(6, 5955))
        assertEquals("频率未知不判 6E", "Wi‑Fi 6", NetDiagCommands.standardLabel(6, null))
        assertEquals("Wi‑Fi 7", NetDiagCommands.standardLabel(8, 6435))
        assertEquals("Wi‑Fi 5", NetDiagCommands.standardLabel(5, 5180))
        assertEquals("Wi‑Fi 4", NetDiagCommands.standardLabel(4, 2412))
        assertEquals("802.11a/b/g", NetDiagCommands.standardLabel(3, 2412))
        assertNull(NetDiagCommands.standardLabel(99, 5180))
    }

    // ── 网络接口与 MTU ─────────────────────────────────────────────────

    private val ipAddrDump = """
        1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536 qdisc noqueue state UNKNOWN group default qlen 1000\    link/loopback 00:00:00:00:00:00 brd 00:00:00:00:00:00
            inet 127.0.0.1/8 scope host lo\       valid_lft forever preferred_lft forever
            inet6 ::1/128 scope host\       valid_lft forever preferred_lft forever
        2: dummy0: <BROADCAST,NOARP> mtu 1500 qdisc noop state DOWN group default qlen 1000\    link/ether be:8e:7c:2b:0f:1c brd ff:ff:ff:ff:ff:ff
        30: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 qdisc noqueue state UP group default qlen 1000
            inet 192.168.1.5/24 brd 192.168.1.255 scope global wlan0\       valid_lft forever preferred_lft forever
            inet6 fe80::a1b2:c3d4:e5f6:1122/64 scope link stable_privacy\       valid_lft forever preferred_lft forever
            inet6 240e:3a1:1234:5678:90ab:cdef:1234:5678/64 scope global dynamic noprefixroute\       valid_lft 6796sec preferred_lft 3396sec
        41: rmtn_data0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 qdisc pfifo_fast state UNKNOWN group default qlen 1000
            inet 10.66.42.1/30 brd 10.66.42.3 scope global rmtn_data0\       valid_lft forever preferred_lft forever
        52: tun0: <POINTOPOINT,MULTICAST,NOARP,UP,LOWER_UP> mtu 1280 qdisc pfifo_fast state UNKNOWN group default qlen 500
            inet6 2001:db8:1::2/64 scope global dynamic\       valid_lft 3600sec preferred_lft 3600sec
        60: cc2mnp: <BROADCAST,MULTICAST> mtu 1500 qdisc noop state DOWN group default qlen 1000
            inet 192.0.2.9/32 scope global cc2mnp
    """.trimIndent()

    @Test
    fun `ip addr 解析：只收 UP 态接口，地址只收全局可路由`() {
        val interfaces = NetDiagCommands.parseInterfaces(ipAddrDump)
        assertEquals(listOf("wlan0", "rmtn_data0", "tun0"), interfaces.map { it.name })
        assertEquals(listOf(1500, 1500, 1280), interfaces.map { it.mtu })
        val wlan = interfaces.first()
        assertEquals(listOf("192.168.1.5"), wlan.ipv4Global)
        assertEquals(listOf("240e:3a1:1234:5678:90ab:cdef:1234:5678"), wlan.ipv6Global)
        assertTrue(interfaces[1].ipv6Global.isEmpty())
        assertTrue(interfaces[2].ipv4Global.isEmpty())
    }

    @Test
    fun `ip addr 解析：空输出与无 UP 接口均为空表`() {
        assertTrue(NetDiagCommands.parseInterfaces("").isEmpty())
        assertTrue(NetDiagCommands.parseInterfaces("1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536 state UNKNOWN").isEmpty())
        // MTU 读不到时保持 null，不补默认值
        val noMtu = NetDiagCommands.parseInterfaces("5: eth0: <UP,LOWER_UP> state UP\n    inet 10.0.0.2/24 scope global eth0")
        assertEquals(1, noMtu.size)
        assertNull(noMtu[0].mtu)
    }

    // ── 网络策略读回 ───────────────────────────────────────────────────

    @Test
    fun `流量节省开关解析：官方与历代形态，未知不猜`() {
        assertEquals(true, NetDiagCommands.parseRestrictBackground("restrict-background: enabled"))
        assertEquals(false, NetDiagCommands.parseRestrictBackground("restrict-background: disabled\n"))
        assertEquals(true, NetDiagCommands.parseRestrictBackground("restricted: true"))
        assertEquals(false, NetDiagCommands.parseRestrictBackground("restricted: false"))
        assertEquals(false, NetDiagCommands.parseRestrictBackground("Not restricted"))
        assertNull(NetDiagCommands.parseRestrictBackground(""))
        assertNull(NetDiagCommands.parseRestrictBackground("Unknown argument"))
    }

    @Test
    fun `uid-policy 解析：括号整数优先于 uid 回显，纯策略名不认`() {
        assertEquals(0, NetDiagCommands.parseUidPolicy("POLICY_NONE (0)"))
        assertEquals(1, NetDiagCommands.parseUidPolicy("POLICY_REJECT_METERED_BACKGROUND (1)"))
        assertEquals(4, NetDiagCommands.parseUidPolicy("POLICY_ALLOW_METERED_BACKGROUND (4)"))
        assertEquals(4, NetDiagCommands.parseUidPolicy("4\n"))
        assertEquals(0, NetDiagCommands.parseUidPolicy("uid 10123: POLICY_NONE (0)"))
        assertNull(NetDiagCommands.parseUidPolicy("POLICY_NONE"))
        assertNull(NetDiagCommands.parseUidPolicy(""))
        assertNull(NetDiagCommands.parseUidPolicy("unknown uid"))
    }

    @Test
    fun `设置项 0-1 解析：缺省与未知一律 null`() {
        assertEquals(true, NetDiagCommands.parseSettingFlag("1"))
        assertEquals(false, NetDiagCommands.parseSettingFlag("0"))
        assertNull(NetDiagCommands.parseSettingFlag("null"))
        assertNull(NetDiagCommands.parseSettingFlag("2"))
    }

    @Test
    fun `netpolicy help 探测：只认帮助文本确实列出`() {
        val help = """
            Network policy (netpolicy) commands:
              help
                Print this help text.
              set uid-policy UID POLICY [POLICY ...]
              set restrict-background {true|false}
              get restrict-background
        """.trimIndent()
        val support = NetDiagCommands.parseNetPolicyHelp(help)
        assertEquals(NetDiagCommands.NetPolicySupport(restrictBackground = true, uidPolicy = true), support)
        assertEquals(
            NetDiagCommands.NetPolicySupport(restrictBackground = false, uidPolicy = true),
            NetDiagCommands.parseNetPolicyHelp("  set uid-policy UID POLICY"),
        )
        assertNull(NetDiagCommands.parseNetPolicyHelp("   "))
    }

    // ── 诊断快照采集 ───────────────────────────────────────────────────

    /** 命令回放表：精确命令优先，其次前缀匹配；表外命令抛 AssertionError（防命令拼错仍绿）。 */
    private class FakeGateway(
        private val responses: Map<String, String>,
        private val failing: Set<String> = emptySet(),
        private val truncated: Set<String> = emptySet(),
    ) : ShellGateway {
        val executed = mutableListOf<String>()

        override suspend fun exec(command: String): Result<ShellResult> {
            executed += command
            if (failing.any { command.startsWith(it) }) {
                return Result.success(ShellResult(exitCode = 1, stdout = "", stderr = "denied: $command"))
            }
            val stdout = responses[command]
                ?: responses.entries.firstOrNull { command.startsWith(it.key) }?.value
                ?: throw AssertionError("回放表缺命令：$command")
            return Result.success(
                ShellResult(exitCode = 0, stdout = stdout, stderr = "", truncated = command in truncated),
            )
        }
    }

    private fun healthyResponses(): Map<String, String> = mapOf(
        "dumpsys wifi" to wifiDump11,
        "ip addr show" to ipAddrDump,
        "settings get global private_dns_mode" to "hostname",
        "settings get global private_dns_specifier" to "dns.alidns.com",
        "cmd netpolicy get restrict-background" to "restrict-background: disabled",
        "settings get global wifi_scan_always_enabled" to "null",
        "cmd netpolicy help" to "set uid-policy UID POLICY\nset restrict-background {true|false}",
    )

    @Test
    fun `采集：七项探针全部命中时快照字段齐全且顺序固定`() = runTest {
        val gateway = FakeGateway(healthyResponses())
        val snapshot = NetDiagCommands.collect(gateway)
        assertEquals(-48, snapshot.wifi?.rssiDbm)
        assertEquals("dns.alidns.com", snapshot.privateDns?.specifier)
        assertEquals(false, snapshot.dataSaver)
        assertNull(snapshot.wifiScanAlwaysAllowed) // 未设 → null（不猜系统默认）
        assertEquals(listOf("wlan0", "rmtn_data0", "tun0"), snapshot.interfaces.map { it.name })
        assertEquals(true, snapshot.netPolicySupport?.uidPolicy)
        assertTrue(snapshot.failedProbes.isEmpty())
        assertFalse(snapshot.truncated)
        assertEquals(
            listOf(
                "dumpsys wifi",
                "ip addr show",
                "settings get global private_dns_mode",
                "settings get global private_dns_specifier",
                "cmd netpolicy get restrict-background",
                "settings get global wifi_scan_always_enabled",
                "cmd netpolicy help",
            ),
            gateway.executed,
        )
    }

    @Test
    fun `采集：部分探针失败照常返回，缺项如实计入 failedProbes`() = runTest {
        val gateway = FakeGateway(
            healthyResponses(),
            failing = setOf("cmd netpolicy get restrict-background"),
            truncated = setOf("dumpsys wifi"),
        )
        val snapshot = NetDiagCommands.collect(gateway)
        assertNull(snapshot.dataSaver)
        assertEquals(listOf("流量节省"), snapshot.failedProbes)
        assertEquals(-48, snapshot.wifi?.rssiDbm) // 其余探针不受影响
        assertTrue(snapshot.truncated)
    }

    @Test
    fun `采集：全部探针失败时抛出首个异常（Shizuku 未就绪由页面落 Error 态）`() {
        // 每条 exec 都以 ShizukuUnavailableException 失败（binder 不在的真实形态）
        val unavailable = ShellGateway { Result.failure(ShizukuUnavailableException("Shizuku 未运行")) }
        assertThrows(ShizukuUnavailableException::class.java) {
            runBlocking { NetDiagCommands.collect(unavailable) }
        }
    }

    @Test
    fun `采集：探针全部以非零退出失败时抛出读失败异常而非返回空快照`() {
        val denied = FakeGateway(emptyMap(), failing = setOf(""))
        assertThrows(IllegalStateException::class.java) {
            runBlocking { NetDiagCommands.collect(denied) }
        }
    }
}
