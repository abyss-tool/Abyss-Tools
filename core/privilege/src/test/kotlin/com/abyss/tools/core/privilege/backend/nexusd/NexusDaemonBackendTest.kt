package com.abyss.tools.core.privilege.backend.nexusd

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 归墟 daemon 后端（ADR-025 授权闭环）：六态分立 + 激活 → id 读回断言 → AUTHORIZED。
 * 激活 / 断言 / 撤销全部经注入的通道替身，后端本身零 Android 依赖。
 */
class NexusDaemonBackendTest {

    private class FakeAccess(
        var startableChannelPresent: Boolean = true,
        var binderAlive: Boolean = false,
        var activatedReady: Boolean = false,
        var selfReportedUid: Int? = null,
        var phaseName: String = "Idle",
        var routes: List<ActivationRoute> = emptyList(),
        var activateResult: Result<Unit> = Result.success(Unit),
        var activateOnReady: Boolean = true,
    ) : NexusDaemonBackend.NexusDaemonChannelAccess {
        var assertion: Result<ChannelOutcome> = Result.success(shellId(2000))
        var revokes = 0
        var activateCalls = 0
        val assertionCommands = mutableListOf<String>()

        override fun snapshot() = NexusDaemonBackend.NexusDaemonSnapshot(
            startableChannelPresent = startableChannelPresent,
            binderAlive = binderAlive,
            activatedReady = activatedReady,
            selfReportedUid = selfReportedUid,
            phaseName = phaseName,
        )

        override fun activationRoutes(): List<ActivationRoute> = routes

        override suspend fun activate(route: ActivationRoute): Result<Unit> {
            activateCalls++
            if (activateResult.isSuccess && activateOnReady) {
                activatedReady = true
                binderAlive = true
                selfReportedUid = 2000
                phaseName = "Ready"
            }
            return activateResult
        }

        override suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> {
            assertionCommands += command
            return assertion
        }

        override suspend fun revoke(): Result<Unit> {
            revokes++
            activatedReady = false
            binderAlive = false
            selfReportedUid = null
            phaseName = "Idle"
            return Result.success(Unit)
        }
    }

    private fun backend(access: FakeAccess = FakeAccess()) = NexusDaemonBackend(access) { 0L }

    private val rootRoute = ActivationRoute(ActivationRouteKind.ROOT_SU)

    // ---- D2-5：登记存在 / 未激活 两态分立（不用单布尔 shellAvailable）----

    @Test fun registeredButNotActivatedIsUnavailableNotAbsent() {
        val access = FakeAccess(startableChannelPresent = true, binderAlive = false, activatedReady = false)
        val b = backend(access)
        assertEquals(BackendStatus.UNAVAILABLE, b.status())
        assertTrue(b.daemonSnapshot().startableChannelPresent) // 通道存在
        assertTrue(!b.daemonSnapshot().activatedReady)         // 未激活
        assertEquals(PrivilegeEnginePhase.INSPECTING, b.phase)
    }

