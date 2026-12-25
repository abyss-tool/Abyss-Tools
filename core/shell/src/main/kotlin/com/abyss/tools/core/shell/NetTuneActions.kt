package com.abyss.tools.core.shell

import java.util.Locale

/**
 * 网络策略写入的生效态动作工厂（N-NET-002，规格《网速优化完整方案》§3.3 C1 /
 * §3.4 D1）。每条动作都走 [ActionRunner]：apply 下发 → verify 读回断言 →
 * 不一致自动 rollback，UI 只消费 [EffectState]。
 *
 * 四条动作及其诚实边界（页面文案同步声明，不藏在代码里）：
 *  - 私有 DNS：加密解析与防劫持，**不改变链路带宽**；
 *  - 流量节省：后台腾让，**不提升带宽**（数据节省白名单靠 uid-policy 显式允许）；
 *  - Wi‑Fi 扫描节流：发现 / 漫游更及时 vs 更耗电的**权衡项**；
 *  - 应用后台策略：只决定「后台能不能联网」，**没有速率或优先级语义**。
 *
 * 写入纪律（规格 §7 门禁 1 / 4 / 7）：
 *  - 每条写命令必带读回断言与回滚（SHL-009）；旧态读不到就**不盲写**
 *    （回滚无从谈起的写入一律取消）；
 *  - uid-policy 写 4（显式允许）前先记录旧态，回滚**逐值还原**（含 4）；
 *  - 私有 DNS 只写主机名不写 IP（系统只认主机名），主机名先过白名单字符集。
 *
 * 工程纪律：纯 Kotlin 零 Android 依赖，可单测（伪造网关回放读回值）。
 */
object NetTuneActions {

    // ── 生效范围声明（UI 状态行直接渲染）───────────────────────────────

    /** 私有 DNS：全系统解析路径，只影响解析加密与防劫持。 */
    val PRIVATE_DNS_SCOPE = EffectScope(
        target = "系统私有 DNS（private_dns_mode / private_dns_specifier）",
        visibleTo = "全系统域名解析（Wi‑Fi 与移动数据）",
        invalidatedBy = setOf("系统设置页改写", "恢复出厂设置"),
        needsGuard = false,
        honestLabel = "加密解析与防劫持 · 不改变链路带宽",
    )

    /** 流量节省：系统级后台数据策略，语义是腾让而非速率。 */
    val DATA_SAVER_SCOPE = EffectScope(
        target = "网络策略服务（cmd netpolicy restrict-background）",
        visibleTo = "全系统应用的移动数据后台访问",
        invalidatedBy = setOf("系统设置页切换", "流量节省页改写"),
        needsGuard = false,
        honestLabel = "后台腾让 · 不提升带宽",
    )

    /** Wi‑Fi 扫描节流：全系统后台扫描频次，权衡项（更及时 vs 更耗电）。 */
    val WIFI_SCAN_SCOPE = EffectScope(
        target = "Wi‑Fi 扫描节流开关（wifi_scan_always_enabled）",
        visibleTo = "全系统应用的后台 Wi‑Fi 扫描频次",
        invalidatedBy = setOf("系统设置页改写", "恢复出厂设置"),
        needsGuard = false,
        honestLabel = "发现与漫游更及时 · 更耗电（权衡项）",
    )

    /** 应用后台策略：单应用计量网络后台访问，无速率 / 优先级语义。 */
    val UID_POLICY_SCOPE = EffectScope(
        target = "网络策略服务（cmd netpolicy uid-policy）",
        visibleTo = "所选应用在计量网络下的后台访问",
        invalidatedBy = setOf("系统设置页改写", "应用卸载重装"),
        needsGuard = false,
        honestLabel = "仅后台访问权限 · 不改变速率",
    )

    // ── 私有 DNS ──────────────────────────────────────────────────────

    /** 私有 DNS 目标：跟随系统默认（自动）/ 关闭 / 指定 DoT 主机名。 */
    sealed interface PrivateDnsTarget {
        data object Opportunistic : PrivateDnsTarget
        data object Off : PrivateDnsTarget
        data class Hostname(val host: String) : PrivateDnsTarget
    }

