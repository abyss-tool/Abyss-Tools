package com.abyss.tools.core.privilege.backend.adbwireless

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ADR-025：无线调试通道由占位转为真实实现——配对 / 连接 / id 读回断言。 */
class AdbWirelessBackendTest {

    private fun backend(channel: FakeWirelessChannel = FakeWirelessChannel()) = AdbWirelessBackend(channel) { 42L }

    @Test fun unpairedChannelIsUnavailableAndAsksForPairing() = runBlocking {
        val result = backend().requestAuthorization()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("未配对"))
    }

    @Test fun pairedButUnconnectedAsksForEndpoint() = runBlocking {
        val channel = FakeWirelessChannel(keyPresent = true)
        assertEquals(BackendStatus.UNAVAILABLE, backend(channel).status())
        assertTrue(backend(channel).requestAuthorization().exceptionOrNull()!!.message!!.contains("连接地址"))
    }

    @Test fun authorizePairsConnectsAndAssertsShellIdentity() = runBlocking {
        val channel = FakeWirelessChannel()
        val backend = backend(channel)
        val handle = backend.authorize(host = "192.168.1.8", connectPort = 37123, pairingPort = 41235, pairingCode = "123456").getOrThrow()
        assertEquals(42L, handle.grantedAtEpochMs)
        assertEquals(listOf(Triple("192.168.1.8", 41235, "123456")), channel.pairCalls)
        assertEquals(BackendStatus.AVAILABLE, backend.status())
        assertEquals("192.168.1.8:37123", backend.channelSnapshot().endpoint)
        assertEquals(PrivilegeElevation.ADB_SHELL, backend.asserted)
    }

    @Test fun authorizeSkipsPairingWhenNoCodeGiven() = runBlocking {
        val channel = FakeWirelessChannel(keyPresent = true)
        backend(channel).authorize(host = "192.168.1.8", connectPort = 37123).getOrThrow()
        assertTrue(channel.pairCalls.isEmpty())
    }

    @Test fun authorizeStopsAtPairingFailure() = runBlocking {
        val channel = FakeWirelessChannel(pairFailure = "配对码不正确")
        val result = backend(channel).authorize("192.168.1.8", 37123, 41235, "000000")
        assertTrue(result.isFailure)
        assertEquals("配对码不正确", result.exceptionOrNull()!!.message)
        assertTrue(channel.shellCommands.isEmpty())
    }

    @Test fun nonShellReadbackIsNotOverclaimed() = runBlocking {
        val channel = FakeWirelessChannel(keyPresent = true, shellStdout = "uid=10123(u0_a123) gid=10123")
        val backend = backend(channel)
        backend.authorize("192.168.1.8", 37123).getOrThrow()
        assertEquals(PrivilegeElevation.NORMAL_APP, backend.asserted)
    }

    @Test fun disconnectClearsAssertionButKeepsPairingKey() = runBlocking {
        val channel = FakeWirelessChannel()
        val backend = backend(channel)
        backend.authorize("192.168.1.8", 37123, 41235, "123456").getOrThrow()
        backend.revokeAuthorization().getOrThrow()
        assertEquals(null, backend.asserted)
        assertFalse(backend.channelSnapshot().connected)
        assertTrue(backend.channelSnapshot().pairedKeyPresent)
        assertTrue(backend.verifyGrantedCapabilities().isFailure)
    }

    /** M7 C5-D：撤销配对是彻底撤销——密钥一并删除，重新使用必须重新配对。 */
    @Test fun revokePairingClearsKeyEndpointAndAssertion() = runBlocking {
        val channel = FakeWirelessChannel()
        val backend = backend(channel)
        backend.authorize("192.168.1.8", 37123, 41235, "123456").getOrThrow()
        backend.revokePairing().getOrThrow()
        assertEquals(null, backend.asserted)
        assertFalse(backend.channelSnapshot().connected)
        assertFalse(backend.channelSnapshot().pairedKeyPresent)
        // 密钥已删：再请求授权必须回到「未配对」人话路径，而不是复活旧授权
        val failure = backend.requestAuthorization().exceptionOrNull()!!
        assertTrue(failure.message!!.contains("未配对"))
    }
}
