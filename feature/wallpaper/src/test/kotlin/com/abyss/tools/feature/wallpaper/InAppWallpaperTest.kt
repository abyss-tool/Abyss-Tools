package com.abyss.tools.feature.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-WP-002 · 应用内壁纸裁决逻辑纯 JVM 单测：渲染三重闸门 / 蒙层双档 /
 * 主题解析 / 帧率常量 —— 零 android 依赖（ARC-008 边界纪律），渲染
 * 本体（Compose / android.graphics）由真机肉眼验收，不进单测。
 */
class InAppWallpaperTest {

    // ── inAppWallpaperRendered（三重闸门决策表）──────────────────────────

    @Test
    fun `开关关闭永不渲染`() {
        assertFalse(inAppWallpaperRendered(enabled = false, mono = false, dynamicBackgroundActive = false))
        assertFalse(inAppWallpaperRendered(enabled = false, mono = true, dynamicBackgroundActive = true))
    }

    @Test
    fun `Mono 主题自动停用 零色相纪律`() {
        assertFalse(inAppWallpaperRendered(enabled = true, mono = true, dynamicBackgroundActive = false))
    }

    @Test
    fun `动态背景在位时让位 优先级裁决`() {
        assertFalse(inAppWallpaperRendered(enabled = true, mono = false, dynamicBackgroundActive = true))
    }

    @Test
    fun `三闸门全开才渲染`() {
        assertTrue(inAppWallpaperRendered(enabled = true, mono = false, dynamicBackgroundActive = false))
    }

    // ── inAppWallpaperScrim（蒙层双档）────────────────────────────────────

    @Test
    fun `深色主题轻蒙层 浅色主题重蒙层`() {
        assertEquals(0.12f, inAppWallpaperScrim(darkTheme = true), 1e-6f)
        assertEquals(0.7f, inAppWallpaperScrim(darkTheme = false), 1e-6f)
        // 浅色蒙层必须显著重于深色（正文对比度方向性，不能倒挂）
        assertTrue(inAppWallpaperScrim(darkTheme = false) > inAppWallpaperScrim(darkTheme = true))
        // 上限语义：浅色档也不得越 AppearanceSettings 的蒙层硬顶 0.75
        assertTrue(inAppWallpaperScrim(darkTheme = false) <= 0.75f)
    }

    // ── 主题与常量规格（N-WP-002 生效链不变量）────────────────────────────

    @Test
    fun `主题解析未知 id 兜底深渊青 不返回 null`() {
        assertEquals(WallpaperThemes.ABYSS_TEAL, WallpaperThemes.byId(null))
        assertEquals(WallpaperThemes.ABYSS_TEAL, WallpaperThemes.byId("不存在的主题"))
        assertEquals(WallpaperThemes.EMBER, WallpaperThemes.byId("ember"))
    }

    @Test
    fun `生效层与预览共享帧率常量 预览即所得`() {
        assertEquals(33_000_000L, WALLPAPER_FRAME_NANOS)
    }

    @Test
    fun `玻璃采样频率与 4fps 口径对齐`() {
        assertEquals(250L, GLASS_SAMPLE_INTERVAL_MS)
        assertTrue(GLASS_SNAPSHOT_SCALE >= 2)
    }
}
