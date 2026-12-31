package com.abyss.tools.core.device.archive

import com.abyss.tools.core.device.identification.DeviceIdentity
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.model.DeviceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 存储读取结果。 */
sealed interface StoreRead {
    data class Data(val text: String) : StoreRead
    data object Missing : StoreRead
    data class Failed(val reason: String) : StoreRead
}

/** 存储写入结果。 */
sealed interface StoreWrite {
    data object Written : StoreWrite
    data class Failed(val reason: String) : StoreWrite
}

/**
 * P10 · 设备档案存储契约（装配层落盘实现 / 测试内存实现；DC-028 §3）。
 *
 * 实现要求：`write` 须原子（临时文件 + 重命名），避免半写；`read` 的任何异常都应以 [StoreRead.Failed]
 * 返回而不是抛出（注册表对实现抛出同样兜底）；[quarantine] 把损坏文件改名保留（不删除用户数据），
 * 无文件可隔离时返回 false。
 */
interface DeviceArchiveStore {

    fun read(): StoreRead

    fun write(text: String): StoreWrite

    /** 隔离当前文件（保留证据）；返回是否成功。默认不隔离。 */
    fun quarantine(reason: String): Boolean = false
}

/** 拒收码（注册不得抛异常，一律返回人话原因）。 */
enum class ArchiveErrorCode { IDENTITY_INCOMPLETE, KEY_COLLISION, EMULATOR_CLUE_REQUIRED, READ_ONLY, CONSISTENCY_CHECK_FAILED }

/** 登记结果。 */
sealed interface ArchiveWriteResult {
    data class Recorded(val entryId: String, val change: ChangeKind) : ArchiveWriteResult
    data class Rejected(val code: ArchiveErrorCode, val reason: String) : ArchiveWriteResult
}

/**
 * P10 · 设备档案仓库内核（DC-028 §7；纯 JVM、无 Android 依赖）。
 *
 * 职责：把 P9 识别结果（`DeviceProfile`）登记为「型号档案 + 运行时观测」，提供注册 / 查询 / 更新 / 版本 /
 * 去重 / 一致性检查 / 迁移 / 损坏与读写失败处理；本地持久化经 [DeviceArchiveStore] 接口注入。
 *
 * 纪律：
 *  - 注册与装载永不抛异常——拒收以 [ArchiveWriteResult.Rejected] 返回人话原因；注入的存储 / 事件回调抛出也被兜底；
 *  - 落盘前先做一致性自检，自检不过的候选文档不写盘、不改内存态（防「写出自身校验不过的档案」）；
 *  - 推断永不升为实测：字段来源只随「更高可信读数整体替换」变化；
 *  - 权限环境只进观测层，永不写入型号档案；
 *  - 档案不参与任何放行判定。
 *
 * 线程安全：全部变更与查询在同一监视器下串行；[state] 为只读扇出。
 */
