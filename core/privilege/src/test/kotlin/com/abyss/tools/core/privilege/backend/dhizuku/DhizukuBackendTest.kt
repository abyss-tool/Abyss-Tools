package com.abyss.tools.core.privilege.backend.dhizuku

import com.abyss.tools.core.privilege.backend.BackendNotExecutable
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · DhizukuBackend 契约（FR-023：三方交叉断言 + 与 Shizuku/DeviceAdmin 区分）。
 * 覆盖：状态三方交叉矩阵 / 未实现与未授权状态分立 / 断言人话逐项 / 身份恒 NORMAL_APP。
 */
class DhizukuBackendTest {

    private class FakeChannel(
        var deviceOwnerInPlace: Boolean = true,
        var providerInstalled: Boolean = true,
        var initConnected: Boolean = true,
        var permissionGranted: Boolean = true,
    ) : DhizukuBackend.DhizukuPolicyChannel {
        override fun snapshot() = DhizukuBackend.DhizukuChannelSnapshot(
            deviceOwnerInPlace = deviceOwnerInPlace,
            providerInstalled = providerInstalled,
            initConnected = initConnected,
            permissionGranted = permissionGranted,
        )
    }

    private fun backend(channel: FakeChannel = FakeChannel()) = DhizukuBackend(channel) { 0L }

    // ---- 三方交叉状态矩阵（逐项拨动——不合并单布尔）----

    @Test fun statusRequiresAllThreeFacts() {
        val channel = FakeChannel()
        val b = backend(channel)
        assertEquals(BackendStatus.AVAILABLE, b.status()) // DO ∧ 提供端 ∧ init ∧ 委托 全过

        channel.permissionGranted = false // 未授权
        assertEquals(BackendStatus.UNAVAILABLE, b.status())

        channel.permissionGranted = true
        channel.initConnected = false // init 不可连
        assertEquals(BackendStatus.UNAVAILABLE, b.status())

        channel.initConnected = true
        channel.deviceOwnerInPlace = false // DO 不在位
        assertEquals(BackendStatus.UNAVAILABLE, b.status())

        channel.deviceOwnerInPlace = true
        channel.providerInstalled = false // 提供端未装
        assertEquals(BackendStatus.UNAVAILABLE, b.status())
    }

    // ---- 授权路径（P11-B 视图不发起授权——诚实 fail-closed）----

    @Test fun requestAuthorizationNotGrantedFailsWithNotExecutable() = runBlocking {
        val channel = FakeChannel(permissionGranted = false)
        val result = backend(channel).requestAuthorization()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is BackendNotExecutable)
    }

    @Test fun requestAuthorizationChainAbsentFailsHonestly() = runBlocking {
        val channel = FakeChannel(deviceOwnerInPlace = false, providerInstalled = false)
        val result = backend(channel).requestAuthorization()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("委托链不存在"))
    }

    @Test fun requestAuthorizationGrantedReturnsFactHandle() = runBlocking {
        assertTrue(backend().requestAuthorization().isSuccess)
    }

    // ---- 断言：三方交叉 + 人话逐项 + 身份恒 NORMAL_APP ----

    @Test fun assertionPassesWithFullCross() = runBlocking {
        assertEquals(PrivilegeElevation.NORMAL_APP, backend().verifyGrantedCapabilities().getOrNull())
    }

    @Test fun assertionFailureListsEveryBrokenFact() = runBlocking {
        val channel = FakeChannel(deviceOwnerInPlace = false, initConnected = false, permissionGranted = false)
        val result = backend(channel).verifyGrantedCapabilities()
        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()!!.message!!
        assertTrue(msg.contains("DO 在位"))
        assertTrue(msg.contains("提供端连接"))
        assertTrue(msg.contains("委托授权"))
    }

    @Test fun assertionNeverGrantsShellOrRootIdentity() = runBlocking {
        // 策略委托无进程身份提升——两轴正交（授权书第三步核对项）
        val asserted = backend().verifyGrantedCapabilities().getOrNull()
        assertEquals(PrivilegeElevation.NORMAL_APP, asserted)
        assertTrue(asserted!!.rank < PrivilegeElevation.ADB_SHELL.rank)
    }

    // ---- 元数据与轨道区分 ----

    @Test fun metadataDistinguishesFromShizukuAndDeviceAdmin() {
        val m = backend().metadata()
        assertEquals("dhizuku", m.id)
        assertEquals(BackendTrack.POLICY_DELEGATION, m.track) // ≠ SHELL_CHANNEL（Shizuku）≠ 同轨不同授权源（DeviceAdmin）
        assertTrue(m.authMethods.single().contains("Dhizuku")) // 授权源 = Dhizuku 委托页 ≠ 系统设置页
        assertTrue(m.systemScope.contains("DO 委托"))
    }
}
