package com.abyss.tools.feature.cleaner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.PrivilegeChannel
import com.abyss.tools.core.shell.ShizukuStatus
import kotlinx.coroutines.launch

/** 一次扫描快照（占用排行 / 残留 / 空目录）。 */
private data class CleanerSnapshot(
    val usage: List<CleanerCommands.UsageEntry>,
    val corpses: List<CleanerCommands.Corpse>,
    val emptyDirs: List<String>,
)

/** 待确认的删除目标。 */
private sealed interface PendingDelete {
    val path: String

    data class Corpse(val corpse: CleanerCommands.Corpse) : PendingDelete {
        override val path: String
            get() = CleanerCommands.dataDirPath(corpse.section, corpse.pkg)
    }

    data class EmptyDir(override val path: String) : PendingDelete
}

/** 操作结果横幅载体。 */
private data class Notice(val ok: Boolean, val text: String)

/**
 * 应用残留清理与存储占用分析页（Shizuku 免 Root，shell uid 可读共享存储）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 残留 = `/sdcard/Android/{data,obb}` 下不在系统已知包全集里的目录
 *    （`-u` 含已卸载但保留数据的包，所以 N-DBL-001 保留的数据不会被误判）；
 *  - 删除只有「残留目录」与「空目录（rmdir）」两种，不做任何按类型 / 大小的
 *    批量删除；每次删除后以 `ls -d` 读回验证才报成功；
 *  - 占用排行只覆盖共享存储一级目录（`/data/data` 对 shell 不可读，不展示）。
 */
