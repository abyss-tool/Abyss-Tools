// 权限分区页（归墟卡 / 安全屏 / 工作台 / 引导重入）。N-ENG-012 拆分批自 SettingsScreen.kt 迁出。
package com.abyss.tools.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.WorkbenchState
import com.abyss.tools.core.designsystem.theme.hud.hudRightHand
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.PrivilegeWorkbenchCard
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.entranceStagger

@Composable
internal fun PermissionSectionPage(
    settings: SettingsRepository,
    onRestartOnboarding: (() -> Unit)?,
    nexus: NexusPermissionSummary? = null,
    onOpenNexus: (() -> Unit)? = null,
    workbench: WorkbenchState? = null,
    workbenchSnapshot: PrivilegeSnapshot? = null,
    onOpenWorkbenchCapability: ((Capability) -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionHeader(title = "权限与引导")
        // N-NXS-001：归墟引擎卡（第 7 Provider 状态一览，前往控制台入口）
        if (nexus != null) {
            Box(Modifier.fillMaxWidth().entranceStagger(0)) {
                NexusSectionCard(nexus, onOpenNexus)
            }
        }
        // N-PRW-001：提权工作台（归墟卡之后 · 五档阶梯 / 下一档缺失 /
        // 已解锁工具计数 / Shizuku 四态 / 系统事实折叠区）
        if (workbench != null && workbenchSnapshot != null && onOpenWorkbenchCapability != null) {
            Box(Modifier.fillMaxWidth().entranceStagger(1)) {
                PrivilegeWorkbenchCard(
                    state = workbench,
                    snapshot = workbenchSnapshot,
                    onOpenCapability = onOpenWorkbenchCapability,
                )
            }
        }
        // N-PRV-001：防截屏开关（零授权；隐私守卫页同款状态源）
        Box(Modifier.fillMaxWidth().entranceStagger(2)) {
            SecureScreenCard(settings)
        }
        if (onRestartOnboarding != null) {
            Box(Modifier.fillMaxWidth().entranceStagger(3)) {
                OnboardingSectionCard(onRestart = onRestartOnboarding)
            }
        }
    }
}

/** 归墟引擎卡：相位徽章 + uid + 前往控制台（独立路由页，主入口在仪表盘首屏卡）。 */
@Composable
private fun NexusSectionCard(
    nexus: NexusPermissionSummary,
    onOpenNexus: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "归墟引擎",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "uid ${nexus.uid ?: "未知"} · 唯一取权入口",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LabeledStatusChip(
                text = nexus.phase,
                tone = if (nexus.binderAlive) ChipTone.OK else ChipTone.WARN,
            )
        }
        if (onOpenNexus != null) {
            Spacer(Modifier.size(8.dp))
            OutlinedButton(modifier = Modifier.hudRightHand(), onClick = onOpenNexus) {
                Text(
                    text = "前往控制台",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SecureScreenCard(settings: SettingsRepository) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "防截屏（FLAG_SECURE）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "系统截图 / 录屏 / 最近任务缩略图无法捕获本 App 内容",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.secureScreen,
                onCheckedChange = { settings.secureScreen = it },
            )
        }
    }
}
