package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.EvidenceSource

/**
 * P9 · 设备识别分区（N-DPR-001 0.5 FR-012 / FR-015）：逐行展示识别结果 + 证据来源标签。
 *
 * 展示纪律：系统声明值标「声明」、推导值标「推断」、实测值标「实测」、无证据标「未知」——
 * 不把声明值当硬件事实；root 线索只作说明，不代表任何授权事实；不参与放行判定。
 */
@Composable
fun DeviceIdentityRows(identity: DeviceIdentity) {
    for (row in DeviceIdentityTexts.rows(identity)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = row.value,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(4.dp))
                LabeledStatusChip(
                    text = DeviceIdentityTexts.sourceLabel(row.source),
                    tone = when (row.source) {
                        EvidenceSource.MEASURED -> ChipTone.OK
                        EvidenceSource.DECLARED -> ChipTone.INFO
                        EvidenceSource.INFERRED -> ChipTone.MAX
                        EvidenceSource.UNKNOWN -> ChipTone.NEUTRAL
                    },
                )
            }
        }
    }
}
