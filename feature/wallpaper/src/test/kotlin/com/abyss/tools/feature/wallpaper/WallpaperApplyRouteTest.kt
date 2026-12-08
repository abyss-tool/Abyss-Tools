package com.abyss.tools.feature.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-WP-001 · 设为壁纸三级兼容链决策单测（纯 JVM）。
 *
 * 只验决策表本身（尝试顺序 / 兜底 / 无重复）：链路里的 Intent 启动
 * 属 Android 运行时行为，由真机矩阵验收（N-WP-001 §7.2）。
 */
class WallpaperApplyRouteTest {

    @Test
    fun `降级链三级齐备 顺序即尝试顺序`() {
        assertEquals(
            listOf(
                WallpaperApplyRoute.CONFIRM_PAGE,
                WallpaperApplyRoute.LIVE_CHOOSER,
                WallpaperApplyRoute.SYSTEM_SETTINGS,
            ),
            wallpaperApplyChain(),
        )
    }

    @Test
    fun `首选系统确认页 兜底必为系统设置页`() {
        val chain = wallpaperApplyChain()
        assertEquals(WallpaperApplyRoute.CONFIRM_PAGE, chain.first())
        assertEquals(WallpaperApplyRoute.SYSTEM_SETTINGS, chain.last())
    }

    @Test
    fun `链路顺序无重复 且至少三级`() {
        val chain = wallpaperApplyChain()
        assertEquals(chain.size, chain.distinct().size)
        assertTrue(chain.size >= 3)
    }

    @Test
    fun `系统设置页 action 字符串与历史常量值一致`() {
        assertEquals("android.settings.WALLPAPER_SETTINGS", ACTION_WALLPAPER_SETTINGS)
    }
}
