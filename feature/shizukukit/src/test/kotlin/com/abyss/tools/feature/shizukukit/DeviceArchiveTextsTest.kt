package com.abyss.tools.feature.shizukukit

import com.abyss.tools.core.device.archive.ArchiveProvenance
import com.abyss.tools.core.device.archive.DeviceArchiveEntry
import com.abyss.tools.core.device.archive.DeviceArchiveRecord
import com.abyss.tools.core.device.archive.DeviceObservation
import com.abyss.tools.core.device.archive.IdentityStrength
import com.abyss.tools.core.device.archive.StoreStatus
import com.abyss.tools.core.device.archive.VerificationLevel
import com.abyss.tools.core.device.identification.AndroidBuildIdentity
import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.SocFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P10-D · 设备档案分区文案（纯函数）：来源标签如实、未知不猜、元信息行不带来源、存储状态人话。 */
class DeviceArchiveTextsTest {

    private fun declared(v: String?) = FieldReading.declaredOrUnknown(v)
    private fun unknown() = FieldReading.unknown<String>()

    private fun entry(strength: IdentityStrength = IdentityStrength.FULL) = DeviceArchiveEntry(
        entryId = if (strength == IdentityStrength.FULL) "0123456789abcdef" else "weak-0123456789abcdef",
        identityKey = if (strength == IdentityStrength.FULL) FieldReading.inferred("0123456789abcdef", Confidence.MEDIUM) else unknown(),
        strength = strength,
        manufacturer = declared("Google"), brand = declared("google"), model = declared("Pixel 8"), device = declared("shiba"), product = declared("shiba"),
        socFamily = if (strength == IdentityStrength.FULL) FieldReading.inferred(SocFamily.GOOGLE_TENSOR) else FieldReading.unknown(),
        socManufacturer = declared("Google"), socModel = declared("Tensor G3"), socHardware = declared("zuma"),
        socBoard = unknown(), socPlatform = unknown(),
        cpuArchitecture = declared("arm64-v8a"), cpuImplementer = unknown(), cpuVendorId = unknown(), cpuClusterSummary = unknown(),
        gpuFamily = FieldReading.inferred(com.abyss.tools.core.device.identification.GpuFamily.MALI),
        gpuVendor = FieldReading.measured("ARM", ReadingChannel.GL_DRIVER), gpuRenderer = FieldReading.measured("Mali-G715", ReadingChannel.GL_DRIVER),
        provenance = ArchiveProvenance.LOCAL_OBSERVED, verification = VerificationLevel.SINGLE_OBSERVATION, revision = 2, observationCount = 3,
        firstObservedAtEpochMs = 1_700_000_000_000L, lastObservedAtEpochMs = 1_700_086_400_000L, updatedAtEpochMs = 1_700_086_400_000L,
        fieldConflicts = listOf(com.abyss.tools.core.device.archive.FieldConflict("brand", "google", "google-pixel", 1L)),
    )

    private fun observation(emulator: Boolean = false) = DeviceObservation(
        observationId = "o1", entryId = "0123456789abcdef", provenance = ArchiveProvenance.LOCAL_OBSERVED, observedAtEpochMs = 1_700_086_400_000L,
        appVersion = "0.12.186", deviceDigest = "deadbeefdeadbeef",
        emulator = if (emulator) FieldReading.inferred(true) else FieldReading.unknown(),
        androidBuild = AndroidBuildIdentity.EMPTY.copy(apiLevel = FieldReading.declared(34), release = FieldReading.declared("14")),
        boot = DeviceIdentity.EMPTY.boot, privilege = DeviceIdentity.EMPTY.privilege,
        kernel = FieldReading.unknown(), selinux = FieldReading.unknown(), cpuCoreCount = FieldReading.unknown(),
    )

    @Test fun labelsFollowArchiveEnums() {
        assertEquals("完整识别键", DeviceArchiveTexts.strengthLabel(IdentityStrength.FULL))
        assertEquals("弱识别键（SoC 未知）", DeviceArchiveTexts.strengthLabel(IdentityStrength.WEAK))
        assertEquals("未验证", DeviceArchiveTexts.verificationLabel(VerificationLevel.UNVERIFIED))
        assertEquals("单次观测", DeviceArchiveTexts.verificationLabel(VerificationLevel.SINGLE_OBSERVATION))
        assertEquals("多次观测", DeviceArchiveTexts.verificationLabel(VerificationLevel.REPEATED_OBSERVATION))
        assertEquals("本机观测", DeviceArchiveTexts.provenanceLabel(ArchiveProvenance.LOCAL_OBSERVED))
        assertEquals("CI 模拟器观测", DeviceArchiveTexts.provenanceLabel(ArchiveProvenance.EMULATOR_CI))
    }

