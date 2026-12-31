package com.abyss.tools.core.device.archive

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
 * 实现要求：`write` 须原子（临时文件 + 重命名），避免半写；`read` 的任何异常都以 [StoreRead.Failed]
 * 返回而不是抛出；[quarantine] 把损坏文件改名保留（不删除用户数据），无文件可隔离时返回 false。
 */
interface DeviceArchiveStore {

    fun read(): StoreRead

    fun write(text: String): StoreWrite

    /** 隔离当前文件（保留证据）；返回是否成功。默认不隔离。 */
    fun quarantine(reason: String): Boolean = false
}

/**
 * P10 · 设备档案仓库内核（DC-028 §7；纯 JVM、无 Android 依赖）。
 *
 * 职责：把 P9 识别结果（`DeviceProfile`）登记为「型号档案 + 运行时观测」，提供注册 / 查询 / 更新 / 版本 /
 * 去重 / 一致性检查 / 迁移 / 损坏与读写失败处理；本地持久化经 [DeviceArchiveStore] 接口注入。
 *
 * 纪律：
 *  - 注册永不抛异常——一切拒收以 [ArchiveWriteResult.Rejected] 返回人话原因；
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

    /** entryId → 型号档案（插入序仅用于确定性落盘；落盘前按 entryId 排序）。 */
    private val entries = LinkedHashMap<String, DeviceArchiveEntry>()

    /** entryId → 观测（时间升序；尾部最新）。 */
    private val observations = HashMap<String, MutableList<DeviceObservation>>()

    /** 本进程已登记的内容指纹（entryId → fingerprint）：同进程同内容重复登记不写盘。 */
    private val sessionFingerprints = HashMap<String, String>()

    private var storeRevision = 0
    private var status = StoreStatus.OK
    private var note: String? = null
    private var recordedCount = 0
    private var loaded = false

    private val _state = MutableStateFlow(DeviceArchiveState())
    val state: StateFlow<DeviceArchiveState> = _state.asStateFlow()

    /** 启动装载：读取 → 完整性 → 迁移 → 一致性 → 发布。重复调用按首次结果为准（不重复落事件）。 */
    fun load() = synchronized(lock) {
        if (loaded) return@synchronized
        loaded = true
        when (val r = store.read()) {
            is StoreRead.Missing -> note = "尚无本地设备档案"
            is StoreRead.Failed -> {
                status = StoreStatus.READ_FAILED
                note = "档案读取失败（${r.reason}）——本进程内存态可用"
            }
            is StoreRead.Data -> when (val d = DeviceArchiveCodec.decode(r.text, migrations)) {
                is ArchiveDecodeResult.Corrupt -> {
                    val quarantined = store.quarantine(d.reason)
                    status = StoreStatus.CORRUPT
                    note = "档案文件损坏（${d.reason}）——" + (if (quarantined) "原文件已隔离保留" else "隔离原文件失败") + "，以空库启动"
                    onEvent(DeviceArchiveEvent.StoreCorrupt(d.reason, quarantined))
                }
                is ArchiveDecodeResult.TooNew -> {
                    status = StoreStatus.SCHEMA_TOO_NEW
                    note = "档案 schema v${d.foundVersion} 高于当前客户端支持的 v${d.supportedVersion}——只读，原文件保留"
                }
                is ArchiveDecodeResult.Decoded -> {
                    val issues = DeviceArchiveRules.checkDocument(d.document)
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
                    note = if (issues.isEmpty()) {
                        if (d.migrationsApplied.isEmpty()) null else "档案已迁移：${d.migrationsApplied.joinToString("、")}"
                    } else {
                        "${issues.size} 条记录一致性不合格，已排除出查询面"
                    }
                    if (issues.isNotEmpty()) onEvent(DeviceArchiveEvent.RecordsRejected(issues.map { "${it.recordId}：${it.detail}" }))
                }
            }
        }
        onEvent(DeviceArchiveEvent.Loaded(status, entries.size, observations.values.sumOf { it.size }, storeRevision))
        publish()
    }

    /**
     * 登记一次观测：推导识别键 → 碰撞检测 → 新建 / 更新 / 升键 → 追加观测 → 一致性自检 → 落盘。
     * 同进程同档案同内容重复登记返回 [ChangeKind.UNCHANGED]（不写盘）。
     */
    fun recordObservation(
        profile: DeviceProfile,
        provenance: ArchiveProvenance = ArchiveProvenance.LOCAL_OBSERVED,
    ): ArchiveWriteResult = synchronized(lock) {
        if (!loaded) load()
        if (status == StoreStatus.SCHEMA_TOO_NEW) {
            return reject(ArchiveErrorCode.READ_ONLY, note ?: "档案为只读")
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
                            return reject(ArchiveErrorCode.KEY_COLLISION, "识别键 ${identityEntryId} 已被不同身份的档案占用，拒绝合并")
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
        if (sessionFingerprints[dedupKey] == fingerprint) {
            return ArchiveWriteResult.Recorded(dedupKey, ChangeKind.UNCHANGED)
        }

        val merged = mergeEntry(target, profile, identity, provenance, now)
        val entryId = merged.entry.entryId
        val change = when {
            target == null -> ChangeKind.CREATED
            merged.upgraded -> ChangeKind.UPGRADED_FROM_WEAK
            merged.stableChanged -> ChangeKind.STABLE_FIELDS_UPDATED
            else -> ChangeKind.OBSERVATION_APPENDED
        }

        // 应用变更（升键时旧弱键档案让位，观测整体重绑）
        if (target != null && target.entryId != entryId) {
            entries.remove(target.entryId)
            sessionFingerprints.remove(target.entryId)
        }
        entries[entryId] = merged.entry
        val list = observations[entryId] ?: mutableListOf()
        if (target != null && target.entryId != entryId) {
            // 升键：旧弱键档案的观测整体重绑到新 entryId
            observations.remove(target.entryId)?.forEach { list.add(it.copy(entryId = entryId)) }
        }
        observations[entryId] = list
        list.add(observation.copy(entryId = entryId))
        while (list.size > limits.observationsPerEntry) list.removeAt(0)
        sessionFingerprints[entryId] = fingerprint
        evictOverflow(entryId)
        persist(now)
        onEvent(DeviceArchiveEvent.Recorded(entryId, change))
        ArchiveWriteResult.Recorded(entryId, change)
    }

    private fun reject(code: ArchiveErrorCode, reason: String): ArchiveWriteResult.Rejected {
        onEvent(DeviceArchiveEvent.Rejected(code, reason))
        return ArchiveWriteResult.Rejected(code, reason)
    }

    private class Merged(val entry: DeviceArchiveEntry, val stableChanged: Boolean, val upgraded: Boolean)

    /** 新建或按可信序合并稳定字段；返回新档案（内容摘要已计算）。 */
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
        var changed = false

        fun <T> m(field: String, old: FieldReading<T>, incoming: FieldReading<T>): FieldReading<T> {
            val result = DeviceArchiveRules.mergeField(field, old, incoming, now)
            result.change?.let { history += it; changed = true }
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
        val entry = target.copy(
            entryId = if (upgraded) identity.entryIdOf() else target.entryId,
            identityKey = if (upgraded) profile.identity.identityKey else m("identityKey", target.identityKey, profile.identity.identityKey),
            strength = if (upgraded) IdentityStrength.FULL else target.strength,
            manufacturer = m("manufacturer", target.manufacturer, r.manufacturer),
            brand = m("brand", target.brand, r.brand),
            model = m("model", target.model, r.model),
            device = m("device", target.device, r.device),
            product = m("product", target.product, r.product),
            socFamily = m("socFamily", target.socFamily, r.socFamily),
            socManufacturer = m("socManufacturer", target.socManufacturer, r.socManufacturer),
            socModel = m("socModel", target.socModel, r.socModel),
            socHardware = m("socHardware", target.socHardware, r.socHardware),
            socBoard = m("socBoard", target.socBoard, r.socBoard),
            socPlatform = m("socPlatform", target.socPlatform, r.socPlatform),
            cpuArchitecture = m("cpuArchitecture", target.cpuArchitecture, r.cpuArchitecture),
            cpuImplementer = m("cpuImplementer", target.cpuImplementer, r.cpuImplementer),
            cpuVendorId = m("cpuVendorId", target.cpuVendorId, r.cpuVendorId),
            cpuClusterSummary = m("cpuClusterSummary", target.cpuClusterSummary, r.cpuClusterSummary),
            gpuFamily = m("gpuFamily", target.gpuFamily, r.gpuFamily),
            gpuVendor = m("gpuVendor", target.gpuVendor, r.gpuVendor),
            gpuRenderer = m("gpuRenderer", target.gpuRenderer, r.gpuRenderer),
            verification = DeviceArchiveRules.verificationLevel(target.observationCount + 1, target.fieldConflicts + conflicts),
            revision = target.revision + (if (upgraded || changed) 1 else 0),
            observationCount = target.observationCount + 1,
            lastObservedAtEpochMs = now,
            updatedAtEpochMs = now,
            fieldConflicts = (target.fieldConflicts + conflicts).takeLast(DeviceArchiveRules.CONFLICT_LIMIT),
            history = (target.history + history).takeLast(DeviceArchiveRules.HISTORY_LIMIT),
            supersededKeys = if (upgraded) target.supersededKeys + target.entryId else target.supersededKeys,
        )
        return Merged(entry.copy(contentDigest = DeviceArchiveCodec.entryDigest(entry)), changed, upgraded)
    }

    private fun ArchiveIdentity.entryIdOf(): String = when (this) {
        is ArchiveIdentity.Full -> entryId
        is ArchiveIdentity.Weak -> entryId
        is ArchiveIdentity.Incomplete -> ""
    }

    /** 容量上限：淘汰最久未观测的档案（不含刚登记的）。 */
    private fun evictOverflow(keep: String) {
        while (entries.size > limits.maxEntries) {
            val victim = entries.values.filter { it.entryId != keep }.minByOrNull { it.lastObservedAtEpochMs } ?: break
            entries.remove(victim.entryId)
            observations.remove(victim.entryId)
            sessionFingerprints.remove(victim.entryId)
            onEvent(DeviceArchiveEvent.Evicted(victim.entryId))
        }
    }

    /** 落盘：文档版本 +1、编码、写入；写失败只落事件（内存态保留本次更新）。 */
    private fun persist(now: Long) {
        storeRevision += 1
        val document = currentDocument()
        val text = DeviceArchiveCodec.encode(document, storeRevision, now)
        when (val w = store.write(text)) {
            is StoreWrite.Written -> recordedCount += 1
            is StoreWrite.Failed -> onEvent(DeviceArchiveEvent.WriteFailed(w.reason))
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
        val issues = DeviceArchiveRules.checkDocument(currentDocument())
        if (issues.isEmpty()) ConsistencyReport.CLEAN else ConsistencyReport(false, issues)
    }
}
