package com.abyss.tools.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-UI-016 v3（issue #374）· 壳层派发兜底纯 JVM 验收。
 *
 * AnimatedContent 过渡窗口内，出向内容（target === 壳键）由过渡保留组合，
 * 读到的是**当下** pagerSync —— 离开四主根（push 二级页 / Anur）的同一帧
 * 里同步器已翻空。v3 修复后壳键分支在内部兜底：以当前 tab 根屏直渲染
 * （[navPagerShellExitFallbackScreen] 纯函数）。本测试钉死三条契约：
 *
 *  1. 兜底恒为当前 tab 对应的四主根之一 —— 与画布页同屏，页键同
 *     stateKey（N-UI-003 R05 键控纪律：保存态 / 滚动位置原位恢复的
 *     键控前提成立）；
 *  2. tabIndex 越界钳制 —— saver 恢复链出现坏值时兜底不二次崩溃
 *    （防御性：常态 tab 槽位恒 0..3）；
 *  3. 兜底根屏与四主根常量同源 —— 兜底永不把非画布根屏（如详情页 /
 *     Anur）派发进壳键分支，`AbyssNavPagerShellKey as Screen` 强转
 *     （v3 崩溃根因）的回归锚点。
 */
class AbyssNavShellDispatchTest {

    @Test
    fun `兜底恒为当前 tab 根屏`() {
        assertEquals(Screen.Dashboard, navPagerShellExitFallbackScreen(0))
        assertEquals(Screen.NavHub, navPagerShellExitFallbackScreen(1))
        assertEquals(Screen.PluginHub, navPagerShellExitFallbackScreen(2))
        assertEquals(Screen.Settings, navPagerShellExitFallbackScreen(3))
    }

    @Test
    fun `tabIndex 越界钳制不二次崩溃`() {
        assertEquals(Screen.Dashboard, navPagerShellExitFallbackScreen(-1))
        assertEquals(Screen.Dashboard, navPagerShellExitFallbackScreen(Int.MIN_VALUE))
        assertEquals(Screen.Settings, navPagerShellExitFallbackScreen(4))
        assertEquals(Screen.Settings, navPagerShellExitFallbackScreen(Int.MAX_VALUE))
    }

    @Test
    fun `兜底根屏页键与四主根同源`() {
        // 页键同 stateKey：兜底根屏与画布页是同一批 Screen 常量 —— 键控
        // 组合纪律（N-UI-003 R05）在兜底路径上同样成立。
        assertEquals(Screen.Dashboard.stateKey(), navPagerShellExitFallbackScreen(0).stateKey())
        assertEquals(Screen.NavHub.stateKey(), navPagerShellExitFallbackScreen(1).stateKey())
        assertEquals(Screen.PluginHub.stateKey(), navPagerShellExitFallbackScreen(2).stateKey())
        assertEquals(Screen.Settings.stateKey(), navPagerShellExitFallbackScreen(3).stateKey())
    }
}