class DeviceArchiveRegistry(
    private val store: DeviceArchiveStore,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val appVersion: () -> String = { "unknown" },
    private val limits: ArchiveLimits = ArchiveLimits(),
    private val migrations: List<ArchiveMigration> = emptyList(),
    private val onEvent: (DeviceArchiveEvent) -> Unit = {},
) {

    private val lock = Any()

    /** entryId → 型号档案。 */
    private val entries = LinkedHashMap<String, DeviceArchiveEntry>()

    /** entryId → 观测（时间升序；尾部最新）。 */
    private val observations = HashMap<String, MutableList<DeviceObservation>>()

    /** 本进程已登记的内容指纹（entryId → 最近若干条指纹）：同进程同档案同内容重复登记不写盘。 */
    private val sessionFingerprints = HashMap<String, LinkedHashSet<String>>()

    private var storeRevision = 0
    private var status = StoreStatus.OK
    private var note: String? = null
    private var recordedCount = 0
    private var loaded = false

    private val _state = MutableStateFlow(DeviceArchiveState())
    val state: StateFlow<DeviceArchiveState> = _state.asStateFlow()

    // ── 装载 ───────────────────────────────────────────────────────────────

    /** 启动装载：读取 → 完整性 → 迁移 → 记录级解码 → 一致性 → 发布。重复调用按首次结果为准。 */
    fun load() = synchronized(lock) {
        if (loaded) return@synchronized
        loaded = true
        when (val r = safeRead()) {
            is StoreRead.Missing -> note = "尚无本地设备档案"
            is StoreRead.Failed -> {
                // 读取失败 → 本进程只读：未能读到既有档案时绝不以空库覆写（可能只是瞬时错误）
                status = StoreStatus.READ_FAILED
                note = "档案读取失败（${r.reason}）——本进程只读，重启应用后重试；原文件未改动"
            }
            is StoreRead.Data -> when (val d = DeviceArchiveCodec.decode(r.text, migrations)) {
                is ArchiveDecodeResult.Corrupt -> {
                    val quarantined = safeQuarantine(d.reason)
                    status = StoreStatus.CORRUPT
                    note = "档案文件损坏（${d.reason}）——" + (if (quarantined) "原文件已隔离保留" else "隔离原文件失败") + "，以空库启动"
                    emit(DeviceArchiveEvent.StoreCorrupt(d.reason, quarantined))
                }
                is ArchiveDecodeResult.TooNew -> {
                    status = StoreStatus.SCHEMA_TOO_NEW
                    note = "档案 schema v${d.foundVersion} 高于当前客户端支持的 v${d.supportedVersion}——只读，原文件保留"
                }
                is ArchiveDecodeResult.Decoded -> loadDecoded(d)
            }
        }
        emit(DeviceArchiveEvent.Loaded(status, entries.size, observations.values.sumOf { it.size }, storeRevision))
        publish()
    }

    private fun loadDecoded(d: ArchiveDecodeResult.Decoded) {
        val issues = d.rejected + DeviceArchiveRules.checkDocument(d.document, verifyDigests = false)
        val bad = issues.map { it.recordId }.toSet()
        entries.clear()
        observations.clear()
        for (e in d.document.entries) {
            if (e.entryId in bad) continue
            entries[e.entryId] = e
            observations[e.entryId] = mutableListOf()
        }
        for (o in d.document.observations) {
            if (o.observationId in bad) continue
            observations[o.entryId]?.add(o)
        }
        for (list in observations.values) list.sortBy { it.observedAtEpochMs }
        storeRevision = d.storeRevision
        note = when {
            issues.isNotEmpty() -> "${bad.size} 条记录一致性不合格，已排除出查询面"
            d.migrationsApplied.isNotEmpty() -> "档案已迁移：${d.migrationsApplied.joinToString("、")}"
            else -> null
        }
        if (issues.isNotEmpty()) emit(DeviceArchiveEvent.RecordsRejected(issues.distinct().map { "${it.recordId}：${it.detail}" }))
    }

    // ── 登记 ───────────────────────────────────────────────────────────────

    /**
     * 登记一次观测：推导识别键 → 碰撞检测 → 新建 / 更新 / 升键 → 一致性自检 → 落盘。
     * 同进程同档案同内容重复登记返回 [ChangeKind.UNCHANGED]（不写盘）。
     */
    fun recordObservation(
        profile: DeviceProfile,
        provenance: ArchiveProvenance = ArchiveProvenance.LOCAL_OBSERVED,
    ): ArchiveWriteResult = synchronized(lock) {
        if (!loaded) load()
        if (status == StoreStatus.SCHEMA_TOO_NEW || status == StoreStatus.READ_FAILED) {
            return reject(ArchiveErrorCode.READ_ONLY, note ?: "档案为只读")
        }
        if (profile.identity == DeviceIdentity.EMPTY) {
            return reject(ArchiveErrorCode.IDENTITY_INCOMPLETE, "识别结果为空（未探测或探测失败收敛），不可归档")
        }
        val identity = DeviceArchiveRules.resolveIdentity(profile)
        if (identity is ArchiveIdentity.Incomplete) {
            return reject(ArchiveErrorCode.IDENTITY_INCOMPLETE, "厂商 / 型号 / 代号缺失（${identity.missing.joinToString(" / ")}），不可归档")
        }
        if (provenance == ArchiveProvenance.EMULATOR_CI && profile.identity.boot.emulator.value != true) {
            return reject(ArchiveErrorCode.EMULATOR_CLUE_REQUIRED, "EMULATOR_CI 来源要求模拟器线索已知为真")
        }
        val now = clockMs()
        val observation = DeviceArchiveRules.buildObservation(profile, identity, provenance, now, appVersion())
        val identityEntryId = observation.entryId

        // 目标档案解析 + 碰撞检测
        val target: DeviceArchiveEntry? = when (identity) {
            is ArchiveIdentity.Full -> {
                val existing = entries[identityEntryId]
                when {
                    existing != null -> {
                        if (!DeviceArchiveRules.tupleMatches(existing, identity)) {
                            return reject(ArchiveErrorCode.KEY_COLLISION, "识别键 $identityEntryId 已被不同身份的档案占用，拒绝合并")
                        }
                        existing
                    }
                    else -> {
                        val weakId = weakEntryId(identity.manufacturer, identity.model, identity.device)
                        val weak = entries[weakId]
                        if (weak != null && weak.strength != IdentityStrength.WEAK) {
                            return reject(ArchiveErrorCode.KEY_COLLISION, "弱键 $weakId 被非弱键档案占用，拒绝合并")
                        }
                        // 三元组一致才可升键；不一致 = 键碰撞（弱键由同一三元组派生，正常不可能）
                        if (weak != null && !DeviceArchiveRules.sameTriple(weak, identity.manufacturer, identity.model, identity.device)) {
                            return reject(ArchiveErrorCode.KEY_COLLISION, "弱键 $weakId 对应不同身份的档案，拒绝升键合并")
                        }
                        weak
                    }
                }
            }
            is ArchiveIdentity.Weak -> {
                val existing = entries[identityEntryId]
                if (existing != null) {
                    if (existing.strength != IdentityStrength.WEAK ||
                        !DeviceArchiveRules.sameTriple(existing, identity.manufacturer, identity.model, identity.device)
                    ) {
                        return reject(ArchiveErrorCode.KEY_COLLISION, "弱键 $identityEntryId 已被不同身份的档案占用，拒绝合并")
                    }
                    existing
                } else {
                    // 同三元组全键档案已存在 → 观测绑定到它，不新建弱键档案
                    entries.values.firstOrNull {
                        it.strength == IdentityStrength.FULL &&
                            DeviceArchiveRules.sameTriple(it, identity.manufacturer, identity.model, identity.device)
                    }
                }
            }
            is ArchiveIdentity.Incomplete -> null
        }

        // 同进程去重：同档案同内容重复登记不写盘
        val fingerprint = DeviceArchiveCodec.observationFingerprint(
            observation,
            DeviceArchiveRules.fingerprintInput(DeviceArchiveRules.stableReadings(profile)),
        )
        val dedupKey = target?.entryId ?: identityEntryId
        if (sessionFingerprints[dedupKey]?.contains(fingerprint) == true) {
            return ArchiveWriteResult.Recorded(dedupKey, ChangeKind.UNCHANGED)
        }

        val merged = mergeEntry(target, profile, identity, provenance, now)
        val entryId = merged.entry.entryId

        // ── 候选状态（不直接改动内存态）：自检通过才应用 + 落盘 ──
        val candidateEntries = LinkedHashMap(entries)
        if (target != null && target.entryId != entryId) candidateEntries.remove(target.entryId)
        candidateEntries[entryId] = merged.entry
        val candidateObservations = HashMap(observations)
        val list = (candidateObservations[entryId] ?: mutableListOf()).toMutableList()
        if (target != null && target.entryId != entryId) {
            // 升键：旧弱键档案的观测整体重绑到新 entryId（观测 id 含归属，须随之重算）
            candidateObservations.remove(target.entryId)?.forEach { list.add(it.rebound(entryId)) }
        }
        val rebound = observation.rebound(entryId)
        list.removeAll { it.observationId == rebound.observationId } // 同毫秒同内容 = 同一事件（替换而非重复）
        list.add(rebound)
        while (list.size > limits.observationsPerEntry) {
            list.removeAt(list.indexOf(list.minByOrNull { it.observedAtEpochMs }))
        }
        candidateObservations[entryId] = list
        var evicted: DeviceArchiveEntry? = null
        while (candidateEntries.size > limits.maxEntries) {
            val victim = candidateEntries.values.filter { it.entryId != entryId }.minByOrNull { it.lastObservedAtEpochMs } ?: break
            candidateEntries.remove(victim.entryId)
            candidateObservations.remove(victim.entryId)
            if (evicted == null) evicted = victim
        }
        val candidate = DeviceArchiveDocument(
            candidateEntries.values.sortedBy { it.entryId },
            candidateObservations.values.flatten().sortedBy { it.observationId },
        )
        val issues = DeviceArchiveRules.checkDocument(candidate)
        if (issues.isNotEmpty()) {
            // 候选档案自身不一致：不写盘、不改内存态（防「写出自身校验不过的档案」）
            emit(DeviceArchiveEvent.RecordsRejected(issues.map { "${it.recordId}：${it.detail}" }))
            return reject(ArchiveErrorCode.CONSISTENCY_CHECK_FAILED, "候选档案未通过一致性自检（${issues.size} 项）：${issues.take(3).joinToString("；") { "${it.recordId} ${it.detail}" }}")
        }

        val change = when {
            target == null -> ChangeKind.CREATED
            merged.upgraded -> ChangeKind.UPGRADED_FROM_WEAK
            merged.stableChanged -> ChangeKind.STABLE_FIELDS_UPDATED
            else -> ChangeKind.OBSERVATION_APPENDED
        }

        // 应用变更
        entries.clear()
        entries.putAll(candidateEntries)
        observations.clear()
        observations.putAll(candidateObservations)
        if (target != null && target.entryId != entryId) sessionFingerprints.remove(target.entryId)
        val fingerprints = sessionFingerprints.getOrPut(entryId) { LinkedHashSet() }
        fingerprints.add(fingerprint)
        while (fingerprints.size > SESSION_FINGERPRINT_LIMIT) fingerprints.remove(fingerprints.first())
        evicted?.let {
            sessionFingerprints.remove(it.entryId)
            emit(DeviceArchiveEvent.Evicted(it.entryId))
        }
        persist(now, candidate)
        emit(DeviceArchiveEvent.Recorded(entryId, change))
        ArchiveWriteResult.Recorded(entryId, change)
    }

    private fun reject(code: ArchiveErrorCode, reason: String): ArchiveWriteResult.Rejected {
        emit(DeviceArchiveEvent.Rejected(code, reason))
        return ArchiveWriteResult.Rejected(code, reason)
    }

    private class Merged(val entry: DeviceArchiveEntry, val stableChanged: Boolean, val upgraded: Boolean)

    /** 新建或按可信序合并稳定字段；返回新档案（内容摘要已计算）。时钟回拨时末观测 / 更新时间取 max（不倒退）。 */
    private fun mergeEntry(
        target: DeviceArchiveEntry?,
        profile: DeviceProfile,
        identity: ArchiveIdentity,
        provenance: ArchiveProvenance,
        now: Long,
    ): Merged {
        val r = DeviceArchiveRules.stableReadings(profile)
        val conflicts = mutableListOf<FieldConflict>()
        val history = mutableListOf<FieldChange>()
        val replacedFields = mutableSetOf<String>()
        var changed = false

        fun <T> m(field: String, old: FieldReading<T>, incoming: FieldReading<T>): FieldReading<T> {
            val result = DeviceArchiveRules.mergeField(field, old, incoming, now)
            result.change?.let { history += it; changed = true; replacedFields += field }
            result.conflict?.let { conflicts += it }
            return result.merged
        }

        if (target == null) {
            val full = identity is ArchiveIdentity.Full
            val entry = DeviceArchiveEntry(
                entryId = identity.entryIdOf(),
                identityKey = if (full) profile.identity.identityKey else FieldReading.unknown(note = "SoC 家族未知，仅有弱键"),
                strength = if (full) IdentityStrength.FULL else IdentityStrength.WEAK,
                manufacturer = r.manufacturer, brand = r.brand, model = r.model, device = r.device, product = r.product,
                socFamily = r.socFamily, socManufacturer = r.socManufacturer, socModel = r.socModel,
                socHardware = r.socHardware, socBoard = r.socBoard, socPlatform = r.socPlatform,
                cpuArchitecture = r.cpuArchitecture, cpuImplementer = r.cpuImplementer, cpuVendorId = r.cpuVendorId,
                cpuClusterSummary = r.cpuClusterSummary, gpuFamily = r.gpuFamily, gpuVendor = r.gpuVendor, gpuRenderer = r.gpuRenderer,
                provenance = provenance,
                verification = VerificationLevel.SINGLE_OBSERVATION,
                revision = 1,
                observationCount = 1,
                firstObservedAtEpochMs = now,
                lastObservedAtEpochMs = now,
                updatedAtEpochMs = now,
            )
            return Merged(entry.copy(contentDigest = DeviceArchiveCodec.entryDigest(entry)), false, false)
        }

        val upgraded = target.strength == IdentityStrength.WEAK && identity is ArchiveIdentity.Full
        // 先逐字段合并（副作用：累计 history / conflicts / replacedFields），再派生冲突与验证级别
        val identityKey = if (upgraded) profile.identity.identityKey else m("identityKey", target.identityKey, profile.identity.identityKey)
        val manufacturer = m("manufacturer", target.manufacturer, r.manufacturer)
        val brand = m("brand", target.brand, r.brand)
        val model = m("model", target.model, r.model)
        val device = m("device", target.device, r.device)
        val product = m("product", target.product, r.product)
        val socFamily = m("socFamily", target.socFamily, r.socFamily)
        val socManufacturer = m("socManufacturer", target.socManufacturer, r.socManufacturer)
        val socModel = m("socModel", target.socModel, r.socModel)
        val socHardware = m("socHardware", target.socHardware, r.socHardware)
        val socBoard = m("socBoard", target.socBoard, r.socBoard)
        val socPlatform = m("socPlatform", target.socPlatform, r.socPlatform)
        val cpuArchitecture = m("cpuArchitecture", target.cpuArchitecture, r.cpuArchitecture)
        val cpuImplementer = m("cpuImplementer", target.cpuImplementer, r.cpuImplementer)
        val cpuVendorId = m("cpuVendorId", target.cpuVendorId, r.cpuVendorId)
        val cpuClusterSummary = m("cpuClusterSummary", target.cpuClusterSummary, r.cpuClusterSummary)
        val gpuFamily = m("gpuFamily", target.gpuFamily, r.gpuFamily)
        val gpuVendor = m("gpuVendor", target.gpuVendor, r.gpuVendor)
        val gpuRenderer = m("gpuRenderer", target.gpuRenderer, r.gpuRenderer)
        // 已被更高可信读数替换（补齐）的字段，其历史冲突随之清除；同字段同拒收值的重复冲突只记一次
        val keptConflicts = (target.fieldConflicts + conflicts)
            .filter { it.field !in replacedFields }
            .distinctBy { it.field + "|" + it.rejectedValue }
        val last = maxOf(target.lastObservedAtEpochMs, now)
        val entry = target.copy(
            entryId = if (upgraded) identity.entryIdOf() else target.entryId,
            identityKey = identityKey,
            strength = if (upgraded) IdentityStrength.FULL else target.strength,
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            device = device,
            product = product,
            socFamily = socFamily,
            socManufacturer = socManufacturer,
            socModel = socModel,
            socHardware = socHardware,
            socBoard = socBoard,
            socPlatform = socPlatform,
            cpuArchitecture = cpuArchitecture,
            cpuImplementer = cpuImplementer,
            cpuVendorId = cpuVendorId,
            cpuClusterSummary = cpuClusterSummary,
            gpuFamily = gpuFamily,
            gpuVendor = gpuVendor,
            gpuRenderer = gpuRenderer,
            verification = DeviceArchiveRules.verificationLevel(target.observationCount + 1, keptConflicts),
            revision = target.revision + (if (upgraded || changed) 1 else 0),
            observationCount = target.observationCount + 1,
            firstObservedAtEpochMs = minOf(target.firstObservedAtEpochMs, now),
            lastObservedAtEpochMs = last,
            updatedAtEpochMs = maxOf(target.updatedAtEpochMs, last),
            fieldConflicts = keptConflicts.takeLast(DeviceArchiveRules.CONFLICT_LIMIT),
            history = (target.history + history).takeLast(DeviceArchiveRules.HISTORY_LIMIT),
            supersededKeys = if (upgraded) target.supersededKeys + target.entryId else target.supersededKeys,
        )
        return Merged(entry.copy(contentDigest = DeviceArchiveCodec.entryDigest(entry)), changed, upgraded)
    }

    /** 观测重绑到新 entryId：观测 id 按新归属重算（DC-028 §6）。 */
    private fun DeviceObservation.rebound(newEntryId: String): DeviceObservation =
        if (entryId == newEntryId) this else copy(
            entryId = newEntryId,
            observationId = DeviceArchiveCodec.observationId(newEntryId, deviceDigest, observedAtEpochMs, androidBuild.apiLevel.value, provenance),
        )

    private fun ArchiveIdentity.entryIdOf(): String = when (this) {
        is ArchiveIdentity.Full -> entryId
        is ArchiveIdentity.Weak -> entryId
        is ArchiveIdentity.Incomplete -> ""
    }

    /** 落盘：文档版本 +1（仅成功写入时生效）、编码、写入；写失败只落事件（内存态保留本次更新）。 */
    private fun persist(now: Long, document: DeviceArchiveDocument) {
        val nextRevision = storeRevision + 1
        val text = DeviceArchiveCodec.encode(document, nextRevision, now)
        when (val w = safeWrite(text)) {
            is StoreWrite.Written -> {
                storeRevision = nextRevision
                recordedCount += 1
                // 损坏隔离后首次成功写入 = 档案已重建，状态回到正常
                if (status == StoreStatus.CORRUPT) {
                    status = StoreStatus.OK
                    note = null
                }
            }
            is StoreWrite.Failed -> emit(DeviceArchiveEvent.WriteFailed(w.reason))
        }
        publish()
    }

    private fun currentDocument(): DeviceArchiveDocument = DeviceArchiveDocument(
        entries = entries.values.sortedBy { it.entryId },
        observations = observations.values.flatten().sortedBy { it.observationId },
    )

    private fun publish() {
        _state.value = DeviceArchiveState(
            entries = entries.values.sortedBy { it.entryId },
            observations = observations.values.flatten().sortedBy { it.observationId },
            storeStatus = status,
            storeRevision = storeRevision,
            note = note,
            recordedCount = recordedCount,
        )
    }

    // ── 注入对象的兜底（实现抛出不得反噬注册表「永不抛异常」契约） ────────────

    private fun emit(event: DeviceArchiveEvent) {
        runCatching { onEvent(event) } // 理由：事件出口是诊断旁路，监听器抛出不得影响档案状态机
    }

    private fun safeRead(): StoreRead = try {
        store.read()
    } catch (e: Exception) {
        StoreRead.Failed(e.message ?: e.javaClass.simpleName)
    }

    private fun safeWrite(text: String): StoreWrite = try {
        store.write(text)
    } catch (e: Exception) {
        StoreWrite.Failed(e.message ?: e.javaClass.simpleName)
    }

    private fun safeQuarantine(reason: String): Boolean = try {
        store.quarantine(reason)
    } catch (e: Exception) {
        false
    }

    // ── 查询 ───────────────────────────────────────────────────────────────

    /** 查询前确保已装载（显式 [load] 之后的调用不再重复读取）。 */
    private fun ensureLoaded() {
        if (!loaded) load()
    }

    fun entries(): List<DeviceArchiveEntry> = synchronized(lock) {
        ensureLoaded()
        entries.values.sortedBy { it.entryId }
    }

    fun observations(entryId: String): List<DeviceObservation> = synchronized(lock) {
        ensureLoaded()
        observations[entryId]?.sortedByDescending { it.observedAtEpochMs }?.toList() ?: emptyList()
    }

    fun find(entryId: String): DeviceArchiveRecord? = synchronized(lock) {
        ensureLoaded()
        val e = entries[entryId] ?: return@synchronized null
        DeviceArchiveRecord(e, observations(entryId))
    }

    /** 当前设备的档案：全键 → 弱键 → null（不猜测）。 */
    fun current(profile: DeviceProfile): DeviceArchiveRecord? = synchronized(lock) {
        ensureLoaded()
        val identity = DeviceArchiveRules.resolveIdentity(profile)
        when (identity) {
            is ArchiveIdentity.Incomplete -> null
            is ArchiveIdentity.Full -> find(identity.entryId)
            is ArchiveIdentity.Weak -> find(identity.entryId) ?: entries.values
                .firstOrNull {
                    it.strength == IdentityStrength.FULL &&
                        DeviceArchiveRules.sameTriple(it, identity.manufacturer, identity.model, identity.device)
                }
                ?.let { find(it.entryId) }
        }
    }

    /** 当前内存态一致性报告（DC-028 §8）。 */
    fun validate(): ConsistencyReport = synchronized(lock) {
        ensureLoaded()
        val issues = DeviceArchiveRules.checkDocument(currentDocument(), verifyDigests = false)
        if (issues.isEmpty()) ConsistencyReport.CLEAN else ConsistencyReport(false, issues)
    }

    private companion object {
        const val SESSION_FINGERPRINT_LIMIT = 16
    }
}
