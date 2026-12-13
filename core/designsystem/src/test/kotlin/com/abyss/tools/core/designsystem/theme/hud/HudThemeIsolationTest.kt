package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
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
 *  - 开启态：契约可读、动效档正确下发；HUD 作用域内派生红黑色板（M5.1
 *    页面级适配修复），AbyssTheme 原色板实例不被回写；mono 档下 HUD
 *    不接管，色板零漂移。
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
        // N-UI-009 §5.1：稳定壳 —— 关闭态 typography / shapes 也必须与
        // wrapper 外逐字段相等（恒定 MaterialTheme 结构，AC-1 零漂移）。
        var insideTypography: Typography? = null
        var outsideTypography: Typography? = null
        var insideShapes: Shapes? = null
        var outsideShapes: Shapes? = null
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme {
                outsideScheme = MaterialTheme.colorScheme
                outsideTypography = MaterialTheme.typography
                outsideShapes = MaterialTheme.shapes
                HudTheme(enabled = false) {
                    hudSeen = LocalHudTheme.current
                    insideScheme = MaterialTheme.colorScheme
                    insideTypography = MaterialTheme.typography
                    insideShapes = MaterialTheme.shapes
                }
            }
        }
        composeRule.waitForIdle()
        assertNull(hudSeen)
        assertEquals(outsideScheme, insideScheme)
        assertEquals(outsideTypography, insideTypography)
        assertEquals(outsideShapes, insideShapes)
    }

    @Test
    fun 开启态_契约下发动效档且HUD作用域派生红黑色板() {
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
        // M5.1 全局覆盖修复：HUD 作用域内派生红黑色板，让一级 / 二级 /
        // 三级页面的全部 M3 组件自动适配；派生的是新实例，AbyssTheme
        // 原 colorScheme 未被回写（outside 仍为原蓝黑色板）。
        assertEquals(HudTokens.Bg, insideScheme!!.background)
        assertEquals(HudTokens.Surface, insideScheme.surface)
        assertEquals(HudTokens.Red, insideScheme.primary)
        // §15 去白：默认义眼红档下，字色 = 未启用两强调色随机档（霓虹青 /
        // 荧光黄 swatch 二选一，rollTextAccent 随机裁决）—— 暖白零复现。
        val textCandidates = listOf(
            com.abyss.tools.core.designsystem.theme.CyberpunkAccent.NEON_CYAN.swatch,
            com.abyss.tools.core.designsystem.theme.CyberpunkAccent.FLUX_YELLOW.swatch,
        )
        org.junit.Assert.assertTrue(
            "字色必须是未启用两强调色随机档：${insideScheme.onSurface}",
            insideScheme.onSurface in textCandidates,
        )
        org.junit.Assert.assertNotEquals(outsideScheme, insideScheme)
    }

    @Test
    fun mono档_HUD不接管且色板零漂移() {
        var hudSeen: HudThemeContract? = DefaultHudTheme(HudMotion.FULL) // 哨兵
        var insideScheme: ColorScheme? = null
        var outsideScheme: ColorScheme? = null
        composeRule.setContent {
            com.abyss.tools.core.designsystem.theme.AbyssTheme(mono = true) {
                outsideScheme = MaterialTheme.colorScheme
                HudTheme(enabled = true) {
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
