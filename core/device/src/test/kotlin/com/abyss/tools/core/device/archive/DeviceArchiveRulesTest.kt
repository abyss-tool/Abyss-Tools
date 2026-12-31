package com.abyss.tools.core.device.archive

import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.DeviceIdentifier
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.SelinuxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P10 · 档案规则单测（DC-028 §7：识别键 / 可信序更新 / 验证级别 / 一致性）。 */
class DeviceArchiveRulesTest {

    // ── 夹具：经真实 P9 识别内核产出 identity ──────────────────────────────

    private fun identify(
        manufacturer: String? = "Google",
        model: String? = "Pixel 8",
        device: String? = "shiba",
        brand: String? = "google",
        product: String? = "shiba",
        socManufacturer: String? = "Google",
        socModel: String? = "Tensor G3",
        hardware: String? = "zuma",
        api: Int? = 34,
    ): DeviceIdentity = DeviceIdentifier.identify(
        com.abyss.tools.core.device.identification.DeviceReadings(
            build = com.abyss.tools.core.device.identification.BuildReadings(
                manufacturer = manufacturer, model = model, device = device, brand = brand, product = product,
                socManufacturer = socManufacturer, socModel = socModel, hardware = hardware, abis = listOf("arm64-v8a"),
                apiLevel = api, release = "14", buildId = "UQ1A.240105.002", type = "user", tags = "release-keys",
            ),
            clockMs = 1_000L,
        ),
    )

    private fun profile(
        manufacturer: String? = "Google",
        model: String? = "Pixel 8",
        device: String? = "shiba",
        socManufacturer: String? = "Google",
        socModel: String? = "Tensor G3",
        hardware: String? = "zuma",
        api: Int = 34,
        fieldNotes: Map<String, String> = emptyMap(),
    ): DeviceProfile {
        val m = manufacturer?.trim()?.takeIf { it.isNotEmpty() }
        val md = model?.trim()?.takeIf { it.isNotEmpty() }
        val d = device?.trim()?.takeIf { it.isNotEmpty() }
        return DeviceProfile(
            manufacturer = m, model = md, device = d, product = "shiba", brand = "google",
            socManufacturer = socManufacturer, socModel = socModel, abis = listOf("arm64-v8a"), apiLevel = api,
            releaseVersion = "14", fingerprint = "google/shiba/shiba:14/UQ1A.240105.002/11223344:user/release-keys",
            kernelVersion = null, securityPatch = "2024-01-05", selinux = SelinuxState.ENFORCING,
            bootloaderLocked = null, probedAtEpochMs = 1_000L, fieldNotes = fieldNotes,
            identity = identify(manufacturer, model, device, socManufacturer = socManufacturer, socModel = socModel, hardware = hardware, api = api),
        )
    }

    // ── 识别键 ─────────────────────────────────────────────────────────────

    @Test fun fullIdentityWhenAllDimensionsKnown() {
        val id = DeviceArchiveRules.resolveIdentity(profile())
        assertTrue(id is ArchiveIdentity.Full)
        id as ArchiveIdentity.Full
        assertEquals(SocFamily.GOOGLE_TENSOR, id.socFamily)
        assertEquals(id.key, id.entryId)
        assertEquals(16, id.entryId.length)
        assertTrue(id.entryId.none { it == '-' })
    }

    @Test fun weakIdentityWhenSocFamilyUnknown() {
        val id = DeviceArchiveRules.resolveIdentity(profile(socManufacturer = null, socModel = null, hardware = null))
        assertTrue(id is ArchiveIdentity.Weak)
        id as ArchiveIdentity.Weak
        assertTrue(id.entryId.startsWith(DeviceArchiveRules.WEAK_PREFIX))
        assertEquals(weakEntryId("Google", "Pixel 8", "shiba"), id.entryId)
    }

