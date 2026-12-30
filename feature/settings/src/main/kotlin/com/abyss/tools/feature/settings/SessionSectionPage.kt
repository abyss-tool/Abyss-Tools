// 会话分区页（统一会话日志 + 撤销中心 UI，N-EXP-002）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.background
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import com.abyss.tools.core.shell.SessionEvent
import com.abyss.tools.core.shell.SessionLog
import com.abyss.tools.core.shell.SessionOutcome
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

// ── N-EXP-002：会话分区（统一会话日志 + 撤销中心 UI）─────────────────

/** 终态 → 徽章语气（四态与 EffectBadge 口径对齐：仅成功是绿）。 */
private fun SessionOutcome.tone(): ChipTone = when (this) {
    SessionOutcome.APPLIED -> ChipTone.OK
    SessionOutcome.REVERTED -> ChipTone.WARN
    SessionOutcome.BLOCKED -> ChipTone.ERROR
    SessionOutcome.PROFILE_ONLY -> ChipTone.NEUTRAL
    SessionOutcome.PURGED -> ChipTone.NEUTRAL
}

/**
 * 会话分区页：倒序渲染统一会话事件（时间 / 归属域 / 终态徽章 / 人话）；
 * 可撤销事件逐条撤销入口（高危二次确认由撤销链自身的人话结果承担）；
 * 清空为显式动作 + 双确认（FR-006）。
 */
@Composable
internal fun SessionSectionPage(
    sessionLog: SessionLog,
    onUndoEvent: suspend (String) -> String,
) {
    val scope = rememberCoroutineScope()
    var events by remember { mutableStateOf<List<SessionEvent>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var purgeConfirm by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    LaunchedEffect(Unit) { events = sessionLog.events() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "会话日志与撤销中心")

        // FR 失败语义：落盘失败时 UI 必须标注（不静默假装已入账）
        sessionLog.lastWriteError?.let { err ->
            Text(
                text = "上次写入失败：$err",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        feedback?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val current = events
        when {
            current == null -> LoadingState(message = "正在读取会话日志…")
            current.isEmpty() -> EmptyState(
                title = "暂无会话记录",
                message = "系统写入动作的终态会自动入账（仅本机保存，可随时清空）",
            )
            else -> current.asReversed().forEach { event ->
                SessionEventRow(
                    event = event,
                    timeText = timeFormat.format(Date(event.atMs)),
                    canUndo = !busy && event.reversible && event.rollbackRef != null,
                    onUndo = {
                        if (busy) return@SessionEventRow
                        busy = true
                        scope.launch {
                            feedback = onUndoEvent(event.id)
                            events = sessionLog.events()
                            busy = false
                        }
                    },
                )
            }
        }

        if (!current.isNullOrEmpty()) {
            OutlinedButton(
                enabled = !busy,
                onClick = { purgeConfirm = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("清空会话日志") }
        }
    }

    if (purgeConfirm) {
        AlertDialog(
            onDismissRequest = { purgeConfirm = false },
            title = { Text(text = "清空会话日志？", fontWeight = FontWeight.SemiBold) },
            text = {
                // keep-text: 高危确认（清空会话日志的不可恢复后果与留痕语义）
                Text(
                    text = "删除后不可恢复（清理动作本身会留一条 PURGED 痕迹）；撤销引用同时失效",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    purgeConfirm = false
                    if (busy) return@TextButton
                    busy = true
                    scope.launch {
                        sessionLog.purge()
                            .onSuccess { feedback = "已清空（保留清理痕迹）" }
                            .onFailure { feedback = "清空失败：${it.message ?: it.javaClass.simpleName}" }
                        events = sessionLog.events()
                        busy = false
                    }
                }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { purgeConfirm = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SessionEventRow(
    event: SessionEvent,
    timeText: String,
    canUndo: Boolean,
    onUndo: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$timeText · ${event.toolId}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            LabeledStatusChip(text = event.outcome.label, tone = event.outcome.tone())
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = event.note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (event.actor != com.abyss.tools.core.shell.SessionActor.USER) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = "发起方：${event.actor.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canUndo) {
            Spacer(Modifier.size(8.dp))
            TextButton(modifier = Modifier.hudRightHand(), onClick = onUndo) { Text("撤销") }
        } else if (event.reversible && event.rollbackRef == null) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = "撤销引用缺失，无法撤销",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
