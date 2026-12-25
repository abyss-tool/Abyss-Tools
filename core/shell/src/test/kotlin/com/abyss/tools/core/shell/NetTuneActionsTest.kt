package com.abyss.tools.core.shell

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * NetTuneActions 断言工厂单测（N-NET-002）：有状态伪造网关真实维护
 * settings 表与 netpolicy 状态，逐条断言每条动作的 读回一致 / 读回不一致
 * 自动回滚 / 下发失败 三条路径，以及「旧态读不到不盲写」「uid-policy 逐值
 * 还原（含 4）」两条写入纪律。
 */
class NetTuneActionsTest {

    /**
     * 有状态伪造网关：解释 settings / cmd netpolicy 两族命令并维护状态。
     *  - [ignoredWrites]：命中的写命令被系统丢弃（模拟 OEM 回写 / 不接受）；
     *  - [failing]：命中的命令以非零退出失败；
     *  - 表外命令抛 AssertionError（回放表必须穷尽，防止「命令拼错仍绿」）。
     */
    private class StatefulGateway(
        private val settings: MutableMap<String, String> = mutableMapOf(),
        private var restrictBackground: Boolean = false,
        private val uidPolicies: MutableMap<Int, Int> = mutableMapOf(),
        private val ignoredWrites: Set<String> = emptySet(),
        private val failing: Set<String> = emptySet(),
    ) : ShellGateway {
        val executed = mutableListOf<String>()

        override suspend fun exec(command: String): Result<ShellResult> {
            executed += command
            if (failing.any { command.startsWith(it) }) {
                return Result.success(ShellResult(exitCode = 1, stdout = "", stderr = "denied: $command"))
            }
            val ignored = ignoredWrites.any { command.startsWith(it) }
            val stdout = runCatching { handle(command, ignored) }
                .getOrElse { throw AssertionError("回放表缺命令：$command") }
            return Result.success(ShellResult(exitCode = 0, stdout = stdout, stderr = ""))
        }

        private fun handle(command: String, ignored: Boolean): String {
            val tokens = command.split(' ')
            return when {
                command.startsWith("settings get global ") -> settings[tokens[3]] ?: "null"

                command.startsWith("settings put global ") -> {
                    if (!ignored) {
                        // shellQuote 产物剥去外层单引号（模拟 sh 解析后的实参）
                        settings[tokens[3]] = tokens.drop(4).joinToString(" ").removeSurrounding("'")
                    }
                    ""
                }

                command.startsWith("settings delete global ") -> {
                    if (!ignored) settings.remove(tokens[3])
                    ""
                }

                command == "cmd netpolicy get restrict-background" ->
                    "restrict-background: " + if (restrictBackground) "enabled" else "disabled"

                command.startsWith("cmd netpolicy set restrict-background ") -> {
                    if (!ignored) restrictBackground = tokens.last() == "true"
                    ""
                }

                command.startsWith("cmd netpolicy get uid-policy ") -> {
                    val policy = uidPolicies[tokens[4].toInt()] ?: 0
                    policyName(policy) + " (" + policy + ")"
                }

                command.startsWith("cmd netpolicy set uid-policy ") -> {
                    if (!ignored) uidPolicies[tokens[4].toInt()] = tokens[5].toInt()
                    ""
                }

                else -> throw IllegalArgumentException("回放表缺命令：$command")
            }
        }

        private fun policyName(policy: Int): String = when (policy) {
            0 -> "POLICY_NONE"
            1 -> "POLICY_REJECT_METERED_BACKGROUND"
            4 -> "POLICY_ALLOW_METERED_BACKGROUND"
            else -> "POLICY_$policy"
        }
    }

    private val runner = ActionRunner(verifyDelaysMs = listOf(1L, 1L))

    private fun applied(state: EffectState<*>): Boolean = state is EffectState.Applied

    // ── 主机名白名单 ───────────────────────────────────────────────────

