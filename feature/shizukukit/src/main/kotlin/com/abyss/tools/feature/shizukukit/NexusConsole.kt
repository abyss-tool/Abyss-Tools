package com.abyss.tools.feature.shizukukit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.shell.BuiltinPrivilegeCommands
import com.abyss.tools.core.shell.ProviderCapability
import com.abyss.tools.core.shell.ProviderState
import com.abyss.tools.core.shell.ProviderStatus
import com.abyss.tools.core.shell.ShizuposedStatus
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight

/**
 * 归墟引擎控制台（N-NXS-001 / ADR-020）。
 *
 * 定位：`feature:shizukukit` 升格出的控制台 —— 展示第 7 Provider 运行态、
 * 七变体矩阵、激活命令与 Hook 骨架状态。**不新增第五个 tab**。
 *
 * M4（归墟功能前置到仪表盘）：本页升为独立路由页（宿主 `Screen.Nexus`），
 * 主入口在仪表盘首屏「归墟引擎」卡（NexusEngineCard），工具箱页头与设置
 * 权限分区为同构入口；返回栈仍走宿主自维护返回栈。
 *
 * 控制台 M2（N-NXS-001 §2.1 FR-UI 收编）：权限中心卡（ARC-011 档位与
 * 能力集的二级页展示）、激活矩阵（N-NXS-003 §7 六通道只做探测输入与
 * 状态展示）、归墟审计面板（SessionLog 里 toolId=nexus 的最近事件）。
 *
 * 控制台 M3（产品化收口）：激活通道可展开**只展示、不代执行**的分步引导
 * 与命令复制、每条通道如实标「未验证」、新增运行诊断卡（可复制、不含命令
 * 明文）、Hook 卡如实交代 FG-3 法务闸门与 T-08 前置条件。
 *
 * 纪律：本页只消费宿主传入的 [NexusConsoleState] 与回调，不直连 Shizuku、
 * 不直接执行命令（`verified_action_guard` V3 红线）；所有 Text 显式取色。
 */

/** 一条归墟审计事件行（时间 + 人话说明；不含命令明文）。 */
data class NexusAuditRow(
    val atMs: Long,
    val text: String,
)

data class NexusConsoleState(
    val phase: String,
    val binderAlive: Boolean,
    val uid: Int?,
    val capabilities: List<String>,
    val note: String?,
    val providers: List<ProviderState>,
    val adbCommand: String,
    val hookEnabled: Boolean = false,
    /** 权限中心卡：ARC-011 档位标签（null = 探测未就绪不展示）。 */
    val tier: String? = null,
    /** 权限中心卡：已具备能力的人话标签。 */
    val tierCapabilities: List<String> = emptyList(),
    /** 权限中心卡：到下一档还缺的能力标签。 */
    val tierMissing: List<String> = emptyList(),
    /** 审计面板：最近归墟事件（新到旧；空 = 暂无）。 */
    val audit: List<NexusAuditRow> = emptyList(),
    /** 激活矩阵：六通道展示行（含分步引导与「未验证」状态）。 */
    val activationChannels: List<NexusActivationChannel> = emptyList(),
    /** 归墟常驻服务是否就绪到可以执行命令（内置特权为主的通道判定）。 */
    val execReady: Boolean = false,
    /** 系统 SDK 版本（决定无线调试配对向导是否可用）。 */
    val sdkInt: Int = 0,
    /** ShizuPosed 检测结果（null = 暂不可读）。 */
    val shizuposed: ShizuposedStatus? = null,
    /** P3 设备环境分区（N-DPR-001 FR-008）：设备读数（null = 未探测）。 */
    val deviceEnvironment: com.abyss.tools.core.device.model.DeviceProfile? = null,
    /** P3 设备分区：特权通道降级人话（null = 通道可用）。 */
    val deviceChannelNote: String? = null,
    /** P10：本机设备档案（型号档案 + 观测）；null = 档案仓库未装配或本机尚不可归档。 */
    val deviceArchive: com.abyss.tools.core.device.archive.DeviceArchiveRecord? = null,
    val deviceArchiveStatus: com.abyss.tools.core.device.archive.StoreStatus = com.abyss.tools.core.device.archive.StoreStatus.OK,
    val deviceArchiveNote: String? = null,
    /** 当前读数是否足以归档（false 时档案分区解释「为何没有档案」而不是「探测后自动登记」）。 */
    val deviceArchiveArchivable: Boolean = false,
    /** P3 兼容性分区（N-DCP-001 §3.6 强制句②）：组合层 verdict（组合层唯一消费形态；空 = 未探测）。 */
    val compatibility: List<com.abyss.tools.core.device.compat.CompatVerdict> = emptyList(),
    /** P4 权限后端分区（N-RTB-001 FR-016/017）：双轨展示 + 执行闭环入口（null = 未装配）。 */
    val backendPanel: BackendPanelState? = null,
    /** P5 档案来源层快照（FR-006 明示数据源与时间；null = 链未装配）。 */
    val archiveSource: ArchiveSourceUi? = null,
    /** ADR-025 内置特权授权向导（null = 权限中心未装配）。 */
    val builtinAuthorization: BuiltinAuthorizationUi? = null,
)

