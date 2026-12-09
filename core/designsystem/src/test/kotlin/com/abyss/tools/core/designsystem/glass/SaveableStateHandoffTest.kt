package com.abyss.tools.core.designsystem.glass

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-003 R05 状态接力不变量回归（v0.11.82 P0 崩溃修复的钉子）。
 *
 * **根因（runtime 契约，源码实证 runtime-saveable 1.13.1）**：
 * `SaveableStateProvider` 内部带显式卫语句
 * `require(key !in registries) { "Key $key was used multiple times " }` ——
 * 同一键在**同一 holder 上并存**必抛 IllegalStateException。#206 旧实现
 * 的拖动预览层与正式路由同键并存、且对 composeScreen 闭包（内部已包
 * provider）同键嵌套再包 —— 真机首次底栏拖动手势必崩。
 *
 * **修复语义（互斥不变量 + holder 接力）**：拖动期正式路由退场
 * （provider onDispose 把真实状态存回 holder `savedStates[key]`），
 * 预览层成为唯一内容组合方、进场即恢复；吸附收尾提交路由后预览层退场，
 * 正式页进场恢复目标页状态。任意时刻同一键至多一个 provider。
 *
 * **被测对象**：Compose runtime 契约 + AbyssRoot 同构门控模式
 * （`if (!dragActive) 正式页 else 预览层`，单一谓词双端互斥）。
 * 放在 designsystem 测试源集的原因：Robolectric + compose-ui-test
 * 基建仅本模块具备（app 模块无测试源集）；不变量与具体 Screen 类型无关。
 *
 * **修复前的行为**（本测试钉死不复现）：同键并存抛
 * IllegalStateException；预览层实例全新状态（-1 哨兵可见）；
 * 接力断链（预览页状态不回写 holder）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SaveableStateHandoffTest {

    @get:Rule
    val compose = createComposeRule()

    /** 预览层实例的全新态哨兵：若接力断链，预览页将显示 -1 而非恢复真态。 */
    private const val FRESH_SENTINEL = -1

    /**
     * 互斥接力 · 拖动开始：正式页退场存真态 → 预览层进场必恢复真态
     * （而非全新实例）—— 这是 v0.11.82 崩溃的触发场景（同键并存被
     * 门控消除后，恢复路径必须仍然成立）。
     */
    @Test
    fun `拖动开始 —— 正式页退场存态预览层进场恢复真态`() {
        val dragActive = mutableStateOf(false)
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            if (!dragActive.value) {
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(0) }
                    Button(onClick = { saved++ }) { Text("val=$saved") }
                }
            } else {
                // 预览层同构：composeScreen 闭包同款（内部 provider），
                // FRESH_SENTINEL 初值 —— 接力断链时哨兵可见。
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(FRESH_SENTINEL) }
                    Text("val=$saved")
                }
            }
        }
        compose.onNodeWithText("val=0").assertExists()
        compose.onNodeWithText("val=0").performClick()
        compose.onNodeWithText("val=1").assertExists()

        // 拖动开始：同键切换（互斥门控）—— 不抛即互斥不变量成立
        // （修复前：同键并存在此处抛 IllegalStateException）。
        compose.runOnIdle { dragActive.value = true }
        // 预览层恢复真态 1（而非全新哨兵 -1）—— holder 接力成立。
        compose.onNodeWithText("val=1").assertExists()
    }

    /**
     * 互斥接力 · 往返闭环：预览层退场存态 → 正式页进场恢复
     * （吸附收尾提交路由后的正式页接力路径）+ 多轮拖动递进不回退。
     */
    @Test
    fun `拖动收尾 —— 预览层退场存态正式页进场恢复`() {
        val dragActive = mutableStateOf(false)
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            if (!dragActive.value) {
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(0) }
                    Button(onClick = { saved++ }) { Text("val=$saved") }
                }
            } else {
                holder.SaveableStateProvider("tab") {
                    var saved by rememberSaveable { mutableStateOf(FRESH_SENTINEL) }
                    Button(onClick = { saved++ }) { Text("val=$saved") }
                }
            }
        }
        compose.onNodeWithText("val=0").assertExists()
        compose.onNodeWithText("val=0").performClick()

        compose.runOnIdle { dragActive.value = true }
        compose.onNodeWithText("val=1").assertExists()
        // 吸附收尾：预览层退场（存态）→ 正式页进场恢复。
        compose.runOnIdle { dragActive.value = false }
        compose.onNodeWithText("val=1").assertExists()

        // 第二轮拖动接力（多次拖动状态递进不回退）：
        compose.onNodeWithText("val=1").performClick()
        compose.onNodeWithText("val=2").assertExists()
        compose.runOnIdle { dragActive.value = true }
        compose.onNodeWithText("val=2").assertExists()
        compose.runOnIdle { dragActive.value = false }
        compose.onNodeWithText("val=2").assertExists()
    }
}
