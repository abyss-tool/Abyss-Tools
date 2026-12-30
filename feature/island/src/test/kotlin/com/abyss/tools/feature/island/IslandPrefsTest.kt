package com.abyss.tools.feature.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 岛屏装配值测试（N-ENG-012 补测试批次 —— 登记台账指引「悬浮窗装配
 * 状态单测」的纯值面）。
 *
 * 守卫对象：渲染装配的派生口径 —— 悬浮球渲染色 = 预设色 × 用户透明度、
 * 球直径 dp→px 舍入与最小 1px 钳制、预设色 key 往返唯一、未知电量诚实 -1。
 * SharedPreferences 读写与 Service/WindowManager 是 Android 面，不在纯 JVM
 * 覆盖（坏值夹取规则随 Context 不可注入，见 P6 报告 UNTESTED 登记）。
 */
class IslandPrefsTest {

    @Test
    fun `默认外观 —— 缺省 56dp、透明度 092、深渊青`() {
        assertEquals(56, IslandPrefs.DEFAULT.ballSizeDp)
        assertEquals(0.92f, IslandPrefs.DEFAULT.ballAlpha, 1e-6f)
        assertEquals(IslandColorPreset.ABYSS_TEAL, IslandPrefs.DEFAULT.ballColor)
    }

    @Test
    fun `渲染色装配 —— 预设色叠用户透明度（RGB 不变）`() {
        val prefs = IslandPrefs(ballSizeDp = 60, ballAlpha = 0.6f, ballColor = IslandColorPreset.WARM_ORANGE)
        val render = prefs.ballRenderColor()
        assertEquals(0.6f, render.alpha, 1e-6f)
        assertEquals(IslandColorPreset.WARM_ORANGE.color.red, render.red, 1e-6f)
        assertEquals(IslandColorPreset.WARM_ORANGE.color.green, render.green, 1e-6f)
        assertEquals(IslandColorPreset.WARM_ORANGE.color.blue, render.blue, 1e-6f)
    }

    @Test
    fun `球直径换算 —— dp 乘密度四舍五入`() {
        val prefs = IslandPrefs(ballSizeDp = 56, ballAlpha = 1f, ballColor = IslandColorPreset.ABYSS_TEAL)
        assertEquals(154, prefs.ballSizePx(density = 2.75f)) // 56×2.75+0.5=154.5→154
        assertEquals(112, prefs.ballSizePx(density = 2f))
    }

    @Test
    fun `球直径换算 —— 零密度钳 1px（不产 0 尺寸窗口）`() {
        val prefs = IslandPrefs(ballSizeDp = 44, ballAlpha = 1f, ballColor = IslandColorPreset.ABYSS_TEAL)
        assertEquals(1, prefs.ballSizePx(density = 0f))
    }

    @Test
    fun `预设色 —— 四色 key 唯一且可往返`() {
        assertEquals(4, IslandColorPreset.entries.size)
        val keys = IslandColorPreset.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        for (preset in IslandColorPreset.entries) {
            assertEquals(preset, IslandColorPreset.entries.firstOrNull { it.key == preset.key })
        }
    }

    @Test
    fun `未知电量 —— percent -1 且不充电（诚实占位）`() {
        val info = BatteryInfo.unknown()
        assertEquals(-1, info.percent)
        assertTrue(!info.charging)
    }
}
