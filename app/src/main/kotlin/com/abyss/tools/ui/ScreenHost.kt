package com.abyss.tools.ui

import androidx.compose.ui.unit.Dp
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.shell.EffectStateStore
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.feature.wallpaper.InAppWallpaperController

/**
 * N-UI-004 P2 · 屏幕路由宿主：旧壳（AbyssRoot）与分页过渡壳（PagingTabContent）
 * 共享的跨屏依赖集合 —— [AbyssScreenContent] 的唯一参数源（§5.4：feature 页
 * 进入过渡壳的唯一入口契约不变，签名零改动）。
 *
 * 为什么是显式宿主而不是 CompositionLocal：路由依赖全部来自 MainActivity 与
 * ServiceRegistry（手动 DI 纪律，AGENTS.md 模块纪律 6），显式传递保持调用
 * 链可读、可静态检查。
 *
 * 响应式传导约定：字段一律平值 —— 宿主由调用方在每次重组中重建（廉价数据
 * 持有类，无 remember），上游 Compose 状态（rememberShizukuStatus /
 * EffectStateStore.entries / pluginStateVersion 等）变更驱动调用方重组 →
 * 新宿主 → [AbyssScreenContent] 重入 → 屏幕参数刷新；与旧壳内联路由
 * 「when 块直接读局部状态」的重组面完全一致。
 *
 * - [wallpaperController]：单实例直传 —— 旧壳里渲染层与壁纸页必须同一实例
 *   （N-WP-002 单点状态扇出），过渡壳内由 PagingShellState 持有；
 * - [dynamicBackgroundActive]：resolvedBackground.active 快照；
 * - [installedPluginIds]：remember(pluginStateVersion) 派生集（宿主构造方
 *   计算，保持单点磁盘扫描语义不随屏幕数翻倍）。
 */
class ScreenHost(
    val shizukuStatus: ShizukuStatus,
    val privilegeSnapshot: PrivilegeSnapshot,
    val effectEntries: Map<String, EffectStateStore.Entry>,
    val pluginStateVersion: Int,
    val bumpPluginState: () -> Unit,
    val installedPluginIds: Set<String>,
    val wallpaperController: InAppWallpaperController,
    val dynamicBackgroundActive: Boolean,
    val bottomClearance: Dp,
    val onRequestShizukuPermission: () -> Unit,
    val onOpenShizuku: () -> Unit,
    val onOpenCapability: (Capability) -> Unit,
    val onReopenOnboarding: () -> Unit,
)
