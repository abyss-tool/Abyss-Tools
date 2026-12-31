package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessBackend
import com.abyss.tools.core.privilege.backend.adbwireless.FakeWirelessChannel
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · 五层状态总览（FR-024 / 死锁② D2-1：五层逐行真值，无单布尔宣称；
 * 不可用原因 = 首个失败层人话——「一个 false 覆盖全部」的替代）。
 */
class LayeredStatusTest {

    private val shellAccess = object : ShellProviderBackend.ShellChannelAccess {
        override fun snapshot() = ShellProviderBackend.ShellChannelSnapshot(false, false, false, null)
        override suspend fun execAssertion(command: String, timeoutMs: Long) =
            Result.failure<com.abyss.tools.core.privilege.backend.ops.ChannelOutcome>(IllegalStateException("无通道"))
    }

    // ---- 逐层失败原因：S1 → S2 → S3 → S4 首失败优先 ----

    @Test fun unavailableReasonNamesFirstFailingLayer() {
        val backend = ShellProviderBackend(shellAccess)
        val overview = BackendOverviewAssembler.assemble(
            backend = backend,
            facts = BackendOverviewFactory.shellFacts(shellAccess.snapshot()),
            s4Asserted = LayerFact.no("未断言"),
            s5 = emptyList(),
        )
        assertEquals(BackendStatus.UNAVAILABLE, overview.status)
        // S1 缺（管理器未装）→ 原因落在 S1，不再一个 false 覆盖全部
        val reason = overview.unavailableReason!!
        assertTrue(reason.startsWith("S1 通道不存在"))
        assertTrue(reason.contains("未检测到已装管理器"))
    }

    @Test fun s2FailureBeatsS3() {
        val backend = ShellProviderBackend(shellAccess)
        val overview = BackendOverviewAssembler.assemble(
            backend = backend,
            facts = ChannelLayerFacts(
                s1Presence = LayerFact.yes("已装"),
                s2Readiness = LayerFact.no("binder 不在线"),
                s3Authorization = LayerFact.no("未授权"),
            ),
            s4Asserted = LayerFact.no("未断言"),
            s5 = emptyList(),
        )
        assertTrue(overview.unavailableReason!!.startsWith("S2 通道未就绪"))
    }

    @Test fun s3FailureBeatsS4() {
        val backend = ShellProviderBackend(shellAccess)
        val overview = BackendOverviewAssembler.assemble(
            backend = backend,
            facts = ChannelLayerFacts(
                s1Presence = LayerFact.yes("已装"),
                s2Readiness = LayerFact.yes("binder 在线"),
                s3Authorization = LayerFact.no("未授权本应用"),
            ),
            s4Asserted = LayerFact.no("未断言"),
            s5 = emptyList(),
        )
        assertTrue(overview.unavailableReason!!.startsWith("S3 未授权"))
    }

    // ---- 探测在途形态：四层全不可判 → 原因如实「尚不可判」（不预判失败）----

    @Test fun probingInFlightIsIndeterminateNotAbsent() {
        val access = object : ShellProviderBackend.ShellChannelAccess {
            override fun snapshot() = ShellProviderBackend.ShellChannelSnapshot(true, false, false, null)
            override suspend fun execAssertion(command: String, timeoutMs: Long) =
                Result.failure<com.abyss.tools.core.privilege.backend.ops.ChannelOutcome>(IllegalStateException("探测中"))
        }
        val overview = BackendOverviewAssembler.assemble(
            backend = ShellProviderBackend(access),
            facts = ChannelLayerFacts(
                s1Presence = LayerFact.unknown("探测中"),
                s2Readiness = LayerFact.unknown("探测中"),
                s3Authorization = LayerFact.unknown("探测中"),
            ),
            s4Asserted = LayerFact.unknown("探测中"),
            s5 = emptyList(),
        )
        assertEquals(BackendStatus.UNAVAILABLE, overview.status)
        assertTrue(overview.unavailableReason!!.contains("探测在途"))
        assertTrue(overview.unavailableReason!!.contains("尚不可判"))
    }

    @Test fun s1UnknownDoesNotPretendMissing() {
        // S1 不可判 ≠ 不存在：unknown 层不得落「通道不存在」话术（诚实纪律）
        val overview = BackendOverviewAssembler.assemble(
            backend = ShellProviderBackend(shellAccess),
            facts = ChannelLayerFacts(
                s1Presence = LayerFact.unknown("探测中"),
                s2Readiness = LayerFact.no("binder 不在线"),
                s3Authorization = LayerFact.no("未授权"),
            ),
            s4Asserted = LayerFact.no("未断言"),
            s5 = emptyList(),
        )
        assertTrue(overview.unavailableReason!!.startsWith("S2 通道未就绪"))
    }

    // ---- 登记与初始化分立（daemon 六态）----

    @Test fun daemonOverviewSeparatesRegistrationFromActivation() {
        val access = object : NexusDaemonBackend.NexusDaemonChannelAccess {
            override fun snapshot() = NexusDaemonBackend.NexusDaemonSnapshot(true, false, false, null, "Idle")
        }
        val backend = NexusDaemonBackend(access)
        val overview = BackendOverviewAssembler.assemble(
            backend = backend,
            facts = BackendOverviewFactory.daemonFacts(access.snapshot()),
            s4Asserted = BackendOverviewFactory.daemonS4(null),
            s5 = emptyList(),
            honestyNote = BackendOverviewFactory.DAEMON_HONESTY_NOTE,
        )
        assertTrue(overview.registered)  // 后端已登记
        assertTrue(overview.initialized) // 后端已初始化（装配事实）
        assertEquals(false, overview.s3.value) // daemon 未激活（≠ 未登记）
        assertTrue(overview.s3.note.contains("未激活"))
        assertTrue(overview.honestyNote!!.contains("授权闭环已接线"))
    }

