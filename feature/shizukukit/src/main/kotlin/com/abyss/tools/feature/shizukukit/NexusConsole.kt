package com.abyss.tools.feature.shizukukit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.shell.ProviderCapability
import com.abyss.tools.core.shell.ProviderState
import com.abyss.tools.core.shell.ProviderStatus

/**
 * 归墟引擎控制台（N-NXS-001 / ADR-020）。
 *
 * 定位：`feature:shizukukit` 升格后的二级页 —— 展示第 7 Provider 运行态、
 * 七变体矩阵、激活命令与 Hook 骨架状态。**不新增第五个 tab**：入口在原
 * 四分区工具箱的页头，返回栈仍走宿主自维护返回栈。
 *
 * 控制台 M2（N-NXS-001 §2.1 FR-UI 收编）：权限中心卡（ARC-011 档位与
 * 能力集的二级页展示）、激活矩阵（N-NXS-003 §7 六通道只做探测输入与
 * 状态展示）、归墟审计面板（SessionLog 里 toolId=nexus 的最近事件）。
 *
 * 纪律：本页只消费宿主传入的 [NexusConsoleState] 与回调，不直连 Shizuku、
 * 不直接执行命令（`verified_action_guard` V3 红线）；所有 Text 显式取色。
 */

/** 一条归墟审计事件行（时间 + 人话说明；不含命令明文）。 */
data class NexusAuditRow(
    val atMs: Long,
    val text: String,
)

/** 激活矩阵通道行（N-NXS-003 §7：只做展示，不承诺可用）。 */
data class NexusActivationChannel(
    val channel: String,
    val identity: String,
    val detail: String,
) {
    /** 展示行：身份 + 说明合并为一列。 */
    val displayDetail: String get() = "$identity · $detail"
}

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
    /** 激活矩阵：六通道展示行。 */
    val activationChannels: List<NexusActivationChannel> = emptyList(),
)

@Composable
fun NexusConsoleScreen(
    state: NexusConsoleState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onStartRoot: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        KitHeader(onBack = onBack)

        NexusStatusCard(state)

        NexusTierCard(state, onOpenShizuku = onOpenShizuku)

        NexusProviderCard(state)

        NexusActivationCard(
            state = state,
            onCopy = { copyToClipboard(context, state.adbCommand) },
        )

        NexusAuditCard(state)

        NexusActionRow(
            onRefresh = onRefresh,
            onStartRoot = onStartRoot,
            onOpenShizuku = onOpenShizuku,
        )

        NexusHookCard()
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
            OutlinedButton(onClick = onOpenShizuku) {
                Text(
                    text = "去授权",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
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
            text = "排序只影响先问谁，放行仍走 allows",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProviderRow(provider: ProviderState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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

@Composable
private fun NexusActivationCard(state: NexusConsoleState, onCopy: () -> Unit) {
    KitCard {
        KitCardTitle("激活")
        Spacer(Modifier.size(8.dp))
        if (state.activationChannels.isNotEmpty()) {
            state.activationChannels.forEach { channel ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = channel.channel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(0.3f),
                    )
                    Text(
                        text = channel.displayDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(0.7f),
                    )
                }
                Spacer(Modifier.size(4.dp))
            }
            Spacer(Modifier.size(4.dp))
        }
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
            OutlinedButton(onClick = onCopy) {
                Text(
                    text = "复制命令",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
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
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = onOpenShizuku, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "打开 Shizuku",
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun NexusHookCard() {
    KitCard {
        KitCardTitle("沙箱 Hook")
        Spacer(Modifier.size(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LabeledStatusChip(text = "调度骨架", tone = ChipTone.WARN)
            Text(
                text = "Hook 未启用",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = "作用域：仅隔离空间内 spawn-only 目标",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "审计只记结果 · 不记命令明文",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
