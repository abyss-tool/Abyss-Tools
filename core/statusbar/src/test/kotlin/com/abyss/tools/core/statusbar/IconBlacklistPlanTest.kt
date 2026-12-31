package com.abyss.tools.core.statusbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F-1（P11-C）· IconBlacklist 二阶注入面收口回归测试。
 *
 * 登记表 §1「必需回归测试」逐条：敌意原值矩阵（引号 / 反引号 / `$()` / 换行 /
 * 分号 / 管道等）→ 回滚全部走 delete 分支；正常键集合往返不变；插值段不可能
 * 含 `[A-Za-z0-9._:-]` 之外字符（穷举敌意样本断言）。
 */
class IconBlacklistPlanTest {

    // ── 敌意原值矩阵：restoreDecision 全部走 DeleteUnsafe ──────────────

    @Test
    fun `敌意原值矩阵回滚全部走 delete 分支（不猜原值）`() {
        for (sample in IconBlacklistPlan.HOSTILE_SAMPLES) {
            val decision = IconBlacklistPlan.restoreDecision(sample)
            assertTrue(
                "敌意样本「$sample」必须走 DeleteUnsafe，实际 $decision",
                decision is IconBlacklistPlan.RestoreDecision.DeleteUnsafe,
            )
        }
    }

    @Test
    fun `敌意原值样本覆盖全字符类`() {
        // 引号族（含转义形态）、命令替换、换行、元字符、非 ASCII、超长段
        val samples = IconBlacklistPlan.HOSTILE_SAMPLES
        assertTrue(samples.any { "'" in it })
        assertTrue(samples.any { "\\" in it })
        assertTrue(samples.any { "\"" in it })
        assertTrue(samples.any { "`" in it })
        assertTrue(samples.any { "\$" in it })
        assertTrue(samples.any { "\n" in it })
        assertTrue(samples.any { ";" in it })
        assertTrue(samples.any { "|" in it })
        assertTrue(samples.any { it.contains("rm -rf") })
        assertTrue(samples.any { it > "\u007F" }) // 非 ASCII（é / 中文）
    }

    @Test
    fun `超长段（超过 128 字符）判不安全`() {
        val long = "a".repeat(129)
        assertTrue(IconBlacklistPlan.restoreDecision(long) is IconBlacklistPlan.RestoreDecision.DeleteUnsafe)
        val exactly = "a".repeat(128)
        assertEquals(
            IconBlacklistPlan.RestoreDecision.WriteBack(exactly),
            IconBlacklistPlan.restoreDecision(exactly),
        )
    }

    // ── 空值 / 未设置：DeleteUnset 语义不变 ────────────────────────────

    @Test
    fun `null 与 null 字面量与空白走 DeleteUnset`() {
        assertTrue(IconBlacklistPlan.restoreDecision(null) is IconBlacklistPlan.RestoreDecision.DeleteUnset)
        assertTrue(IconBlacklistPlan.restoreDecision("null") is IconBlacklistPlan.RestoreDecision.DeleteUnset)
        assertTrue(IconBlacklistPlan.restoreDecision("  ") is IconBlacklistPlan.RestoreDecision.DeleteUnset)
    }

    // ── 正常键集合：往返不变 ───────────────────────────────────────────

    @Test
    fun `正常键集合回滚原样写回（往返不变）`() {
        val normal = "alarm_clock,battery,clock,wifi"
        assertEquals(
            IconBlacklistPlan.RestoreDecision.WriteBack(normal),
            IconBlacklistPlan.restoreDecision(normal),
        )
        // 白名单字符集内的点 / 冒号 / 下划线 / 连字符同样可写回
        assertEquals(
            IconBlacklistPlan.RestoreDecision.WriteBack("a.b:c-d_e"),
            IconBlacklistPlan.restoreDecision("a.b:c-d_e"),
        )
    }

