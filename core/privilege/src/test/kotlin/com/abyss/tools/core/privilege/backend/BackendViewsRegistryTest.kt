package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessBackend
import com.abyss.tools.core.privilege.backend.adbwireless.FakeWirelessChannel
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · 全后端注册视图（准入规格 §1：契约测试「八方法 × 五真实后端 + 一占位」
 * 的注册面 + 四轨道分类 + 引擎在途只读查询回归）。
 *
 * SPI 兼容性证明：六类新后端全部可作 [PrivilegeBackend] 消费、注册表零改动
 * 语义（同 id 防重复 / 惰性校验 / 注销如实 miss）；现役 root-su 行为零变化。
 */
class BackendViewsRegistryTest {

    private val shellAccess = object : ShellProviderBackend.ShellChannelAccess {
        override fun snapshot() =
            ShellProviderBackend.ShellChannelSnapshot(true, true, true, 2000)
        override suspend fun execAssertion(command: String, timeoutMs: Long) =
            Result.success(ChannelOutcome(0, "uid=2000(shell)", "", false, false))
    }
    private val dhizukuChannel = object : DhizukuBackend.DhizukuPolicyChannel {
        override fun snapshot() = DhizukuBackend.DhizukuChannelSnapshot(true, true, true, true)
    }
    private val devAdminChannel = object : DeviceAdminBackend.DeviceAdminPolicyChannel {
        override fun snapshot() = DeviceAdminBackend.DeviceAdminSnapshot(true, false, false)
    }
    private val daemonAccess = object : NexusDaemonBackend.NexusDaemonChannelAccess {
        override fun snapshot() = NexusDaemonBackend.NexusDaemonSnapshot(true, false, false, null, "Idle")
    }

