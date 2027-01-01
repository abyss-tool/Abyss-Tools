package com.abyss.tools.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.shell.PrivilegeChannel
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.nexus.NexusRuntimeMonitor
import com.abyss.tools.nexus.NexusRuntimeState

/**
 * 特权通道状态 → Compose 状态（唯一桥接点）。
 *
 * ShizukuMonitor 是纯监听器扇出（core:shell 不依赖 Compose —— 保持
 * 该模块可被非 UI 消费方复用）；Compose 侧的生命周期绑定统一收敛在
 * 这一个文件里。
 *
 * ADR-025：这里同时收集归墟常驻服务的运行态，经 [PrivilegeChannel.effective] 折成
 * 有效状态 —— 归墟能执行命令时，所有只认「已授权」的门禁与徽章自动放行，文案按
 * provider 区分「内置特权」与「Shizuku」。功能页不必各自感知归墟。
 */
@Composable
fun rememberShizukuStatus(
    monitor: ShizukuMonitor,
    nexus: NexusRuntimeMonitor = ServiceRegistry.nexusRuntime,
): State<ShizukuStatus> {
    val shizuku = remember { mutableStateOf<ShizukuStatus>(ShizukuStatus.NotRunning) }
    DisposableEffect(monitor) {
        val listener: (ShizukuStatus) -> Unit = { snapshot -> shizuku.value = snapshot }
        monitor.addListener(listener)
        onDispose { monitor.removeListener(listener) }
    }
    val runtimeState: State<NexusRuntimeState> = nexus.state.collectAsState()
    val raw = shizuku.value
    val runtime = runtimeState.value
    return remember(raw, runtime) {
        mutableStateOf(PrivilegeChannel.effective(raw, runtime.execReady, runtime.uid))
    }
}
