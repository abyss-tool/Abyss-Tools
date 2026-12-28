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
                    dynamicColor = ServiceRegistry.settings.dynamicColor,
                    mono = ServiceRegistry.settings.monoTheme,
                    // ARC-014 D-3：赛博档同构接线（tab 与全局背景 host 同档）。
                    cyberpunk = ServiceRegistry.settings.cyberpunkTheme,
                    // ARC-014 M3 D-13：强调色子档同构接线。
                    cyberpunkAccent = ServiceRegistry.settings.cyberpunkAccent,
                    // ARC-015 D-5：海报档同构接线（tab 与全局背景 host 同档）。
                    stompbox = ServiceRegistry.settings.stompboxTheme,
                    // ARC-016 D-5：毛线计数档同构接线（tab 与全局背景 host 同档）。
                    tuft = ServiceRegistry.settings.tuftTheme,
                    // ARC-017 D-5：花环月桂档同构接线（五档互斥，后开者胜）。
                    posy = ServiceRegistry.settings.posyTheme,
                    // ARC-018 D-5：余烬缎带档同构接线（六档互斥，后开者胜）。
                    ember = ServiceRegistry.settings.emberTheme,
                    // ARC-019 D-5：象牙潮汐档同构接线（七档互斥，后开者胜）。
                    ivory = ServiceRegistry.settings.ivoryTheme,
                    // ARC-020 D-5：潮灯档同构接线（八档互斥，后开者胜）。
                    tideLamp = ServiceRegistry.settings.tideLampTheme,
                    // ARC-021 D-5：糖果转盘档同构接线（九档互斥，后开者胜）。
                    candyWheel = ServiceRegistry.settings.candyWheelTheme,
                    candyWheelBody = ServiceRegistry.settings.candyWheelBody,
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
