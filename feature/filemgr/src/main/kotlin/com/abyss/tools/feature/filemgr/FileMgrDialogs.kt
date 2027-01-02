package com.abyss.tools.feature.filemgr

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

/**
 * 文件管理器既有对话框（新建 / 重命名 / 删除 / 跨栏 / 属性 / 行动作面板）；
 * C2 新增对话框见 FileMgrMoreDialogs.kt。
 */

/** 行动作面板（行尾「更多操作」按钮弹出；shell 目录删除缺位明示，不藏按钮）。 */
@Composable
internal fun FileActionsSheet(
    state: FileMgrState,
    controller: FileMgrController,
    paneIndex: Int,
    row: FsRow,
) {
    val pane = state.panes[paneIndex]
    val isShellDir = row.isDir && pane.location is FsLocation.Shell
    val canExtract = !row.isDir && FileMgrArchive.sniff(row.name) != null
    AlertDialog(
        onDismissRequest = { pane.actionRow = null },
        title = {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column {
                ActionLabel(if (row.isDir) "进入目录" else "预览") {
                    pane.actionRow = null
                    controller.openRow(paneIndex, row)
                }
                if (!row.isDir) {
                    ActionLabel("打开方式") {
                        pane.actionRow = null
                        controller.openWith(paneIndex, row)
                    }
                }
                ActionLabel("分享") {
                    pane.actionRow = null
                    controller.shareRow(paneIndex, row)
                }
                if (canExtract) {
                    ActionLabel("解压到…") {
                        pane.actionRow = null
                        state.dialog = PendingDialog.Extract(paneIndex, row)
                    }
                }
                ActionLabel("复制到另一栏") {
                    pane.actionRow = null
                    state.dialog = PendingDialog.MoveCopy(paneIndex, row, move = false)
                }
                ActionLabel("移动到另一栏") {
                    pane.actionRow = null
                    state.dialog = PendingDialog.MoveCopy(paneIndex, row, move = true)
                }
                ActionLabel("重命名") {
                    pane.actionRow = null
                    state.dialog = PendingDialog.Rename(paneIndex, row)
                }
                ActionLabel("复制路径") {
                    pane.actionRow = null
                    controller.copyPaths(paneIndex, listOf(row))
                }
                ActionLabel("多选") {
                    pane.actionRow = null
                    controller.startSelection(paneIndex, row)
                }
                ActionLabel("属性") {
                    pane.actionRow = null
                    state.dialog = PendingDialog.Properties(paneIndex, row)
                }
                if (isShellDir) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "shell 目录删除暂不提供（回收站目录载荷待后续批次）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ActionLabel("删除（入回收站）") {
                        pane.actionRow = null
                        state.dialog = PendingDialog.Delete(paneIndex, row)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { pane.actionRow = null }) { Text("关闭") }
        },
    )
}

@Composable
internal fun ActionLabel(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun NewFolderDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.NewFolder) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("新建目录", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            AbyssOutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = {
                    Text("目录名", color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    state.dialog = null
                    controller.createFolder(dialog.pane, name.trim())
                },
            ) { Text("新建") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

@Composable
internal fun RenameDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.Rename) {
    var name by remember { mutableStateOf(dialog.row.name) }
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("重命名", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            AbyssOutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = {
                    Text("新名称", color = MaterialTheme.colorScheme.onSurfaceVariant)
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    state.dialog = null
                    controller.renameRow(dialog.pane, dialog.row, name.trim())
                },
            ) { Text("确认") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

@Composable
internal fun DeleteDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.Delete) {
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("删除到回收站", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Text(
                text = "将移入回收站，7 天内可恢复，过期自动清理" +
                    if (dialog.row.isDir) "（目录将整树拷贝）" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    state.dialog = null
                    controller.deleteRow(dialog.pane, dialog.row)
                },
            ) { Text("移入回收站") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

@Composable
internal fun MoveCopyDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.MoveCopy) {
    val target = state.panes[1 - dialog.fromPane].location
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text(if (dialog.move) "移动到另一栏" else "复制到另一栏", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(
                    text = if (dialog.move) "移动：先复制到目标并读回验证，再删除原件" else "复制：在目标位置创建副本（不覆盖同名）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "目标：${locationLabel(target)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    state.dialog = null
                    controller.moveCopyToOtherPane(dialog.fromPane, dialog.row, dialog.move)
                },
            ) { Text(if (dialog.move) "移动" else "复制") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

/**
 * 属性对话框（C2-5 增强）：名称 / 类型 / 大小 / 修改时间 / 权限（有则显示）/ 路径；
 * 动作：复制路径、打开方式（文件）、修改权限（仅 shell 通道且 WriteGuard 允许）。
 */
@Composable
internal fun PropertiesDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.Properties) {
    val row = dialog.row
    val pane = state.panes[dialog.pane]
    val chmodAllowed = pane.location is FsLocation.Shell &&
        state.shellAvailable &&
        WriteGuard.decide(row.ref) is WriteGuard.Decision.Allowed
    val path = controller.displayPath(dialog.pane, row)
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("属性", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                InfoRow(label = "名称", value = row.name)
                InfoRow(label = "类型", value = FmTypes.kind(row).label + " · " + row.kind.label)
                InfoRow(
                    label = "大小",
                    value = when {
                        row.isDir -> "目录（不统计）"
                        row.sizeBytes != null -> FsBytes.format(row.sizeBytes) + "（${row.sizeBytes} 字节）"
                        else -> "未知"
                    },
                )
                InfoRow(label = "修改时间", value = FmTypes.formatModified(row.modifiedMs))
                InfoRow(
                    label = "权限",
                    value = row.modeOctal?.let { "octal $it" } ?: "不提供（${row.kind.label}）",
                )
                InfoRow(label = "路径", value = path)
                Spacer(Modifier.size(6.dp))
                ActionLabel("复制路径") {
                    state.dialog = null
                    controller.copyPaths(dialog.pane, listOf(row))
                }
                if (!row.isDir) {
                    ActionLabel("打开方式") {
                        state.dialog = null
                        controller.openWith(dialog.pane, row)
                    }
                }
                if (chmodAllowed) {
                    ActionLabel("修改权限") {
                        state.dialog = PendingDialog.Chmod(dialog.pane, row)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.dialog = null }) { Text("关闭") }
        },
    )
}
