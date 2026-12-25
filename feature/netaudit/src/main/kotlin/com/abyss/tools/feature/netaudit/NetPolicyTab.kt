package com.abyss.tools.feature.netaudit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.shell.NetTuneActions
import com.abyss.tools.core.shell.ShizukuStatus

// keep-text: 免责声明（私有 DNS 的收益归属与翻车恢复口径）
private const val DNS_NOTE = "仅加密域名解析，不改变带宽；主机不可用时解析会失败，改回「自动」即恢复"

// keep-text: 免责声明（流量节省的收益归属口径）
private const val DATA_SAVER_NOTE = "计量网络下限制应用后台数据；前台与白名单应用获得腾让，不提升带宽"

// keep-text: 使用指引（应用后台策略的入口与配合关系）
private const val UID_POLICY_NOTE = "到「流量审计」页签点选应用设置：拒绝后台可止住后台偷跑；允许后台即流量节省白名单"

// keep-text: 使用指引（扫描节流的权衡口径）
private const val WIFI_SCAN_NOTE = "关闭节流后后台扫描更勤：发现与漫游更及时，耗电略增（Android 9 起）"

/** uid-policy 可选值及其说明（顺序即对话框展示顺序）。 */
private val UID_POLICY_OPTIONS = listOf(
    NetTuneActions.UID_POLICY_NONE,
    NetTuneActions.UID_POLICY_REJECT_BACKGROUND,
    NetTuneActions.UID_POLICY_ALLOW_BACKGROUND,
)

/**
 * 优化策略页签（N-NET-002）：四类可回滚策略写入，全部走
 * 「差异预览 → 二次确认 → 读回断言 → 不一致自动回滚」。
 *
 * 文案红线：各卡只描述自己改变的是哪一层（解析加密 / 后台腾让 / 扫描
 * 频次 / 后台访问权限），不出现任何速率承诺。
 */
@Composable
internal fun NetPolicyTab(
    state: NetOptState,
    shizukuStatus: ShizukuStatus,
    controller: NetPolicyController,
    onRefresh: () -> Unit,
) {
    val authorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "shizuku-gate") {
            ShizukuInlineWarn(shizukuStatus = shizukuStatus)
        }

        item(key = "policy-head") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "策略写入均先预览再确认，读回不一致自动回滚",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    text = if (authorized) "Shizuku 已授权" else "等待授权",
                    tone = if (authorized) ChipTone.OK else ChipTone.WARN,
                )
            }
        }

        item(key = "dns") {
            PrivateDnsCard(state = state, controller = controller, authorized = authorized, onRefresh = onRefresh)
        }

        item(key = "data-saver") {
            DataSaverCard(state = state, controller = controller, authorized = authorized)
        }

        item(key = "wifi-scan") {
            WifiScanCard(state = state, controller = controller, authorized = authorized)
        }

        item(key = "uid-policy") {
            UidPolicyCard(state = state)
        }
    }
}

/** 策略卡外壳（surfaceVariant 兑底，与诊断读数卡同款）。 */
@Composable
private fun PolicyCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        Spacer(Modifier.size(8.dp))
        content()
    }
}

/** 卡内一段说明（onSurfaceVariant，不承载操作）。 */
@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 私有 DNS 卡：预设 / 自定义主机名 → 应用（预检 + 确认 + 读回断言）。 */
@OptIn(ExperimentalMaterial3Api::class) // FilterChip：material3 实验标记按需 OptIn
@Composable
private fun PrivateDnsCard(
    state: NetOptState,
    controller: NetPolicyController,
    authorized: Boolean,
    onRefresh: () -> Unit,
) {
    val dns = state.snapshot?.privateDns
    val currentText = when {
        dns == null -> "未读到"
        dns.specifier != null -> "${dns.mode.label} · ${dns.specifier}"
        else -> dns.mode.label + if (dns.explicit) "" else "（系统默认）"
    }
    val target = state.dnsPreset.target(state.dnsInput)
    val customInvalid = state.dnsPreset == DnsPreset.CUSTOM && state.dnsInput.isNotBlank() && target == null
    PolicyCard(
        title = "私有 DNS（DoT）",
        trailing = {
            StatusChip(
                text = dns?.mode?.label ?: "未读到",
                tone = if (dns != null) ChipTone.NEUTRAL else ChipTone.WARN,
            )
        },
    ) {
        InfoRow(label = "当前", value = currentText)
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(DnsPreset.AUTO, DnsPreset.OFF, DnsPreset.CUSTOM).forEach { preset ->
                DnsPresetChip(preset = preset, selected = state.dnsPreset == preset) {
                    state.dnsPreset = preset
                }
            }
        }
        Spacer(Modifier.size(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(DnsPreset.ALI, DnsPreset.TENCENT).forEach { preset ->
                DnsPresetChip(preset = preset, selected = state.dnsPreset == preset) {
                    state.dnsPreset = preset
                }
            }
        }
        if (state.dnsPreset == DnsPreset.CUSTOM) {
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = state.dnsInput,
                onValueChange = { state.dnsInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("DoT 主机名") },
                placeholder = { Text("dns.example.com") },
                supportingText = if (customInvalid) {
                    { Text("主机名不合法（只收域名，不收 IP）") }
                } else {
                    null
                },
                singleLine = true,
            )
        }
        Spacer(Modifier.size(8.dp))
        Note(text = DNS_NOTE)
        Spacer(Modifier.size(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = { target?.let { controller.requestPrivateDns(it, currentText) } },
                enabled = authorized && !state.busy && target != null && dns != null,
            ) { Text("应用") }
            Spacer(Modifier.weight(1f))
            if (dns == null) {
                TextButton(onClick = onRefresh, enabled = !state.healthRefreshing) { Text("重新读取") }
            }
        }
        PolicyResultRow(result = state.results[NetActionKey.PRIVATE_DNS])
    }
}

