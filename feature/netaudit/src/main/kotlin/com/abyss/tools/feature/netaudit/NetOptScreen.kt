package com.abyss.tools.feature.netaudit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.EffectScopeCard
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ActionError
import com.abyss.tools.core.shell.ActionPhase
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.ActionSink
import com.abyss.tools.core.shell.EffectScope
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.NetDiagCommands
import com.abyss.tools.core.shell.NetTuneActions
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.PrivilegeChannel
import com.abyss.tools.core.shell.ShizukuStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 页签（顺序即产品动线：先看状态 → 看谁在用流量 → 再调策略）。 */
internal enum class NetOptTab(val label: String) {
    DIAG("诊断"),
    AUDIT("流量审计"),
    POLICY("优化策略"),
}

/** 私有 DNS 预设：自动 / 关闭 + 两个境内 DoT 服务商 + 自定义主机名。 */
internal enum class DnsPreset(val label: String, val host: String?) {
    AUTO("自动", null),
    OFF("关闭", null),
    ALI("阿里云", "dns.alidns.com"),
    TENCENT("腾讯", "dot.pub"),
    CUSTOM("自定义", null),
    ;

    /** 预设 → 写入目标；自定义且主机名非法时返回 null（页面就地提示，不发命令）。 */
    fun target(customHost: String): NetTuneActions.PrivateDnsTarget? = when {
        this == AUTO -> NetTuneActions.PrivateDnsTarget.Opportunistic
        this == OFF -> NetTuneActions.PrivateDnsTarget.Off
        host != null -> NetTuneActions.PrivateDnsTarget.Hostname(host)
        else -> NetTuneActions.normalizeHostname(customHost)?.let { NetTuneActions.PrivateDnsTarget.Hostname(it) }
    }
}

/** 待确认的一次策略变更：差异预览（当前 → 改为）+ 生效范围 + 执行体。 */
internal class PendingChange(
    val key: String,
    val title: String,
    val current: String,
    val target: String,
    val note: String?,
    val scope: EffectScope,
    val run: suspend (ActionRunner) -> EffectState<*>,
)

/** 动作结果登记键（同一键后写覆盖先写 —— 每张策略卡只展示最近一次结果）。 */
internal object NetActionKey {
    const val PRIVATE_DNS = "private-dns"
    const val DATA_SAVER = "data-saver"
    const val WIFI_SCAN = "wifi-scan"
    const val UID_POLICY = "uid-policy"
}

/**
 * 网络优化页的全部状态（手动 DI：无 ViewModel，页面 remember 持有；
 * 页签内子页只读写本类，切换页签不丢快照与最近一次动作结果）。
 */
internal class NetOptState {
    /** 流量审计（原独立页面的全部状态，逐项保留）。 */
    val audit = NetAuditState()

    /** Shizuku 诊断快照（只读探针聚合）。 */
    var health by mutableStateOf<UiState<NetDiagCommands.NetHealthSnapshot>>(UiState.Loading)
    var healthRequested by mutableStateOf(false)
    var healthRefreshing by mutableStateOf(false)
    var healthCollectedAt by mutableStateOf<Long?>(null)

    /** 零权限本机链路读数（ConnectivityManager / TrafficStats）。 */
    var local by mutableStateOf<UiState<LocalNetSnapshot>>(UiState.Loading)

    /** 策略写入面：进行中标志 / 各卡最近一次结果 / 待确认变更 / 应用策略缓存。 */
    var busy by mutableStateOf(false)
    var results by mutableStateOf<Map<String, EffectState<*>>>(emptyMap())
    var pending by mutableStateOf<PendingChange?>(null)
    var policyTarget by mutableStateOf<Int?>(null)
    var uidPolicies by mutableStateOf<Map<Int, Int?>>(emptyMap())

    /** 应用策略读取在途标志（区分「读取中」与「读取失败」）。 */
    var policyLoading by mutableStateOf(false)

    /** 私有 DNS 编辑态。 */
    var dnsPreset by mutableStateOf(DnsPreset.AUTO)
    var dnsInput by mutableStateOf("")

    /** 懒加载：首次进入对应页签才发 dump（不白白占用共享 Shizuku 通道）。 */
    suspend fun ensureAudit(gateway: ShellGateway) {
        if (audit.requested) return
        audit.requested = true
        audit.refresh(gateway)
    }

