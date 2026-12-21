package com.abyss.tools.feature.plugins

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.plugin.ExtensionEnvironment
import com.abyss.tools.core.plugin.ExtensionRegistry
import com.abyss.tools.core.plugin.PluginIndex
import com.abyss.tools.core.plugin.PluginIndexEntry

/**
 * 插件详情页的「扩展点」分区（Abyss Substratum M0 · N-SUB-001 FR-003 / AC-003 / AC-004）。
 *
 * 宿主在这里只消费 [ExtensionRegistry] 的仲裁结果 —— 不硬编码任何工具页。不可用的扩展点
 * **照常显示并给出人话原因**（禁止隐藏失败）；可用的扩展点由宿主经 [onOpen] 拉起。
 */
@Composable
internal fun ExtensionPointsSection(
    entry: PluginIndexEntry,
    index: PluginIndex,
    installedIds: Set<String>,
    onOpen: (ExtensionRegistry.Bound) -> Unit,
) {
    val own = remember(entry.id, index, installedIds) {
        val registry = ExtensionRegistry()
        val environment = ExtensionEnvironment.of(index, installedIds)
        registry.arbitrate(ExtensionEnvironment.declarations(index, installedIds), environment)
            .all
            .filter { it.provider.pluginId == entry.id }
    }
    if (own.isEmpty()) return

    InfoCard(title = "扩展点") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            own.forEach { bound ->
                val available = bound.status == ExtensionRegistry.Status.AVAILABLE
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bound.declaration.title.ifBlank { bound.declaration.provides },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (available) "可用 · ${bound.slot}" else bound.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (available) {
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(onClick = { onOpen(bound) }) { Text("打开") }
                    }
                }
            }
        }
    }
}
