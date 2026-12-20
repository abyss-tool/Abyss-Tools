package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-008 §28 · 视频贴近重构 —— **底部舰坞**（紧凑宽度的开启态导航）组合测试。
 *
 *  - 页签为真实导航控件（标签可点、onSelect 携带正确 index、`Role.Tab`
 *    选中语义随 selectedIndex 下发）；
 *  - 编号 / 括号 / 英文微码为战术装饰（`clearAndSetSemantics` 不进无障碍树）；
 *  - 关闭态：HudDockBar 在 LocalHudTheme = null 下整层不组合（AC-1 零漂移）；
 *  - 数据线色：霓虹青档取 primary（参考视频青档数据线仍青），其余两档取
 *    secondary（副色调青）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudDockTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val items = listOf(
        AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
        AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
        AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
        AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
    )

    // ── 开启态组合语义 ──────────────────────────────────────────────

    @Test
    fun 页签_标签可点且回调正确index() {
        var selected = -1
        composeRule.setContent {
            AbyssTheme(cyberpunk = true) {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    HudDockBar(items = items, selectedIndex = 0, onSelect = { selected = it })
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("功能").performClick()
        composeRule.waitForIdle()
        assertEquals(1, selected)
        composeRule.onNodeWithText("设置").performClick()
        composeRule.waitForIdle()
        assertEquals(3, selected)
    }

    @Test
    fun 选中态_语义随selectedIndex下发并随点按迁移() {
        var index by mutableIntStateOf(0)
        composeRule.setContent {
            AbyssTheme(cyberpunk = true) {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    HudDockBar(items = items, selectedIndex = index, onSelect = { index = it })
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("仪表盘").assertIsSelected()
        composeRule.onNodeWithText("功能").assertIsNotSelected()
        composeRule.onNodeWithText("插件").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("插件").assertIsSelected()
        composeRule.onNodeWithText("仪表盘").assertIsNotSelected()
    }

    @Test
    fun 战术装饰_编号括号英文微码不进无障碍树() {
        composeRule.setContent {
            AbyssTheme(cyberpunk = true) {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    HudDockBar(items = items, selectedIndex = 0, onSelect = {})
                }
            }
        }
        composeRule.waitForIdle()
        // 编号 01..04：clearAndSetSemantics —— 不可被朗读选中（AC-5 同口径）
        listOf("01", "02", "03", "04").forEach { number ->
            composeRule.onAllNodesWithText(number).assertCountEquals(0)
        }
        // 英文全大写微码（NAV_LABEL_EN 冻结值）
        NAV_LABEL_EN.values.forEach { en ->
            composeRule.onAllNodesWithText(en).assertCountEquals(0)
        }
        // 动作项括号（《 / 》）
        composeRule.onAllNodesWithText(HudDecor.BRACKET_OPEN).assertCountEquals(0)
        composeRule.onAllNodesWithText(HudDecor.BRACKET_CLOSE).assertCountEquals(0)
        // 标签本体可朗读（文字页签）
        items.forEach { item ->
            composeRule.onNodeWithText(item.label).assertExists()
        }
    }

    @Test
    fun 数据线色_霓虹青档取primary其余取secondary() {
        val seen = mutableMapOf<CyberpunkAccent, Color>()
        composeRule.setContent {
            Column {
                CyberpunkAccent.entries.forEach { accent ->
                    AbyssTheme(cyberpunk = true, cyberpunkAccent = accent) {
                        HudTheme(enabled = true, motion = HudMotion.STATIC) {
                            seen[accent] = hudDataLine()
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        CyberpunkAccent.entries.forEach { accent ->
            val family = hudLineFamilyOf(accent)
            val expected = if (accent == CyberpunkAccent.NEON_CYAN) family.primary else family.secondary
            assertEquals("$accent 数据线色", expected, seen[accent])
        }
    }

    // ── 关闭态零漂移（AC-1）─────────────────────────────────────────

    @Test
    fun 关闭态_舰坞整层不组合零语义节点() {
        composeRule.setContent {
            AbyssTheme {
                MaterialTheme {
                    HudDockBar(items = items, selectedIndex = 0, onSelect = {})
                }
            }
        }
        composeRule.waitForIdle()
        // LocalHudTheme = null → 早退不组合：页签语义节点零残留。
        items.forEach { item ->
            composeRule.onAllNodesWithText(item.label).assertCountEquals(0)
        }
    }
}
