package com.abyss.tools.core.common.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DSG-001 会话账本逆序恢复（纯 JVM）。
 *
 * 重点钉死：后开先关、同一动作只恢复一次、被拦截 / 已回滚的动作不进计划、
 * 会话级与手动交还动作无需显式恢复。
 */
class SessionLedgerTest {

    private fun entry(
        route: DisguiseRoute,
        seq: Int,
        at: Long,
        verdict: EffectVerdict = EffectVerdict.APPLIED,
    ) = SessionEntry(route = route, seq = seq, startedAtEpochMs = at, verdict = verdict)

    @Test
    fun `空账本无恢复动作`() {
        assertTrue(SessionLedger.restorePlan(emptyList()).isEmpty())
    }

    @Test
    fun `逆序恢复后开先关`() {
        val plan = SessionLedger.restorePlan(
            listOf(
                entry(DisguiseRoute.BATTERY_DUMPSYS, seq = 1, at = 100),
                entry(DisguiseRoute.MODEL_SETTINGS_NAMES, seq = 2, at = 200),
            ),
        )
        assertEquals(
            listOf(DisguiseRoute.MODEL_SETTINGS_NAMES, DisguiseRoute.BATTERY_DUMPSYS),
            plan,
        )
    }

    @Test
    fun `同一动作多次尝试只取最后一次`() {
        val plan = SessionLedger.restorePlan(
            listOf(
                entry(DisguiseRoute.BATTERY_DUMPSYS, seq = 1, at = 100),
                entry(DisguiseRoute.BATTERY_DUMPSYS, seq = 2, at = 300),
                entry(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY, seq = 3, at = 200),
            ),
        )
        assertEquals(
            listOf(DisguiseRoute.BATTERY_DUMPSYS, DisguiseRoute.SIGNAL_REAL_CONNECTIVITY),
            plan,
        )
        assertEquals("同一路由只出现一次", 1, plan.count { it == DisguiseRoute.BATTERY_DUMPSYS })
    }

    @Test
    fun `被拦截与已回滚的动作不进恢复计划`() {
        val plan = SessionLedger.restorePlan(
            listOf(
                entry(DisguiseRoute.BATTERY_DUMPSYS, seq = 1, at = 100, verdict = EffectVerdict.BLOCKED),
                entry(DisguiseRoute.MODEL_SETTINGS_NAMES, seq = 2, at = 200, verdict = EffectVerdict.REVERTED),
                entry(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY, seq = 3, at = 300, verdict = EffectVerdict.UNVERIFIED),
            ),
        )
        assertEquals(listOf(DisguiseRoute.SIGNAL_REAL_CONNECTIVITY), plan)
    }

    @Test
    fun `手动交还动作无需显式恢复`() {
        val plan = SessionLedger.restorePlan(
            listOf(
                entry(DisguiseRoute.MODEL_PROFILE_EXPORT, seq = 1, at = 100),
                entry(DisguiseRoute.MODEL_SETTINGS_NAMES, seq = 2, at = 200),
            ),
        )
        assertEquals(listOf(DisguiseRoute.MODEL_SETTINGS_NAMES), plan)
    }

    @Test
    fun `移除叠加视图动作进入恢复计划`() {
        val plan = SessionLedger.restorePlan(
            listOf(entry(DisguiseRoute.BATTERY_OVERLAY, seq = 1, at = 100)),
        )
        assertEquals(listOf(DisguiseRoute.BATTERY_OVERLAY), plan)
    }

    @Test
    fun `恢复计划确定性`() {
        val entries = listOf(
            entry(DisguiseRoute.BATTERY_DUMPSYS, seq = 1, at = 100),
            entry(DisguiseRoute.MODEL_SETTINGS_NAMES, seq = 2, at = 200),
        )
        repeat(3) {
            assertEquals(SessionLedger.restorePlan(entries), SessionLedger.restorePlan(entries))
        }
    }
}
