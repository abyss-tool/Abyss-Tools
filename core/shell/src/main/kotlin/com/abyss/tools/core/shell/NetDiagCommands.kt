package com.abyss.tools.core.shell

import java.util.Locale

// ── 网络只读诊断命令面（N-NET-002 · 《网速优化完整方案》E1 / E2）──────────────

/**
 * 网络只读诊断命令面（N-NET-002，纯 Kotlin 零 Android 依赖 —— 可单测）。
 *
 * 定位（规格 §2 / §3.5）：shell 身份只触及「策略面与观测面」，碰不到射频 /
 * 基带 / 内核队列，因此本文件只做三件事：
 *  1. 观测：dumpsys wifi / ip addr / settings / cmd netpolicy 的**只读**命令；
 *  2. 解析：dump 形态随 ROM / 版本漂移，一律行级 token 归因，读不到即 null
 *     （fail-closed：绝不把「读不到」猜成「没有」）；
 *  3. 能力探测：`cmd netpolicy help` 探测本机子命令集合（语法随版本漂移，
 *     写入前先知道本机认不认）。
 *
 * 命令全部是常量白名单（零用户输入拼接面），与流量审计页的
 * `dumpsys netstats` 同纪律。
 */
object NetDiagCommands {

    // ── 命令面（只读）──────────────────────────────────────────────────

    fun dumpWifi(): String = "dumpsys wifi"

    fun ipAddrShow(): String = "ip addr show"

    fun netPolicyHelp(): String = "cmd netpolicy help"

    fun getRestrictBackground(): String = "cmd netpolicy get restrict-background"

    fun getUidPolicy(uid: Int): String {
        require(uid >= 0) { "非法 uid（须为非负）：$uid" }
        return "cmd netpolicy get uid-policy $uid"
    }

    fun readPrivateDnsMode(): String = "settings get global private_dns_mode"

    fun readPrivateDnsSpecifier(): String = "settings get global private_dns_specifier"

    fun readWifiScanAlwaysEnabled(): String = "settings get global wifi_scan_always_enabled"

    // ── 私有 DNS ──────────────────────────────────────────────────────

    /**
     * 私有 DNS 模式（Settings.Global.private_dns_mode 的三个合法值）。
     * 只影响域名解析（加密 / 防劫持），不改变链路带宽。
     */
    enum class PrivateDnsMode(val label: String, val modeValue: String) {
        OFF("关闭", "off"),
        OPPORTUNISTIC("自动", "opportunistic"),
        HOSTNAME("指定主机", "hostname"),
        ;

        companion object {
            /**
             * settings 回读 → 模式。未设（"null"）= 系统默认「自动」；其余
             * 未知值（空输出 / OEM 私有值）→ null，绝不猜。
             */
            fun parse(raw: String): PrivateDnsMode? = when (raw.trim().lowercase(Locale.ROOT)) {
                "off" -> OFF
                "opportunistic", "null" -> OPPORTUNISTIC
                "hostname" -> HOSTNAME
                else -> null
            }
        }
    }

    /** 私有 DNS 当前设置：模式 + 指定主机名（仅「指定主机」模式有意义）。 */
    data class PrivateDnsSetting(
        val mode: PrivateDnsMode,
        val specifier: String?,
        /** 模式是否为用户显式设置（未设 = 跟随系统默认「自动」）。 */
        val explicit: Boolean,
    )

    /**
     * 两次 settings 回读 → 私有 DNS 设置。模式读不到 → 整体 null（fail-closed）；
     * 主机名仅在「指定主机」模式下读取（其余模式系统不消费该项）。
     */
    fun parsePrivateDns(modeRaw: String, specifierRaw: String): PrivateDnsSetting? {
        val mode = PrivateDnsMode.parse(modeRaw) ?: return null
        val specifier = specifierRaw.trim().takeIf { it.isNotEmpty() && it != SETTINGS_NULL }
        return PrivateDnsSetting(
            mode = mode,
            specifier = if (mode == PrivateDnsMode.HOSTNAME) specifier else null,
            explicit = modeRaw.trim() != SETTINGS_NULL,
        )
    }

    /** settings get 未设时的字面输出（Android settings 语义）。 */
    const val SETTINGS_NULL: String = "null"

    // ── Wi-Fi 链路读数 ─────────────────────────────────────────────────

