package com.abyss.tools.feature.shizukukit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.device.model.DeviceProfile

/**
 * U8 · 设备环境检测分区（N-DPR-001 FR-008 / N-RTB-001 FR-016 P3 部分）。
 *
 * 展示纪律（B-002 / AC-002）：特权字段读数缺失如实展示人话降级原因
 * （「需授权后可读」），**无默认值伪装**；`bootloaderLocked` 是系统属性读数
 * 推断（线索），非硬件证明（P1 澄清句）；不完整读数**不**展示为「设备不支持」。
 * 本分区只读不取权——探测通道复用宿主已授权的归墟会话。
 */
@Composable
fun DeviceEnvironmentCard(
    profile: DeviceProfile?,
    channelNote: String?,
    onReprobe: () -> Unit,
) {
    KitCard {
        KitCardTitle("设备环境检测")
        Spacer(Modifier.size(8.dp))
        if (profile == null) {
            Text(
                text = "尚未探测（探测在途或未触发）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            DeviceReadoutRows(profile)
            Spacer(Modifier.size(8.dp))
            Text(
                text = "设备识别（证据来源）",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            DeviceIdentityRows(profile.identity)
            channelNote?.let { note ->
                Spacer(Modifier.size(8.dp))
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (profile.fieldNotes.isNotEmpty()) {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "读数说明：",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                for ((field, note) in profile.fieldNotes) {
                    Text(
                        text = "· $field：$note",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(onClick = onReprobe) { Text("重新探测") }
    }
}

@Composable
private fun DeviceReadoutRows(p: DeviceProfile) {
    val rows = listOf(
        "机型" to listOfNotNull(p.manufacturer, p.model).joinToString(" ").ifEmpty { "读数缺失" },
        "设备代号" to listOfNotNull(p.device, p.product).joinToString(" / ").ifEmpty { "读数缺失" },
        "SoC" to listOfNotNull(p.socManufacturer, p.socModel).joinToString(" ").ifEmpty { "读数缺失" },
        "ABI" to p.abis.joinToString(" / ").ifEmpty { "读数缺失" },
        "Android" to listOfNotNull(p.releaseVersion, "API ${p.apiLevel}".takeIf { p.apiLevel > 0 })
            .joinToString(" · ").ifEmpty { "读数缺失" },
        "内核" to (p.kernelVersion?.raw ?: "读数缺失"),
        "安全补丁级" to (p.securityPatch ?: "读数缺失"),
        "SELinux" to p.selinux.name,
    )
    for ((label, value) in rows) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    // Bootloader 线索（P1 澄清句：系统属性读数推断，非硬件证明，不参与任何权限判定）
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Bootloader 线索",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LabeledStatusChip(
            text = when (p.bootloaderLocked) {
                true -> "已锁定（green 线索）"
                null -> "不可判"
                else -> "未知"
            },
            tone = if (p.bootloaderLocked == true) ChipTone.OK else ChipTone.NEUTRAL,
        )
    }
}