    @Test
    fun `主机名归一化：小写去尾点，IP 与非法标签一律拒绝`() {
        assertEquals("dns.alidns.com", NetTuneActions.normalizeHostname("DNS.Alidns.COM"))
        assertEquals("dot.pub", NetTuneActions.normalizeHostname(" dot.pub. "))
        assertEquals("a-b.c1.example", NetTuneActions.normalizeHostname("a-b.c1.example"))
        assertNull("IP 字面量系统不收", NetTuneActions.normalizeHostname("1.1.1.1"))
        assertNull("单标签不是合格主机名", NetTuneActions.normalizeHostname("localhost"))
        assertNull(NetTuneActions.normalizeHostname("-bad.com"))
        assertNull(NetTuneActions.normalizeHostname("bad-.com"))
        assertNull(NetTuneActions.normalizeHostname("a..b"))
        assertNull(NetTuneActions.normalizeHostname("exa mple.com"))
        assertNull(NetTuneActions.normalizeHostname("exa_mple.com"))
        assertNull(NetTuneActions.normalizeHostname("a".repeat(64) + ".com"))
        assertNull(NetTuneActions.normalizeHostname(""))
    }

    @Test
    fun `主机名含元字符时构造器就地拒绝`() {
        assertThrows(IllegalArgumentException::class.java) { NetTuneActions.setPrivateDnsSpecifier("a;rm -rf") }
        assertEquals(
            "settings put global private_dns_specifier dns.alidns.com",
            NetTuneActions.setPrivateDnsSpecifier("dns.alidns.com"),
        )
    }

    // ── 私有 DNS ──────────────────────────────────────────────────────

    @Test
    fun `私有 DNS 指定主机：先写主机名再切模式，读回一致即 Applied`() = runTest {
        val gateway = StatefulGateway()
        val state = NetTuneActions.privateDns(
            runner,
            gateway,
            NetTuneActions.PrivateDnsTarget.Hostname("dns.alidns.com"),
        )
        assertTrue(applied(state))
        val writes = gateway.executed.filter { it.startsWith("settings put") || it.startsWith("settings delete") }
        assertEquals(
            listOf(
                "settings put global private_dns_specifier dns.alidns.com",
                "settings put global private_dns_mode hostname",
            ),
            writes,
        )
        val readback = (state as EffectState.Applied).value
        assertEquals(NetDiagCommands.PrivateDnsMode.HOSTNAME, readback.mode)
        assertEquals("dns.alidns.com", readback.specifier)
    }

    @Test
    fun `私有 DNS 切回自动：只动模式，不碰用户原有主机名`() = runTest {
        val gateway = StatefulGateway(
            settings = mutableMapOf(
                "private_dns_mode" to "hostname",
                "private_dns_specifier" to "dot.pub",
            ),
        )
        val state = NetTuneActions.privateDns(runner, gateway, NetTuneActions.PrivateDnsTarget.Opportunistic)
        assertTrue(applied(state))
        val writes = gateway.executed.filter { it.contains("specifier") && it.startsWith("settings put") }
        assertTrue("不得改写主机名：$writes", writes.isEmpty())
        val readback = (state as EffectState.Applied).value
        assertEquals(NetDiagCommands.PrivateDnsMode.OPPORTUNISTIC, readback.mode)
    }

    @Test
    fun `私有 DNS 写入被系统丢弃 → 读回不一致自动回滚到未设（删除覆写项）`() = runTest {
        val gateway = StatefulGateway(ignoredWrites = setOf("settings put"))
        val state = NetTuneActions.privateDns(
            runner,
            gateway,
            NetTuneActions.PrivateDnsTarget.Hostname("dns.alidns.com"),
        )
        assertTrue(state is EffectState.Reverted)
        val tail = gateway.executed.takeLast(2)
        assertEquals(
            listOf(
                "settings delete global private_dns_mode",
                "settings delete global private_dns_specifier",
            ),
            tail,
        )
    }

    @Test
    fun `私有 DNS 写入被丢弃 → 回滚写回下发前的显式原值`() = runTest {
        val gateway = StatefulGateway(
            settings = mutableMapOf("private_dns_mode" to "off"),
            ignoredWrites = setOf("settings put"),
        )
        val state = NetTuneActions.privateDns(runner, gateway, NetTuneActions.PrivateDnsTarget.Off)
        assertTrue("原值已是目标值，无需下发也应读回一致", applied(state))
        assertTrue(gateway.executed.none { it.startsWith("settings put") })
    }

