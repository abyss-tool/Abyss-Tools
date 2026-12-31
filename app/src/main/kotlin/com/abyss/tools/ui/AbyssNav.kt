package com.abyss.tools.ui

/**
 * P8-A · AbyssRoot.kt 拆分产物（N-ENG-012 台账销记批）。
 * 提取式迁移：代码逐字保留，行为零变化；可见性仅按跨文件引用最小放宽。
 */
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.glass.AbyssGlassBottomBar
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.feature.appmgr.AbyssAppInfo
import com.abyss.tools.feature.navhub.ToolScreen
import com.abyss.tools.feature.settings.SettingsSections
import com.abyss.tools.feature.settings.AppearanceDetailPages
import kotlin.math.sign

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

    /** FEAT-048：anurjs 模块库（第 5 个 tab「脚本」的根页）。 */
    data object Anur : Screen

    /** FEAT-048：模块详情与运行容器。 */
    data class AnurDetail(val moduleId: String) : Screen

    /** FEAT-048：审计与总线接线台。 */
    data object AnurAudit : Screen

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
     * N-NXS-001 M4：归墟引擎控制台独立页。主入口在仪表盘首屏「归墟引擎」卡
     *（工具箱页头 / 设置权限分区两处同构入口），不新增第五个 tab。
     */
    data object Nexus : Screen

    /**
     * N-UI-005 · 外观三级详情页（设置 → 界面 → 详情）：pageId ∈
     * AppearanceDetailPages（壁纸与背景 / 玻璃与液滴 / 应用图标），
     * 未知 id fail-closed 丢弃（与 SettingsSection 同纪律）。
     */
    data class AppearanceDetail(val pageId: String) : Screen

    /** 主题中心（设置 → 界面 → 主题汇聚页）：全部主题 + 每档主题设置入口。 */
    data object ThemeHub : Screen

    /** 主题设置页（主题中心 → 某款主题；themeId = AppearanceThemeId.name）。 */
    data class ThemeSettings(val themeId: String) : Screen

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
    Screen.Anur -> "anur"
    Screen.AnurAudit -> "anur:audit"
    is Screen.AnurDetail -> "anur:$moduleId"
    is Screen.SettingsSection -> "settings:$sectionId"
    Screen.Nexus -> "nexus"
    is Screen.AppearanceDetail -> "appearance:$pageId"
    Screen.ThemeHub -> "theme_hub"
    is Screen.ThemeSettings -> "theme_settings:$themeId"
    is Screen.PluginDetail -> "plugin:$pluginId"
    is Screen.Tool -> if (ungated) "tool!:$toolId" else "tool:$toolId"
    is Screen.AppManagerDetail -> "appmgr:${app.packageName}"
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
            Screen.Anur -> 4
            // 详情页（FEAT-034 FR-002）：底栏隐藏（showBottomBar == false），
            // 无 tab 语义 —— fail-closed 返回越界值，绝不误高亮任何一格。
            is Screen.PluginDetail, is Screen.Tool, is Screen.AppManagerDetail,
            is Screen.SettingsSection, Screen.MpkgScan, is Screen.AppearanceDetail,
            Screen.ThemeHub, is Screen.ThemeSettings,
            is Screen.AnurDetail, Screen.AnurAudit, Screen.Nexus,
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
            4 -> Screen.Anur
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
            Screen.Anur -> TOKEN_ANUR
            Screen.AnurAudit -> TOKEN_ANUR_AUDIT
            is Screen.AnurDetail -> "$PREFIX_ANUR${screen.moduleId}"
            is Screen.SettingsSection -> "$PREFIX_SETTINGS${screen.sectionId}"
            Screen.Nexus -> TOKEN_NEXUS
            is Screen.AppearanceDetail -> "$PREFIX_APPEARANCE${screen.pageId}"
            Screen.ThemeHub -> TOKEN_THEME_HUB
            is Screen.ThemeSettings -> "$PREFIX_THEME_SETTINGS${screen.themeId}"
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
        private const val TOKEN_NEXUS = "nexus"
        private const val TOKEN_ANUR = "anur"
        private const val TOKEN_ANUR_AUDIT = "anur:audit"
        private const val PREFIX_ANUR = "anur:"
        private const val PREFIX_SETTINGS = "settings:"
        private const val PREFIX_APPEARANCE = "appearance:"
        private const val TOKEN_THEME_HUB = "theme_hub"
        private const val PREFIX_THEME_SETTINGS = "theme_settings:"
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
                    // N-NXS-001 M4：归墟引擎控制台独立页
                    token == TOKEN_NEXUS -> screens += Screen.Nexus
                    // FEAT-048：脚本 tab 与其子页（fail-closed：未知 token 丢弃）
                    token == TOKEN_ANUR -> screens += Screen.Anur
                    token == TOKEN_ANUR_AUDIT -> screens += Screen.AnurAudit
                    token.startsWith(PREFIX_ANUR) &&
                        token.removePrefix(PREFIX_ANUR).let { it != "audit" && it.isNotEmpty() } -> {
                        screens += Screen.AnurDetail(token.removePrefix(PREFIX_ANUR))
                    }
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
                    // 主题中心 / 主题设置页：未知 themeId 整 token 丢弃（fail-closed）。
                    token == TOKEN_THEME_HUB -> screens += Screen.ThemeHub
                    token.startsWith(PREFIX_THEME_SETTINGS) -> {
                        val id = token.removePrefix(PREFIX_THEME_SETTINGS)
                        if (com.abyss.tools.core.designsystem.theme.AbyssThemeRegistry.byIdOrNull(id) != null) {
                            screens += Screen.ThemeSettings(id)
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
internal val bottomItems = listOf(
    AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
    AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
    AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
    AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
)

/**
 * N-UI-016 · 连续画布四页根：与 [bottomItems] / AbyssBackStack.tabIndex
 * 同序（0=仪表盘 1=功能 2=插件 3=设置）—— Anur（脚本）为栏外直达档，
 * 走画布外直渲染分支（[AbyssNavPagerShellKey] 派发）。分页器页键 = 根屏
 * stateKey（稳定键：滚动位置与保存态按屏恢复，N-UI-003 R05 纪律）。
 */
internal val NavPagerRootScreens = listOf(
    Screen.Dashboard,
    Screen.NavHub,
    Screen.PluginHub,
    Screen.Settings,
)

/** N-UI-016 · 画布派发键：四根之间切换时 AnimatedContent 目标态恒为此键（画布不重建）。 */
internal object AbyssNavPagerShellKey

/**
 * N-UI-016 v3 · 壳键分支兜底根屏（issue #374 崩溃根治，纯函数）。
 *
 * AnimatedContent 过渡窗口内，出向内容（target === 壳键）由过渡保留组合，
 * 它读到的是**当下** pagerSync —— 离开四主根（push 二级页 / Anur）的同一
 * 帧里 pagerSync 已翻空（同步器随画布可见性销毁），壳键分支必须在内部
 * 处理同步器缺位：以当前 tab 根屏直渲染兜底（页键同 stateKey，保存态 /
 * 滚动位置原位恢复的键控前提成立），None/None 直切收口后 targetState
 * 落回 Screen。tabIndex 越界钳制（防御性：tab 槽位恒 0..3，saver 恢复链
 * 出现坏值时兜底不二次崩溃）。
 */
internal fun navPagerShellExitFallbackScreen(tabIndex: Int): Screen =
    NavPagerRootScreens[tabIndex.coerceIn(0, NavPagerRootScreens.lastIndex)]
