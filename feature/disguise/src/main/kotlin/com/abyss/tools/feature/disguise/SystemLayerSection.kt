package com.abyss.tools.feature.disguise

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.shell.VerifiedShellActions
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

/** 一枚生效态徽章的渲染输入（语气 + 断言时刻）。 */
internal data class BadgeState(
    val tone: EffectBadgeTone,
    val verifiedAtMs: Long? = null,
    val honestLabel: String,
)

/**
 * ① 系统层 · 设备名 / 蓝牙名（Shizuku，即刻生效，读回断言）。
 *
 * 这一层只改 Settings 里的两个名字：系统界面（快速分享 / 投放 / 关于手机 /
 * 蓝牙配对列表）可见，**第三方 App 读 Build.* 时仍然拿到真值** —— 生效范围
 * 由 [VerifiedShellActions.DEVICE_NAME_SCOPE] / BLUETOOTH_NAME_SCOPE 如实声明。
 */
@Composable
internal fun SystemLayerSection(
    deviceName: String,
    onDeviceName: (String) -> Unit,
    bluetoothName: String,
    onBluetoothName: (String) -> Unit,
    busy: Boolean,
    onApply: () -> Unit,
    onReset: () -> Unit,
    nameBadge: BadgeState?,
    bluetoothBadge: BadgeState?,
) {
    SectionHeader(title = "① 系统层 · 设备名 / 蓝牙名")
    SectionCard {
        Text(
            text = "Shizuku 写入后读回逐字断言 · 不改 Build 字段",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(10.dp))
        AbyssOutlinedTextField(
            value = deviceName,
            onValueChange = onDeviceName,
            label = { Text("系统设备名（留空 = 档案名）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(6.dp))
        AbyssOutlinedTextField(
            value = bluetoothName,
            onValueChange = onBluetoothName,
            label = { Text("蓝牙名（留空 = 同设备名）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onApply,
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) {
                if (busy) {
                    // 读回断言短等待 → shape-morphing LoadingIndicator（与本页原按钮一致）
                    AbyssLoadingIndicator(modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(8.dp))
                }
                Text(
                    "应用",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
            OutlinedButton(
                onClick = onReset,
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("恢复真实身份") }
        }
        nameBadge?.let {
            Spacer(Modifier.size(10.dp))
            EffectBadge(
                tone = it.tone,
                honestLabel = it.honestLabel,
                verifiedAtText = it.verifiedAtMs?.let(::formatVerifiedAt),
            )
        }
        bluetoothBadge?.let {
            Spacer(Modifier.size(6.dp))
            EffectBadge(
                tone = it.tone,
                honestLabel = it.honestLabel,
                verifiedAtText = it.verifiedAtMs?.let(::formatVerifiedAt),
            )
        }
    }
    VerifiedScopeCard(VerifiedShellActions.DEVICE_NAME_SCOPE)
    VerifiedScopeCard(VerifiedShellActions.BLUETOOTH_NAME_SCOPE)
}