    /** 单条 DNS 标签：字母数字起止，中间允许连字符，最长 63。 */
    private val HOSTNAME_LABEL = Regex("""^[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?$""")

    /**
     * 用户输入 → 合法 DoT 主机名（小写、去尾点），非法 → null。
     * 为什么不收 IP 字面量：系统私有 DNS 的「指定主机」只接受主机名
     * （证书校验按主机名做），填 IP 会被系统判为非法并退回自动模式。
     */
    fun normalizeHostname(raw: String): String? {
        val host = raw.trim().lowercase(Locale.ROOT).trimEnd('.')
        if (host.isEmpty() || host.length > 253) return null
        if (host.all { it.isDigit() || it == '.' }) return null
        val labels = host.split('.')
        if (labels.size < 2) return null
        val legal = labels.all { it.length <= 63 && HOSTNAME_LABEL.matches(it) }
        return host.takeIf { legal }
    }

    private const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
    private const val KEY_PRIVATE_DNS_SPECIFIER = "private_dns_specifier"

    private fun setPrivateDnsMode(mode: String): String = "settings put global $KEY_PRIVATE_DNS_MODE $mode"

    /** 写指定主机名（调用前必须经 [normalizeHostname] 判定合法）。 */
    fun setPrivateDnsSpecifier(host: String): String =
        "settings put global $KEY_PRIVATE_DNS_SPECIFIER " + ShizukuCommands.requireSafeToken(host, "主机名")

    /** 私有 DNS 读回（两次 settings get 的原始值）。 */
    private data class PrivateDnsReadout(val modeRaw: String, val specifierRaw: String)

    private suspend fun readPrivateDns(gateway: ShellGateway): PrivateDnsReadout? {
        val mode = readSettingRaw(gateway, NetDiagCommands.readPrivateDnsMode()) ?: return null
        val specifier = readSettingRaw(gateway, NetDiagCommands.readPrivateDnsSpecifier()) ?: return null
        return PrivateDnsReadout(mode, specifier)
    }

    /**
     * 私有 DNS 切换。指定主机时先写主机名再切模式（模式翻到 hostname 的
     * 那一刻主机名必须已就位）；自动 / 关闭只动模式，不碰用户原有的主机名。
     * 回滚 = 恢复下发前的两项原值（原值未设则删除）。
     */
    suspend fun privateDns(
        runner: ActionRunner,
        gateway: ShellGateway,
        target: PrivateDnsTarget,
    ): EffectState<NetDiagCommands.PrivateDnsSetting> {
        val expectedMode = when (target) {
            PrivateDnsTarget.Off -> NetDiagCommands.PrivateDnsMode.OFF
            PrivateDnsTarget.Opportunistic -> NetDiagCommands.PrivateDnsMode.OPPORTUNISTIC
            is PrivateDnsTarget.Hostname -> NetDiagCommands.PrivateDnsMode.HOSTNAME
        }
        val host = (target as? PrivateDnsTarget.Hostname)?.host
        var previousMode: String? = null
        var previousSpecifier: String? = null
        val action = VerifiedAction(
            id = "net.private-dns",
            scope = PRIVATE_DNS_SCOPE,
            apply = {
                val modeBefore = readSettingRaw(gateway, NetDiagCommands.readPrivateDnsMode())
                    ?: throw CommandFailedException("读不到当前私有 DNS 模式，已取消（不盲写）")
                previousMode = modeBefore
                if (host != null) {
                    val specifierBefore = readSettingRaw(gateway, NetDiagCommands.readPrivateDnsSpecifier())
                        ?: throw CommandFailedException("读不到当前私有 DNS 主机，已取消（不盲写）")
                    previousSpecifier = specifierBefore
                    // 已是目标主机名则零下发（少一条写命令，少一处回滚面）
                    if (specifierBefore != host) {
                        execOrThrow(gateway, setPrivateDnsSpecifier(host))
                    }
                }
                if (modeBefore != expectedMode.modeValue) {
                    execOrThrow(gateway, setPrivateDnsMode(expectedMode.modeValue))
                }
            },
            verify = {
                readPrivateDns(gateway)?.let { readout ->
                    NetDiagCommands.parsePrivateDns(readout.modeRaw, readout.specifierRaw)
                }
            },
            rollback = {
                previousMode?.let { restoreSetting(gateway, KEY_PRIVATE_DNS_MODE, it) }
                previousSpecifier?.let { restoreSetting(gateway, KEY_PRIVATE_DNS_SPECIFIER, it) }
            },
            expect = { setting ->
                setting.mode == expectedMode && (host == null || setting.specifier == host)
            },
        )
        return runner.run(action)
    }

