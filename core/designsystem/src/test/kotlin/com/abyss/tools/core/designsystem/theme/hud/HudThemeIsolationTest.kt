package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * N-UI-008 · 隔离性组合测试（AC-10 隔离核心 / AC-1 零回归的运行时锚点）。
 *
 * Robolectric + Compose UI 规则（与 EffectBadgeGoldenTest 同基线机制）：
 *  - 关闭态：[LocalHudTheme] 为 null，`MaterialTheme.colorScheme` 在
 *    wrapper 内外逐字节一致（默认路径与基线零差异）；
 *  - 开启态：契约可读、动效档正确下发；既有 colorScheme **不被改写**
 *    （旁路 Local 不覆盖既有 Local —— §2.1 硬约束 1）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HudThemeIsolationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun 关闭态_LocalHudTheme为null且既有色板零漂移() {
        var hudSeen: HudThemeContract? = DefaultHudTheme(HudMotion.FULL) // 哨兵：非 null 初值防假绿
        var insideScheme: ColorScheme? = null
        var outsideScheme: ColorScheme? = null
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                outsideScheme = MaterialTheme.colorScheme
                HudTheme(enabled = false) {
                    hudSeen = LocalHudTheme.current
                    insideScheme = MaterialTheme.colorScheme
                }
            }
        }
        composeRule.waitForIdle()
        assertNull(hudSeen)
        assertEquals(outsideScheme, insideScheme)
    }

    @Test
    fun 开启态_契约下发动效档且既有色板不被改写() {
        var hudSeen: HudThemeContract? = null
        var insideScheme: ColorScheme? = null
        var outsideScheme: ColorScheme? = null
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                outsideScheme = MaterialTheme.colorScheme
                HudTheme(enabled = true, motion = HudMotion.STATIC) {
                    hudSeen = LocalHudTheme.current
                    insideScheme = MaterialTheme.colorScheme
                }
            }
        }
        composeRule.waitForIdle()
        assertNotNull(hudSeen)
        assertEquals(HudMotion.STATIC, hudSeen!!.motion)
        // AC-10：LocalColorScheme 未被 provides 覆盖 —— wrapper 内外同实例
        assertEquals(outsideScheme, insideScheme)
    }

    @Test
    fun 开启态_冻结令牌可读且玻璃外观为变体非开关() {
        var hudSeen: HudThemeContract? = null
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                HudTheme(enabled = true, motion = HudMotion.FULL) {
                    hudSeen = LocalHudTheme.current
                }
            }
        }
        composeRule.waitForIdle()
        val hud = hudSeen
        assertNotNull(hud)
        assertEquals(HudTokens, hud!!.tokens)
        // 玻璃外观变体基线参数冻结（AC-11）
        assertEquals(0.6f, hud.glassAppearance.blurFactor, 0f)
        assertEquals(0.4f, hud.glassAppearance.lensFactor, 0f)
    }
}
