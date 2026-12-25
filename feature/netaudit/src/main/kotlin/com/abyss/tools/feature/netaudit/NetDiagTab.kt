package com.abyss.tools.feature.netaudit

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.shell.NetDiagCommands
import com.abyss.tools.core.shell.NetHealthVerdict
import com.abyss.tools.core.shell.ShizukuStatus

/**
 * 诊断页签（N-NET-002）：本机链路（零权限）+ Shizuku 只读诊断读数 +
 * 基于读数的提示。全部只读，不含任何写操作。
 *
 * 数据纪律：读不到的字段按「未读到」展示；部分探针失败如实横幅；
 * 全部失败落 UiState.Error 可重试。提示是工程推断而非测速结果，
 * 页脚常驻诚实声明。
 */
@Composable
internal fun NetDiagTab(
    state: NetOptState,
    shizukuStatus: ShizukuStatus,
    onRefresh: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "local") {
            LocalLinkCard(local = state.local)
        }

        item(key = "shizuku-gate") {
            ShizukuInlineWarn(shizukuStatus = shizukuStatus)
        }

        when (val health = state.health) {
            UiState.Loading -> item(key = "health-loading") {
                LoadingState(message = "正在读取诊断信息…")
            }

            is UiState.Error -> item(key = "health-error") {
                ErrorState(
                    message = "读取诊断信息失败：${health.message}",
                    onRetry = onRefresh,
                )
            }

            is UiState.Data -> {
                val snapshot = health.value
                val localLink = (state.local as? UiState.Data)?.value?.toLink()

                item(key = "health-head") {
                    Column {
                        HorizontalDivider()
                        SectionHeader(
                            title = "诊断读数",
                            trailing = {
                                IconButton(onClick = onRefresh, enabled = !state.healthRefreshing) {
                                    if (state.healthRefreshing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "刷新",
                                        )
                                    }
                                }
                            },
                        )
                    }
                }

                val wifi = snapshot.wifi
                if (wifi != null) {
                    item(key = "wifi") { WifiLinkCard(wifi = wifi) }
                }

                item(key = "resolver") { ResolverCard(snapshot = snapshot) }

                val interfaces = snapshot.interfaces
                if (interfaces.isNotEmpty()) {
                    item(key = "interfaces") {
                        InterfaceCard(
                            interfaces = interfaces,
                            activeInterface = (state.local as? UiState.Data)?.value?.interfaceName,
                        )
                    }
                }

                if (snapshot.failedProbes.isNotEmpty()) {
                    item(key = "failed-probes") { FailedProbesBanner(names = snapshot.failedProbes) }
                }

                item(key = "suggestions") {
                    SuggestionsCard(suggestions = NetHealthVerdict.evaluate(snapshot, localLink))
                }

                item(key = "honest") {
                    HonestNote()
                }
            }
        }
    }
}

/** 诊断读数卡外壳（surfaceVariant 兑底，与流量审计统计卡同款）。 */
@Composable
private fun DiagCard(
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
        CardTitleRow(title = title, trailing = trailing)
        Gap8()
        content()
    }
}

@Composable
private fun CardTitleRow(title: String, trailing: (@Composable () -> Unit)?) {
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
}

@Composable
private fun Gap8() {
    Spacer(modifier = Modifier.size(8.dp))
}

/** 本机链路卡：零权限读数（未授权 Shizuku 也有真实数据）。 */
@Composable
private fun LocalLinkCard(local: UiState<LocalNetSnapshot>) {
    DiagCard(title = "本机链路") {
        when (local) {
            UiState.Loading -> LoadingState(message = "正在读取本机链路…")
            is UiState.Error -> ErrorState(message = "读取本机链路失败：${local.message}")
            is UiState.Data -> {
                val link = local.value
                InfoRow(label = "链路类型", value = link.linkType.label)
                InfoRow(label = "出口接口", value = link.interfaceName ?: "未读到")
                InfoRow(label = "MTU", value = link.mtu?.toString() ?: "未读到")
                InfoRow(label = "计量网络", value = when (link.metered) {
                    null -> "未读到"
                    true -> "是"
                    false -> "否"
                })
                InfoRow(label = "开机以来", value = trafficText(link.totalRxBytes, link.totalTxBytes))
                InfoRow(label = "本应用", value = trafficText(link.appRxBytes, link.appTxBytes))
            }
        }
    }
}

/** 双向流量人话；任一方向读不到即整体「未读到」（不拿 0 顶替）。 */
private fun trafficText(rx: Long?, tx: Long?): String =
    if (rx == null || tx == null) "未读到" else "↓${NetStatsParser.Bytes.format(rx)} ↑${NetStatsParser.Bytes.format(tx)}"

