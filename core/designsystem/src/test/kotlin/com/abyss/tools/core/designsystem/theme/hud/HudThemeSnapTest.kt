package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-009 §9.1 HudThemeSnapTest —— snapScheme（D-03 / §5.4 SWAPPING）：
 *
 *  - 主题开 / 关经幕布转场时（snapScheme=true）色板**直落位**：目标切换的
 *    首帧即最终值，无 420ms 线族渐变中间帧（「幕布已开、颜色还在跳」根治，
 *    AC-04 揭示开始时颜色已就位）；
 *  - 强调色随机换装（snapScheme=false 恒走）仍保留 420ms 渐变：暂停时钟
 *    冻结在动画起点 —— 目标切换后重组合已应用但色值仍为旧值（非 snap 直落），
 *    推满时钟后到达最终值（§12 风险表口径）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudThemeSnapTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `snapScheme 开启 主题切换首帧即最终色`() {
        var enabled by mutableStateOf(false)
        var seenBackground: Color? = null
        composeRule.setContent {
            AbyssTheme {
                HudTheme(
                    enabled = enabled,
                    motion = HudMotion.STATIC,
                    snapScheme = true,
                ) {
                    seenBackground = MaterialTheme.colorScheme.background
                }
            }
        }
        composeRule.waitForIdle()
        // 关闭态：AbyssTheme 基线底色（非 HUD 近黑）。
        val before = seenBackground
        composeRule.runOnUiThread { enabled = true }
        composeRule.waitForIdle()
        // snap：无渐变中间帧，立即等于 HUD 派生底色（HudTokens.Bg 族）。
        assertEquals(HudTokens.Bg, seenBackground)
        assertNotEquals(before, seenBackground)
    }

    @Test
    fun `snapScheme 关闭 强调色换装仍走 420ms 渐变`() {
        var accent by mutableStateOf(CyberpunkAccent.EYE_RED)
        var seenPrimary: Color? = null
        // 暂停时钟：重组合照常应用、动画冻结在起点（快照冻结标准模式）。
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AbyssTheme(cyberpunk = true, cyberpunkAccent = accent) {
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    seenPrimary = MaterialTheme.colorScheme.primary
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals("初始档：义眼红线族", HudTokens.Red, seenPrimary)

        // 换装（随机界面随机触发语义）：重组合已应用（LocalColorScheme 已换
        // 新实例），但动画冻结在起点 —— 可见色值仍为旧值，未 snap 直落。
        composeRule.runOnUiThread { accent = CyberpunkAccent.NEON_CYAN }
        composeRule.waitForIdle()
        assertEquals(
            "目标切换后动画起点仍为旧值（420ms 渐变保留，非 snap 直落）",
            HudTokens.Red,
            seenPrimary,
        )

        // 恢复时钟推满 420ms：到达最终值（霓虹青线族）。
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(HudTokens.Cyan, seenPrimary)
    }
}