    /**
     * Wi‑Fi 当前连接读数（`dumpsys wifi` 行级 token 归因）。任一字段读不到
     * 即 null —— 页面按「未读到」如实展示，不用 0 或占位值顶替。
     */
    data class WifiLinkInfo(
        val rssiDbm: Int?,
        val linkSpeedMbps: Int?,
        val frequencyMhz: Int?,
        /** 消费者口径的代际名（Wi‑Fi 5 / 6 / 6E / 7 …）；读不到或代码未知 → null。 */
        val standard: String?,
        val supplicantState: String?,
    ) {
        /** 频段：2.4 GHz / 5 GHz / 6 GHz；频率缺失或落在已知频段之外 → null。 */
        val band: String? get() = frequencyMhz?.let { bandOf(it) }

        companion object {
            fun bandOf(mhz: Int): String? = when (mhz) {
                in 2_400..2_500 -> "2.4 GHz"
                in 5_150..5_925 -> "5 GHz"
                in 5_925..7_125 -> "6 GHz"
                else -> null
            }
        }
    }

    // RSSI 行级 token：扫描结果行用 level= 不用 RSSI:，不会误命中；首个落在
    // 合法域 [-127, -1] 的值才算读到（未连接时系统回显占位大数）。
    private val RSSI_TOKEN = Regex("""\bRSSI:\s*(-?\d+)""")

    // Android 8 写 "Link: 72 Mbps"，9+ 写 "Link speed: 866Mbps"。
    private val LINK_SPEED_TOKEN = Regex("""\bLink(?: speed)?:\s*(\d+)\s*Mbps""", RegexOption.IGNORE_CASE)

    private val FREQUENCY_TOKEN = Regex("""\bFrequency:\s*(\d+)\s*MHz""", RegexOption.IGNORE_CASE)

    private val WIFI_STANDARD_TOKEN = Regex("""\bWi-?Fi standard:\s*(\d+)""", RegexOption.IGNORE_CASE)

    private val SUPPLICANT_TOKEN = Regex("""\bSupplicant state:\s*(\w+)""")

    /**
     * Wi‑Fi 代际代码（WifiAnnotations.WIFI_STANDARD_*）→ 消费者口径代际名。
     * ax 落在 6 GHz 频段时称 6E；未知代码 → null（不猜）。
     */
    fun standardLabel(code: Int, frequencyMhz: Int?): String? = when (code) {
        1, 2, 3 -> "802.11a/b/g"
        4 -> "Wi‑Fi 4"
        5 -> "Wi‑Fi 5"
        6 -> if (frequencyMhz != null && frequencyMhz >= 5_925) "Wi‑Fi 6E" else "Wi‑Fi 6"
        8 -> "Wi‑Fi 7"
        else -> null
    }

    /**
     * 解析 dumpsys wifi 的当前连接读数。RSSI / 速率 / 频率三者全读不到
     * → null（未连接，或该 ROM 的 dump 形态没被认出来 —— 两者对页面同义：
     * 「没有可展示的读数」）。
     */
    fun parseWifiLink(dump: String): WifiLinkInfo? {
        val rssi = RSSI_TOKEN.findAll(dump)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .firstOrNull { it in -127..-1 }
        val speed = LINK_SPEED_TOKEN.find(dump)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        val frequency = FREQUENCY_TOKEN.find(dump)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        if (rssi == null && speed == null && frequency == null) return null
        val standard = WIFI_STANDARD_TOKEN.find(dump)?.groupValues?.get(1)?.toIntOrNull()
            ?.let { standardLabel(it, frequency) }
        val state = SUPPLICANT_TOKEN.find(dump)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
        return WifiLinkInfo(
            rssiDbm = rssi,
            linkSpeedMbps = speed,
            frequencyMhz = frequency,
            standard = standard,
            supplicantState = state,
        )
    }

    // ── 网络接口与 MTU（ip addr show）─────────────────────────────────

    /** 单个网络接口的读数（只收 UP 态接口；地址只收全局可路由地址）。 */
    data class NetInterface(
        val name: String,
        val mtu: Int?,
        val ipv4Global: List<String>,
        val ipv6Global: List<String>,
    )

