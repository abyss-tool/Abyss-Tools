package com.abyss.tools.feature.filemgr

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState

/**
 * 单栏视图（FR-002：面包屑 + 前进 / 后退 / 上级；FR-009 栏内搜索；C2-1 列表 / 网格；
 * C2-2 长按进入选择模式）。双栏布局在 FileMgrScreen 里装配；本组件不知道自己是哪一栏。
 */
@Composable
internal fun PaneColumn(
    state: FileMgrState,
    controller: FileMgrController,
    paneIndex: Int,
    modifier: Modifier = Modifier,
) {
    val pane = state.panes[paneIndex]
    var searchOpen by remember { mutableStateOf(false) }
    val selecting = pane.selected.isNotEmpty()
    val options = state.viewOptions
    // 可见行 = 隐藏过滤 + 排序（纯函数，键变才重算）
    val visibleRows = remember(pane.rows, options) {
        options.visible((pane.rows as? UiState.Data)?.value.orEmpty())
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (paneIndex == state.activePane) {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.0f)
                },
            ),
    ) {
        if (selecting) {
            SelectionToolbar(
                state = state,
                controller = controller,
                paneIndex = paneIndex,
                visibleRows = visibleRows,
            )
        } else {
            PaneToolbar(
                controller = controller,
                paneIndex = paneIndex,
                searchOpen = searchOpen,
                onToggleSearch = { searchOpen = !searchOpen },
            )
        }
        if (searchOpen) {
            SearchBar(pane, controller, paneIndex) { searchOpen = false }
        }
        CrumbRow(pane, controller, paneIndex)
        pane.actionRow?.let { row ->
            FileActionsSheet(state, controller, paneIndex, row)
        }
        when (val hits = pane.searchHits) {
            null -> PaneList(state, controller, paneIndex, visibleRows)
            else -> SearchResults(hits, controller, paneIndex, pane)
        }
    }
}

