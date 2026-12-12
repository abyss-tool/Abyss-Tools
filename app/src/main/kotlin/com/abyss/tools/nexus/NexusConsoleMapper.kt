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
import com.abyss.tools.feature.shizukukit.NexusConsoleState

/**
 * 归墟控制台状态装配（N-NXS-001）：把 `NexusRuntimeMonitor` 与 Shizuku 通道状态
 * 映射为 `feature:shizukukit` 的 `NexusConsoleState`，避免 feature 模块反向依赖 app。
 *
 * Provider 矩阵是**展示 hint**（SHL-006 纪律）：binder 通道与授权态来自同一份
 * ShizukuMonitor，归墟自身来自 monitor；不做「活跃 Provider」硬判定。
 */
@Composable
fun rememberNexusConsoleState(shizukuStatus: ShizukuStatus): NexusConsoleState {
    val registry = ServiceRegistry
    val context = LocalContext.current
    val runtime by registry.nexusRuntime.state.collectAsState()
    return remember(runtime, shizukuStatus) { buildConsoleState(context, shizukuStatus, runtime) }
}

private fun buildConsoleState(
    context: Context,
    shizukuStatus: ShizukuStatus,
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

    return NexusConsoleState(
        phase = runtime.phase.name,
        binderAlive = runtime.binderAlive,
        uid = runtime.uid,
        capabilities = runtime.capabilities.map { it.name },
        note = runtime.note,
        providers = providers,
        adbCommand = NexusStarter.adbCommand(context.packageCodePath),
        hookEnabled = false,
    )
}
