package com.abyss.tools.core.designsystem.theme.hud

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-UI-009 §5.4 · 主题幕布状态机纯 JVM 验收（request / cover / swap /
 * reveal / cancel / timeout / generation 过期 / 快速重复请求）。
 *
 * fail-open 红线（D-10）：任何动画异常只能导致直切，不能导致导航栈重建
 * 或首页跳转 —— 超时 / 取消路径全部断言「清除幕布回 IDLE + 提交值保留」。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThemeTransitionStateMachineTest {

    /** 可变布尔持有者（currentValue 闭包与断言共享同一真值）。 */
    private class Flag(var value: Boolean)

    private fun makeController(
        current: Flag,
        commits: MutableList<Boolean>,
        scope: CoroutineScope,
    ) = CyberpunkThemeTransitionController(
        scope = scope,
        currentValue = { current.value },
        commit = { current.value = it; commits += it },
        awaitSettleFrames = { /* 测试即时：换帧等待由真机验证 */ },
    )

    @Test
    fun `完整转场 request 覆盖后提交 揭示后回 IDLE`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(true)
        // request 同步推进到首个挂起点（Unconfined）：COVERING、未提交。
        assertTrue(controller.isTransitioning.value)
        assertEquals(HudThemeCurtainPhase.COVERING, controller.phase.value)
        assertEquals(true, controller.target.value)
        assertTrue("幕布覆盖前不得提交设置", commits.isEmpty())
        assertFalse("snapScheme 在 SWAPPING 前不置位", controller.snapScheme.value)

        // 幕布覆盖完成回执（generation 匹配）→ SWAPPING 提交 + 揭示等待。
        controller.onCovered(1)
        assertEquals(listOf(true), commits)
        assertTrue("提交值已写入", current.value)
        assertTrue("SWAPPING/REVEALING 期间 snapScheme 必须为 true", controller.snapScheme.value)
        assertEquals(HudThemeCurtainPhase.REVEALING, controller.phase.value)

        // 揭示完成回执 → IDLE，snapScheme 复位。
        controller.onRevealed(1)
        assertEquals(HudThemeCurtainPhase.IDLE, controller.phase.value)
        assertFalse(controller.snapScheme.value)
        assertFalse(controller.isTransitioning.value)
        assertEquals(null, controller.target.value)
        scope.cancel()
    }

    @Test
    fun `目标等于当前值时直接返回不播放幕布`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(false)
        assertEquals(HudThemeCurtainPhase.IDLE, controller.phase.value)
        assertTrue(commits.isEmpty())
        assertFalse(controller.isTransitioning.value)
        scope.cancel()
    }

    @Test
    fun `转场期间快速重复请求被忽略`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(true)
        controller.requestCyberpunkTheme(false) // 转场中：忽略
        assertEquals("目标不被第二个请求改写", true, controller.target.value)
        controller.onCovered(1)
        assertEquals("只提交第一个请求的目标", listOf(true), commits)
        controller.onRevealed(1)
        assertEquals(HudThemeCurtainPhase.IDLE, controller.phase.value)
        scope.cancel()
    }

    @Test
    fun `过期 generation 回执被忽略`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(true)
        controller.onCovered(99) // 过期回执：忽略，继续等待
        assertEquals("过期回执不得触发提交", 0, commits.size)
        assertEquals(HudThemeCurtainPhase.COVERING, controller.phase.value)
        // 真回执到达后正常推进。
        controller.onCovered(1)
        assertEquals(listOf(true), commits)
        controller.onRevealed(1)
        assertEquals(HudThemeCurtainPhase.IDLE, controller.phase.value)
        scope.cancel()
    }

    @Test
    fun `COVERING 回执超时 fail_open 立即提交进入揭示`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(true)
        // 不回执 onCovered：CoverTimeoutMs 后超时 fail-open。
        advanceTimeBy((HudTransitionTokens.CoverTimeoutMs + 10).toLong())
        assertEquals("超时后仍必须提交目标主题", listOf(true), commits)
        assertEquals(HudThemeCurtainPhase.REVEALING, controller.phase.value)
        // REVEALING 回执超时 → 直接 IDLE（不移除页面、不改导航）。
        advanceTimeBy((HudTransitionTokens.RevealTimeoutMs + 10).toLong())
        assertEquals(HudThemeCurtainPhase.IDLE, controller.phase.value)
        assertFalse(controller.snapScheme.value)
        assertTrue("已提交值保持新主题", current.value)
        scope.cancel()
    }

    @Test
    fun `协程取消 已提交保持新主题 清幕回 IDLE`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(true)
        controller.onCovered(1) // 已提交，处于 REVEALING 等待
        assertEquals(listOf(true), commits)
        scope.cancel() // 动画协程取消
        assertEquals("取消必须清除幕布回 IDLE", HudThemeCurtainPhase.IDLE, controller.phase.value)
        assertFalse(controller.snapScheme.value)
        assertTrue("已提交保持新主题", current.value)
        scope.cancel()
    }

    @Test
    fun `协程取消 未提交保持旧主题 清幕回 IDLE`() = runTest {
        val current = Flag(false)
        val commits = mutableListOf<Boolean>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val controller = makeController(current, commits, scope)

        controller.requestCyberpunkTheme(true)
        assertEquals(HudThemeCurtainPhase.COVERING, controller.phase.value)
        scope.cancel() // 覆盖阶段取消：未提交
        assertEquals(HudThemeCurtainPhase.IDLE, controller.phase.value)
        assertTrue("未提交保持旧主题（零提交）", commits.isEmpty())
        assertFalse(current.value)
        scope.cancel()
    }
}
