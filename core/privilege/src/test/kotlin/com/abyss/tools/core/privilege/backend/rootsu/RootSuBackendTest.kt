package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.device.compat.CompatibilityStatus as CS
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-015（P4 批次）· ROOT_SU 后端行为矩阵（N-RTB-001 FR-009~011）——全 Mock
 * 通道（真机项如实 UNTESTED；任务书 §10.2：不经真机覆盖全部拒/败路径）。
 *
 * 五面分离的中间三面在本矩阵：可调用（status）≠ 授权获批（requestAuthorization
 * ——su 弹窗 = 用户动作）≠ 身份断言（verifyGrantedCapabilities——唯一可信源）。
 */
class RootSuBackendTest {

    // ---- Mock 通道（记录全部调用——白名单断言的证据源） ----

    private class MockChannel(
        var onExec: (String) -> Result<RootShellOutcome>,
    ) : RootExecChannel {
        val calls = mutableListOf<String>()
        override suspend fun exec(command: String, timeoutMs: Long): Result<RootShellOutcome> {
            calls += command
            return onExec(command)
        }
    }

    private fun outcome(exit: Int = 0, stdout: String = "", timedOut: Boolean = false) =
        Result.success(RootShellOutcome(exitCode = exit, stdout = stdout, stderr = "", timedOut = timedOut))

    private val suPresent = RootAvailabilityProbe.evaluate(
        RootAvailabilityProbe.RootProbeInputs("/system/bin/su", emptySet()),
    )
    private val suAbsent = RootAvailabilityProbe.evaluate(
        RootAvailabilityProbe.RootProbeInputs(null, emptySet()),
    )

    private fun backend(channel: MockChannel, availability: () -> RootAvailabilityProbe.RootAvailability) =
        RootSuBackend(channel = channel, availability = availability)

    // ---- 元数据与可用性（存在性 ≠ 可用 ≠ 授权） ----

    @Test
    fun metadataIsTrackAWithTheoreticalStatus() {
        val m = RootSuBackend.METADATA
        assertEquals(RootSuBackend.BACKEND_ID, m.id)
        assertEquals(BackendTrack.EXISTING_ROOT, m.track)
        assertEquals(CS.THEORETICAL, m.verificationStatus)
        assertEquals("自主研发（净室；零第三方代码 / 载荷 / 密钥）", m.licenseState)
    }

    @Test
    fun statusMirrorsProbeUsabilityOnly() {
        val b = backend(MockChannel { Result.failure(IllegalStateException()) }) { suPresent }
        assertEquals(BackendStatus.AVAILABLE, b.status())
        val absent = backend(MockChannel { Result.failure(IllegalStateException()) }) { suAbsent }
        assertEquals(BackendStatus.UNAVAILABLE, absent.status())
    }

    // ---- 授权面（su 弹窗 = 用户动作；拒绝 / 超时 / 坏输出全是失败） ----

    @Test
    fun authorizationAcceptedWhenSuYieldsRoot() = runTest {
        val ch = MockChannel { cmd -> if (cmd == "id") outcome(stdout = "uid=0(root) gid=0(root)") else outcome() }
        val r = backend(ch) { suPresent }.requestAuthorization()
        assertTrue(r.isSuccess)
        assertNotNull(r.getOrNull())
        assertEquals(listOf("id"), ch.calls) // 授权探测只用固定 id 命令（白名单）
    }

