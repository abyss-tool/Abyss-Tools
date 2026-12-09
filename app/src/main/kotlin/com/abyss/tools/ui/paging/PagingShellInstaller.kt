package com.abyss.tools.ui.paging

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.abyss.tools.MainActivity
import com.abyss.tools.R
import com.abyss.tools.core.common.PagingMotionTokens
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.launch

/**
 * N-UI-004 P2 · 过渡壳安装器：MainActivity 双壳派发的 View 侧半场
 * （FR-001 / FR-002 / D1 / D7）。
 *
 * 装配流程（flag 开 + 窄屏 + 引导已完成才进入 —— 否则返回 null，Activity
 * 走旧壳 setContent，AC-001 逐字零回归）：
 *
 * 1. `ContextThemeWrapper(Theme.Abyss.Paging)` inflate 根布局（D1：BNV 主题
 *    母体局部注入，Activity 主题 / Manifest / 冷启动背景零改动）；
 * 2. 恢复 / 重建会话（四 tab 子栈 + wallpaperController + 引导门）并登记
 *    [PagingShellRegistry]；
 * 3. BNV：菜单四 tab、labelVisibilityMode = LABELED、关闭选中位移
 *    （FR-010 / §7.3）、恢复选中项；
 * 4. VP2：`AbyssPagerAdapter`、`offscreenPageLimit` 取 DC-020 token
 *    （FR-009）、ItemAnimator 置 null（§7.2）、恢复落位（§6.2 直切）；
 * 5. [NavLinkController] 双向联动；
 * 6. 返回键三级裁决（§6.3：子栈 pop → 回 tab 0 → 系统默认退出）；
 * 7. 深度观察（FR-006 / AC-027）：snapshotFlow 观察当前子栈栈深，
 *    > 1 即关 VP2 横滑闸（Compose 状态 → View 开关的唯一桥接点）。
 *
 * P2 边界（P3/P4 批次接入）：FlatPageTransformer、EdgeEffectFactory、
 * ElasticOverScrollLayout、BNV inset 消费（BarInsetPolicy）、BackdropBridge。
 */
class PagingShellInstaller private constructor(
    private val activity: MainActivity,
    private val session: PagingShellSession,
    private val controller: NavLinkController,
    private val depthObserverJob: kotlinx.coroutines.Job,
) {

    fun saveState(outState: Bundle) {
        controller.saveState(outState)
    }

    fun detach() {
        controller.detach()
        depthObserverJob.cancel()
        PagingShellRegistry.release(session)
    }

    companion object {
        /**
         * 双壳派发入口：不满足过渡壳条件返回 null（调用方走旧壳）。
         * 条件四元组（FR-001 / FR-002）：flag 开 ｜ ServiceRegistry 就绪 ｜
         * 引导已完成 ｜ 窄屏（<600dp —— §6.5 宽屏沿用
         * NavigationSuiteScaffold，不建双套导航）。
         */
        fun maybeInstall(
            activity: MainActivity,
            savedInstanceState: Bundle?,
        ): PagingShellInstaller? {
            if (!PagingShellFlags.PAGING_BRIDGE_V1) return null
            if (!com.abyss.tools.ServiceRegistry.ready) return null
            if (!com.abyss.tools.ServiceRegistry.settings.onboardingCompleted) return null
            if (!isCompactWidth(activity)) return null

            // D1：局部主题 —— 只包 BNV/VP2 的 inflate 上下文；Activity 主题
            // （Theme.Abyss）与冷启动 windowBackground 零改动（AC-041）。
            val themedContext: Context = android.view.ContextThemeWrapper(
                activity,
                R.style.Theme_Abyss_Paging,
            )
            val root = LayoutInflater.from(themedContext)
                .inflate(R.layout.abyss_pager_shell, null) as android.view.ViewGroup
            activity.setContentView(root)

            val pager = root.findViewById<ViewPager2>(R.id.pager)
            val bottomNav = root.findViewById<BottomNavigationView>(R.id.bottom_nav)
            if (pager == null || bottomNav == null) {
                failClosed("过渡壳视图装配失败：pager / BNV 缺失")
                return null
            }

            // ── 会话（§6.2 fail-closed 恢复 / 重建）───────────────────────
            val session = PagingShellSession.restore(
                savedInstanceState,
                InAppWallpaperController(activity),
            )
            PagingShellRegistry.install(session)

            // ── BNV（FR-003 / FR-010 / §7.3）────────────────────────────
            bottomNav.inflateMenu(R.menu.abyss_pager_tabs)
            // 四标签常显（避免选中位移 / 显隐动画）；关闭 Material 默认选中
            // 位移动画；原生 active indicator 保留（终态回归时换玻璃底栏）。
            bottomNav.labelVisibilityMode = BottomNavigationView.LABEL_VISIBILITY_LABELED
            bottomNav.setItemHorizontalTranslationEnabled(false)
            // 恢复选中项：先置选中再挂监听器（监听器只在用户点选时回调）
            if (session.currentTab in 0..3) {
                bottomNav.selectedItemId = PagerTabs.all[session.currentTab].menuId
            }

            // ── VP2（FR-009 / §7.2）─────────────────────────────────────
            pager.adapter = AbyssPagerAdapter(activity, PagerTabs.all)
            pager.offscreenPageLimit = PagingMotionTokens.OFFSCREEN_PAGE_LIMIT
            // §7.2：分页无 item 增删动画；取不到内部 RecyclerView 时跳过
            //（fail-closed 不反射，§8.5 同口径）。
            (pager.getChildAt(0) as? RecyclerView)?.itemAnimator = null
            pager.setCurrentItem(session.currentTab, false)
            pager.isUserInputEnabled = true

            // ── 联动（§6.1 syncing 卫语句）───────────────────────────────
            val controller = NavLinkController(pager, bottomNav, session)

            // ── 返回键三级裁决（§6.3 / AC-025）───────────────────────────
            val backCallback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        session.currentStack.canPop -> session.currentStack.pop()
                        session.currentTab != 0 -> controller.selectTab(0, smooth = false)
                        else -> {
                            // 子栈见底 + 已在 tab 0：交还系统默认（退出）——
                            // 回调失效 → 重派发 → 复位，不吞返回键。
                            isEnabled = false
                            activity.onBackPressedDispatcher.onBackPressed()
                            isEnabled = true
                        }
                    }
                }
            }
            activity.onBackPressedDispatcher.addCallback(activity, backCallback)

            // ── 深度观察（FR-006 / AC-027）──────────────────────────────
            // currentTab 与子栈 size 均为 Compose 状态：栈深 > 1（详情页）
            // 即关横滑闸；顶层恢复。P3 起叠加 claimsHorizontalGesture /
            // reducedMotion / Mono / SafeMode 完整 §6.4 矩阵。
            val depthObserverJob = activity.lifecycleScope.launch {
                snapshotFlow { session.currentAtTopLevel }
                    .collect { atTopLevel -> pager.isUserInputEnabled = atTopLevel }
            }

            return PagingShellInstaller(activity, session, controller, depthObserverJob)
        }

        private fun isCompactWidth(context: Context): Boolean =
            context.resources.configuration.screenWidthDp < 600

        /** 装配失败 fail-closed：留诊断日志，调用方回退旧壳（不猜测不静默）。 */
        private fun failClosed(reason: String) {
            com.abyss.tools.core.common.diagnostics.DiagnosticsLog.warn(
                com.abyss.tools.core.common.diagnostics.DiagnosticsLog.Kind.GENERAL,
                "paging-shell",
                reason,
            )
        }
    }
}
