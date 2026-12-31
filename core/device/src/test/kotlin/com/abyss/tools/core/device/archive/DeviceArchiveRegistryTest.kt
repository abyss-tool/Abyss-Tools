package com.abyss.tools.core.device.archive

import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.model.DeviceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P10 · 档案仓库场景矩阵（授权书 §三.6；DC-028 §7 / §8）：完整信息 / 缺失 / 冲突 / 重复注册 / 键碰撞 /
 * 更新 / 迁移 / 损坏 / 读写失败 / UNKNOWN / 可信度变化 / Android 版本与厂商差异。
 */
class DeviceArchiveRegistryTest {

    private var now = 1_000L
    private fun tick(ms: Long = 60_000L): Long = now.also { now += ms }
    private fun registry(store: MemStore, limits: ArchiveLimits = ArchiveLimits()) =
        DeviceArchiveRegistry(store, clockMs = { now }, appVersion = { "0.12.185" }, limits = limits)

    private fun rejected(r: ArchiveWriteResult): ArchiveWriteResult.Rejected {
        assertTrue("应为拒收，实际 $r", r is ArchiveWriteResult.Rejected)
        return r as ArchiveWriteResult.Rejected
    }

    private fun recorded(r: ArchiveWriteResult): ArchiveWriteResult.Recorded {
        assertTrue("应已登记，实际 $r", r is ArchiveWriteResult.Recorded)
        return r as ArchiveWriteResult.Recorded
    }

    // ── 完整信息 ───────────────────────────────────────────────────────────

    @Test fun completeInfoCreatesFullEntryWithObservation() {
        val store = MemStore()
        val events = mutableListOf<DeviceArchiveEvent>()
        val reg = DeviceArchiveRegistry(store, clockMs = { tick() }, appVersion = { "0.12.185" }, onEvent = { events += it })
        reg.load()
        val r = recorded(reg.recordObservation(device()))
        assertEquals(ChangeKind.CREATED, r.change)
        val entry = reg.find(r.entryId)!!.entry
        assertEquals(IdentityStrength.FULL, entry.strength)
        assertEquals("Google", entry.manufacturer.value)
        assertEquals("google", entry.brand.value)
        assertEquals("Pixel 8", entry.model.value)
        assertEquals("shiba", entry.device.value)
        assertEquals(EvidenceSource.DECLARED, entry.manufacturer.source)
        assertEquals(EvidenceSource.INFERRED, entry.socFamily.source)
        assertEquals(EvidenceSource.MEASURED, entry.gpuRenderer.source)
        assertEquals(VerificationLevel.SINGLE_OBSERVATION, entry.verification)
        assertEquals(1, entry.revision)
        assertEquals(1, entry.observationCount)
        assertEquals("0.12.185", reg.observations(r.entryId).single().appVersion)
        assertEquals(1, events.count { it is DeviceArchiveEvent.Loaded })
        assertTrue(events.any { it is DeviceArchiveEvent.Recorded })
        assertEquals(1, store.writes)
        assertTrue(reg.validate().ok)
    }

    @Test fun volatileFactsLiveOnlyInObservations() {
        val store = MemStore()
        val reg = registry(store)
        val id = recorded(reg.recordObservation(device(suPath = "/system/bin/su", adbEnabled = true))).entryId
        val text = store.text!!
        // 权限环境 / Android 版本 / 启动环境只在观测层；完整构建指纹不落盘
        val doc = store.document()
        val json = kotlinx.serialization.json.Json
        val entryJson = json.encodeToString(DeviceArchiveEntry.serializer(), doc.entries.single())
        val observationJson = json.encodeToString(DeviceObservation.serializer(), doc.observations.single())
        for (key in listOf("suPath", "adbEnabled", "androidBuild", "boot", "privilege", "kernel", "selinux")) {
            assertFalse("型号档案不得含易变字段 $key", entryJson.contains("\"$key\""))
            assertTrue("观测应含 $key", observationJson.contains("\"$key\""))
        }
        assertFalse(text.contains("UQ1A.240105.002/11223344"))
        assertFalse(text.contains("\"fingerprint\""))
        assertEquals("/system/bin/su", reg.observations(id).single().privilege.suPath.value)
        assertEquals(EvidenceSource.MEASURED, reg.observations(id).single().privilege.suPath.source)
    }

