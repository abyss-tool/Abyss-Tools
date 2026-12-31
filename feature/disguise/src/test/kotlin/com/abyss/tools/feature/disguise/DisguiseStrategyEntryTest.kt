package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.common.disguise.EffectLayer
import com.abyss.tools.core.common.disguise.RouteContext
import com.abyss.tools.core.common.disguise.RoutePlanner
import com.abyss.tools.core.common.disguise.RouteTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DSG-004：四件套「策略路由」入口的选路契约。
 *
 * 入口本身是 Compose，这里钉住它驱动 [RoutePlanner] 的事实口径：能力来自
 * 权限快照、OEM 来自设备标识、档位与锁定只影响预览计划，不擅自称生效。
 */
class DisguiseStrategyEntryTest {

    private val fullCapabilities = setOf(Capability.SHIZUKU_SHELL, Capability.OVERLAY)

    @Test
    fun `空能力下四套件只给无需授权的仅像素主路`() {
        DisguiseSuite.entries.forEach { suite ->
            val plan = RoutePlanner.plan(suite, RouteContext(capabilities = emptySet()))
            assertTrue("${suite.label} 应有诚实兜底主路", plan.primary != null)
            assertEquals(EffectLayer.P, plan.primary!!.maxLayer)
            assertTrue(plan.chain.all { it.requires.isEmpty() })
            assertTrue(plan.chain.all { it.suite == suite })
        }
    }

    @Test
    fun `完整能力下四套件主路属于本套件且有界`() {
        DisguiseSuite.entries.forEach { suite ->
            val plan = RoutePlanner.plan(
                suite,
                RouteContext(capabilities = fullCapabilities),
                RouteTier.MOST_LIKE,
            )
            assertTrue(plan.primary != null)
            assertTrue(plan.chain.isNotEmpty())
            assertTrue(plan.chain.size <= RoutePlanner.MAX_CHAIN)
            assertTrue(plan.chain.all { it.suite == suite })
            assertTrue(plan.chain.all { it.availableWith(fullCapabilities) })
        }
    }

    @Test
    fun `只看截图档位只放行仅像素路由`() {
        DisguiseSuite.entries.forEach { suite ->
            val plan = RoutePlanner.plan(
                suite,
                RouteContext(capabilities = fullCapabilities),
                RouteTier.SCREENSHOT_ONLY,
            )
            assertTrue(plan.chain.isNotEmpty())
            assertTrue(plan.chain.all { it.maxLayer == EffectLayer.P })
        }
    }

    @Test
    fun `OEM 黑名单命中不进入预览计划`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            RouteContext(capabilities = fullCapabilities, oemTag = "samsung"),
        )
        assertTrue(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL !in plan.chain)
        assertTrue(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL.registryRow(
            fullCapabilities,
            oemTag = "samsung",
        ).available.not())
    }

    @Test
    fun `用户锁定置顶主路但不越权`() {
        val context = RouteContext(capabilities = setOf(Capability.SHIZUKU_SHELL))
        assertEquals(
            DisguiseRoute.BATTERY_DUMPSYS,
            RoutePlanner.plan(DisguiseSuite.BATTERY, context, locked = DisguiseRoute.BATTERY_DUMPSYS).primary,
        )
        // 锁定跨套件路由不得影响本套件计划
        val plan = RoutePlanner.plan(DisguiseSuite.BATTERY, context, locked = DisguiseRoute.LOCATION_TEST_PROVIDER)
        assertTrue(plan.chain.all { it.suite == DisguiseSuite.BATTERY })
    }
}
