package com.abyss.tools.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.abyss.tools.MpkgOpenAssociation
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.AbyssSharedBoundsKeys
import com.abyss.tools.core.designsystem.component.LocalCircularRevealOrigin
import com.abyss.tools.core.designsystem.component.LocalNavAnimatedVisibilityScope
import com.abyss.tools.core.designsystem.component.LocalSharedTransitionScope
import com.abyss.tools.core.designsystem.component.abyssCircularReveal
import com.abyss.tools.core.designsystem.component.abyssSharedBounds
import com.abyss.tools.core.designsystem.component.rememberAbyssCircularRevealState
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.glass.AbyssBottomBarHeight
import com.abyss.tools.core.designsystem.glass.AbyssGlassBottomBar
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.glass.NavDragState
import com.abyss.tools.core.designsystem.glass.AdaptiveGlass
import com.abyss.tools.core.designsystem.glass.GlassBackgroundProfile
import com.abyss.tools.core.designsystem.glass.LocalBackdropSourcePolicy
import com.abyss.tools.core.designsystem.glass.LocalBackgroundGlassAdjustment
import com.abyss.tools.core.designsystem.glass.LocalBackgroundGlassProfile
import com.abyss.tools.core.designsystem.glass.LocalGlassBlurScale
import com.abyss.tools.core.designsystem.glass.LocalGlassChromatic
import com.abyss.tools.core.designsystem.glass.LocalGlassDropletMagnify
import com.abyss.tools.core.designsystem.glass.LocalGlassEdgeGlow
import com.abyss.tools.core.designsystem.glass.LocalGlassEdgeTint
import com.abyss.tools.core.designsystem.glass.LocalGlassIntensity
import com.abyss.tools.core.designsystem.glass.LocalGlassLensEnabled
import com.abyss.tools.core.designsystem.glass.LocalGlassLensScale
import com.abyss.tools.core.designsystem.glass.LocalGlassTintOpacity
import com.abyss.tools.core.designsystem.glass.LocalPlaybackMode
import com.abyss.tools.core.designsystem.glass.abyssBackdropSource
import com.abyss.tools.core.designsystem.glass.rememberAbyssBackdrop
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.translucentBackdropSurfaces
import com.abyss.tools.core.appearance.AppearanceBackdrop
import com.abyss.tools.core.appearance.LocalAppearanceSettings
import com.abyss.tools.core.appearance.monoEnforced
import com.abyss.tools.core.wallpaperbridge.LocalWallpaperThemeSnapshot
import com.abyss.tools.core.wallpaperbridge.WallpaperSource as BridgeSource
import com.abyss.tools.core.wallpaperbridge.WallpaperWindowController
import com.abyss.tools.core.wallpaperbridge.rememberWallpaperBridgeState
import com.abyss.tools.core.wallpaperbridge.wallpaperScrimOf
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.EffectStateStore
import com.abyss.tools.core.shell.humanMessage
import com.abyss.tools.feature.background.AnimatedBackgroundLayer
import com.abyss.tools.feature.background.BackgroundPlaybackState
import com.abyss.tools.feature.background.BackdropSnapshotBridge
import com.abyss.tools.feature.background.rememberBackgroundEnv
import com.abyss.tools.feature.background.rememberPlaylistAssetId
import com.abyss.tools.feature.background.rememberResolvedBackground
import com.abyss.tools.feature.interactive.GyroInteractionSource
import com.abyss.tools.feature.interactive.touchParallax
import com.abyss.tools.feature.appmgr.AppDetailScreen
import com.abyss.tools.feature.appmgr.AppManagerScreen
import com.abyss.tools.feature.appmgr.AbyssAppInfo
import com.abyss.tools.feature.backup.BackupScreen
import com.abyss.tools.feature.battery.BatteryDoctorScreen
import com.abyss.tools.feature.battery.TelemetryScreen
import com.abyss.tools.feature.blueprint.BlueprintScreen
import com.abyss.tools.feature.blueprint.BlueprintTab
import com.abyss.tools.feature.dashboard.DashboardScreen
import com.abyss.tools.feature.dashboard.EffectOverview
import com.abyss.tools.feature.dashboard.ShizukuUi
import com.abyss.tools.feature.disguise.BatterySpoofScreen
import com.abyss.tools.feature.disguise.LocationSpoofScreen
import com.abyss.tools.feature.disguise.ModelSpoofScreen
import com.abyss.tools.feature.disguise.ProviderProbeScreen
import com.abyss.tools.feature.disguise.SignalSpoofScreen
import com.abyss.tools.feature.guard.GuardScreen
import com.abyss.tools.feature.island.IslandScreen
import com.abyss.tools.feature.media.MediaLabScreen
import com.abyss.tools.feature.navhub.NavHubScreen
import com.abyss.tools.feature.navhub.ToolScreen
import com.abyss.tools.feature.netaudit.NetAuditScreen
import com.abyss.tools.feature.downloader.DownloaderScreen
import com.abyss.tools.feature.plugins.PluginDetailScreen
import com.abyss.tools.feature.plugins.PluginHubScreen
import com.abyss.tools.feature.privacyguard.PrivacyGuardScreen
import com.abyss.tools.feature.qrcraft.QrCraftScreen
import com.abyss.tools.feature.sandbox.SandboxScreen
import com.abyss.tools.feature.scriptlab.ScriptLabScreen
import com.abyss.tools.feature.settings.SettingsScreen
import com.abyss.tools.feature.settings.SettingsSectionScreen
import com.abyss.tools.feature.settings.SettingsSections
import com.abyss.tools.feature.settings.AppearanceDetailPages
import com.abyss.tools.feature.settings.AppearanceDetailScreen
import com.abyss.tools.feature.settings.MpkgScanScreen
import com.abyss.tools.feature.shizukukit.ShizukuKitScreen
import com.abyss.tools.feature.syspower.DeviceAdminScreen
import com.abyss.tools.feature.syspower.ScenarioScreen
import com.abyss.tools.feature.syspower.SysControlScreen
import com.abyss.tools.feature.terminal.TerminalScreen
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.InAppWallpaperLayer
import com.abyss.tools.feature.wallpaper.WallpaperGlassBridge
import com.abyss.tools.feature.wallpaper.WallpaperScreen
import com.abyss.tools.feature.wallpaper.inAppWallpaperRendered
import com.abyss.tools.feature.wallpaper.rememberDeviceScreenSpec
import com.abyss.tools.feature.wallpaper.LocalWallpaperResolution
import com.abyss.tools.feature.wallpaper.LocalWallpaperFrameHeartbeat
import com.abyss.tools.core.appearance.FrostSpec
import com.abyss.tools.core.common.background.WallpaperSourceInputs
import com.abyss.tools.core.common.background.WallpaperSourceResolver
import com.abyss.tools.core.common.background.WallpaperSourceKind
import com.abyss.tools.core.common.wallpaper.WallpaperSourceChoice
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.sign
import com.abyss.tools.feature.widgets.WidgetStudioScreen
import com.kyant.backdrop.backdrops.LayerBackdrop

/**
 * 屏幕路由（自维护返回栈 —— 框架期不引 navigation-compose，跳转语义
 * 全部收敛在 AbyssBackStack，后续接深链 / 多任务恢复时再升级）。
 *
 * v0.6.0 起返回栈可序列化（评审 #10）：旋转 / 深浅色切换 / 进程重建后
 * 经 rememberSaveable 恢复。AppManagerDetail 只序列化包名键，恢复后由
 * AbyssRoot 经 AppInfoProvider 异步重挂（查不到则诚实留在列表页）。
 */
sealed interface Screen {
    data object Dashboard : Screen
    data object NavHub : Screen
    data object Settings : Screen
    data object PluginHub : Screen
    data class PluginDetail(val pluginId: String) : Screen

    /**
     * N-BG-009：.mpkg 全机扫描与扫描件预览页（动态背景族子流程，
     * 不进 ToolCatalog —— 规格 §6「不新增 ToolCatalog 条目」决策）。
     */
    data object MpkgScan : Screen

    /**
     * 工具页（FEAT-039）：[ungated] = 用户已在门禁说明页显式选择「以受限模式
     * 进入」—— 真实功能页内的守卫横幅 / 网关二次校验继续兜底。随返回栈序列化
     * （token 前缀 `tool!:`），进程重建后语义不丢。
     */
    data class Tool(val toolId: String, val ungated: Boolean = false) : Screen

    /** 设置分区子页（FEAT-035）：sectionId ∈ SettingsSections，未知 id fail-closed 丢弃。 */
    data class SettingsSection(val sectionId: String) : Screen

    /**
     * N-UI-005 · 外观三级详情页（设置 → 界面 → 详情）：pageId ∈
     * AppearanceDetailPages（壁纸与背景 / 玻璃与液滴 / 应用图标），
     * 未知 id fail-closed 丢弃（与 SettingsSection 同纪律）。
     */
    data class AppearanceDetail(val pageId: String) : Screen

    /** 应用管理器 → 应用详情（v0.4：冻结 / 强停 / 提取等真实动作）。 */
    data class AppManagerDetail(val app: AbyssAppInfo) : Screen
}

/**
 * 屏幕的 SaveableStateProvider 键（v0.8.5 滚动位置保持）：与序列化 token
 * 同源 —— 每个屏幕实例一个稳定键，推入详情页再返回时列表滚动位置 /
 * 入场动画已播标记等 rememberSaveable 状态全部原位恢复（不再跳回顶部）。
 * N-UI-003 R05：internal —— 拖动预览层（NavDragState.kt）与正式路由同键
 * 共享 SaveableStateHolder，预览组合与正式页状态互通。
 */
internal fun Screen.stateKey(): String = when (this) {
    Screen.Dashboard -> "dashboard"
    Screen.NavHub -> "navhub"
    Screen.Settings -> "settings"
    Screen.PluginHub -> "pluginhub"
    Screen.MpkgScan -> "mpkgscan"
    is Screen.SettingsSection -> "settings:$sectionId"
    is Screen.AppearanceDetail -> "appearance:$pageId"
    is Screen.PluginDetail -> "plugin:$pluginId"
    is Screen.Tool -> if (ungated) "tool!:$toolId" else "tool:$toolId"
    is Screen.AppManagerDetail -> "appmgr:${app.packageName}"
}

