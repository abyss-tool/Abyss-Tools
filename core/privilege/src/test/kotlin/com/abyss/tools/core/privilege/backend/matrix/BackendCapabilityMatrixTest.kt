package com.abyss.tools.core.privilege.backend.matrix

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.AdaptationRecordQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus as CS
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.ops.ArchiveGate
import com.abyss.tools.core.privilege.backend.ops.BackendOperationSpec
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · 六轴能力矩阵穷举（FR-022 / 架构规格 §3.4 / 准入规格 §1「六轴穷举」）。
 * 覆盖：六轴组合 / 未知值 / 冲突 / 证据不足 / 档案缺失 / 兼容性无法判定 /
 * 授权状态变化 / 状态更新；「后端可用 ⇒ 操作可执行」负例；UNSUPPORTED
 * 声明式排除在豁免轨道仍生效（D1-3）。
 */
class BackendCapabilityMatrixTest {

    private val now = 1_767_052_800_000L

    // ── 夹具 ──────────────────────────────────────────────────────────────

    private fun device() = DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = now, fieldNotes = emptyMap(),
    )

    private fun profile(
        id: String = "p-1",
        adapter: String = "root-su",
        status: CS = CS.VERIFIED,
    ) = CompatProfile(
        profileId = id, manufacturer = "Google", model = null, fingerprintPattern = null,
        apiLevelMin = null, apiLevelMax = null, kernelBuild = null, patchedAfter = null,
        adapterId = adapter, adapterVersion = "1.0.0", status = status,
        verificationDate = null, notes = null,
    )

    /** 经组合层产出 verdict（强制句②——测试亦不直读裁决器）。 */
    private fun composed(
        records: List<CompatProfile>,
        dataSource: DataSource = DataSource.RemoteCurrent(3),
        registered: Set<String> = setOf("root-su"),
    ): List<CompatVerdict> =
        CompatComposer.compose(
            device(), records, dataSource,
            AdapterRegistryQuery { it in registered },
            AdaptationRecordQuery { _, _ -> false },
        ) { now }

    /** 测试后端（状态 / 通道映射经真实 metadata id 走封闭表）。 */
    private class FakeBackend(
        private val id: String,
        private val statusValue: BackendStatus,
    ) : PrivilegeBackend {
        override fun metadata(): BackendMetadata = BackendMetadata(
            id = id, version = "1.0.0", track = BackendTrack.SHELL_CHANNEL,
            displayName = "测试", authMethods = listOf("测试"), deviceScope = "测试",
            systemScope = "测试", requiredPermissions = listOf("无"), riskLevel = "低",
            verificationStatus = CS.THEORETICAL, sourceUrl = null, licenseState = "测试",
        )
        override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict) = true
        override fun requiredCapabilities(): Set<NexusCapability> = emptySet()
        override fun status(): BackendStatus = statusValue
        override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
        override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.NORMAL_APP)
        override suspend fun revokeAuthorization() = Result.success(Unit)
        override suspend fun closeSession() = Result.success(Unit)
    }

    private val rootSu = FakeBackend("root-su", BackendStatus.AVAILABLE)

    /** identity-probe（现役目录 spec——矩阵判定的真实对象）。 */
    private val op: BackendOperationSpec = OperationCatalog.identityProbeSpec()

    /** 输入构造器（全轴可过基线——逐轴拨动做穷举）。 */
    private fun input(
        asserted: PrivilegeElevation? = PrivilegeElevation.ROOT_UID,
        capabilities: Set<NexusCapability> = emptySet(),
        declared: Set<String> = setOf("identity-probe"),
        inFlight: Boolean = false,
        budgetExceeded: Boolean = false,
        deviceProfile: DeviceProfile? = device(),
        verdicts: List<CompatVerdict> = composed(listOf(profile())),
        records: List<CompatProfile> = listOf(profile()),
        registered: Set<String> = setOf("root-su"),
    ) = BackendCapabilityMatrix.MatrixInput(
        assertedElevation = asserted,
        availableCapabilities = capabilities,
        declaredOperations = declared,
        backendInFlight = inFlight,
        budgetExceeded = budgetExceeded,
        deviceProfile = deviceProfile,
        compatVerdicts = verdicts,
        compatRecords = records,
        registry = AdapterRegistryQuery { it in registered },
    )

    private fun evaluate(
        backend: PrivilegeBackend = rootSu,
        operation: BackendOperationSpec = op,
        i: BackendCapabilityMatrix.MatrixInput = input(),
    ) = BackendCapabilityMatrix.evaluate(backend, operation, i)

    // ---- 全过 → EXECUTABLE ----

    @Test fun allAxesPassedYieldsExecutable() {
        val v = evaluate()
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE, v.state)
        assertTrue(v.axes.all { it.passed })
        assertEquals("root-su", v.backendId)
        assertEquals("identity-probe", v.operationId)
        assertEquals(6, v.axes.size) // 六轴缺一即构造期拒
    }

    // ---- ① 白名单轴 ----

    @Test fun whitelistAxisBlocksUndeclaredOperation() {
        val v = evaluate(i = input(declared = emptySet()))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.WHITELIST }.reason.contains("白名单"))
    }

    // ---- ② 身份轴（断言缓存 = 唯一身份来源；未断言即不过）----

    @Test fun identityAxisBlocksUnasserted() {
        val v = evaluate(i = input(asserted = null))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.IDENTITY }.reason.contains("未断言"))
    }

    @Test fun identityAxisAllowsLowerRequirement() {
        // identity-probe minElevation = NORMAL_APP：ADB_SHELL 断言即够（就低就实）
        val v = evaluate(i = input(asserted = PrivilegeElevation.ADB_SHELL))
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.IDENTITY }.passed)
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE, v.state)
    }

    // ---- ③ grant 轴 ----

    @Test fun grantAxisReportsMissingCapabilities() {
        val required = setOf(NexusCapability.REMOTE_BINDER)
        val opWithCaps = op.copy(requiredNexusCaps = required)
        val v = evaluate(operation = opWithCaps, i = input(capabilities = emptySet()))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.GRANT }.reason.contains("缺能力"))
        // 授权状态变化：能力并入后该轴翻绿
        val v2 = evaluate(operation = opWithCaps, i = input(capabilities = required))
        assertTrue(v2.axes.first { it.axis == BackendCapabilityMatrix.Axis.GRANT }.passed)
    }

    // ---- ④ 通道轴（封闭映射表）----

    @Test fun channelAxisMatchesForRootSu() {
        val v = evaluate()
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.CHANNEL }.passed)
    }

    @Test fun channelAxisBlocksMismatchedBackend() {
        val shell = FakeBackend("shizuku-shell", BackendStatus.AVAILABLE)
        val v = evaluate(backend = shell)
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.CHANNEL }.reason.contains("通道不匹配"))
    }

    @Test fun channelAxisUnmappedBackendIsIndeterminate() {
        val unknown = FakeBackend("unknown-backend", BackendStatus.AVAILABLE)
        val v = evaluate(backend = unknown)
        // 通道映射未登记 → 不可判定（fail-closed，绝不猜）
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.INDETERMINATE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.CHANNEL }.indeterminate)
    }

    // ---- ⑤ 档案轴（archiveGate 分层 + UNSUPPORTED 全轨仍生效）----

    @Test fun archiveAxisIdentityProbeIsGatedWithoutProfile() {
        // OPEN-3 裁决（DL-023）：EXEMPT 废止——identity-probe 回归 REQUIRED，
        // 无档案设备上 Root 轨只读诊断同受 G-7 全额资格门（fail-closed 不变）
        val v = evaluate(i = input(verdicts = emptyList(), records = emptyList()))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.ARCHIVE }.reason.contains("NO_PROFILE"))
    }

    @Test fun archiveAxisHasNoExemptPath() {
        // 类型系统层面：EXEMPT 不再是合法枚举值（任何操作都无法以 EXEMPT 解除 NO_PROFILE）
        val names = ArchiveGate.entries.map { it.name }
        assertEquals(listOf("REQUIRED", "N_A"), names)
        assertFalse(names.contains("EXEMPT"))
    }

    @Test fun archiveAxisRequiredFailsWithoutProfile() {
        // D1-1 对照面：root 写操作（REQUIRED）无档案 → 拒（fail-closed 不变）
        val required = op.copy(archiveGate = ArchiveGate.REQUIRED)
        val v = evaluate(operation = required, i = input(verdicts = emptyList(), records = emptyList()))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.ARCHIVE }.reason.contains("NO_PROFILE"))
    }

    @Test fun archiveAxisRequiredPassesWithVerifiedCurrent() {
        val required = op.copy(archiveGate = ArchiveGate.REQUIRED)
        val v = evaluate(operation = required)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.ARCHIVE }.passed)
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE, v.state)
    }

    @Test fun archiveAxisRequiredRejectsNonCurrentSource() {
        val required = op.copy(archiveGate = ArchiveGate.REQUIRED)
        val v = evaluate(
            operation = required,
            i = input(verdicts = composed(listOf(profile()), dataSource = DataSource.RemoteCached(1))),
        )
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.ARCHIVE }.reason.contains("来源不具资格"))
    }

    @Test fun archiveAxisRequiredIndeterminateWhenDeviceUnprobed() {
        val required = op.copy(archiveGate = ArchiveGate.REQUIRED)
        val v = evaluate(operation = required, i = input(deviceProfile = null))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.INDETERMINATE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.ARCHIVE }.indeterminate)
    }

    @Test fun unsupportedExclusionStillAppliesOnExemptTrack() {
        // D1-3：UNSUPPORTED 声明式排除在豁免轨道仍生效（豁免 ≠ 绕过）
        val records = listOf(profile(status = CS.UNSUPPORTED))
        val v = evaluate(i = input(verdicts = composed(records), records = records))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        val axis = v.axes.first { it.axis == BackendCapabilityMatrix.Axis.ARCHIVE }
        assertFalse(axis.passed)
        assertTrue(axis.reason.contains("UNSUPPORTED"))
    }

    @Test fun conflictVerdictFailsRequiredGate() {
        // 冲突（无唯一最大元）：组合层产出 CONFLICT UNKNOWN → REQUIRED 轴拒
        val records = listOf(profile(id = "p-a"), profile(id = "p-b"))
        val v = evaluate(
            operation = op.copy(archiveGate = ArchiveGate.REQUIRED),
            i = input(
                verdicts = composed(records),
                records = records,
            ),
        )
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
    }

    // ---- ⑥ 运行时轴 ----

    @Test fun runtimeAxisBlocksUnavailableBackend() {
        val down = FakeBackend("root-su", BackendStatus.UNAVAILABLE)
        val v = evaluate(backend = down)
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.RUNTIME }.reason.contains("不可用"))
    }

    @Test fun runtimeAxisBlocksRegisteredPlaceholder() {
        val placeholder = FakeBackend("root-su", BackendStatus.REGISTERED)
        val v = evaluate(backend = placeholder)
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
    }

    @Test fun runtimeAxisBlocksInFlight() {
        val v = evaluate(i = input(inFlight = true))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.RUNTIME }.reason.contains("在途"))
    }

    @Test fun runtimeAxisBlocksExceededBudget() {
        val v = evaluate(i = input(budgetExceeded = true))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.RUNTIME }.reason.contains("预算"))
    }

    @Test fun runtimeAxisIndeterminateOnStatusException() {
        val broken = object : PrivilegeBackend {
            override fun metadata(): BackendMetadata = rootSu.metadata()
            override fun checkCompatibility(profile: DeviceProfile, verdict: CompatVerdict) = true
            override fun requiredCapabilities(): Set<NexusCapability> = emptySet()
            override fun status(): BackendStatus = error("状态实查崩溃")
            override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
            override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.NORMAL_APP)
            override suspend fun revokeAuthorization() = Result.success(Unit)
            override suspend fun closeSession() = Result.success(Unit)
        }
        val v = evaluate(backend = broken)
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.INDETERMINATE, v.state)
        assertTrue(v.axes.first { it.axis == BackendCapabilityMatrix.Axis.RUNTIME }.indeterminate)
    }

    // ---- 「后端可用 ⇒ 操作可执行」负例（禁止的匹配依据）----

    @Test fun availableBackendDoesNotImplyOperationExecutable() {
        // 后端 AVAILABLE ∧ 未声明该操作 ∧ 未断言 → 不可执行（三面分离）
        val v = evaluate(i = input(declared = emptySet(), asserted = null))
        assertEquals(BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE, v.state)
        assertFalse(v.state == BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE)
    }

    // ---- 逐轴人话清单（PREREQ_MISSING 口径）----

    @Test fun humanLinesListAllSixAxes() {
        val v = evaluate(i = input(asserted = null))
        assertEquals(6, v.humanLines.size)
        assertTrue(v.humanLines.any { it.contains("IDENTITY") })
    }

    // ---- indeterminate 不得伪装 passed（构造期红线）----

    @Test fun indeterminateAxisCannotClaimPassed() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BackendCapabilityMatrix.AxisVerdict(
                BackendCapabilityMatrix.Axis.CHANNEL,
                passed = true,
                indeterminate = true,
                reason = "非法组合",
            )
        }
    }

    @Test fun cellVerdictRequiresExactlySixAxes() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BackendCapabilityMatrix.CellVerdict(
                "identity-probe", "root-su",
                axes = listOf(
                    BackendCapabilityMatrix.AxisVerdict(
                        BackendCapabilityMatrix.Axis.WHITELIST, true, false, "一轴",
                    ),
                ),
                state = BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE,
            )
        }
    }
}
