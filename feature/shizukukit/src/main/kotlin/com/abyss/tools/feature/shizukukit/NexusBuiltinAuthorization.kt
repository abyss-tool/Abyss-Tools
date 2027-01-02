package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 内置特权授权向导的展示模型（ADR-025）。
 *
 * 全部字段是权限中心控制器结论的值类型镜像（feature 零后端类型）；路线用字符串键
 * （ROOT_SU / WIRELESS_ADB / COMPUTER_ADB）由宿主映射回后端枚举。
 */
data class BuiltinAuthorizationUi(
    /** 权限引擎相位名（AUTHORIZED / AUTHORIZING / VERIFYING / 失败态…）。 */
    val phase: String,
    val lastReason: String?,
    /** 读回断言等级（null = 未断言）。 */
    val asserted: String?,
    /** daemon 激活就绪（可执行命令）。 */
    val ready: Boolean,
    val busy: Boolean,
    val routes: List<BuiltinRouteUi>,
    val wireless: WirelessChannelUi,
    /** 最近一次授权动作的人话结论。 */
    val hint: String?,
)

/** 一条激活路线（展示用）。 */
data class BuiltinRouteUi(
    val kindKey: String,
    val label: String,
    val detail: String,
    /** Root 路线的 su 路径（仅展示）。 */
    val suPath: String? = null,
    /** 电脑 ADB 路线要执行的命令（仅展示 / 复制）。 */
    val command: String? = null,
)

/** 无线调试通道事实。 */
data class WirelessChannelUi(
    val pairedKeyPresent: Boolean = false,
    val connected: Boolean = false,
    val endpoint: String? = null,
    val asserted: String? = null,
    val busy: Boolean = false,
    /** DL-029：迁移期「须重新配对」提示（直译控制器，零推断）。 */
    val migrationNote: String? = null,
)

/** 权限引擎相位 → 人话（未知相位如实「检查中」）。 */
internal fun builtinPhaseLabel(phase: String): String = when (phase) {
    "AUTHORIZED" -> "已授权"
    "VERIFYING" -> "身份断言中"
    "AUTHORIZING" -> "激活中"
    "AUTHORIZATION_PENDING" -> "待授权"
    "PERMISSION_DENIED" -> "已取消"
    "AUTHORIZATION_FAILED" -> "激活失败"
    "VERIFICATION_FAILED" -> "断言失败"
    "SESSION_REVOKED" -> "已停用"
    "SESSION_EXPIRED" -> "会话过期"
    "ERROR" -> "出错"
    else -> "检查中"
}

/**
 * 内置特权授权向导：选择启动方式 → 激活 → 身份断言 → 已授权；已授权时可重新断言或停用并撤销。
 * 这里只做展示与输入收集，授权动作全部经宿主回调进入权限引擎（feature 零授权动作）。
 */
