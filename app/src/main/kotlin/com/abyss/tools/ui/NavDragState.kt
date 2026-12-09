package com.abyss.tools.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.abyss.tools.core.designsystem.glass.NavDragState

/**
 * 底栏拖动 · 页面预览层（N-UI-003 R05）：拖动全程页面内容连续跟随 ——
 * 松手停哪落哪的「页面侧」载体（液滴侧由 AbyssLiquidMotion 的连续索引
 * 驱动，两侧同一数据源）。
 *
 * 组合策略（性能纪律，§13 风险缓解的落地）：
 *  - 仅组合 [NavDragState.lowerIndex] / [NavDragState.upperIndex] 两个
 *    顶层 Screen（跨 0.5 边界才翻转的组合期读值），复用既有
 *    [SaveableStateHolder] 与 screenHost 组合闭包 —— 状态（滚动位置 /
 *    rememberSaveable）与正式页面同键共享；
 *  - 拖动期间**不改** [AbyssBackStack]、不 push / pop —— 路由提交发生在
 *    吸附动画收尾（`endDrag` 的 onSettle → `selectTab`，lastAction = TAB）；
 *  - alpha / translationX 只在 `graphicsLayer`（draw 阶段）读
 *    [NavDragState.continuousIndex] —— 每帧跟随、零全页重组；
 *  - 位移幅度 ≤ 屏宽 1/8（小幅视差，不是大幅滑屏）。
 *
 * 边界：仅顶层 tab（`showBottomBar == true`）+ 窄屏（玻璃拖拽仅窄屏生效，
 * 中/宽屏 NavigationSuiteScaffold 分支无拖拽）由调用方裁决后才组合本层。
 */
@Composable
internal fun NavDragPreviewLayer(
    dragState: NavDragState,
    composeScreen: @Composable (Screen) -> Unit,
    stateHolder: SaveableStateHolder,
) {
    val lower = tabScreenFor(dragState.lowerIndex)
    val upper = tabScreenFor(dragState.upperIndex)
    Box(Modifier.fillMaxSize()) {
        lower?.let { screen ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // draw 阶段读连续索引：每帧跟随，零重组
                        val frac = (dragState.continuousIndex - dragState.lowerIndex)
                            .coerceIn(0f, 1f)
                        alpha = 1f - frac
                        translationX = -frac * size.width / 8f
                    },
            ) {
                stateHolder.SaveableStateProvider(key = screen.stateKey()) {
                    composeScreen(screen)
                }
            }
        }
        if (upper != lower) {
            upper?.let { screen ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val frac = (dragState.continuousIndex - dragState.lowerIndex)
                                .coerceIn(0f, 1f)
                            alpha = frac
                            translationX = (1f - frac) * size.width / 8f
                        },
                ) {
                    stateHolder.SaveableStateProvider(key = screen.stateKey()) {
                        composeScreen(screen)
                    }
                }
            }
        }
    }
}

/** 顶层 tab 索引 → Screen（与 AbyssBackStack.selectTab 同一映射，越界 fail-closed）。 */
internal fun tabScreenFor(index: Int): Screen? = when (index) {
    0 -> Screen.Dashboard
    1 -> Screen.NavHub
    2 -> Screen.PluginHub
    3 -> Screen.Settings
    else -> null
}
