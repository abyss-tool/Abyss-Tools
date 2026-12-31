package com.abyss.tools.core.device.adjudicate

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.identification.AndroidBuildIdentity
import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.GpuFamily
import com.abyss.tools.core.device.identification.GpuIdentity
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.identification.SocIdentity
import com.abyss.tools.core.device.model.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P10-B · 裁决器 v2 维度（DC-027 0.5；P10-D6 fail-closed）：SoC / GPU 家族 / Android 版本只在设备读数
 * 可信度 ≥ MEDIUM 时参与匹配；读数缺失或低可信 → 不可判定（作用域 UNKNOWN），绝不按通配放行。
 */
class CompatAdjudicatorV2Test {

    private fun profile(
        socFamily: FieldReading<SocFamily> = FieldReading.inferred(SocFamily.GOOGLE_TENSOR, Confidence.MEDIUM),
        gpuFamily: FieldReading<GpuFamily> = FieldReading.inferred(GpuFamily.MALI, Confidence.LOW),
        release: FieldReading<String> = FieldReading.declared("14"),
    ): DeviceProfile = DeviceProfile(
        manufacturer = "Google", model = "Pixel 8", device = "shiba", product = "shiba", brand = "google",
        socManufacturer = null, socModel = null, abis = listOf("arm64-v8a"), apiLevel = 34, releaseVersion = "14",
        fingerprint = null, kernelVersion = null, securityPatch = null, selinux = com.abyss.tools.core.device.model.SelinuxState.UNKNOWN,
        bootloaderLocked = null, probedAtEpochMs = 1L,
        fieldNotes = emptyMap(),
        identity = DeviceIdentity.EMPTY.copy(
            soc = SocIdentity.EMPTY.copy(family = socFamily),
            gpu = GpuIdentity.EMPTY.copy(family = gpuFamily),
            androidBuild = AndroidBuildIdentity.EMPTY.copy(release = release),
        ),
    )

    private fun record(soc: String? = null, gpu: String? = null, release: String? = null, id: String = "p1") = CompatProfile(
        profileId = id, manufacturer = "Google", model = null, fingerprintPattern = null,
        apiLevelMin = null, apiLevelMax = null, kernelBuild = null, patchedAfter = null,
        adapterId = "rootsu", adapterVersion = "1.0.0", status = CompatibilityStatus.THEORETICAL,
        verificationDate = null, notes = null, socFamily = soc, gpuFamily = gpu, androidRelease = release,
    )

    private fun verdict(records: List<CompatProfile>, p: DeviceProfile = profile()) =
        CompatAdjudicator.adjudicateScoped(p, records, com.abyss.tools.core.device.compat.DataSource.None, 1L)

    @Test fun mediumOrHigherReadingParticipatesAndMatches() {
        val v = verdict(listOf(record(soc = "GOOGLE_TENSOR")))
        assertEquals(CompatibilityStatus.THEORETICAL, v.status)
        assertEquals("p1", v.matchedProfileId)
        assertTrue(v.evidence.any { it.field == "socFamily" && it.rule == "MATCH_DIMENSION" })
    }

    @Test fun mediumOrHigherReadingMismatchIsNonMatch() {
        val v = verdict(listOf(record(soc = "QUALCOMM_SNAPDRAGON")))
        assertEquals(CompatibilityStatus.UNKNOWN, v.status)
        assertNull(v.matchedProfileId)
        assertTrue(v.evidence.any { it.rule == "UNKNOWN_REASON" && it.detail == "NO_MATCH_IN_SCOPE" })
    }

    @Test fun lowOrUnknownReadingMakesProfileIndeterminate() {
        for (reading in listOf(FieldReading.inferred(SocFamily.GOOGLE_TENSOR, Confidence.LOW), FieldReading.unknown())) {
            val v = verdict(listOf(record(soc = "GOOGLE_TENSOR")), profile(socFamily = reading))
            assertEquals(CompatibilityStatus.UNKNOWN, v.status)
            assertTrue(v.evidence.any { it.rule == "S2_INDETERMINATE" && it.field == "socFamily" })
        }
    }

    @Test fun androidReleasePrefixMatchesByRecordSegments() {
        val fourteenOne = profile(release = FieldReading.declared("14.1.2"))
        assertEquals("p1", verdict(listOf(record(release = "14")), fourteenOne).matchedProfileId)
        assertEquals("p1", verdict(listOf(record(release = "14.1")), fourteenOne).matchedProfileId)
        assertEquals(CompatibilityStatus.UNKNOWN, verdict(listOf(record(release = "15")), fourteenOne).status)
        assertEquals(CompatibilityStatus.UNKNOWN, verdict(listOf(record(release = "14.1.5")), fourteenOne).status)
    }

    @Test fun unconstrainedV2DimensionsDoNotAffectV1Behaviour() {
        // 档案不约束 v2 维度：设备读数低可信 / 未知也照常匹配（v1 语义零回归）
        val v = verdict(listOf(record()), profile(socFamily = FieldReading.unknown(), gpuFamily = FieldReading.unknown()))
        assertEquals("p1", v.matchedProfileId)
    }

    @Test fun constrainedV2ProfileIsNarrowerThanWildcardSibling() {
        val narrow = record(soc = "GOOGLE_TENSOR", id = "p-narrow")
        val wide = record(id = "p-wide")
        assertTrue(CompatAdjudicator.strictlyNarrower(narrow, wide))
        assertTrue(!CompatAdjudicator.strictlyNarrower(wide, narrow))
        // 两条都命中时唯一最大元胜出（不再 CONFLICT）
        val v = verdict(listOf(narrow, wide))
        assertEquals("p-narrow", v.matchedProfileId)
    }

    @Test fun enumUnknownAtMediumConfidenceIsIndeterminateNotNonMatch() {
        val unknownFamily = FieldReading.inferred(SocFamily.UNKNOWN, Confidence.MEDIUM)
        val v = verdict(listOf(record(soc = "GOOGLE_TENSOR")), profile(socFamily = unknownFamily))
        assertEquals(CompatibilityStatus.UNKNOWN, v.status)
        assertTrue(v.evidence.any { it.rule == "S2_INDETERMINATE" && it.field == "socFamily" })
    }

    @Test fun nestedAndroidReleaseProfilesResolveToTheNarrowerOne() {
        val broad = record(release = "14", id = "p-broad")
        val narrow = record(release = "14.1", id = "p-narrow")
        assertTrue(CompatAdjudicator.strictlyNarrower(narrow, broad))
        assertTrue(!CompatAdjudicator.strictlyNarrower(broad, narrow))
        val v = verdict(listOf(broad, narrow), profile(release = FieldReading.declared("14.1.2")))
        assertEquals("p-narrow", v.matchedProfileId)
        // 非前缀关系（14.1 vs 14.2）不可比 → 两条都命中同一设备时冲突 → UNKNOWN（fail-closed）
        val a = record(release = "14.1", id = "p-a")
        val b = record(release = "14.2", id = "p-b")
        assertTrue(!CompatAdjudicator.strictlyNarrower(a, b))
    }

    @Test fun sameValueOnBothSidesProvidesNoStrictness() {
        val a = record(soc = "GOOGLE_TENSOR", id = "p-a")
        val b = record(soc = "GOOGLE_TENSOR", id = "p-b")
        assertTrue(!CompatAdjudicator.strictlyNarrower(a, b))
        assertTrue(!CompatAdjudicator.strictlyNarrower(b, a))
    }
}
