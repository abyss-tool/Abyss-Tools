package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.abyss.tools.core.designsystem.theme.AbyssShapes
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UI-FORM-001 / UI-FORM-002 · 输入框外形与单选滑块切换 —— 形状裁决纯函数 + 组合 / 语义冒烟（Robolectric）。
 * 像素级观感（药丸轨道、滑动块、圆角输入框）需真机 / GPU；这里钉死语义与回调不变。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AbyssSegmentedSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private enum class Tab(val label: String) { TABLE("表"), CONSOLE("SQL 控制台") }

    @Test
    fun segmentsAreRadioButtonsAndTapReportsItem() {
        val picked = mutableListOf<Tab>()
        show(selected = { it == Tab.TABLE }, onPick = { picked += it })
        composeRule.onAllNodes(isSelectable()).assertCountEquals(2)
        composeRule.onNodeWithText("表").assertIsSelected()
        composeRule.onNodeWithText("SQL 控制台").assertIsNotSelected().performClick()
        assertEquals(listOf(Tab.CONSOLE), picked)
    }

    @Test
    fun missingSelectionStillRendersAndReports() {
        val picked = mutableListOf<Tab>()
        show(selected = { false }, onPick = { picked += it })
        composeRule.onNodeWithText("表").assertIsNotSelected()
        composeRule.onNodeWithText("表").performClick()
        assertEquals(listOf(Tab.TABLE), picked)
    }

    @Test
    fun segmentLeftsSpreadTheRemainderWithoutDrift() {
        assertArrayEquals(intArrayOf(0, 34, 68, 101), AbyssSegmentedSwitchDefaults.segmentLefts(101, 3))
        assertArrayEquals(intArrayOf(0, 50, 100), AbyssSegmentedSwitchDefaults.segmentLefts(100, 2))
        assertEquals(0, AbyssSegmentedSwitchDefaults.segmentLefts(100, 0).size)
        assertEquals(0, AbyssSegmentedSwitchDefaults.segmentLefts(0, 3).size)
        // 任意宽度 / 段数：总宽恰等于可用宽度，且逐段单调不减、相邻相差 ≤ 1px。
        for (width in listOf(1, 7, 99, 360, 1081)) {
            for (count in 1..6) {
                val lefts = AbyssSegmentedSwitchDefaults.segmentLefts(width, count)
                assertEquals(width, lefts[count])
                for (i in 0 until count) {
                    val step = lefts[i + 1] - lefts[i]
                    assertTrue("w=$width n=$count step=$step", step - (width / count) in 0..1)
                }
            }
        }
    }

    @Test
    fun fieldShapeFollowsThemeScaleAndLineCount() {
        val shapes = AbyssShapes
        assertEquals(shapes.extraLarge, resolveAbyssFieldShape(singleLine = true, minLines = 1, shapes))
        assertEquals(shapes.extraLarge, resolveAbyssFieldShape(singleLine = false, minLines = 1, shapes))
        assertEquals(shapes.largeIncreased, resolveAbyssFieldShape(singleLine = false, minLines = 3, shapes))
    }

    @Test
    fun outlinedFieldKeepsM3Behaviour() {
        var text = ""
        composeRule.setContent {
            AbyssTheme {
                AbyssOutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        composeRule.onNodeWithText("名称").assertExists()
        composeRule.onNode(hasSetTextAction()).performTextInput("深渊")
        assertEquals("深渊", text)
    }

    private fun show(selected: (Tab) -> Boolean, onPick: (Tab) -> Unit) {
        composeRule.setContent {
            AbyssTheme {
                AbyssSegmentedSwitchRow(
                    items = Tab.entries,
                    selected = selected,
                    onSelect = onPick,
                    modifier = Modifier.fillMaxWidth(),
                    label = { item, _ -> Text(item.label) },
                )
            }
        }
    }
}
