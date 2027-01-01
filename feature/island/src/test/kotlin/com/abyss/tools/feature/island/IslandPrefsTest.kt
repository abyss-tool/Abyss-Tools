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

    // ── 手势动作 / 显示内容 / 贴边半隐藏（编解码纯值面）──────────────────

    @Test
    fun `默认行为 —— 单击打开面板、双击切换内容、长按打开应用、显示网速、贴边半隐藏`() {
        assertEquals(BallAction.OPEN_PANEL, IslandPrefs.DEFAULT.tapAction)
        assertEquals(BallAction.TOGGLE_CONTENT, IslandPrefs.DEFAULT.doubleTapAction)
        assertEquals(BallAction.OPEN_APP, IslandPrefs.DEFAULT.longPressAction)
        assertEquals(BallContent.NET_SPEED, IslandPrefs.DEFAULT.contentMode)
        assertTrue(IslandPrefs.DEFAULT.edgeHide)
    }

    @Test
    fun `编解码往返 —— 写出的键值表读回后与原配置相等（含越界夹取）`() {
        val prefs = IslandPrefs(
            ballSizeDp = 64,
            ballAlpha = 0.75f,
            ballColor = IslandColorPreset.INK_GREEN,
            tapAction = BallAction.HIDE_BALL,
            doubleTapAction = BallAction.NONE,
            longPressAction = BallAction.OPEN_PANEL,
            contentMode = BallContent.MEDIA,
            edgeHide = false,
        )
        val encoded = IslandPrefsCodec.encode(prefs)
        assertEquals(prefs, IslandPrefsCodec.decode { key -> encoded[key] })

        val outOfRange = prefs.copy(ballSizeDp = 999, ballAlpha = 9f)
        val clamped = IslandPrefsCodec.decode { key -> IslandPrefsCodec.encode(outOfRange)[key] }
        assertEquals(IslandPrefs.SIZE_MAX_DP, clamped.ballSizeDp)
        assertEquals(IslandPrefs.ALPHA_MAX, clamped.ballAlpha, 1e-6f)
    }

    @Test
    fun `读旧版本 prefs —— 缺少新键时全部回落默认，不崩溃`() {
        val legacy = mapOf<String, Any>(
            IslandPrefs.KEY_BALL_SIZE to 48,
            IslandPrefs.KEY_BALL_ALPHA to 1f,
            IslandPrefs.KEY_BALL_COLOR to "warm_orange",
        )
        val decoded = IslandPrefsCodec.decode { key -> legacy[key] }
        assertEquals(48, decoded.ballSizeDp)
        assertEquals(1f, decoded.ballAlpha, 1e-6f)
        assertEquals(IslandColorPreset.WARM_ORANGE, decoded.ballColor)
        assertEquals(IslandPrefs.DEFAULT.tapAction, decoded.tapAction)
        assertEquals(IslandPrefs.DEFAULT.doubleTapAction, decoded.doubleTapAction)
        assertEquals(IslandPrefs.DEFAULT.longPressAction, decoded.longPressAction)
        assertEquals(IslandPrefs.DEFAULT.contentMode, decoded.contentMode)
        assertTrue(decoded.edgeHide)
    }

    @Test
    fun `坏值兜底 —— 类型不符回落默认、未知枚举 key 回落默认、数值越界夹取`() {
        val broken = mapOf<String, Any>(
            IslandPrefs.KEY_BALL_SIZE to "sixty", // 字符串冒充数字
            IslandPrefs.KEY_BALL_ALPHA to 0.3, // Double 而非 Float，按 Number 读取后夹取到 0.5
            IslandPrefs.KEY_BALL_COLOR to "hot_pink", // 不存在的预设
            IslandPrefs.KEY_TAP_ACTION to 42, // 数字冒充枚举 key
            IslandPrefs.KEY_DOUBLE_TAP_ACTION to "launch_rocket", // 不存在的动作
            IslandPrefs.KEY_LONG_PRESS_ACTION to "hide_ball",
            IslandPrefs.KEY_CONTENT_MODE to "time",
            IslandPrefs.KEY_EDGE_HIDE to "yes", // 字符串冒充布尔
        )
        val decoded = IslandPrefsCodec.decode { key -> broken[key] }
        assertEquals(IslandPrefs.DEFAULT.ballSizeDp, decoded.ballSizeDp)
        assertEquals(IslandPrefs.ALPHA_MIN, decoded.ballAlpha, 1e-6f)
        assertEquals(IslandPrefs.DEFAULT.ballColor, decoded.ballColor)
        assertEquals(IslandPrefs.DEFAULT.tapAction, decoded.tapAction)
        assertEquals(IslandPrefs.DEFAULT.doubleTapAction, decoded.doubleTapAction)
        assertEquals(BallAction.HIDE_BALL, decoded.longPressAction)
        assertEquals(BallContent.TIME, decoded.contentMode)
        assertTrue(decoded.edgeHide)
    }

    @Test
    fun `空表 —— 全部默认`() {
        assertEquals(IslandPrefs.DEFAULT, IslandPrefsCodec.decode { null })
    }

    @Test
    fun `动作与内容枚举 —— key 唯一且可按 key 反查`() {
        for (action in BallAction.entries) {
            assertEquals(action, BallAction.entries.first { it.key == action.key })
        }
        assertEquals(BallAction.entries.size, BallAction.entries.map { it.key }.toSet().size)
        assertEquals(BallContent.entries.size, BallContent.entries.map { it.key }.toSet().size)
    }

    @Test
    fun `切换内容 —— 四种模式循环一轮回到起点`() {
        assertEquals(BallContent.BATTERY, BallContent.NET_SPEED.next())
        assertEquals(BallContent.TIME, BallContent.BATTERY.next())
        assertEquals(BallContent.MEDIA, BallContent.TIME.next())
        assertEquals(BallContent.NET_SPEED, BallContent.MEDIA.next())
    }
}