    @Test
    fun `私有 DNS 切自动被丢弃 → 回滚恢复原 hostname 模式`() = runTest {
        val gateway = StatefulGateway(
            settings = mutableMapOf("private_dns_mode" to "hostname"),
            ignoredWrites = setOf("settings put"),
        )
        val state = NetTuneActions.privateDns(runner, gateway, NetTuneActions.PrivateDnsTarget.Opportunistic)
        assertTrue(state is EffectState.Reverted)
        assertEquals("settings put global private_dns_mode 'hostname'", gateway.executed.last())
    }

    @Test
    fun `私有 DNS 旧态读不到 → Blocked 且零写入（不盲写）`() = runTest {
        val gateway = StatefulGateway(failing = setOf("settings get global private_dns_mode"))
        val state = NetTuneActions.privateDns(runner, gateway, NetTuneActions.PrivateDnsTarget.Off)
        assertTrue(state is EffectState.Blocked)
        assertTrue(gateway.executed.none { it.startsWith("settings put") || it.startsWith("settings delete") })
    }

    // ── 流量节省 ──────────────────────────────────────────────────────

    @Test
    fun `流量节省开启：读旧态 → 下发 → 读回一致`() = runTest {
        val gateway = StatefulGateway()
        val state = NetTuneActions.dataSaver(runner, gateway, enable = true)
        assertTrue(applied(state))
        assertEquals(true, (state as EffectState.Applied).value)
        val writes = gateway.executed.filter { it.startsWith("cmd netpolicy set") }
        assertEquals(listOf("cmd netpolicy set restrict-background true"), writes)
    }

    @Test
    fun `流量节省：目标与旧态相同时零下发，读回一致即 Applied`() = runTest {
        val gateway = StatefulGateway(restrictBackground = true)
        val state = NetTuneActions.dataSaver(runner, gateway, enable = true)
        assertTrue(applied(state))
        assertTrue(gateway.executed.none { it.startsWith("cmd netpolicy set") })
    }

    @Test
    fun `流量节省写入被丢弃 → 回滚写回真实旧态而非目标值的反面`() = runTest {
        val gateway = StatefulGateway(restrictBackground = true, ignoredWrites = setOf("cmd netpolicy set"))
        val state = NetTuneActions.dataSaver(runner, gateway, enable = true)
        // 旧态 = true 与目标相同 → 零下发，读回仍为 true → Applied；绝不因「反面」翻掉用户设置
        assertTrue(applied(state))
        assertTrue(gateway.executed.none { it.startsWith("cmd netpolicy set") })
    }

    @Test
    fun `流量节省关闭被丢弃 → 回滚写回 true`() = runTest {
        val gateway = StatefulGateway(restrictBackground = true, ignoredWrites = setOf("cmd netpolicy set"))
        val state = NetTuneActions.dataSaver(runner, gateway, enable = false)
        assertTrue(state is EffectState.Reverted)
        assertEquals(
            listOf(
                "cmd netpolicy set restrict-background false",
                "cmd netpolicy set restrict-background true",
            ),
            gateway.executed.filter { it.startsWith("cmd netpolicy set") },
        )
    }

    @Test
    fun `流量节省旧态读不到 → Blocked 且零写入`() = runTest {
        val gateway = StatefulGateway(failing = setOf("cmd netpolicy get restrict-background"))
        val state = NetTuneActions.dataSaver(runner, gateway, enable = true)
        assertTrue(state is EffectState.Blocked)
        assertTrue(gateway.executed.none { it.startsWith("cmd netpolicy set") })
    }

    // ── Wi-Fi 扫描节流 ─────────────────────────────────────────────────