    // 接口头：`30: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500 … state UP …`
    //（veth 的 "eth0@if5" 取 @ 前的本端名；VLAN 点分名照收）。
    private val IFACE_HEADER = Regex("""^\s*(\d+):\s+([A-Za-z0-9_.\-]+)(?:@\w+)?:\s*<([^>]*)>(.*)$""")
    private val IFACE_MTU = Regex("""\bmtu\s+(\d+)""")
    private val IFACE_STATE = Regex("""\bstate\s+(\S+)""")
    private val INET4_LINE = Regex("""^\s*inet\s+(\d{1,3}(?:\.\d{1,3}){3})/\d+\b(.*)$""")
    private val INET6_LINE = Regex("""^\s*inet6\s+([0-9A-Fa-f:.]+)/\d+\b(.*)$""")

    /**
     * 解析 `ip addr show`：只保留 UP 态接口（不含 lo），每接口的全局 IPv4 /
     * IPv6 地址各按出现顺序收录。地址行必须同带 `scope global` 才计入 ——
     * 链路本地（fe80::）与宿主回环不是「可路由地址」，不计。
     */
    fun parseInterfaces(dump: String): List<NetInterface> {
        data class Builder(
            val name: String,
            var mtu: Int? = null,
            val ipv4: MutableList<String> = mutableListOf(),
            val ipv6: MutableList<String> = mutableListOf(),
        )

        val builders = LinkedHashMap<String, Builder>()
        var current: Builder? = null
        dump.lineSequence().forEach { raw ->
            val header = IFACE_HEADER.find(raw)
            if (header != null) {
                val name = header.groupValues[2]
                val flags = header.groupValues[3]
                val rest = header.groupValues[4]
                val isUp = flags.split(',').any { it.trim() == "UP" } &&
                    IFACE_STATE.find(rest)?.groupValues?.get(1)?.uppercase(Locale.ROOT) != "DOWN"
                current = if (isUp && name != "lo") {
                    Builder(name, mtu = IFACE_MTU.find(rest)?.groupValues?.get(1)?.toIntOrNull())
                } else {
                    null
                }
                current?.let { builders[it.name] = it }
                return@forEach
            }
            val target = current ?: return@forEach
            INET4_LINE.find(raw)?.let { match ->
                if (match.groupValues[2].contains("scope global")) target.ipv4 += match.groupValues[1]
                return@forEach
            }
            INET6_LINE.find(raw)?.let { match ->
                if (match.groupValues[2].contains("scope global")) target.ipv6 += match.groupValues[1]
            }
        }
        return builders.values.map { NetInterface(it.name, it.mtu, it.ipv4, it.ipv6) }
    }

    // ── 网络策略读回 ───────────────────────────────────────────────────

    private val TRUE_TOKEN = Regex("""\b(true|enabled)\b""")
    private val FALSE_TOKEN = Regex("""\b(false|disabled|not restricted)\b""")
    private val POLICY_IN_PARENS = Regex("""\((-?\d+)\)\s*$""")

    /**
     * `cmd netpolicy get restrict-background` 回读 → 流量节省开关。
     * 官方形态 "restrict-background: enabled/disabled"，历代亦有
     * "restricted: true/false"；两者皆无（空 / 报错文案）→ null，绝不猜。
     */
    fun parseRestrictBackground(output: String): Boolean? {
        val text = output.trim().lowercase(Locale.ROOT)
        if (text.isEmpty()) return null
        return when {
            TRUE_TOKEN.containsMatchIn(text) -> true
            FALSE_TOKEN.containsMatchIn(text) -> false
            else -> null
        }
    }

    /**
     * `cmd netpolicy get uid-policy <uid>` 回读 → 策略值（0 默认 / 1 拒绝
     * 后台流量 / 4 显式允许后台流量）。只认两种已知形态：官方
     * "POLICY_XXX (N)" 的括号整数、裸整数 "4"。纯策略名 / 空 / 报错文案
     * → null。若个别 ROM 回显「uid 10123: …」，不会把 uid 当策略值。
     */
    fun parseUidPolicy(output: String): Int? {
        val text = output.trim()
        if (text.isEmpty()) return null
        POLICY_IN_PARENS.find(text)?.let { match ->
            return match.groupValues[1].toIntOrNull()?.takeIf { it >= 0 }
        }
        return text.toIntOrNull()?.takeIf { it >= 0 }
    }

