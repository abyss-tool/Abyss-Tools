package com.abyss.tools.core.designsystem.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LG-NAV-002 液态玻璃导航栏实验版（光学重设计）—— 组合 / 语义冒烟（Robolectric）。
 *
 *  - 入口与生产一致：经 [AbyssGlassBottomBar] 的分流进入实验栏；
 *  - 槽位是真实导航控件（Role.Tab 选中语义随 selectedIndex 下发、点按回调 index）；
 *  - 玻璃档（hazeSource + hazeGlass）与实底档均可组合渲染（渲染观感需真机 GPU，
 *    见 app 的 LiquidGlassBarEmulatorTest 与 QA 通道）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiquidGlassBarTest {

    private val unexpected = mutableListOf<Int>()

    @get:Rule
    val composeRule = createComposeRule()

    private val items = listOf(
        AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
        AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
        AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
        AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
    )

    /** 宿主：采样源 Box 挂 Haze 源 + 经旧栏入口分流到实验栏（图标透镜默认开）。 */
    private fun showBar(
        glass: Boolean,
        selectedIndex: Int,
        iconLens: Boolean = true,
        labels: LiquidNavLabelMode = LiquidNavLabelMode.ICON_LABEL,
        onSelect: (Int) -> Unit,
    ) {
        composeRule.setContent {
            AbyssTheme {
                val link = rememberLiquidGlassNavLink(enabled = true, glassEnabled = glass, iconLens = iconLens, labels = labels)
                val nav = checkNotNull(link) { "enabled=true must produce a link" }
                CompositionLocalProvider(LocalLiquidGlassNav provides nav) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0xFF20262E))
                            .then(nav.source),
                    ) {
                        AbyssGlassBottomBar(
                            backdrop = null,
                            items = items,
                            selectedIndex = selectedIndex,
                            onSelect = onSelect,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun tabsExposeRoleAndSelectionSemantics() {
        showBar(glass = false, selectedIndex = 1) { unexpected += it }
        composeRule.onAllNodes(isSelectable()).assertCountEquals(items.size)
        composeRule.onNodeWithText("功能").assertIsSelected()
        composeRule.onNodeWithText("仪表盘").assertIsNotSelected()
        composeRule.onNodeWithText("设置").assertIsNotSelected()
        assertTrue(unexpected.isEmpty())
    }

    @Test
    fun clickingATabReportsItsIndex() {
        val clicks = mutableListOf<Int>()
        showBar(glass = false, selectedIndex = 0) { clicks += it }
        composeRule.onNodeWithText("功能").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("设置").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(1, 3), clicks)
    }

    @Test
    fun glassModeComposesOverAHazeSource() {
        showBar(glass = true, selectedIndex = 2) { unexpected += it }
        composeRule.onNodeWithText("插件").assertIsDisplayed().assertIsSelected()
        composeRule.onAllNodes(isSelectable()).assertCountEquals(items.size)
        assertTrue(unexpected.isEmpty())
    }

    @Test
    fun iconLensEchoCarriesNoSemantics() {
        // LG-NAV-002：透镜开启（玻璃档）时字形副本只是绘制层 —— 文本节点不重复、导航控件恰为槽位数。
        showBar(glass = true, selectedIndex = 0, onSelect = { unexpected += it })
        composeRule.onAllNodesWithText("仪表盘").assertCountEquals(1)
        composeRule.onAllNodesWithText("设置").assertCountEquals(1)
        composeRule.onAllNodes(isSelectable()).assertCountEquals(items.size)
        assertTrue(unexpected.isEmpty())
    }

    @Test
    fun iconLensOffKeepsSingleTextNodes() {
        showBar(glass = true, selectedIndex = 3, onSelect = { unexpected += it }, iconLens = false)
        composeRule.onAllNodesWithText("插件").assertCountEquals(1)
        composeRule.onNodeWithText("设置").assertIsSelected()
        composeRule.onAllNodes(isSelectable()).assertCountEquals(items.size)
        assertTrue(unexpected.isEmpty())
    }

    @Test
    fun iconOnlyModeKeepsAnAccessibleName() {
        // LG-NAV-003：仅图标模式不排文字，槽位仍须有可读名称（contentDescription = 页签名），选中语义与点按不变。
        var picked = -1
        showBar(glass = false, selectedIndex = 1, labels = LiquidNavLabelMode.ICON, onSelect = { picked = it })
        composeRule.onAllNodesWithText("功能").assertCountEquals(0)
        composeRule.onNodeWithContentDescription("功能").assertIsSelected()
        composeRule.onNodeWithContentDescription("仪表盘").assertIsNotSelected()
        composeRule.onAllNodes(isSelectable()).assertCountEquals(items.size)
        composeRule.onNodeWithContentDescription("设置").performClick()
        composeRule.waitForIdle()
        assertEquals(3, picked)
    }

    @Test
    fun externalSelectionReportsTapWithoutCanvas() {
        // 独立管线：未挂画布时槽位仍是导航控件，点按如实上报目标索引（液滴像素落位需真机 / GPU）。
        val clicks = mutableListOf<Int>()
        showBar(glass = false, selectedIndex = 0, onSelect = { clicks += it })
        composeRule.onNodeWithText("插件").performClick()
        composeRule.waitForIdle()
        // 宿主 selectedIndex 未变 → 选中语义仍在仪表盘；点按回调如实上报目标索引。
        composeRule.onNodeWithText("仪表盘").assertIsSelected()
        assertEquals(listOf(2), clicks)
    }

    @Test
    fun hostInsetsFollowTheActualBottomBarOwner() {
        // 审查 MINOR-3：主题专属底栏优先接管时，宿主不应拿到实验栏链接（边距回到实际渲染者）。
        var plain: LiquidGlassNavLink? = null
        var variant: LiquidGlassNavLink? = null
        composeRule.setContent {
            AbyssTheme {
                val link = rememberLiquidGlassNavLink(enabled = true, glassEnabled = true)
                CompositionLocalProvider(LocalLiquidGlassNav provides link) {
                    val owner = activeLiquidNavHost()
                    SideEffect { plain = owner }
                    CompositionLocalProvider(LocalIvoryTideTheme provides true) {
                        val ivory = activeLiquidNavHost()
                        SideEffect { variant = ivory }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue("default bar owner keeps the link", plain != null)
        assertTrue("ivory variant owns its bar", variant == null)
    }

    @Test
    fun disabledSwitchProducesNoLink() {
        var sawLink = true
        composeRule.setContent {
            AbyssTheme {
                sawLink = rememberLiquidGlassNavLink(enabled = false, glassEnabled = true) != null
            }
        }
        composeRule.waitForIdle()
        assertTrue(!sawLink)
    }
}
