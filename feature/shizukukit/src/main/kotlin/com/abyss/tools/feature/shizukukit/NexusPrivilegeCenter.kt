package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.shell.ProviderId
import com.abyss.tools.core.shell.ProviderStatus
import com.abyss.tools.core.shell.ShizuposedPhase
import com.abyss.tools.core.shell.ShizuposedStatus
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

/** 通道总览里一行的状态：标签 + 色调。 */
private data class ChannelBadge(val label: String, val tone: ChipTone)

/**
 * 通道总览卡：内置特权为主（归墟常驻服务 / Root / 无线调试 / 电脑 ADB），
 * Shizuku 作为外部提供方继续支持。每行给出当前状态与下一步动作。
 */
@Composable
internal fun NexusChannelOverviewCard(
    state: NexusConsoleState,
    onOpenWireless: () -> Unit,
    onCopyCommand: () -> Unit,
    onRootStart: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    val nexusBadge = when {
        state.execReady -> ChannelBadge("可执行命令", ChipTone.OK)
        state.binderAlive -> ChannelBadge(state.phase, ChipTone.WARN)
        else -> ChannelBadge("未激活", ChipTone.NEUTRAL)
    }
    val shizuku = state.providers.firstOrNull { it.id == ProviderId.SHIZUKU }
    val shizukuBadge = when (shizuku?.status) {
        ProviderStatus.AVAILABLE -> ChannelBadge("已授权", ChipTone.OK)
        ProviderStatus.NEED_AUTH -> ChannelBadge("待授权", ChipTone.WARN)
        ProviderStatus.DEGRADED -> ChannelBadge("当前不可用", ChipTone.WARN)
        else -> ChannelBadge("未安装", ChipTone.NEUTRAL)
    }
    KitCard {
        KitCardTitle("特权通道")
        Spacer(Modifier.size(8.dp))
        Text(
            text = "内置特权为主，Shizuku 作为外部提供方继续可用",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        OverviewRow(
            title = "归墟常驻服务",
            detail = when {
                state.execReady -> "命令在常驻服务内执行，不依赖 Shizuku"
                state.note != null -> state.note
                else -> "未激活，可用 Root、无线调试或电脑 ADB 拉起"
            },
            badge = nexusBadge,
            actionLabel = if (state.execReady) "刷新" else "Root 启动",
            onAction = onRootStart,
        )
        OverviewRow(
            title = "无线调试",
            detail = if (WirelessDebugGuide.supported(state.sdkInt)) {
                "Android 11 及以上，按向导配对后启动"
            } else {
                "需要 Android 11 及以上"
            },
            badge = if (WirelessDebugGuide.supported(state.sdkInt)) ChannelBadge("可用", ChipTone.OK) else ChannelBadge("不支持", ChipTone.NEUTRAL),
            actionLabel = "配对向导",
            onAction = onOpenWireless,
        )
        OverviewRow(
            title = "电脑 ADB",
            detail = "数据线连接电脑，执行激活命令",
            badge = ChannelBadge("未验证", ChipTone.NEUTRAL),
            actionLabel = "复制命令",
            onAction = onCopyCommand,
        )
        OverviewRow(
            title = "Shizuku",
            detail = "外部提供方，归墟未激活时作为备用通道",
            badge = shizukuBadge,
            actionLabel = "打开",
            onAction = onOpenShizuku,
        )
    }
}

@Composable
private fun OverviewRow(
    title: String,
    detail: String,
    badge: ChannelBadge,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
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
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LabeledStatusChip(text = badge.label, tone = badge.tone)
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onAction) {
            Text(text = actionLabel)
        }
    }
}