@Composable
private fun PaneToolbar(
    controller: FileMgrController,
    paneIndex: Int,
    searchOpen: Boolean,
    onToggleSearch: () -> Unit,
) {
    val pane = controller.state.panes[paneIndex]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { controller.back(paneIndex) },
            enabled = pane.back.isNotEmpty(),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "后退",
                tint = if (pane.back.isEmpty()) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        IconButton(
            onClick = { controller.forward(paneIndex) },
            enabled = pane.forward.isNotEmpty(),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "前进",
                tint = if (pane.forward.isEmpty()) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        IconButton(onClick = { controller.up(paneIndex) }) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = "上级",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.weight(1f))
        // 「另一栏」用图标表达，为窄屏工具栏腾出空间
        IconButton(onClick = { controller.state.activePane = 1 - controller.state.activePane }) {
            Icon(
                imageVector = AbyssIcons.icon("swap"),
                contentDescription = "切换到另一栏",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = { controller.state.dialog = PendingDialog.NewFolder(paneIndex) }) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "新建目录",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = onToggleSearch) {
            Icon(
                imageVector = if (searchOpen) Icons.Filled.Clear else Icons.Filled.Search,
                contentDescription = if (searchOpen) "关闭搜索" else "搜索",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SearchBar(
    pane: PaneState,
    controller: FileMgrController,
    paneIndex: Int,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = pane.searchQuery,
            onValueChange = { pane.searchQuery = it },
            modifier = Modifier.weight(1f),
            singleLine = true,
            placeholder = {
                Text(
                    text = "按名称递归搜索（上限 500 条）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
        )
        TextButton(
            onClick = {
                if (pane.searchQuery.isBlank()) {
                    onClose()
                } else {
                    controller.runSearch(paneIndex)
                }
            },
        ) {
            Text(text = "搜索", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CrumbRow(
    pane: PaneState,
    controller: FileMgrController,
    paneIndex: Int,
) {
    val crumbs = pane.location.crumbs()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        crumbs.forEachIndexed { index, crumb ->
            TextButton(
                onClick = { controller.navigate(paneIndex, crumb.location) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = crumb.display,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (index == crumbs.lastIndex) FontWeight.Bold else FontWeight.Normal,
                    color = if (index == crumbs.lastIndex) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            if (index != crumbs.lastIndex) {
                Text(
                    text = "/",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PaneList(
    state: FileMgrState,
    controller: FileMgrController,
    paneIndex: Int,
    visibleRows: List<FsRow>,
) {
    val pane = state.panes[paneIndex]
    when (val rows = pane.rows) {
        is UiState.Loading -> Box(Modifier.fillMaxSize().padding(top = 24.dp)) {
            LoadingState(message = "正在读取目录")
        }
        is UiState.Error -> Box(Modifier.fillMaxSize().padding(top = 24.dp)) {
            ErrorState(
                message = "读取失败：${rows.message}",
                onRetry = { controller.refresh(paneIndex) },
            )
        }
        is UiState.Data -> {
            val hidden = state.viewOptions.hiddenCount(rows.value)
            when {
                rows.value.isEmpty() -> Box(Modifier.fillMaxSize().padding(top = 24.dp)) {
                    EmptyState(title = "空目录", message = "当前目录没有可见条目")
                }
                visibleRows.isEmpty() -> Box(Modifier.fillMaxSize().padding(top = 24.dp)) {
                    EmptyState(
                        title = "空目录",
                        message = "仅有 $hidden 个隐藏条目，可在「排序与显示」中开启显示",
                    )
                }
                state.viewOptions.viewMode == ViewMode.GRID -> PaneGrid(
                    rows = visibleRows,
                    state = state,
                    controller = controller,
                    paneIndex = paneIndex,
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 10.dp, end = 10.dp, bottom = 120.dp,
                    ),
                ) {
                    items(visibleRows, key = { it.ref }) { row ->
                        FsRowItem(row = row, paneIndex = paneIndex, state = state, controller = controller)
                    }
                }
            }
        }
    }
}

/** 列表行：类型图标 + 名称 + 「大小 · 修改日期」；选择模式下行首复选框、选中态高亮。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FsRowItem(
    row: FsRow,
    paneIndex: Int,
    state: FileMgrState,
    controller: FileMgrController,
) {
    val pane = state.panes[paneIndex]
    val selecting = pane.selected.isNotEmpty()
    val selected = row.ref in pane.selected
    val kind = FmTypes.kind(row)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                },
            )
            .combinedClickable(
                onClick = {
                    state.activePane = paneIndex
                    if (selecting) controller.toggleSelection(paneIndex, row) else controller.openRow(paneIndex, row)
                },
                onLongClick = {
                    state.activePane = paneIndex
                    controller.startSelection(paneIndex, row)
                },
            )
            .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            Checkbox(
                checked = selected,
                onCheckedChange = {
                    state.activePane = paneIndex
                    controller.toggleSelection(paneIndex, row)
                },
            )
            Spacer(Modifier.size(6.dp))
        }
        Icon(
            imageVector = AbyssIcons.icon(kind.iconKey),
            contentDescription = kind.label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(2.dp))
            Text(
                text = rowSubtitle(row),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!selecting) {
            IconButton(
                onClick = {
                    state.activePane = paneIndex
                    pane.actionRow = row
                },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "更多操作",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SearchResults(
    hits: UiState<List<FsSearchHit>>,
    controller: FileMgrController,
    paneIndex: Int,
    pane: PaneState,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "搜索结果（点击进入所在目录）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { pane.searchHits = null }) {
                Text(text = "返回列表", color = MaterialTheme.colorScheme.primary)
            }
        }
        when (hits) {
            is UiState.Loading -> LoadingState(message = "正在搜索")
            is UiState.Error -> ErrorState(message = "搜索失败：${hits.message}")
            is UiState.Data -> {
                if (hits.value.isEmpty()) {
                    EmptyState(title = "无匹配", message = "当前目录树下没有该名称")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 10.dp, end = 10.dp, bottom = 120.dp,
                        ),
                    ) {
                        items(hits.value, key = { it.path }) { hit ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.large)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .combinedClickableCompat { controller.openSearchHit(paneIndex, hit) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = AbyssIcons.icon(if (hit.isDir) "folder" else "open"),
                                    contentDescription = if (hit.isDir) "目录" else "文件",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.size(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = hit.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = hit.path,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit): Modifier =
    this.combinedClickable(onClick = onClick)

/** 副标题「大小 · 修改日期」（目录无大小时如实留「—」；shell 通道追加八进制权限）。 */
internal fun rowSubtitle(row: FsRow): String {
    val size = row.sizeBytes?.let { FsBytes.format(it) } ?: "—"
    val date = FmTypes.formatModified(row.modifiedMs)
    val extra = if (row.modeOctal != null) " · ${row.modeOctal}" else ""
    return "$size · $date$extra"
}