@Composable
internal fun NexusBuiltinAuthorizationCard(
    ui: BuiltinAuthorizationUi,
    onAuthorize: suspend (kindKey: String, host: String?, port: Int?) -> Unit,
    onVerify: () -> Unit,
    onRevoke: () -> Unit,
    onAuthorizeWireless: suspend (host: String, connectPort: Int, pairingPort: Int?, pairingCode: String?) -> Unit,
    onDisconnectWireless: () -> Unit,
    onRevokeWirelessPairing: () -> Unit,
    onOpenPairing: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedKey by remember(ui.routes) { mutableStateOf(ui.routes.firstOrNull()?.kindKey) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }

    fun portOrNull(raw: String): Int? = raw.trim().toIntOrNull()?.takeIf { it in 1..65535 }

    KitCard {
        KitCardTitle("内置特权授权")
        Spacer(Modifier.size(4.dp))
        Text(
            text = "内置特权为主 · Shizuku 兼容",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = if (ui.ready && ui.phase != "AUTHORIZED") "已就绪 · 待断言" else builtinPhaseLabel(ui.phase)
            StatusChip(text = label, tone = if (ui.phase == "AUTHORIZED") ChipTone.OK else ChipTone.NEUTRAL)
            ui.asserted?.let {
                Text(text = "身份：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        ui.lastReason?.let {
            Spacer(Modifier.size(4.dp))
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        if (!ui.ready) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = "选择一种方式启动归墟常驻服务（启动后即可脱离 Shizuku 使用内置特权）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ui.routes.forEach { route ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(selected = selectedKey == route.kindKey, role = Role.RadioButton) { selectedKey = route.kindKey },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = selectedKey == route.kindKey, onClick = { selectedKey = route.kindKey })
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = route.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = route.suPath?.let { "${route.detail}（$it）" } ?: route.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            val selected = ui.routes.firstOrNull { it.kindKey == selectedKey }
            when (selected?.kindKey) {
                "ROOT_SU" -> {
                    Button(
                        enabled = !ui.busy,
                        onClick = {
                            scope.launch {
                                note = runAuthorization { onAuthorize("ROOT_SU", null, null) }
                            }
                        },
                    ) { Text(text = if (ui.busy) "激活中…" else "授权并启动") }
                }
                "WIRELESS_ADB" -> {
                    Text(
                        text = if (ui.wireless.pairedKeyPresent) {
                            "已配对过，填写无线调试主界面的 IP 与端口后连接并启动"
                        } else {
                            "还没有配对：先点「配对」输入配对码，再填写连接地址"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ui.wireless.migrationNote?.let { note ->
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ui.wireless.endpoint?.let {
                        Text(
                            text = "已连接 $it",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AbyssOutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(text = "IP 地址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AbyssOutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text(text = "连接端口") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onOpenPairing, enabled = !ui.wireless.busy) { Text(text = "配对…") }
                        Button(
                            enabled = !ui.busy && host.isNotBlank() && portOrNull(port) != null,
                            onClick = {
                                val target = portOrNull(port)
                                scope.launch {
                                    note = if (target == null) {
                                        "端口不合法"
                                    } else {
                                        runAuthorization { onAuthorize("WIRELESS_ADB", host.trim(), target) }
                                    }
                                }
                            },
                        ) { Text(text = if (ui.busy) "连接并启动中…" else "连接并启动") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            enabled = !ui.wireless.busy && host.isNotBlank() && portOrNull(port) != null,
                            onClick = {
                                val target = portOrNull(port)
                                if (target != null) {
                                    scope.launch {
                                        note = runAuthorization { onAuthorizeWireless(host.trim(), target, null, null) }
                                    }
                                }
                            },
                        ) { Text(text = "只连接并断言（不启动）") }
                        if (ui.wireless.connected) {
                            TextButton(onClick = onDisconnectWireless, enabled = !ui.wireless.busy) { Text(text = "断开") }
                        }
                        // M7 C5-D：用户可主动撤销配对——删除本机配对密钥，重新连接须重新配对
                        if (ui.wireless.pairedKeyPresent) {
                            TextButton(onClick = onRevokeWirelessPairing, enabled = !ui.wireless.busy) { Text(text = "撤销配对") }
                        }
                    }
                }
                "COMPUTER_ADB" -> {
                    Text(
                        text = "在电脑上执行下面这条命令（需要 adb 与 USB 调试），然后回到这里等待就绪",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    selected.command?.let { command ->
                        Text(
                            text = command,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onCopy(command) }) { Text(text = "复制命令") }
                            Button(
                                enabled = !ui.busy,
                                onClick = {
                                    scope.launch {
                                        note = runAuthorization { onAuthorize("COMPUTER_ADB", null, null) }
                                    }
                                },
                            ) { Text(text = if (ui.busy) "等待就绪…" else "我已执行，等待就绪") }
                        }
                    } ?: Text(
                        text = "拿不到 APK 路径，无法生成命令",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Spacer(Modifier.size(10.dp))
            Text(
                text = if (ui.asserted == null) "常驻服务已就绪，还没有做身份断言" else "常驻服务已就绪，身份已经读回断言",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !ui.busy, onClick = onVerify) { Text(text = "重新断言身份") }
                OutlinedButton(enabled = !ui.busy, onClick = onRevoke) { Text(text = "停用并撤销") }
            }
        }
        (note ?: ui.hint)?.let {
            Spacer(Modifier.size(6.dp))
            Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 跑一次授权回调，异常转人话（取消异常原样抛出）。 */
private suspend fun runAuthorization(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    "没有完成：${failure.message ?: failure.javaClass.simpleName}"
}
