package com.abyss.tools.feature.filemgr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Button
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.rememberSheetHideExit
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet

/**
 * 「排序与显示」底部弹层（C2-1）：视图（列表 / 网格）、排序键、升降序、文件夹优先、
 * 显示隐藏文件。每次改动立即落盘（controller.applyViewOptions 持久化）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewOptionsSheet(state: FileMgrState, controller: FileMgrController) {
    val sheetState = rememberModalBottomSheetState()
    // 先播 M3 隐场动画再置空开关，弹层不瞬移消失（仓库 Dashboard 同款）
    val close = rememberSheetHideExit(sheetState) { state.showViewOptions = false }
    val options = state.viewOptions

    HudModalBottomSheet(
        onDismissRequest = { state.showViewOptions = false },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "排序与显示",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.size(12.dp))

            SheetLabel("视图")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ViewMode.entries.forEach { mode ->
                    FilterChip(
                        selected = options.viewMode == mode,
                        onClick = { controller.applyViewOptions(options.copy(viewMode = mode)) },
                        label = { Text(text = mode.label) },
                    )
                }
            }
            Spacer(Modifier.size(10.dp))

            SheetLabel("排序方式")
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SortKey.entries.forEach { key ->
                    FilterChip(
                        selected = options.sortKey == key,
                        onClick = { controller.applyViewOptions(options.copy(sortKey = key)) },
                        label = { Text(text = ViewOptions.sortLabel(key)) },
                    )
                }
            }
            Spacer(Modifier.size(10.dp))

            SheetLabel("顺序")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !options.sortDesc,
                    onClick = { controller.applyViewOptions(options.copy(sortDesc = false)) },
                    label = { Text(text = "升序") },
                )
                FilterChip(
                    selected = options.sortDesc,
                    onClick = { controller.applyViewOptions(options.copy(sortDesc = true)) },
                    label = { Text(text = "降序") },
                )
            }
            Spacer(Modifier.size(10.dp))

            ToggleRow(
                label = "文件夹优先",
                hint = "目录始终排在文件之前",
                checked = options.foldersFirst,
                onCheckedChange = { controller.applyViewOptions(options.copy(foldersFirst = it)) },
            )
            ToggleRow(
                label = "显示隐藏文件",
                hint = "显示以「.」开头的条目",
                checked = options.showHidden,
                onCheckedChange = { controller.applyViewOptions(options.copy(showHidden = it)) },
            )
            Spacer(Modifier.size(12.dp))
            Button(onClick = close, modifier = Modifier.fillMaxWidth()) {
                Text(text = "完成")
            }
        }
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 整行可点的开关行（复选框 + 标题 + 说明）。 */
@Composable
private fun ToggleRow(label: String, hint: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.size(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
