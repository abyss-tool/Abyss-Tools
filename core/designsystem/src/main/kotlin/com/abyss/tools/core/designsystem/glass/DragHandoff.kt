package com.abyss.tools.core.designsystem.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * 拖动内容接力时序器（N-UI-003 R05 状态接力，v0.11.82 P0 修正件）。
 *
 * 背景：runtime-saveable 的 [androidx.compose.runtime.saveable.SaveableStateProvider]
 * 带显式卫语句 `require(key !in registries)` —— 同一键在**同一 holder 上并存**
 * 必抛 IllegalStateException；且 provider 的状态恢复在 `remember` 初始化
 * （组合期同步）读 holder 的 `savedStates`，而退场方把状态写回 holder 发生在
 * `onDispose`（应用期，组合之后）—— **同一帧内互换内容方，入场方读到的是
 * 未落笔的空 map**（丢态跳顶，v0.11.82 首版 CI 实证）。
 *
 * 因此接力必须「错峰一帧」：退场 → 等一帧（退出效果派发、状态落盘）→ 入场。
 * [rememberDragHandoffVisibility] 把这个时序收敛为单一状态机：
 * formalVisible / previewVisible 恒不同真（互斥不变量 —— 同键绝不并存），
 * 翻转之间隔一帧（withFrameNanos），快速取消与中途打断均有恢复分支，
 * 任意输入序列下状态机收敛、无卡死组合：
 *
 *  - (formal=T, preview=F) + dragActive=T → 正式路由退场，隔帧预览层进场；
 *  - (formal=F, preview=T) + dragActive=F → 预览层退场，隔帧正式路由进场；
 *  - (formal=F, preview=F) + dragActive=F → 快速取消恢复：预览层从未进场，
 *    无状态交接需求，直接回正式路由；
 *  - 其余组合（目标态已达成）为空操作 —— 幂等收敛。
 */
@Stable
class DragHandoffVisibility internal constructor() {
    /** 正式路由可见（拖动期退场，让位预览层；同一时刻与 [previewVisible] 恒不同真）。 */
    var formalVisible by mutableStateOf(true)
        internal set

    /** 拖动预览层可见（唯一内容组合方；同一时刻与 [formalVisible] 恒不同真）。 */
    var previewVisible by mutableStateOf(false)
        internal set
}

/**
 * 拖动内容接力时序（单一 [dragActive] 谓词驱动，双端共用 —— 见
 * [DragHandoffVisibility] KDoc 的错峰语义与状态机收敛证明）。
 */
@Composable
fun rememberDragHandoffVisibility(dragActive: Boolean): DragHandoffVisibility {
    val state = remember { DragHandoffVisibility() }
    LaunchedEffect(dragActive) {
        when {
            // 接力开始：正式路由退场（本帧应用期存态落盘）→ 等一帧 → 预览层进场恢复真态。
            dragActive && state.formalVisible -> {
                state.formalVisible = false
                withFrameNanos { }
                state.previewVisible = true
            }
            // 接力收尾：预览层退场（本帧应用期存态落盘）→ 等一帧 → 正式页进场恢复真态。
            !dragActive && state.previewVisible -> {
                state.previewVisible = false
                withFrameNanos { }
                state.formalVisible = true
            }
            // 快速取消 / 中途打断恢复：预览层从未进场，无状态交接需求，直接回正式路由。
            !dragActive && !state.formalVisible && !state.previewVisible -> {
                state.formalVisible = true
            }
        }
    }
    return state
}