    @Test fun activatedReadyMapsToAvailable() {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 2000, phaseName = "Ready")
        assertEquals(BackendStatus.AVAILABLE, backend(access).status())
    }

    @Test fun connectedButNotActivatedIsStillUnavailable() {
        val access = FakeAccess(startableChannelPresent = true, binderAlive = true, activatedReady = false)
        assertEquals(BackendStatus.UNAVAILABLE, backend(access).status())
        assertTrue(backend(access).daemonSnapshot().binderAlive)
    }

    // ---- 授权闭环：激活 → 断言 → AUTHORIZED ----

    @Test fun authorizationActivatesAssertsAndAuthorizes() = runBlocking {
        val access = FakeAccess(routes = listOf(rootRoute))
        val b = backend(access)
        val handle = b.requestAuthorization(rootRoute).getOrThrow()
        assertEquals(0L, handle.grantedAtEpochMs)
        assertEquals(1, access.activateCalls)
        assertEquals(listOf("id"), access.assertionCommands)
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, b.phase)
        assertEquals(PrivilegeElevation.ADB_SHELL, b.asserted)
        assertTrue(b.lastReason!!.contains("读回断言通过"))
    }

    @Test fun authorizationWithoutRouteUsesFirstAvailableRoute() = runBlocking {
        val access = FakeAccess(routes = listOf(ActivationRoute(ActivationRouteKind.COMPUTER_ADB)))
        backend(access).requestAuthorization(null).getOrThrow()
        assertEquals(1, access.activateCalls)
    }

    @Test fun authorizationWithoutAnyRouteFailsHonestly() = runBlocking {
        val b = backend(FakeAccess(routes = emptyList()))
        val result = b.requestAuthorization(null)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("没有可用的启动通道"))
        assertEquals(PrivilegeEnginePhase.AUTHORIZATION_FAILED, b.phase)
    }

    @Test fun userDeclineLandsInPermissionDenied() = runBlocking {
        val access = FakeAccess(routes = listOf(rootRoute), activateResult = Result.failure(ActivationDeclined("用户取消")))
        access.activateOnReady = false
        val b = backend(access)
        val result = b.requestAuthorization(rootRoute)
        assertTrue(result.isFailure)
        assertEquals(PrivilegeEnginePhase.PERMISSION_DENIED, b.phase)
        assertTrue(b.lastReason!!.contains("用户取消"))
    }

    @Test fun activationFailureLandsInAuthorizationFailed() = runBlocking {
        val access = FakeAccess(routes = listOf(rootRoute), activateResult = Result.failure(IllegalStateException("su 被拒绝")))
        access.activateOnReady = false
        val b = backend(access)
        val result = b.requestAuthorization(rootRoute)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("su 被拒绝"))
        assertEquals(PrivilegeEnginePhase.AUTHORIZATION_FAILED, b.phase)
    }

    @Test fun activationReportedSuccessButDaemonNotReadyIsFailure() = runBlocking {
        val access = FakeAccess(routes = listOf(rootRoute), activateOnReady = false)
        val b = backend(access)
        assertTrue(b.requestAuthorization(rootRoute).isFailure)
        assertEquals(PrivilegeEnginePhase.AUTHORIZATION_FAILED, b.phase)
        assertTrue(b.lastReason!!.contains("未就绪"))
    }

    @Test fun alreadyActivatedSkipsActivationAndReasserts() = runBlocking {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 2000)
        val b = backend(access)
        b.requestAuthorization(null).getOrThrow()
        assertEquals(0, access.activateCalls)
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, b.phase)
        // 再次发起：重新全量评估（不复活旧结论），相位仍以读回为准（自报与读回一并改为 root）
        access.assertion = Result.success(shellId(0))
        access.selfReportedUid = 0
        b.requestAuthorization(null).getOrThrow()
        assertEquals(PrivilegeElevation.ROOT_UID, b.asserted)
    }

    // ---- 断言：读回为准，自报不符即失败 ----

    @Test fun assertionFailsWhenNotActivated() = runBlocking {
        val b = backend()
        val result = b.verifyGrantedCapabilities()
        assertTrue(result.isFailure)
        assertEquals(PrivilegeEnginePhase.AUTHORIZATION_FAILED, b.phase)
    }

    @Test fun assertionFailsWhenSelfReportDisagreesWithReadback() = runBlocking {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 0)
        val b = backend(access)
        val result = b.verifyGrantedCapabilities()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("不符"))
        assertEquals(PrivilegeEnginePhase.VERIFICATION_FAILED, b.phase)
        assertNull(b.asserted)
    }

    @Test fun assertionFailsOnTimeoutOrBadExit() = runBlocking {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 2000)
        access.assertion = Result.success(ChannelOutcome(-1, "", "", timedOut = true, truncated = false))
        val b = backend(access)
        assertTrue(b.verifyGrantedCapabilities().isFailure)
        assertEquals(PrivilegeEnginePhase.VERIFICATION_FAILED, b.phase)
    }

    @Test fun assertionFailsWhenChannelThrows() = runBlocking {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 2000)
        access.assertion = Result.failure(IllegalStateException("grant 被拒绝"))
        val b = backend(access)
        assertTrue(b.verifyGrantedCapabilities().isFailure)
        assertEquals(PrivilegeEnginePhase.VERIFICATION_FAILED, b.phase)
    }

    @Test fun rootReadbackIsJudgedAsRootUid() = runBlocking {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 0)
        access.assertion = Result.success(shellId(0))
        assertEquals(PrivilegeElevation.ROOT_UID, backend(access).verifyGrantedCapabilities().getOrThrow())
    }

    // ---- 撤销：停用 + 断言缓存清零 ----

    @Test fun revokeStopsDaemonAndClearsAssertion() = runBlocking {
        val access = FakeAccess(routes = listOf(rootRoute))
        val b = backend(access)
        b.requestAuthorization(rootRoute).getOrThrow()
        assertTrue(b.asserted != null)
        b.revokeAuthorization().getOrThrow()
        assertEquals(1, access.revokes)
        assertEquals(PrivilegeEnginePhase.SESSION_REVOKED, b.phase)
        assertNull(b.asserted)
        assertEquals(BackendStatus.UNAVAILABLE, b.status())
        // 撤销后可重新发起（显式重开，不缓存旧结论）
        access.activateOnReady = true
        b.requestAuthorization(rootRoute).getOrThrow()
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, b.phase)
    }

    @Test fun assertionCacheInvalidatesWhenDaemonDropsReady() = runBlocking {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 2000)
        val b = backend(access)
        b.verifyGrantedCapabilities().getOrThrow()
        assertTrue(b.asserted != null)
        access.activatedReady = false
        access.binderAlive = false
        assertNull(b.asserted)
        assertFalse(b.phase == PrivilegeEnginePhase.AUTHORIZED && b.asserted != null)
    }

    // ---- 元数据 ----

    @Test fun metadataDescribesRealAuthorizationLoop() {
        val m = backend().metadata()
        assertEquals("nexus-daemon", m.id)
        assertEquals(com.abyss.tools.core.device.compat.CompatibilityStatus.THEORETICAL, m.verificationStatus)
        assertTrue(m.displayName.contains("内置特权"))
        assertTrue(m.authMethods.any { it.contains("无线调试") })
    }

}

private fun shellId(uid: Int) = ChannelOutcome(0, "uid=$uid(shell) gid=$uid(shell) groups=$uid(shell)", "", timedOut = false, truncated = false)