    @Test
    fun `正常原值合并目标往返：原值 ∪ 新键排序 CSV`() {
        assertEquals(
            "battery,clock,wifi",
            IconBlacklistPlan.safeMergeTarget("wifi", listOf("battery", "clock")),
        )
        assertEquals(
            "clock",
            IconBlacklistPlan.safeMergeTarget(null, listOf("clock")),
        )
        assertEquals(
            "battery,wifi",
            IconBlacklistPlan.safeMergeTarget("null", listOf("wifi", "battery")),
        )
    }

    // ── apply 写入路径：敌意原值 → null（fail-closed 拒绝写入）─────────

    @Test
    fun `敌意原值合并目标全部返回 null（写入路径 fail-closed）`() {
        for (sample in IconBlacklistPlan.HOSTILE_SAMPLES) {
            assertNull(
                "敌意样本「$sample」的合并目标必须为 null（拒绝写入）",
                IconBlacklistPlan.safeMergeTarget(sample, listOf("wifi")),
            )
        }
    }

    @Test
    fun `敌意新增键同样拒绝合并（防 keys 来源漂移）`() {
        assertNull(IconBlacklistPlan.safeMergeTarget(null, listOf("wifi;rm -rf x")))
        assertNull(IconBlacklistPlan.safeMergeTarget(null, listOf("a|b")))
        assertNull(IconBlacklistPlan.safeMergeTarget(null, listOf("")))
    }

    // ── 验收条件：插值段不可能越字符集 ────────────────────────────────

    @Test
    fun `写回值与合并目标的每一插值段都在安全字符集内（穷举断言）`() {
        val segmentRe = IconBlacklistPlan.SAFE_SEGMENT_RE
        // 所有合法输入产出的合法输出段，逐段过 `[A-Za-z0-9._:-]{1,128}`
        val legalInputs = listOf(
            "wifi", "alarm_clock", "a.b", "c:d", "e-f", "g_h",
            "x".repeat(128), "mix.Ed-Case:0123",
        )
        for (raw in legalInputs) {
            val decision = IconBlacklistPlan.restoreDecision(raw)
            assertTrue("合法输入「$raw」应可写回", decision is IconBlacklistPlan.RestoreDecision.WriteBack)
            val value = (decision as IconBlacklistPlan.RestoreDecision.WriteBack).value
            value.split(',').forEach { seg ->
                assertTrue("写回段「$seg」越安全字符集", segmentRe.matches(seg))
            }
        }
        for (raw in legalInputs) {
            val merged = IconBlacklistPlan.safeMergeTarget(raw, listOf("wifi", "clock"))
            assertTrue("合法输入的合并目标不应为 null", merged != null)
            merged!!.split(',').forEach { seg ->
                assertTrue("合并段「$seg」越安全字符集", segmentRe.matches(seg))
            }
        }
    }

    @Test
    fun `isSafeValue 逐字符集边界`() {
        assertTrue(IconBlacklistPlan.isSafeValue(null))
        assertTrue(IconBlacklistPlan.isSafeValue("null"))
        assertTrue(IconBlacklistPlan.isSafeValue("a,b.c:d-e_f"))
        assertFalse(IconBlacklistPlan.isSafeValue("a,b c")) // 空白
        assertFalse(IconBlacklistPlan.isSafeValue("a,\$b"))
        assertFalse(IconBlacklistPlan.isSafeValue("a,'b'"))
        assertFalse(IconBlacklistPlan.isSafeValue("a,b;c"))
    }

    @Test
    fun `既有行为回归：csv 与 parse 与 matches 不受 F-1 改动影响`() {
        assertEquals("battery,wifi", IconBlacklistPlan.csv(setOf(SystemIconId.WIFI, SystemIconId.BATTERY)))
        assertTrue(IconBlacklistPlan.parse("null").isEmpty())
        assertTrue(IconBlacklistPlan.matches("wifi,battery", setOf(SystemIconId.BATTERY, SystemIconId.WIFI)))
        assertNull(IconBlacklistPlan.restoreValue("null"))
        assertEquals("wifi", IconBlacklistPlan.restoreValue(" wifi "))
    }
}