    suspend fun ensureHealth(gateway: ShellGateway) {
        if (healthRequested) return
        healthRequested = true
        refreshHealth(gateway)
    }

    /** 诊断采集：全部探针失败落 Error（可重试），部分缺项如实计入快照。 */
    suspend fun refreshHealth(gateway: ShellGateway) {
        if (healthRefreshing) return
        healthRefreshing = true
        try {
            health = try {
                UiState.Data(NetDiagCommands.collect(gateway))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                UiState.Error(t.message ?: "读取失败")
            }
            healthCollectedAt = System.currentTimeMillis()
        } finally {
            healthRefreshing = false
        }
    }

    /** 零权限本机读数（IO 线程；读不到的字段在快照内保持 null）。 */
    suspend fun refreshLocal(context: android.content.Context) {
        local = withContext(Dispatchers.IO) {
            try {
                UiState.Data(LocalNetReader.read(context))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                UiState.Error(t.message ?: "读取失败")
            }
        }
    }

    /** 当前诊断快照（Data 态才有值）。 */
    val snapshot: NetDiagCommands.NetHealthSnapshot?
        get() = (health as? UiState.Data)?.value
}

/** 断言事件 → 既有诊断中心（Kind.EFFECT_VERIFY；级别按阶段与成败映射）。 */
private val netDiagnosticsSink = ActionSink { event ->
    val level = when {
        event.ok -> DiagnosticsLog.Level.INFO
        event.phase == ActionPhase.ROLLBACK -> DiagnosticsLog.Level.ERROR
        else -> DiagnosticsLog.Level.WARN
    }
    DiagnosticsLog.record(
        DiagnosticsLog.Kind.EFFECT_VERIFY,
        subject = event.actionId,
        message = "[${event.phase}] ${event.detail}",
        level = level,
    )
}

/**
 * 策略写入编排（手动 DI 的小控制器）：确认下发 → 裁决登记 → 刷新读数。
 * 每条写入都经 [ActionRunner]（apply → verify 读回 → 不一致自动回滚）。
 */
