package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 仪表盘权限指示灯四态推导（纯 JVM，可单测）。
 *
 * 口径：五项系统授权 = Shizuku / 无障碍 / 设备管理员（Dhizuku 可替代）/
 * 安装未知应用 / 悬浮窗；未探测快照不误报成缺失。
 */
class PrivilegePulseStateTest {

    private fun probed(vararg caps: Capability) = PrivilegeSnapshot(
        capabilities = caps.toSet(),
        probedAtEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun `未探测快照为未激活`() {
        assertEquals(PrivilegePulseState.INACTIVE, PrivilegeSnapshot().pulseState())
    }

    @Test
    fun `五项系统授权齐全为权限正常`() {
        val s = probed(
            Capability.SHIZUKU_SHELL,
            Capability.ACCESSIBILITY,
            Capability.DEVICE_ADMIN_ACTIVE,
            Capability.INSTALL_UNKNOWN,
            Capability.OVERLAY,
            Capability.SELF_BRANDING,
        )
        assertEquals(PrivilegePulseState.GRANTED, s.pulseState())
    }

    @Test
    fun `其余能力不计入五项系统授权`() {
        val s = probed(Capability.SELF_BRANDING, Capability.APP_OBSERVE)
        assertEquals(PrivilegePulseState.MISSING, s.pulseState())
    }

    @Test
    fun `部分授权为权限受限`() {
        val s = probed(Capability.SHIZUKU_SHELL)
        assertEquals(PrivilegePulseState.LIMITED, s.pulseState())
    }

    @Test
    fun `已探测但五项全缺为权限缺失`() {
        val s = PrivilegeSnapshot(
            capabilities = emptySet(),
            reasons = mapOf(Capability.SHIZUKU_SHELL to "未运行"),
            probedAtEpochMs = 1_700_000_000_000L,
        )
        assertEquals(PrivilegePulseState.MISSING, s.pulseState())
    }

    @Test
    fun `Dhizuku 可替代设备管理员计入授权`() {
        val s = probed(
            Capability.SHIZUKU_SHELL,
            Capability.ACCESSIBILITY,
            Capability.DHIZUKU_ACTIVE,
            Capability.INSTALL_UNKNOWN,
            Capability.OVERLAY,
        )
        assertTrue(s.effectiveHas(Capability.DEVICE_ADMIN_ACTIVE))
        assertFalse(s.has(Capability.DEVICE_ADMIN_ACTIVE))
        assertEquals(PrivilegePulseState.GRANTED, s.pulseState())
    }

    @Test
    fun `四项授权缺一项为受限而非正常`() {
        val s = probed(
            Capability.SHIZUKU_SHELL,
            Capability.ACCESSIBILITY,
            Capability.DEVICE_ADMIN_ACTIVE,
            Capability.INSTALL_UNKNOWN,
        )
        assertEquals(PrivilegePulseState.LIMITED, s.pulseState())
    }
}