/**
 * 容器变换匹配键（过渡动画优化，见 designsystem SharedTransition.kt）：
 * 卡片 → 详情共享 bounds 的目标端键，与来源卡（GatedToolCard /
 * PluginCard）单一事实源 [AbyssSharedBoundsKeys] 对齐。null = 该屏
 * 不参与容器变换，走既有滑动淡切转场（门禁说明页 ungated 进门不改键 ——
 * 同一工具详情始终对应同一张来源卡）。
 */
private fun Screen.sharedBoundsKey(): String? = when (this) {
    is Screen.Tool -> AbyssSharedBoundsKeys.tool(toolId)
    is Screen.PluginDetail -> AbyssSharedBoundsKeys.plugin(pluginId)
    else -> null
}

/**
 * 导航动作（v0.7.6）：屏幕转场动效的方向依据 —— push 新页自右滑入、
 * pop 反向滑出、tab 淡切。运行时状态，不参与序列化 —— 进程恢复后
 * 首帧按 TAB 处理（恢复现场不播放推入动画）。
 */
enum class NavAction { PUSH, POP, TAB }

/**
 * 深渊工具主壳：
 *
 *  ┌────────────────────────────┐
 *  │ 内容层（玻璃采样源）        │  ← 仪表盘 / 导航 / 设置 / 插件页 / 伪装四件套
 *  │ …内容从玻璃件下方滚过…      │
 *  ├────────────────────────────┤
 *  │ ╭─ 液态玻璃 Dark 底栏 ╮    │  ← blur + lens 真实折射背后内容
 *  │ ╰──────────────────╯      │
 *  └────────────────────────────┘
 *
 * 底栏仅在顶层 tab（stack.size == 1）显示；推入详情页后沉浸全屏。
 * 主题（AbyssTheme）在 MainActivity 层统一包裹 —— 首启新手引导与
 * 主壳共享同一套色彩体系。
 */
class AbyssBackStack internal constructor(initialStack: List<Screen>) {

    private var stack by mutableStateOf(initialStack.ifEmpty { listOf(Screen.Dashboard) })

    /** 最近一次导航动作（v0.7.6）：转场动效的方向依据，随动作即时更新。 */
    var lastAction by mutableStateOf(NavAction.TAB)
        private set

    /**
     * N-ANIM-001 动画一 · TAB 扫动方向：selectTab 时 = 目标索引 − 改栈
     * 前 tabIndex 的符号（+1 = 新页自右扫入，-1 = 自左，0 = 进程恢复 /
     * 同键重按；详情页 tabIndex=-1 经由页内入口 selectTab 同样归一化）。
     * 运行时状态，不参与序列化 —— 恢复后首帧按 0 处理（零幽灵扫动）。
     */
    var tabDirection by mutableStateOf(0)
        private set

    /** 恢复出的待重挂应用详情包名（一次性；查不到则丢弃，诚实降级）。 */
    var pendingAppDetailPackage: String? = null

    /**
     * 会话内门禁已通过标记（NB-30，深挖第三轮）：工具页首次满足门槛即记录，
     * 能力中途丢失（关 Shizuku / 无障碍被系统杀）不再把已进入的功能页静默
     * 换回门禁说明页 —— 页内守卫横幅 / 网关二次校验继续兜底；用户表单态与
     * 在途任务不再被销毁。
     * 生命周期严格随导航：pop / replace 移除对应 key、selectTab 重置、
     * 进程重建即丢失（恢复后以实时快照重新裁决，不信任旧标记 —— fail-closed）。
     * 纯内存集合、不触发重组（只在导航事件 / 快照变更驱动的重组里被读）。
     */
    private val gatePassed = LinkedHashSet<String>()

    internal fun isGatePassed(key: String): Boolean = key in gatePassed

    internal fun markGatePassed(key: String) {
        gatePassed.add(key)
    }

    private fun dropGatePass(screen: Screen) {
        if (screen is Screen.Tool) gatePassed.remove(screen.stateKey())
    }

    val current: Screen get() = stack.last()
    val canPop: Boolean get() = stack.size > 1
    val showBottomBar: Boolean get() = stack.size == 1

    val tabIndex: Int
        get() = when (current) {
            Screen.Dashboard -> 0
            Screen.NavHub -> 1
            Screen.PluginHub -> 2
            Screen.Settings -> 3
            // 详情页（FEAT-034 FR-002）：底栏隐藏（showBottomBar == false），
            // 无 tab 语义 —— fail-closed 返回越界值，绝不误高亮任何一格。
            is Screen.PluginDetail, is Screen.Tool, is Screen.AppManagerDetail,
            is Screen.SettingsSection, Screen.MpkgScan, is Screen.AppearanceDetail,
            -> -1
        }

    fun push(screen: Screen) {
        lastAction = NavAction.PUSH
        stack = stack + screen
    }

    fun pop() {
        if (canPop) {
            lastAction = NavAction.POP
            dropGatePass(stack.last())
            stack = stack.dropLast(1)
        }
    }

    /** 栈顶替换（FEAT-039：门禁说明页 → 「以受限模式进入」真实页，不叠加一层）。 */
    fun replace(screen: Screen) {
        lastAction = NavAction.PUSH
        if (stack.isNotEmpty()) dropGatePass(stack.last())
        stack = if (stack.isNotEmpty()) stack.dropLast(1) + screen else listOf(screen)
    }

    fun selectTab(index: Int) {
        // FEAT-034 FR-003：显式覆盖 0/1/2/3；非法索引 fail-closed 直接 return
        // —— 不改栈、不切页、不抛（替代旧 else -> Settings 的猜测行为）。
        val target = when (index) {
            0 -> Screen.Dashboard
            1 -> Screen.NavHub
            2 -> Screen.PluginHub
            3 -> Screen.Settings
            else -> return
        }
        // N-ANIM-001：扫动方向 = 目标 − 当前（改栈前取值；.sign 归一化 ——
        // 页内入口（如 ToolScreen onOpenPlugin 空值）selectTab 时当前是
        // 详情页 tabIndex=-1，符号化后仍 ∈ {-1,0,1}，位移系数不越界）。
        tabDirection = (index - tabIndex).sign
        lastAction = NavAction.TAB
        gatePassed.clear()
        stack = listOf(target)
    }

    /** 序列化（rememberSaveable 消费；AppManagerDetail 只存包名键）。 */
    fun serialize(): List<String> = stack.map { screen ->
        when (screen) {
            Screen.Dashboard -> TOKEN_DASHBOARD
            Screen.NavHub -> TOKEN_NAVHUB
            Screen.Settings -> TOKEN_SETTINGS
            Screen.PluginHub -> TOKEN_PLUGINHUB
            Screen.MpkgScan -> TOKEN_MPKGSCAN
            is Screen.SettingsSection -> "$PREFIX_SETTINGS${screen.sectionId}"
            is Screen.AppearanceDetail -> "$PREFIX_APPEARANCE${screen.pageId}"
            is Screen.PluginDetail -> "$PREFIX_PLUGIN${screen.pluginId}"
            is Screen.Tool -> if (screen.ungated) "$PREFIX_TOOL_UNGATED${screen.toolId}" else "$PREFIX_TOOL${screen.toolId}"
            is Screen.AppManagerDetail -> "$PREFIX_APPMGR${screen.app.packageName}"
        }
    }

    companion object {
        private const val TOKEN_DASHBOARD = "dashboard"
        private const val TOKEN_NAVHUB = "navhub"
        private const val TOKEN_SETTINGS = "settings"
        private const val TOKEN_PLUGINHUB = "pluginhub"
        private const val TOKEN_MPKGSCAN = "mpkgscan"
        private const val PREFIX_SETTINGS = "settings:"
        private const val PREFIX_APPEARANCE = "appearance:"
        private const val PREFIX_PLUGIN = "plugin:"
        private const val PREFIX_TOOL = "tool:"
        private const val PREFIX_TOOL_UNGATED = "tool!:"
        private const val PREFIX_APPMGR = "appmgr:"

        /** 恢复（fail-closed：未知 token 丢弃，不猜；空栈回 Dashboard）。 */
        fun restore(tokens: List<String>): AbyssBackStack {
            val screens = mutableListOf<Screen>()
            var pending: String? = null
            for (token in tokens) {
                when {
                    token == TOKEN_DASHBOARD -> screens += Screen.Dashboard
                    token == TOKEN_NAVHUB -> screens += Screen.NavHub
                    token == TOKEN_SETTINGS -> screens += Screen.Settings
                    token == TOKEN_PLUGINHUB -> screens += Screen.PluginHub
                    // N-BG-009：扫描页（无参页面，token 直接恢复）
                    token == TOKEN_MPKGSCAN -> screens += Screen.MpkgScan
                    // FEAT-035：设置分区子页 —— 未知 sectionId 整 token 丢弃（fail-closed）
                    token.startsWith(PREFIX_SETTINGS) -> {
                        val id = token.removePrefix(PREFIX_SETTINGS)
                        if (SettingsSections.byId(id) != null) screens += Screen.SettingsSection(id)
                    }
                    // N-UI-005：外观三级详情页 —— 未知 pageId 整 token 丢弃
                    token.startsWith(PREFIX_APPEARANCE) -> {
                        val id = token.removePrefix(PREFIX_APPEARANCE)
                        if (AppearanceDetailPages.byId(id) != null) {
                            screens += Screen.AppearanceDetail(id)
                        }
                    }
                    token.startsWith(PREFIX_PLUGIN) -> {
                        val id = token.removePrefix(PREFIX_PLUGIN)
                        if (id.isNotBlank()) screens += Screen.PluginDetail(id)
                    }
                    // FEAT-039：受限模式进入的标记位随 token 恢复（先于普通前缀匹配）
                    token.startsWith(PREFIX_TOOL_UNGATED) -> {
                        val id = token.removePrefix(PREFIX_TOOL_UNGATED)
                        if (id.isNotBlank()) screens += Screen.Tool(id, ungated = true)
                    }
                    token.startsWith(PREFIX_TOOL) -> {
                        val id = token.removePrefix(PREFIX_TOOL)
                        if (id.isNotBlank()) screens += Screen.Tool(id)
                    }
                    token.startsWith(PREFIX_APPMGR) -> {
                        val pkg = token.removePrefix(PREFIX_APPMGR)
                        if (pkg.isNotBlank()) pending = pkg
                    }
                    // 未知 token：丢弃（fail-closed）
                }
            }
            if (screens.isEmpty()) screens += Screen.Dashboard
            return AbyssBackStack(screens).apply { pendingAppDetailPackage = pending }
        }
    }
}

