package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-008 §14 · 右舷舰轨（开启态整体布局导航轨，§15 修订）组合测试。
 *
 *  - 编号纯函数 [hudSlotNumber]：零基 → 两位零填充（"01".."04"），
 *    负索引（详情页 tabIndex = -1 语义）fail-closed 回落 "00"；
 *  - 开启态：槽位为真实导航控件（标签可点、onSelect 携带正确 index；
 *    compact 形态图标 contentDescription 承载可朗读语义）；
 *  - 关闭态：HudGlassNavRail 在 LocalHudTheme = null 下整层不组合
 *    （AC-1 零漂移：关闭态与基线零差异，无语义节点残留）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudNavRailTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val railItems = listOf(
        AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
        AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
        AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
        AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
    )

    // ── 编号纯函数（JVM 锚点）────────────────────────────────────────

    @Test
    fun 编号_零基索引两位零填充() {
        assertEquals("01", hudSlotNumber(0))
        assertEquals("02", hudSlotNumber(1))
        assertEquals("03", hudSlotNumber(2))
        assertEquals("04", hudSlotNumber(3))
    }

    @Test
    fun 编号_负索引fail_closed回落00() {
        assertEquals("00", hudSlotNumber(-1))
        assertEquals("00", hudSlotNumber(Int.MIN_VALUE))
    }

    @Test
    fun 编号_两位以上自然进位不截断() {
        assertEquals("10", hudSlotNumber(9))
        assertEquals("100", hudSlotNumber(99))
    }

    // ── §18 舰轨宽度公开访问器（HudOverlay contentInsetEnd 同源）──────

    @Test
    fun 舰轨宽度访问器_compact与expanded档冻结() {
        // §18 去遮挡：App 壳 HudOverlay 的右舷避让宽度与舰轨实际轨宽
        // 同源（hudRailWidth 唯一公开读出口，杜绝 app 模块散落 64/168dp）。
        assertEquals(64.dp, hudRailWidth(expanded = false))
        assertEquals(168.dp, hudRailWidth(expanded = true))
    }

    // ── 开启态组合语义 ──────────────────────────────────────────────

    @Test
    fun 开启态_expanded槽位标签可点且回调正确index() {
        var selected = -1
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    HudGlassNavRail(
                        items = railItems,
                        selectedIndex = 0,
                        onSelect = { selected = it },
                        expanded = true,
                    )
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
    fun 开启态_compact槽位图标承载contentDescription() {
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    HudGlassNavRail(
                        items = railItems,
                        selectedIndex = 0,
                        onSelect = {},
                        expanded = false,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // compact 形态标签文本不组合，图标 contentDescription 承载可朗读语义。
        railItems.forEach { item ->
            composeRule.onNodeWithContentDescription(item.label).assertExists()
        }
        // 战术装饰微码（NODE-07）clearAndSetSemantics —— 不进无障碍树，
        // 不可被朗读选中（语义清空红线，AC-5 同口径）。
        composeRule.onAllNodesWithText("NODE-07").assertCountEquals(0)
    }

    // ── 关闭态零漂移（AC-1）─────────────────────────────────────────

    @Test
    fun 关闭态_舰轨整层不组合零语义节点() {
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                MaterialTheme {
                    HudGlassNavRail(
                        items = railItems,
                        selectedIndex = 0,
                        onSelect = {},
                        expanded = false,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // LocalHudTheme = null → 早退不组合：槽位语义节点零残留。
        composeRule.onAllNodesWithContentDescription("仪表盘").assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("设置").assertCountEquals(0)
    }
}
