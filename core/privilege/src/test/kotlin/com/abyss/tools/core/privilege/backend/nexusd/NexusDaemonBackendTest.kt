package com.abyss.tools.core.privilege.backend.nexusd

import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · NexusDaemonBackend 六态视图（FR-023 / D2-5：登记存在 ≠ 通道存在 ≠
 * 初始化 ≠ 已连接 ≠ 已授权 ≠ 操作已确认）。P11-B 零激活零扩权——全部如实。
 */
class NexusDaemonBackendTest {

    private class FakeAccess(
        var startableChannelPresent: Boolean = true,
        var binderAlive: Boolean = false,
        var activatedReady: Boolean = false,
        var selfReportedUid: Int? = null,
        var phaseName: String = "Idle",
    ) : NexusDaemonBackend.NexusDaemonChannelAccess {
        override fun snapshot() = NexusDaemonBackend.NexusDaemonSnapshot(
            startableChannelPresent = startableChannelPresent,
            binderAlive = binderAlive,
            activatedReady = activatedReady,
            selfReportedUid = selfReportedUid,
            phaseName = phaseName,
        )
    }

    private fun backend(access: FakeAccess = FakeAccess()) = NexusDaemonBackend(access) { 0L }

    // ---- D2-5：登记存在 / 未激活 两态分立（不用单布尔 shellAvailable）----

    @Test fun registeredButNotActivatedIsUnavailableNotAbsent() {
        // 后端已登记（注册表成员）+ 通道可存在 + 未激活 → UNAVAILABLE（「未激活」侧，
        // 不是「不存在」——这就是六态拆解的意义）
        val access = FakeAccess(startableChannelPresent = true, binderAlive = false, activatedReady = false)
        val b = backend(access)
        assertEquals(BackendStatus.UNAVAILABLE, b.status())
        // 登记态由注册表承载（BackendViewsRegistryTest 另证）；视图事实逐态分立：
        assertTrue(b.daemonSnapshot().startableChannelPresent) // 通道存在
        assertTrue(!b.daemonSnapshot().activatedReady)         // 未激活
    }

    @Test fun activatedReadyMapsToAvailable() {
        val access = FakeAccess(binderAlive = true, activatedReady = true, selfReportedUid = 2000, phaseName = "Ready")
        assertEquals(BackendStatus.AVAILABLE, backend(access).status())
    }

    // ---- 六态逐组合：连接与激活分立（连接 ≠ 激活）----

    @Test fun connectedButNotActivatedIsStillUnavailable() {
        // binder 在但相位未 Ready ∧ 自报能力空 → 未激活（连接 ≠ 授权/激活）
        val access = FakeAccess(startableChannelPresent = true, binderAlive = true, activatedReady = false)
        val b = backend(access)
        assertEquals(BackendStatus.UNAVAILABLE, b.status())
        assertTrue(b.daemonSnapshot().binderAlive) // 连接事实分立展示
    }

    @Test fun noStartChannelAndNoConnectionAreSeparateFacts() {
        val access = FakeAccess(startableChannelPresent = false, binderAlive = false)
        val s = backend(access).daemonSnapshot()
        assertEquals(false, s.startableChannelPresent) // 通道不存在
        assertEquals(false, s.binderAlive)             // 未连接
    }

    // ---- 授权：P11-B 不激活 daemon（授权书第九步红线——fail-closed）----

    @Test fun requestAuthorizationNeverActivatesInP11B() = runBlocking {
        val result = backend().requestAuthorization()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is BackendNotExecutable)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("P11-B 仅登记视图"))
    }

    @Test fun requestAuthorizationOnActivatedReturnsFactHandle() = runBlocking {
        val access = FakeAccess(activatedReady = true)
        assertTrue(backend(access).requestAuthorization().isSuccess)
    }

    // ---- 断言：自报 uid 映射 + 未激活如实无身份 + 缺报不可判定 ----

    @Test fun assertionMapsSelfReportedShellUid() = runBlocking {
        val access = FakeAccess(activatedReady = true, selfReportedUid = 2000)
        assertEquals(PrivilegeElevation.ADB_SHELL, backend(access).verifyGrantedCapabilities().getOrNull())
    }

    @Test fun assertionMapsSelfReportedRootUid() = runBlocking {
        val access = FakeAccess(activatedReady = true, selfReportedUid = 0)
        assertEquals(PrivilegeElevation.ROOT_UID, backend(access).verifyGrantedCapabilities().getOrNull())
    }

    @Test fun assertionFailsWhenNotActivated() = runBlocking {
        val result = backend().verifyGrantedCapabilities()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is BackendNotExecutable)
    }

    @Test fun assertionFailsWhenSelfReportMissing() = runBlocking {
        // 已激活但自报 uid 缺失 → 不可判定（不猜身份）
        val access = FakeAccess(activatedReady = true, selfReportedUid = null)
        val result = backend(access).verifyGrantedCapabilities()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("自报 uid 缺失"))
    }

    @Test fun assertionFailsOnUnexpectedSelfReport() = runBlocking {
        val access = FakeAccess(activatedReady = true, selfReportedUid = 10123)
        assertEquals(PrivilegeElevation.NORMAL_APP, backend(access).verifyGrantedCapabilities().getOrNull())
    }

    // ---- 元数据 ----

    @Test fun metadataIsTheoreticalRegistrationView() {
        val m = backend().metadata()
        assertEquals("nexus-daemon", m.id)
        assertEquals(com.abyss.tools.core.device.compat.CompatibilityStatus.THEORETICAL, m.verificationStatus)
        assertTrue(m.displayName.contains("登记视图"))
    }
}
