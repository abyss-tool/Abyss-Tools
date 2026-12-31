package com.abyss.tools.ui.paging

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.hud.HudOverlay
import com.abyss.tools.core.designsystem.theme.hud.HudTheme

/**
 * tab 宿主 Fragment（N-UI-004 §4.4 / §8.3 / FR-023）：每 tab 一个
 * ComposeView（透明根，不自涂不透明底色 —— N-WP-003 防叠影裁决沿用），
 * 经 fragment-ktx 的 ViewTreeLifecycleOwner / ViewTreeViewModelStoreOwner /
 * ViewTreeSavedStateRegistryOwner 注入（Fragment 1.3+ 自动接线，
 * AC-023 仪器化测试必测项）。
 *
 * 根包装层挂 [rememberNestedScrollInteropConnection]（只在过渡壳的 tab
 * 内容包装层添加，不改 26 个 feature 页的 Modifier，§8.3）：Compose 页
 * overscroll 上抛 View 父容器（ElasticOverScrollLayout），页面自身横向
 * 滚动 / 文本选择（claimsHorizontalGesture 语义）在手势中自动
 * requestDisallowInterceptTouchEvent，不被 VP2 抢走（FR-014 / AC-036）。
 *
 * 玻璃采样（D3）：BackdropBridge 只读消费 —— 背景/采样源由全局
 * AbyssBackdropHost 单 composition 产出，tab 不各自起 RenderEffect
 * （AC-043；过渡壳玻璃降级档见 GlassProfile.PAGING_BRIDGE）。
 */
class ComposeTabFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val tabIndex = arguments?.getInt(KEY_TAB, -1) ?: -1
        return ComposeView(requireContext()).apply {
            setContent {
                // N-UI-008：深渊 HUD 旁路 wrapper 同构接线（tab 宿主独立
                // composition 单点 —— 壳与 tab / 背景宿主同档，§5）。M5.1 起
                // 放在 AbyssTheme 内侧，读取 mono / cyber 档位并派生红黑色板。
                AbyssTheme(
                // 主题完全隔离批：装配点只传 themeId（九布尔经仓储投影）+ 主题
                // 可玩选项值；档位知识归各主题包（AbyssThemeRegistry）。
                themeId = ServiceRegistry.settings.themeId,
                dynamicColor = ServiceRegistry.settings.dynamicColor,
                // 合并批次：强调色同源接线（随机界面随机触发 / 设置页展示态
                // 同一数据链；详见 CyberpunkAccentRandomizer）。
                cyberpunkAccent = ServiceRegistry.settings.cyberpunkAccent,
                // ARC-021 D-5：糖果转盘机身子档同构接线。
                candyWheelBody = ServiceRegistry.settings.candyWheelBody,
                themeOptions = ServiceRegistry.settings.themeOptions.snapshot,
            ) {
                    HudTheme(
                        enabled = ServiceRegistry.settings.cyberpunkTheme,
                        motion = ServiceRegistry.hudTheme.effectiveMotion,
                    ) {
                        // N-APR-001 / FR-002：装配点色板与快照工厂同源比对。
                        com.abyss.tools.appearance.AppearanceSelfCheckAnchor()
                        if (tabIndex !in 0..4) {
                            // 非法索引 fail-closed：空内容 + 诊断（FR-003，不猜不闪退）
                            DiagnosticsLog.warn(
                                DiagnosticsLog.Kind.GENERAL,
                                subject = "paging-shell",
                                message = "ComposeTabFragment 收到非法 tabIndex=$tabIndex（fail-closed 渲染空页）",
                            )
                            Box(Modifier.fillMaxSize())
                            return@HudTheme
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // 嵌套滚动互操作：Compose overscroll 上抛 View 弹性层（§8.3）
                                .nestedScroll(rememberNestedScrollInteropConnection()),
                        ) {
                            PagingTabContentHost(tabIndex = tabIndex)
                            // N-UI-008 M5：tab 宿主内容层挂 HudOverlay（§5.1
                            // 锚点 8）—— 与壳 / 背景宿主 / mpkg 页同档。
                            HudOverlay()
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val KEY_TAB = "abyss:tab"

        fun newInstance(tabIndex: Int): ComposeTabFragment = ComposeTabFragment().apply {
            arguments = bundleOf(KEY_TAB to tabIndex)
        }
    }
}