internal class NetPolicyController(
    private val state: NetOptState,
    private val gateway: ShellGateway,
    private val runner: ActionRunner,
    private val scope: CoroutineScope,
) {
    /** 用户确认差异预览后下发；同一时刻只允许一条在途写入。 */
    fun confirm(change: PendingChange) {
        state.pending = null
        if (state.busy) return
        state.busy = true
        scope.launch {
            try {
                // NonCancellable：apply → verify → rollback 必须作为一个整体跑完。
                // 用户在下发与读回之间离开页面时，若在此处被取消，写下去的设置
                // 就失去了「读回不一致自动回滚」的保护 —— 半生效状态比慢一拍更糟。
                val result = withContext(NonCancellable) {
                    try {
                        change.run(runner)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (t: Throwable) {
                        // 输入门禁 / 未预期异常：如实落 Blocked，绝不静默吞成成功
                        EffectState.Blocked(
                            ActionError(code = "E_APPLY", humanMessage = "动作未能执行：${t.message}", technicalDetail = t.toString()),
                            change.scope,
                        )
                    }
                }
                state.results = state.results + (change.key to result)
                if (result is EffectState.Applied) {
                    // 生效后刷新读数：卡片上的「当前值」与系统真实值对齐
                    state.refreshHealth(gateway)
                }
            } finally {
                state.busy = false
            }
        }
    }

    /** 读取单个应用的 uid-policy（读不到 → null，页面如实展示「读取失败」）。 */
    fun readUidPolicy(uid: Int) {
        state.policyLoading = true
        scope.launch {
            try {
                val policy = withContext(Dispatchers.IO) {
                    val body = gateway.exec(NetDiagCommands.getUidPolicy(uid)).getOrNull()
                    if (body != null && body.isSuccess) NetDiagCommands.parseUidPolicy(body.stdout) else null
                }
                state.uidPolicies = state.uidPolicies + (uid to policy)
            } finally {
                state.policyLoading = false
            }
        }
    }

    /**
     * 私有 DNS 指定主机：先做 853 端口可达性预检（本应用 socket 探测，
     * 零新权限）。不可达时不弹确认、不写设置 —— 直接落 Blocked 并说明
     * 后果（严格模式下解析会整体失败，表现为无法上网）。
     */
    fun requestPrivateDns(target: NetTuneActions.PrivateDnsTarget, current: String) {
        val host = (target as? NetTuneActions.PrivateDnsTarget.Hostname)?.host
        if (host == null) {
            state.pending = privateDnsChange(target, current)
            return
        }
        if (state.busy) return
        state.busy = true
        scope.launch {
            val reachable = probeDnsOverTlsReachable(host)
            state.busy = false
            if (reachable) {
                state.pending = privateDnsChange(target, current)
            } else {
                state.results = state.results + (
                    NetActionKey.PRIVATE_DNS to EffectState.Blocked(
                        ActionError(
                            code = "E_DNS_UNREACHABLE",
                            humanMessage = "$host 的 853 端口不可达，未应用",
                            technicalDetail = "TCP connect timeout / refused（预检为本应用视角）",
                        ),
                        NetTuneActions.PRIVATE_DNS_SCOPE,
                    )
                    )
            }
        }
    }

    /** 流量节省开关：差异预览取自最近一次诊断读数（读不到时仍可下发，由读回断言裁决）。 */
    fun requestDataSaver(enable: Boolean) {
        val current = state.snapshot?.dataSaver
        state.pending = PendingChange(
            key = NetActionKey.DATA_SAVER,
            title = "切换流量节省",
            current = when (current) {
                null -> "未读到"
                true -> "已开启"
                false -> "已关闭"
            },
            target = if (enable) "已开启" else "已关闭",
            note = if (enable) "开启后，未加白名单的应用在移动数据下不再后台联网" else null,
            scope = NetTuneActions.DATA_SAVER_SCOPE,
            run = { runner -> NetTuneActions.dataSaver(runner, gateway, enable) },
        )
    }

    /** Wi‑Fi 扫描节流开关（权衡项）：差异预览 + 确认后下发。 */
    fun requestWifiScan(allow: Boolean) {
        val current = state.snapshot?.wifiScanAlwaysAllowed
        state.pending = PendingChange(
            key = NetActionKey.WIFI_SCAN,
            title = "切换 Wi‑Fi 扫描节流",
            current = when (current) {
                null -> "未设置"
                true -> "未节流"
                false -> "节流"
            },
            target = if (allow) "未节流（扫描更勤）" else "节流",
            note = null,
            scope = NetTuneActions.WIFI_SCAN_SCOPE,
            run = { runner -> NetTuneActions.wifiScanAlwaysAllowed(runner, gateway, allow) },
        )
    }

    private fun privateDnsChange(target: NetTuneActions.PrivateDnsTarget, current: String): PendingChange {
        val targetText = when (target) {
            NetTuneActions.PrivateDnsTarget.Off -> "关闭"
            NetTuneActions.PrivateDnsTarget.Opportunistic -> "自动"
            is NetTuneActions.PrivateDnsTarget.Hostname -> "指定主机 ${target.host}"
        }
        return PendingChange(
            key = NetActionKey.PRIVATE_DNS,
            title = "修改私有 DNS",
            current = current,
            target = targetText,
            note = null,
            scope = NetTuneActions.PRIVATE_DNS_SCOPE,
            run = { actionRunner -> NetTuneActions.privateDns(actionRunner, gateway, target) },
        )
    }
}

/**
 * DoT 端口可达性预检：只建 TCP 连接不发数据。失败一律视为不可达
 * （原因不可区分时宁可拒绝 —— 严格模式解析失败的后果比多一步确认重）。
 */
internal suspend fun probeDnsOverTlsReachable(host: String): Boolean = withContext(Dispatchers.IO) {
    try {
        java.net.Socket().use { socket ->
            socket.connect(java.net.InetSocketAddress(host, DNS_OVER_TLS_PORT), PROBE_TIMEOUT_MS)
            true
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (t: Throwable) {
        false
    }
}

private const val DNS_OVER_TLS_PORT = 853
private const val PROBE_TIMEOUT_MS = 3_000

/**
 * 网络优化页（N-NET-002）：原「流量审计」合并升级为三页签 ——
 * 诊断（本机链路 + Shizuku 只读诊断 + 提示）/ 流量审计（原功能逐项保留）/
 * 优化策略（私有 DNS / 流量节省 / 扫描节流 / 应用后台策略）。
 *
 * 诚实边界（规格《网速优化完整方案》§0）：本页不做任何速率承诺 —— shell
 * 身份碰不到射频 / 基带 / 内核队列；策略写入改变的是解析、后台访问与
 * 扫描频次，收益归属文案按各自动作如实表述。
 *
 * 数据纪律：远端读数一律 UiState 三态；写操作一律「差异预览 → 二次确认 →
 * 读回断言 → 不一致自动回滚」（SHL-009）。
 */
@OptIn(ExperimentalMaterial3Api::class) // SingleChoiceSegmentedButtonRow / AlertDialog：按需 OptIn
@Composable
fun NetOptScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { NetOptState() }
    val runner = remember { ActionRunner(sink = netDiagnosticsSink) }
    val controller = remember { NetPolicyController(state, gateway, runner, scope) }
    var tabIndex by rememberSaveable { mutableIntStateOf(NetOptTab.DIAG.ordinal) }
    val tab = NetOptTab.entries[tabIndex]

    // 零权限本机读数：进入页面即读（不依赖 Shizuku）
    LaunchedEffect(Unit) { state.refreshLocal(context) }
    // 各页签懒加载：首次进入才发对应探针
    LaunchedEffect(tab) {
        when (tab) {
            NetOptTab.DIAG -> state.ensureHealth(gateway)
            NetOptTab.AUDIT -> state.ensureAudit(gateway)
            NetOptTab.POLICY -> state.ensureHealth(gateway)
        }
    }

    fun refreshAll() {
        scope.launch {
            when (tab) {
                NetOptTab.DIAG -> {
                    state.refreshLocal(context)
                    state.refreshHealth(gateway)
                }

                NetOptTab.AUDIT -> state.audit.refresh(gateway)

                NetOptTab.POLICY -> state.refreshHealth(gateway)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        NetOptHeader(title = "网络优化", onBack = onBack)

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            NetOptTab.entries.forEachIndexed { index, candidate ->
                HudSegmentedButton(
                    selected = tabIndex == index,
                    onClick = { tabIndex = index },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = NetOptTab.entries.size),
                ) {
                    Text(candidate.label)
                }
            }
        }

        when (tab) {
            NetOptTab.DIAG -> NetDiagTab(
                state = state,
                shizukuStatus = shizukuStatus,
                onRefresh = { refreshAll() },
            )

            NetOptTab.AUDIT -> NetAuditTab(
                audit = state.audit,
                shizukuStatus = shizukuStatus,
                uidPolicies = state.uidPolicies,
                onRefresh = { refreshAll() },
                onAppClick = { uid ->
                    state.policyTarget = uid
                    controller.readUidPolicy(uid)
                },
            )

            NetOptTab.POLICY -> NetPolicyTab(
                state = state,
                shizukuStatus = shizukuStatus,
                controller = controller,
                onRefresh = { refreshAll() },
            )
        }
    }

    state.pending?.let { change ->
        NetConfirmDialog(
            change = change,
            onConfirm = { controller.confirm(change) },
            onDismiss = { state.pending = null },
        )
    }

    state.policyTarget?.let { uid ->
        UidPolicyDialog(
            uid = uid,
            appLabel = state.audit.uidInfos[uid]?.label ?: "uid=$uid",
            policy = state.uidPolicies[uid],
            policyLoading = state.policyLoading,
            dataSaverOn = state.snapshot?.dataSaver,
            busy = state.busy,
            onSelect = { policy ->
                state.policyTarget = null
                controller.confirm(uidPolicyChange(gateway, uid, state.audit.uidInfos[uid]?.label, policy))
            },
            onDismiss = { state.policyTarget = null },
        )
    }
}

/** 应用后台策略的待确认变更（差异预览：当前策略 → 目标策略）。 */
private fun uidPolicyChange(
    gateway: ShellGateway,
    uid: Int,
    appLabel: String?,
    policy: Int,
): PendingChange = PendingChange(
    key = NetActionKey.UID_POLICY,
    title = "修改应用后台策略",
    current = appLabel ?: "uid=$uid",
    target = uidPolicyText(policy),
    note = null,
    scope = NetTuneActions.UID_POLICY_SCOPE,
    run = { runner -> NetTuneActions.uidPolicy(runner, gateway, uid, policy) },
)

/** uid-policy 人话（0 默认 / 1 拒绝后台 / 4 允许后台 = 流量节省白名单）。 */
internal fun uidPolicyText(policy: Int?): String = when (policy) {
    null -> "读取失败"
    NetTuneActions.UID_POLICY_NONE -> "默认"
    NetTuneActions.UID_POLICY_REJECT_BACKGROUND -> "拒绝后台流量"
    NetTuneActions.UID_POLICY_ALLOW_BACKGROUND -> "允许后台流量"
    else -> "未知策略 $policy"
}

// ── 页头（navhub DetailHeader 的模块内拷贝 —— 那边 internal 跨模块不可见，
//    appmgr 同款处理）─────────────────────────────────────────────────────

@Composable
private fun NetOptHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（关闭态左舷逐字保留）。
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

// ── 共享小件 ──────────────────────────────────────────────────────────

/**
 * Shizuku 门禁（inline WARN chip + 人话指引）：本页签名不含授权回调 ——
 * 授权动作统一收敛在仪表盘 / 系统控制中心，这里只做诚实指引；已授权则
 * 什么都不渲染（不打扰）。
 */
@Composable
internal fun ShizukuInlineWarn(shizukuStatus: ShizukuStatus) {
    val running = shizukuStatus as? ShizukuStatus.Running
    if (running?.authorized == true) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        StatusChip(
            text = PrivilegeChannel.gateTitle(shizukuStatus),
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(6.dp))
        // keep-text: 授权引导（未授权态的指路一句话）
        Text(
            text = PrivilegeChannel.gateHint(shizukuStatus),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 差异预览 + 二次确认对话框（每条策略写入的必经环节）。 */
@Composable
private fun NetConfirmDialog(
    change: PendingChange,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = change.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "当前：${change.current}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "改为：${change.target}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (change.note != null) {
                    Text(
                        text = change.note,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                EffectScopeCard(
                    target = change.scope.target,
                    visibleTo = change.scope.visibleTo,
                    invalidatedBy = change.scope.invalidatedBy.joinToString(" / "),
                    needsGuard = change.scope.needsGuard,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("确认修改") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * 策略卡的结果行：生效态徽章（四态四通道）+ 非成功态的人话与技术细节。
 * Applied 之外的任何状态都不得渲染成绿色「已生效」。
 */
@Composable
internal fun PolicyResultRow(result: EffectState<*>?, modifier: Modifier = Modifier) {
    if (result == null) return
    val headline = result.failureHeadline()
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(Modifier.size(8.dp))
        EffectBadge(
            tone = result.badgeTone(),
            honestLabel = result.effectScope()?.honestLabel ?: "",
            verifiedAtText = (result as? EffectState.Applied)?.let { formatClock(it.verifiedAtMs) },
        )
        if (headline != null) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = headline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            val detail = result.failureDetail()
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 生效态 → 徽章语气（Applied 之外一律不得用绿色「已生效」呈现）。 */
internal fun EffectState<*>.badgeTone(): EffectBadgeTone = when (this) {
    is EffectState.Applied -> EffectBadgeTone.APPLIED
    is EffectState.Reverted -> EffectBadgeTone.REVERTED
    is EffectState.Blocked -> EffectBadgeTone.BLOCKED
    is EffectState.ProfileOnly -> EffectBadgeTone.PROFILE_ONLY
}

/** 生效范围声明（四态各自持有；星投影下须经类型判定取出）。 */
internal fun EffectState<*>.effectScope(): EffectScope? = when (this) {
    is EffectState.Applied -> scope
    is EffectState.Reverted -> scope
    is EffectState.Blocked -> scope
    is EffectState.ProfileOnly -> scope
}

/** 非成功态的一行人话（Applied 返回 null）。 */
internal fun EffectState<*>.failureHeadline(): String? = when (this) {
    is EffectState.Reverted -> reason
    is EffectState.Blocked -> error.humanMessage
    is EffectState.ProfileOnly -> note
    is EffectState.Applied -> null
}

/** 非成功态的技术细节（诊断回执摘要）。 */
internal fun EffectState<*>.failureDetail(): String? = when (this) {
    is EffectState.Reverted -> raw
    is EffectState.Blocked -> error.technicalDetail
    is EffectState.ProfileOnly -> null
    is EffectState.Applied -> null
}

private val clockFormat = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
}

/** 断言时刻的 HH:mm:ss（徽章「读回一致 · 16:20:05」）。 */
internal fun formatClock(millis: Long): String = clockFormat.get()!!.format(Date(millis))
