package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.device.compose.VerdictTexts
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus

/**
 * U8 · 兼容性结果分区（N-DCP-001 FR-009 / N-RTB-001 FR-016 P3 部分 / QA-015 E 组）。
 *
 * 展示纪律（C-002 / C-005 / C-007 / C-014）：
 * - 只消费**组合层** verdict（§3.6 强制句②——禁止直读裁决器输出或档案声明状态）；
 * - 六状态徽章 + 证据链展开（命中规则逐条人话）+ 数据源标注；
 * - THEORETICAL 必标「理论适配，未实测」；UNTESTED 标注来源（后端未注册 / 本机未执行过）；
 * - UNKNOWN 无任何「强制尝试」入口；本分区无授权入口（P4 后端分区之前不设）；
 * - 三口径（ADR-023 D-7）：全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功。
 *
 * P5（FR-006）：数据源与时间直译档案链快照（来源层 / revision / 生成时间 /
 * 降级原因——本组件零推断）。
 */
@Composable
fun CompatCard(verdicts: List<CompatVerdict>, archiveSource: ArchiveSourceUi? = null) {
    KitCard {
        KitCardTitle("兼容性（设备 × 适配档案）")
        Spacer(Modifier.size(8.dp))
        if (verdicts.isEmpty()) {
            Text(
                text = "尚未探测（探测在途或未触发）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            for (v in verdicts) CompatVerdictBlock(v)
        }
        Spacer(Modifier.size(8.dp))
        val source = archiveSource
        Text(
            text = if (source == null) {
                "数据源：无档案（默认拒绝）"
            } else {
                buildString {
                    append("数据源：").append(source.label)
                    source.revision?.let { append(" · revision ").append(it) }
                    source.generatedAt?.let { append(" · 生成于 ").append(it.take(10)) }
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        source?.note?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(4.dp))
        Text(
            text = VerdictTexts.MOTTO,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 档案来源层快照（宿主直译链状态——feature 零链路直连，值类型承载）。 */
data class ArchiveSourceUi(
    val label: String,
    val revision: Int?,
    val generatedAt: String?,
    val note: String?,
)

@Composable
private fun CompatVerdictBlock(v: CompatVerdict) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        LabeledStatusChip(
            text = VerdictTexts.statusLabel(v.status),
            tone = CompatibilityStatusTone(v.status),
        )
        Text(
            text = v.matchedProfileId?.let { "档案 $it" } ?: "无匹配档案",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // THEORETICAL 强制标注（C-005）
    if (v.status == CompatibilityStatus.THEORETICAL) {
        Text(
            text = VerdictTexts.THEORETICAL_ANNOTATION,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
    }
    Spacer(Modifier.size(4.dp))
    Text(
        text = "证据链：",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    if (v.evidence.isEmpty()) {
        Text(
            text = "（无）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        for (e in v.evidence) {
            // UNKNOWN_REASON 的 detail 是代码（NO_PROFILE 等），翻译为人话；其余 detail 本就是人话
            val detail = if (e.rule == "UNKNOWN_REASON") VerdictTexts.unknownReasonText(e.detail) else e.detail
            val line = "· ${VerdictTexts.evidenceRuleLabel(e.rule)} · ${VerdictTexts.fieldLabel(e.field)}：$detail"
            Text(
                text = line,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.size(6.dp))
}

/** 兼容性六状态 → 徽章色调（N-DCP-001 §3 语义映射，展示专用）。 */
internal fun CompatibilityStatusTone(status: CompatibilityStatus): ChipTone = when (status) {
    CompatibilityStatus.VERIFIED -> ChipTone.OK
    CompatibilityStatus.THEORETICAL -> ChipTone.WARN
    CompatibilityStatus.UNTESTED -> ChipTone.NEUTRAL
    CompatibilityStatus.PATCHED -> ChipTone.INFO
    CompatibilityStatus.UNSUPPORTED -> ChipTone.ERROR
    CompatibilityStatus.UNKNOWN -> ChipTone.NEUTRAL
}
