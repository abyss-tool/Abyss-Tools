package com.abyss.tools.core.common.disguise

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.DisguiseMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DSG-001 策略路由选择与模式放行真值（纯 JVM）。
 *
 * 重点钉死四处：
 *  - 选择纯函数确定性：同输入同输出、降级链有界（≤ 3）；
 *  - 可达层只在有验证证据时计分：未验证 R 路由不得压过已验证 P 路由；
 *  - 用户锁定仅在当前可用时生效，否则忽略回落；
 *  - 三档（省电 / 最像 / 只看截图）与 OEM 黑名单的过滤语义。
 */
class RoutePlannerTest {

    private val shizuku = setOf(Capability.SHIZUKU_SHELL)

    private fun signalContext(
        caps: Set<Capability> = shizuku,
        verified: Map<DisguiseRoute, EffectLayer> = emptyMap(),
        failures: Map<DisguiseRoute, Int> = emptyMap(),
        oem: String? = null,
    ) = RouteContext(capabilities = caps, verifiedLayers = verified, failureRates = failures, oemTag = oem)

    @Test
    fun `信号套件默认主路为层最高的 CarrierConfig shell`() {
        val plan = RoutePlanner.plan(DisguiseSuite.SIGNAL, signalContext())
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL, plan.primary)
        assertEquals(
            listOf(
                DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL,
                DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE,
                DisguiseRoute.SIGNAL_REAL_CONNECTIVITY,
            ),
            plan.chain,
        )
        assertTrue("降级链有界", plan.chain.size <= RoutePlanner.MAX_CHAIN)
    }

    @Test
    fun `三星黑名单排除 shell 后主路落到委托通道`() {
        val plan = RoutePlanner.plan(DisguiseSuite.SIGNAL, signalContext(oem = "samsung"))
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE, plan.primary)
    }

    @Test
    fun `未验证的 R 路由不得压过已验证的 P 路由`() {
        val verified = mapOf<DisguiseRoute, EffectLayer>(
            DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL to EffectLayer.C,
            DisguiseRoute.SIGNAL_DEMO_NETWORK to EffectLayer.P,
        )
        val plan = RoutePlanner.plan(DisguiseSuite.SIGNAL, signalContext(verified = verified))
        assertEquals("有证据的 shell 仍居首", DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL, plan.primary)
        assertEquals(
            "已验证 P 路由排在未验证 R 路由之前",
            listOf(
                DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL,
                DisguiseRoute.SIGNAL_DEMO_NETWORK,
                DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE,
            ),
            plan.chain,
        )
    }

    @Test
    fun `能力不足时信号套件只剩零授权 Demo 路`() {
        val plan = RoutePlanner.plan(DisguiseSuite.SIGNAL, signalContext(caps = emptySet()))
        assertEquals(DisguiseRoute.SIGNAL_DEMO_NETWORK, plan.primary)
        assertEquals(1, plan.chain.size)
    }

    @Test
    fun `电量套件在 Shizuku 与悬浮窗齐全时主路为 dumpsys`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.BATTERY,
            RouteContext(capabilities = setOf(Capability.SHIZUKU_SHELL, Capability.OVERLAY)),
        )
        assertEquals(DisguiseRoute.BATTERY_DUMPSYS, plan.primary)
        assertEquals(
            listOf(
                DisguiseRoute.BATTERY_DUMPSYS,
                DisguiseRoute.BATTERY_DEMO,
                DisguiseRoute.BATTERY_OVERLAY,
            ),
            plan.chain,
        )
    }

    @Test
    fun `电量套件零能力只剩 Demo 路`() {
        val plan = RoutePlanner.plan(DisguiseSuite.BATTERY, RouteContext(capabilities = emptySet()))
        assertEquals(DisguiseRoute.BATTERY_DEMO, plan.primary)
    }

    @Test
    fun `机型套件最像档优先配置写入通道`() {
        val plan = RoutePlanner.plan(DisguiseSuite.MODEL, RouteContext(capabilities = shizuku))
        assertEquals(DisguiseRoute.MODEL_SETTINGS_NAMES, plan.primary)
        assertEquals(
            listOf(
                DisguiseRoute.MODEL_SETTINGS_NAMES,
                DisguiseRoute.MODEL_SETTINGS_DEEPLINK,
                DisguiseRoute.MODEL_PROFILE_EXPORT,
            ),
            plan.chain,
        )
    }

    @Test
    fun `只看截图档只放行像素层路由`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.MODEL,
            RouteContext(capabilities = shizuku),
            tier = RouteTier.SCREENSHOT_ONLY,
        )
        assertEquals(DisguiseRoute.MODEL_PROFILE_EXPORT, plan.primary)
        assertTrue("只含像素层", plan.chain.all { it.maxLayer == EffectLayer.P })
    }

    @Test
    fun `省电档排除手动交还路由`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.MODEL,
            RouteContext(capabilities = shizuku),
            tier = RouteTier.POWER_SAFE,
        )
        assertEquals(DisguiseRoute.MODEL_SETTINGS_NAMES, plan.primary)
        assertTrue("不含手动交还", plan.chain.none { it.recovery == RecoveryKind.MANUAL_HANDOFF })
    }

    @Test
    fun `用户锁定可用路由时置顶`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            signalContext(),
            locked = DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE,
        )
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE, plan.primary)
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE, plan.chain.first())
    }

    @Test
    fun `锁定路由不可用时被忽略并回落自动选择`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            signalContext(caps = emptySet()),
            locked = DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL,
        )
        assertEquals(DisguiseRoute.SIGNAL_DEMO_NETWORK, plan.primary)
    }

    @Test
    fun `锁定路由跨套件时不生效`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            signalContext(),
            locked = DisguiseRoute.BATTERY_DUMPSYS,
        )
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL, plan.primary)
    }

    @Test
    fun `锁定路由被档位排除时忽略`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            signalContext(),
            tier = RouteTier.SCREENSHOT_ONLY,
            locked = DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL,
        )
        assertEquals(DisguiseRoute.SIGNAL_DEMO_NETWORK, plan.primary)
    }

    @Test
    fun `失败率高的路由在同层内后置`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            signalContext(failures = mapOf(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL to 90)),
        )
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE, plan.primary)
        assertEquals(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL, plan.chain.last())
    }

    @Test
    fun `只看截图档零能力时仍落到 Demo 路`() {
        val plan = RoutePlanner.plan(
            DisguiseSuite.SIGNAL,
            signalContext(caps = emptySet()),
            tier = RouteTier.SCREENSHOT_ONLY,
        )
        assertEquals(DisguiseRoute.SIGNAL_DEMO_NETWORK, plan.primary)
        assertTrue("只含像素层", plan.chain.all { it.maxLayer == EffectLayer.P })
    }

    @Test
    fun `选择纯函数确定性`() {
        val ctx = signalContext()
        repeat(5) {
            assertEquals(
                RoutePlanner.plan(DisguiseSuite.SIGNAL, ctx),
                RoutePlanner.plan(DisguiseSuite.SIGNAL, ctx),
            )
        }
    }

    @Test
    fun `低档模式只放行零系统写入的像素层路由`() {
        val enabled = RouteModeTruth.enabledRoutes(DisguiseMode.LOW)
        assertTrue(RouteModeTruth.isEnabled(DisguiseMode.LOW, DisguiseRoute.BATTERY_DEMO))
        assertTrue(RouteModeTruth.isEnabled(DisguiseMode.LOW, DisguiseRoute.SIGNAL_DEMO_NETWORK))
        assertTrue(
            "需悬浮窗的叠加层路由不在低档放行集",
            !RouteModeTruth.isEnabled(DisguiseMode.LOW, DisguiseRoute.SIGNAL_OVERLAY_ART),
        )
        assertTrue("低档不含需 Shizuku 的真实态路由", DisguiseRoute.BATTERY_DUMPSYS !in enabled)
    }

    @Test
    fun `高档模式放行全部路由`() {
        assertEquals(DisguiseRoute.entries.toSet(), RouteModeTruth.enabledRoutes(DisguiseMode.HIGH))
        assertEquals(DisguiseRoute.entries.toSet(), RouteModeTruth.enabledRoutes(DisguiseMode.ULTRA))
    }
}
