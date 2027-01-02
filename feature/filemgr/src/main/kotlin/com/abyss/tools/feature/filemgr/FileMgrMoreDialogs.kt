package com.abyss.tools.feature.filemgr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

/**
 * C2 新增对话框（状态驱动）：批量删除 / 批量跨栏 / 同名冲突 / 解压 / 哈希结果 /
 * 哈希算法 / 修改权限 / 书签选色 / 选择「更多」/ 压缩目标。
 * 不支持项明示原因，不隐藏也不假装成功。
 */

@Composable
internal fun BatchDeleteDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.BatchDelete) {
    val shellDirs = dialog.rows.count { it.isDir && state.panes[dialog.pane].location is FsLocation.Shell }
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("删除到回收站", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(
                    text = "将 ${dialog.rows.size} 项移入回收站，7 天内可恢复，过期自动清理",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shellDirs > 0) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "其中 $shellDirs 个 shell 目录无法删除（shell 目录删除暂不提供，将按失败计）",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChipTone.WARN.content,
                    )
                }
                if (dialog.rows.size <= 6) {
                    Spacer(Modifier.size(6.dp))
                    dialog.rows.forEach { row ->
                        Text(
                            text = "· ${row.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    state.dialog = null
                    controller.batchDelete(dialog.pane, dialog.rows)
                },
            ) { Text("移入回收站") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

@Composable
internal fun BatchMoveCopyDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.BatchMoveCopy) {
    val target = state.panes[1 - dialog.fromPane].location
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = {
            Text(
                text = if (dialog.move) "移动 ${dialog.rows.size} 项到另一栏" else "复制 ${dialog.rows.size} 项到另一栏",
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column {
                Text(
                    text = if (dialog.move) {
                        "移动：逐项复制到目标并读回验证，再删除原件"
                    } else {
                        "复制：逐项在目标位置创建副本"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "目标已存在同名条目时逐个询问：覆盖 / 跳过 / 重命名（可应用到全部）",
                    style = MaterialTheme.typography.bodySmall,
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
                    controller.batchMoveCopyToOtherPane(dialog.fromPane, dialog.rows, dialog.move)
                },
            ) { Text(if (dialog.move) "移动" else "复制") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

/** 同名冲突裁决（控制器挂起等待；对话框外点击 = 取消整批）。 */
@Composable
internal fun ConflictDialog(controller: FileMgrController, dialog: PendingDialog.Conflict) {
    var applyAll by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { controller.answerConflict(ConflictChoice.CANCEL, applyToAll = false) },
        title = { Text("目标已存在同名条目", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(
                    text = dialog.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "覆盖 = 先删除目标旧条目再写入（读回验证）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { applyAll = !applyAll },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = applyAll, onCheckedChange = { applyAll = it })
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "应用到全部后续冲突",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { controller.answerConflict(ConflictChoice.OVERWRITE, applyAll) }) { Text("覆盖") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { controller.answerConflict(ConflictChoice.RENAME, applyAll) }) { Text("重命名") }
                TextButton(onClick = { controller.answerConflict(ConflictChoice.SKIP, applyAll) }) { Text("跳过") }
                TextButton(onClick = { controller.answerConflict(ConflictChoice.CANCEL, false) }) { Text("取消") }
            }
        },
    )
}

/** 解压目标（当前目录 / 另一栏 / 新建同名文件夹）+ 可选密码。 */
@Composable
internal fun ExtractDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.Extract) {
    var target by remember { mutableStateOf(ExtractTarget.CURRENT_DIR) }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("解压到…", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(
                    text = "来源：${dialog.row.name}（来源与解压总量上限 64 MiB）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
                ExtractTarget.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { target = option }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = target == option, onClick = { target = option })
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Spacer(Modifier.size(6.dp))
                AbyssOutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text("密码（加密包填写，可留空）", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    state.dialog = null
                    controller.extractRow(dialog.pane, dialog.row, target, password.takeIf { it.isNotEmpty() }?.toCharArray())
                },
            ) { Text("解压") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

@Composable
internal fun HashResultDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.HashResult) {
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = {
            Text(
                text = "${dialog.algoLabel} · ${dialog.title}",
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column {
                dialog.lines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    controller.copyToClipboard("abyss-filemgr-hash", dialog.lines.joinToString("\n"))
                    state.dialog = null
                },
            ) { Text("复制全部") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("关闭") }
        },
    )
}

@Composable
internal fun HashAlgoDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.HashAlgo) {
    val files = dialog.rows.filterNot { it.isDir }
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("计算哈希", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                if (files.isEmpty()) {
                    Text(
                        text = "所选均为目录，不计算哈希（请只选文件）",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "对 ${files.size} 个文件计算（单文件上限 64 MiB，超限如实拒绝）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HashAlgo.entries.forEach { algo ->
                        ActionLabel(algo.label) {
                            state.dialog = null
                            controller.hashRows(dialog.pane, files, algo)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.dialog = null }) { Text("关闭") }
        },
    )
}

@Composable
internal fun ChmodDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.Chmod) {
    var mode by remember { mutableStateOf(dialog.row.modeOctal ?: "644") }
    val valid = FmTypes.isOctal(mode.trim())
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("修改权限", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                InfoRow(label = "名称", value = dialog.row.name)
                InfoRow(label = "当前权限", value = dialog.row.modeOctal?.let { "octal $it" } ?: "未知（stat 未读到）")
                AbyssOutlinedTextField(
                    value = mode,
                    onValueChange = { input -> mode = input.filter { it in '0'..'7' }.take(4) },
                    singleLine = true,
                    label = { Text("新权限（如 644 / 755）", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    isError = !valid,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "执行后用 stat 读回校验，不一致自动回滚",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    state.dialog = null
                    controller.chmodRow(dialog.pane, dialog.row, mode)
                },
            ) { Text("修改") }
        },
        dismissButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

@Composable
internal fun BookmarkColorDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.BookmarkColor) {
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("收藏当前目录", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(
                    text = "选择色点：${locationLabel(dialog.loc)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BookmarkPalette.TONES.forEachIndexed { index, tone ->
                        IconButton(onClick = {
                            state.dialog = null
                            controller.addBookmark(dialog.loc, index)
                        }) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(tone.content),
                            )
                        }
                    }
                }
            }
        },
        // M3 AlertDialog 的 confirmButton 为必填：这里承载「取消」
        confirmButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

