@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.abyss.tools.feature.anur

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurRegistryEntry
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssStateBlock
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField
import kotlinx.coroutines.launch

/**
 * 模块仓库页签（FEAT-048 §8）：浏览官方注册表里的全部模块，安装 / 更新 / 打开。
 * 远端数据走 [UiState] 三态（骨架 / 人话错误 + 重试 / 列表）；被运行时策略拒收的条目
 * 只在末尾点名，不进可安装集合。列表上方是搜索框与分类筛选（纯函数 [AnurStoreFilter]），
 * 点卡片弹出详情（[AnurStoreDetailSheet]）；有可更新项时章节头给「全部更新」。
 * 搜索框下方是开发者入口（[AnurDeveloperLinks]：写一个模块 / 投稿我的模块）。
 * 文案纪律（UI-001）：短句、无句号长文案。
 */
@Composable
fun AnurStoreTab(
    store: AnurStoreRepository,
    onInstall: (AnurRegistryEntry) -> Unit,
    onOpenModule: (String) -> Unit,
    onUpdateAll: (List<AnurRegistryEntry>) -> Unit,
    onOpenUrl: (String) -> Unit,
    updatingAll: Boolean,
    bottomClearance: Dp,
) {
    val state by store.state.collectAsState()
    val busy by store.busy.collectAsState()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AnurStoreFilter.ALL) }
    var detail by remember { mutableStateOf<AnurStoreItem?>(null) }

    // 进入页签时拉一次索引（只在尚未加载 / 上次失败时；已加载的快照由刷新按钮触发更新）
    LaunchedEffect(Unit) {
        if (store.state.value !is UiState.Data) store.refresh()
    }

    AbyssStateBlock(
        uiState = state,
        onRetry = { scope.launch { store.refresh() } },
        modifier = Modifier.fillMaxSize(),
    ) { catalog ->
        val visible = remember(catalog, query, category) { AnurStoreFilter.apply(catalog.items, query, category) }
        val categories = remember(catalog) { AnurStoreFilter.categories(catalog.items) }
        // 刷新后原先选的分类没了（目录变化）→ 回到「全部」，不让用户停在一个看不见的空分类里
        LaunchedEffect(categories) { if (category != AnurStoreFilter.ALL && category !in categories) category = AnurStoreFilter.ALL }
        val updates = catalog.items.filter { it.updateAvailable }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = bottomClearance),
        ) {
            item {
                AbyssOutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    singleLine = true,
                    label = { Text("搜索模块、能力或作者") },
                    leadingIcon = { Icon(imageVector = Icons.Rounded.Search, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Search,
                    ),
                )
            }
            if (categories.size > 1) {
                item { CategoryChooser(categories = categories, selected = category, onSelect = { category = it }) }
            }
            // 开发者入口：教程与投稿表单都在 GitHub 上，App 只负责把人送过去（不内嵌网页、不代为提交）
            item {
                Row(modifier = Modifier.padding(start = 8.dp)) {
                    AnurDeveloperLinks.entries.forEach { (label, url) ->
                        TextButton(onClick = { onOpenUrl(url) }) { Text(label) }
                    }
                }
            }
            item {
                SectionHeader(
                    title = "模块仓库（${visible.size}）",
                    trailing = {
                        if (updates.size >= 2 && !updatingAll) {
                            TextButton(onClick = { onUpdateAll(updates.map { it.entry }) }) { Text("全部更新（${updates.size}）") }
                        }
                    },
                )
            }
            if (updatingAll) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) }
            }
            if (updates.isNotEmpty()) {
                item {
                    Text(
                        text = "${updates.size} 个模块可更新 · 仓库更新于 ${AnurStoreFilter.formatDate(catalog.generatedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            } else {
                item {
                    Text(
                        text = "仓库更新于 ${AnurStoreFilter.formatDate(catalog.generatedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            }
            if (catalog.items.isEmpty()) {
                item {
                    EmptyState(
                        title = "仓库里还没有可安装的模块",
                        message = "稍后点右上角「刷新」再试",
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            } else if (visible.isEmpty()) {
                item {
                    EmptyState(
                        title = "没有匹配的模块",
                        message = "换个关键词，或把分类切回「全部」",
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            items(visible, key = { it.entry.id }) { item ->
                StoreItemCard(
                    item = item,
                    downloading = busy == item.entry.id,
                    bundled = AnurBuiltinPins.assetNameFor(item.entry.download.sha256) != null,
                    onClick = { detail = item },
                    onInstall = { onInstall(item.entry) },
                    onOpen = { onOpenModule(item.entry.id) },
                )
            }
            if (catalog.rejected.isNotEmpty()) {
                item { SectionHeader(title = "已拒收（${catalog.rejected.size}）") }
                item {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        catalog.rejected.forEach { r ->
                            Text(
                                "· ${r.id}：${r.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        detail?.let { item ->
            AnurStoreDetailSheet(
                item = item,
                bundled = AnurBuiltinPins.assetNameFor(item.entry.download.sha256) != null,
                busy = busy == item.entry.id,
                onDismiss = { detail = null },
                onInstall = {
                    detail = null
                    onInstall(item.entry)
                },
                onOpen = {
                    detail = null
                    onOpenModule(item.entry.id)
                },
                onOpenUrl = onOpenUrl,
            )
        }
    }
}

/** 分类筛选：下拉弹层（#395 口径 —— 单选不摆一排 FilterChip）；只列当前目录里有的分类。 */
@Composable
private fun CategoryChooser(categories: List<String>, selected: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(AnurStoreFilter.ALL) + categories
    Column {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.padding(start = 8.dp),
        ) {
            Text("分类：${AnurStoreFilter.categoryLabel(selected)}")
            Icon(imageVector = Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(AnurStoreFilter.categoryLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    trailingIcon = { if (option == selected) StatusChip(text = "已选", tone = ChipTone.INFO) },
                )
            }
        }
    }
}

@Composable
private fun StoreItemCard(
    item: AnurStoreItem,
    downloading: Boolean,
    bundled: Boolean,
    onClick: () -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
) {
    val entry = item.entry
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (entry.official) {
                    StatusChip(text = if (entry.builtin) "内置" else "官方", tone = ChipTone.INFO)
                    Spacer(Modifier.width(6.dp))
                }
                StatusChip(text = riskLabel(entry.risk), tone = riskTone(entry.risk))
            }
            Text(
                entry.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp),
            )
            Text(
                "${entry.version} · ${entry.author.name} · ${AnurStoreFilter.categoryLabel(entry.category)}" +
                    if (bundled) " · 随包内置" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "能力：" + entry.capabilities.joinToString("，") { AnurRiskTags.summaryOf(it) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (downloading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                when {
                    !item.installed -> TextButton(onClick = onInstall, enabled = !downloading) {
                        Text(if (bundled) "安装（无需下载）" else "安装")
                    }
                    item.updateAvailable -> TextButton(onClick = onInstall, enabled = !downloading) {
                        Text("更新到 ${entry.version}")
                    }
                    else -> {
                        Text(
                            "已安装 ${item.installedVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                        TextButton(onClick = onOpen) { Text("打开") }
                    }
                }
            }
        }
    }
}

/** 风险文案与能力网关同一口径（L0 只读 / L1 可回滚 / L2 每次确认）。 */
internal fun riskLabel(risk: String): String = when (risk) {
    "L0" -> "L0 只读"
    "L1" -> "L1 可回滚"
    "L2" -> "L2 每次确认"
    else -> "L3 未知"
}

internal fun riskTone(risk: String): ChipTone = when (risk) {
    "L0" -> ChipTone.OK
    "L1" -> ChipTone.WARN
    "L2" -> ChipTone.ERROR
    else -> ChipTone.NEUTRAL
}
