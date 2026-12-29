package com.abyss.tools.feature.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Verified
import com.abyss.tools.core.designsystem.component.ChipTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U10 · 引导页序状态机测试（N-ENG-012 补测试批次 —— 登记台账指引「页序状态机
 * 单测」；状态机已从 Composable 内联 lambda 提取为 OnboardingNav 纯函数）。
 *
 * 守卫对象：八步门的转移语义 —— 步 0 免责闸门、步 2..5 可跳过、跳过直达
 * 首个不可跳步、末步前进 = 完成（null）、步 0 无上一步；以及每步徽标的
 * 步序完备映射（8 步 + 越界兜底）。
 */
class OnboardingNavTest {

    // ── 页序状态机 ─────────────────────────────────────────────────

    @Test
    fun `步数与可跳区间 —— 八步门、步 2 到 5 可跳`() {
        assertEquals(8, OnboardingNav.TOTAL_STEPS)
        assertEquals(2..5, OnboardingNav.SKIPPABLE_STEPS)
    }

    @Test
    fun `前进 —— 步 0 到 6 逐加一，末步返回 null（完成）`() {
        assertEquals(1, OnboardingNav.next(0))
        assertEquals(6, OnboardingNav.next(5))
        assertEquals(7, OnboardingNav.next(6))
        assertNull(OnboardingNav.next(7))
    }

    @Test
    fun `后退 —— 步 1 起可退，步 0 返回 null（无上一步）`() {
        assertNull(OnboardingNav.back(0))
        assertEquals(0, OnboardingNav.back(1))
        assertEquals(6, OnboardingNav.back(7))
    }

    @Test
    fun `免责闸门 —— 步 0 未勾选不得前进，勾选后放行；其余步恒可前进`() {
        assertFalse(OnboardingNav.canAdvance(step = 0, disclaimerAccepted = false))
        assertTrue(OnboardingNav.canAdvance(step = 0, disclaimerAccepted = true))
        assertTrue(OnboardingNav.canAdvance(step = 3, disclaimerAccepted = false))
        assertTrue(OnboardingNav.canAdvance(step = 7, disclaimerAccepted = false))
    }

    @Test
    fun `跳过 —— 直达首个不可跳步（权限步全越，不阻断流程）`() {
        assertEquals(6, OnboardingNav.skipTo())
        // 从任何可跳步跳过都落在同一步（skipTo 是全局常量口径）
        for (step in OnboardingNav.SKIPPABLE_STEPS) {
            assertEquals(6, OnboardingNav.skipTo())
        }
    }

    @Test
    fun `跳过键显隐 —— 仅步 2 到 5 出现`() {
        for (step in 0..7) {
            assertEquals(step in 2..5, OnboardingNav.isSkippable(step))
        }
    }

    @Test
    fun `返回键显隐 —— 步 0 隐藏`() {
        assertFalse(OnboardingNav.canGoBack(0))
        assertTrue(OnboardingNav.canGoBack(1))
        assertTrue(OnboardingNav.canGoBack(7))
    }

    @Test
    fun `进度占比 —— 已进入的步算已达成（首步八分之一，末步满格）`() {
        assertEquals(1f / 8f, OnboardingNav.progress(0), 1e-6f)
        assertEquals(8f / 8f, OnboardingNav.progress(7), 1e-6f)
        for (step in 0..7) {
            assertTrue(OnboardingNav.progress(step) in 0f..1f)
        }
    }

    @Test
    fun `末步判定 —— 仅步 7`() {
        assertEquals(7, OnboardingNav.TOTAL_STEPS - 1)
        assertFalse(OnboardingNav.isLastStep(6))
        assertTrue(OnboardingNav.isLastStep(7))
    }

    // ── 步序徽标（heroFor 全步完备映射）───────────────────────────

    @Test
    fun `步序徽标 —— 八步图标逐位钉死（步序换徽标必须显式改测试）`() {
        val expected = listOf(
            Icons.Rounded.Layers, Icons.Rounded.Key, Icons.Rounded.Power, Icons.Rounded.Apps,
            Icons.Rounded.Tune, Icons.Rounded.Verified, Icons.Rounded.Explore, Icons.Rounded.CheckCircle,
        )
        for (step in 0..7) {
            assertEquals("步 $step 徽标", expected[step], heroFor(step).icon)
        }
    }

    @Test
    fun `步序徽标 —— 越界兜底末步徽标（不抛异常）`() {
        assertEquals(heroFor(7), heroFor(8))
        assertEquals(heroFor(7), heroFor(-1))
    }

    @Test
    fun `步序徽标 —— 色板与步骤语义一致（首末成功绿、步二警示、步五 ultra）`() {
        assertEquals(ChipTone.OK, heroFor(0).tone)
        assertEquals(ChipTone.WARN, heroFor(2).tone)
        assertEquals(ChipTone.ULTRA, heroFor(5).tone)
        assertEquals(ChipTone.OK, heroFor(7).tone)
    }
}