@Composable
fun NexusConsoleScreen(
    state: NexusConsoleState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    /** Root 启动；返回人话结果（环境缺失 / 启动失败 / 已提交），页面就地展示，不丢弃。 */
    onStartRoot: () -> String,
    onOpenShizuku: () -> Unit,
    /** 特权通道（Shizuku / 归墟 / ADB）是否可用：可用时「内置特权」才能就地授予。 */
    shellChannelReady: Boolean = false,
    /** 内置特权：授予一项并返回一句人话结论（真实命令输出在执行输出小窗里）。 */
    onGrantPrivilege: suspend (BuiltinPrivilegeCommands.Privilege) -> String = { "" },
    /** 应用内无线调试配对：地址、端口、配对码 → 一句人话结论。 */
    onPairWireless: suspend (host: String, port: Int, code: String) -> String = { _, _, _ -> "" },
    /** 应用内经无线调试连接并启动归墟：地址、端口 → 一句人话结论。 */
    onStartWireless: suspend (host: String, port: Int) -> String = { _, _ -> "" },
    onReprobeDevice: () -> Unit = {},
    onRunIdentityProbe: () -> Unit = {},
    onAnswerConfirmation: (Boolean) -> Unit = {},
    /** ADR-025 内置特权授权：按路线激活归墟常驻服务并断言身份（结论经 state.hint 回显）。 */
    onAuthorizeBuiltin: suspend (kindKey: String, host: String?, port: Int?) -> Unit = { _, _, _ -> },
    onVerifyBuiltin: () -> Unit = {},
    onRevokeBuiltin: () -> Unit = {},
    /** ADR-025 无线调试通道：配对（可选）→ 连接 → id 读回断言。 */
    onAuthorizeWirelessChannel: suspend (host: String, connectPort: Int, pairingPort: Int?, pairingCode: String?) -> Unit = { _, _, _, _ -> },
    onDisconnectWirelessChannel: () -> Unit = {},
    /** M7 C5-D：撤销配对（断开 + 删除配对密钥；重新连接须重新配对）。 */
    onRevokeWirelessPairingChannel: () -> Unit = {},
    /** P11-E：钉选管理的用户显式动作（透传到权限后端分区；宿主映射到控制器）。 */
    onPinAction: (PinAction) -> Unit = {},
) {
    val context = LocalContext.current
    var selectedChannel by remember { mutableStateOf<NexusActivationChannel?>(null) }
    var startNote by remember { mutableStateOf<String?>(null) }
    var showWireless by remember { mutableStateOf(false) }
    // 配对向导打开期间才发现无线调试服务（离开向导即停止）
    val wirelessServices by rememberAdbWirelessServices(active = showWireless)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        KitHeader(
            onBack = onBack,
            title = "归墟引擎",
            subtitle = "全 App 唯一取权入口 · 第 7 Provider",
        )

        NexusChannelOverviewCard(
            state = state,
            onOpenWireless = { showWireless = true },
            onCopyCommand = { copyToClipboard(context, state.adbCommand) },
            onRootStart = { startNote = onStartRoot() },
            onOpenShizuku = onOpenShizuku,
        )

        // ADR-025：内置特权授权向导（选择启动方式 → 激活 → 身份断言 → 已授权；可停用并撤销）
        state.builtinAuthorization?.let { authorization ->
            NexusBuiltinAuthorizationCard(
                ui = authorization,
                onAuthorize = onAuthorizeBuiltin,
                onVerify = onVerifyBuiltin,
                onRevoke = onRevokeBuiltin,
                onAuthorizeWireless = onAuthorizeWirelessChannel,
                onDisconnectWireless = onDisconnectWirelessChannel,
                onRevokeWirelessPairing = onRevokeWirelessPairingChannel,
                onOpenPairing = { showWireless = true },
                onCopy = { copyToClipboard(context, it) },
            )
        }

        NexusStatusCard(state)

        NexusTierCard(state, onOpenShizuku = onOpenShizuku)

        // P3：设备环境检测 + 兼容性结果（N-RTB-001 FR-016 权限中心分区；
        // 组合层 verdict 唯一消费形态——§3.6 强制句②）
        DeviceEnvironmentCard(
            profile = state.deviceEnvironment,
            channelNote = state.deviceChannelNote,
            onReprobe = onReprobeDevice,
        )

        // P10：本机设备档案分区（型号档案 + 观测；只读展示，不参与任何放行）
        DeviceArchiveCard(
            record = state.deviceArchive,
            status = state.deviceArchiveStatus,
            note = state.deviceArchiveNote,
            archivable = state.deviceArchiveArchivable,
        )

        CompatCard(verdicts = state.compatibility, archiveSource = state.archiveSource)

        // P4：权限后端分区（FR-016/017——双轨展示 + 身份验证执行闭环入口）
        state.backendPanel?.let { panel ->
            BackendPanel(
                state = panel,
                onRunIdentityProbe = onRunIdentityProbe,
                onAnswerConfirmation = onAnswerConfirmation,
                onPinAction = onPinAction,
            )
        }

        NexusProviderCard(state)

        NexusActivationCard(
            state = state,
            onCopy = { copyToClipboard(context, state.adbCommand) },
            onOpenGuide = { selectedChannel = it },
        )

        NexusBuiltinPrivilegeCard(channelReady = shellChannelReady, onGrant = onGrantPrivilege)

        NexusShizuposedCard(status = state.shizuposed, onOpenShizuku = onOpenShizuku)

        NexusDiagnosticsCard(state)

        NexusAuditCard(state)

        NexusActionRow(
            onRefresh = onRefresh,
            onStartRoot = { startNote = onStartRoot() },
            startNote = startNote,
            onOpenShizuku = onOpenShizuku,
        )

        NexusHookCard()
    }

    selectedChannel?.let { channel ->
        NexusChannelGuideDialog(
            channel = channel,
            onCopy = { copyToClipboard(context, it) },
            onDismiss = { selectedChannel = null },
        )
    }

    if (showWireless) {
        WirelessPairingSheet(
            adbCommand = state.adbCommand,
            discovered = wirelessServices,
            onDismiss = { showWireless = false },
            onCopy = { copyToClipboard(context, it) },
            onPairWireless = onPairWireless,
            onStartWireless = onStartWireless,
        )
    }
}

