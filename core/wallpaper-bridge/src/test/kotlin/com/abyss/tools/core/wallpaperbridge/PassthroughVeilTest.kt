package com.abyss.tools.core.wallpaperbridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LG-WP-001 透传纱罩 —— 纯 JVM 契约单测：默认零回归、越界实夹、
 * 明暗与「亮壁纸用白纱」口径、非有限强度按不画处理、系统栏图标只在透传态覆盖。
 */
class PassthroughVeilTest {

    @Test
    fun `default strength draws nothing`() {
        val veil = resolvePassthroughVeil(PassthroughVeilPolicy.STRENGTH_DEFAULT, true, wallpaperDark = true)
        assertEquals(PassthroughVeil.None, veil)
        assertFalse(veil.isActive)
    }

    @Test
    fun `strength is clamped and non-finite strength draws nothing`() {
        assertEquals(PassthroughVeilPolicy.STRENGTH_MAX, resolvePassthroughVeil(5f, true, false).alpha, 1e-6f)
        assertEquals(PassthroughVeil.None, resolvePassthroughVeil(-1f, true, false))
        assertEquals(PassthroughVeil.None, resolvePassthroughVeil(Float.NaN, true, false))
        assertEquals(PassthroughVeil.None, resolvePassthroughVeil(Float.POSITIVE_INFINITY, true, false))
        assertEquals(0.3f, resolvePassthroughVeil(0.3f, true, false).alpha, 1e-6f)
    }

    @Test
    fun `dark wallpaper gets black veil and light wallpaper white veil only when enabled`() {
        assertFalse(resolvePassthroughVeil(0.3f, whiteForLight = true, wallpaperDark = true).light)
        assertTrue(resolvePassthroughVeil(0.3f, whiteForLight = true, wallpaperDark = false).light)
        assertFalse(resolvePassthroughVeil(0.3f, whiteForLight = false, wallpaperDark = false).light)
        assertFalse(resolvePassthroughVeil(0.3f, whiteForLight = false, wallpaperDark = true).light)
    }

    @Test
    fun `system bar icons follow the wallpaper only while passthrough is live`() {
        assertNull(resolvePassthroughDarkIcons(transparencyLive = false, wallpaperDark = true))
        assertEquals(false, resolvePassthroughDarkIcons(transparencyLive = true, wallpaperDark = true))
        assertEquals(true, resolvePassthroughDarkIcons(transparencyLive = true, wallpaperDark = false))
    }
}
