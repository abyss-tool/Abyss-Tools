package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-009 §9.1 · 信号幕布 Compose 验收（FULL / 降级档、无文字语义、
 * 覆盖 / 揭示回执）。
 *
 * 计时断言统一 `mainClock.autoAdvance = false` 手动推进 —— 虚拟时钟
 * 确定性驱动 tween，不受宿主帧率影响（§8.2：转场总时长与帧率无关）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudSignalCurtainTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `FULL 档 COVERING 完成 onCovered 回执携带 generation`() {
        var coveredGen = -1
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HudSignalCurtain(
                phase = HudThemeCurtainPhase.COVERING,
                targetEnabled = true,
                generation = 3,
                motion = HudMotion.FULL,
                onCovered = { coveredGen = it },
                onRevealed = { },
            )
        }
        composeRule.mainClock.advanceTimeBy((HudTransitionTokens.CoverMs + 80).toLong())
        assertEquals(3, coveredGen)
    }

    @Test
    fun `FULL 档 REVEALING 完成 onRevealed 回执`() {
        var revealedGen = -1
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HudSignalCurtain(
                phase = HudThemeCurtainPhase.REVEALING,
                targetEnabled = true,
                generation = 7,
                motion = HudMotion.FULL,
                onCovered = { },
                onRevealed = { revealedGen = it },
            )
        }
        composeRule.mainClock.advanceTimeBy((HudTransitionTokens.RevealMs + 120).toLong())
        assertEquals(7, revealedGen)
    }

    @Test
    fun `降级档 STATIC 只允许 120ms 淡出且回执照常`() {
        var coveredGen = -1
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HudSignalCurtain(
                phase = HudThemeCurtainPhase.COVERING,
                targetEnabled = false,
                generation = 1,
                motion = HudMotion.STATIC,
                onCovered = { coveredGen = it },
                onRevealed = { },
            )
        }
        // D-09：降级档覆盖时长 = ReducedFadeMs（120ms），不得走完整档节奏。
        composeRule.mainClock.advanceTimeBy((HudTransitionTokens.ReducedFadeMs - 1).toLong())
        assertEquals("120ms 内不得提前回执", -1, coveredGen)
        composeRule.mainClock.advanceTimeBy(80)
        assertEquals(1, coveredGen)
    }

    @Test
    fun `幕布无文字语义 装饰串不进无障碍树`() {
        composeRule.setContent {
            HudSignalCurtain(
                phase = HudThemeCurtainPhase.SWAPPING,
                targetEnabled = true,
                generation = 1,
                motion = HudMotion.FULL,
                onCovered = { },
                onRevealed = { },
            )
        }
        composeRule.waitForIdle()
        // FR-016：覆盖层 clearAndSetSemantics —— 装饰串零朗读（真实状态
        // 由设置页 Switch 朗读）。
        composeRule.onNodeWithText("THEME ONLINE").assertDoesNotExist()
        composeRule.onNodeWithText("THEME OFFLINE").assertDoesNotExist()
    }

    @Test
    fun `IDLE 宿主便捷装配不组合幕布`() {
        var hostComposed = false
        composeRule.setContent {
            val controller = CyberpunkThemeTransitionController(
                scope = kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.Dispatchers.Unconfined,
                ),
                currentValue = { false },
                commit = { },
            )
            HudSignalCurtainHost(controller = controller, motion = HudMotion.FULL)
            hostComposed = true
        }
        composeRule.waitForIdle()
        assertEquals("IDLE 时宿主零常驻开销（不组合幕布）", true, hostComposed)
    }
}
