@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.abyss.tools.feature.anur

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.rememberSheetHideExit
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet

/**
 * 仓库条目的详情弹层（FEAT-048 §8）：安装前看清「是谁签的、能做什么、从哪来」。
 * 说明全文、每项能力的人话解释与风险等级、作者、来源与主页、包体大小、发布日期、所需宿主版本，
 * 底部是安装 / 更新 / 打开。文案纪律（UI-001）：短句、无句号长文案。
 */
@Composable
internal fun AnurStoreDetailSheet(
    item: AnurStoreItem,
    bundled: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // 先播 M3 隐场动画再关弹层，不瞬移消失（文件管理器「排序与显示」同款）
    val close = rememberSheetHideExit(sheetState, onDismiss)
    val entry = item.entry
    HudModalBottomSheet(onDismissRequest = close, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (entry.official) StatusChip(text = if (entry.builtin) "内置" else "官方", tone = ChipTone.INFO)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusChip(text = "v${entry.version}", tone = ChipTone.NEUTRAL)
                StatusChip(text = riskLabel(entry.risk), tone = riskTone(entry.risk))
                StatusChip(text = AnurStoreFilter.categoryLabel(entry.category), tone = ChipTone.NEUTRAL)
            }
            Spacer(Modifier.height(12.dp))
            Text(text = entry.summary, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            val description = entry.description
            if (!description.isNullOrBlank() && description != entry.summary) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            InfoRow(label = "作者", value = entry.author.name)
            InfoRow(label = "包体", value = AnurStoreFilter.formatSize(entry.download.sizeBytes) + if (bundled) " · 随包内置" else "")
            InfoRow(label = "发布", value = AnurStoreFilter.formatDate(entry.publishedAt))
            InfoRow(label = "需要宿主", value = "≥ ${entry.minApp}")
            if (item.installedVersion != null) {
                InfoRow(label = "本机版本", value = item.installedVersion + if (item.updateAvailable) "（可更新）" else "（已是最新）")
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onOpenUrl(entry.source) }) { Text("源码") }
                entry.homepage?.let { url -> TextButton(onClick = { onOpenUrl(url) }) { Text("主页") } }
            }
            SectionHeader(title = "能力（${entry.capabilities.size}）")
            entry.capabilities.forEach { tag ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = AnurRiskTags.summaryOf(tag),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusChip(text = AnurRiskTags.riskLabel(tag), tone = capabilityTone(tag))
                }
            }
            if (entry.risk != "L0") {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (entry.risk == "L2") "敏感操作每次执行都会请你确认" else "对系统的修改会在时限内自动恢复",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Button(
                    onClick = if (item.installed && !item.updateAvailable) onOpen else onInstall,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            !item.installed -> if (bundled) "安装（无需下载）" else "安装"
                            item.updateAvailable -> "更新到 ${entry.version}"
                            else -> "打开"
                        },
                    )
                }
            }
        }
    }
}

/** 能力行的风险色：与 [riskTone] 同一语义（只读 / 可回滚 / 每次确认）。 */
internal fun capabilityTone(tag: String): ChipTone = when (com.abyss.tools.core.anur.AnurCapabilities.find(tag)?.risk) {
    com.abyss.tools.core.anur.AnurRisk.L0 -> ChipTone.OK
    com.abyss.tools.core.anur.AnurRisk.L1 -> ChipTone.WARN
    com.abyss.tools.core.anur.AnurRisk.L2 -> ChipTone.ERROR
    else -> ChipTone.NEUTRAL
}
