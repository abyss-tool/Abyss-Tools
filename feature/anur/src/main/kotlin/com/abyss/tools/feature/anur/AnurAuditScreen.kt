@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.abyss.tools.feature.anur
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.anur.AnurCapabilities
import com.abyss.tools.core.anur.AnurRisk
import com.abyss.tools.core.anur.AnurTriggerPresets
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnurAuditScreen(
    registry: AnurRegistry,
    onBack: () -> Unit,
) {
    // 三份数据各带版本号：页面开着时有新调用、新连线、新回滚票，列表当场跟着变
    val auditVersion by registry.audit.version.collectAsState()
    val busVersion by registry.bus.version.collectAsState()
    val revertVersion by registry.reverts.version.collectAsState()
    val entries = remember(auditVersion) { registry.audit.entries() }
    val links = remember(busVersion) { registry.bus.links() }
    val tickets = remember(revertVersion) { registry.reverts.all() }
    var filter by remember { mutableStateOf(AnurAuditFilter.ALL) }
    var confirmClear by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val shown = remember(entries, filter) { entries.filter(filter::matches) }
    val denied = entries.count { !it.decision.allowed }

    // 流水导出为制表符分隔文本（SAF 选保存位置，表格软件可直接打开）
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = registry.audit.exportText()
        scope.launch(Dispatchers.IO) {
            val written = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
            }.isSuccess
            note = if (written) "流水已导出" else "流水导出失败"
        }
    }
    /** 不等到期，现在就把全部待恢复的系统修改恢复回去。 */
    val restoreAll: () -> Unit = {
        restoreBusy = true
        scope.launch(Dispatchers.IO) {
            val count = registry.repository.restoreAll()
            restoreBusy = false
            note = if (count > 0) "已恢复 $count 项修改" else "没有恢复成功：确认 Shizuku 已连接后重试"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("审计与接线台", color = MaterialTheme.colorScheme.onSurface) },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
                actions = {
                    TextButton(onClick = { export.launch("anur-audit.tsv") }, enabled = entries.isNotEmpty()) { Text("导出") }
                    TextButton(onClick = { confirmClear = true }, enabled = entries.isNotEmpty()) { Text("清空") }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item { SectionHeader(title = "能力流水（${entries.size} 条${if (denied > 0) "，$denied 条被拒" else ""}）") }
            item {
                // GH #393：审计过滤由单选 FilterChip 平铺收敛为 M3 分段按钮
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    AnurAuditFilter.entries.forEachIndexed { index, option ->
                        HudSegmentedButton(
                            selected = filter == option,
                            onClick = { filter = option },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = AnurAuditFilter.entries.size,
                            ),
                            label = {
                                Text(
                                    text = option.label,
                                    style = if (filter == option) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                                )
                            },
                        )
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        if (entries.isEmpty()) "还没有调用记录" else "没有这一类的调用记录",
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // 流水没有稳定的身份（同一毫秒同一标签可能连着好几条），所以不设 key，按位置复用
            items(shown) { entry ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            formatTime(entry.atMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(entry.moduleId, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text(entry.tag, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            entry.decision.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (entry.decision.allowed) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                    val meta = listOfNotNull(
                        entry.argSummary.takeIf { it.isNotBlank() },
                        entry.provider?.label,
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    entry.detail.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { SectionHeader(title = "总线连线（${links.size}）") }
            if (links.isEmpty()) {
                item { Text("还没有事件流", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(links, key = { it.event }) { link ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Text(link.event, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        (if (link.publishers.isEmpty()) "无发布方" else link.publishers.joinToString("，")) +
                            " → " +
                            (if (link.subscribers.isEmpty()) "无订阅方" else link.subscribers.joinToString("，")) +
                            if (link.dangling) "（虚线）" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionHeader(
                    title = "待恢复（${tickets.size}）",
                    trailing = if (tickets.isEmpty()) null else {
                        { TextButton(onClick = restoreAll, enabled = !restoreBusy) { Text("全部恢复") } }
                    },
                )
            }
            if (tickets.isEmpty()) {
                item { Text("没有待恢复的修改", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(tickets, key = { it.id }) { ticket ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                    Text("${ticket.kindLabel} · ${ticket.moduleId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        ticket.restoreCommands.joinToString("；"),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // N-ANG-001：触发器预设库（点击复制 broadcast:… 字符串，供模块清单接线参考）。
            item { SectionHeader(title = "触发器预设（${AnurTriggerPresets.all.size}）") }
            items(AnurTriggerPresets.all, key = { "preset:" + it.id }) { preset ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            clipboard.setText(AnnotatedString(preset.trigger))
                            note = "已复制触发器：" + preset.trigger
                        }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(preset.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(preset.trigger, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                    Text(preset.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (note != null) {
        AlertDialog(
            onDismissRequest = { note = null },
            confirmButton = { TextButton(onClick = { note = null }) { Text("知道了") } },
            text = { Text(note ?: "") },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空能力流水") },
            text = { Text("只清这 ${entries.size} 条调用记录，待恢复的修改不受影响") },
            confirmButton = {
                TextButton(onClick = {
                    registry.audit.clear()
                    confirmClear = false
                }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } },
        )
    }
}

internal fun formatTime(ms: Long): String =
    runCatching { DateTimeFormatter.ofPattern("MM-dd HH:mm:ss").withZone(java.time.ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms)) }
        .getOrDefault(ms.toString())

/** UI 侧能力风险小抄（展示用，裁决仍在网关）。 */
object AnurRiskTags {

    fun isL1(tag: String): Boolean =
        com.abyss.tools.core.anur.AnurCapabilities.byRisk(AnurRisk.L1).any { it.tag == tag }

    fun summaryOf(tag: String): String =
        com.abyss.tools.core.anur.AnurCapabilities.find(tag)?.summary ?: "宿主未实现"

    fun riskLabel(tag: String): String = when (com.abyss.tools.core.anur.AnurCapabilities.find(tag)?.risk) {
        AnurRisk.L0 -> "L0 只读"
        AnurRisk.L1 -> "L1 写 · 自动回滚"
        AnurRisk.L2 -> "L2 敏感 · 每次确认"
        AnurRisk.L3 -> "L3 禁用"
        null -> "宿主未实现"
    }
}
