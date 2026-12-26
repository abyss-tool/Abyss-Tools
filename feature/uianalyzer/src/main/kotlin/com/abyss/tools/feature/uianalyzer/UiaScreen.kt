package com.abyss.tools.feature.uianalyzer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI 层级分析页（N-UIA-001 · uiautomator dump 快照）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - **快照语义**：dump 拉取「点刷新那一刻」的窗口层级，不做实时监听
 *    （零 AccessibilityService —— 合规红线）；
 *  - dump 期间本应用自己的窗口不在前台时才能拿到别的窗口 —— 快照是
 *    「按刷新时前台窗口」，切回来看到的常是桌面 / 上一屏，如实说明；
 *  - 树查看：可折叠节点 / 三通道标注（可点击 / 可滚动 / 已勾选）/ 搜索。
 */
@Composable
fun UiaScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shellAuthorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true

    var tree by remember { mutableStateOf<UiState<UiaCommands.UiaNode>?>(null) }
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        if (busy || !shellAuthorized) return
        busy = true
        scope.launch {
            try {
                val dump = gateway.exec(UiaCommands.dump()).getOrNull()
                if (dump == null || !dump.isSuccess) {
                    tree = UiState.Error(dump?.stderr?.takeIf { it.isNotBlank() }?.trim() ?: "dump 命令未成功")
                    return@launch
                }
                if (dump.stdout.length > UiaCommands.sizeLimit) {
                    tree = UiState.Error("层级 dump 超过体积上限（${UiaCommands.sizeLimit / 1024 / 1024} MiB），已拒绝")
                    return@launch
                }
                tree = withContext(Dispatchers.Default) {
                    UiaCommands.parse(dump.stdout).fold(
                        onSuccess = { UiState.Data(it) },
                        onFailure = { UiState.Error("解析失败：${it.message}") },
                    )
                }
            } finally {
                busy = false
            }
        }
    }

    // 页面离开尽力清理设备端残留（失败不报）
    DisposableEffect(shellAuthorized) {
        onDispose {
            if (shellAuthorized) {
                scope.launch { runCatching { gateway.exec(UiaCommands.cleanup()) } }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        UiaHeader(onBack)
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!shellAuthorized) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                shape = MaterialTheme.shapes.large,
                color = ChipTone.WARN.container,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LabeledStatusChip(text = "Shizuku shell 未授权", tone = ChipTone.WARN)
                    }
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "层级 dump 经 shell uid 执行，授权入口在仪表盘权限中心",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChipTone.WARN.content,
                    )
                }
            }
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "快照语义：dump 前台窗口那一刻的层级",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AssistChip(
                onClick = { refresh() },
                label = {
                    Text(
                        text = "刷新",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp),
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                placeholder = {
                    Text(
                        text = "按文本 / 描述 / id / 类名搜索",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            )
            Spacer(Modifier.size(8.dp))
            IconButton(onClick = { query = "" }) {
                Icon(Icons.Filled.Clear, contentDescription = "清空搜索")
            }
        }
        when (val state = tree) {
            null -> Box(Modifier.fillMaxSize()) {
                EmptyState(title = "尚未 dump", message = "点右上角刷新拉取当前窗口层级")
            }
            is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在拉取层级快照") }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                ErrorState(message = state.message, onRetry = { refresh() })
            }
            is UiState.Data -> {
                val root = state.value
                val hits = remember(query, root) { UiaCommands.search(root, query) }
                val total = remember(root) { UiaCommands.flatten(root).size }
                Text(
                    text = if (query.isBlank()) "共 $total 个节点" else "命中 ${hits.size} / $total 个节点",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                if (query.isNotBlank()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, bottom = 120.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(hits) { node ->
                            UiaRow(node = node, depth = 0, query = query)
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, bottom = 120.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item(key = "root-info") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                InfoRow(label = "根节点", value = root.className)
                                root.pkg?.let { InfoRow(label = "窗口包名", value = it) }
                                root.bounds?.let {
                                    InfoRow(label = "根边界", value = "${it.left},${it.top} → ${it.right},${it.bottom}")
                                }
                            }
                        }
                        items(root.children) { child ->
                            UiaTreeItem(
                                node = child,
                                path = "0-${child.index}",
                                depth = 0,
                                expanded = expanded,
                                onToggle = { path -> expanded = if (path in expanded) expanded - path else expanded + path },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UiaTreeItem(
    node: UiaCommands.UiaNode,
    path: String,
    depth: Int,
    expanded: Set<String>,
    onToggle: (String) -> Unit,
) {
    Column {
        UiaRow(
            node = node,
            depth = depth,
            query = "",
            modifier = Modifier.clickable(enabled = node.children.isNotEmpty()) { onToggle(path) },
            expandHint = node.children.isNotEmpty() && path !in expanded,
        )
        if (path in expanded) {
            node.children.forEach { child ->
                UiaTreeItem(
                    node = child,
                    path = "$path-${child.index}",
                    depth = depth + 1,
                    expanded = expanded,
                    onToggle = onToggle,
                )
            }
        }
    }
}

@Composable
private fun UiaRow(
    node: UiaCommands.UiaNode,
    depth: Int,
    query: String,
    modifier: Modifier = Modifier,
    expandHint: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = (depth * 12).dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = node.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(node.className)
                    node.resourceId?.let { append(" · $it") }
                    node.bounds?.let { append(" · ${it.width}×${it.height} @ (${it.left},${it.top})") }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (expandHint) {
            Text(
                text = "+${node.children.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (node.clickable) StatusChip(text = "可点击", tone = ChipTone.INFO)
        if (node.scrollable) StatusChip(text = "可滚动", tone = ChipTone.NEUTRAL)
        if (node.checked) StatusChip(text = "已勾选", tone = ChipTone.OK)
    }
}

@Composable
private fun UiaHeader(onBack: () -> Unit) {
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
            text = "UI 层级分析",
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回") }
        }
    }
}