@Composable
fun CleanerScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()

    var snapshot by remember { mutableStateOf<UiState<CleanerSnapshot>>(UiState.Loading) }
    var refreshing by remember { mutableStateOf(false) }
    var busyPath by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<Notice?>(null) }
    var pending by remember { mutableStateOf<PendingDelete?>(null) }

    /** 唯一扫描动作：四条只读命令 → 快照（任一失败即 Error，不展示半份）。 */
    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            val dirs = gateway.exec(CleanerCommands.listDataDirs())
            val known = gateway.exec(CleanerCommands.listKnownPackages())
            val empty = gateway.exec(CleanerCommands.findEmptyDirs())
            val usage = gateway.exec(CleanerCommands.diskUsage())
            val results = listOf(dirs, known, empty, usage)
            val failed = results.firstOrNull { it.getOrNull()?.isSuccess != true }
            if (failed != null) {
                snapshot = UiState.Error(
                    failed.exceptionOrNull()?.message
                        ?: failed.getOrNull()?.stderr?.takeIf { it.isNotBlank() }
                        ?: "系统拒绝了扫描命令",
                )
            } else {
                snapshot = UiState.Data(
                    CleanerSnapshot(
                        usage = CleanerCommands.parseDiskUsage(usage.getOrThrow().stdout),
                        corpses = CleanerCommands.corpses(
                            dirs = CleanerCommands.parseDataDirs(dirs.getOrThrow().stdout),
                            known = CleanerCommands.parsePackageList(known.getOrThrow().stdout),
                        ),
                        emptyDirs = CleanerCommands.parseEmptyDirs(empty.getOrThrow().stdout),
                    ),
                )
            }
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    /** 删除 + 读回验证：命令成功且 `ls -d` 读回「不存在」才报成功。 */
    fun deleteVerified(target: PendingDelete, label: String, command: String) {
        if (busyPath != null) return
        busyPath = target.path
        scope.launch {
            val applied = gateway.exec(command).getOrNull()?.isSuccess == true
            val readBack = gateway.exec(CleanerCommands.existsQuery(target.path)).getOrNull()
            val verified = applied && readBack != null && !readBack.isSuccess
            notice = when {
                !applied -> Notice(false, "$label 被系统拒绝（命令未成功），请刷新后确认")
                verified -> Notice(true, "$label 成功（已读回验证）")
                else -> Notice(false, "$label 已下发但读回仍存在，请刷新确认")
            }
            busyPath = null
            refresh()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CleanerHeader(title = "存储清理", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "gate") { ShizukuInlineWarn(shizukuStatus) }

            when (val state = snapshot) {
                UiState.Loading -> item(key = "loading") { LoadingState(message = "正在扫描共享存储…") }

                is UiState.Error -> item(key = "error") {
                    ErrorState(message = "扫描失败：${state.message}", onRetry = { refresh() })
                }

                is UiState.Data -> {
                    val snap = state.value
                    val authorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true
                    val totalKb = snap.usage.sumOf { it.kilobytes }
                    val maxKb = (snap.usage.maxOfOrNull { it.kilobytes } ?: 0L).coerceAtLeast(1L)

                    item(key = "toolbar") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "共享存储一级目录合计 " + CleanerBytes.format(totalKb),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "残留 ${snap.corpses.size} 项 · 空目录 ${snap.emptyDirs.size} 项",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            AssistChip(
                                onClick = { refresh() },
                                enabled = !refreshing,
                                label = {
                                    Text(
                                        text = if (refreshing) "扫描中" else "刷新",
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                    )
                                },
                                leadingIcon = {
                                    if (refreshing) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                },
                            )
                        }
                    }

                    notice?.let { current -> item(key = "notice") { NoticeBanner(current) } }

                    item(key = "usage-header") {
                        Column {
                            HorizontalDivider()
                            SectionHeader(
                                title = "占用排行",
                                trailing = { StatusChip(text = "${snap.usage.size} 个目录", tone = ChipTone.NEUTRAL) },
                            )
                            Text(
                                text = "仅统计 /sdcard 一级目录，应用私有数据不在口径内",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (snap.usage.isEmpty()) {
                        item(key = "usage-empty") { EmptyState(title = "没有读取到占用数据", message = "共享存储为空或系统拒绝了 du") }
                    } else {
                        items(snap.usage.take(12), key = { "usage:" + it.path }) { entry ->
                            UsageRow(entry = entry, maxKb = maxKb)
                        }
                    }

                    item(key = "corpse-header") {
                        Column {
                            HorizontalDivider()
                            SectionHeader(
                                title = "应用残留",
                                trailing = { StatusChip(text = "${snap.corpses.size} 项", tone = ChipTone.NEUTRAL) },
                            )
                            Text(
                                text = "Android/data 与 obb 下已不属任何已知应用的目录",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (snap.corpses.isEmpty()) {
                        item(key = "corpse-empty") { EmptyState(title = "没有残留目录", message = "已卸载但保留数据的应用目录不计入残留") }
                    } else {
                        items(snap.corpses, key = { "corpse:" + it.section.arg + ":" + it.pkg }) { corpse ->
                            CleanRow(
                                title = corpse.pkg,
                                subtitle = "Android/${corpse.section.arg}/",
                                busy = busyPath == CleanerCommands.dataDirPath(corpse.section, corpse.pkg),
                                enabled = busyPath == null,
                                actionLabel = "清理",
                                onAction = { pending = PendingDelete.Corpse(corpse) },
                            )
                        }
                    }

                    item(key = "empty-header") {
                        Column {
                            HorizontalDivider()
                            SectionHeader(
                                title = "空目录",
                                trailing = { StatusChip(text = "${snap.emptyDirs.size} 项", tone = ChipTone.NEUTRAL) },
                            )
                            Text(
                                text = "五层以内的空目录，删除用 rmdir 只对空目录生效",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (snap.emptyDirs.isEmpty()) {
                        item(key = "empty-empty") { EmptyState(title = "没有空目录", message = "共享存储很干净") }
                    } else {
                        items(snap.emptyDirs, key = { "empty:" + it }) { path ->
                            CleanRow(
                                title = path.substringAfterLast('/'),
                                subtitle = path,
                                busy = busyPath == path,
                                enabled = busyPath == null,
                                actionLabel = "删除",
                                onAction = { pending = PendingDelete.EmptyDir(path) },
                            )
                        }
                    }
                }
            }
        }
    }

    pending?.let { target ->
        val (title, text, label, command) = when (target) {
            is PendingDelete.Corpse -> Quad(
                "确认清理「${target.corpse.pkg}」？",
                "该目录不属任何已知应用，删除后不可恢复（应用重装会重新生成）",
                "清理",
                CleanerCommands.removeDataDir(target.corpse.section, target.corpse.pkg),
            )
            is PendingDelete.EmptyDir -> Quad(
                "确认删除空目录？",
                target.path + " 是空目录，rmdir 只对空目录生效，不会删除任何文件",
                "删除",
                CleanerCommands.removeEmptyDir(target.path),
            )
        }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(text = title, color = MaterialTheme.colorScheme.onSurface) },
            text = { Text(text = text, color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        deleteVerified(target, label, command)
                    },
                ) { Text("确认$label", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("取消", color = MaterialTheme.colorScheme.primary) }
            },
        )
    }
}

/** 四元组（对话框文案与命令）。 */
private data class Quad(val title: String, val text: String, val label: String, val command: String)

// ── 页头（navhub DetailHeader 的模块内拷贝）──────────────────────────────────

@Composable
private fun CleanerHeader(title: String, onBack: () -> Unit) {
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
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
            }
        }
    }
}

@Composable
private fun ShizukuInlineWarn(shizukuStatus: ShizukuStatus) {
    val running = shizukuStatus as? ShizukuStatus.Running
    if (running?.authorized == true) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        StatusChip(
            text = PrivilegeChannel.gateTitle(shizukuStatus),
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = PrivilegeChannel.gateHint(shizukuStatus),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NoticeBanner(notice: Notice) {
    val tone = if (notice.ok) ChipTone.NEUTRAL else ChipTone.WARN
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(tone.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(text = if (notice.ok) "已验证" else "请注意", tone = tone)
        Spacer(Modifier.size(4.dp))
        Text(text = notice.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 占用条：宽度 = 占用 / 最大目录占用（相对刻度，页面已标注口径）。 */
@Composable
private fun UsageRow(entry: CleanerCommands.UsageEntry, maxKb: Long) {
    val fraction = (entry.kilobytes.toFloat() / maxKb).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = CleanerBytes.format(entry.kilobytes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.size(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

/** 清理行：标题 + 副标题 + 动作按钮。 */
@Composable
private fun CleanRow(
    title: String,
    subtitle: String,
    busy: Boolean,
    enabled: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                OutlinedButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
            }
        }
        HorizontalDivider()
    }
}