    // ---- 占位 / 研究态如实（三层 unknown + REGISTERED）----

    @Test fun wirelessOverviewIsHonestWhenUnconnected() {
        val overview = BackendOverviewAssembler.assemble(
            backend = AdbWirelessBackend(FakeWirelessChannel()),
            facts = BackendOverviewFactory.wirelessFacts(FakeWirelessChannel().snapshot()),
            s4Asserted = BackendOverviewFactory.wirelessS4(null),
            s5 = BackendOverviewFactory.placeholderS5Rows(OperationCatalog.createDefault()),
            honestyNote = BackendOverviewFactory.ADB_HONESTY_NOTE,
        )
        assertEquals(BackendStatus.UNAVAILABLE, overview.status)
        assertEquals(false, overview.s1.value)
        assertEquals(false, overview.s2.value)
        assertTrue(overview.honestyNote!!.contains("无线调试通道已接线"))
        // S5：目录操作恒不可用（零可执行）——P11-D 起目录含两条现役引擎操作
        assertEquals(2, overview.s5.size)
        assertTrue(overview.s5.all { it.state == BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE })
    }

    // ---- ERROR 态人话 ----

    @Test fun errorStatusHasFixedReason() {
        val broken = object : PrivilegeBackend {
            override fun metadata() = ShellProviderBackend(shellAccess).metadata()
            override fun checkCompatibility(profile: com.abyss.tools.core.device.model.DeviceProfile, verdict: com.abyss.tools.core.device.compat.CompatVerdict) = true
            override fun requiredCapabilities(): Set<com.abyss.tools.core.privilege.NexusCapability> = emptySet()
            override fun status(): BackendStatus = error("炸了")
            override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
            override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.NORMAL_APP)
            override suspend fun revokeAuthorization() = Result.success(Unit)
            override suspend fun closeSession() = Result.success(Unit)
        }
        val overview = BackendOverviewAssembler.assemble(
            backend = broken,
            facts = BackendOverviewFactory.placeholderFacts("n/a"),
            s4Asserted = LayerFact.unknown("n/a"),
            s5 = emptyList(),
        )
        assertEquals(BackendStatus.ERROR, overview.status)
        assertTrue(overview.unavailableReason!!.contains("实查异常"))
    }

    // ---- dhizuku S1 联合失败人话（逐项列出未满足事实）----

    @Test fun dhizukuS1ListsEveryMissingFact() {
        val s = DhizukuBackend.DhizukuChannelSnapshot(
            deviceOwnerInPlace = false, providerInstalled = true, initConnected = false, permissionGranted = false,
        )
        val facts = BackendOverviewFactory.dhizukuFacts(s)
        assertEquals(false, facts.s1Presence.value)
        assertTrue(facts.s1Presence.note.contains("DO 在位"))
        assertTrue(!facts.s1Presence.note.contains("提供端已装"))
    }

    // ---- device-admin 层级事实 ----

    @Test fun devAdminFactsMergeSystemTruth() {
        val active = DeviceAdminBackend.DeviceAdminSnapshot(adminActive = true, deviceOwner = false, profileOwner = false)
        val facts = BackendOverviewFactory.devAdminFacts(active)
        assertEquals(true, facts.s3Authorization.value)
        assertNull(facts.s2Readiness.value) // 无独立通道——不可判定（不猜）
        val inactive = DeviceAdminBackend.DeviceAdminSnapshot(false, false, false)
        assertEquals(false, BackendOverviewFactory.devAdminFacts(inactive).s3Authorization.value)
    }

    // ---- S5 行生成（矩阵单源消费）----

    @Test fun s5RowsComeFromMatrix() {
        val catalog = OperationCatalog.createDefault()
        val backend = AdbWirelessBackend(FakeWirelessChannel(keyPresent = true))
        val rows = BackendOverviewFactory.s5Rows(
            backend,
            catalog,
            BackendCapabilityMatrix.MatrixInput(
                assertedElevation = null,
                availableCapabilities = emptySet(),
                declaredOperations = emptySet(),
                backendInFlight = false,
                budgetExceeded = false,
                // identity-probe 为 REQUIRED（DL-023）：设备读数就绪 + 无档案 → 档案轴确定 NO_PROFILE
                deviceProfile = layeredDevice(),
                compatVerdicts = emptyList(),
                compatRecords = emptyList(),
                registry = AdapterRegistryQuery { true },
            ),
        )
        // P11-D（NOTE-4 目录化）：现役两条引擎操作均入目录，S5 行由目录驱动
        assertEquals(listOf("identity-probe", "nexus-daemon-start"), rows.map { it.operationId })
        assertEquals(
            List(2) { BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE },
            rows.map { it.state },
        )
    }

    /** 最小设备读数（档案轴输入——使 REQUIRED 操作的档案轴结论为确定态而非不可判定）。 */
    private fun layeredDevice() = com.abyss.tools.core.device.model.DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = com.abyss.tools.core.device.model.KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = com.abyss.tools.core.device.model.SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = 0L, fieldNotes = emptyMap(),
    )
}