    @Test fun incompleteWhenManufacturerOrModelOrDeviceMissing() {
        for (p in listOf(profile(manufacturer = ""), profile(model = null), profile(device = "  "))) {
            val id = DeviceArchiveRules.resolveIdentity(p)
            assertTrue(id is ArchiveIdentity.Incomplete)
        }
        val id = DeviceArchiveRules.resolveIdentity(profile(manufacturer = null, device = null)) as ArchiveIdentity.Incomplete
        assertEquals(listOf("manufacturer", "device"), id.missing)
    }

    @Test fun weakKeyIsNamespacedFromFullKey() {
        val weak = weakEntryId("Google", "Pixel 8", "shiba")
        val full = (DeviceArchiveRules.resolveIdentity(profile()) as ArchiveIdentity.Full).entryId
        assertFalse(weak == full)
        assertTrue(weak.startsWith("weak-"))
        // 归一化：大小写 / 空白不改变弱键
        assertEquals(weak, weakEntryId(" google ", "PIXEL 8", "Shiba"))
        // 不同三元组 → 不同弱键
        assertTrue(weak != weakEntryId("Google", "Pixel 8", "akita"))
    }

    // ── 可信序与字段合并（P10-D3） ────────────────────────────────────────

    private fun measured(v: String) = FieldReading.measured(v, ReadingChannel.GL_DRIVER)
    private fun declared(v: String, c: Confidence = Confidence.MEDIUM) = FieldReading.declared(v, ReadingChannel.BUILD_API, c)
    private fun inferred(v: String) = FieldReading.inferred(v, Confidence.LOW)

    @Test fun trustRankOrdersSourceThenConfidence() {
        assertTrue(DeviceArchiveRules.trustRank(measured("a")) > DeviceArchiveRules.trustRank(declared("a")))
        assertTrue(DeviceArchiveRules.trustRank(declared("a")) > DeviceArchiveRules.trustRank(inferred("a")))
        assertTrue(DeviceArchiveRules.trustRank(declared("a", Confidence.MEDIUM)) > DeviceArchiveRules.trustRank(declared("a", Confidence.LOW)))
        assertEquals(0, DeviceArchiveRules.trustRank(FieldReading.unknown<String>()))
    }

    @Test fun fillWhenExistingUnknown() {
        val r = DeviceArchiveRules.mergeField("brand", FieldReading.unknown(), declared("google"), 5L)
        assertEquals("google", r.merged.value)
        assertNotNull(r.change)
        assertNull(r.conflict)
        assertTrue(r.changed)
    }

    @Test fun keepWhenIncomingUnknown() {
        val r = DeviceArchiveRules.mergeField("brand", declared("google"), FieldReading.unknown(), 5L)
        assertEquals("google", r.merged.value)
        assertFalse(r.changed)
        assertNull(r.conflict)
    }

    @Test fun keepWhenSameValue() {
        val r = DeviceArchiveRules.mergeField("brand", declared("google"), declared("google"), 5L)
        assertFalse(r.changed)
        assertNull(r.conflict)
    }

    @Test fun replaceWhenHigherTrustAndRecordHistory() {
        val r = DeviceArchiveRules.mergeField("gpuRenderer", inferred("Adreno"), measured("Mali-G78"), 7L)
        assertEquals("Mali-G78", r.merged.value)
        assertEquals(EvidenceSource.MEASURED, r.merged.source)
        assertNotNull(r.change)
        assertEquals("Adreno", r.change?.oldValue)
        assertEquals("INFERRED", r.change?.oldSource)
        assertEquals("MEASURED", r.change?.newSource)
        assertNull(r.conflict)
    }

    @Test fun conflictWhenEqualOrLowerTrust() {
        val r = DeviceArchiveRules.mergeField("brand", declared("google"), declared("Google Pixel", Confidence.MEDIUM), 9L)
        assertEquals("google", r.merged.value)
        assertNull(r.change)
        assertNotNull(r.conflict)
        assertEquals("google", r.conflict?.keptValue)
        assertEquals("Google Pixel", r.conflict?.rejectedValue)
        // 更低可信的异值同样拒收
        val lower = DeviceArchiveRules.mergeField("brand", declared("google"), declared("x", Confidence.LOW), 9L)
        assertNotNull(lower.conflict)
        assertEquals("google", lower.merged.value)
    }