    @Test
    fun authorizationDeniedIsFailureWithManagerGuidance() = runTest {
        val ch = MockChannel { outcome(exit = 1) }
        val r = backend(ch) { suPresent }.requestAuthorization()
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()?.message.orEmpty().contains("管理器"))
    }

    @Test
    fun authorizationTimeoutIsFailureWithTimeoutWording() = runTest {
        val ch = MockChannel { outcome(timedOut = true) }
        val r = backend(ch) { suPresent }.requestAuthorization()
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()?.message.orEmpty().contains("超时"))
    }

    @Test
    fun authorizationWithUnparseableOutputIsFailure() = runTest {
        // 退出码零但 uid 不可解析——授权事实不成立（fail-closed 不猜）
        val ch = MockChannel { outcome(exit = 0, stdout = "garbage no uid") }
        val r = backend(ch) { suPresent }.requestAuthorization()
        assertTrue(r.isFailure)
    }

    @Test
    fun channelExceptionSurfacesAsFailure() = runTest {
        val ch = MockChannel { Result.failure(IllegalStateException("su: not found")) }
        val r = backend(ch) { suPresent }.requestAuthorization()
        assertTrue(r.isFailure)
        assertEquals("su: not found", r.exceptionOrNull()?.message)
    }

    // ---- 身份断言（唯一可信源——等级只由读回支撑） ----

    private fun fullRootReadback(uid: String, domain: String?, capLine: String?): (String) -> Result<RootShellOutcome> =
        { cmd ->
            when {
                cmd != "id" && !cmd.startsWith("id -Z") && !cmd.startsWith("grep") -> outcome(exit = 127)
                cmd == "id" -> outcome(stdout = uid)
                cmd == "id -Z" -> domain?.let { outcome(stdout = it) } ?: outcome(exit = 1)
                else -> capLine?.let { outcome(stdout = it) } ?: outcome(exit = 1)
            }
        }

    @Test
    fun fullReadbackYieldsRestrictedRootNeverFull() = runTest {
        // 红线 4：后端未声明能力位核对清单 → 止步 RESTRICTED，绝不判 FULL
        val ch = MockChannel(
            fullRootReadback(
                uid = "uid=0(root) gid=0(root)",
                domain = "u:r:magisk:s0",
                capLine = "CapEff:\tffffffffffffffff",
            ),
        )
        val r = backend(ch) { suPresent }.verifyGrantedCapabilities()
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, r.getOrNull())
    }

    @Test
    fun missingSelinuxReadbackStopsAtRootUid() = runTest {
        // 红线 1：未断言维度不得假定通过——域读回失败止步 ROOT_UID
        val ch = MockChannel(
            fullRootReadback("uid=0(root) gid=0(root)", domain = null, capLine = "CapEff:\tffffffffffffffff"),
        )
        val r = backend(ch) { suPresent }.verifyGrantedCapabilities()
        assertEquals(PrivilegeElevation.ROOT_UID, r.getOrNull())
    }

    @Test
    fun unknownDomainIsNotAssumedRestricted() = runTest {
        val ch = MockChannel(
            fullRootReadback("uid=0(root) gid=0(root)", domain = "u:r:su:s0", capLine = "CapEff:\tffffffffffffffff"),
        )
        val r = backend(ch) { suPresent }.verifyGrantedCapabilities()
        assertEquals(PrivilegeElevation.ROOT_UID, r.getOrNull())
    }

    @Test
    fun missingCapReadbackStopsAtRestricted() = runTest {
        val ch = MockChannel(
            fullRootReadback("uid=0(root) gid=0(root)", domain = "u:r:apatch:s0", capLine = null),
        )
        val r = backend(ch) { suPresent }.verifyGrantedCapabilities()
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, r.getOrNull())
    }

    @Test
    fun shellUidNeverRoots() = runTest {
        // 红线 2 对称面：uid=2000 只能是 ADB_SHELL——授权通过也绝不判 root
        val ch = MockChannel(
            fullRootReadback("uid=2000(shell) gid=2000(shell)", domain = "u:r:magisk:s0", capLine = "CapEff:\tffffffffffffffff"),
        )
        val r = backend(ch) { suPresent }.verifyGrantedCapabilities()
        assertEquals(PrivilegeElevation.ADB_SHELL, r.getOrNull())
    }

    @Test
    fun unparseableUidReadbackFailsAssertion() = runTest {
        val ch = MockChannel(fullRootReadback("some garbage", domain = "u:r:magisk:s0", capLine = null))
        val r = backend(ch) { suPresent }.verifyGrantedCapabilities()
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()?.message.orEmpty().contains("身份断言失败"))
    }

    @Test
    fun verifyUsesOnlyWhitelistedCommands() = runTest {
        val ch = MockChannel(
            fullRootReadback("uid=0(root) gid=0(root)", "u:r:magisk:s0", "CapEff:\t0000000000000000"),
        )
        backend(ch) { suPresent }.verifyGrantedCapabilities().getOrThrow()
        assertEquals(
            listOf(RootSuBackend.ID_PROBE, RootSuBackend.SELINUX_PROBE, RootSuBackend.CAP_PROBE),
            ch.calls,
        )
    }

    @Test
    fun revokedMidFlowBreaksAssertion() = runTest {
        // 授权后才被管理器撤销：断言面 id 读回失败 → 如实身份断言失败
        var revoked = false
        val ch = MockChannel { cmd ->
            if (!revoked && cmd == "id") {
                revoked = true
                outcome(stdout = "uid=0(root) gid=0(root)")
            } else {
                outcome(exit = 1)
            }
        }
        val b = backend(ch) { suPresent }
        assertTrue(b.requestAuthorization().isSuccess)
        val verify = b.verifyGrantedCapabilities()
        assertTrue(verify.isFailure)
    }

    // ---- 结构性兼容预判（消费组合层 verdict） ----

    private val now = 1_767_052_800_000L

    private fun device() = DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = now, fieldNotes = emptyMap(),
    )

    private fun composedVerdicts(status: CS): List<CompatVerdict> {
        val records = listOf(
            CompatProfile(
                profileId = "p-1", manufacturer = "Google", model = null, fingerprintPattern = null,
                apiLevelMin = null, apiLevelMax = null, kernelBuild = null, patchedAfter = null,
                adapterId = RootSuBackend.BACKEND_ID, adapterVersion = "1.0.0", status = status,
                verificationDate = null, notes = null,
            ),
        )
        return CompatComposer.compose(
            device(), records, DataSource.None,
            AdapterRegistryQuery { it == RootSuBackend.BACKEND_ID },
            com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false },
        ) { now }
    }

    @Test
    fun checkCompatibilityRejectsOnlyDeclarativeExclusion() {
        val b = backend(MockChannel { outcome() }) { suPresent }
        assertFalse(b.checkCompatibility(device(), composedVerdicts(CS.UNSUPPORTED).first()))
        assertTrue(b.checkCompatibility(device(), composedVerdicts(CS.THEORETICAL).first()))
    }

    // ---- 撤销 / 关闭（FR-012 双撤销分账） ----

    @Test
    fun revokeAndCloseAreInternalSessionSideOnly() = runTest {
        val b = backend(MockChannel { outcome() }) { suPresent }
        // (a) 内部会话撤销成功——语义上不触碰管理器侧授权（人话由 UI 层明示）
        assertTrue(b.revokeAuthorization().isSuccess)
        assertTrue(b.closeSession().isSuccess)
        assertNull(RootOperation.entries.firstOrNull { it.operationId.isBlank() })
    }
}
