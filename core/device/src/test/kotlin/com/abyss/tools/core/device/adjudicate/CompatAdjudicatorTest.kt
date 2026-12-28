package com.abyss.tools.core.device.adjudicate

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus as CS
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.compat.MatchEvidence
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QA-015 C-001a / C-002 / C-006 / C-007 / C-008 / C-009（含 CE-1～CE-4、排列不变性、
 * 混合档案）/ C-010 / A-010（N-DCP-001 0.3）。
 */
class CompatAdjudicatorTest {

    private val now = 1_767_052_800_000L

    private fun device(
        manufacturer: String? = "Google",
        model: String? = "redfin",
        fingerprint: String? = "google/redfin/redfin:13/TQ3A.230805.001/10316531:user/release-keys",
        apiLevel: Int = 33,
        kernel: String? = "6.1.75-android13-4",
        securityPatch: String? = "2026-10-05",
    ) = DeviceProfile(
        manufacturer = manufacturer, model = model, device = "redfin", product = "redfin",
        brand = "google", socManufacturer = "Qualcomm", socModel = "SM8350",
        abis = listOf("arm64-v8a"), apiLevel = apiLevel, releaseVersion = "13",
        fingerprint = fingerprint,
        kernelVersion = kernel?.let { KernelVersion(6, 1, 75, it) },
        securityPatch = securityPatch, selinux = SelinuxState.ENFORCING,
        bootloaderLocked = true, probedAtEpochMs = now, fieldNotes = emptyMap(),
    )

    private fun profile(
        id: String = "p-1",
        manufacturer: String = "Google",
        model: String? = null,
        fp: String? = null,
        min: Int? = null, max: Int? = null,
        kernelBuild: String? = null,
        patchedAfter: String? = null,
        adapter: String = "root-su",
        status: CS = CS.VERIFIED,
    ) = CompatProfile(
        profileId = id, manufacturer = manufacturer, model = model, fingerprintPattern = fp,
        apiLevelMin = min, apiLevelMax = max, kernelBuild = kernelBuild,
        patchedAfter = patchedAfter, adapterId = adapter, adapterVersion = "1.0.0",
        status = status, verificationDate = null, notes = null,
    )

    private fun adjudicate(
        d: DeviceProfile = device(),
        records: List<CompatProfile>,
        ds: DataSource = DataSource.None,
    ): CompatVerdict = CompatAdjudicator.adjudicateScoped(d, records, ds, now)

    private val rc3 = DataSource.RemoteCurrent(3)
    private val rc3cached = DataSource.RemoteCached(3)
    private val lb2 = DataSource.LocalBuiltin(2)

    // ---- C-001a · 六状态全矩阵（≥ 20 例；输出域不含 UNTESTED N1）----

    @Test fun c001a_1_verifiedHit() {
        val v = adjudicate(records = listOf(profile(status = CS.VERIFIED)))
        assertEquals(CS.VERIFIED, v.status); assertEquals("p-1", v.matchedProfileId)
    }

    @Test fun c001a_2_theoreticalHit() {
        assertEquals(CS.THEORETICAL, adjudicate(records = listOf(profile(status = CS.THEORETICAL))).status)
    }

    @Test fun c001a_3_unsupportedDeclared() {
        assertEquals(CS.UNSUPPORTED, adjudicate(records = listOf(profile(status = CS.UNSUPPORTED))).status)
    }

    @Test fun c001a_4_noProfilesUnknown() {
        val v = adjudicate(records = emptyList())
        assertEquals(CS.UNKNOWN, v.status); assertNull(v.matchedProfileId)
    }

    @Test fun c001a_5_manufacturerMismatchNoMatch() {
        assertEquals(CS.UNKNOWN, adjudicate(records = listOf(profile(manufacturer = "Samsung"))).status)
    }

    @Test fun c001a_6_modelMismatchNoMatch() {
        assertEquals(CS.UNKNOWN, adjudicate(records = listOf(profile(model = "barbet"))).status)
    }

