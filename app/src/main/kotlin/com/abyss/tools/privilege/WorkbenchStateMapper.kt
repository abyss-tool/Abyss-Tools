package com.abyss.tools.privilege

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.common.WorkbenchState
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShizukuVariants

/**
 * 提权工作台状态装配（N-PRW-001）：把 ARC-011 快照 + ToolCatalog + Shizuku
 * 通道事实派生成 [WorkbenchState]，供设置 → 权限分区消费（feature 模块
 * 不反向依赖 app，与 rememberNexusPermissionSummary 同款装配位）。
 *
 * 通道事实现取不缓存（安装态随时会变，ShizukuVariants 纪律）：运行态来自
 * ShizukuMonitor 扇出的同一份 [ShizukuStatus]，安装态走注册表 PackageManager
 * 探测；全部只作展示派生，不参与任何放行（放行唯一走 snapshot.allows）。
 */
@Composable
fun rememberPrivilegeWorkbenchState(
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot,
): WorkbenchState {
    val context = LocalContext.current
    return remember(shizukuStatus, privilegeSnapshot) {
        WorkbenchState.compute(
            snapshot = privilegeSnapshot,
            tools = ToolCatalog.tools,
            shizukuRunning = shizukuStatus is ShizukuStatus.Running,
            shizukuInstalled = ShizukuVariants.anyInstalled(context),
        )
    }
}
