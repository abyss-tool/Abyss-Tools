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
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurRegistryEntry
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.AbyssStateBlock
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import kotlinx.coroutines.launch

/**
 * 模块仓库页签（FEAT-048 §7 在线仓库）：浏览官方注册表里的全部模块，安装 / 更新 / 打开。
 * 远端数据走 [UiState] 三态（骨架 / 人话错误 + 重试 / 列表）；被运行时策略拒收的条目
 * 只在末尾点名，不进可安装集合。文案纪律（UI-001）：短句、无句号长文案。
 */
@Composable
fun AnurStoreTab(
    store: AnurStoreRepository,
    onInstall: (AnurRegistryEntry) -> Unit,
    onOpenModule: (String) -> Unit,
    bottomClearance: Dp,
) {
    val state by store.state.collectAsState()
    val busy by store.busy.collectAsState()
    val scope = rememberCoroutineScope()

    // 进入页签时拉一次索引（只在尚未加载 / 上次失败时；已加载的快照由刷新按钮触发更新）
    LaunchedEffect(Unit) {
        if (store.state.value !is UiState.Data) store.refresh()
    }

    AbyssStateBlock(
        uiState = state,
        onRetry = { scope.launch { store.refresh() } },
        modifier = Modifier.fillMaxSize(),
    ) { catalog ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = bottomClearance),
        ) {
            item { SectionHeader(title = "模块仓库（${catalog.items.size}）") }
            if (catalog.items.isEmpty()) {
                item {
                    Text(
                        "仓库里还没有可安装的模块",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            items(catalog.items, key = { it.entry.id }) { item ->
                StoreItemCard(
                    item = item,
                    downloading = busy == item.entry.id,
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
    }
}

@Composable
private fun StoreItemCard(
    item: AnurStoreItem,
    downloading: Boolean,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
) {
    val entry = item.entry
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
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
                "${entry.version} · ${entry.author.name} · ${entry.category}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                "能力：" + entry.capabilities.joinToString("，"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (downloading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                when {
                    !item.installed -> TextButton(onClick = onInstall, enabled = !downloading) { Text("安装") }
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
