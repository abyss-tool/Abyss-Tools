package com.abyss.tools.core.common.disguise

import com.abyss.tools.core.common.Capability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-DSG-001 路由元数据与放行语义（纯 JVM）。
 *
 * 重点钉死三处：
 *  - 每个套件都有路由、四条套件分组完整（元数据完整性静态门禁的 JVM 侧镜像）；
 *  - 能力放行走超集判定（与功能放行同一公式）；
 *  - OEM 黑名单大小写不敏感（samsung 路由与 Samsung 标签等价）。
 */
class DisguiseRouteTest {

    @Test
    fun `四条套件均有路由且分组无遗漏`() {
        for (suite in DisguiseSuite.entries) {
            assertTrue("套件 ${suite.name} 应有路由", DisguiseRoute.bySuite(suite).isNotEmpty())
        }
        val grouped = DisguiseSuite.entries.sumOf { DisguiseRoute.bySuite(it).size }
        assertEquals("分组并集应覆盖全部路由", DisguiseRoute.entries.size, grouped)
    }

    @Test
    fun `每条路由的套件归属与分组一致`() {
        for (route in DisguiseRoute.entries) {
            assertTrue("${route.name} 应属 ${route.suite.name}", route in DisguiseRoute.bySuite(route.suite))
        }
    }

    @Test
    fun `能力放行为超集判定`() {
        val dumpsys = DisguiseRoute.BATTERY_DUMPSYS
        assertTrue(dumpsys.availableWith(setOf(Capability.SHIZUKU_SHELL)))
        assertTrue(dumpsys.availableWith(setOf(Capability.SHIZUKU_SHELL, Capability.ACCESSIBILITY)))
        assertFalse(dumpsys.availableWith(setOf(Capability.ACCESSIBILITY)))

        val demo = DisguiseRoute.BATTERY_DEMO
        assertTrue("零授权路由恒可用", demo.availableWith(emptySet()))
    }

    @Test
    fun `OEM 黑名单大小写不敏感`() {
        val shell = DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL
        assertTrue(shell.blockedFor("samsung"))
        assertTrue(shell.blockedFor("Samsung"))
        assertFalse(shell.blockedFor("pixel"))
        assertFalse("无 OEM 标签不排除", shell.blockedFor(null))
    }

    @Test
    fun `无黑名单路由对任何 OEM 放行`() {
        val delegate = DisguiseRoute.SIGNAL_CARRIER_CONFIG_DELEGATE
        for (oem in listOf("samsung", "xiaomi", "pixel", "coloros", null)) {
            assertFalse("${delegate.name} 不应被 $oem 排除", delegate.blockedFor(oem))
        }
    }
}
