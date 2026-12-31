package com.abyss.tools.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P8-A · 二级页不透明底色判定（N-WP-003 0.4 / N-UI-008 M5）。
 *
 * 判定从 AbyssRoot.kt 提取为纯函数（isDetailOpaqueScreen）时钉住语义：
 * 四个根 tab 透明（背景从卡片下透出），其余 push 进栈的屏幕一律算二级页。
 */
class AbyssScreenHostModelTest {

    @Test
    fun `四个根 tab 不铺不透明底色`() {
        assertFalse(isDetailOpaqueScreen(Screen.Dashboard))
        assertFalse(isDetailOpaqueScreen(Screen.NavHub))
        assertFalse(isDetailOpaqueScreen(Screen.Settings))
        assertFalse(isDetailOpaqueScreen(Screen.PluginHub))
    }

    @Test
    fun `一切非根屏都算二级页`() {
        assertTrue(isDetailOpaqueScreen(Screen.Anur)) // 栏外直达根（Anur）同样整屏沉浸
        assertTrue(isDetailOpaqueScreen(Screen.AnurAudit))
        assertTrue(isDetailOpaqueScreen(Screen.Nexus))
        assertTrue(isDetailOpaqueScreen(Screen.MpkgScan))
        assertTrue(isDetailOpaqueScreen(Screen.AnurDetail("m1")))
        assertTrue(isDetailOpaqueScreen(Screen.SettingsSection("history")))
        assertTrue(isDetailOpaqueScreen(Screen.AppearanceDetail("glass")))
        assertTrue(isDetailOpaqueScreen(Screen.PluginDetail("p1")))
        assertTrue(isDetailOpaqueScreen(Screen.Tool("terminal")))
        assertTrue(isDetailOpaqueScreen(Screen.Tool("terminal", ungated = true)))
    }
}
