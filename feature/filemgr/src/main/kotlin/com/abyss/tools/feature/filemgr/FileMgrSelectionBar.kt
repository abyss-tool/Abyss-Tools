package com.abyss.tools.feature.filemgr

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssIcons

/**
 * 选择模式顶部操作栏（C2-2）：已选数量 / 全选 / 复制到另一栏 / 移动到另一栏 / 删除 /
 * 分享 / 压缩为 ZIP / 更多。窄栏可横向滚动。
 */
@Composable
internal fun SelectionToolbar(
    state: FileMgrState,
    controller: FileMgrController,
    paneIndex: Int,
    visibleRows: List<FsRow>,
) {
    val pane = state.panes[paneIndex]
    val rows = controller.selectedRows(paneIndex)
    val allSelected = visibleRows.isNotEmpty() && pane.selected.containsAll(visibleRows.map { it.ref })
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { controller.clearSelection(paneIndex) }) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "退出选择",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = "已选 ${pane.selected.size}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        TextButton(onClick = { controller.selectAll(paneIndex, visibleRows) }) {
            Text(
                text = if (allSelected) "取消全选" else "全选",
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.size(4.dp))
        SelectionAction(icon = AbyssIcons.icon("copy"), label = "复制到另一栏", enabled = rows.isNotEmpty()) {
            state.dialog = PendingDialog.BatchMoveCopy(paneIndex, rows, move = false)
        }
        SelectionAction(icon = AbyssIcons.icon("cut"), label = "移动到另一栏", enabled = rows.isNotEmpty()) {
            state.dialog = PendingDialog.BatchMoveCopy(paneIndex, rows, move = true)
        }
        SelectionAction(icon = Icons.Filled.Delete, label = "删除", enabled = rows.isNotEmpty()) {
            state.dialog = PendingDialog.BatchDelete(paneIndex, rows)
        }
        SelectionAction(icon = Icons.Filled.Share, label = "分享", enabled = rows.isNotEmpty()) {
            controller.batchShare(paneIndex, rows)
        }
        SelectionAction(icon = AbyssIcons.icon("folder_zip"), label = "压缩为 ZIP", enabled = rows.isNotEmpty()) {
            state.dialog = PendingDialog.ZipTarget(paneIndex, rows)
        }
        SelectionAction(icon = Icons.Filled.MoreVert, label = "更多", enabled = true) {
            state.dialog = PendingDialog.SelectionMore(paneIndex)
        }
    }
}

@Composable
private fun SelectionAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        )
    }
}
