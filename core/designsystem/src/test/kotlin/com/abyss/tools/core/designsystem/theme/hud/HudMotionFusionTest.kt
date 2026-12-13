package com.abyss.tools.core.designsystem.theme.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 融合动效随机池裁决单测（N-UI-008 §19 · 2026-12-14 用户指令「把四个
 * 动效融合为一个，随机触发切换」）。
 *
 * 与 `CyberpunkAccentRandomizer` 同源纪律：纯函数、随机值注入、永不返回
 * 当前档、fail-closed。冻结项：随机池 = 原四档、触发概率 = 1/3。
 */
class HudMotionFusionTest {

    @Test
    fun 随机池_冻结四档且不含融合档() {
        assertEquals(
            listOf(
                HudMotion.FULL,
                HudMotion.REDUCED_MOTION,
                HudMotion.STATIC,
                HudMotion.HIGH_CONTRAST,
            ),
            HudMotionFusion.pool,
        )
        assertTrue(HudMotion.FUSION !in HudMotionFusion.pool)
    }

    @Test
    fun 触发概率_冻结三分之一() {
        assertEquals(1f / 3f, HudMotionFusion.TriggerProbability, 0f)
    }

    @Test
    fun 触发时_永不返回当前档且只落随机池() {
        val picks = floatArrayOf(0f, 0.34f, 0.67f, 0.99f)
        for (current in HudMotionFusion.pool) {
            for (pick in picks) {
                val next = HudMotionFusion.roll(current, trigger = 0f, pick = pick)
                    ?: error("触发态必须换档（current=$current, pick=$pick）")
                assertTrue("next 必须落在四档随机池：$next", next in HudMotionFusion.pool)
                assertTrue("next 不得等于当前档：current=$current next=$next", next != current)
            }
        }
    }

    @Test
    fun 候选档_其余三档均匀可达() {
        for (current in HudMotionFusion.pool) {
            val seen = HashSet<HudMotion>()
            // pick 在 [0,1) 上细扫，候选下标 0..2 全部可达。
            var i = 0
            while (i < 300) {
                val next = HudMotionFusion.roll(current, trigger = 0f, pick = i / 300f)
                if (next != null) seen.add(next)
                i++
            }
            assertEquals(
                "current=$current 时其余三档必须全部可达",
                HudMotionFusion.pool.filter { it != current }.toSet(),
                seen,
            )
        }
    }

    @Test
    fun 融合档作为当前_候选为完整四档() {
        val seen = HashSet<HudMotion>()
        var i = 0
        while (i < 400) {
            HudMotionFusion.roll(HudMotion.FUSION, trigger = 0f, pick = i / 400f)
                ?.let(seen::add)
            i++
        }
        assertEquals(HudMotionFusion.pool.toSet(), seen)
    }

    @Test
    fun 未触发或越界_返回null不换档() {
        val current = HudMotion.FULL
        // 未命中触发概率（含边界 1/3 与以上）
        assertNull(HudMotionFusion.roll(current, trigger = HudMotionFusion.TriggerProbability, pick = 0.5f))
        assertNull(HudMotionFusion.roll(current, trigger = 0.9f, pick = 0.5f))
        assertNull(HudMotionFusion.roll(current, trigger = -0.1f, pick = 0.5f))
        assertNull(HudMotionFusion.roll(current, trigger = Float.NaN, pick = 0.5f))
        // 触发但 pick 非法（NaN / 越界）
        assertNull(HudMotionFusion.roll(current, trigger = 0f, pick = Float.NaN))
        assertNull(HudMotionFusion.roll(current, trigger = 0f, pick = 1f))
        assertNull(HudMotionFusion.roll(current, trigger = 0f, pick = -0.1f))
    }
}