@Composable
private fun NexusStatusCard(state: NexusConsoleState) {
    KitCard {
        KitCardTitle("归墟引擎")
        Spacer(Modifier.size(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LabeledStatusChip(
                text = state.phase,
                tone = if (state.binderAlive) ChipTone.OK else ChipTone.WARN,
            )
            Text(
                text = "uid ${state.uid ?: "未知"}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = if (state.capabilities.isEmpty()) {
                "能力面：无"
            } else {
                "能力面：${state.capabilities.joinToString(" / ")}"
            },
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
        state.note?.let { note ->
            Spacer(Modifier.size(6.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 权限中心卡（N-NXS-001 §2.1「权限中心收编为二级页」的落点）。 */
@Composable
private fun NexusTierCard(state: NexusConsoleState, onOpenShizuku: () -> Unit) {
    val tier = state.tier ?: return
    KitCard {
        KitCardTitle("权限中心")
        Spacer(Modifier.size(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LabeledStatusChip(
                text = tier,
                tone = if (state.tierMissing.isEmpty()) ChipTone.OK else ChipTone.INFO,
            )
            Text(
                text = "放行 = 能力超集判定",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.tierCapabilities.isNotEmpty()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = "已具备：" + state.tierCapabilities.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (state.tierMissing.isNotEmpty()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = "到下一档还缺：" + state.tierMissing.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            OutlinedButton(onClick = onOpenShizuku, modifier = Modifier.hudRightHand()) { // §23 按键右手位：无容器宿主键
                Text(
                    text = "去授权",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            Spacer(Modifier.size(6.dp))
            Text(
                text = "已达最高档",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NexusProviderCard(state: NexusConsoleState) {
    KitCard {
        KitCardTitle("Provider 探测")
        Spacer(Modifier.size(8.dp))
        if (state.providers.isEmpty()) {
            Text(
                text = "未探测",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.providers.forEach { provider ->
            ProviderRow(provider)
            Spacer(Modifier.size(6.dp))
        }
        Text(
            text = "共 ${state.providers.size} 个变体 · 排序只影响先问谁",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProviderRow(provider: ProviderState) {
    val description = buildString {
        append(provider.id.displayName)
        append("，")
        append(provider.status.label)
        if (provider.caps.isNotEmpty()) {
            append("，")
            append(provider.caps.joinToString("、") { capLabel(it) })
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = provider.id.displayName,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        LabeledStatusChip(text = provider.status.label, tone = statusTone(provider.status))
        Text(
            text = provider.caps.joinToString(" / ") { capLabel(it) },
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 激活矩阵卡（N-NXS-003 §7）：六通道只做展示，点行展开分步引导；未实测
 * 通道一律标「未验证」，绝不暗示可用。
 */
@Composable
private fun NexusActivationCard(
    state: NexusConsoleState,
    onCopy: (String) -> Unit,
    onOpenGuide: (NexusActivationChannel) -> Unit,
) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    KitCard {
        KitCardTitle("激活")
        Spacer(Modifier.size(8.dp))
        state.activationChannels.forEach { channel ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = "查看${channel.channel}激活步骤") { onOpenGuide(channel) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = channel.channel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LabeledStatusChip(text = channel.statusLabel, tone = ChipTone.NEUTRAL)
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = channel.displayDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "步骤",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        if (state.binderAlive) {
            Text(
                text = state.note ?: "abyss_nexus Binder 在线",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            Text(
                text = state.adbCommand,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(8.dp))
            OutlinedButton(
                modifier = Modifier.hudRightHand(), // §23 按键右手位：无容器宿主键
                onClick = {
                    onCopy(state.adbCommand)
                    copied = true
                },
            ) {
                Text(
                    text = NexusConsoleLogic.commandCopyLabel(copied),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 通道分步引导（只展示、不代执行；结果以 Binder 探测为准）。 */
@Composable
private fun NexusChannelGuideDialog(
    channel: NexusActivationChannel,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var copiedIndex by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(copiedIndex) {
        if (copiedIndex != null) {
            delay(1600)
            copiedIndex = null
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "${channel.channel} · ${channel.identity}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column {
                channel.steps.forEachIndexed { index, step ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 40.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = step.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        step.command?.let { command ->
                            TextButton(
                                onClick = {
                                    onCopy(command)
                                    copiedIndex = index
                                },
                            ) {
                                Text(
                                    text = if (copiedIndex == index) "已复制" else "复制",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "只展示 · 不代执行",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "结果以 Binder 探测为准",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "关闭",
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
    )
}

/** 运行诊断卡：把相位 / Binder / uid / 能力 / Provider / 审计压成可复制的 KV。 */
@Composable
private fun NexusDiagnosticsCard(state: NexusConsoleState) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }
    KitCard {
        KitCardTitle("运行诊断")
        Spacer(Modifier.size(8.dp))
        DiagnosticRow(label = "Binder", value = if (state.binderAlive) "在线" else "离线")
        DiagnosticRow(label = "uid", value = state.uid?.toString() ?: "未知")
        DiagnosticRow(
            label = "能力",
            value = state.capabilities.joinToString(" / ").ifEmpty { "无" },
        )
        DiagnosticRow(
            label = "Provider",
            value = "${state.providers.count { it.status == ProviderStatus.AVAILABLE }}/${state.providers.size} 可用",
        )
        DiagnosticRow(label = "审计", value = "${state.audit.size} 条")
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = {
                copyToClipboard(context, NexusConsoleLogic.diagnosticsText(state))
                copied = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = NexusConsoleLogic.diagnosticsCopyLabel(copied),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.size(4.dp))
        Text(
            text = "诊断不含命令明文",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.28f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.72f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 审计面板：SessionLog 里 toolId=nexus 的最近事件（新到旧）。 */
@Composable
private fun NexusAuditCard(state: NexusConsoleState) {
    KitCard {
        KitCardTitle("审计事件")
        Spacer(Modifier.size(8.dp))
        if (state.audit.isEmpty()) {
            Text(
                text = "暂无归墟审计事件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            state.audit.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatAuditTime(row.atMs),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = row.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.size(4.dp))
            }
            Text(
                text = "只记结果与原因 · 不记命令明文",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NexusActionRow(
    onRefresh: () -> Unit,
    onStartRoot: () -> Unit,
    startNote: String?,
    onOpenShizuku: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onRefresh, modifier = Modifier.weight(1f)) {
                Text(
                    text = "重新探测",
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Button(onClick = onStartRoot, modifier = Modifier.weight(1f)) {
                Text(
                    text = "Root 启动",
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }
        // Root 启动的结果就地回显：此前这份人话结果被界面直接丢掉，点了按钮没有任何反馈
        startNote?.let { note ->
            Spacer(Modifier.size(8.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = onOpenShizuku, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "打开 Shizuku",
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Hook 卡：如实交代「骨架未启用」与法务闸门，不虚报能力。 */
@Composable
private fun NexusHookCard() {
    KitCard {
        KitCardTitle("沙箱 Hook")
        Spacer(Modifier.size(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LabeledStatusChip(text = "未启用", tone = ChipTone.NEUTRAL)
            Text(
                text = "调度骨架 · 仅策略层",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = "作用域：隔离空间 spawn-only",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "FG-3 未清：后端未接入",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "启用前置：许可核对 + T-08 验收",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 内置特权：能经 shell 通道就地授予的系统权限。每一项都是「读取、写入、读回」，
 * 结论就地回显；用户随时可以到系统设置里再关掉。
 */
@Composable
private fun NexusBuiltinPrivilegeCard(
    channelReady: Boolean,
    onGrant: suspend (BuiltinPrivilegeCommands.Privilege) -> String,
) {
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<Map<BuiltinPrivilegeCommands.Privilege, String>>(emptyMap()) }
    var busy by remember { mutableStateOf<BuiltinPrivilegeCommands.Privilege?>(null) }
    KitCard {
        KitCardTitle("内置特权")
        Spacer(Modifier.size(8.dp))
        Text(
            text = if (channelReady) "特权通道已连接，下面的权限可以直接授予" else "连接 Shizuku 或归墟通道后，下面的权限可以直接授予",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BuiltinPrivilegeCommands.Privilege.entries.forEach { privilege ->
            Spacer(Modifier.size(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = privilege.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = privilege.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    enabled = channelReady && busy == null,
                    onClick = {
                        if (busy != null) return@OutlinedButton
                        busy = privilege
                        scope.launch {
                            val note = try {
                                onGrant(privilege)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                "${privilege.label}没有授予成功：${failure.message ?: failure.javaClass.simpleName}"
                            }
                            notes = notes + (privilege to note)
                            busy = null
                        }
                    },
                ) {
                    Text(text = if (busy == privilege) "授予中…" else "授予")
                }
            }
            notes[privilege]?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun statusTone(status: ProviderStatus): ChipTone = when (status) {
    ProviderStatus.AVAILABLE -> ChipTone.OK
    ProviderStatus.NEED_AUTH -> ChipTone.WARN
    ProviderStatus.DEGRADED -> ChipTone.ERROR
    ProviderStatus.NOT_INSTALLED -> ChipTone.NEUTRAL
}

private fun capLabel(cap: ProviderCapability): String = when (cap) {
    ProviderCapability.REMOTE_BINDER -> "binder"
    ProviderCapability.USER_SERVICE -> "user"
    ProviderCapability.NEW_PROCESS -> "proc"
    ProviderCapability.FOLLOW_STARTUP -> "follow"
    ProviderCapability.PERSISTENT_CONFIG -> "persist"
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("abyss-nexus-adb", text))
}

/** 审计行时间：MM-dd HH:mm（控制台内足够，不引入新的格式化依赖）。 */
private fun formatAuditTime(atMs: Long): String {
    if (atMs <= 0) return "--"
    val cal = java.util.Calendar.getInstance()
    cal.timeInMillis = atMs
    fun two(v: Int) = v.toString().padStart(2, '0')
    return "${two(cal.get(java.util.Calendar.MONTH) + 1)}-${two(cal.get(java.util.Calendar.DAY_OF_MONTH))} " +
        "${two(cal.get(java.util.Calendar.HOUR_OF_DAY))}:${two(cal.get(java.util.Calendar.MINUTE))}"
}