    // ── 流量节省（全局后台数据策略）────────────────────────────────────

    fun setRestrictBackground(enable: Boolean): String =
        "cmd netpolicy set restrict-background " + if (enable) "true" else "false"

    /**
     * 流量节省开关。旧态先读回再下发：读不到就不写（回滚无从谈起）；
     * 回滚 = 写回下发前的真实旧态（而不是「目标值的反面」—— 目标与旧态
     * 相同时反面会把用户原本的设置翻掉）。
     */
    suspend fun dataSaver(
        runner: ActionRunner,
        gateway: ShellGateway,
        enable: Boolean,
    ): EffectState<Boolean> {
        var previous: Boolean? = null
        val action = VerifiedAction(
            id = "net.data-saver",
            scope = DATA_SAVER_SCOPE,
            apply = {
                val current = execOrThrow(gateway, NetDiagCommands.getRestrictBackground())
                previous = NetDiagCommands.parseRestrictBackground(current)
                    ?: throw CommandFailedException("读不到当前流量节省状态，已取消（不盲写）")
                if (previous != enable) {
                    execOrThrow(gateway, setRestrictBackground(enable))
                }
            },
            verify = {
                gateway.exec(NetDiagCommands.getRestrictBackground()).getOrNull()
                    ?.takeIf { it.isSuccess }
                    ?.let { NetDiagCommands.parseRestrictBackground(it.stdout) }
            },
            rollback = { previous?.let { gateway.exec(setRestrictBackground(it)) } },
            expect = { it == enable },
        )
        return runner.run(action)
    }

    // ── Wi‑Fi 扫描节流（权衡项）────────────────────────────────────────

    private const val KEY_WIFI_SCAN_ALWAYS = "wifi_scan_always_enabled"

    fun setWifiScanAlwaysEnabled(allow: Boolean): String =
        "settings put global $KEY_WIFI_SCAN_ALWAYS ${if (allow) 1 else 0}"

    /** 扫描节流开关：回滚恢复原值（未设则删除覆写项，回到系统默认）。 */
    suspend fun wifiScanAlwaysAllowed(
        runner: ActionRunner,
        gateway: ShellGateway,
        allow: Boolean,
    ): EffectState<Boolean> {
        var previousRaw: String? = null
        val action = VerifiedAction(
            id = "net.wifi-scan-always",
            scope = WIFI_SCAN_SCOPE,
            apply = {
                previousRaw = readSettingRaw(gateway, NetDiagCommands.readWifiScanAlwaysEnabled())
                    ?: throw CommandFailedException("读不到当前扫描策略，已取消（不盲写）")
                execOrThrow(gateway, setWifiScanAlwaysEnabled(allow))
            },
            verify = {
                readSettingRaw(gateway, NetDiagCommands.readWifiScanAlwaysEnabled())
                    ?.let { NetDiagCommands.parseSettingFlag(it) }
            },
            rollback = { previousRaw?.let { restoreSetting(gateway, KEY_WIFI_SCAN_ALWAYS, it) } },
            expect = { it == allow },
        )
        return runner.run(action)
    }

    // ── 应用后台策略（uid-policy）──────────────────────────────────────

    /** 0 = 默认（未设策略）。 */
    const val UID_POLICY_NONE = 0

    /** 1 = 拒绝计量网络后台流量。 */
    const val UID_POLICY_REJECT_BACKGROUND = 1

    /** 4 = 显式允许计量网络后台流量（数据节省白名单）。 */
    const val UID_POLICY_ALLOW_BACKGROUND = 4

