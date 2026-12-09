package com.abyss.tools.ui.paging

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

/**
 * N-UI-004 §5.1 · 过渡壳分页适配器：四个 [ComposeTabFragment]（每 tab 一页，
 * 页面内容为既有 Composable 经 ComposeView 承载，FR-023）。
 *
 * itemView 唯一 id 语义由 FragmentStateAdapter 内建 uniqueId 覆盖 P2 需要
 * （§4.4 的 ViewTree*Owner 显式注入项归仪器化 AC-023 批次）；
 * `RecyclerView.ItemAnimator` 置 null（§7.2：分页无 item 增删动画）由
 * [PagingShellInstaller] 统一配置。
 */
class AbyssPagerAdapter(
    activity: FragmentActivity,
    private val tabs: List<PagerTabContract>,
) : FragmentStateAdapter(activity) {

    override fun getItemCount(): Int = tabs.size

    override fun createFragment(position: Int): Fragment = ComposeTabFragment.newInstance(position)
}
