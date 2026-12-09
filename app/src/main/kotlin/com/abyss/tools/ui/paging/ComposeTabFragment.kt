package com.abyss.tools.ui.paging

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.Fragment
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.ServiceRegistry

/**
 * N-UI-004 §5.1 / §4.4 · 过渡壳 tab 页承载：Fragment + ComposeView。
 *
 * - itemView 唯一 id：FragmentStateAdapter 内建 itemId→容器 id 语义覆盖
 *   （§4.4 的 ViewTree*Owner 显式注入项归仪器化 AC-023 批次）；
 * - 每 tab 独立 composition：`AbyssTheme` 在每个 composition 内独立提供
 *   （§5.5：不跨 composition 共享 CompositionLocal 实例；动态取色 / Mono
 *   档参数与 MainActivity 旧壳同源同值）；
 * - 根布局不自涂不透明底色（§4.4：背景平面从页面下透出，沿用 N-WP-003
 *   防叠影裁决 —— P2 无背景平面时即透出主题背景色）。
 */
class ComposeTabFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val tabIndex = requireArguments().getInt(KEY_TAB_INDEX, -1)
        require(tabIndex in 0..3) { "过渡壳 tab 索引非法：$tabIndex（fail-closed，FR-003）" }
        // itemView 唯一 id 由 FragmentStateAdapter 内建 itemId→容器 id 语义
        // 覆盖（§4.4）；本层不自起 id、不自涂不透明底色（背景平面透出裁决）。
        return ComposeView(requireContext()).apply {
            setContent {
                AbyssTheme(
                    dynamicColor = ServiceRegistry.settings.dynamicColor,
                    mono = ServiceRegistry.settings.monoTheme,
                ) {
                    PagerTabContent(tabIndex = tabIndex)
                }
            }
        }
    }

    companion object {
        private const val KEY_TAB_INDEX = "abyss_pager_tab_index"

        fun newInstance(tabIndex: Int): ComposeTabFragment = ComposeTabFragment().apply {
            arguments = Bundle().apply { putInt(KEY_TAB_INDEX, tabIndex) }
        }
    }
}
