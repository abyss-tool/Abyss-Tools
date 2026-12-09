package com.abyss.tools.ui.paging

import androidx.compose.runtime.Composable
import com.abyss.tools.ui.Screen

/**
 * N-UI-004 §5.1 / §5.2 · 过渡壳四 tab 契约（接口隔离，D6）：
 * feature 模块进入过渡壳的唯一入口 —— 业务页只经 [content] 提供既有
 * Composable，**不持有 / 不引用** BNV、VP2、Fragment 或任何桥接层 View
 * 类型（FR-023；dcl_guard 插件句柄红线同口径）。
 *
 * 四 tab 映射与 `FEAT-034` / `AbyssRoot.bottomItems` 逐字对齐：
 * 仪表盘 / 功能 / 插件 / 设置 → index 0/1/2/3；`Screen.Tool`（终端 /
 * 脚本实验室 / 代码编辑器）是**详情页**而非顶层 tab —— `claimsHorizontalGesture`
 * 在子栈深度 > 1 且目标页声明该契约时由 PagingTabContent 翻转 VP2 横滑闸。
 */
interface PagerTabContract {
    val index: Int
    val menuId: Int
    val label: String
    val rootScreen: Screen

    /** 终端 VT / 代码编辑器 / 大输出页为 true（§8.6 手势仲裁矩阵）。 */
    val claimsHorizontalGesture: Boolean

    /** 插件中心（索引拉取）与仪表盘（版本更新卡）为 true（D5 / §8.4）。 */
    val refreshable: Boolean

    /** 该 tab 的顶层内容（既有 feature Composable，签名零改动）。 */
    fun content(): @Composable () -> Unit
}

/** tab 0 · 仪表盘（refreshable = true：版本更新卡，D5 交回刷新阈值）。 */
private object DashboardTab : PagerTabContract {
    override val index = 0
    override val menuId = com.abyss.tools.R.id.tab_dashboard
    override val label = "仪表盘"
    override val rootScreen = Screen.Dashboard
    override val claimsHorizontalGesture = false
    override val refreshable = true
    override fun content(): @Composable () -> Unit = { PagerTabContent(tabIndex = 0) }
}

/** tab 1 · 功能（NavHub）。 */
private object FeaturesTab : PagerTabContract {
    override val index = 1
    override val menuId = com.abyss.tools.R.id.tab_features
    override val label = "功能"
    override val rootScreen = Screen.NavHub
    override val claimsHorizontalGesture = false
    override val refreshable = false
    override fun content(): @Composable () -> Unit = { PagerTabContent(tabIndex = 1) }
}

/** tab 2 · 插件（refreshable = true：插件索引拉取）。 */
private object PluginsTab : PagerTabContract {
    override val index = 2
    override val menuId = com.abyss.tools.R.id.tab_plugins
    override val label = "插件"
    override val rootScreen = Screen.PluginHub
    override val claimsHorizontalGesture = false
    override val refreshable = true
    override fun content(): @Composable () -> Unit = { PagerTabContent(tabIndex = 2) }
}

/** tab 3 · 设置。 */
private object SettingsTab : PagerTabContract {
    override val index = 3
    override val menuId = com.abyss.tools.R.id.tab_settings
    override val label = "设置"
    override val rootScreen = Screen.Settings
    override val claimsHorizontalGesture = false
    override val refreshable = false
    override fun content(): @Composable () -> Unit = { PagerTabContent(tabIndex = 3) }
}

/** 四 tab 注册表（顺序即 VP2/BNV 的 0..3 顺序，FR-003）。 */
object PagerTabs {
    val all: List<PagerTabContract> = listOf(DashboardTab, FeaturesTab, PluginsTab, SettingsTab)

    /** menuId → index（BNV 点选反查）；未注册 id 返回 -1（fail-closed 由调用方裁决）。 */
    fun indexOfMenuId(menuId: Int): Int = all.indexOfFirst { it.menuId == menuId }.let {
        if (it < 0) -1 else it
    }
}