    @Test fun emptyIdentityIsRejectedNotArchived() {
        val reg = registry(MemStore())
        val bare = device().copy(identity = com.abyss.tools.core.device.identification.DeviceIdentity.EMPTY)
        assertEquals(ArchiveErrorCode.IDENTITY_INCOMPLETE, rejected(reg.recordObservation(bare)).code)
        assertTrue(reg.entries().isEmpty())
    }

    @Test fun backwardsClockNeverProducesInconsistentEntry() {
        val store = MemStore()
        val reg = registry(store)
        val id = recorded(reg.recordObservation(device(api = 34))).entryId
        now -= 600_000 // 时钟回拨 10 分钟
        recorded(reg.recordObservation(device(api = 33)))
        val entry = reg.find(id)!!.entry
        assertTrue(entry.lastObservedAtEpochMs >= entry.firstObservedAtEpochMs)
        assertTrue(entry.updatedAtEpochMs >= entry.lastObservedAtEpochMs)
        assertTrue(reg.validate().toString(), reg.validate().ok)
        val reloaded = registry(store).also { it.load() }
        assertTrue(reloaded.validate().toString(), reloaded.validate().ok)
        assertEquals(2, reloaded.observations(id).size)
    }

    @Test fun badIntegerFieldIsCorruptNotException() {
        val store = MemStore(text = """{"schema":"abyss-device-archive-v1","schemaVersion":99999999999,"storeRevision":1,"updatedAtEpochMs":1,"digest":"00","document":{"entries":[],"observations":[]}}""")
        val reg = registry(store)
        reg.load()
        assertEquals(StoreStatus.CORRUPT, reg.state.value.storeStatus)
        assertTrue(reg.state.value.note!!.contains("schemaVersion"))
    }