/** Wi‑Fi 当前连接读数卡（仅在读到 Wi‑Fi 连接时出现）。 */
@Composable
private fun WifiLinkCard(wifi: NetDiagCommands.WifiLinkInfo) {
    val rssi = wifi.rssiDbm
    DiagCard(
        title = "Wi‑Fi 连接",
        trailing = {
            rssi?.let { StatusChip(text = rssiTone(it).first, tone = rssiTone(it).second) }
        },
    ) {
        InfoRow(label = "信号强度", value = rssi?.let { "$it dBm" } ?: "未读到")
        InfoRow(label = "协商速率", value = wifi.linkSpeedMbps?.let { "$it Mbps" } ?: "未读到")
        InfoRow(
            label = "频段",
            value = wifi.frequencyMhz?.let { frequency ->
                wifi.band?.let { band -> "$band · $frequency MHz" } ?: "$frequency MHz"
            } ?: "未读到",
        )
        InfoRow(label = "网络代际", value = wifi.standard ?: "未读到")
    }
}

/** RSSI 分档的人话与语气（阈值与 NetHealthVerdict 同源）。 */
private fun rssiTone(rssi: Int): Pair<String, ChipTone> = when {
    rssi >= NetHealthVerdict.RSSI_GOOD -> "信号良好" to ChipTone.OK
    rssi > NetHealthVerdict.RSSI_POOR -> "信号一般" to ChipTone.WARN
    else -> "信号偏弱" to ChipTone.ERROR
}

/** 域名解析与后台策略读数卡。 */
@Composable
private fun ResolverCard(snapshot: NetDiagCommands.NetHealthSnapshot) {
    val dns = snapshot.privateDns
    DiagCard(title = "解析与后台策略") {
        InfoRow(
            label = "私有 DNS",
            value = when {
                dns == null -> "未读到"
                dns.specifier != null -> "${dns.mode.label} · ${dns.specifier}"
                else -> dns.mode.label + if (dns.explicit) "" else "（系统默认）"
            },
        )
        InfoRow(
            label = "流量节省",
            value = when (snapshot.dataSaver) {
                null -> "未读到"
                true -> "已开启"
                false -> "已关闭"
            },
        )
        InfoRow(
            label = "Wi‑Fi 扫描",
            value = when (snapshot.wifiScanAlwaysAllowed) {
                null -> "未设置"
                true -> "未节流"
                false -> "节流"
            },
        )
    }
}

/** 网络接口卡：只列 UP 态接口，当前出口接口打标。 */
@Composable
private fun InterfaceCard(
    interfaces: List<NetDiagCommands.NetInterface>,
    activeInterface: String?,
) {
    DiagCard(title = "网络接口与 MTU") {
        interfaces.forEach { iface ->
            val addresses = listOfNotNull(iface.ipv4Global.firstOrNull(), iface.ipv6Global.firstOrNull())
            val label = if (iface.name == activeInterface) "${iface.name} · 当前出口" else iface.name
            InfoRow(
                label = label,
                value = "MTU ${iface.mtu ?: "未读到"}" +
                    (if (addresses.isEmpty()) "" else " · ${addresses.joinToString(" · ")}"),
            )
        }
    }
}

/** 部分探针失败横幅：列出未读到的探测项，不把缺项伪装成「没有」。 */
@Composable
private fun FailedProbesBanner(names: List<String>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(
            text = "${names.size} 项诊断未读到",
            tone = ChipTone.WARN,
        )
        Gap8()
        Text(
            text = names.joinToString(" / "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 诊断提示卡：基于读数的工程推断（语气按 GOOD / FAIR / POOR / INFO 取色）。 */
@Composable
private fun SuggestionsCard(suggestions: List<NetHealthVerdict.Suggestion>) {
    DiagCard(title = "诊断提示") {
        if (suggestions.isEmpty()) {
            Text(
                text = "当前没有需要调整的读数",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        suggestions.forEach { suggestion ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(text = suggestion.tone.label, tone = toneOf(suggestion.tone))
                Spacer(modifier = Modifier.size(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = suggestion.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = suggestion.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun toneOf(tone: NetHealthVerdict.Tone): ChipTone = when (tone) {
    NetHealthVerdict.Tone.GOOD -> ChipTone.OK
    NetHealthVerdict.Tone.FAIR -> ChipTone.WARN
    NetHealthVerdict.Tone.POOR -> ChipTone.ERROR
    NetHealthVerdict.Tone.INFO -> ChipTone.NEUTRAL
}

/** 页脚诚实声明：常驻，不随加载状态消失。 */
@Composable
private fun HonestNote() {
    Text(
        text = NetHealthVerdict.HONEST_NOTE,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 8.dp),
    )
}