    @Test fun inferredNeverUpgradedByRepetition() {
        var current = inferred("Adreno")
        repeat(10) { current = DeviceArchiveRules.mergeField("gpuFamily", current, inferred("Adreno"), 1L).merged }
        assertEquals(EvidenceSource.INFERRED, current.source)
        assertEquals(Confidence.LOW, current.confidence)
    }

    @Test fun verificationLevelFollowsObservationCountAndConflicts() {
        assertEquals(VerificationLevel.UNVERIFIED, DeviceArchiveRules.verificationLevel(0, emptyList()))
        assertEquals(VerificationLevel.SINGLE_OBSERVATION, DeviceArchiveRules.verificationLevel(1, emptyList()))
        assertEquals(VerificationLevel.REPEATED_OBSERVATION, DeviceArchiveRules.verificationLevel(2, emptyList()))
        assertEquals(VerificationLevel.REPEATED_OBSERVATION, DeviceArchiveRules.verificationLevel(9, emptyList()))
        assertEquals(
            VerificationLevel.SINGLE_OBSERVATION,
            DeviceArchiveRules.verificationLevel(3, listOf(FieldConflict("brand", "a", "b", 1L))),
        )
    }

    // ── 一致性检查 ─────────────────────────────────────────────────────────

    @Test fun consistentDocumentPasses() {
        val store = MemStore()
        DeviceArchiveRegistry(store, clockMs = { 1_000L }).recordObservation(profile())
        val issues = DeviceArchiveRules.checkDocument(store.document())
        assertTrue(issues.toString(), issues.isEmpty())
    }

    @Test fun tamperedEntryDigestIsFlagged() {
        val store = MemStore()
        DeviceArchiveRegistry(store, clockMs = { 1_000L }).recordObservation(profile())
        val doc = store.document()
        val bad = doc.copy(entries = doc.entries.map { it.copy(brand = declared("tampered")) })
        val issues = DeviceArchiveRules.checkDocument(bad)
        assertTrue(issues.any { it.detail.contains("contentDigest") })
    }

    @Test fun danglingObservationAndDuplicateIdsAreFlagged() {
        val store = MemStore()
        DeviceArchiveRegistry(store, clockMs = { 1_000L }).recordObservation(profile())
        val doc = store.document()
        val dangling = doc.observations.first().copy(entryId = "missing", observationId = "f".repeat(16))
        val issues = DeviceArchiveRules.checkDocument(doc.copy(observations = doc.observations + dangling))
        assertTrue(issues.any { it.detail.contains("不存在") })
        val dup = doc.copy(entries = doc.entries + doc.entries)
        assertTrue(DeviceArchiveRules.checkDocument(dup).any { it.detail.contains("entryId 重复") })
    }

    @Test fun weakEntryWithKnownSocFamilyIsFlagged() {
        val store = MemStore()
        val reg = DeviceArchiveRegistry(store, clockMs = { 1_000L })
        reg.recordObservation(profile(socManufacturer = null, socModel = null, hardware = null))
        val doc = store.document()
        assertEquals(IdentityStrength.WEAK, doc.entries.single().strength)
        val bad = doc.copy(entries = doc.entries.map { it.copy(socFamily = FieldReading.inferred(SocFamily.GOOGLE_TENSOR)) })
        assertTrue(DeviceArchiveRules.checkDocument(bad).any { it.detail.contains("WEAK") })
    }

    @Test fun emulatorCiObservationRequiresClue() {
        val store = MemStore()
        val reg = DeviceArchiveRegistry(store, clockMs = { 1_000L })
        reg.recordObservation(profile())
        val doc = store.document()
        val bad = doc.copy(observations = doc.observations.map { it.copy(provenance = ArchiveProvenance.EMULATOR_CI) })
        val issues = DeviceArchiveRules.checkDocument(bad)
        assertTrue(issues.any { it.detail.contains("EMULATOR_CI") })
    }
}
