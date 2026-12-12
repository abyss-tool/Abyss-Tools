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
 * 纪律：本页只消费宿主传入的 [NexusConsoleState] 与回调，不直连 Shizuku、
 * 不直接执行命令（`verified_action_guard` V3 红线）。
 */
data class NexusConsoleState(
    val phase: String,
    val binderAlive: Boolean,
    val uid: Int?,
    val capabilities: List<String>,
    val note: String?,
    val providers: List<ProviderState>,
    val adbCommand: String,
    val hookEnabled: Boolean = false,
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

        NexusProviderCard(state)

        NexusActivationCard(
            state = state,
            onCopy = { copyToClipboard(context, state.adbCommand) },
        )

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
