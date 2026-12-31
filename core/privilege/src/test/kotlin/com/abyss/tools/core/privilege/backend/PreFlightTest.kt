package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus as CS
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.compat.MatchEvidence
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * FR-014 前置段评估（E2-a / E2-b）+ QA-015 A-010 前置段部分：资格门矩阵。
 * 输入全部经组合层真实产出（CompatComposer.compose）——不手搓 verdict，强制句②闭环验证。
 */
class PreFlightTest {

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

    /** 经组合层产出 verdict（强制句②：测试亦不直读裁决器）。 */
    private fun composed(
        records: List<CompatProfile>,
        dataSource: DataSource = DataSource.None,
        registered: Set<String> = setOf("root-su"),
    ): List<CompatVerdict> {
        val registry = AdapterRegistryQuery { it in registered }
        val history = com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false }
        return CompatComposer.compose(device(), records, dataSource, registry, history) { now }
    }

    private val registeredRootSu = AdapterRegistryQuery { it == "root-su" }

    private fun evaluate(
        verdicts: List<CompatVerdict>,
        records: List<CompatProfile>,
        adapterId: String = "root-su",
        registry: AdapterRegistryQuery = registeredRootSu,
        profile: DeviceProfile? = device(),
    ) = PreFlight.evaluate(profile, verdicts, records, adapterId, registry)

    // ---- 设备识别未就绪 ----

    @Test fun nullProfileStaysInspecting() {
        val out = evaluate(composed(listOf(profile())), listOf(profile()), profile = null)
        assertEquals(PrivilegeEnginePhase.INSPECTING, out.nextPhase)
        assertNull(out.rejection)
    }

    // ---- L1 资格门（A-010 / FR-011 / G-7 无例外）----

    @Test fun verifiedCurrentSourcePassesGate() {
        val records = listOf(profile(status = CS.VERIFIED))
        val out = evaluate(composed(records, DataSource.RemoteCurrent(3)), records)
        assertEquals(PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED, out.nextPhase)
        assertEquals("p-1", out.matchedProfileId)
        assertNull(out.rejection)
    }

    @Test fun verifiedNonCurrentSourceIsRejectedWithReason() {
        // E1：VERIFIED ∧ 非 REMOTE_CURRENT → 不进授权段（来源无资格；status 不降级语义在组合层，前置段只拒入）
        val records = listOf(profile(status = CS.VERIFIED))
        for (ds in listOf(DataSource.RemoteCached(3), DataSource.LocalBuiltin(1), DataSource.None)) {
            val out = evaluate(composed(records, ds), records)
            assertEquals(ds.toString(), PrivilegeEnginePhase.UNKNOWN_DEVICE, out.nextPhase)
            assertEquals(CompatibilityRejectionReason.SOURCE_NOT_ELIGIBLE, out.rejection)
        }
    }

    @Test fun unsupportedVerdictYieldsUnsupportedPhase() {
        // 声明式排除先判（不受注册表影响）
        val records = listOf(profile(status = CS.UNSUPPORTED))
        val out = evaluate(composed(records), records)
        assertEquals(PrivilegeEnginePhase.UNSUPPORTED, out.nextPhase)
        assertNull(out.rejection) // UNSUPPORTED 是明确结论，非资格失败
    }

    @Test fun theoreticalBaselineNeverEntersAuthorization() {
        // FR-005：THEORETICAL 只出现在研究展示层——不得获得执行许可
        val records = listOf(profile(status = CS.THEORETICAL))
        val out = evaluate(composed(records), records)
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, out.nextPhase)
        assertEquals(CompatibilityRejectionReason.BASELINE_NOT_VERIFIED, out.rejection)
    }

    @Test fun patchedBaselineNeverEntersAuthorization() {
        val records = listOf(profile(status = CS.VERIFIED)).map { it.copy(patchedAfter = "2026-10-05") }
        val out = evaluate(composed(records), records)
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, out.nextPhase)
        assertEquals(CompatibilityRejectionReason.BASELINE_NOT_VERIFIED, out.rejection)
    }

    @Test fun untestedUnregisteredAdapterGivesAdapterReason() {
        // 组合层路径②：未注册 → UNTESTED + ADAPTER_UNREGISTERED
        val records = listOf(profile(status = CS.THEORETICAL))
        val out = evaluate(
            composed(records, registered = emptySet()),
            records,
            registry = AdapterRegistryQuery { false },
        )
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, out.nextPhase)
        assertEquals(CompatibilityRejectionReason.ADAPTER_UNREGISTERED, out.rejection)
    }

    @Test fun noRecordsYieldUnknownDeviceNoProfile() {
        val out = evaluate(composed(emptyList()), emptyList())
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, out.nextPhase)
        assertEquals(CompatibilityRejectionReason.NO_PROFILE, out.rejection)
    }

    @Test fun unknownVerdictReasonsAreClassifiedNotSwallowed() {
        // UNKNOWN 各路径 → 原因类别逐一归类（不可判定 / 冲突 / 无匹配）
        // S2：读数缺失（kernelVersion null 作用域）
        val s2Records = listOf(
            profile(id = "k", adapter = "root-su").copy(kernelBuild = "6.1"),
        )
        val device = device().let { it.copy(kernelVersion = null) }
        val registry = registeredRootSu
        val s2Verdicts = CompatComposer.compose(
            device, s2Records, DataSource.None, registry,
            com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false },
        ) { now }
        assertEquals(
            CompatibilityRejectionReason.INDETERMINATE,
            PreFlight.evaluate(device, s2Verdicts, s2Records, "root-su", registry).rejection,
        )

        // CONFLICT：无唯一最大元
        val conflictRecords = listOf(
            profile(id = "a", adapter = "root-su").copy(apiLevelMin = 31, apiLevelMax = 33),
            profile(id = "b", adapter = "root-su").copy(apiLevelMin = 32, apiLevelMax = 34),
        )
        val conflictVerdicts = CompatComposer.compose(
            device(), conflictRecords, DataSource.None, registry,
            com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false },
        ) { now }
        assertEquals(
            CompatibilityRejectionReason.CONFLICT,
            PreFlight.evaluate(device(), conflictVerdicts, conflictRecords, "root-su", registry).rejection,
        )

        // NO_MATCH：厂商不匹配
        val missRecords = listOf(profile(id = "x").copy(manufacturer = "Samsung"))
        val missVerdicts = CompatComposer.compose(
            device(), missRecords, DataSource.None, registry,
            com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false },
        ) { now }
        assertEquals(
            CompatibilityRejectionReason.NO_MATCH,
            PreFlight.evaluate(device(), missVerdicts, missRecords, "root-su", registry).rejection,
        )
    }

    @Test fun multiScopeEvaluationIsPerAdapter() {
        // 跨作用域不比较（FR-010）：按 adapterId 逐后端评估
        val records = listOf(
            profile(id = "a", adapter = "alpha", status = CS.VERIFIED),
            profile(id = "b", adapter = "beta", status = CS.THEORETICAL),
        )
        val verdicts = composed(records, DataSource.RemoteCurrent(3), registered = setOf("alpha", "beta"))
        val alpha = PreFlight.evaluate(device(), verdicts, records, "alpha", registeredRootSu)
        val beta = PreFlight.evaluate(device(), verdicts, records, "beta", registeredRootSu)
        assertEquals(PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED, alpha.nextPhase)
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, beta.nextPhase)
    }
}