    private fun registryWithAll(): BackendRegistry {
        val registry = BackendRegistry()
        // 现役（root-su 用测试替身按真实元数据注册——注册面与生产同构）
        val rootSu = object : PrivilegeBackend {
            override fun metadata() = com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend.METADATA
            override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict) = true
            override fun requiredCapabilities(): Set<com.abyss.tools.core.privilege.NexusCapability> = emptySet()
            override fun status() = BackendStatus.AVAILABLE
            override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
            override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.ROOT_UID)
            override suspend fun revokeAuthorization() = Result.success(Unit)
            override suspend fun closeSession() = Result.success(Unit)
        }
        assertTrue(registry.register(rootSu))
        assertTrue(registry.register(ShellProviderBackend(shellAccess)))
        assertTrue(registry.register(DhizukuBackend(dhizukuChannel)))
        assertTrue(registry.register(DeviceAdminBackend(devAdminChannel)))
        assertTrue(registry.register(NexusDaemonBackend(daemonAccess)))
        assertTrue(registry.register(AdbWirelessBackend(FakeWirelessChannel())))
        // 研究占位 ×4（现役 RESEARCH_BACKENDS）
        com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS.forEach {
            assertTrue(registry.register(it))
        }
        return registry
    }

    // ---- 全注册 + 轨道分类（四轨道三面区分）----

    @Test fun allBackendsRegisterAndClassifyByFourTracks() {
        val registry = registryWithAll()
        assertEquals(10, registry.size) // root-su + 5 新视图（shell/dhizuku/devadmin/daemon/adb 占位）+ 研究 ×4
        assertEquals(
            listOf("root-su"),
            registry.byTrack(BackendTrack.EXISTING_ROOT).map { it.metadata().id },
        )
        assertEquals(
            setOf("shizuku-shell", "adb-wireless-local", "nexus-daemon"),
            registry.byTrack(BackendTrack.SHELL_CHANNEL).map { it.metadata().id }.toSet(),
        )
        assertEquals(
            setOf("dhizuku", "device-admin"),
            registry.byTrack(BackendTrack.POLICY_DELEGATION).map { it.metadata().id }.toSet(),
        )
        assertEquals(4, registry.byTrack(BackendTrack.TEMPORARY_ROOT_RESEARCH).size)
    }

    @Test fun duplicateRegistrationStillRejectedForNewBackends() {
        val registry = BackendRegistry()
        assertTrue(registry.register(AdbWirelessBackend(FakeWirelessChannel())))
        assertFalse(registry.register(AdbWirelessBackend(FakeWirelessChannel()))) // 同 id 二注拒绝
        assertEquals(1, registry.size)
    }

    // ---- 八方法契约（占位 + 五视图全部可作 SPI 消费，方法集合零变化）----

    @Test fun sixBackendsAllSatisfySpi() = runBlocking {
        val registry = registryWithAll()
        for (backend in registry.all()) {
            val meta = backend.metadata()
            assertTrue("id 非法：${meta.id}", meta.id.matches(Regex("^[a-z0-9-]+$")))
            // 全字段已过构造期校验；八方法可调用（可执行面按后端语义收敛）
            backend.checkCompatibility(device(), verdictStub())
            backend.requiredCapabilities()
            backend.status()
            backend.requestAuthorization()
            backend.verifyGrantedCapabilities()
            backend.revokeAuthorization()
            backend.closeSession()
        }
    }

    private fun device() = DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = com.abyss.tools.core.device.model.KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = com.abyss.tools.core.device.model.SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = 0L, fieldNotes = emptyMap(),
    )

    private fun verdictStub() = CompatVerdict(
        status = CompatibilityStatus.UNKNOWN,
        matchedProfileId = null,
        evidence = emptyList(),
        dataSource = com.abyss.tools.core.device.compat.DataSource.None,
        adjudicatedAtEpochMs = 0L,
    )

    // ---- adb 无线调试（ADR-025：真实实现，未连接时 fail-closed）----

    @Test fun adbWirelessIsFailClosedWhenUnconnected() = runBlocking {
        val adb = AdbWirelessBackend(FakeWirelessChannel(keyPresent = true))
        assertEquals(BackendStatus.UNAVAILABLE, adb.status())
        assertTrue(adb.requestAuthorization().isFailure)
        assertTrue(adb.verifyGrantedCapabilities().isFailure)
        assertTrue(adb.revokeAuthorization().isSuccess)
        assertTrue(adb.closeSession().isSuccess)
        assertTrue(adb.checkCompatibility(device(), verdictStub()))
        assertTrue(adb.requiredCapabilities().isEmpty())
        assertTrue(adb.metadata().id == "adb-wireless-local")
    }

    // ---- 引擎在途只读查询（P11-B 增量回归：默认 false，零行为变化）----

    @Test fun engineInFlightQueryDefaultsFalse() {
        val engine = PrivilegeExecutionEngine(
            registry = BackendRegistry(),
            sessionStore = object : com.abyss.tools.core.privilege.backend.rootsu.ExecutionSessionStore {
                override fun append(session: com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession) = Result.success(Unit)
                override fun recent(limit: Int): List<com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession> = emptyList()
                override fun recoverIncomplete(): List<com.abyss.tools.core.privilege.backend.rootsu.ExecutionSession> = emptyList()
            },
        )
        assertFalse(engine.isInFlight("root-su"))
        assertEquals(PrivilegeEnginePhase.INSPECTING, engine.currentState("root-su"))
    }

    // ---- 现役 RootOperation 零漂移（identity-probe 仍经现役引擎路径）----

    @Test fun rootOperationIdentityProbeUnchanged() {
        assertEquals("identity-probe", RootOperation.IDENTITY_PROBE.operationId)
        assertEquals(3, RootOperation.IDENTITY_PROBE.commands.size) // 三段只读读回
        assertEquals(listOf("id", "id -Z", "grep CapEff /proc/self/status"), RootOperation.IDENTITY_PROBE.commands.map { it.command })
    }
}
