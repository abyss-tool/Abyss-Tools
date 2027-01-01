package com.abyss.tools.feature.filemgr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 快速环境页（N-QENV-001）：cacheDir 工作区 —— 只清点 / 清理，承诺「系统可随时
 * 清理，勿存重要文件」常驻明示（页面文案与规格同步，不做持久性承诺）。
 */
@Composable
internal fun QuickEnvPage(state: FileMgrState, controller: FileMgrController) {
    LaunchedEffect(Unit) { controller.refreshQuickEnv() }
    var confirmClean by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        SectionHeader(title = "快速环境")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clip(MaterialTheme.shapes.large)
                .background(ChipTone.NEUTRAL.container.copy(alpha = 0.45f))
                .padding(14.dp),
        ) {
            Text(
                text = "工作区位于应用缓存目录，Android 可随时清理，请勿存放重要文件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = "后续批次（网页预览工作室等项目类工具）将以此为默认工作区",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        when (val stats = state.quickEnv) {
            is UiState.Loading -> LoadingState(message = "正在清点占用")
            is UiState.Error -> ErrorState(message = "清点失败：${stats.message}")
            is UiState.Data -> {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    InfoRow(label = "总占用", value = FsBytes.format(stats.value.totalBytes))
                    InfoRow(label = "文件数", value = "${stats.value.fileCount}")
                }
                Spacer(Modifier.size(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { confirmClean = true },
                        enabled = !state.quickEnvBusy && stats.value.fileCount > 0,
                    ) {
                        Text("一键清理")
                    }
                }
                Spacer(Modifier.size(8.dp))
                if (stats.value.top.isEmpty()) {
                    EmptyState(title = "暂无文件", message = "快速环境当前为空")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, bottom = AbyssSpacing.XXXL,
                        ),
                    ) {
                        item {
                            Text(
                                text = "占用排行（Top 20）",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        items(stats.value.top, key = { it.name }) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = FsBytes.format(item.sizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmClean) {
        AlertDialog(
            onDismissRequest = { confirmClean = false },
            title = { Text("确认清理", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "将清空快速环境内的全部内容，不可恢复",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClean = false
                        controller.cleanQuickEnv()
                    },
                ) { Text("清理") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClean = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 回收站页（N-RECV-001）：恢复 / 彻底删除 / 清空（二段确认）；打开即执行
 * 7 天过期清扫（无后台常驻）。
 */
@Composable
internal fun TrashPage(state: FileMgrState, controller: FileMgrController) {
    LaunchedEffect(Unit) { controller.refreshTrash() }
    var emptyFirst by remember { mutableStateOf(false) }
    var emptySecond by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        SectionHeader(title = "回收站")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .clip(MaterialTheme.shapes.large)
                .background(ChipTone.NEUTRAL.container.copy(alpha = 0.45f))
                .padding(14.dp),
        ) {
            Text(
                text = "只收文件管理器自身删除的内容，条目保留 7 天，过期自动清理",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = { emptyFirst = true },
                enabled = !state.trashBusy,
            ) {
                Text("清空回收站")
            }
        }
        Spacer(Modifier.size(6.dp))
        when (val entries = state.trash) {
            is UiState.Loading -> LoadingState(message = "正在读取回收站")
            is UiState.Error -> ErrorState(message = "读取失败：${entries.message}")
            is UiState.Data -> {
                if (entries.value.isEmpty()) {
                    EmptyState(title = "回收站为空", message = "删除的文件会先落在这里")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, bottom = AbyssSpacing.XXXL,
                        ),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                    ) {
                        items(entries.value, key = { it.entryDir.absolutePath }) { entry ->
                            TrashItemRow(entry, controller)
                        }
                    }
                }
            }
        }
    }

    if (emptyFirst) {
        AlertDialog(
            onDismissRequest = { emptyFirst = false },
            title = { Text("确认清空", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "将彻底删除全部条目，恢复入口将随之消失",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        emptyFirst = false
                        emptySecond = true
                    },
                ) { Text("继续") }
            },
            dismissButton = {
                TextButton(onClick = { emptyFirst = false }) { Text("取消") }
            },
        )
    }
    if (emptySecond) {
        AlertDialog(
            onDismissRequest = { emptySecond = false },
            title = { Text("再次确认", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "此操作不可恢复，确定要彻底清空吗",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        emptySecond = false
                        controller.emptyTrash()
                    },
                ) { Text("确认清空") }
            },
            dismissButton = {
                TextButton(onClick = { emptySecond = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun TrashItemRow(entry: TrashRow, controller: FileMgrController) {
    var confirmPurge by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = trashSubtitle(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.isBroken) {
                StatusChip(text = "损坏条目", tone = ChipTone.WARN)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!entry.isBroken) {
                TextButton(
                    onClick = { controller.restoreTrash(entry) },
                    enabled = !entry.isBroken,
                ) { Text("恢复") }
            }
            TextButton(onClick = { confirmPurge = true }) { Text("彻底删除") }
        }
    }

    if (confirmPurge) {
        AlertDialog(
            onDismissRequest = { confirmPurge = false },
            title = { Text("彻底删除", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "该条目将被立即清除，不可恢复",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmPurge = false
                        controller.purgeTrash(entry)
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPurge = false }) { Text("取消") }
            },
        )
    }
}

private fun trashSubtitle(entry: TrashRow): String {
    val meta = entry.meta ?: return "元数据缺失（不能自动恢复，可人工处理）"
    val kind = when (meta.originKind) {
        ChannelKind.SAF.name -> "SAF"
        ChannelKind.SHELL.name -> "shell"
        ChannelKind.LOCAL.name -> "本应用"
        else -> meta.originKind
    }
    val time = SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(meta.deletedAtMs))
    return "$kind · ${entry.sizeLabel} · $time"
}
