package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-009 §1.1 验证方法 / §9.1 HudThemeStateRetentionTest —— 稳定壳的
 * 运行时锚点：
 *
 * 在 HudTheme content 内放 `rememberSaveable` 计数器，切换 enabled 后
 * 计数必须保持（旧实现的两个 content() 调用点会在开关时丢弃组合身份，
 * 计数归零 —— 即「强制返回首页 / 滚动位置丢失」根因的最小复现）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudThemeStateRetentionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `主题开关切换 content 内 rememberSaveable 计数保持`() {
        var enabled by mutableStateOf(false)
        composeRule.setContent {
            AbyssTheme {
                HudTheme(enabled = enabled) {
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Text(
                        text = "hud-count:$count",
                        modifier = androidx.compose.ui.Modifier.clickable { count++ },
                    )
                }
            }
        }
        composeRule.onNodeWithText("hud-count:0").performClick()
        composeRule.onNodeWithText("hud-count:1").assertExists()

        // 开启主题：计数不归零（组合身份保持，AC-03 的最小复现口径）。
        composeRule.runOnUiThread { enabled = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("hud-count:1").assertExists()

        // 关闭主题：计数仍保持。
        composeRule.runOnUiThread { enabled = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("hud-count:1").assertExists()

        // 交互继续可用（计数在稳定壳内继续累加）。
        composeRule.onNodeWithText("hud-count:1").performClick()
        composeRule.onNodeWithText("hud-count:2").assertExists()
    }

    @Test
    fun `mono 档兜底切换同样不丢弃计数`() {
        var enabled by mutableStateOf(false)
        var mono by mutableStateOf(false)
        composeRule.setContent {
            AbyssTheme(mono = mono) {
                HudTheme(enabled = enabled) {
                    var count by rememberSaveable { mutableIntStateOf(0) }
                    Text(
                        text = "mono-count:$count",
                        modifier = androidx.compose.ui.Modifier.clickable { count++ },
                    )
                }
            }
        }
        composeRule.onNodeWithText("mono-count:0").performClick()
        composeRule.onNodeWithText("mono-count:1").assertExists()
        // mono 档下 HUD 早退：结构仍恒定（单一 MaterialTheme 调用点），
        // 计数不得丢弃。
        composeRule.runOnUiThread {
            enabled = true
            mono = true
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("mono-count:1").assertExists()
    }
}
