package com.abyss.tools.core.privilege.backend.devadmin

import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · DeviceAdminBackend 契约（FR-023 / OPEN-5 分级：普通管理员 ≠ DO ≠ PO）。
 * 覆盖：激活真值状态 / 层级三分展示 / 断言=isActive / 高风险操作零登记。
 */
class DeviceAdminBackendTest {

    private class FakeChannel(
        var adminActive: Boolean = false,
        var deviceOwner: Boolean = false,
        var profileOwner: Boolean = false,
    ) : DeviceAdminBackend.DeviceAdminPolicyChannel {
        override fun snapshot() = DeviceAdminBackend.DeviceAdminSnapshot(
            adminActive = adminActive,
            deviceOwner = deviceOwner,
            profileOwner = profileOwner,
        )
    }

    private fun backend(channel: FakeChannel = FakeChannel()) = DeviceAdminBackend(channel) { 0L }

    // ---- 状态 = isAdminActive 系统真值 ----

    @Test fun statusTracksActivationTruth() {
        val channel = FakeChannel()
        val b = backend(channel)
        assertEquals(BackendStatus.UNAVAILABLE, b.status()) // 未激活（fail-closed）

        channel.adminActive = true
        assertEquals(BackendStatus.AVAILABLE, b.status())
    }

    // ---- 授权层级三分不混同（普通管理员 ≠ DO ≠ PO）----

    @Test fun levelNoteDistinguishesThreeTiers() {
        assertEquals("未激活", FakeChannel().snapshot().levelNote)
        assertEquals("普通设备管理员（用户激活）", FakeChannel(adminActive = true).snapshot().levelNote)
        assertEquals("Device Owner（设备所有者）", FakeChannel(adminActive = true, deviceOwner = true).snapshot().levelNote)
        assertEquals("Profile Owner（工作资料所有者）", FakeChannel(adminActive = true, profileOwner = true).snapshot().levelNote)
    }

    // ---- 授权 / 断言 ----

    @Test fun requestAuthorizationInactiveFailsWithGuide() = runBlocking {
        val result = backend().requestAuthorization()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is BackendNotExecutable)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("系统设置"))
    }

    @Test fun requestAuthorizationActiveReturnsFactHandle() = runBlocking {
        assertTrue(backend(FakeChannel(adminActive = true)).requestAuthorization().isSuccess)
    }

    @Test fun assertionIsSystemTruthAndNeverElevatesIdentity() = runBlocking {
        assertEquals(PrivilegeElevation.NORMAL_APP, backend(FakeChannel(adminActive = true)).verifyGrantedCapabilities().getOrNull())
        // 用户授权（激活）≠ 设备所有者授权——断言失败面同样如实
        val inactive = backend().verifyGrantedCapabilities()
        assertTrue(inactive.isFailure)
        assertTrue(inactive.exceptionOrNull()!!.message!!.contains("isAdminActive=false"))
    }

    // ---- 元数据与边界 ----

    @Test fun metadataCarriesOpen5ExclusionBoundary() {
        val m = backend().metadata()
        assertEquals("device-admin", m.id)
        assertEquals(BackendTrack.POLICY_DELEGATION, m.track)
        // 授权书第三步：高风险 DPM 操作继续排除——systemScope 明示
        assertTrue(m.systemScope.contains("OPEN-5 维持排除"))
        // 与 Dhizuku 的区别：授权源 = 系统设置页（用户激活）≠ Dhizuku 委托页
        assertTrue(m.authMethods.single().contains("系统设置页"))
    }
}