/** 选择模式「更多」：复制路径 / 计算哈希；仅选一项时追加重命名 / 属性 / 打开方式 / 解压 / 改权限。 */
@Composable
internal fun SelectionMoreSheet(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.SelectionMore) {
    val pane = state.panes[dialog.pane]
    val rows = controller.selectedRows(dialog.pane)
    val single = rows.singleOrNull()
    val chmodAllowed = single != null &&
        pane.location is FsLocation.Shell &&
        state.shellAvailable &&
        WriteGuard.decide(single.ref) is WriteGuard.Decision.Allowed
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("更多操作", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                ActionLabel("复制路径（${rows.size} 条）") {
                    state.dialog = null
                    controller.copyPaths(dialog.pane, rows)
                }
                ActionLabel("计算哈希") {
                    state.dialog = PendingDialog.HashAlgo(dialog.pane, rows)
                }
                if (single != null) {
                    ActionLabel("重命名") { state.dialog = PendingDialog.Rename(dialog.pane, single) }
                    ActionLabel("属性") { state.dialog = PendingDialog.Properties(dialog.pane, single) }
                    if (!single.isDir) {
                        ActionLabel("打开方式") {
                            state.dialog = null
                            controller.openWith(dialog.pane, single)
                        }
                        if (FileMgrArchive.sniff(single.name) != null) {
                            ActionLabel("解压到…") { state.dialog = PendingDialog.Extract(dialog.pane, single) }
                        }
                    }
                    if (chmodAllowed) {
                        ActionLabel("修改权限") { state.dialog = PendingDialog.Chmod(dialog.pane, single) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.dialog = null }) { Text("关闭") }
        },
    )
}

/**
 * 压缩目标：当前目录 / 另一栏。SAF 目标经系统「保存到」选择器（CreateDocument）
 * 承接 —— 选择器返回前对话框保持打开，待处理目标不丢失。
 */
@Composable
internal fun ZipTargetDialog(state: FileMgrState, controller: FileMgrController, dialog: PendingDialog.ZipTarget) {
    val paneLoc = state.panes[dialog.pane].location
    val otherLoc = state.panes[1 - dialog.pane].location
    val zipName = FmTypes.suggestZipName(dialog.rows, parentNameOf(paneLoc))
    var pendingTarget by remember { mutableStateOf<FsLocation?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val target = pendingTarget
        pendingTarget = null
        if (uri != null && target != null) {
            state.dialog = null
            controller.createZipFromRows(dialog.pane, dialog.rows, target, zipName, uri)
        }
    }

    fun start(target: FsLocation) {
        if (target is FsLocation.Saf) {
            pendingTarget = target
            saver.launch(zipName)
        } else {
            state.dialog = null
            controller.createZipFromRows(dialog.pane, dialog.rows, target, zipName)
        }
    }

    val shellSourceDirs = dialog.rows.count { it.isDir && paneLoc is FsLocation.Shell }
    AlertDialog(
        onDismissRequest = { state.dialog = null },
        title = { Text("压缩为 ZIP", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                Text(
                    text = "将 ${dialog.rows.size} 项打包为 $zipName（来源总大小上限 64 MiB）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (shellSourceDirs > 0) {
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "shell 来源的目录不参与打包（目录递归读取暂不支持，将整项拒绝）",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChipTone.WARN.content,
                    )
                }
                Spacer(Modifier.size(6.dp))
                ActionLabel("保存到当前目录：${locationLabel(paneLoc)}") { start(paneLoc) }
                ActionLabel("保存到另一栏：${locationLabel(otherLoc)}") { start(otherLoc) }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.dialog = null }) { Text("取消") }
        },
    )
}

private fun parentNameOf(loc: FsLocation): String? = when (loc) {
    is FsLocation.Saf -> loc.segments.lastOrNull()
    is FsLocation.Shell -> FmTypes.lastSegment(loc.path).takeIf { loc.path != "/" }
    is FsLocation.Local -> FmTypes.lastSegment(loc.dir).takeIf { loc.dir != loc.rootPath }
}