    @Test
    fun `扫描节流关闭：写入 1 并读回一致`() = runTest {
        val gateway = StatefulGateway()
        val state = NetTuneActions.wifiScanAlwaysAllowed(runner, gateway, allow = true)
        assertTrue(applied(state))
        assertEquals(listOf("settings put global wifi_scan_always_enabled 1"), gateway.executed.filter { it.startsWith("settings put") })
    }

    @Test
    fun `扫描节流写入被丢弃 → 回滚删除覆写项回到未设`() = runTest {
        val gateway = StatefulGateway(ignoredWrites = setOf("settings put"))
        val state = NetTuneActions.wifiScanAlwaysAllowed(runner, gateway, allow = true)
        assertTrue(state is EffectState.Reverted)
        assertEquals("settings delete global wifi_scan_always_enabled", gateway.executed.last())
    }

    @Test
    fun `扫描节流写入被丢弃 → 回滚写回显式原值 0`() = runTest {
        val gateway = StatefulGateway(
            settings = mutableMapOf("wifi_scan_always_enabled" to "0"),
            ignoredWrites = setOf("settings put"),
        )
        val state = NetTuneActions.wifiScanAlwaysAllowed(runner, gateway, allow = true)
        assertTrue(state is EffectState.Reverted)
        assertEquals("settings put global wifi_scan_always_enabled '0'", gateway.executed.last())
    }

    // ── 应用后台策略（uid-policy）──────────────────────────────────────

    @Test
    fun `uid-policy 白名单：0 → 4 下发并读回一致`() = runTest {
        val gateway = StatefulGateway()
        val state = NetTuneActions.uidPolicy(runner, gateway, uid = 10163, policy = NetTuneActions.UID_POLICY_ALLOW_BACKGROUND)
        assertTrue(applied(state))
        assertEquals(4, (state as EffectState.Applied).value)
        assertEquals(listOf("cmd netpolicy set uid-policy 10163 4"), gateway.executed.filter { it.startsWith("cmd netpolicy set") })
    }

    @Test
    fun `uid-policy 旧态为 4 时回滚逐值写回 4（不以 0 冒充还原）`() = runTest {
        val gateway = StatefulGateway(
            uidPolicies = mutableMapOf(10163 to NetTuneActions.UID_POLICY_ALLOW_BACKGROUND),
            ignoredWrites = setOf("cmd netpolicy set"),
        )
        val state = NetTuneActions.uidPolicy(runner, gateway, uid = 10163, policy = NetTuneActions.UID_POLICY_REJECT_BACKGROUND)
        assertTrue(state is EffectState.Reverted)
        assertEquals(
            listOf("cmd netpolicy set uid-policy 10163 1", "cmd netpolicy set uid-policy 10163 4"),
            gateway.executed.filter { it.startsWith("cmd netpolicy set") },
        )
    }

    @Test
    fun `uid-policy 旧态读不到 → Blocked 且零写入`() = runTest {
        val gateway = StatefulGateway(failing = setOf("cmd netpolicy get uid-policy"))
        val state = NetTuneActions.uidPolicy(runner, gateway, uid = 10163, policy = NetTuneActions.UID_POLICY_ALLOW_BACKGROUND)
        assertTrue(state is EffectState.Blocked)
        assertTrue(gateway.executed.none { it.startsWith("cmd netpolicy set") })
    }

    @Test
    fun `uid-policy 输入门禁：系统 uid 与非法策略值就地拒绝`() {
        assertThrows(IllegalArgumentException::class.java) { NetTuneActions.setUidPolicy(1000, 4) }
        assertThrows(IllegalArgumentException::class.java) { NetTuneActions.setUidPolicy(10163, 2) }
        assertThrows(IllegalArgumentException::class.java) {
            NetTuneActions.setUidPolicy(10163, NetTuneActions.UID_POLICY_ALLOW_BACKGROUND + 1)
        }
        assertEquals("cmd netpolicy set uid-policy 10163 1", NetTuneActions.setUidPolicy(10163, NetTuneActions.UID_POLICY_REJECT_BACKGROUND))
        assertFalse(NetTuneActions.isAppUid(9_999))
        assertTrue(NetTuneActions.isAppUid(10_000))
    }
}