@Composable
private fun DnsPresetChip(preset: DnsPreset, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(preset.label) },
    )
}

/** 流量节省卡：全局后台数据策略（腾让，不提升带宽）。 */
@Composable
private fun DataSaverCard(
    state: NetOptState,
    controller: NetPolicyController,
    authorized: Boolean,
) {
    val dataSaver = state.snapshot?.dataSaver
    PolicyCard(
        title = "流量节省",
        trailing = {
            StatusChip(
                text = when (dataSaver) {
                    null -> "未读到"
                    true -> "已开启"
                    false -> "已关闭"
                },
                tone = when (dataSaver) {
                    null -> ChipTone.WARN
                    true -> ChipTone.OK
                    false -> ChipTone.NEUTRAL
                },
            )
        },
    ) {
        Spacer(Modifier.size(2.dp))
        Note(text = DATA_SAVER_NOTE)
        Spacer(Modifier.size(4.dp))
        TextButton(
            onClick = { controller.requestDataSaver(dataSaver != true) },
            enabled = authorized && !state.busy && dataSaver != null,
        ) { Text(if (dataSaver == true) "关闭流量节省" else "开启流量节省") }
        PolicyResultRow(result = state.results[NetActionKey.DATA_SAVER])
    }
}

/** Wi‑Fi 扫描节流卡：权衡项（更及时 vs 更耗电）。 */
@Composable
private fun WifiScanCard(
    state: NetOptState,
    controller: NetPolicyController,
    authorized: Boolean,
) {
    val allowed = state.snapshot?.wifiScanAlwaysAllowed
    PolicyCard(
        title = "Wi‑Fi 扫描节流",
        trailing = {
            StatusChip(
                text = when (allowed) {
                    null -> "未设置"
                    true -> "未节流"
                    false -> "节流"
                },
                tone = ChipTone.NEUTRAL,
            )
        },
    ) {
        Spacer(Modifier.size(2.dp))
        Note(text = WIFI_SCAN_NOTE)
        Spacer(Modifier.size(4.dp))
        TextButton(
            onClick = { controller.requestWifiScan(allowed != true) },
            enabled = authorized && !state.busy && allowed != null,
        ) { Text(if (allowed == true) "恢复节流" else "关闭节流") }
        PolicyResultRow(result = state.results[NetActionKey.WIFI_SCAN])
    }
}

/** 应用后台策略卡：入口指引 + 最近一次结果。 */
@Composable
private fun UidPolicyCard(state: NetOptState) {
    PolicyCard(title = "应用后台策略") {
        Spacer(Modifier.size(2.dp))
        Note(text = UID_POLICY_NOTE)
        PolicyResultRow(result = state.results[NetActionKey.UID_POLICY])
    }
}

/**
 * 应用后台策略对话框（差异预览 + 单选 + 确认）。当前策略读不到时不提供
 * 任何选项 —— 不盲写；系统 uid 不进入本对话框（榜单行不可点选）。
 */
@Composable
internal fun UidPolicyDialog(
    uid: Int,
    appLabel: String,
    policy: Int?,
    policyLoading: Boolean,
    dataSaverOn: Boolean?,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember(uid) { mutableStateOf<Int?>(policy) }
    val editable = !busy && policy != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "后台策略 · $appLabel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = when {
                        policyLoading -> "正在读取当前策略…"
                        policy == null -> "当前策略读取失败，暂不可修改"
                        else -> "当前：${uidPolicyText(policy)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                UID_POLICY_OPTIONS.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = editable) { chosen = option }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = chosen == option,
                            onClick = { chosen = option },
                            enabled = editable,
                        )
                        Text(text = uidPolicyText(option))
                    }
                }
                if (chosen == NetTuneActions.UID_POLICY_ALLOW_BACKGROUND && dataSaverOn == false) {
                    Text(
                        text = "流量节省未开启，白名单暂无额外效果",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (chosen == NetTuneActions.UID_POLICY_REJECT_BACKGROUND) {
                    Text(
                        text = "该应用在移动数据下不再后台联网，前台使用不受影响",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { chosen?.let(onSelect) },
                enabled = editable && chosen != null && chosen != policy,
            ) { Text("确认修改") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