    /** settings get 的 0/1 解析：缺省（"null"）与未知值 → null，绝不猜默认值。 */
    fun parseSettingFlag(output: String): Boolean? = when (output.trim()) {
        "1", "true" -> true
        "0", "false" -> false
        else -> null
    }

    /**
     * `cmd netpolicy help` 的子命令支持面。只认「帮助文本确实列出」为支持；
     * 帮助文本拿不到（null）时调用方不得据此判「不支持」—— 以读回断言为准。
     */
    data class NetPolicySupport(
        val restrictBackground: Boolean,
        val uidPolicy: Boolean,
    )

    fun parseNetPolicyHelp(help: String): NetPolicySupport? {
        if (help.isBlank()) return null
        return NetPolicySupport(
            restrictBackground = help.contains("set restrict-background"),
            uidPolicy = help.contains("set uid-policy"),
        )
    }

    // ── 诊断快照采集 ───────────────────────────────────────────────────

    /**
     * 一次诊断采集的聚合快照。读不到的探测项保持 null 并计入
     * [failedProbes]（页面如实提示「N 项未读到」，不把缺项伪装成「没有」）。
     */
    data class NetHealthSnapshot(
        val wifi: WifiLinkInfo?,
        val privateDns: PrivateDnsSetting?,
        val dataSaver: Boolean?,
        val wifiScanAlwaysAllowed: Boolean?,
        val interfaces: List<NetInterface>,
        val netPolicySupport: NetPolicySupport?,
        val failedProbes: List<String>,
        /** 任一探针输出被通道截断（dumpsys wifi 在长开机设备上可超 1MB）。 */
        val truncated: Boolean,
    )

    /**
     * 逐项采集诊断快照（只读，零下发）。探针顺序执行 —— 共享通道有并发
     * 上限，逐条跑不挤占其他页面的前台命令。全部探针失败时抛出首个异常
     * （典型为 Shizuku 未运行 / 未授权），调用方按 UiState.Error 呈现；
     * 部分失败照常返回，缺项如实计入 [NetHealthSnapshot.failedProbes]。
     */
    suspend fun collect(gateway: ShellGateway): NetHealthSnapshot {
        var wifi: WifiLinkInfo? = null
        var interfaces: List<NetInterface> = emptyList()
        var privateDns: PrivateDnsSetting? = null
        var dataSaver: Boolean? = null
        var scanAllowed: Boolean? = null
        var support: NetPolicySupport? = null
        var truncated = false
        var succeeded = 0
        var firstError: Throwable? = null
        val failed = mutableListOf<String>()

        /** 单探针：成功返回 stdout（null = 读不到，计入 failedProbes）。 */
        suspend fun probe(name: String, command: String): String? {
            val result = gateway.exec(command)
            val body = result.getOrNull()
            if (body == null || !body.isSuccess) {
                failed += name
                if (firstError == null) {
                    firstError = result.exceptionOrNull()
                        ?: IllegalStateException("$name 读取失败（exit=${body?.exitCode}）")
                }
                return null
            }
            succeeded++
            if (body.truncated) truncated = true
            return body.stdout
        }

        probe("Wi-Fi 读数", dumpWifi())?.let { wifi = parseWifiLink(it) }
        probe("网络接口", ipAddrShow())?.let { interfaces = parseInterfaces(it) }
        val dnsMode = probe("私有 DNS 模式", readPrivateDnsMode())
        val dnsSpecifier = probe("私有 DNS 主机", readPrivateDnsSpecifier())
        if (dnsMode != null && dnsSpecifier != null) {
            privateDns = parsePrivateDns(dnsMode, dnsSpecifier)
        }
        probe("流量节省", getRestrictBackground())?.let { dataSaver = parseRestrictBackground(it) }
        probe("Wi-Fi 扫描策略", readWifiScanAlwaysEnabled())?.let { scanAllowed = parseSettingFlag(it) }
        probe("netpolicy 子命令", netPolicyHelp())?.let { support = parseNetPolicyHelp(it) }

        if (succeeded == 0) {
            throw firstError ?: ShizukuUnavailableException("诊断探针全部失败")
        }
        return NetHealthSnapshot(
            wifi = wifi,
            privateDns = privateDns,
            dataSaver = dataSaver,
            wifiScanAlwaysAllowed = scanAllowed,
            interfaces = interfaces,
            netPolicySupport = support,
            failedProbes = failed,
            truncated = truncated,
        )
    }
}
