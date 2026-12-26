package com.abyss.tools.feature.setedit

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ActionPhase
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.ActionSink
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * SetEdit 系统设置编辑器页（N-SETE-001 · 三命名空间结构化编辑）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 写入走读回断言 + 失败自动回滚（「系统未接受，已回滚」如实上屏）；
 *  - 危险键追加确认（不拦截，最终决定权在用户）；哨兵键路由到对应功能页；
 *  - 恢复历史也走同一套断言；secure 命名空间部分键无权限时值为 null 是
 *    系统如实返回，页面原样显示 null 不猜测。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetEditScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
    /** 哨兵键路由落点（app 壳接 backStack.push(Screen.Tool(...))）。 */
    onOpenTool: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shellAuthorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true

    val state = remember { SetEditState(context) }
    val runner = remember { ActionRunner(sink = setEditActionSink) }

    // 首载 + 切命名空间时按需拉取（懒加载，不重复发已成功的请求）。
    LaunchedEffect(state.namespace, shellAuthorized) {
        if (shellAuthorized && state.currentList() == null) state.refresh(gateway, scope)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SetEditHeader(onBack)
        if (!shellAuthorized) {
            ShellWarn()
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                SetEditCommands.Namespace.entries.forEachIndexed { index, ns ->
                    HudSegmentedButton(
                        selected = state.namespace == ns,
                        onClick = { state.namespace = ns },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = SetEditCommands.Namespace.entries.size),
                    ) { Text(ns.label) }
                }
            }
            FilterChip(
                selected = state.favoritesOnly,
                onClick = { state.favoritesOnly = !state.favoritesOnly },
                label = {
                    Text(
                        text = "收藏",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
            IconButton(onClick = { state.refresh(gateway, scope) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { state.query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text(
                        text = "按键名过滤",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            )
            Spacer(Modifier.size(8.dp))
            if (state.history.isNotEmpty()) {
                TextButton(onClick = { state.showHistory = !state.showHistory }) {
                    Text(
                        text = "历史 ${state.history.size}",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (state.notice != null) {
            Text(
                text = state.notice ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (val list = state.currentList()) {
            null, is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在读取 ${state.namespace.label}") }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                ErrorState(message = "读取失败：${(list as UiState.Error).message}", onRetry = { state.refresh(gateway, scope) })
            }
            is UiState.Data -> {
                @Suppress("UNCHECKED_CAST")
                val data = (list as UiState.Data<Pair<List<SetEditCommands.SettingsKey>, Int>>).value
                val rows = state.visibleRows(data.first)
                if (rows.isEmpty()) {
                    Box(Modifier.fillMaxSize()) { EmptyState(title = "无匹配键", message = "调整过滤词或收藏档") }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, bottom = 120.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (data.second > 0) {
                            item(key = "skipped") {
                                Text(
                                    text = "跳过无法解析的行 ${data.second} 条",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(rows, key = { "${it.namespace}-${it.key}" }) { key ->
                            KeyRowItem(
                                key = key,
                                favorite = state.isFavorite(key.key),
                                onToggleFavorite = { state.toggleFavorite(key.key) },
                                onClick = { state.editing = key },
                            )
                        }
                    }
                }
            }
        }
    }

    // ── 编辑对话框（差异预览 → 确认写入）───────────────────────────
    state.editing?.let { target ->
        EditDialog(
            state = state,
            gateway = gateway,
            runner = runner,
            scope = scope,
            target = target,
            onRoute = onOpenTool,
        )
    }

    // ── 危险键追加确认 ─────────────────────────────────────────────
    state.dangerConfirm?.let { pending ->
        AlertDialog(
            onDismissRequest = { state.dangerConfirm = null },
            title = { Text("危险键确认", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = pending.first,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { pending.second(); state.dangerConfirm = null }) { Text("仍然编辑") }
            },
            dismissButton = { TextButton(onClick = { state.dangerConfirm = null }) { Text("取消") } },
        )
    }

    // ── 历史面板 ───────────────────────────────────────────────────
    if (state.showHistory) {
        AlertDialog(
            onDismissRequest = { state.showHistory = false },
            title = { Text("本次会话历史（最近 50 条）", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    state.history.forEach { entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(MaterialTheme.shapes.large)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "${entry.namespace.label} / ${entry.key}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${entry.oldValue ?: "null"} → ${entry.newValue}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = {
                                state.restoreHistory(entry, gateway, runner, scope)
                            }) { Text("恢复原值", color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { state.showHistory = false }) { Text("关闭") } },
        )
    }
}

// ── 状态容器（手动 DI：无 ViewModel，页面 remember 持有）──────────

internal data class HistoryEntry(
    val namespace: SetEditCommands.Namespace,
    val key: String,
    val oldValue: String?,
    val newValue: String,
    val atMs: Long,
)

internal class SetEditState(context: Context) {
    var namespace by mutableStateOf(SetEditCommands.Namespace.SYSTEM)
    var query by mutableStateOf("")
    var favoritesOnly by mutableStateOf(false)
    var showHistory by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var editing by mutableStateOf<SetEditCommands.SettingsKey?>(null)
    var dangerConfirm by mutableStateOf<Pair<String, () -> Unit>?>(null)

    private var lists by mutableStateOf<Map<SetEditCommands.Namespace, UiState<Pair<List<SetEditCommands.SettingsKey>, Int>>>>(
        emptyMap(),
    )
    val history = ArrayList<HistoryEntry>()

    private val prefs = context.getSharedPreferences("abyss_setedit", Context.MODE_PRIVATE)

    fun currentList(): UiState<Pair<List<SetEditCommands.SettingsKey>, Int>>? =
        lists[namespace]

    fun visibleRows(all: List<SetEditCommands.SettingsKey>): List<SetEditCommands.SettingsKey> {
        var rows = all
        if (favoritesOnly) rows = rows.filter { isFavorite(it.key) }
        val q = query.trim()
        if (q.isNotEmpty()) rows = rows.filter { it.key.contains(q, ignoreCase = true) }
        return rows
    }

    fun isFavorite(key: String): Boolean = prefs.getStringSet("favorites", emptySet()).orEmpty().contains(key)

    fun toggleFavorite(key: String) {
        val current = prefs.getStringSet("favorites", emptySet()).orEmpty().toMutableSet()
        if (!current.add(key)) current.remove(key)
        prefs.edit().putStringSet("favorites", current).apply()
    }

    fun refresh(gateway: ShellGateway, scope: kotlinx.coroutines.CoroutineScope) {
        val ns = namespace
        lists = lists + (ns to UiState.Loading)
        scope.launch {
            val result = gateway.exec(SetEditCommands.list(ns)).getOrNull()
            val next = if (result != null && result.isSuccess) {
                val (rows, skipped) = SetEditCommands.parseList(result.stdout, ns)
                UiState.Data(rows to skipped)
            } else {
                UiState.Error(result?.stderr?.takeIf { it.isNotBlank() }?.trim() ?: "shell 通道不可用")
            }
            lists = lists + (ns to next)
        }
    }

    fun pushHistory(entry: HistoryEntry) {
        history.add(0, entry)
        while (history.size > 50) history.removeAt(history.lastIndex)
    }

    fun applyPut(
        gateway: ShellGateway,
        runner: ActionRunner,
        scope: kotlinx.coroutines.CoroutineScope,
        target: SetEditCommands.SettingsKey,
        newValue: String,
    ) {
        scope.launch {
            try {
                val action = SetEditActions.put(gateway, target.namespace, target.key, target.value, newValue)
                when (val effect = runner.run(action)) {
                    is EffectState.Applied -> {
                        pushHistory(
                            HistoryEntry(
                                namespace = target.namespace,
                                key = target.key,
                                oldValue = target.value,
                                newValue = newValue,
                                atMs = System.currentTimeMillis(),
                            ),
                        )
                        notice = "已写入（读回验证通过）：${target.key}"
                        editing = null
                        refresh(gateway, scope)
                    }
                    is EffectState.Reverted -> notice = "系统未接受，已回滚：${effect.reason}"
                    is EffectState.Blocked -> notice = "写入被拒绝：${effect.error.humanMessage}"
                    is EffectState.ProfileOnly -> notice = "当前档位不允许该操作"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                notice = t.message ?: "写入失败"
            }
        }
    }

    fun applyDelete(
        gateway: ShellGateway,
        runner: ActionRunner,
        scope: kotlinx.coroutines.CoroutineScope,
        target: SetEditCommands.SettingsKey,
    ) {
        scope.launch {
            try {
                val old = target.value ?: run {
                    notice = "当前值已是 null，无需删除"
                    return@launch
                }
                val action = SetEditActions.delete(gateway, target.namespace, target.key, old)
                when (val effect = runner.run(action)) {
                    is EffectState.Applied -> {
                        pushHistory(
                            HistoryEntry(
                                namespace = target.namespace,
                                key = target.key,
                                oldValue = old,
                                newValue = "null（删除）",
                                atMs = System.currentTimeMillis(),
                            ),
                        )
                        notice = "已删除（读回为 null）"
                        editing = null
                        refresh(gateway, scope)
                    }
                    is EffectState.Reverted -> notice = "系统未接受，已回滚：${effect.reason}"
                    is EffectState.Blocked -> notice = "删除被拒绝：${effect.error.humanMessage}"
                    is EffectState.ProfileOnly -> notice = "当前档位不允许该操作"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                notice = t.message ?: "删除失败"
            }
        }
    }

    fun restoreHistory(
        entry: HistoryEntry,
        gateway: ShellGateway,
        runner: ActionRunner,
        scope: kotlinx.coroutines.CoroutineScope,
    ) {
        val old = entry.oldValue ?: run {
            notice = "原值为 null，恢复请用删除动作"
            return
        }
        val current = SetEditCommands.SettingsKey(entry.namespace, entry.key, entry.newValue)
        applyPut(gateway, runner, scope, current, old)
    }
}

// ── 组件 ──────────────────────────────────────────────────────────

@Composable
private fun SetEditHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
        }
        Text(
            text = "设置编辑器",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回") }
        }
    }
}

@Composable
private fun ShellWarn() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(14.dp),
    ) {
        StatusChip(text = "Shizuku shell 未授权", tone = ChipTone.WARN)
        Spacer(Modifier.size(6.dp))
        Text(
            text = "系统设置经 shell uid 读写，授权入口在仪表盘「归墟引擎」卡",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun KeyRowItem(
    key: SetEditCommands.SettingsKey,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = key.key,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = key.value ?: "null",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StatusChip(text = key.type.label, tone = if (key.type == SetEditCommands.ValueType.NULL) ChipTone.NEUTRAL else ChipTone.INFO)
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (favorite) Icons.Filled.Star else Icons.Filled.Clear,
                contentDescription = if (favorite) "取消收藏" else "收藏",
                tint = if (favorite) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun EditDialog(
    state: SetEditState,
    gateway: ShellGateway,
    runner: ActionRunner,
    scope: kotlinx.coroutines.CoroutineScope,
    target: SetEditCommands.SettingsKey,
    onRoute: (String) -> Unit,
) {
    var newValue by remember(target) { mutableStateOf(target.value ?: "") }
    val validation = SetEditCommands.validateNewValue(target, newValue)
    val sentinel = SetEditCommands.sentinelKeys[target.key]
    val dangerous = SetEditCommands.dangerousKeys[target.key]
    val hint = SetEditCommands.keyHints[target.key] ?: "（未收录键：说明未备案，改前自行确认语义）"

    AlertDialog(
        onDismissRequest = { state.editing = null },
        title = {
            Text(
                text = target.key,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                InfoRow(label = "命名空间", value = target.namespace.label)
                InfoRow(label = "当前值", value = target.value ?: "null")
                InfoRow(label = "类型", value = target.type.label)
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                if (sentinel != null) {
                    Text(
                        text = "该键由对应功能页管辖（含生效态断言与回滚），建议去功能页操作",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(4.dp))
                    TextButton(onClick = {
                        state.editing = null
                        onRoute(sentinel)
                    }) { Text("前往功能页", color = MaterialTheme.colorScheme.primary) }
                } else {
                    OutlinedTextField(
                        value = newValue,
                        onValueChange = { newValue = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = {
                            Text("新值", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                        isError = validation != null,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    )
                    validation?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    // 差异预览卡
                    Text(
                        text = "差异预览：${target.value ?: "null"} → ${newValue.trim().ifEmpty { "（空）" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (dangerous != null) {
                        Spacer(Modifier.size(4.dp))
                        Text(
                            text = "危险键：$dangerous",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (sentinel == null) {
                Row {
                    if (target.value != null) {
                        TextButton(
                            onClick = {
                                if (dangerous != null) {
                                    state.dangerConfirm = "危险键：$dangerous" to {
                                        state.applyDelete(gateway, runner, scope, target)
                                    }
                                } else {
                                    state.applyDelete(gateway, runner, scope, target)
                                }
                            },
                        ) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(
                        enabled = validation == null,
                        onClick = {
                            if (dangerous != null) {
                                state.dangerConfirm = "危险键：$dangerous" to {
                                    state.applyPut(gateway, runner, scope, target, newValue.trim())
                                }
                            } else {
                                state.applyPut(gateway, runner, scope, target, newValue.trim())
                            }
                        },
                    ) { Text("写入", color = MaterialTheme.colorScheme.primary) }
                }
            }
        },
        dismissButton = { TextButton(onClick = { state.editing = null }) { Text("取消") } },
    )
}

/** 断言事件 → 既有诊断中心（EFFECT_VERIFY；与 filemgr / netaudit 同款桥接）。 */
private val setEditActionSink = ActionSink { event ->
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