// FEAT-034：底栏 3 tab → 4 tab，「插件」为独立入口（index 2，直达顶层
// 插件中心）；等宽槽位与液滴步长由 AbyssGlassBottomBar 按 items.size 参数化。
private val bottomItems = listOf(
    AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
    AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
    AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
    AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
)

@Composable
fun AbyssRoot(
    shizukuStatus: ShizukuStatus,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onReopenOnboarding: () -> Unit,
    glassEnabled: Boolean = true,
    lensEnabled: Boolean = true,
    /** ARC-011 / FEAT-038/039：权限能力快照（仪表盘 / 功能页 / 门禁裁决共用）。 */
    privilegeSnapshot: PrivilegeSnapshot = PrivilegeSnapshot(),
    /** 「去授权」统一落点（能力 → 系统页 / 请求）。 */
    onOpenCapability: (Capability) -> Unit = {},
) {
    val registry = ServiceRegistry
    // v0.9.6：glassEnabled 保留参数位用于 API 能力降级；单次会话内 runCatching
    // 单项降级（blur/lens/renderEffect 各自守卫），不再由跨会话断路器控制。
    val backdrop: LayerBackdrop? = if (glassEnabled) rememberAbyssBackdrop() else null
    // 返回栈持久化（评审 #10）：旋转 / 进程重建后原位恢复；应用详情经
    // Provider 异步重挂（包名查不到则诚实留在列表页，绝不展示猜测数据）。
    val backStack = rememberSaveable(
        saver = listSaver<AbyssBackStack, String>(
            save = { it.serialize() },
            restore = { tokens -> AbyssBackStack.restore(tokens) },
        ),
    ) { AbyssBackStack(listOf(Screen.Dashboard)) }
    val settings = registry.settings

    // ── N-BG-001/002 · 动态背景双平面（ADR-015 D-3）───────────────────
    // 环境快照（省电 / 低内存 / 可见 / 解码探测）+ 纯函数裁决，均由
    // feature:background 提供；背景层零 LayerBackdrop 语义（R4 玻璃归口）。
    val backgroundRepo = registry.backgroundRepository
    val backgroundSpec = backgroundRepo.spec
    val playlistAssetId = rememberPlaylistAssetId(backgroundSpec, backgroundSpec.enabled)
    val effectiveAssetId = playlistAssetId ?: backgroundSpec.activeId
    val effectiveAsset = backgroundSpec.assets.firstOrNull { it.id == effectiveAssetId }
    val backgroundEnv = rememberBackgroundEnv(
        mono = settings.monoTheme,
        videoMime = effectiveAsset?.mime?.takeIf { it.startsWith("video/") },
    )
    val resolvedBackground = rememberResolvedBackground(backgroundSpec, backgroundEnv)
    val playbackState = remember { BackgroundPlaybackState() }

    // 自适应玻璃：背景统计（luma / 方差，poster 抽帧时产出）→ 乘性系数。
    // 任何异常回落 NEUTRAL（AdaptiveGlass 内部 fail-open，不得成为崩溃源）。
    val bgStats = playbackState.stats
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glassProfileEnum = remember(backgroundSpec.render.glassProfile) {
        GlassBackgroundProfile.entries.firstOrNull {
            it.name.equals(backgroundSpec.render.glassProfile, ignoreCase = true)
        } ?: GlassBackgroundProfile.AUTO
    }
    val glassAdjustment = remember(bgStats, darkTheme, glassProfileEnum) {
        AdaptiveGlass.derive(
            luma = bgStats.luma,
            variance = bgStats.variance,
            darkTheme = darkTheme,
            profile = glassProfileEnum,
        )
    }
    // 可见面 scrim = 用户值 + 自适应加深（上限 0.55；用户 FEAT-044 偏好优先）。
    val backgroundScrim = (
        backgroundSpec.render.scrim + glassAdjustment.scrimAlpha
        ).coerceIn(0f, 0.55f)

    // TOUCH / GYRO 轻量互动（N-BG-005 §5：只作用于可见播放面，不触发重录）。
    val interactionEnabled = resolvedBackground.active &&
        backgroundSpec.interaction.enabled &&
        backgroundSpec.interaction.kinds.contains("TOUCH")
    var touchParallaxOffset by remember { mutableStateOf(Offset.Zero) }
    val appContext = LocalContext.current

    // ── N-WP-002 · 应用内壁纸（InAppWallpaperController 单点状态）──────
    // 状态扇出：壁纸页（选主题 / 速度 / 开关）与渲染层（双平面）读同一
    // 实例即时重组；优先级 = 动态背景 > 应用内壁纸 > 静态外观背景 > 纯色
    //（与 N-BG-001 §3.3 互斥语义同构 —— 让位只影响渲染层，静态偏好值
    // 不动，回滚零成本）。
    val wallpaperController = remember { InAppWallpaperController(appContext) }
    // N-WP-007（P2b · FR-001）：设备屏幕单一坐标系 —— 可见面 / 采样面 /
    // 壁纸页预览同一实例（场景按设备逻辑尺寸建场，旋转 / 折叠 / 分屏
    // 自动跟随）；静态背景链（AppearanceBackdrop）按窗口像素自适应，
    // 不消费本实例（几何基准不同链路各自收敛，ADR-017 落库时登记）。
    val device = rememberDeviceScreenSpec()

    // ── N-WP-008 M0 · 系统壁纸桥（T0 透传 + T1 语义色）────────────
    // bridge 决策树（§4.3）：开关开 + 自检过 + 非 Mono + 未显式选应用内源
    // → SYSTEM_TRANSPARENCY 候选；T1 语义快照常驻并行（scrim / 状态行）。
    val wallpaperBridge = rememberWallpaperBridgeState(
        context = appContext,
        bridgeEnabled = settings.bridgeEnabled,
        monoTheme = settings.monoTheme,
        userSelectedInApp = settings.wallpaperSourceChoice != WallpaperSourceChoice.AUTO &&
            settings.wallpaperSourceChoice != WallpaperSourceChoice.SYSTEM_BRIDGE,
        inAppWallpaperEnabled = wallpaperController.enabled,
    )
    // T0 透传候选（进入 resolver 终裁 —— AUTO 下次位于动态媒体，
    // 显式「系统桥」时最高，见 WallpaperSourceResolver §③）。
    val systemBridgeActive = wallpaperBridge.source == BridgeSource.SYSTEM_TRANSPARENCY

    // ── N-BG-010（第七轮 FR-009 · P4）：壁纸源统一裁决单点接线 ──────
    // 旧三源互斥散落表达式（inAppWallpaperRendered / appearanceSnapshot
    // 强制关 / backdropActive 拼接）收敛为 resolveWallpaperSource 一次
    // 调用 —— 状态卡与渲染层共用同一结论（「想要的 vs 实际的」同源，
    // S3/S5 根治）。渲染语义与旧表达式逐字一致（P0 单测钉死）；
    // inAppWallpaperRendered 保留为兼容包装一个版本（FR-022）。
    val sourceInputs = WallpaperSourceInputs(
        requested = if (settings.wallpaperSourceChoice == WallpaperSourceChoice.AUTO) {
            WallpaperSourceResolver.requestedOf(
                staticEnabled = settings.bgEnabled,
                inAppEnabled = wallpaperController.enabled,
                dynamicEnabled = backgroundSpec.enabled,
                systemBridgeActive = systemBridgeActive,
            )
        } else {
            settings.wallpaperSourceChoice.toKind()
        },
        staticEnabled = settings.bgEnabled,
        inAppEnabled = wallpaperController.enabled,
        dynamicEnabled = backgroundSpec.enabled,
        // 动态链占用渲染平面（含 POSTER 静帧）—— 与 resolvedBackground.active
        // 同口径（BackgroundPolicy 裁决，闸门静帧不降源）。
        dynamicHasActiveAsset = resolvedBackground.active,
        env = backgroundEnv,
        // N-WP-008 M0：T0 候选进入终裁（默认 false 时三源裁决逐字不变）。
        systemBridgeActive = systemBridgeActive,
    )
    val sourceResolution = remember(sourceInputs) {
        WallpaperSourceResolver.resolve(sourceInputs)
    }
    // 渲染层开关只认 renderedSource（闸门静帧不降源；让位不画本层）。
    val wallpaperRendered = sourceResolution.renderedSource == WallpaperSourceKind.IN_APP_LIVE
    // N-WP-008 M0 · T0 透传生效 = resolver 终裁输出 SYSTEM_TRANSPARENCY
    //（显式选桥但自检失败 → TRANSPARENCY_UNAVAILABLE，透传不挂）。
    val transparencyLive = sourceResolution.renderedSource == WallpaperSourceKind.SYSTEM_TRANSPARENCY

    // ── N-WP-007（FR-014 · P4）：帧心跳 —— 最近 1s 渲染帧数（内存计数，
    // 零网络零落盘）；t 真实累加才跳（省电冻结静帧不冒充播放）。
    var wallpaperFrameTicks by remember { mutableStateOf(0) }
    var wallpaperFrameHeartbeat by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(wallpaperRendered) {
        if (!wallpaperRendered) {
            wallpaperFrameHeartbeat = 0
            return@LaunchedEffect
        }
        while (true) {
            val start = wallpaperFrameTicks
            delay(1000)
            wallpaperFrameHeartbeat = wallpaperFrameTicks - start
        }
    }
    // N-WP-004 · 外观背景最终快照（互斥裁决后）：供 LocalAppearanceSettings
    // 注入与「背景平面激活」判定共用（容器色板半透明化的开关）。
    val appearanceSnapshot = settings.appearanceSettings
        .monoEnforced(settings.monoTheme)
        .let {
            if (resolvedBackground.active || wallpaperRendered || transparencyLive) it.copy(enabled = false) else it
        }
    // 背景平面激活 = 静态壁纸 / 应用内壁纸 / 动态背景 / 系统透传任一生效。
    val backdropActive = appearanceSnapshot.enabled || wallpaperRendered || resolvedBackground.active || transparencyLive
    val gyroSource = remember { GyroInteractionSource(appContext) }
    val gyroEnabled = resolvedBackground.active &&
        backgroundSpec.interaction.enabled &&
        backgroundSpec.interaction.gyroUserOptIn &&
        backgroundSpec.interaction.kinds.contains("GYRO")
    DisposableEffect(gyroEnabled) {
        if (gyroEnabled) {
            gyroSource.start()
        } else {
            gyroSource.close()
        }
        onDispose { gyroSource.close() }
    }
    val gyroTiltX by gyroSource::tiltX
    val gyroTiltY by gyroSource::tiltY
    val parallaxOffset = remember(touchParallaxOffset, gyroTiltX, gyroTiltY) {
        Offset(
            (touchParallaxOffset.x + gyroTiltX * 0.08f).coerceIn(-0.2f, 0.2f),
            (touchParallaxOffset.y + gyroTiltY * 0.08f).coerceIn(-0.2f, 0.2f),
        )
    }

    // U3（M3E 改版 §6.1）：生效态四分类计数 —— app 壳从 core:shell 登记簿
    // 映射（与 shizukuUi 的壳层映射模式同构，dashboard 零 shell 依赖）。
    val effectEntries by EffectStateStore.entries.collectAsState()
    val effectOverview = remember(effectEntries) {
        effectEntries.values.groupingBy { it.outcome }.eachCount().let { byOutcome ->
            EffectOverview(
                applied = byOutcome[EffectStateStore.Outcome.APPLIED] ?: 0,
                reverted = byOutcome[EffectStateStore.Outcome.REVERTED] ?: 0,
                blocked = byOutcome[EffectStateStore.Outcome.BLOCKED] ?: 0,
                profileOnly = byOutcome[EffectStateStore.Outcome.PROFILE_ONLY] ?: 0,
            )
        }
    }

    // 恢复出的待重挂应用详情（一次性消费）
    // NB-15：key 不能挂 pendingAppDetailPackage —— effect 开头就把它置
    // null，期间任意一次重组（如 ShizukuMonitor 立即回调把状态从
    // NotRunning 翻成 Running —— 本应用核心场景必现）会让 key 变 null
    // → 正在挂起的 effect 被取消 → 进程死亡恢复的应用详情页静默丢失。
    // LaunchedEffect(Unit) 只跑一次，不受该 var 重组波动影响。
    LaunchedEffect(Unit) {
        val pkg = backStack.pendingAppDetailPackage ?: return@LaunchedEffect
        backStack.pendingAppDetailPackage = null
        val onAppManager = (backStack.current as? Screen.Tool)?.toolId == ToolCatalog.ID_APP_MANAGER
        if (!onAppManager) return@LaunchedEffect
        val app = registry.appInfoProvider.installedApps()
            .firstOrNull { it.packageName == pkg }
        if (app != null) backStack.push(Screen.AppManagerDetail(app))
    }

    // 插件本机状态版本号：安装 / 卸载 / 补丁应用后自增 —— 驱动插件中心
    // 「我的插件」分区、安装徽章与仪表盘统计重读磁盘。
    var pluginStateVersion by remember { mutableStateOf(0) }
    val bumpPluginState = { pluginStateVersion += 1 }
    val installedPluginIds = remember(pluginStateVersion) {
        registry.pluginInstaller.installed().map { it.id }.toSet()
    }

    BackHandler(enabled = backStack.canPop) { backStack.pop() }

    // 屏幕级状态保持（v0.8.5）：每个屏幕在 SaveableStateHolder 下组合 ——
    // push 详情页时旧屏的 rememberSaveable（列表滚动位置 / 入场已播标记）
    // 自动存入 holder；pop 回来时原位恢复。此前 AnimatedContent 直接换
    // 内容会销毁旧屏，返回后列表一律跳回顶部（用户明确反馈的痛点）。
    val stateHolder = rememberSaveableStateHolder()

    // N-UI-003 R05：底栏拖动态（由 AbyssGlassBottomBar 经 onDragStateChange
    // 上抛的恒定实例；null = 底栏尚未组合 / 非窄屏）。读值纪律见
    // NavDragState：组合期读整型态、draw 阶段读连续索引。
    var barDragState by remember { mutableStateOf<NavDragState?>(null) }

    // U2 收口③（M3E 改版 §5 导航壳行）：窗口宽度分级断点（600dp，
    // material3 窗口尺寸分级同源）—— 窄屏保留玻璃底栏布局（方案裁决：
    // 手机不换壳，玻璃只做装饰层）；中等/展开宽度走 NavigationSuite
    // Scaffold（rail 族），底栏让位后内容不再为悬浮胶囊预留大额底部净空
    // （保留 24dp 基础呼吸位，手势导航不误触）。
    val compactWidth = LocalConfiguration.current.screenWidthDp < 600
    val bottomClearance = if (compactWidth) AbyssBottomBarHeight + 24.dp else 24.dp

    // 系统移除动画（无障碍）→ 屏幕转场直切；卡片入场 / 按压反馈由
    // Motion.kt 同款开关各自把关。
    val reducedMotion = rememberReducedMotion()

    // ── N-ANIM-001 动画二 · 圆形揭示会话 ──────────────────────────
    // 会话三件：目标屏键（stateKey 同构）+ 点击圆心（组合根坐标系，由
    // GatedToolCard 的 revealOriginCapture 写回）+ 揭示进度 state。
    // 会话起 = NavHub onOpenTool 且圆心已捕获；会话终 = 下一次导航事件
    // 顺带清理（tab 切换 / push 非会话屏）—— POP 转场存续期不清（会话屏
    // 在 exit 内容里收缩收尾，提前摘 active 会闪现全屏，规格 §5）。
    var revealKey by remember { mutableStateOf<String?>(null) }
    val revealOrigin = remember { mutableStateOf<Offset?>(null) }
    val revealState = rememberAbyssCircularRevealState()
    // reveal 扩散 / 收缩的动效 spec（组合期取 —— LaunchedEffect 体非
    // Composable 上下文，与下方转场 spec 同款纪律）。
    val revealSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    // Mono 档（ARC-012「不引入新动效」）：会话不启用，分派回落既有
    // PUSH/POP 滑动淡切 + 容器变换（与 abyssSharedBounds 同款裁决）。
    val monoTheme = LocalMonoTheme.current
    LaunchedEffect(backStack.current, backStack.lastAction) {
        val key = revealKey ?: return@LaunchedEffect
        // Mono 档（ARC-012）：会话不驱动（修饰符侧同样原样返回，双闸一致）
        if (monoTheme) return@LaunchedEffect
        val top = backStack.current
        when {
            // push 会话屏：半径扩散（LaunchedEffect 在目标屏首帧组合后启动
            // —— 渲染完成再动画；首帧 fraction=0 全隐，零闪烁）。
            backStack.lastAction == NavAction.PUSH &&
                top.stateKey() == key && revealOrigin.value != null ->
                revealState.expand(revealSpec)
            // pop 离开会话屏：逆收缩回原点击点（与父页淡入并行；转场结束
            // exit 内容 dispose，会话屏收缩未完即销毁亦无可见跳变）。
            backStack.lastAction == NavAction.POP && top.stateKey() != key ->
                revealState.shrink(revealSpec)
            // tab 切换 / push 其他屏（含 ungated replace）：会话关闭，
            // 进度瞬归零（防残留 fraction=1 让下一次会话无水波）。
            else -> {
                revealKey = null
                revealState.reset()
            }
        }
    }

    CompositionLocalProvider(
        LocalGlassIntensity provides settings.glassIntensity,
        // 分级降级（v0.7.8）：NO_LENS 档全玻璃件跳过 AGSL lens，其余效果保留
        LocalGlassLensEnabled provides lensEnabled,
        // FEAT-042 精调三参：色散 / 边缘光泽 / 膜浓度（设置页实时可调，重启保持）
        LocalGlassChromatic provides settings.glassChromatic,
        // v0.11.17：边缘渐变光总开关 = 0 才是真的关 —— 整栏 top rim、液滴
        // 4d 流光与 Highlight 共用这一个系数（此前滑杆 0 仍见光带）。
        LocalGlassEdgeGlow provides if (settings.glassEdgeLightEnabled) {
            settings.glassEdgeGlow
        } else {
            0f
        },
        LocalGlassTintOpacity provides settings.glassTintOpacity,
        // v0.11.22：液态玻璃精调扩展（模糊 / 折射 / 液滴放大 / 色温）
        LocalGlassBlurScale provides settings.glassBlurScale,
        LocalGlassLensScale provides settings.glassLensScale,
        LocalGlassDropletMagnify provides settings.glassDropletMagnify,
        LocalGlassEdgeTint provides settings.glassEdgeTint,
        // ARC-013 §5.2 生效链：外观背景聚合快照（DC-013 单一事实源 =
        // SettingsRepository）→ 渲染层；Mono 档在快照上强制灰度（ADR-013-C）。
        // N-BG-001 §3.3 互斥：动态背景生效时静态层强制关（双背景不叠加），
        // 静态偏好值不动 —— 动态关闭即原样恢复（回滚零成本）。
        LocalAppearanceSettings provides appearanceSnapshot,
        // N-BG-010（FR-009/013/014 · P4）：裁决结论 + 帧心跳注入
        //（设置页状态诊断卡消费同一结论）。
        LocalWallpaperResolution provides sourceResolution,
        LocalWallpaperFrameHeartbeat provides wallpaperFrameHeartbeat,
        // N-WP-008 M0 · T1 语义快照（设置页色点 / 状态行消费；桥关 = null）。
        LocalWallpaperThemeSnapshot provides wallpaperBridge.theme,
        // N-BG-002 §3.2：背景派生玻璃档 / 采样策略 / 播放模式（单点 provide）。
        LocalBackgroundGlassProfile provides glassProfileEnum,
        LocalBackgroundGlassAdjustment provides glassAdjustment,
        LocalBackdropSourcePolicy provides resolvedBackground.samplePolicy,
        LocalPlaybackMode provides resolvedBackground.playback,
    ) {
        // N-WP-004 · 背景平面激活（静态壁纸 / 应用内壁纸 / 动态背景任一）
        // → 容器色板半透明化（壁纸从卡片下透出，「不透明的地方太多」修复）。
        // 嵌套 MaterialTheme 显式透传 typography / shapes / motionScheme
        //（嵌套不传即回落默认值，会静默丢失 M3E 排版与动效 —— N-WP-005
        // 补透传 motionScheme，恢复屏幕转场动效与外层主题的一致性）。
        // 无背景平面时色板原样。
        MaterialTheme(
            colorScheme = if (backdropActive) {
                MaterialTheme.colorScheme.translucentBackdropSurfaces()
            } else {
                MaterialTheme.colorScheme
            },
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            motionScheme = MaterialTheme.motionScheme,
        ) {
        // N-WP-008 M0 §5.1 改动点 3：T0 透传生效时根 Box 不绘制不透明底色
        //（窗口透明 + FLAG_SHOW_WALLPAPER，系统壁纸层直接透进来），
        // 只保留 scrim（对比度门禁保障，系数沿用 inAppWallpaperScrim()
        // 同款口径 —— T1 语义色 HINT 优先，wallpaperScrimOf 驱动）。
        val t0Scrim = wallpaperScrimOf(
            snapshot = wallpaperBridge.theme,
            darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f,
        )
        // N-WP-008 M0 §5.1 改动点 2：窗口侧透传同步（Activity 级 flag，
        // 与 MainActivity secureScreen 的 SideEffect 同款即时同步模式；
        // 透明 → WMS 合成系统壁纸窗口，含动态壁纸实时帧）。
        val activityWindow = (LocalContext.current as? android.app.Activity)?.window
        val fallbackBackgroundColor = androidx.core.content.ContextCompat.getColor(
            LocalContext.current,
            com.abyss.tools.R.color.abyss_background,
        )
        // 幂等同步（SideEffect 每次重组后执行 —— add/clear 幂等，频次无关；
        // 与 MainActivity secureScreen 同款模式）。
        androidx.compose.runtime.SideEffect {
            activityWindow?.let {
                WallpaperWindowController.apply(it, transparencyLive, fallbackBackgroundColor)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                // T0 生效：零底色 + 黑纱 scrim（壁纸直射，对比度保障）；
                // 否则：现状近黑底色逐字不变。
                .let { m ->
                    if (transparencyLive) {
                        // 黑纱 scrim 取 M3 scrim role（语义匹配 + token 门禁）。
                        m.background(MaterialTheme.colorScheme.scrim.copy(alpha = t0Scrim))
                    } else {
                        m.background(MaterialTheme.colorScheme.background)
                    }
                }
                // N-BG-005 §5 TOUCH：空白区拖动驱动背景视差（子内容消费的
                // 事件不扰动；只作用于可见播放面，不触发玻璃重录）。
                .touchParallax(enabled = interactionEnabled) { delta ->
                    touchParallaxOffset = Offset(
                        (touchParallaxOffset.x + delta.x).coerceIn(-0.2f, 0.2f),
                        (touchParallaxOffset.y + delta.y).coerceIn(-0.2f, 0.2f),
                    )
                },
        ) {
            // ── N-BG-002 §3.1 可见播放面（ADR-015 D-3 双平面之一）──────
            // 必须在采样源 Box 之外：30/24/15fps 全速播放，帧更新不使
            // 采样源玻璃重录；玻璃折射由采样面 BackdropSnapshotBridge
            // 按 ≤4 次/秒低频快照独立供给（重录仅由 SamplePolicy 驱动）。
            AnimatedBackgroundLayer(
                repo = backgroundRepo,
                // N-WP-008 M0：T0 透传接管渲染平面时本层让位（asset 置 null
                // —— 不与闸门静帧不降源冲突：透传是更高优先级源的接管，
                // 而非闸门拒绝；偏好不动，回滚零成本，§4.3 让位语义同构）。
                asset = if (transparencyLive) null else effectiveAsset,
                playback = resolvedBackground.playback,
                quality = resolvedBackground.quality,
                state = playbackState,
                scrim = backgroundScrim,
                parallax = parallaxOffset,
                loop = backgroundSpec.playback.loop,
                modifier = Modifier.fillMaxSize(),
            )
            // ── N-WP-002 可见播放面（应用内壁纸）─────────────────────
            // 与 AnimatedBackgroundLayer 同平面同纪律：在采样源 Box 之外
            // 30fps 全速播放，帧更新不触发玻璃重录；动态背景生效时本层
            // 不渲染（优先级：动态背景 > 应用内壁纸）。
            if (wallpaperRendered) {
                InAppWallpaperLayer(
                    theme = wallpaperController.theme,
                    speedFactor = wallpaperController.speedFactor,
                    modifier = Modifier.fillMaxSize(),
                    // DC-019（FR-006 / AC-004）：浅色蒙层从设置读入
                    //（默认 0.25，替代硬编码 0.7 洗白；深色 0.12 常量在
                    // 层内自理）。
                    scrimLight = settings.inAppScrimLight,
                    // N-WP-007（P2b · FR-001）：三面同源 —— 可见面场景按
                    // 设备逻辑尺寸建场（与采样面 / 壁纸页预览同一实例）。
                    device = device,
                    // FR-014：帧心跳回调（t 累加才跳，省电静帧不冒充）。
                    onFrameTick = { wallpaperFrameTicks += 1 },
                )
            }
            // 内容层 = 玻璃采样源：内容滚过底栏下方时被真实采样（采样源
            // 本体保留 —— 底栏折射需要它；页内玻璃卡不接 backdrop）。
            // （安全模式下无采样源 —— 修饰符链保持空操作，玻璃件全 Frosted）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (backdrop != null) Modifier.abyssBackdropSource(backdrop) else Modifier),
            ) {
                // ── N-BG-002 §3.1 玻璃采样面（双平面之二）──────────────
                // 采样源 Box 第一个子节点：按 SamplePolicy ≤1/≤4 次/秒把
                // 低频快照画进采样层（重录仅由采样档驱动）；动态背景关闭时
                // 零内容 —— 既有静态 AppearanceBackdrop 链路原样接管。
                //
                // N-BG-007 FR-017（R1，R-10 修复）：采样面收敛到**底栏采样
                // 区**（宽满 / 高 = 底栏 + 24dp）—— 旧全屏不透明快照把采样
                // 源 Box 之下 1mm 的可见播放面整层盖住，用户只能看到 ≤1fps
                // 低频快照；收敛后其余区域透出下层全速播放面，底栏玻璃仍
                // 录到背景快照（AC-008）；重录仍由 SamplePolicy 驱动不变。
                BackdropSnapshotBridge(
                    asset = if (resolvedBackground.active) effectiveAsset else null,
                    policy = resolvedBackground.samplePolicy,
                    quality = resolvedBackground.quality,
                    state = playbackState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(AbyssBottomBarHeight + 24.dp)
                        .align(Alignment.BottomCenter),
                )
                // ── N-WP-002 玻璃采样面（应用内壁纸）─────────────────
                // 与 BackdropSnapshotBridge 同位同口径：底栏采样区内以
                // ≤4 次/秒位图替换驱动玻璃重录（液态玻璃折射到壁纸，
                // 相位差 ≤250ms）；仅应用内壁纸渲染时占位，与
                // BackdropSnapshotBridge 互斥（动态背景优先）。
                if (wallpaperRendered) {
                    WallpaperGlassBridge(
                        theme = wallpaperController.theme,
                        speedFactor = wallpaperController.speedFactor,
                        // DC-019（FR-005 / AC-005）：采样档从设置读入
                        //（1 高清 / 2 默认 / 3 性能；重录 ≤4fps 不变）。
                        snapshotScale = settings.glassSnapshotScale,
                        // N-WP-007（P2b · FR-001）：三面同源 —— 采样面场景
                        // 与可见面同一设备逻辑尺寸（1/N 位图内等比缩放绘制）。
                        device = device,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(AbyssBottomBarHeight + 24.dp)
                            .align(Alignment.BottomCenter),
                    )
                }
                // ARC-013 §5.5：自定义背景层 —— 必须是采样源 Box 的第一个子
                // 节点（底栏 backdrop 才能采到背景，玻璃 / 模糊联动不丢层）；
                // 同时位于 AnimatedContent 之下，转场不带着背景一起动画化。
                // 解码 + 模糊全部 IO 后台静态预计算（ADR-013-B），零 GPU pass。
                // （N-BG-001 互斥：动态背景生效时本层由上方 LocalAppearanceSettings
                //  强制关，静态位图不再叠加。N-WP-002 同构：应用内壁纸渲染时
                //  本层同样强制关 —— 双背景不叠加。）
                // N-WP-007 / DC-019（P2b · FR-016）：L2 磨霜层参数从
                // 设置读入（默认关 = 零打扰；P4 落开关 UI 后用户可调）。
                AppearanceBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    frost = FrostSpec(
                        enabled = settings.frostEnabled,
                        intensity = settings.frostIntensity,
                    ),
                )
                // 屏幕转场（v0.7.6）：方向随返回栈语义 —— push 新页自右
                // 滑入（旧页视差左移让位），pop 反向，tab 平级淡切；
                // 系统移除动画时直切（无障碍，见 rememberReducedMotion）。
                //
                // N-UI-002 FR-005 / FR-009（D-04，§4.4）：10 处自写转场
                // duration tween 全部 → motionScheme 六 spec —— 滑动 =
                // defaultSpatialSpec（空间弹簧）、淡入淡出 = defaultEffectsSpec、
                // TAB 退出 = fastEffectsSpec（原 260/130ms 快退语义）。spec 在
                // 组合期取（transitionSpec lambda 非组合上下文）；返回栈序列化
                // token、栈模型与方向语义（it/4 视差、-it/6 让位）零改动。
                val screenSlideSpec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                val screenFadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                val screenFadeFastSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                // N-ANIM-001 动画一：TAB 扫动位移 spec（空间 fast 档，点按切页
                // 快速扫过；轻淡切沿用上方两档，零自写 tween —— T3a 红线）。
                val tabSweepSpec = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.IntOffset>()
                // N-UI-003 R05 v2：正式路由是四个 tab 页 SaveableStateProvider 的
                // 唯一组合方（单调用点）—— 拖动期间不改 backStack、不 push/pop，
                // 路由提交发生在吸附动画收尾（endDrag onSettle → selectTab）；
                // 页面侧拖动反馈由容器 graphicsLayer 承担（见下方 else 分支）。
                val composeScreen: @Composable (Screen) -> Unit = { screen ->
                    stateHolder.SaveableStateProvider(key = screen.stateKey()) {
                        when (screen) {
                            Screen.Dashboard -> DashboardScreen(
                                // 玻璃采样收敛（v0.8.0）：真实液态玻璃仅底栏一处 ——
                                // 页内玻璃卡全 Frosted（GPU 驱动崩溃排查中，页内玻璃
                                // 后续再设计；恢复 = 本参数传回 backdrop 即可）
                                backdrop = null,
                                updateManager = registry.updateManager,
                                // N-ANIM-001：非 NavHub 入口清会话（防 push
                                // 同键屏误用旧圆心），走既有滑动淡切。
                                onOpenTool = {
                                    revealKey = null
                                    backStack.push(Screen.Tool(it))
                                },
                                // N-UI-003 R07：统计/插件生态/路线图下线，仪表盘
                                // 不再拉插件索引（省一次首页网络请求）；插件入口
                                // 统一底部「插件」tab。
                                bottomClearance = bottomClearance,
                                // N-UI-003 R08：快捷工具自定义（abyss_settings 单一
                                // 事实源；读写均经 SettingsRepository）。
                                quickToolIds = settings.quickToolIds,
                                onQuickToolsChange = { settings.quickToolIds = it },
                                autoCheckUpdates = settings.checkOnLaunch,
                                shizukuUi = shizukuStatus.toShizukuUi(),
                                installPermGranted = registry.installPermGranted(),
                                snapshot = privilegeSnapshot,
                                onOpenCapability = onOpenCapability,
                                // U3（M3E 改版 §6.1）：app 壳从 core:shell 登记簿映射
                                // 四态计数（与 shizukuUi 的壳层映射模式同构）。
                                effectOverview = effectOverview,
                                // U3 收口（M3E 改版 §6.1）：概览格 → 诊断中心
                                // （N-EXP-003 v0.3 时间线页）
                                onOpenDiagnostics = {
                                    backStack.push(
                                        Screen.SettingsSection(SettingsSections.DIAGNOSTICS),
                                    )
                                },
                            )

                            Screen.NavHub -> NavHubScreen(
                                bottomClearance = bottomClearance,
                                // N-ANIM-001 动画二：圆心已捕获（GatedToolCard 的
                                // revealOriginCapture）→ 建 reveal 会话（目标屏键
                                // + 圆心），push 转场分派为圆形扩散；圆心缺失
                                //（分页壳 / 进程恢复）→ 既有滑动淡切。
                                onOpenTool = { id ->
                                    revealOrigin.value?.let { center ->
                                        revealKey = "tool:$id"
                                        revealState.center = center
                                    }
                                    backStack.push(Screen.Tool(id))
                                },
                                snapshot = privilegeSnapshot,
                            )

                            Screen.Settings -> SettingsScreen(
                                settings = registry.settings,
                                // FEAT-035：分区入口 → push 子页（栈深 2、底栏隐藏）
                                onOpenSection = { backStack.push(Screen.SettingsSection(it)) },
                                launcherIcons = registry.launcherIconGateway,
                                bottomClearance = bottomClearance,
                            )

                            is Screen.SettingsSection -> SettingsSectionScreen(
                                sectionId = screen.sectionId,
                                settings = registry.settings,
                                updateManager = registry.updateManager,
                                versionName = AppInfo.VERSION_NAME,
                                launcherIcons = registry.launcherIconGateway,
                                onClearPluginCache = { registry.pluginInstaller.clearCache() },
                                onRestartOnboarding = onReopenOnboarding,
                                // N-EXP-002：会话分区接线（全局单例 + 撤销中心人话出口）
                                sessionLog = registry.sessionLog,
                                onUndoEvent = { eventId ->
                                    registry.undoCenter.undo(eventId).humanMessage()
                                },
                                onBack = { backStack.pop() },
                                // N-BG-001 §3.2：动态背景族注入（手动 DI，
                                // feature:settings 不反向依赖 app）。
                                backgroundRepository = registry.backgroundRepository,
                                mpkgExtractor = registry.mpkgExtractor,
                                systemWallpaperGateway = registry.systemWallpaperGateway,
                                // N-BG-009：扫描本机壁纸包入口（返回栈 push）。
                                onOpenMpkgScan = { backStack.push(Screen.MpkgScan) },
                                // N-UI-005：外观三级详情页入口（返回栈 push）。
                                onOpenAppearanceDetail = { pageId ->
                                    backStack.push(Screen.AppearanceDetail(pageId))
                                },
                            )

                            // N-UI-005 · 外观三级详情页（设置 → 界面 → 详情）
                            is Screen.AppearanceDetail -> AppearanceDetailScreen(
                                pageId = screen.pageId,
                                settings = registry.settings,
                                launcherIcons = registry.launcherIconGateway,
                                onBack = { backStack.pop() },
                                backgroundRepository = registry.backgroundRepository,
                                mpkgExtractor = registry.mpkgExtractor,
                                systemWallpaperGateway = registry.systemWallpaperGateway,
                                onOpenMpkgScan = { backStack.push(Screen.MpkgScan) },
                            )

                            // N-BG-009：.mpkg 全机扫描与扫描件预览（手动 DI：
                            // 扫描内核 / 索引仓储 / 导入链均来自 ServiceRegistry；
                            // 纯用户发起前台协程，零 FGS 零后台任务）。
                            Screen.MpkgScan -> MpkgScanScreen(
                                settings = registry.settings,
                                repo = registry.backgroundRepository,
                                mpkg = registry.mpkgExtractor,
                                scanner = registry.mpkgScanner,
                                store = registry.mpkgScanStore,
                                // N-WP-002：图片壁纸应用接线（替换语义单点裁决）。
                                wallpaper = wallpaperController,
                                applyOpenAssociation = { enabled ->
                                    MpkgOpenAssociation.apply(appContext, enabled)
                                },
                                onBack = { backStack.pop() },
                            )

                            // FEAT-034 FR-004：插件中心升为顶层 tab —— onBack = null
                            //（无返回箭头），标题与 tab 文案一致；详情页语义零变化。
                            Screen.PluginHub -> PluginHubScreen(
                                repository = registry.pluginRepository,
                                channelClient = registry.channelClient,
                                installer = registry.pluginInstaller,
                                onBack = null,
                                onOpenPlugin = { backStack.push(Screen.PluginDetail(it)) },
                                stateVersion = pluginStateVersion,
                                onPluginsChanged = bumpPluginState,
                                mirrorRouter = registry.mirrorRouter,
                                mirrorPreference = settings.downloadMirror,
                                onMirrorPreference = { settings.downloadMirror = it },
                                title = "插件",
                                // FEAT-037：深渊agent 置顶直达
                                agentRelease = registry.agentRelease,
                            )

                            is Screen.PluginDetail -> PluginDetailScreen(
                                pluginId = screen.pluginId,
                                repository = registry.pluginRepository,
                                channelClient = registry.channelClient,
                                installer = registry.pluginInstaller,
                                // 玻璃采样收敛（v0.8.0）：同 Dashboard —— 页内玻璃全 Frosted
                                backdrop = null,
                                onBack = { backStack.pop() },
                                onPluginsChanged = bumpPluginState,
                                // v0.11.22：安装后可直达内置守护页（深渊守护插件）
                                onEnterPlugin = if (screen.pluginId == "abyss-plugin-virus-guard") {
                                    { backStack.push(Screen.Tool(ToolCatalog.ID_ABYSS_GUARD)) }
                                } else {
                                    null
                                },
                            )

                            is Screen.AppManagerDetail -> AppDetailScreen(
                                app = screen.app,
                                provider = registry.appInfoProvider,
                                gateway = registry.shellGateway,
                                shizukuStatus = shizukuStatus,
                                onRequestShizukuPermission = onRequestShizukuPermission,
                                onOpenShizuku = onOpenShizuku,
                                onBack = { backStack.pop() },
                            )

                            is Screen.Tool -> {
                                // FEAT-039 FR-006 路由裁决 + NB-30 会话内粘性：
                                // 首次满足门槛即记账（markGatePassed），此后能力中途
                                // 丢失不把已进入的功能页换回门禁页（页内守卫横幅 /
                                // 网关二次校验兜底）；进程重建后标记丢失，以实时
                                // 快照重新裁决 —— 与旧「每次重组重判」的差别只在
                                // 会话内降级不丢页，未解锁用户仍一律进门禁页。
                                val gateTool = ToolCatalog.byId(screen.toolId)
                                val allowedNow = privilegeSnapshot.allows(gateTool?.access?.required ?: emptySet())
                                val gateKey = screen.stateKey()
                                if (!screen.ungated && gateTool != null && allowedNow) {
                                    backStack.markGatePassed(gateKey)
                                }
                                val gateOpen = screen.ungated || gateTool == null || allowedNow ||
                                    backStack.isGatePassed(gateKey)
                                if (gateTool != null && !gateOpen) {
                                    // v0.11.17：受限模式不能当「绕过 Shizuku 授权」的后门 ——
                                    // 只要求 SHIZUKU_SHELL 的模式一律不计入，否则「任一模式
                                    // 可用」会让整页可进，而页内每个动作仍被 Shizuku 拦住。
                                    val anyModeUsable = gateTool.access.modes
                                        .filterNot { Capability.SHIZUKU_SHELL in it.required }
                                        .filterNot { it.deprecated }
                                        .any { privilegeSnapshot.allows(it.required) }
                                    ToolScreen(
                                        toolId = screen.toolId,
                                        onOpenPlugin = { pluginId ->
                                            if (pluginId.isBlank()) backStack.selectTab(2)
                                            else backStack.push(Screen.PluginDetail(pluginId))
                                        },
                                        onBack = { backStack.pop() },
                                        snapshot = privilegeSnapshot,
                                        onOpenCapability = onOpenCapability,
                                        installedPluginIds = installedPluginIds,
                                        onEnterUngated = if (anyModeUsable) {
                                            { backStack.replace(Screen.Tool(screen.toolId, ungated = true)) }
                                        } else {
                                            null
                                        },
                                    )
                                } else when (screen.toolId) {
                                // ── 伪装四件套（v0.3 内置化：真实功能页）──────────
                                ToolCatalog.ID_BATTERY_DISGUISE -> BatterySpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                ToolCatalog.ID_MODEL_DISGUISE -> ModelSpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                ToolCatalog.ID_SIGNAL_DISGUISE -> SignalSpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                ToolCatalog.ID_LOCATION_DISGUISE -> LocationSpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                // ── v0.4：七个内置工具落地真实功能页 ──────────────────
                                ToolCatalog.ID_APP_MANAGER -> AppManagerScreen(
                                    provider = registry.appInfoProvider,
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    onOpenApp = { backStack.push(Screen.AppManagerDetail(it)) },
                                )

                                ToolCatalog.ID_SHIZUKU_KIT -> ShizukuKitScreen(
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_QR_CRAFT -> QrCraftScreen(
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_TASK_BLUEPRINT -> BlueprintScreen(
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_AUTOMATION -> BlueprintScreen(
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    initialTab = BlueprintTab.AUTOMATION,
                                )

                                ToolCatalog.ID_DYNAMIC_ISLAND -> IslandScreen(
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_LIVE_WALLPAPER -> WallpaperScreen(
                                    wallpaper = wallpaperController,
                                    staticBackgroundActive = settings.bgEnabled && settings.bgUri != null,
                                    dynamicBackgroundActive = resolvedBackground.active,
                                    // N-WP-002：替换语义 —— 应用时动态背景让位
                                    //（同步调用，与 DynamicBackgroundCard 关闭确认同款纪律；
                                    // 失败留诊断不静默，不影响本地状态翻转）。
                                    onYieldDynamicBackground = {
                                        backgroundRepo.disable()
                                            .onFailure { failure ->
                                                com.abyss.tools.core.common.diagnostics.DiagnosticsLog.warn(
                                                    com.abyss.tools.core.common.diagnostics.DiagnosticsLog.Kind.GENERAL,
                                                    subject = "in-app-wallpaper",
                                                    message = "动态背景让位失败：${failure.javaClass.simpleName}",
                                                )
                                            }
                                    },
                                    onBack = { backStack.pop() },
                                )

                                // ── v0.8.0：六插件内置化 + 新能力落地真实功能页 ──────
                                ToolCatalog.ID_TERMINAL -> TerminalScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_SCRIPT_LAB -> ScriptLabScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    // N-SCR-001 / N-EXP-002：签名脚本仓库 + 会话日志入账
                                    scriptRepository = registry.scriptRepository,
                                    sessionLog = registry.sessionLog,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_SANDBOX_SPACE, ToolCatalog.ID_DUAL_OPEN -> SandboxScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_MEDIA_LAB -> MediaLabScreen(
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_NET_AUDIT -> NetAuditScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-DL-001：多线程下载器（零能力门槛，快照流驱动）──
                                ToolCatalog.ID_DOWNLOADER -> DownloaderScreen(
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_BACKUP -> BackupScreen(
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_SYS_CONTROL -> SysControlScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_WIDGET_STUDIO -> WidgetStudioScreen(
                                    // N-ANIM-001：非 NavHub 入口清会话（同仪表盘）。
                                    onOpenTool = {
                                        revealKey = null
                                        backStack.push(Screen.Tool(it))
                                    },
                                    onBack = { backStack.pop() },
                                )

                                // ── N-PRV-001（v0.10.10）：隐私守卫占位转正 ──
                                ToolCatalog.ID_PRIVACY_GUARD -> PrivacyGuardScreen(
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    secureScreen = settings.secureScreen,
                                    onSecureScreenChange = { settings.secureScreen = it },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                // ── N-BAT-001（v0.10.11）：电池与性能占位转正 ──
                                ToolCatalog.ID_BATTERY_DOCTOR -> BatteryDoctorScreen(
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                // ── N-DO-001（v0.10.19）：设备管理器能力面板 ──
                                ToolCatalog.ID_DEVICE_ADMIN -> DeviceAdminScreen(
                                    gateway = registry.devicePolicyGateway,
                                    snapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                    onBack = { backStack.pop() },
                                )

                                // ── 深渊护盾（病毒拦截 / 锁机自救：音量键触发 + 应急处置）──
                                ToolCatalog.ID_ABYSS_GUARD -> GuardScreen(
                                    gateway = registry.shellGateway,
                                    shizukuStatus = shizukuStatus,
                                    settings = registry.guardSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                // v0.11.22：病毒拦截插件（已更名「深渊守护」）安装后
                                // 直接进入内置守护页；未安装则保留插件承载说明页。
                                ToolCatalog.ID_VIRUS_GUARD -> {
                                    if ("abyss-plugin-virus-guard" in installedPluginIds) {
                                        GuardScreen(
                                            gateway = registry.shellGateway,
                                            shizukuStatus = shizukuStatus,
                                            settings = registry.guardSettings,
                                            onRequestShizukuPermission = onRequestShizukuPermission,
                                            onOpenShizuku = onOpenShizuku,
                                            onBack = { backStack.pop() },
                                        )
                                    } else {
                                        ToolScreen(
                                            toolId = screen.toolId,
                                            onOpenPlugin = { pluginId ->
                                                backStack.push(Screen.PluginDetail(pluginId))
                                            },
                                            onBack = { backStack.pop() },
                                            installedPluginIds = installedPluginIds,
                                        )
                                    }
                                }

                                // ── SHL-008（v0.11.14）：Provider 能力探测（只读诊断）──
                                ToolCatalog.ID_PROVIDER_PROBE -> ProviderProbeScreen(
                                    shizukuStatus = shizukuStatus,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-SCN-001（v0.12 M3）：场景化性能引擎 ──
                                ToolCatalog.ID_SCENARIO_ENGINE -> ScenarioScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.shellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-VIZ-001（v0.12 M3）：设备健康时间线（本地遥测）──
                                ToolCatalog.ID_TELEMETRY -> TelemetryScreen(
                                    onBack = { backStack.pop() },
                                )

                                // ── 其余工具：通用占位页（内置卡 / 插件卡 / 路线图卡）──
                                    else -> ToolScreen(
                                        toolId = screen.toolId,
                                        onOpenPlugin = { pluginId ->
                                            if (pluginId.isBlank()) {
                                                // FEAT-034 AC-007：全 app 只有一个插件中心
                                                // 深度 —— 统一落顶层「插件」tab，不再 push
                                                // 二级插件中心页。
                                                backStack.selectTab(2)
                                            } else {
                                                backStack.push(Screen.PluginDetail(pluginId))
                                            }
                                        },
                                        onBack = { backStack.pop() },
                                        installedPluginIds = installedPluginIds,
                                        onEnterPlugin = if (screen.toolId == ToolCatalog.ID_VIRUS_GUARD) {
                                            { backStack.push(Screen.Tool(ToolCatalog.ID_ABYSS_GUARD)) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                // U2 收口③（M3E 改版 §5 导航壳行）+ N-UI-003 R04/R05：内容槽
                // 提取为 lambda，供窄屏直排与 NavigationSuiteScaffold 两分支
                // 共用 —— AnimatedContent / 返回栈 / SaveableStateHolder 语义
                // 零改动；内部组合统一走 composeScreen（预览层同源）。
                val screenHost: @Composable () -> Unit = {
                    // 过渡动画优化（容器变换）：屏幕壳唯一的共享过渡作用域，
                    // 且仅包裹内容槽（液态玻璃底栏在作用域外，零 lookahead 开销）。
                    // 来源卡（GatedToolCard / PluginCard）与目标详情页经两个
                    // CompositionLocal 相遇；未接线 / 无匹配来源 / 无障碍 /
                    // Mono 档优雅降级为既有滑动淡切（见 SharedTransition.kt）。
                    SharedTransitionScope { sharedScopeModifier ->
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this,
                            // N-ANIM-001 动画二：点击圆心槽注入内容树（来源卡
                            // GatedToolCard 的 revealOriginCapture 消费；分页壳
                            // 独立组合树 / 预览读 null → 零捕获零开销）。
                            LocalCircularRevealOrigin provides revealOrigin,
                        ) {
                            // N-ANIM-001：reveal 会话有效判定（组合期取一次，
                            // transitionSpec lambda 内消费 —— 与 spec 同款纪律）。
                            val revealSession =
                                revealKey != null && revealOrigin.value != null && !monoTheme
                            AnimatedContent(
                                // 共享过渡作用域根修饰符（库要求挂最顶层子节点：
                                // 取根坐标 + 建 overlay —— 共享 bounds 的渲染层；
                                // 单子节点无 zIndex 顾虑，AnimatedContent 即根）。
                                modifier = sharedScopeModifier,
                                targetState = backStack.current,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        when (backStack.lastAction) {
                                            // N-UI-003 R04：位移植收敛 it/4、it/6 → it/8、it/12
                                            // （小幅让位，不做大幅滑屏）+ fast 淡入；方向语义不变。
                                            // N-ANIM-001 动画二：reveal 会话 push —— 新页
                                            // snap 立即接管 alpha（圆形扩散由内容槽
                                            // abyssCircularReveal 呈现），旧页下层渐隐让位
                                            //（水波纹盖过旧页）；非会话 push 逐字不变。
                                            NavAction.PUSH ->
                                                if (revealSession && targetState.stateKey() == revealKey) {
                                                    fadeIn(animationSpec = snap()) togetherWith
                                                        fadeOut(screenFadeSpec)
                                                } else {
                                                    (slideInHorizontally(screenSlideSpec) { it / 8 } + fadeIn(screenFadeFastSpec)) togetherWith
                                                        (slideOutHorizontally(screenSlideSpec) { -it / 12 } + fadeOut(screenFadeFastSpec))
                                                }
                                            // N-ANIM-001：reveal 会话 pop —— 旧页
                                            // ExitTransition.None 保留至转场结束（收缩在
                                            // exit 内容里收尾），父页下层淡入同步 —— 圆
                                            // 收缩逐渐露出父页；非会话 pop 逐字不变。
                                            NavAction.POP ->
                                                if (revealSession && initialState.stateKey() == revealKey) {
                                                    fadeIn(screenFadeSpec) togetherWith
                                                        ExitTransition.None
                                                } else {
                                                    (slideInHorizontally(screenSlideSpec) { -it / 12 } + fadeIn(screenFadeFastSpec)) togetherWith
                                                        (slideOutHorizontally(screenSlideSpec) { it / 8 } + fadeOut(screenFadeFastSpec))
                                                }
                                            // N-ANIM-001 动画一 · 横向全景平移（Shared
                                            // Axis X）：纯 X 轴位移，新页 / 旧页 1:1 反向
                                            //（任意时刻首尾相接，履带语义），方向随
                                            // tabDirection；无缩放、无纵向位移、轻淡切
                                            //（fast 档，M3 SharedAxis 同款，非剧烈透明度
                                            // 变化）。旧 R04 的 scale+dip 档位随本规格下线。
                                            NavAction.TAB -> {
                                                val sweep = backStack.tabDirection
                                                if (sweep == 0) {
                                                    // 进程恢复 / 同键重按：轻淡切（零位移）
                                                    fadeIn(screenFadeSpec) togetherWith
                                                        fadeOut(screenFadeFastSpec)
                                                } else {
                                                    (slideInHorizontally(tabSweepSpec) { sweep * it } +
                                                        fadeIn(screenFadeSpec)) togetherWith
                                                        (slideOutHorizontally(tabSweepSpec) { sweep * -it } +
                                                            fadeOut(screenFadeFastSpec))
                                                }
                                            }
                                        }
                                    }
                                },
                                label = "abyss-screen",
                            ) { screen ->
                                // N-WP-003 变更记录 0.3 · 页面透明化后的转场防叠影：
                                // 各页根布局不再自涂不透明底色（背景平面 —— 静态壁纸 /
                                // 应用内壁纸 / 动态背景 —— 从页面下透出），静止态页面
                                // 透明；转场进行中铺一层底色，避免双页内容短暂叠影
                                // （转场即整页滑入/淡切，语义仍是「换页」而非「透页」。
                                // 容器变换命中时该 overlay 随 bounds 一起进 overlay 层，
                                // 叠影防护语义不变）。
                                //
                                // N-WP-006 · 防叠影底色背景感知化：背景平面激活
                                // （backdropActive）时底色降为 0.55 半透明并按
                                // screenFadeSpec 渐入渐出；无背景平面时保持 1.0 原语义。
                                // 静止态 alpha=0 不挂 background 层，零常态 overdraw。
                                // 无障碍直切（reducedMotion）isRunning 瞬时翻转，alpha
                                // 恒 0 —— 不引入新闪屏。N-UI-003 R04 只叠加 scale/位移，
                                // 本 overlay 判定逻辑零改动（§13 边界）。
                                val transitionRunning = this.transition.isRunning
                                // 复用 screenFadeSpec（defaultEffectsSpec，M3E 动效
                                // 归口 —— 自写 tween 属 ui-token-lint T3a 红线）
                                val transitionOverlayAlpha by animateFloatAsState(
                                    targetValue = when {
                                        !transitionRunning -> 0f
                                        backdropActive -> 0.55f
                                        else -> 1f
                                    },
                                    animationSpec = screenFadeSpec,
                                    label = "screen-transition-overlay",
                                )
                                // 容器变换目标端（过渡动画优化）：详情页容器与来源卡
                                // 同 key —— push/pop 期间 bounds 空间连续；key = null
                                // 的屏不参与，无匹配来源时 sharedBounds 自动零效果，
                                // 均退回既有滑动淡切，零特殊分支。
                                //
                                // N-ANIM-001 转场分派：reveal 会话屏不挂目标键
                                //（圆形扩散与 bounds 形变互斥，两动画叠加会打架；
                                // 来源键保留、无匹配自动零效果 —— 插件卡容器变换
                                // 链路零改动）；reveal 修饰符同样仅会话屏 active
                                //（四重降级后非会话屏全显，PR #223 语义不回退）。
                                val revealScreen =
                                    revealSession && screen.stateKey() == revealKey
                                val sharedBoundsKey =
                                    if (revealScreen) null else screen.sharedBoundsKey()
                                CompositionLocalProvider(
                                    LocalNavAnimatedVisibilityScope provides this,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            // N-ANIM-001：圆形揭示（会话屏以点击点
                                            // 为圆心裁剪 + 内容淡入；非会话屏 / 无障碍 /
                                            // Mono / 未接线原样返回）
                                            .abyssCircularReveal(
                                                state = revealState,
                                                active = revealScreen,
                                            )
                                            .then(
                                                if (sharedBoundsKey != null) {
                                                    Modifier.abyssSharedBounds(sharedBoundsKey)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .then(
                                                if (transitionOverlayAlpha > 0.005f) {
                                                    Modifier.background(
                                                        MaterialTheme.colorScheme.background.copy(
                                                            alpha = transitionOverlayAlpha,
                                                        )
                                                    )
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                    ) {
                                        composeScreen(screen)
                                    }
                                }
                            }
                        }
                    }
                }
                // ── U2 收口③：窗口自适应导航派发（§5 验收：三种窗口切换不丢栈）──
                // 窄屏（<600dp）保留既有玻璃底栏布局（方案裁决：手机不换壳，
                // 玻璃只做装饰层）；中等/展开宽度包进 NavigationSuiteScaffold
                // （material3-adaptive-navigation-suite 1.5.0，BOM 既带）——
                // 按 WindowAdaptiveInfo 自动在六型导航形态间切换（1.5.0 起
                // shortNavigationBar* / wideNavigationRail* 官方裁决，不硬编码
                // 单型）；详情页（stack > 1）沿用「导航隐藏」既有语义。
                // ── N-UI-003 R05 v2（回退方案落地，v0.11.82 P0 崩溃修正）────
                // 双页拖动预览被三重 runtime 契约证死（N-UI-003 0.4 变更记录
                // 有完整裁决）：① 同键 SaveableStateProvider 并存触发
                // require(key !in registries) 卫语句 —— 首拖必崩；② provider
                // 恢复在组合期读 savedStates、退场落笔在应用期 onDispose，
                // 同帧互换必读空 map；③ rememberSaveable autoKey 源自组合位置
                // 复合键哈希，跨调用点（预览层 vs AnimatedContent）永不匹配，
                // holder 接力成功、内层状态仍全新（Robolectric 实证），而
                // movableContent 与 AnimatedContent 转场不兼容（同时调用非法）。
                // 故拖动页反馈降级为 draw-phase 缩淡形变：正式路由全程不离场
                // （provider 零进出，状态零风险、零重组），落点吸附收尾提交
                // 路由走既有 R04 TAB 过渡。拖动态读纪律不变：仅 graphicsLayer
                // （draw 阶段）读 NavDragState（其设计消费模式）。
                if (!compactWidth && backStack.showBottomBar) {
                    NavigationSuiteScaffold(
                        navigationSuiteItems = {
                            bottomItems.forEachIndexed { index, item ->
                                item(
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(item.label) },
                                    selected = backStack.tabIndex == index,
                                    onClick = { backStack.selectTab(index) },
                                )
                            }
                        },
                        // N-BG-002 §3.1 层级语义修复（U2③ 缺陷收口）：scaffold
                        // 容器必须透明 —— 默认 containerColor =
                        // colorScheme.background（不透明 Surface）会把采样源 Box
                        // 下方的背景平面（动态背景 / 应用内壁纸 / 静态
                        // AppearanceBackdrop）整层盖住，中/宽屏（≥600dp）丢失
                        // 全部背景能力，与窄屏玻璃底栏「背景可见」的层级语义
                        // 冲突。透明化后背景透出；rail 语义层（选中指示器 /
                        // item 配色）仍走 M3 默认，M3 语义与玻璃装饰各归其位。
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                        // rail / 底栏容器同口径透明：calculateFromAdaptiveInfo
                        // 在宽屏矮窗口（minHeight compact）或 tabletop 姿态
                        // 派发 NavigationBar 型 —— 该型容器色也必须让背景透出。
                        navigationSuiteColors = NavigationSuiteDefaults.colors(
                            wideNavigationRailColors = WideNavigationRailDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onBackground,
                            ),
                            navigationBarContainerColor = Color.Transparent,
                        ),
                    ) {
                        screenHost()
                    }
                } else {
                    // 拖动页反馈（窄屏顶层 tab 专属；graphicsLayer 内读拖动态 =
                    // draw 阶段读，拖动全程零重组）：拖得越远页越缩淡（半程达
                    // 上限），吸附收尾提交路由后 frac 归零形变解除，R04 TAB
                    // 过渡落位。中/宽屏无拖拽（NavigationSuiteScaffold 分支
                    // 不包裹），详情页无底栏 barDragState 恒 null（恒等）。
                    Box(
                        modifier = Modifier.graphicsLayer {
                            val ds = barDragState ?: return@graphicsLayer
                            if (!ds.dragging && !ds.settling) return@graphicsLayer
                            val frac = abs(ds.continuousIndex - backStack.tabIndex)
                                .coerceIn(0f, 1f)
                            val eased = frac * 0.5f
                            val s = 1f - 0.06f * eased
                            alpha = 1f - 0.45f * eased
                            scaleX = s
                            scaleY = s
                        },
                    ) {
                        screenHost()
                    }
                }
            }

            // 液态玻璃底栏（悬浮于内容之上，真实折射背后内容）—— U2 收口③：
            // 仅窄屏渲染；中/宽屏由 NavigationSuiteScaffold 的 rail 族接管。
            if (backStack.showBottomBar && compactWidth) {
                // ARC-012 §7.5：Mono 档底栏为全宽实底栏（非悬浮胶囊）——
                // 去掉玻璃胶囊的悬浮边距，紧贴屏幕边缘 + 安全区。
                val monoBar = LocalMonoTheme.current
                AbyssGlassBottomBar(
                    backdrop = backdrop,
                    items = bottomItems,
                    selectedIndex = backStack.tabIndex,
                    onSelect = { backStack.selectTab(it) },
                    // FEAT-033：滑动指示器双样式（FROSTED 默认 / CLEAR 清透玻璃）；
                    // 档位只换 droplet 绘制参数，不进 motion 的 remember key。
                    indicatorStyle = settings.navIndicatorStyle,
                    // N-UI-003 R05：拖动态上抛（实例恒定；松手吸附收尾才提交路由）
                    onDragStateChange = { barDragState = it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .then(
                            if (monoBar) {
                                Modifier
                            } else {
                                Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            },
                        ),
                )
            }
        }
        }
    }
}

/** core:shell 状态 → 仪表盘徽章语义。 */
private fun ShizukuStatus.toShizukuUi(): ShizukuUi = when (val s = this) {
    ShizukuStatus.NotRunning -> ShizukuUi.NotRunning
    is ShizukuStatus.Running ->
        if (s.authorized) ShizukuUi.Authorized else ShizukuUi.RunningUnauthorized
}