    /** 首个应用 uid（Process.FIRST_APPLICATION_UID）：系统 uid 不开放策略写入。 */
    const val FIRST_APPLICATION_UID = 10_000

    private val UID_POLICIES = setOf(UID_POLICY_NONE, UID_POLICY_REJECT_BACKGROUND, UID_POLICY_ALLOW_BACKGROUND)

    fun isAppUid(uid: Int): Boolean = uid >= FIRST_APPLICATION_UID

    fun setUidPolicy(uid: Int, policy: Int): String {
        require(isAppUid(uid)) { "仅应用 uid 可设策略（须 ≥ $FIRST_APPLICATION_UID）：$uid" }
        require(policy in UID_POLICIES) { "非法 uid-policy 取值（只认 0 / 1 / 4）：$policy" }
        return "cmd netpolicy set uid-policy $uid $policy"
    }

    /**
     * 单应用后台策略。旧态先读回（读不到不盲写），回滚逐值还原 —— 旧态是
     * 4（显式允许）时同样写回 4：0/1 通道还原不回「显式允许」，写错值比
     * 不写更糟。
     */
    suspend fun uidPolicy(
        runner: ActionRunner,
        gateway: ShellGateway,
        uid: Int,
        policy: Int,
    ): EffectState<Int> {
        require(isAppUid(uid)) { "仅应用 uid 可设策略（须 ≥ $FIRST_APPLICATION_UID）：$uid" }
        require(policy in UID_POLICIES) { "非法 uid-policy 取值（只认 0 / 1 / 4）：$policy" }
        var previous: Int? = null
        val action = VerifiedAction(
            id = "net.uid-policy",
            scope = UID_POLICY_SCOPE,
            apply = {
                val current = execOrThrow(gateway, NetDiagCommands.getUidPolicy(uid))
                previous = NetDiagCommands.parseUidPolicy(current)
                    ?: throw CommandFailedException("读不到该应用当前策略，已取消（不盲写）")
                if (previous != policy) {
                    execOrThrow(gateway, setUidPolicy(uid, policy))
                }
            },
            verify = {
                gateway.exec(NetDiagCommands.getUidPolicy(uid)).getOrNull()
                    ?.takeIf { it.isSuccess }
                    ?.let { NetDiagCommands.parseUidPolicy(it.stdout) }
            },
            rollback = { previous?.let { gateway.exec(setUidPolicy(uid, it)) } },
            expect = { it == policy },
        )
        return runner.run(action)
    }

    // ── 内部执行助手 ───────────────────────────────────────────────────

    /** 命令执行：非零退出 / 网关异常 → 抛 [CommandFailedException]；成功返回 stdout。 */
    private suspend fun execOrThrow(gateway: ShellGateway, command: String): String {
        val result = gateway.exec(command).getOrElse { e ->
            throw CommandFailedException("命令执行异常：${e.message ?: e.javaClass.simpleName}")
        }
        if (!result.isSuccess) {
            val output = result.stderr.ifBlank { result.stdout }.trim()
            throw CommandFailedException("命令被拒绝（exit=${result.exitCode}）：$output")
        }
        return result.stdout
    }

    /**
     * settings get 原始读回：命令成功 → stdout 去首尾空白（未设时为字面量
     * "null"，与「读命令失败」的 null 区分开）。**绝不把未设折成 null**。
     */
    private suspend fun readSettingRaw(gateway: ShellGateway, command: String): String? {
        val result = gateway.exec(command).getOrNull() ?: return null
        if (!result.isSuccess) return null
        return result.stdout.trim()
    }

    /** 回滚写回原值：原值未设（"null"）→ 删除覆写项；否则写回原值。 */
    private suspend fun restoreSetting(gateway: ShellGateway, key: String, previous: String) {
        if (previous == NetDiagCommands.SETTINGS_NULL) {
            gateway.exec("settings delete global $key")
        } else {
            // 原值来自系统回读，仍过一次安全 token 门禁再拼接（纵深防御）
            gateway.exec("settings put global $key " + ShizukuCommands.shellQuote(previous))
        }
    }
}
