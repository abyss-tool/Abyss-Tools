package com.abyss.tools.core.designsystem.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 底栏拖动态 —— 页面「拖动预览层」的单一数据源（N-UI-003 R05）。
 *
 * 由 [AbyssGlassBottomBar] 内部从 [AbyssLiquidMotion] 派生、经
 * `onDragStateChange` 上抛给 app 壳；读值纪律（60–120fps 拖动零全页重组）：
 *
 *  - 组合期可读：[dragging] / [settling] / [fromIndex] / [lowerIndex] /
 *    [upperIndex] —— 全是整型 / 布尔，只在拖动起止与跨档（越过 0.5 边界）
 *    时翻转（snapshotFlow 限流写入，连续值不直接进组合）；
 *  - 仅 draw / graphicsLayer 阶段可读：[continuousIndex] —— 每帧变化的
 *    浮点连续索引，读进 Composable 函数体 = 全页逐帧重组（红线）。
 */
@Stable
class NavDragState internal constructor() {

    /** 手指按住拖动中（组合期读：拖动起止各翻转一次）。 */
    var dragging by mutableStateOf(false)
        internal set

    /** 松手吸附中（R05 §5.4 SETTLING 态：吸附 spring 收敛前预览层不退场）。 */
    var settling by mutableStateOf(false)
        internal set

    /** 拖动起点档（整数）：cancelDrag 的保守回位目标，不提交路由。 */
    var fromIndex by mutableIntStateOf(0)
        internal set

    /** floor(continuousIndex)：组合期读 —— 跨 0.5 边界才变。 */
    var lowerIndex by mutableIntStateOf(0)
        internal set

    /** ceil(continuousIndex)：组合期读 —— 同上。 */
    var upperIndex by mutableIntStateOf(0)
        internal set

    /**
     * 连续索引（0 .. itemCount-1）：**仅 draw 阶段读**。预览层 alpha /
     * translationX 在 graphicsLayer 里消费它，动画与拖动全程零重组。
     */
    var continuousIndex by mutableFloatStateOf(0f)
        internal set
}

/**
 * 从液滴运动态派生 [NavDragState]（bar 内部专用）：
 * snapshotFlow 逐流收集 —— 整型态只在实际变化时写入（限流），
 * [NavDragState.continuousIndex] 全量同步（draw 阶段消费，写入廉价）。
 */
@Composable
internal fun rememberNavDragState(motion: AbyssLiquidMotion): NavDragState {
    val state = remember { NavDragState() }
    LaunchedEffect(motion) {
        snapshotFlow { motion.isDragging.value }.collect { state.dragging = it }
    }
    LaunchedEffect(motion) {
        snapshotFlow { motion.isSettling.value }.collect { state.settling = it }
    }
    LaunchedEffect(motion) {
        snapshotFlow { motion.dragFromIndex.value }.collect { state.fromIndex = it }
    }
    LaunchedEffect(motion) {
        // floor / ceil 整型化后跨档才写组合态；连续值单写 draw 态。
        snapshotFlow { motion.visualIndex.value }.collect { value ->
            state.continuousIndex = value
            val lo = floor(value).toInt().coerceIn(0, motion.itemCount - 1)
            val hi = ceil(value).toInt().coerceIn(0, motion.itemCount - 1)
            if (lo != state.lowerIndex) state.lowerIndex = lo
            if (hi != state.upperIndex) state.upperIndex = hi
        }
    }
    return state
}
