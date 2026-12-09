package com.abyss.tools.ui.paging

import android.os.Bundle
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.navigation.NavigationBarView

/**
 * N-UI-004 §5.1 / §6.1 · BNV ↔ VP2 双向联动控制器：
 * 选中态单一事实源，`syncing` 布尔卫语句是**唯一**防递归手段（禁止
 * 「比较 selectedItemId 后 return」隐式判定，AC-022 单测口径）。
 *
 * - BNV 点选（不同 index 才响应，监听器必须返回 true）→ syncing = true →
 *   VP2.setCurrentItem(i, smooth)；
 * - VP2 onPageSelected → syncing 分支仅更新状态；非 syncing 分支回写
 *   BNV.selectedItemId；
 * - onPageScrolled 只读（Flat Paging 视觉连续量 —— P3 接指示器）；
 * - 状态保存 / 恢复经 [PagingShellSession]（Bundle key 契约见彼处注释）。
 *
 * 动效数值全部取 `DC-020`（PagingMotionTokens）—— 禁止字面量毫秒 / 系数。
 */
class NavLinkController(
    private val pager: ViewPager2,
    private val bottomNav: BottomNavigationView,
    private val session: PagingShellSession,
    private val smoothEnabled: Boolean = true,
) {
    /** §6.1 状态机卫语句：唯一防回调递归手段。 */
    private var syncing = false

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            if (position !in 0..3) return
            if (syncing) {
                // 我方发起的切页收尾：只清卫语句，不回写（避免二次抖动）
                syncing = false
            } else {
                // 用户横滑落位：回写 BNV 选中态（selectedItemId 触发监听器 →
                // 同 index 直通返回，不构成递归）
                bottomNav.selectedItemId = PagerTabs.all[position].menuId
            }
            session.currentTab = position
        }

        override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
            // FR-004 / §6.1：Flat Paging 视觉连续量（只读不改栈）——
            // P3 批次接 BNV 指示器连续量与顶部弹性提示。
        }

        override fun onPageScrollStateChanged(state: Int) {
            // §6.1：DRAGGING 关弹性 / SETTLING 等落点 / IDLE 提交 —— P3 批次
            // 接弹性总闸与 BNV ripple 锁；P2 保持空实现占契约位。
        }
    }

    // 监听器接口定义在 NavigationBarView（BNV 的父类）—— Kotlin 不经
    // 父类型解析嵌套分类器，须显式引 NavigationBarView.OnItemSelectedListener。
    private val itemSelectedListener =
        NavigationBarView.OnItemSelectedListener { item ->
            val index = PagerTabs.indexOfMenuId(item.itemId)
            // FR-003：非法 menuId fail-closed —— 不切页，但监听器必须返回
            // true（返回 false 会吞掉选中态，§6.1）。
            if (index in 0..3 && index != session.currentTab) {
                selectTab(index, smooth = smoothEnabled)
            }
            true
        }

    init {
        bottomNav.setOnItemSelectedListener(itemSelectedListener)
        pager.registerOnPageChangeCallback(pageChangeCallback)
    }

    /** BNV → VP2 主入口（深链 / 返回键回 tab 0 也经此处，FR-026 / §6.3）。 */
    fun selectTab(index: Int, smooth: Boolean) {
        if (index !in 0..3 || index == session.currentTab) return
        syncing = true
        // FR-009 / §7.2：减少动效 / Mono / 安全模式走直切（smooth=false 由
        // 调用方裁决）；正常点按时长经 VP2 原生 scroll，P3 批次由自定义
        // LinearLayoutManager 按 FLAT_SCROLL_DURATION_MS 定标。
        pager.setCurrentItem(index, smooth && smoothEnabled)
    }

    /** 横滑总闸（FR-006 / AC-027：详情页 false；P3 起叠加上弹性矩阵）。 */
    fun setUserInputEnabled(enabled: Boolean) {
        session.inputSnapshot = enabled
        pager.isUserInputEnabled = enabled
    }

    fun saveState(outState: Bundle) = session.saveState(outState)

    /** 解绑（Fragment 生命周期收尾；幂等）。 */
    fun detach() {
        bottomNav.setOnItemSelectedListener(null)
        pager.unregisterOnPageChangeCallback(pageChangeCallback)
    }
}
