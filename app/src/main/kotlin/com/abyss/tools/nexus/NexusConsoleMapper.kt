package com.abyss.tools.nexus

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.privilege.NexusPhase
import com.abyss.tools.core.shell.ProviderDetector
import com.abyss.tools.core.shell.ProviderId
import com.abyss.tools.core.shell.ProviderState
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShizukuVariant
import com.abyss.tools.core.shell.ShizukuVariants
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.feature.settings.NexusPermissionSummary
import com.abyss.tools.feature.shizukukit.NexusAuditRow
import com.abyss.tools.feature.shizukukit.NexusConsoleLogic
import com.abyss.tools.feature.shizukukit.NexusConsoleState

/**
 * 归墟控制台状态装配（N-NXS-001）：把 `NexusRuntimeMonitor`、Shizuku 通道状态、
 * ARC-011 权限快照与 SessionLog 审计映射为 `feature:shizukukit` 的
 * `NexusConsoleState`，避免 feature 模块反向依赖 app。
 *
 * Provider 矩阵是**展示 hint**（SHL-006 纪律）：binder 通道与授权态来自同一份
 * ShizukuMonitor，归墟自身来自 monitor；不做「活跃 Provider」硬判定。
 */
@Composable
fun rememberNexusConsoleState(
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot = PrivilegeSnapshot(),
): NexusConsoleState {
    val registry = ServiceRegistry
    val context = LocalContext.current
    val runtime by registry.nexusRuntime.state.collectAsState()
    return remember(runtime, shizukuStatus, privilegeSnapshot) {
        buildConsoleState(context, shizukuStatus, privilegeSnapshot, runtime)
    }
}

/** 设置页权限分区的归墟摘要（轻量：相位 / Binder / uid）。 */
@Composable
fun rememberNexusPermissionSummary(): NexusPermissionSummary {
    val registry = ServiceRegistry
    val runtime by registry.nexusRuntime.state.collectAsState()
    return remember(runtime) {
        NexusPermissionSummary(
            phase = runtime.phase.name,
            binderAlive = runtime.binderAlive,
            uid = runtime.uid,
        )
    }
}

private fun buildConsoleState(
    context: Context,
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot,
    runtime: NexusRuntimeState,
): NexusConsoleState {
    val installed = ShizukuVariants.installed(context)
    val running = shizukuStatus as? ShizukuStatus.Running
    val binderAlive = running != null
    val authorized = running?.authorized == true
    val uid = running?.serverUid

    val providers = ProviderId.entries.map { id ->
        val variant = ShizukuVariant.entries.firstOrNull { it.providerId == id }
        if (variant != null) {
            ProviderDetector.probe(
                variant = variant,
                installedPackage = installed.contains(variant),
                binderAlive = binderAlive,
                authorized = authorized,
                uid = uid,
            )
        } else {
            ProviderDetector.probeById(
                id = id,
                installedPackage = true,
                binderAlive = runtime.binderAlive,
                authorized = runtime.phase == NexusPhase.Ready,
                uid = runtime.uid,
            )
        }
    }

    // 归墟审计：SessionLog 里 toolId=nexus 的最近事件（新到旧，至多 8 条）。
    // 只读快照 + 人话 note；绝不包含命令明文（N-NXS-002 FR-010）。
    val audit = runCatching {
        ServiceRegistry.sessionLog.events()
            .filter { it.toolId == "nexus" }
            .takeLast(8)
            .reversed()
            .map { NexusAuditRow(atMs = it.atMs, text = it.note) }
    }.getOrDefault(emptyList())

    val adbCommand = NexusStarter.adbCommand(context.packageCodePath)
    return NexusConsoleState(
        phase = runtime.phase.name,
        binderAlive = runtime.binderAlive,
        uid = runtime.uid,
        capabilities = runtime.capabilities.map { it.name },
        note = runtime.note,
        providers = providers,
        adbCommand = adbCommand,
        hookEnabled = false,
        tier = privilegeSnapshot.tier.label,
        tierCapabilities = privilegeSnapshot.capabilities.map { it.label },
        tierMissing = privilegeSnapshot.toNextTier?.second?.map { it.label } ?: emptyList(),
        audit = audit,
        activationChannels = NexusConsoleLogic.activationChannels(adbCommand),
    )
}
