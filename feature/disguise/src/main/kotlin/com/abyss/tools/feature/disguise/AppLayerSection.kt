package com.abyss.tools.feature.disguise

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ② 应用层 · Build 字段注入（N-SBX-001）：目标应用选择 → 下发档案 → 注入状态 →
 * 引擎自检。
 *
 * 诚实边界（本区所有文案的依据）：
 *  - Shizuku 改不了 ro.product.*，这层只能靠 LSPatch / LSPosed 把本应用作为模块
 *    加载进目标应用进程 —— 本应用不代为修补或安装任何应用；
 *  - 「下发」只是把档案交给 Provider，**不等于生效**；生效证据只有一种：目标进程内
 *    模块回报的读回一致心跳。没有心跳就显示「等待首次注入」，绝不用「已生效」语气；
 *  - 自检是本机真实验证（本应用进程内 snapshot → apply → 读回 → restore），
 *    它证明引擎可用，不代表任何目标应用已被注入。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppLayerSection(
    context: Context,
    settings: DisguiseSettings,
    heartbeatTick: Int,
    selfCheck: SelfCheckResult?,
    hasProfile: Boolean,
    onOpenAppPicker: () -> Unit,
    onRemoveTarget: (String) -> Unit,
    onDispatch: () -> Unit,
    onRevoke: () -> Unit,
    onRunSelfCheck: () -> Unit,
    onRefreshHeartbeats: () -> Unit,
) {
    val deep = settings.modelSpoofLevel == SpoofLevel.DEEP
    val targets = settings.injectTargets
    val dispatched = settings.activeInjectProfileId.isNotEmpty()
    val heartbeats = remember(heartbeatTick, targets) {
        InjectHeartbeatStore(context).all().associateBy { it.packageName }
    }

    SectionHeader(title = "② 应用层 · Build 字段注入")
    InfoCard(
        title = "应用层伪装的前置条件",
        body = "Shizuku 无法修改 ro.product.*；应用层伪装需要 LSPatch（免 Root）或 LSPosed（Root）。本应用不会代为修补或安装任何应用。", // keep-text: 免责声明（N-SBX-001 应用层前置条件，诚实边界）
        tone = ChipTone.WARN,
    )

    SectionCard {
        SectionTitle("注入字段范围")
        Spacer(Modifier.size(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectableChip(
                text = "标准 · 6 个字段",
                selected = !deep,
                onClick = { settings.modelSpoofLevel = SpoofLevel.STANDARD },
            )
            SelectableChip(
                text = "深度 · 14 个字段",
                selected = deep,
                onClick = { settings.modelSpoofLevel = SpoofLevel.DEEP },
            )
        }
        Spacer(Modifier.size(12.dp))
        SectionTitle("目标应用（${targets.size}）")
        Spacer(Modifier.size(6.dp))
        if (targets.isEmpty()) {
            Text(
                text = "尚未选择目标应用",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                targets.forEach { pkg -> TargetChip(packageName = pkg, onRemove = { onRemoveTarget(pkg) }) }
            }
        }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = onOpenAppPicker, modifier = Modifier.fillMaxWidth()) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.size(6.dp))
            Text("添加目标应用")
        }
        Spacer(Modifier.size(8.dp))
        Button(
            onClick = onDispatch,
            enabled = hasProfile && targets.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("下发到注入模块", style = MaterialTheme.typography.labelLargeEmphasized) }
        if (dispatched) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "已下发：${settings.activeInjectProfileId}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRevoke) { Text("撤销下发") }
            }
        }
    }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("注入状态", modifier = Modifier.weight(1f))
            TextButton(onClick = onRefreshHeartbeats) {
                Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                Spacer(Modifier.size(4.dp))
                Text("刷新")
            }
        }
        Spacer(Modifier.size(4.dp))
        when {
            !dispatched -> StatusLine("未下发档案：注入模块不会改写任何应用")
            targets.isEmpty() -> StatusLine("已下发但目标列表为空：Provider 不会返回档案")
            else -> targets.forEach { pkg -> InjectTargetStatusRow(packageName = pkg, heartbeat = heartbeats[pkg]) }
        }
    }

    SectionCard {
        SectionTitle("注入引擎自检（本机）")
        Spacer(Modifier.size(4.dp))
        Text(
            text = "在本应用进程内执行 快照 → 写入 → 逐字段读回 → 恢复，真实证明反射写入可行，不依赖 LSPatch",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = onRunSelfCheck, enabled = hasProfile, modifier = Modifier.fillMaxWidth()) {
            Text("开始自检")
        }
        selfCheck?.let { result ->
            Spacer(Modifier.size(8.dp))
            Text(
                text = if (result.restoreOk) {
                    "自检完成：${result.matched}/${result.rows.size} 个字段读回一致，已恢复真值"
                } else {
                    "自检后恢复失败：${result.restoreFailed.joinToString("、")} 仍是伪装值，请立即重启本应用"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (result.restoreOk) ChipTone.OK.content else ChipTone.ERROR.content,
            )
            Spacer(Modifier.size(6.dp))
            SelfCheckTable(result.rows)
        }
    }
}

@Composable
private fun StatusLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 已选目标的可移除 chip（点 × 移除）。 */
@Composable
private fun TargetChip(packageName: String, onRemove: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 10.dp),
        ) {
            Text(
                text = packageName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "移除 $packageName",
                )
            }
        }
    }
}

/** 单个目标的心跳行：包名 · 时间 · 字段 N/M 读回一致，或「等待首次注入」。 */
@Composable
private fun InjectTargetStatusRow(packageName: String, heartbeat: InjectHeartbeatStore.Heartbeat?) {
    HudListItem(
        headlineContent = {
            Text(
                text = packageName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            if (heartbeat == null) {
                Text(
                    text = "等待首次注入（目标应用启动时由模块回报）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = heartbeatText(heartbeat),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = { heartbeat?.let { InjectHeartbeatBadge(it) } },
    )
}

/** 心跳徽章：只有全部字段读回一致且无失败才是 APPLIED 语气，否则一律 UNVERIFIED。 */
@Composable
private fun InjectHeartbeatBadge(heartbeat: InjectHeartbeatStore.Heartbeat) {
    EffectBadge(
        tone = if (heartbeat.fullyVerified) EffectBadgeTone.APPLIED else EffectBadgeTone.UNVERIFIED,
        honestLabel = if (heartbeat.fullyVerified) {
            "目标进程内读回一致（模块回报，最近一次）"
        } else {
            "模块已回报，但字段未全部读回一致"
        },
        verifiedAtText = formatHeartbeatAt(heartbeat.atMs),
    )
}

private fun heartbeatText(h: InjectHeartbeatStore.Heartbeat): String {
    val base = "${formatHeartbeatAt(h.atMs)} · 字段 ${h.verified}/${h.total} 读回一致"
    val failedPart = if (h.failed > 0) "，${h.failed} 个写入失败" else ""
    val appliedPart = if (h.applied < h.total - h.failed) "，${h.total - h.failed - h.applied} 个写入未完成" else ""
    return base + failedPart + appliedPart
}

/** 心跳时刻带日期（跨天的心跳必须能看出陈旧）；只在主线程组合期调用，每次新建格式器即可。 */
internal fun formatHeartbeatAt(atMs: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(atMs))