    @Test fun oneBadRecordDoesNotPoisonTheWholeFile() {
        val store = MemStore()
        val reg = registry(store)
        val keep = recorded(reg.recordObservation(device())).entryId
        recorded(reg.recordObservation(device(model = "Pixel 8 Pro", device = "husong")))
        // 篡改第二条的 strength 为未知枚举，并重算信封摘要（模拟旧客户端 / 外部工具写入的坏记录）
        val json = kotlinx.serialization.json.Json
        val tree = json.parseToJsonElement(store.text!!) as kotlinx.serialization.json.JsonObject
        val doc = tree["document"]!! as kotlinx.serialization.json.JsonObject
        val tampered = (doc["entries"]!! as kotlinx.serialization.json.JsonArray).mapIndexed { i, el ->
            val o = el as kotlinx.serialization.json.JsonObject
            if (i == 1) kotlinx.serialization.json.JsonObject(o + ("strength" to kotlinx.serialization.json.JsonPrimitive("MEDIUM"))) else o
        }
        val newDoc = kotlinx.serialization.json.JsonObject(doc + ("entries" to kotlinx.serialization.json.JsonArray(tampered)))
        val newDigest = DeviceArchiveCodec.sha256Hex(json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), newDoc))
        store.text = json.encodeToString(
            kotlinx.serialization.json.JsonObject.serializer(),
            kotlinx.serialization.json.JsonObject(tree + mapOf("document" to newDoc, "digest" to kotlinx.serialization.json.JsonPrimitive(newDigest))),
        )
        val events = mutableListOf<DeviceArchiveEvent>()
        val reloaded = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { events += it })
        reloaded.load()
        assertEquals(StoreStatus.OK, reloaded.state.value.storeStatus)
        assertNotNull(reloaded.find(keep))
        assertEquals(1, reloaded.entries().size)
        assertTrue(events.any { it is DeviceArchiveEvent.RecordsRejected })
    }

    @Test fun unknownFieldInsideEntryKeepsEntryLoadable() {
        val store = MemStore()
        val id = recorded(registry(store).recordObservation(device())).entryId
        val json = kotlinx.serialization.json.Json
        val tree = json.parseToJsonElement(store.text!!) as kotlinx.serialization.json.JsonObject
        val doc = tree["document"]!! as kotlinx.serialization.json.JsonObject
        val entries = (doc["entries"]!! as kotlinx.serialization.json.JsonArray).map { el ->
            val o = el as kotlinx.serialization.json.JsonObject
            // 新客户端在条目内新增字段并重算其记录摘要——旧客户端按原始树复核，不得误判损坏
            val extended = kotlinx.serialization.json.JsonObject(o + ("futureField" to kotlinx.serialization.json.JsonPrimitive(1)))
            val digestInput = kotlinx.serialization.json.JsonObject(extended + ("contentDigest" to kotlinx.serialization.json.JsonPrimitive("")))
            val digest = DeviceArchiveCodec.sha256Hex(json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), digestInput))
            kotlinx.serialization.json.JsonObject(extended + ("contentDigest" to kotlinx.serialization.json.JsonPrimitive(digest)))
        }
        val newDoc = kotlinx.serialization.json.JsonObject(doc + ("entries" to kotlinx.serialization.json.JsonArray(entries)))
        val newDigest = DeviceArchiveCodec.sha256Hex(json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), newDoc))
        val newTree = kotlinx.serialization.json.JsonObject(tree + mapOf("document" to newDoc, "digest" to kotlinx.serialization.json.JsonPrimitive(newDigest)))
        store.text = json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), newTree)
        val reloaded = registry(store)
        assertNotNull(reloaded.find(id))
        assertTrue(reloaded.validate().toString(), reloaded.validate().ok)
    }

    @Test fun sameMillisecondObservationsReplaceInsteadOfDuplicating() {
        val store = MemStore()
        val reg = registry(store)
        val id = recorded(reg.recordObservation(device(api = 34))).entryId
        recorded(reg.recordObservation(device(api = 34, adbEnabled = false))) // 同 now、同 API、同设备摘要 → 同 observationId；内容（adbEnabled）不同
        assertEquals(1, reg.observations(id).size)
        assertEquals(false, reg.observations(id).single().privilege.adbEnabled.value)
        assertTrue(registry(store).also { it.load() }.validate().ok)
    }

    @Test fun populatedNestedReadingsRoundTrip() {
        val store = MemStore()
        val reg = registry(store)
        val id = recorded(reg.recordObservation(device(suPath = "/system/bin/su"))).entryId
        val before = reg.observations(id).single()
        val after = registry(store).also { it.load() }.observations(id).single()
        assertEquals(before, after)
        assertEquals("/system/bin/su", after.privilege.suPath.value)
        assertEquals(true, after.privilege.adbEnabled.value)
        assertEquals(9, after.cpuCoreCount.value)
        assertEquals(1, store.document().observations.size)
    }

    @Test fun dedupSurvivesInterleavedRegistrations() {
        val store = MemStore()
        val reg = registry(store)
        val a = recorded(reg.recordObservation(device()))
        val b = recorded(reg.recordObservation(device(manufacturer = "Samsung", model = "SM-S918B", device = "dm3q", socManufacturer = "Samsung", socModel = "s5e9925", hardware = "s5e9925")))
        tick()
        val a2 = recorded(reg.recordObservation(device()))
        assertEquals(ChangeKind.UNCHANGED, a2.change)
        assertEquals(2, store.writes)
        assertEquals(1, reg.observations(a.entryId).size)
        assertNotNull(reg.find(b.entryId))
    }

    @Test fun injectedCallbacksAndStoreExceptionsNeverEscape() {
        val store = MemStore()
        val reg = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { error("listener bug") })
        reg.load()
        val r = recorded(reg.recordObservation(device()))
        assertNotNull(reg.find(r.entryId))
        val throwing = object : DeviceArchiveStore {
            override fun read(): StoreRead = throw IllegalStateException("read bug")
            override fun write(text: String): StoreWrite = throw IllegalStateException("write bug")
        }
        val reg2 = DeviceArchiveRegistry(throwing, clockMs = { now })
        reg2.load()
        assertEquals(StoreStatus.READ_FAILED, reg2.state.value.storeStatus)
        assertEquals(ArchiveErrorCode.READ_ONLY, rejected(reg2.recordObservation(device())).code)
    }

    @Test fun conflictsClearWhenHigherTrustReadingResolvesField() {
        val reg = registry(MemStore())
        val conflictNote = mapOf("brand" to "与系统属性读数不一致")
        val id = recorded(reg.recordObservation(device(brand = "google", fieldNotes = conflictNote))).entryId
        // 更低可信（LOW）的异值 → 冲突记录
        tick()
        recorded(reg.recordObservation(device(brand = "google-other", fieldNotes = conflictNote)))
        assertEquals(1, reg.find(id)!!.entry.fieldConflicts.size)
        // 同字段同拒收值重复出现 → 不重复记录
        tick()
        recorded(reg.recordObservation(device(brand = "google-other", fieldNotes = conflictNote)))
        assertEquals(1, reg.find(id)!!.entry.fieldConflicts.size)
        // 更高可信读数（MEDIUM）替换该字段 → 冲突清空、历史留痕
        tick()
        recorded(reg.recordObservation(device(brand = "Google Pixel")))
        val entry = reg.find(id)!!.entry
        assertEquals("Google Pixel", entry.brand.value)
        assertTrue(entry.fieldConflicts.isEmpty())
        assertEquals(1, entry.history.count { it.field == "brand" && it.newValue == "Google Pixel" })
        assertEquals(VerificationLevel.REPEATED_OBSERVATION, entry.verification)
    }

    @Test fun socFamilyUnknownCreatesWeakEntry() {
        val reg = registry(MemStore())
        val r = recorded(reg.recordObservation(device(socManufacturer = null, socModel = null, hardware = null)))
        assertTrue(r.entryId.startsWith("weak-"))
        val entry = reg.find(r.entryId)!!.entry
        assertEquals(IdentityStrength.WEAK, entry.strength)
        assertFalse(entry.identityKey.isKnown)
        assertFalse(entry.socFamily.isKnown)
        assertTrue(reg.validate().ok)
    }

    @Test fun missingIdentityDimensionsAreRejectedNotGuessed() {
        val store = MemStore()
        val reg = registry(store)
        val r = rejected(reg.recordObservation(device(manufacturer = null)))
        assertEquals(ArchiveErrorCode.IDENTITY_INCOMPLETE, r.code)
        assertTrue(r.reason.contains("manufacturer"))
        assertTrue(reg.entries().isEmpty())
        assertEquals(0, store.writes)
        // 探测失败收敛路径（identity EMPTY、apiLevel 0、字段全空）同样不可归档
        val failed = DeviceProfile(
            manufacturer = null, model = null, device = null, product = null, brand = null, socManufacturer = null,
            socModel = null, abis = emptyList(), apiLevel = 0, releaseVersion = null, fingerprint = null,
            kernelVersion = null, securityPatch = null, selinux = com.abyss.tools.core.device.model.SelinuxState.UNKNOWN,
            bootloaderLocked = null, probedAtEpochMs = 0L, fieldNotes = mapOf("probe" to "探测失败"),
        )
        assertEquals(ArchiveErrorCode.IDENTITY_INCOMPLETE, rejected(reg.recordObservation(failed)).code)
    }

    @Test fun unknownReadingsStayUnknownWithReasons() {
        val reg = registry(MemStore())
        val id = recorded(reg.recordObservation(device(glRenderer = null, glVendor = null, socModel = null))).entryId
        val entry = reg.find(id)!!.entry
        assertFalse(entry.gpuRenderer.isKnown)
        assertEquals(EvidenceSource.UNKNOWN, entry.gpuRenderer.source)
        assertFalse(entry.socModel.isKnown)
        assertFalse("未知读数不得带值", entry.gpuRenderer.value != null)
    }

    // ── 冲突 ───────────────────────────────────────────────────────────────

    @Test fun equalTrustConflictKeepsExistingAndRecordsConflict() {
        val reg = registry(MemStore())
        val id = recorded(reg.recordObservation(device(brand = "google"))).entryId
        val r = recorded(reg.recordObservation(device(brand = "google-pixel")))
        assertEquals(ChangeKind.OBSERVATION_APPENDED, r.change)
        val entry = reg.find(id)!!.entry
        assertEquals("google", entry.brand.value)
        assertEquals(1, entry.fieldConflicts.size)
        assertEquals("brand", entry.fieldConflicts.single().field)
        assertEquals("google-pixel", entry.fieldConflicts.single().rejectedValue)
        assertEquals(1, entry.revision)
        assertEquals(VerificationLevel.SINGLE_OBSERVATION, entry.verification)
        assertEquals(2, entry.observationCount)
    }

    @Test fun higherTrustReadingReplacesAndKeepsHistory() {
        val store = MemStore()
        val reg = registry(store)
        // 首次观测：manufacturer 与系统属性读数冲突 → 降级 LOW；第二次无冲突 → MEDIUM 同值（保持）；
        // 第三次 brand 由冲突（LOW）→ 无冲突（MEDIUM）且值不同 → 替换 + 历史
        val id = recorded(reg.recordObservation(device(brand = "google", fieldNotes = mapOf("brand" to "与系统属性读数不一致")))).entryId
        assertEquals(Confidence.LOW, reg.find(id)!!.entry.brand.confidence)
        tick()
        recorded(reg.recordObservation(device(brand = "google", fieldNotes = mapOf("brand" to "与系统属性读数不一致"))))
        tick()
        recorded(reg.recordObservation(device(brand = "Google Pixel")))
        val entry = reg.find(id)!!.entry
        assertEquals("Google Pixel", entry.brand.value)
        assertEquals(Confidence.MEDIUM, entry.brand.confidence)
        assertEquals(1, entry.history.size)
        assertEquals("google", entry.history.single().oldValue)
        assertTrue(entry.fieldConflicts.isEmpty())
        assertEquals(2, entry.revision)
    }

    // ── 相同设备重复注册 ───────────────────────────────────────────────────

    @Test fun duplicateRegistrationInSameProcessIsIdempotent() {
        val store = MemStore()
        val reg = registry(store)
        val first = recorded(reg.recordObservation(device()))
        repeat(5) {
            val again = recorded(reg.recordObservation(device()))
            assertEquals(ChangeKind.UNCHANGED, again.change)
            assertEquals(first.entryId, again.entryId)
        }
        assertEquals(1, reg.entries().size)
        assertEquals(1, reg.observations(first.entryId).size)
        assertEquals(1, store.writes)
    }

    @Test fun sameDeviceRegisteredByFreshRegistryAppendsObservation() {
        val store = MemStore()
        val id = recorded(registry(store).recordObservation(device())).entryId
        tick()
        val second = recorded(registry(store).recordObservation(device()))
        assertEquals(id, second.entryId)
        assertEquals(ChangeKind.OBSERVATION_APPENDED, second.change)
        val entry = registry(store).find(id)!!.entry
        assertEquals(1, entry.revision)
        assertEquals(2, entry.observationCount)
        assertEquals(VerificationLevel.REPEATED_OBSERVATION, entry.verification)
        assertEquals(2, store.writes)
    }

    // ── 识别键碰撞 ─────────────────────────────────────────────────────────

    @Test fun entryWhoseIdentityWasAlteredIsExcludedOnLoadInsteadOfMerging() {
        val store = MemStore()
        recorded(registry(store).recordObservation(device()))
        // 外部改动：同 entryId 但型号被改——摘要重算也过不了「entryId 与字段重算一致」检查
        val doc = store.document()
        val forged = doc.entries.single().let { it.copy(model = it.model.copy(value = "Pixel 9")) }
            .let { it.copy(contentDigest = DeviceArchiveCodec.entryDigest(it)) }
        store.text = DeviceArchiveCodec.encode(DeviceArchiveDocument(listOf(forged), doc.observations), 9, now)
        val events = mutableListOf<DeviceArchiveEvent>()
        val reg = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { events += it })
        reg.load()
        assertTrue(reg.entries().isEmpty())
        assertTrue(events.any { it is DeviceArchiveEvent.RecordsRejected })
        // 身份元组比对：同键不同身份 → 不匹配（注册表的 KEY_COLLISION 分支据此拒收）
        val full = DeviceArchiveRules.resolveIdentity(device()) as ArchiveIdentity.Full
        assertFalse(DeviceArchiveRules.tupleMatches(forged, full))
        assertTrue(DeviceArchiveRules.tupleMatches(doc.entries.single(), full))
    }

    @Test fun differentDevicesNeverMerge() {
        val reg = registry(MemStore())
        val a = recorded(reg.recordObservation(device())).entryId
        val b = recorded(reg.recordObservation(device(model = "Pixel 8 Pro", device = "husong"))).entryId
        val c = recorded(reg.recordObservation(device(manufacturer = "Samsung", model = "SM-S918B", device = "dm3q", socManufacturer = "Samsung", socModel = "s5e9925", hardware = "s5e9925"))).entryId
        assertEquals(3, reg.entries().size)
        assertTrue(a != b && b != c && a != c)
    }

    // ── 升键 ───────────────────────────────────────────────────────────────

    @Test fun fullKeyObservationUpgradesWeakEntryOfSameTriple() {
        val store = MemStore()
        val reg = registry(store)
        val weak = recorded(reg.recordObservation(device(socManufacturer = null, socModel = null, hardware = null))).entryId
        assertEquals(IdentityStrength.WEAK, reg.find(weak)!!.entry.strength)
        assertTrue(weak.startsWith("weak-"))
        now += 60_000
        val full = recorded(reg.recordObservation(device()))
        assertEquals(ChangeKind.UPGRADED_FROM_WEAK, full.change)
        assertFalse(full.entryId.startsWith("weak-"))
        assertNull(reg.find(weak))
        val entry = reg.find(full.entryId)!!.entry
        assertEquals(IdentityStrength.FULL, entry.strength)
        assertEquals(listOf(weak), entry.supersededKeys)
        assertEquals(2, entry.observationCount)
        assertEquals(2, reg.observations(full.entryId).size)
        assertEquals(VerificationLevel.REPEATED_OBSERVATION, entry.verification)
        assertTrue(reg.validate().toString(), reg.validate().ok)
        // 升键后旧弱键不再占据命名空间
        assertEquals(1, reg.entries().size)
    }

    @Test fun weakObservationBindsToExistingFullEntry() {
        val reg = registry(MemStore())
        val full = recorded(reg.recordObservation(device())).entryId
        now += 60_000
        val r = recorded(reg.recordObservation(device(socManufacturer = null, socModel = null, hardware = null)))
        assertEquals(full, r.entryId)
        assertEquals(1, reg.entries().size)
        assertEquals(IdentityStrength.FULL, reg.find(full)!!.entry.strength)
        assertEquals(2, reg.observations(full).size)
    }

    // ── 档案更新 / Android 版本与厂商差异 ─────────────────────────────────

    @Test fun otaKeepsEntryAndAppendsObservationWithNewAndroidVersion() {
        val store = MemStore()
        val reg = registry(store)
        val id = recorded(reg.recordObservation(device(api = 34, release = "14"))).entryId
        now += 86_400_000
        val r = recorded(reg.recordObservation(device(api = 35, release = "15", buildId = "AP1A.240505.005")))
        assertEquals(id, r.entryId)
        assertEquals(ChangeKind.OBSERVATION_APPENDED, r.change)
        val entry = reg.find(id)!!.entry
        assertEquals(1, entry.revision)
        assertEquals(2, entry.observationCount)
        val obs = reg.observations(id)
        assertEquals(35, obs[0].androidBuild.apiLevel.value)
        assertEquals(34, obs[1].androidBuild.apiLevel.value)
        assertEquals("15", obs[0].androidBuild.release.value)
    }

    @Test fun sameModelDifferentSocFamilyIsDifferentEntry() {
        val reg = registry(MemStore())
        val tensor = recorded(reg.recordObservation(device())).entryId
        // 同厂商 / 型号 / 代号但 SoC 家族不同（型号级变体）：键含家族 → 两条档案，不误合并
        val qcom = recorded(
            reg.recordObservation(device(socManufacturer = "Qualcomm", socModel = "SM8550", hardware = "qcom")),
        ).entryId
        assertTrue(tensor != qcom)
        assertEquals(2, reg.entries().size)
    }

    // ── 来源约束 ───────────────────────────────────────────────────────────

    @Test fun emulatorCiProvenanceRequiresEmulatorClue() {
        val reg = registry(MemStore())
        assertEquals(ArchiveErrorCode.EMULATOR_CLUE_REQUIRED, rejected(reg.recordObservation(device(), ArchiveProvenance.EMULATOR_CI)).code)
        val ok = recorded(reg.recordObservation(device(emulatorClue = true), ArchiveProvenance.EMULATOR_CI))
        assertEquals(ArchiveProvenance.EMULATOR_CI, reg.observations(ok.entryId).single().provenance)
        assertEquals(ArchiveProvenance.EMULATOR_CI, reg.find(ok.entryId)!!.entry.provenance)
        assertTrue(reg.validate().ok)
    }

    // ── 损坏 / 读写失败 / 新 schema ────────────────────────────────────────

    @Test fun corruptFileIsQuarantinedAndRegistryStartsEmptyWritable() {
        val store = MemStore(text = "not json at all")
        val events = mutableListOf<DeviceArchiveEvent>()
        val reg = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { events += it })
        reg.load()
        assertEquals(StoreStatus.CORRUPT, reg.state.value.storeStatus)
        assertNotNull(store.quarantined)
        assertEquals("not json at all", store.quarantined!!.first)
        assertTrue(events.any { it is DeviceArchiveEvent.StoreCorrupt })
        val r = recorded(reg.recordObservation(device()))
        assertEquals(1, reg.entries().size)
        assertEquals(1, store.writes)
        // 隔离后新文件可正常回读
        assertEquals(r.entryId, registry(store).also { it.load() }.find(r.entryId)?.entry?.entryId)
    }

    @Test fun tamperedDigestIsTreatedAsCorrupt() {
        val store = MemStore()
        registry(store).recordObservation(device())
        store.text = store.text!!.replace("\"digest\":\"", "\"digest\":\"0")
        val reg = registry(store)
        reg.load()
        assertEquals(StoreStatus.CORRUPT, reg.state.value.storeStatus)
        assertTrue(reg.entries().isEmpty())
        assertNotNull(store.quarantined)
    }

    @Test fun newerSchemaIsReadOnlyAndNeverOverwritten() {
        val store = MemStore(text = javaClass.classLoader!!.getResourceAsStream("device-archive/too-new.json")!!.readBytes().decodeToString())
        val original = store.text
        val reg = registry(store)
        reg.load()
        assertEquals(StoreStatus.SCHEMA_TOO_NEW, reg.state.value.storeStatus)
        assertTrue(reg.state.value.readOnly)
        val r = rejected(reg.recordObservation(device()))
        assertEquals(ArchiveErrorCode.READ_ONLY, r.code)
        assertEquals(0, store.writes)
        assertEquals(original, store.text)
        assertNull(store.quarantined)
    }

    @Test fun readFailureMakesRegistryReadOnlyWithoutOverwriting() {
        val store = MemStore(text = "existing", failRead = "EIO")
        val reg = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { mutableListOf<DeviceArchiveEvent>() })
        reg.load()
        assertEquals(StoreStatus.READ_FAILED, reg.state.value.storeStatus)
        assertTrue(reg.state.value.readOnly)
        val r = rejected(reg.recordObservation(device()))
        assertEquals(ArchiveErrorCode.READ_ONLY, r.code)
        assertEquals(0, store.writes)
        assertEquals("existing", store.text)
        assertNull(store.quarantined)
    }

    @Test fun writeFailureKeepsMemoryUpdateAndEmitsEvent() {
        val store = MemStore(failWrite = "ENOSPC")
        val events = mutableListOf<DeviceArchiveEvent>()
        val reg = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { events += it })
        val r = recorded(reg.recordObservation(device()))
        assertEquals(1, reg.entries().size)
        assertNotNull(reg.find(r.entryId))
        assertTrue(events.any { it is DeviceArchiveEvent.WriteFailed && it.reason == "ENOSPC" })
        assertEquals(0, reg.state.value.recordedCount)
    }

    @Test fun inconsistentRecordsAreExcludedOnLoad() {
        val store = MemStore()
        val reg = registry(store)
        val id = recorded(reg.recordObservation(device())).entryId
        // 构造：悬空观测 + 一条被改过且摘要不符的档案（信封摘要重算 → 走记录级排除）
        val doc = store.document()
        val dangling = doc.observations.single().copy(observationId = "d".repeat(16), entryId = "ghost")
        val badEntry = doc.entries.single().let { it.copy(revision = 0) }
        store.text = DeviceArchiveCodec.encode(DeviceArchiveDocument(listOf(badEntry), listOf(dangling)), 5, now)
        val events = mutableListOf<DeviceArchiveEvent>()
        val reloaded = DeviceArchiveRegistry(store, clockMs = { now }, onEvent = { events += it })
        reloaded.load()
        assertEquals(StoreStatus.OK, reloaded.state.value.storeStatus)
        assertTrue(reloaded.entries().isEmpty())
        assertTrue(reloaded.state.value.note!!.contains("一致性"))
        assertTrue(events.any { it is DeviceArchiveEvent.RecordsRejected })
        assertTrue(reloaded.validate().ok)
        // 排除后仍可写：新观测落盘时不携带被排除记录
        val fresh = recorded(reloaded.recordObservation(device()))
        assertEquals(fresh.entryId, id)
        assertTrue(registry(store).also { it.load() }.validate().ok)
    }

    // ── 容量 ───────────────────────────────────────────────────────────────

    @Test fun observationsPerEntryAreTrimmedToLimitAndCounted() {
        val store = MemStore()
        val reg = registry(store, limits = ArchiveLimits(observationsPerEntry = 2))
        val id = recorded(reg.recordObservation(device(api = 30))).entryId
        for (api in 31..35) {
            tick()
            recorded(reg.recordObservation(device(api = api)))
        }
        assertEquals(2, reg.observations(id).size)
        assertEquals(35, reg.observations(id)[0].androidBuild.apiLevel.value)
        assertEquals(6, reg.find(id)!!.entry.observationCount)
    }

    @Test fun entriesBeyondLimitEvictLeastRecentlyObserved() {
        val store = MemStore()
        val events = mutableListOf<DeviceArchiveEvent>()
        val reg2 = DeviceArchiveRegistry(store, clockMs = { now }, limits = ArchiveLimits(maxEntries = 2), onEvent = { events += it })
        recorded(reg2.recordObservation(device(model = "A", device = "a")))
        recorded(reg2.recordObservation(device(model = "B", device = "b")))
        recorded(reg2.recordObservation(device(model = "C", device = "c")))
        assertEquals(2, reg2.entries().size)
        assertTrue(reg2.entries().none { it.model.value == "A" })
        assertTrue(events.any { it is DeviceArchiveEvent.Evicted })
        assertTrue(reg2.validate().ok)
    }
}

