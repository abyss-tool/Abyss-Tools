package com.abyss.tools.core.designsystem.glass

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-003 R05 状态接力不变量回归（v0.11.82 P0 崩溃修复的钉子）。
 *
 * **根因（runtime 契约，源码实证 runtime-saveable 1.13.1）**：
 *  1. `SaveableStateProvider` 带显式卫语句
 *     `require(key !in registries) { "Key $key was used multiple times " }` ——
 *     同一键在**同一 holder 上并存**必抛 IllegalStateException（#206 旧实现
 *     预览层与正式路由同键并存 + 对 composeScreen 同键嵌套再包 → 首拖必崩）；
 *  2. provider 的恢复在 `remember` 初始化（组合期）读 holder `savedStates`，
 *     退场方落笔在 `onDispose`（应用期）—— 同帧互换读到空 map（丢态跳顶，
 *     首版互斥门禁 CI 实证 AssertionError）。
 *
 * **修复语义**：`rememberDragHandoffVisibility` 时序器 —— 互斥（formal /
 * preview 恒不同真）+ 错峰一帧（withFrameNanos 等退出效果派发完再入场）；
 * 滚动位置 / rememberSaveable 经 holder 接力不丢态不跳顶。
 *
 * **时钟纪律（CI 实证）**：recomposer 的组合循环是帧驱动的 —— withFrameNanos
 * 悬挂不随 waitForIdle 自动推进（run 48355781979 三例 AssertionError 实证），
 * 断言前必须 `mainClock.advanceTimeBy` 显式推帧；停帧（autoAdvance=false）
 * 期间连首次重组与 effect 启动都不会发生。
 *
 * **被测对象**：时序器状态机 + holder 接力全链路（同构 AbyssRoot 门控：
 * `if (formalVisible) 正式页` / `if (previewVisible) 预览层`）。
 * 放在 designsystem 测试源集的原因：Robolectric + compose-ui-test 基建仅本
 * 模块具备（app 模块无测试源集）；被测件 [rememberDragHandoffVisibility]
 * 即本模块公开 API。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SaveableStateHandoffTest {

    @get:Rule
    val compose = createComposeRule()

    /** 预览层实例的全新态哨兵：若接力断链，预览页将显示 -1 而非恢复真态。 */
    private val FRESH_SENTINEL = -1

    /** 显式推帧：接力错峰（退场帧 → 入场帧）至少跨两帧，100ms 足够收敛。 */
    private fun advanceFrames() {
        compose.mainClock.advanceTimeBy(100)
        compose.waitForIdle()
    }

    /**
     * 接力开始：时序器先退正式页（存态落盘）再进预览层 —— 互斥（两标志
     * 恒不同真）成立、不抛（修复前同键并存在此抛 IllegalStateException）、
     * 预览层恢复真态 1（而非全新哨兵 -1，接力断链首版 CI 实证）。
     */
    @Test
    fun `接力开始 —— 互斥不并存且预览层恢复真态`() {
        val dragActive = mutableStateOf(false)
        var handoffRef: DragHandoffVisibility? = null
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            val handoff = rememberDragHandoffVisibility(dragActive.value)
            handoffRef = handoff
            if (handoff.formalVisible) {
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(0) }
                    Button(onClick = { saved++ }) { Text("val=$saved") }
                }
            }
            if (handoff.previewVisible) {
                // 预览层同构：composeScreen 闭包同款（内部 provider），
                // FRESH_SENTINEL 初值 —— 接力断链时哨兵可见。
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(FRESH_SENTINEL) }
                    Text("val=$saved")
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("val=0").assertExists()
        compose.onNodeWithText("val=0").performClick()
        compose.onNodeWithText("val=1").assertExists()

        compose.runOnIdle { dragActive.value = true }
        advanceFrames()
        val h = checkNotNull(handoffRef) { "时序器未被创建" }
        assertTrue("接力开始后正式路由必须退场", !h.formalVisible)
        assertTrue("接力开始后预览层必须进场", h.previewVisible)
        // 预览层恢复真态 1（而非全新哨兵 -1）—— holder 接力成立。
        compose.onNodeWithText("val=1").assertExists()
    }

    /**
     * 接力收尾 + 多轮递进：预览层退场（存态）→ 正式页进场恢复；
     * 第二轮拖动状态递进不回退（2 循环闭合）。
     */
    @Test
    fun `接力收尾 —— 预览层退场存态正式页进场恢复且多轮递进`() {
        val dragActive = mutableStateOf(false)
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            val handoff = rememberDragHandoffVisibility(dragActive.value)
            if (handoff.formalVisible) {
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(0) }
                    Button(onClick = { saved++ }) { Text("val=$saved") }
                }
            }
            if (handoff.previewVisible) {
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(FRESH_SENTINEL) }
                    Button(onClick = { saved++ }) { Text("val=$saved") }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("val=0").assertExists()
        compose.onNodeWithText("val=0").performClick()

        compose.runOnIdle { dragActive.value = true }
        advanceFrames()
        compose.onNodeWithText("val=1").assertExists()

        compose.runOnIdle { dragActive.value = false }
        advanceFrames()
        compose.onNodeWithText("val=1").assertExists()

        // 第二轮：状态递进不回退。
        compose.onNodeWithText("val=1").performClick()
        compose.onNodeWithText("val=2").assertExists()
        compose.runOnIdle { dragActive.value = true }
        advanceFrames()
        compose.onNodeWithText("val=2").assertExists()
        compose.runOnIdle { dragActive.value = false }
        advanceFrames()
        compose.onNodeWithText("val=2").assertExists()
    }

    /**
     * 快速取消恢复：正式路由已退场、预览层尚未进场（帧等待悬挂中）就取消
     * 拖动 —— 状态机不得卡死「双不可见」空窗（branch3 恢复分支）。
     */
    @Test
    fun `快速取消 —— 帧等待悬挂期取消不卡死空窗`() {
        val dragActive = mutableStateOf(false)
        var handoffRef: DragHandoffVisibility? = null
        compose.setContent {
            val handoff = rememberDragHandoffVisibility(dragActive.value)
            handoffRef = handoff
            if (handoff.formalVisible) {
                Text("formal")
            }
            if (handoff.previewVisible) {
                Text("preview")
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("formal").assertExists()

        // 停帧：只推一拍让 branch1 悬挂在 withFrameNanos（正式页已退场、预览层未进场）。
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { dragActive.value = true }
        compose.mainClock.advanceTimeBy(20)
        val suspended = checkNotNull(handoffRef) { "时序器未被创建" }
        assertFalse("悬挂期正式路由应已退场", suspended.formalVisible)
        assertFalse("悬挂期预览层尚未进场", suspended.previewVisible)

        // 悬挂期取消 → branch3 恢复分支：正式路由直接回归，不卡死空窗。
        compose.runOnIdle { dragActive.value = false }
        compose.mainClock.advanceTimeBy(50)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val recovered = checkNotNull(handoffRef) { "时序器未被创建" }
        assertTrue("快速取消后正式路由必须回归可见（不卡死空窗）", recovered.formalVisible)
        assertFalse("快速取消后预览层不得残留", recovered.previewVisible)
        compose.onNodeWithText("formal").assertExists()
        assertEquals(0, compose.onAllNodesWithText("preview").fetchSemanticsNodes().size)
    }
}
