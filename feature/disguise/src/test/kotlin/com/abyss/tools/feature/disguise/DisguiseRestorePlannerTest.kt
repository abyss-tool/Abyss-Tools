package com.abyss.tools.feature.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 一键恢复决策内核单测（FEAT-027 FR-002）：事实位裁剪 / 机型无条件
 * 恢复 / 固定顺序的完整矩阵。纯 JVM（决策内核零 Android 依赖）。
 */
class DisguiseRestorePlannerTest {

    // ── 机型身份无条件执行（无本地事实位，幂等 + 读回断言）────────────

    @Test
    fun `全静默时机型身份仍入执行集 - 其余四项裁剪`() {
        val plan = DisguiseRestorePlanner.plan(
            DisguiseRestoreFacts(
                batterySpoofActive = false,
                signalOverlayActive = false,
                locationSpoofActive = false,
                thresholdApplied = false,
            ),
        )
        assertEquals(listOf(RestoreAllAction.RESET_MODEL_IDENTITY), plan.toExecute)
        assertEquals(
            listOf(
                RestoreAllAction.RESET_BATTERY,
                RestoreAllAction.STOP_SIGNAL_OVERLAY,
                RestoreAllAction.STOP_LOCATION_SPOOF,
                RestoreAllAction.RESET_SIGNAL_THRESHOLD,
            ),
            plan.skipped,
        )
    }

    @Test
    fun `全在装时五项全执行且顺序钉住`() {
        val plan = DisguiseRestorePlanner.plan(
            DisguiseRestoreFacts(
                batterySpoofActive = true,
                signalOverlayActive = true,
                locationSpoofActive = true,
                thresholdApplied = true,
            ),
        )
        assertEquals(
            listOf(
                RestoreAllAction.RESET_MODEL_IDENTITY,
                RestoreAllAction.RESET_BATTERY,
                RestoreAllAction.STOP_SIGNAL_OVERLAY,
                RestoreAllAction.STOP_LOCATION_SPOOF,
                RestoreAllAction.RESET_SIGNAL_THRESHOLD,
            ),
            plan.toExecute,
        )
        assertTrue(plan.skipped.isEmpty())
    }

    // ── 事实位逐项裁剪（每项独立判定，互不影响）───────────────────────

    @Test
    fun `仅电量在装 - 执行集为机型与电量`() {
        val plan = DisguiseRestorePlanner.plan(
            DisguiseRestoreFacts(
                batterySpoofActive = true,
                signalOverlayActive = false,
                locationSpoofActive = false,
                thresholdApplied = false,
            ),
        )
        assertEquals(
            listOf(RestoreAllAction.RESET_MODEL_IDENTITY, RestoreAllAction.RESET_BATTERY),
            plan.toExecute,
        )
    }

    @Test
    fun `仅信号与门限在装 - 执行集为三者`() {
        val plan = DisguiseRestorePlanner.plan(
            DisguiseRestoreFacts(
                batterySpoofActive = false,
                signalOverlayActive = true,
                locationSpoofActive = false,
                thresholdApplied = true,
            ),
        )
        assertEquals(
            listOf(
                RestoreAllAction.RESET_MODEL_IDENTITY,
                RestoreAllAction.STOP_SIGNAL_OVERLAY,
                RestoreAllAction.RESET_SIGNAL_THRESHOLD,
            ),
            plan.toExecute,
        )
        assertEquals(
            listOf(RestoreAllAction.RESET_BATTERY, RestoreAllAction.STOP_LOCATION_SPOOF),
            plan.skipped,
        )
    }

    @Test
    fun `执行集与跳过集恰好划分全部动作 - 无重叠无遗漏`() {
        val matrices = listOf(
            DisguiseRestoreFacts(false, false, false, false),
            DisguiseRestoreFacts(true, false, false, false),
            DisguiseRestoreFacts(false, true, true, false),
            DisguiseRestoreFacts(true, true, true, true),
            DisguiseRestoreFacts(false, false, true, true),
        )
        matrices.forEach { facts ->
            val plan = DisguiseRestorePlanner.plan(facts)
            assertEquals(
                "执行 ∪ 跳过 = 全集（输入：$facts）",
                RestoreAllAction.entries.toList(),
                (plan.toExecute + plan.skipped).sortedBy { it.ordinal },
            )
            assertTrue("执行 ∩ 跳过 = 空（输入：$facts）", plan.toExecute.none { it in plan.skipped })
        }
    }

    // ── 结果行用语（label / skipReason 全覆盖且非空）───────────────────

    @Test
    fun `label 与 skipReason 全动作非空`() {
        RestoreAllAction.entries.forEach { action ->
            assertTrue(DisguiseRestorePlanner.label(action).isNotBlank())
            assertTrue(DisguiseRestorePlanner.skipReason(action).isNotBlank())
        }
    }

    @Test
    fun `label 五项互异 - 结果行不会同名混淆`() {
        val labels = RestoreAllAction.entries.map { DisguiseRestorePlanner.label(it) }
        assertEquals(labels.size, labels.toSet().size)
    }
}
