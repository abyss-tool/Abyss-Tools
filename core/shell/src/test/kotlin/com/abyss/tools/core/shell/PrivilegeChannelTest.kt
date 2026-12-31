package com.abyss.tools.core.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 统一特权通道（ADR-025）：归墟就绪时功能页门禁自动放行，文案按实际通道说话；
 * 归墟未就绪时 Shizuku 的展示性事实原样保留。
 */
class PrivilegeChannelTest {

    private val shizukuAuthorized = ShizukuStatus.Running(
        version = 13,
        authorized = true,
        serverUid = 2000,
        installedVariants = listOf(ShizukuVariant.SHIZUKU),
    )

    @Test
    fun nexusReadyAuthorizesEvenWhenShizukuIsAbsent() {
        val effective = PrivilegeChannel.effective(ShizukuStatus.NotRunning, nexusReady = true, nexusUid = 2000)
        assertTrue(PrivilegeChannel.ready(effective))
        val running = effective as ShizukuStatus.Running
        assertEquals(ChannelProvider.NEXUS, running.provider)
        assertEquals(2000, running.serverUid)
        assertTrue(running.binderAlive)
    }

    @Test
    fun nexusReadyWinsOverUnauthorizedShizuku() {
        val unauthorized = ShizukuStatus.Running(version = 13, authorized = false)
        val effective = PrivilegeChannel.effective(unauthorized, nexusReady = true, nexusUid = 2000)
        assertEquals(ChannelProvider.NEXUS, (effective as ShizukuStatus.Running).provider)
        assertTrue(PrivilegeChannel.ready(effective))
    }

    @Test
    fun nexusNotReadyKeepsShizukuFactsUntouched() {
        val effective = PrivilegeChannel.effective(shizukuAuthorized, nexusReady = false, nexusUid = 2000)
        assertSame(shizukuAuthorized, effective)
        assertEquals(ChannelProvider.SHIZUKU, (effective as ShizukuStatus.Running).provider)
    }

    @Test
    fun neitherReadyStaysNotRunning() {
        val effective = PrivilegeChannel.effective(ShizukuStatus.NotRunning, nexusReady = false, nexusUid = null)
        assertSame(ShizukuStatus.NotRunning, effective)
        assertFalse(PrivilegeChannel.ready(effective))
    }

    @Test
    fun labelsSpeakOfTheActualProvider() {
        val nexus = PrivilegeChannel.effective(ShizukuStatus.NotRunning, nexusReady = true, nexusUid = 2000)
        assertEquals("内置特权 · 已就绪", PrivilegeChannel.label(nexus))
        assertEquals("Shizuku · 已授权", PrivilegeChannel.label(shizukuAuthorized))
        assertEquals("Shizuku · 未授权", PrivilegeChannel.label(ShizukuStatus.Running(version = null, authorized = false)))
        assertEquals("特权通道 · 未就绪", PrivilegeChannel.label(ShizukuStatus.NotRunning))
    }

    @Test
    fun gateTextsAreEmptyOnceChannelIsReady() {
        assertEquals("", PrivilegeChannel.gateTitle(shizukuAuthorized))
        assertEquals("", PrivilegeChannel.gateHint(shizukuAuthorized))
        val nexus = PrivilegeChannel.effective(ShizukuStatus.NotRunning, nexusReady = true, nexusUid = 2000)
        assertEquals("", PrivilegeChannel.gateTitle(nexus))
    }

    @Test
    fun gateTextsPointToBothRoutesWhenLocked() {
        assertEquals("特权通道未就绪", PrivilegeChannel.gateTitle(ShizukuStatus.NotRunning))
        assertTrue(PrivilegeChannel.gateHint(ShizukuStatus.NotRunning).contains("内置特权"))
        assertTrue(PrivilegeChannel.gateHint(ShizukuStatus.NotRunning).contains("Shizuku"))
        val unauthorized = ShizukuStatus.Running(version = null, authorized = false)
        assertEquals("Shizuku 未授权", PrivilegeChannel.gateTitle(unauthorized))
        assertTrue(PrivilegeChannel.gateHint(unauthorized).contains("内置特权"))
    }
}
