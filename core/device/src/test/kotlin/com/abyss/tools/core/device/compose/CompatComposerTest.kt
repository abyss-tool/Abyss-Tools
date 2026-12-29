package com.abyss.tools.core.device.compose

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus as CS
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-015 C-014 组合层矩阵（N-DCP-001 0.3 §3.6 步骤 5 / 0.4 执行记录定稿）+
 * A-010 组合层扩展（UNTESTED ∧ REMOTE_CURRENT 仍 false）+ 强制句①②。
 */
class CompatComposerTest {

    private val now = 1_767_052_800_000L

    private fun device(securityPatch: String? = "2026-10-05") = DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = "Qualcomm", socModel = "SM8350",
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/TQ3A.230805.001/10316531:user/release-keys",
        kernelVersion = KernelVersion(6, 1, 75, "6.1.75-android13-4"),
        securityPatch = securityPatch, selinux = SelinuxState.ENFORCING,
        bootloaderLocked = true, probedAtEpochMs = now, fieldNotes = emptyMap(),
    )

    private fun profile(
        id: String = "p-1",
        adapter: String = "root-su",
        status: CS = CS.VERIFIED,
        patchedAfter: String? = null,
        manufacturer: String = "Google",
        model: String? = null,
        min: Int? = null, max: Int? = null,
    ) = CompatProfile(
        profileId = id, manufacturer = manufacturer, model = model, fingerprintPattern = null,
        apiLevelMin = min, apiLevelMax = max, kernelBuild = null,
        patchedAfter = patchedAfter, adapterId = adapter, adapterVersion = "1.0.0",
        status = status, verificationDate = null, notes = null,
    )

    private fun registered(ids: Set<String>) = AdapterRegistryQuery { it in ids }
    private fun withRecords(pairs: Set<Pair<String, String>>) =
        AdaptationRecordQuery { digest, adapter -> digest in pairs.map { it.first } && (digest to adapter) in pairs }

    private val digestOfGoogleRedfin = DeviceDigest.of(device())

    private fun compose(
        records: List<CompatProfile>,
        device: DeviceProfile = device(),
        registry: AdapterRegistryQuery = registered(setOf("root-su")),
        history: AdaptationRecordQuery = withRecords(emptySet()),
        dataSource: DataSource = DataSource.None,
    ) = CompatComposer.compose(device, records, dataSource, registry, history) { now }

    // ---- 路径②（未注册 adapterId，D-8）----

    @Test fun c014_path2_unregisteredVerifiedBecomesUntestedWithVerbatimAnnotation() {
        val out = compose(listOf(profile(status = CS.VERIFIED)), registry = registered(emptySet()))
        assertEquals(1, out.size)
        assertEquals(CS.UNTESTED, out[0].status)
        assertEquals("p-1", out[0].matchedProfileId)
        // 标注文本逐字校验（C-014），含实际 adapterId 值
        assertTrue(out[0].evidence.any { it.rule == "UNREGISTERED_ADAPTER" && it.detail == "后端未注册（adapterId=root-su）" })
        assertTrue(out[0].evidence.any { it.rule == "BASELINE_STATUS" && it.detail.contains("VERIFIED") })
    }

    @Test fun c014_path2_unregisteredTheoreticalBecomesUntested() {
        val out = compose(listOf(profile(status = CS.THEORETICAL)), registry = registered(emptySet()))
        assertEquals(CS.UNTESTED, out[0].status)
        assertTrue(out[0].evidence.any { it.detail == "后端未注册（adapterId=root-su）" })
    }

    @Test fun c014_path2_unregisteredPatchedStaysPatchedWithAnnotation() {
        // PATCHED = 基准 VERIFIED ∧ securityPatch ≥ patchedAfter（含当日）
        val out = compose(
            listOf(profile(status = CS.VERIFIED, patchedAfter = "2026-10-05")),
            registry = registered(emptySet()),
        )
        assertEquals(CS.PATCHED, out[0].status)
        assertTrue(out[0].evidence.any { it.rule == "UNREGISTERED_ADAPTER" && it.detail == "后端未注册（adapterId=root-su）" })
    }

    @Test fun c014_path2_unregisteredUnsupportedPassesThroughWithoutAnnotation() {
        val out = compose(listOf(profile(status = CS.UNSUPPORTED)), registry = registered(emptySet()))
        assertEquals(CS.UNSUPPORTED, out[0].status)
        assertFalse(out[0].evidence.any { it.rule == "UNREGISTERED_ADAPTER" })
    }

    @Test fun c014_path2_registeredVerifiedDoesNotProduceUntested() {
        val out = compose(listOf(profile(status = CS.VERIFIED)), registry = registered(setOf("root-su")))
        assertEquals(CS.VERIFIED, out[0].status)
        assertFalse(out[0].evidence.any { it.rule == "UNREGISTERED_ADAPTER" })
    }

    // ---- 路径①（本地无执行记录）----

    @Test fun c014_path1_registeredTheoreticalWithoutRecordBecomesUntestedWithBaseline() {
        val out = compose(listOf(profile(status = CS.THEORETICAL)))
        assertEquals(CS.UNTESTED, out[0].status)
        assertTrue(out[0].evidence.any { it.rule == "UNTESTED_REASON" && it.detail == "后端已注册，本机无执行记录" })
        assertTrue(out[0].evidence.any { it.rule == "BASELINE_STATUS" && it.detail.contains("THEORETICAL") })
    }

    @Test fun c014_path1_registeredTheoreticalWithRecordStaysTheoretical() {
        val out = compose(
            listOf(profile(status = CS.THEORETICAL)),
            history = withRecords(setOf(digestOfGoogleRedfin to "root-su")),
        )
        assertEquals(CS.THEORETICAL, out[0].status)
    }

    @Test fun c014_path1_registeredVerifiedWithoutRecordNeverDowngrades() {
        // §3.6 强制句①：VERIFIED 不因缺本地执行记录降级
        val out = compose(listOf(profile(status = CS.VERIFIED)))
        assertEquals(CS.VERIFIED, out[0].status)
    }

    @Test fun c014_path1_registeredPatchedAndUnsupportedPassThrough() {
        assertEquals(CS.PATCHED, compose(listOf(profile(status = CS.VERIFIED, patchedAfter = "2026-10-05")))[0].status)
        assertEquals(CS.UNSUPPORTED, compose(listOf(profile(status = CS.UNSUPPORTED)))[0].status)
    }

    // ---- 无档案 / UNKNOWN 透传 / 多作用域 ----

    @Test fun c014_noRecordsYieldSingleUnknownNoProfile() {
        val out = compose(emptyList())
        assertEquals(1, out.size)
        assertEquals(CS.UNKNOWN, out[0].status)
        assertNull(out[0].matchedProfileId)
        assertTrue(out[0].evidence.any { it.rule == "UNKNOWN_REASON" && it.detail == "NO_PROFILE" })
    }

    @Test fun c014_unknownVerdictsPassThroughUnchanged() {
        // 无匹配档案 → UNKNOWN(NO_MATCH_IN_SCOPE) → 组合层原样透传（无 adapterId 可查）
        val out = compose(listOf(profile(manufacturer = "Samsung")))
        assertEquals(CS.UNKNOWN, out[0].status)
        assertTrue(out[0].evidence.any { it.rule == "UNKNOWN_REASON" && it.detail == "NO_MATCH_IN_SCOPE" })
    }

    @Test fun c014_multipleScopesComposeIndependently() {
        val out = compose(
            listOf(
                profile(id = "a", adapter = "alpha", status = CS.VERIFIED),
                profile(id = "b", adapter = "beta", status = CS.THEORETICAL),
            ),
            registry = registered(setOf("alpha")),
        )
        assertEquals(2, out.size) // 作用域独立，跨作用域不比较（FR-010）
        assertEquals("alpha", out[0].let { if (it.status == CS.VERIFIED) "alpha" else "?" }) // 字典序呈现
        assertEquals(CS.VERIFIED, out[0].status)   // 已注册 VERIFIED 保持
        assertEquals(CS.UNTESTED, out[1].status)    // 已注册 THEORETICAL 无记录 → UNTESTED
    }

    @Test fun c014_compositionPreservesDataSourceAndNeverGrantsEligibility() {
        // A-010 组合层扩展：UNTESTED ∧ REMOTE_CURRENT → allowsHighPrivilege 仍 false（status ≠ VERIFIED）
        val out = compose(listOf(profile(status = CS.THEORETICAL)), dataSource = DataSource.RemoteCurrent(3))
        assertEquals(CS.UNTESTED, out[0].status)
        assertEquals(DataSource.RemoteCurrent(3), out[0].dataSource)
        assertFalse(out[0].allowsHighPrivilege())
    }

    @Test fun c014_traversalOrderIrrelevant() {
        val a = profile(id = "a", adapter = "alpha", status = CS.THEORETICAL)
        val b = profile(id = "b", adapter = "beta", status = CS.VERIFIED)
        val forward = compose(listOf(a, b), registry = registered(setOf("alpha", "beta")))
        val reversed = compose(listOf(b, a), registry = registered(setOf("alpha", "beta")))
        assertEquals(forward, reversed) // 排列不变性（data class 恒等）
    }
}
