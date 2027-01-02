package com.abyss.tools.feature.disguise

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.toUiState
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 应用选择器的一行数据。 */
internal data class AppPickEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
)

/**
 * 目标应用选择对话框：PackageManager 已装应用列表 + 搜索（应用名 / 包名），
 * 勾选即加入目标白名单。列表经 [UiState] 三态呈现，加载中不显示假数据。
 *
 * 诚实边界：列表来自系统的包可见性规则；若系统未列出某应用，本页无法绕过。
 */
@Composable
internal fun AppPickerDialog(
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var state by remember { mutableStateOf<UiState<List<AppPickEntry>>>(UiState.Loading) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(retry) {
        state = UiState.Loading
        state = withContext(Dispatchers.IO) {
            runCatching { loadInstalledApps(context) }.toUiState()
        }
    }
    val entries = (state as? UiState.Data)?.value.orEmpty()
    val filtered = remember(entries, query) {
        val q = query.trim()
        if (q.isEmpty()) entries else entries.filter { it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择目标应用") },
        text = {
            Column {
                AbyssOutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("搜索应用名或包名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                when (val s = state) {
                    UiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        AbyssLoadingIndicator(modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "正在读取应用列表…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is UiState.Error -> Column {
                        Text(
                            text = "读取应用列表失败：${s.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ChipTone.ERROR.content,
                        )
                        TextButton(onClick = { retry++ }) { Text("重试") }
                    }
                    is UiState.Data -> if (filtered.isEmpty()) {
                        Text(
                            text = if (query.isBlank()) "未找到已安装的应用" else "没有匹配的应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                            items(filtered, key = { it.packageName }) { entry ->
                                AppPickRow(
                                    entry = entry,
                                    checked = entry.packageName in selected,
                                    onToggle = { onToggle(entry.packageName) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "列表来自系统包管理器，若因包可见性限制未列出某应用，本页无法绕过",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}

@Composable
private fun AppPickRow(entry: AppPickEntry, checked: Boolean, onToggle: () -> Unit) {
    HudListItem(
        headlineContent = {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = entry.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = { Checkbox(checked = checked, onCheckedChange = { onToggle() }) },
        trailingContent = {
            if (entry.isSystem) LabeledStatusChip(text = "系统应用", tone = ChipTone.NEUTRAL)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
    )
}

/**
 * 已装应用清单（Dispatchers.IO 一次性加载）。排除本应用自身（对自己注入没有意义）。
 * 单个包的 label 读取失败只丢该包（label 是官方文档明示可能抛异常的读取点），
 * 不拖垮整张列表。
 */
@Suppress("DEPRECATION") // getInstalledApplications(Int) 全版本可用；Flags 形态 API 33+ 才存在（与 shizukukit / sandbox 同款）
private fun loadInstalledApps(context: Context): List<AppPickEntry> {
    val pm = context.packageManager
    val self = context.packageName
    return pm.getInstalledApplications(0)
        .asSequence()
        .filter { it.packageName != self && it.packageName.isNotBlank() }
        .mapNotNull { info ->
            // 决策注释：坏包只跳过自己 —— loadLabel 可能抛异常，列表整体必须可用。
            runCatching {
                AppPickEntry(
                    packageName = info.packageName,
                    label = info.loadLabel(pm).toString(),
                    isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }.getOrNull()
        }
        .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
        .toList()
}
