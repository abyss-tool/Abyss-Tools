package com.abyss.tools.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * 合并批次 · 强调色「随机界面随机触发」换装裁决测试（纯 JVM）。
 *
 * [CyberpunkAccentRandomizer.roll] 为纯函数（随机值注入），裁决可确定性
 * 验证：
 *  - 概率边界：trigger 命中 [CyberpunkAccentRandomizer.TriggerProbability]
 *    才换装，阈值之上 / 越界 / NaN 一律不换（fail-closed）；
 *  - 换装语义：命中时必返回与当前档不同的目标档（其余两档均匀覆盖）；
 *  - 均匀性：pick ∈ [0,1) 均匀网格扫描下两目标档各半（无偏）。
 */
class CyberpunkAccentRandomizerTest {

    @Test
    fun 未命中概率_不换装返回null() {
        CyberpunkAccent.entries.forEach { current ->
            assertNull(
                CyberpunkAccentRandomizer.roll(
                    current = current,
                    trigger = CyberpunkAccentRandomizer.TriggerProbability,
                    pick = 0f,
                ),
            )
            assertNull(
                CyberpunkAccentRandomizer.roll(current = current, trigger = 0.99f, pick = 0.5f),
            )
        }
    }

    @Test
    fun 越界与NaN_fail_closed不换装() {
        assertNull(CyberpunkAccentRandomizer.roll(CyberpunkAccent.EYE_RED, trigger = -0.01f, pick = 0.5f))
        assertNull(CyberpunkAccentRandomizer.roll(CyberpunkAccent.EYE_RED, trigger = 1.5f, pick = 0.5f))
        assertNull(
            CyberpunkAccentRandomizer.roll(
                CyberpunkAccent.EYE_RED,
                trigger = Float.NaN,
                pick = 0.5f,
            ),
        )
        assertNull(
            CyberpunkAccentRandomizer.roll(
                CyberpunkAccent.EYE_RED,
                trigger = 0f,
                pick = Float.NaN,
            ),
        )
    }

    @Test
    fun 命中概率_必换装且永不返回当前档() {
        CyberpunkAccent.entries.forEach { current ->
            // 均匀网格全扫描（触发区间内）：每个 pick 都必须给出非当前目标档
            repeat(100) { i ->
                val next = CyberpunkAccentRandomizer.roll(
                    current = current,
                    trigger = 0f,
                    pick = i / 100f,
                )
                assertNotNull("触发命中必须换装：current=$current pick=${i / 100f}", next)
                assertNotEquals("换装语义：不得返回当前档 $current", current, next)
            }
        }
    }

    @Test
    fun 目标档均匀覆盖_两档各半无偏() {
        CyberpunkAccent.entries.forEach { current ->
            val others = CyberpunkAccent.entries.filter { it != current }
            val counts = mutableMapOf<CyberpunkAccent, Int>()
            val total = 1000
            repeat(total) { i ->
                val next = CyberpunkAccentRandomizer.roll(
                    current = current,
                    trigger = 0f,
                    pick = i / total.toFloat(),
                )!!
                counts[next] = (counts[next] ?: 0) + 1
            }
            others.forEach { target ->
                assertEquals(
                    "目标档 $target 应覆盖一半区间（current=$current）",
                    total / 2,
                    counts[target],
                )
            }
        }
    }

    @Test
    fun 概率口径_三分之一() {
        assertEquals(0.33333334f, CyberpunkAccentRandomizer.TriggerProbability, 1e-4f)
    }

    // ── §15 去白批次 · 字色随机裁决（rollTextAccent）──────────────────

    @Test
    fun 字色裁决_永不返回当前档() {
        CyberpunkAccent.entries.forEach { current ->
            repeat(100) { i ->
                val text = CyberpunkAccentRandomizer.rollTextAccent(current, i / 100f)
                assertNotEquals("字色不得为当前档 $current（pick=${i / 100f}）", current, text)
            }
        }
    }

    @Test
    fun 字色裁决_候选集恰为未启用两档() {
        CyberpunkAccent.entries.forEach { current ->
            val others = CyberpunkAccent.entries.filter { it != current }.toSet()
            repeat(100) { i ->
                val text = CyberpunkAccentRandomizer.rollTextAccent(current, i / 100f)
                org.junit.Assert.assertTrue(
                    "字色必须是未启用两强调色之一：current=$current got=$text",
                    text in others,
                )
            }
        }
    }

    @Test
    fun 字色裁决_两档均匀覆盖无偏() {
        CyberpunkAccent.entries.forEach { current ->
            val others = CyberpunkAccent.entries.filter { it != current }
            val counts = mutableMapOf<CyberpunkAccent, Int>()
            val total = 1000
            repeat(total) { i ->
                val text = CyberpunkAccentRandomizer.rollTextAccent(current, i / total.toFloat())
                counts[text] = (counts[text] ?: 0) + 1
            }
            others.forEach { target ->
                assertEquals(
                    "字色档 $target 应覆盖一半区间（current=$current）",
                    total / 2,
                    counts[target],
                )
            }
        }
    }

    @Test
    fun 字色裁决_越界与NaN_fail_closed回落确定性首选() {
        CyberpunkAccent.entries.forEach { current ->
            val fallback = CyberpunkAccent.entries.filter { it != current }.first()
            assertEquals(fallback, CyberpunkAccentRandomizer.rollTextAccent(current, -0.01f))
            assertEquals(fallback, CyberpunkAccentRandomizer.rollTextAccent(current, 1.5f))
            assertEquals(fallback, CyberpunkAccentRandomizer.rollTextAccent(current, Float.NaN))
        }
    }
}
