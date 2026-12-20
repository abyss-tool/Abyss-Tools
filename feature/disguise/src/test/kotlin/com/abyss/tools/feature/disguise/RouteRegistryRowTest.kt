package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.EffectLayer
import com.abyss.tools.core.common.disguise.RecoveryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-DSG-003：路由清单行的能力置灰 / 层语义 / 恢复提示（纯函数可单测）。 */
class RouteRegistryRowTest {

    @Test
    fun `能力不足的路由置灰`() {
        // dumpsys battery 需 Shizuku；空能力集 → 不可选
        val row = DisguiseRoute.BATTERY_DUMPSYS.registryRow(emptySet())
        assertFalse(row.available)
        assertTrue(row.requires.contains("Shizuku"))

        // 有 Shizuku → 可选
        assertTrue(
            DisguiseRoute.BATTERY_DUMPSYS
                .registryRow(setOf(Capability.SHIZUKU_SHELL)).available,
        )
    }

    @Test
    fun `无需授权的路由恒可选`() {
        val row = DisguiseRoute.BATTERY_DEMO.registryRow(emptySet())
        assertTrue(row.available)
        assertEquals("无需授权", row.requires)
    }

    @Test
    fun `OEM 黑名单命中置灰`() {
        assertTrue(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL.registryRow(
            setOf(Capability.SHIZUKU_SHELL), oemTag = "samsung",
        ).available.not())
        assertTrue(DisguiseRoute.SIGNAL_CARRIER_CONFIG_SHELL.registryRow(
            setOf(Capability.SHIZUKU_SHELL), oemTag = "pixel",
        ).available)
    }

    @Test
    fun `每行三通道非空且取自元数据`() {
        DisguiseRoute.entries.forEach { route ->
            val row = route.registryRow(setOf(Capability.SHIZUKU_SHELL, Capability.OVERLAY))
            assertEquals(route.name, row.name)
            assertEquals(route.maxLayer.code, row.layer)
            assertTrue(row.layer.isNotBlank())
            assertTrue(row.requires.isNotBlank())
            assertTrue(row.recovery.isNotBlank())
        }
    }

    @Test
    fun `层语义诚实标注`() {
        assertTrue(EffectLayer.P.honestHint().contains("App 读真值"))
        assertTrue(EffectLayer.R.honestHint().contains("App 读数会变"))
        assertTrue(EffectLayer.C.honestHint().contains("消费方未必存在"))
    }

    @Test
    fun `恢复提示与恢复代价一致`() {
        assertTrue(RecoveryKind.REVERSIBLE_WRITE.needsRestoreHint().contains("写回"))
        assertTrue(RecoveryKind.SESSION_ONLY.needsRestoreHint().contains("无需写回"))
    }

    @Test
    fun `四套件全覆盖`() {
        val suites = DisguiseRoute.entries.map { it.suite }.toSet()
        assertEquals(4, suites.size)
    }
}