/**
 * 无线调试配对向导（M3 底部弹层）。
 *
 * 应用内直接完成配对与启动（实验性，尚未真机验证）：自动发现到的地址会填进输入框，
 * 发现不到就手动输入。电脑命令作为备用方式一并提供。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WirelessPairingSheet(
    adbCommand: String,
    discovered: List<AdbWirelessService>,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onPairWireless: suspend (host: String, port: Int, code: String) -> String,
    onStartWireless: suspend (host: String, port: Int) -> String,
) {
    val scope = rememberCoroutineScope()
    val pairingAddress = discovered.firstOrNull { it.kind == AdbWirelessService.Kind.PAIRING }?.address
    val connectAddress = discovered.firstOrNull { it.kind == AdbWirelessService.Kind.CONNECT }?.address
    var addressInput by remember(pairingAddress) { mutableStateOf(pairingAddress ?: "") }
    var connectInput by remember(connectAddress) { mutableStateOf(connectAddress ?: "") }
    var code by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pairNote by remember { mutableStateOf<String?>(null) }
    var startNote by remember { mutableStateOf<String?>(null) }
    var paired by remember { mutableStateOf(false) }

    val addressError = WirelessDebugGuide.addressError(addressInput).takeIf { addressInput.isNotEmpty() }
    val codeError = WirelessDebugGuide.codeError(code).takeIf { code.isNotEmpty() }
    val address = WirelessDebugGuide.parseAddress(addressInput)
    val codeValid = WirelessDebugGuide.validCode(code)
    val connect = WirelessDebugGuide.parseAddress(connectInput)
    val connectValid = connect != null

    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "无线调试配对向导",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            SheetStep(
                index = 1,
                text = if (pairingAddress != null) {
                    "已自动发现配对地址 $pairingAddress，在系统弹出的配对窗口里记下 6 位配对码"
                } else {
                    "打开开发者选项，进入无线调试，点按使用配对码配对设备，记下地址与 6 位配对码"
                },
            )
            AbyssOutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(text = "配对地址 IP:端口") },
                isError = addressError != null,
            )
            addressError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            AbyssOutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { ch -> ch in '0'..'9' }.take(WirelessDebugGuide.CODE_LENGTH) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(text = "配对码") },
                isError = codeError != null,
            )
            codeError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = !busy && address != null && codeValid && !paired,
                    onClick = {
                        val target = address ?: return@Button
                        busy = true
                        pairNote = null
                        scope.launch {
                            try {
                                pairNote = onPairWireless(target.first, target.second, code)
                                paired = pairNote?.startsWith("配对成功") == true
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(text = if (busy) "配对中" else if (paired) "已配对" else "在应用内配对")
                }
                pairNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider()
            SheetStep(
                index = 2,
                text = if (connectAddress != null) {
                    "已自动发现连接地址 $connectAddress，连接后会启动归墟常驻服务"
                } else {
                    "回到无线调试主页，记下主页显示的连接地址（与配对地址不同），连接后会启动归墟常驻服务"
                },
            )
            AbyssOutlinedTextField(
                value = connectInput,
                onValueChange = { connectInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(text = "连接地址 IP:端口") },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    enabled = !busy && connectValid,
                    onClick = {
                        val target = connect ?: return@Button
                        busy = true
                        startNote = null
                        scope.launch {
                            try {
                                startNote = onStartWireless(target.first, target.second)
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(text = if (busy) "连接中" else "连接并启动归墟")
                }
                startNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Text(
                text = WirelessDebugGuide.IN_APP_PAIRING_NOTE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            Text(
                text = "电脑命令（应用内配对失败时的备用方式）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            CopyableCommand(
                text = if (address != null && codeValid) WirelessDebugGuide.pairCommand(addressInput, code) else null,
                placeholder = "填好地址与配对码后生成配对命令",
                copied = copied == "pair",
                onCopy = {
                    onCopy(WirelessDebugGuide.pairCommand(addressInput, code))
                    copied = "pair"
                },
            )
            CopyableCommand(
                text = if (connectValid) WirelessDebugGuide.connectCommand(connectInput) else null,
                placeholder = "填好连接地址后生成连接命令",
                copied = copied == "connect",
                onCopy = {
                    onCopy(WirelessDebugGuide.connectCommand(connectInput))
                    copied = "connect"
                },
            )
            SheetStep(index = 3, text = "电脑上连接后执行激活命令，归墟常驻服务即以 shell 身份启动")
            CopyableCommand(
                text = adbCommand,
                placeholder = "",
                copied = copied == "start",
                onCopy = {
                    onCopy(adbCommand)
                    copied = "start"
                },
            )
            TextButton(
                modifier = Modifier.hudRightHand(),
                onClick = onDismiss,
            ) {
                Text(text = "关闭")
            }
        }
    }
}

@Composable
private fun SheetStep(index: Int, text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$index",
            style = MaterialTheme.typography.labelLarge,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun CopyableCommand(text: String?, placeholder: String, copied: Boolean, onCopy: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = text ?: placeholder,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = if (text != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
            enabled = text != null && text.isNotEmpty(),
            onClick = onCopy,
        ) {
            Text(text = if (copied) "已复制" else "复制")
        }
    }
}

/** ShizuPosed / AbyssPosed 状态卡：只展示检测到的事实，不猜「已激活」。 */
@Composable
internal fun NexusShizuposedCard(status: ShizuposedStatus?, onOpenShizuku: () -> Unit) {
    KitCard {
        KitCardTitle("ShizuPosed")
        Spacer(Modifier.size(8.dp))
        if (status == null) {
            Text(
                text = "状态暂不可读，稍后刷新重试",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@KitCard
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LabeledStatusChip(text = status.phase.name, tone = ChipTone.NEUTRAL)
            status.managerVersion?.let { version ->
                Text(
                    text = "v$version",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = status.summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp))
        if (status.processes.isNotEmpty()) {
            Text(
                text = "进程：" + status.processes.joinToString("、"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(4.dp))
        }
        Text(
            text = when (status.phase) {
                ShizuposedPhase.ABYSS_POSED_ONLINE, ShizuposedPhase.ABYSS_POSED_OFFLINE ->
                    "重构版 abyss-tool/Abyss-Posed，状态来自其状态提供者"
                else -> "归墟版以 ShizuPosed 的公开接口契约为准，本仓不引入其二进制，也不移植其隐蔽相关实现"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status.action == com.abyss.tools.core.shell.ShizuposedAction.OPEN_SHIZUKU) {
            Spacer(Modifier.size(6.dp))
            TextButton(onClick = onOpenShizuku) {
                Text(text = "打开 Shizuku")
            }
        }
    }
}