    @Test fun rowsCarrySourceOfTheDisplayedReading() {
        val rows = DeviceArchiveTexts.rows(DeviceArchiveRecord(entry(), listOf(observation()))).associateBy { it.label }
        assertEquals("Google", rows["厂商"]!!.value)
        assertEquals(EvidenceSource.DECLARED, rows["厂商"]!!.source)
        assertEquals("google", rows["品牌"]!!.value)
        assertEquals("Google Tensor", rows["SoC 家族"]!!.value)
        assertEquals(EvidenceSource.INFERRED, rows["SoC 家族"]!!.source)
        assertEquals("Mali-G715", rows["GPU 渲染器"]!!.value)
        assertEquals(EvidenceSource.MEASURED, rows["GPU 渲染器"]!!.source)
        val unknownArch = DeviceArchiveTexts.rows(DeviceArchiveRecord(entry().copy(cpuArchitecture = FieldReading.unknown()), emptyList()))
            .first { it.label == "CPU 架构" }
        assertEquals("未知", unknownArch.value)
        assertEquals(EvidenceSource.UNKNOWN, unknownArch.source)
    }

    @Test fun metadataRowsHaveNoSourceChip() {
        val rows = DeviceArchiveTexts.rows(DeviceArchiveRecord(entry(), listOf(observation()))).associateBy { it.label }
        assertNull(rows["档案版本"]!!.source)
        assertNull(rows["首末观测"]!!.source)
        assertEquals("v2 · 观测 3 次", rows["档案版本"]!!.value)
    }

    @Test fun latestObservationReadingsEachCarryTheirOwnSource() {
        val rows = DeviceArchiveTexts.rows(DeviceArchiveRecord(entry(), listOf(observation(emulator = true)))).associateBy { it.label }
        assertEquals("14", rows["Android 版本"]!!.value)
        assertEquals(EvidenceSource.DECLARED, rows["Android 版本"]!!.source)
        assertEquals("34", rows["API 级别"]!!.value)
        assertEquals(EvidenceSource.DECLARED, rows["API 级别"]!!.source)
        // 模拟器线索是推断值：不得被声明值「抬」成声明标签
        assertEquals("发现线索", rows["模拟器线索"]!!.value)
        assertEquals(EvidenceSource.INFERRED, rows["模拟器线索"]!!.source)
        val noClue = DeviceArchiveTexts.rows(DeviceArchiveRecord(entry(), listOf(observation()))).associateBy { it.label }
        assertEquals("未知", noClue["模拟器线索"]!!.value)
        assertEquals(EvidenceSource.UNKNOWN, noClue["模拟器线索"]!!.source)
    }

    @Test fun weakEntryRendersUnknownSocFamilyHonestly() {
        val rows = DeviceArchiveTexts.rows(DeviceArchiveRecord(entry(IdentityStrength.WEAK), emptyList())).associateBy { it.label }
        assertEquals("未知", rows["SoC 家族"]!!.value)
        assertEquals(EvidenceSource.UNKNOWN, rows["SoC 家族"]!!.source)
        assertEquals("weak-0123456789abcdef", rows["识别键"]!!.value)
        assertEquals("无", rows["Android 版本"]!!.value)
        assertNull(rows["Android 版本"]!!.source)
    }

    @Test fun statusNotesAreHumanReadable() {
        assertEquals("尚无本地设备档案", DeviceArchiveTexts.statusNote(StoreStatus.OK, "尚无本地设备档案"))
        assertNull(DeviceArchiveTexts.statusNote(StoreStatus.OK, "已迁移", hasRecord = true))
        assertTrue(DeviceArchiveTexts.statusNote(StoreStatus.CORRUPT, "摘要不符——原文件已隔离保留").let { it == "档案文件损坏：摘要不符——原文件已隔离保留" })
        assertTrue(DeviceArchiveTexts.statusNote(StoreStatus.CORRUPT, null)!!.contains("空库"))
        assertTrue(DeviceArchiveTexts.statusNote(StoreStatus.SCHEMA_TOO_NEW, null)!!.contains("只读"))
        assertTrue(DeviceArchiveTexts.statusNote(StoreStatus.READ_FAILED, "EIO")!!.contains("只读"))
        assertEquals("—", DeviceArchiveTexts.formatTime(0L))
        assertTrue(DeviceArchiveTexts.formatTime(1_700_000_000_000L).matches(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}")))
    }

    @Test fun emptyNoteDistinguishesArchivable() {
        assertTrue(DeviceArchiveTexts.emptyNote(true).contains("自动登记"))
        assertTrue(DeviceArchiveTexts.emptyNote(false).contains("不足以归档"))
        val full = com.abyss.tools.core.device.model.DeviceProfile(
            manufacturer = "Google", model = "Pixel 8", device = "shiba", product = null, brand = null, socManufacturer = null,
            socModel = null, abis = emptyList(), apiLevel = 34, releaseVersion = "14", fingerprint = null, kernelVersion = null,
            securityPatch = null, selinux = com.abyss.tools.core.device.model.SelinuxState.UNKNOWN, bootloaderLocked = null,
            probedAtEpochMs = 1L, fieldNotes = emptyMap(),
            identity = DeviceIdentity.EMPTY.copy(soc = SocFamilyIdentity()),
        )
        assertTrue(DeviceArchiveTexts.isArchivable(full))
        assertFalse(DeviceArchiveTexts.isArchivable(full.copy(model = null)))
        assertFalse(DeviceArchiveTexts.isArchivable(full.copy(identity = DeviceIdentity.EMPTY)))
    }

    private fun SocFamilyIdentity() = com.abyss.tools.core.device.identification.SocIdentity.EMPTY.copy(
        family = FieldReading.inferred(SocFamily.GOOGLE_TENSOR),
    )

}
