package com.abyss.tools.core.common.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-DSG-002 AC-001：六态语气 / 四层证据 / 计划摘要的纯 JVM 回归。 */
class EffectPresentationTest {

    @Test
    fun onlyAppliedUsesSuccessTone() {
        val success = EffectVerdict.entries.filter { EffectPresentations.toneOf(it) == EffectTone.APPLIED }
        assertEquals(listOf(EffectVerdict.APPLIED), success)
        assertFalse(EffectPresentations.toneOf(EffectVerdict.CONFIG_WRITTEN_ONLY) == EffectTone.APPLIED)
        assertFalse(EffectPresentations.toneOf(EffectVerdict.UNVERIFIED) == EffectTone.APPLIED)
    }

    @Test
    fun everyVerdictHasNonEmptyPresentation() {
        EffectVerdict.entries.forEach { verdict ->
            val p = EffectPresentations.of(verdict)
            assertTrue(p.stateLabel.isNotBlank())
            assertTrue(p.honestLabel.isNotBlank())
            assertTrue(p.honestLabel.length < 18)
        }
    }

    @Test
    fun evidenceRowsFollowFourLayerOrder() {
        val rows = EffectPresentations.evidenceRows(
            EffectEvidence(commandOk = true, configOk = true, pixelOk = false, appReadOk = false)
        )
        assertEquals(listOf("命令下发", "配置回读", "像素证据", "App 读数"), rows.map { it.first })
        assertEquals(listOf("已取得", "已取得", "未取得", "未取得"), rows.map { it.second })
    }

    @Test
    fun decisiveLayerFollowsClaimedLayer() {
        assertEquals("App 读数", EffectPresentations.decisiveLayer(DisguiseRoute.BATTERY_DUMPSYS))
        assertEquals("配置回读", EffectPresentations.decisiveLayer(DisguiseRoute.MODEL_SETTINGS_NAMES))
        assertEquals("像素证据", EffectPresentations.decisiveLayer(DisguiseRoute.BATTERY_DEMO))
    }

    @Test
    fun emptyPlanIsHonest() {
        val plan = RoutePlan(DisguiseSuite.BATTERY, null, emptyList(), "无可用路由")
        assertEquals("无可用路由", EffectPresentations.planSummary(plan))
    }

    @Test
    fun planSummaryShowsBoundedChain() {
        val plan = RoutePlan(
            DisguiseSuite.SIGNAL,
            DisguiseRoute.SIGNAL_DEMO_NETWORK,
            listOf(DisguiseRoute.SIGNAL_DEMO_NETWORK, DisguiseRoute.SIGNAL_OVERLAY_ART),
            "按已验证层排序",
        )
        assertEquals("SIGNAL_DEMO_NETWORK · 2 条降级链", EffectPresentations.planSummary(plan))
    }

    @Test
    fun toneSetCoversSixUiStates() {
        assertEquals(6, EffectTone.entries.size)
        assertTrue(EffectTone.PROFILE_ONLY in EffectTone.entries)
    }
}