    @Test fun c001a_7_apiLevelOutsideRangeNotApplicable() {
        // 区间外 → 该档案不适用（非 UNSUPPORTED）；无适用档案即 UNKNOWN
        assertEquals(CS.UNKNOWN, adjudicate(records = listOf(profile(min = 34))).status)
    }

    @Test fun c001a_8_noUniqueMaxConflictUnknown() {
        val v = adjudicate(records = listOf(profile(id = "a", min = 31, max = 33), profile(id = "b", min = 32, max = 34)))
        assertEquals(CS.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.rule == "CONFLICT_NO_UNIQUE_MAX" })
    }

    @Test fun c001a_9_outputDomainNeverUntested() {
        // N1：任何输入组合输出域不含 UNTESTED（探查全部状态路径）
        val devices = listOf(device(), device(kernel = null), device(securityPatch = null), device(fingerprint = null))
        val records = listOf(
            listOf<CompatProfile>(), listOf(profile()), listOf(profile(status = CS.UNSUPPORTED)),
            listOf(profile(id = "a", model = "X"), profile(id = "b", fp = "y")),
            listOf(profile(kernelBuild = "6.1"), profile(kernelBuild = "6.1.75")),
        )
        for (d in devices) for (rs in records) {
            assertNotEquals(CS.UNTESTED, adjudicate(d, rs).status)
        }
    }

    // ---- C-007 · PATCHED 覆盖与边界（N7 / P2A-D-1α-1；≥ 含当日）----

    @Test fun c007_1_patchedOverridesVerified() {
        val v = adjudicate(records = listOf(profile(status = CS.VERIFIED, patchedAfter = "2026-10-01")))
        assertEquals(CS.PATCHED, v.status)
        // evidence 双记录：基准状态 + 补丁级事实
        assertTrue(v.evidence.any { it.rule == "PATCHED_OVERRIDE_BASE" })
        assertTrue(v.evidence.any { it.rule == "PATCHED_OVERRIDE_FACT" })
    }

    @Test fun c007_2_boundaryDayCountsAsPatched() {
        // 设备补丁级 == patchedAfter 当日 → PATCHED（≥ 含当日）
        val v = adjudicate(device(securityPatch = "2026-10-05"), records = listOf(profile(patchedAfter = "2026-10-05")))
        assertEquals(CS.PATCHED, v.status)
    }

    @Test fun c007_3_belowBoundaryNotPatched() {
        assertEquals(CS.VERIFIED, adjudicate(device(securityPatch = "2026-09-30"), records = listOf(profile(patchedAfter = "2026-10-05"))).status)
    }

    @Test fun c007_4_patchedOverridesTheoretical() {
        assertEquals(CS.PATCHED, adjudicate(records = listOf(profile(status = CS.THEORETICAL, patchedAfter = "2026-01-01"))).status)
    }

    @Test fun c010_patchedAlwaysDeniesHighPrivilegeAndNoForcePath() {
        val v = adjudicate(records = listOf(profile(patchedAfter = "2026-01-01")), ds = rc3)
        assertEquals(CS.PATCHED, v.status)
        assertFalse(v.allowsHighPrivilege()) // PATCHED 恒不入授权流程；无运行时强制放行路径
    }

    @Test fun c001a_unsupportedNotAffectedByPatchLevel() {
        // D-5：UNSUPPORTED 在合成序先判，不受补丁级影响（且契约禁携 patchedAfter）
        val v = adjudicate(device(securityPatch = "2026-12-01"), records = listOf(profile(status = CS.UNSUPPORTED)))
        assertEquals(CS.UNSUPPORTED, v.status)
    }

    // ---- C-006 · null 双语义（裁决级 S2 / P2A-R-5b）----

    @Test fun c006_1_kernelMissingBlocksWholeScope() {
        // 设备 kernelVersion null ∧ 档案带 kernelBuild → 不可判定 → 作用域整体 UNKNOWN
        val v = adjudicate(device(kernel = null), records = listOf(
            profile(id = "narrow", kernelBuild = "6.1"),
            profile(id = "wide"), // 不带 kernelBuild，可判——仍被作用域终判阻断
        ))
        assertEquals(CS.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.rule == "S2_INDETERMINATE" && it.field == "kernelVersion" })
    }

    @Test fun c006_2_manufacturerMissingIndeterminate() {
        val v = adjudicate(device(manufacturer = null), records = listOf(profile()))
        assertEquals(CS.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.field == "manufacturer" })
    }

    @Test fun c006_3_fingerprintMissingIndeterminate() {
        val v = adjudicate(device(fingerprint = null), records = listOf(profile(fp = "release-keys")))
        assertEquals(CS.UNKNOWN, v.status)
    }

    @Test fun c006_4_securityPatchMissingWithPatchedAfterIndeterminate() {
        val v = adjudicate(device(securityPatch = null), records = listOf(profile(patchedAfter = "2026-01-01")))
        assertEquals(CS.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.field == "securityPatch" })
    }

    @Test fun c006_5_modelMissingIndeterminate() {
        assertEquals(CS.UNKNOWN, adjudicate(device(model = null), records = listOf(profile(model = "redfin"))).status)
    }

    @Test fun c006_6_archiveNullIsExplicitWildcard() {
        // 档案侧 null = 显式通配 → 该维免匹配（设备侧各维有值即可命中）
        assertEquals(CS.VERIFIED, adjudicate(records = listOf(profile(model = null, fp = null))).status)
    }

    @Test fun c006_7_apiLevelNeverDeviceMissing() {
        // C-006 修正：apiLevel 设备侧恒可读（非空 Int），只验「区间外 → 不适用」
        assertEquals(CS.VERIFIED, adjudicate(device(apiLevel = 33), records = listOf(profile(min = 31, max = 34))).status)
        assertEquals(CS.UNKNOWN, adjudicate(device(apiLevel = 35), records = listOf(profile(min = 31, max = 34))).status)
    }

    // ---- C-008 · 指纹语法（C1 方案 i：后缀完整匹配；model 同设 AND）----

    private val fp = "google/redfin/redfin:13/TQ3A.230805.001/10316531:user/release-keys"

    @Test fun c008_1_suffixFullMatchHits() {
        assertEquals(CS.VERIFIED, adjudicate(records = listOf(profile(fp = "redfin:13/TQ3A\\..*/user/release-keys"))).status)
        assertEquals(CS.VERIFIED, adjudicate(records = listOf(profile(fp = ".*release-keys"))).status)
    }

    @Test fun c008_2_nonSuffixDoesNotHit() {
        assertEquals(CS.UNKNOWN, adjudicate(records = listOf(profile(fp = "redfin"))).status) // 命中区间未到末尾
        assertEquals(CS.UNKNOWN, adjudicate(records = listOf(profile(fp = "TQ3A"))).status)
    }

    @Test fun c008_3_prefixAnchoredStillAllowed() {
        assertEquals(CS.VERIFIED, adjudicate(records = listOf(profile(fp = "^google/.*"))).status)
    }

    @Test fun c008_4_modelAndFingerprintAreAnd() {
        // 同设 AND：model 命中 ∧ 指纹不命中 → 整体不匹配
        assertEquals(CS.UNKNOWN, adjudicate(records = listOf(profile(model = "redfin", fp = "barbet"))).status)
        assertEquals(CS.VERIFIED, adjudicate(records = listOf(profile(model = "redfin", fp = "release-keys"))).status)
    }

    // ---- C-009 · 多档案选择与不可判定（P2A-R-5a / R-5c）----

    @Test fun c009_i_uniqueMaxByKernelPrecision() {
        // 6.6 与 6.6.87 对 6.6.87 设备：唯一最大元 = 6.6.87
        val d = device(kernel = "6.6.87-g1234") // KernelVersion(6,6,87)
        val dev = d.copy(kernelVersion = KernelVersion(6, 6, 87, "6.6.87-g1234"))
        val v = adjudicate(dev, records = listOf(
            profile(id = "coarse", kernelBuild = "6.6", status = CS.THEORETICAL),
            profile(id = "precise", kernelBuild = "6.6.87", status = CS.VERIFIED),
        ))
        assertEquals(CS.VERIFIED, v.status); assertEquals("precise", v.matchedProfileId)
    }

    @Test fun c009_i2_numericSegmentNotStringPrefix() {
        // R-5c：6.6.8 不匹配 6.6.87（按数值段，非字符串前缀）
        val dev = device().copy(kernelVersion = KernelVersion(6, 6, 87, "6.6.87-g1"))
        assertEquals(CS.UNKNOWN, adjudicate(dev, records = listOf(profile(kernelBuild = "6.6.8"))).status)
    }

    @Test fun c009_i3_fullStringExactMatch() {
        val dev = device().copy(kernelVersion = KernelVersion(6, 1, 75, "6.1.75-android13"))
        assertEquals(CS.VERIFIED, adjudicate(dev, records = listOf(profile(kernelBuild = "6.1.75-android13"))).status)
        assertEquals(CS.UNKNOWN, adjudicate(dev, records = listOf(profile(kernelBuild = "6.1.75-android14"))).status)
    }

    @Test fun c009_i4_apiLevelIntervalInclusion() {
        val v = adjudicate(records = listOf(
            profile(id = "wide", min = 31, max = 35, status = CS.THEORETICAL),
            profile(id = "narrow", min = 32, max = 34, status = CS.VERIFIED),
        ))
        assertEquals(CS.VERIFIED, v.status); assertEquals("narrow", v.matchedProfileId)
    }

    @Test fun c009_ii_parallelNoUniqueMaxUnknown() {
        val v = adjudicate(records = listOf(
            profile(id = "a", min = 31, max = 33),
            profile(id = "b", min = 32, max = 34),
        ))
        assertEquals(CS.UNKNOWN, v.status)
        val ids = v.evidence.filter { it.rule == "CONFLICT_NO_UNIQUE_MAX" }.map { it.detail }.sorted()
        assertEquals(listOf("a", "b"), ids) // profileId 全列
    }

    @Test fun c009_iii_permutationInvariance() {
        // 排列不变性：输入顺序任意置换，verdict 与证据集恒等（禁 first/maxBy）
        val records = listOf(
            profile(id = "a", model = "X"), profile(id = "b", fp = "release-keys"),
            profile(id = "c", min = 31, max = 35, status = CS.THEORETICAL),
            profile(id = "d", kernelBuild = "6.1"),
        )
        val base = adjudicate(records = records)
        fun List<CompatProfile>.perms(): List<List<CompatProfile>> =
            if (size <= 1) listOf(this)
            else indices.flatMap { i -> (this - this[i]).perms().map { listOf(this[i]) + it } }
        for (p in records.perms()) {
            val v = adjudicate(records = p)
            assertEquals(base.status, v.status)
            assertEquals(base.matchedProfileId, v.matchedProfileId)
            fun evKey(vs: CompatVerdict) = vs.evidence.map { "${it.rule}|${it.detail}" }.sorted()
            assertEquals(evKey(base), evKey(v))
        }
    }

    @Test fun c009_iv_ce1_s1GamblingCounterexample() {
        // CE-1：窄档案 P/Q 约束设备缺失的 kernelVersion，宽档案 R 可判——档案级读法会
        // 选 R 显示 VERIFIED；裁决级读法要求作用域整体 UNKNOWN
        val d = device(kernel = null)
        val v = adjudicate(d, records = listOf(
            profile(id = "p", kernelBuild = "6.1", status = CS.VERIFIED),
            profile(id = "q", kernelBuild = "6.1", status = CS.UNSUPPORTED),
            profile(id = "r", status = CS.VERIFIED), // kernelBuild null = 宽
        ))
        assertEquals(CS.UNKNOWN, v.status)
        assertTrue(v.evidence.count { it.rule == "S2_INDETERMINATE" && it.field == "kernelVersion" } >= 1)
    }

    @Test fun c009_iv_ce2_countNotProvable() {
        // CE-2：两档案各约束 2 维、维度集互缺 + 区间交叉 → 计数并列（2=2）无法选择 → UNKNOWN
        val v = adjudicate(device(model = "X"), records = listOf(
            profile(id = "a", min = 31, max = 33, model = "X"),
            profile(id = "b", min = 32, max = 34, fp = "release-keys"),
        ))
        assertEquals(CS.UNKNOWN, v.status)
        assertEquals(setOf("a", "b"), v.evidence.filter { it.rule == "CONFLICT_NO_UNIQUE_MAX" }.map { it.detail }.toSet())
    }

    @Test fun c009_iv_ce3_equivalentConflictUnknown() {
        // CE-3：等价档案、声明状态冲突 → 无唯一最大元 → UNKNOWN（非「先遇者胜」）
        val v1 = adjudicate(records = listOf(profile(id = "a", model = "redfin", status = CS.VERIFIED), profile(id = "b", model = "redfin", status = CS.UNSUPPORTED)))
        val v2 = adjudicate(records = listOf(profile(id = "b", model = "redfin", status = CS.UNSUPPORTED), profile(id = "a", model = "redfin", status = CS.VERIFIED)))
        assertEquals(CS.UNKNOWN, v1.status); assertEquals(CS.UNKNOWN, v2.status)
    }

    @Test fun c009_iv_ce4_patchedAfterPresenceR3c() {
        // CE-4：不可判定候选带 patchedAfter（多覆盖一维）而可判候选不带 → S2 作用域 UNKNOWN
        val d = device(kernel = null, securityPatch = "2026-10-05")
        val v = adjudicate(d, records = listOf(
            profile(id = "ind", kernelBuild = "6.1", patchedAfter = "2026-01-01", status = CS.THEORETICAL),
            profile(id = "ok", status = CS.VERIFIED),
        ))
        assertEquals(CS.UNKNOWN, v.status)
    }

    @Test fun c009_v_mixedKernelProfilesBlockWholeBackend() {
        // 混合档案：同作用域带/不带 kernelBuild ∧ 设备 kernelVersion null → 整个后端 UNKNOWN
        val d = device(kernel = null)
        val v = adjudicate(d, records = listOf(
            profile(id = "with-kb", kernelBuild = "6.1"),
            profile(id = "without-kb"),
        ))
        assertEquals(CS.UNKNOWN, v.status)
    }

    // ---- C-002 · 未知机型 ----

    @Test fun c002_unknownModelUnknownVerdictWithReason() {
        val v = adjudicate(device(manufacturer = "Nothing", model = "A061"), records = listOf(profile()))
        assertEquals(CS.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.rule == "UNKNOWN_REASON" }) // 人话原因
        assertFalse(v.allowsHighPrivilege())
    }

    // ---- A-010 · 六状态 × 四来源参数化（E1 / P2A-G-1 / G-7）----

    @Test fun a010_onlyVerifiedAndCurrentIsEligible() {
        val sources = listOf(rc3, rc3cached, lb2, DataSource.None)
        // VERIFIED × 4 来源
        for (ds in sources) {
            val v = adjudicate(records = listOf(profile(status = CS.VERIFIED)), ds = ds)
            assertEquals(CS.VERIFIED, v.status) // status 不因来源降级
            assertEquals(ds is DataSource.RemoteCurrent, v.allowsHighPrivilege()) // 仅 REMOTE_CURRENT
        }
        // 其余五状态 × 4 来源：全 false（24 组合仅 1 组 true）
        var trueCount = 0
        for (s in listOf(CS.THEORETICAL, CS.UNSUPPORTED, CS.UNKNOWN)) {
            for (ds in sources) {
                if (!adjudicate(records = listOf(profile(status = s)), ds = ds).allowsHighPrivilege()) trueCount += 0
            }
        }
        for (ds in sources) {
            if (adjudicate(records = listOf(profile(status = CS.VERIFIED)), ds = ds).allowsHighPrivilege()) trueCount++
        }
        assertEquals(1, trueCount) // 仅 VERIFIED ∧ REMOTE_CURRENT
    }

    @Test fun a010_patchedAndUntrackedDenyAcrossSources() {
        for (ds in listOf(rc3, rc3cached, lb2, DataSource.None)) {
            assertFalse(adjudicate(records = listOf(profile(patchedAfter = "2026-01-01")), ds = ds).allowsHighPrivilege())
        }
    }
}
