package com.abyss.tools.core.device.archive

import com.abyss.tools.core.device.compose.DeviceDigest
import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.EvidenceSource
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.GpuFamily
import com.abyss.tools.core.device.identification.IdentityKey
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.model.DeviceProfile

/** 识别结论（P10-D2）：FULL → WEAK → 不可归档。 */
sealed interface ArchiveIdentity {
    val manufacturer: String
    val model: String
    val device: String

    data class Full(
        override val manufacturer: String,
        override val model: String,
        override val device: String,
        val socFamily: SocFamily,
        val key: String,
    ) : ArchiveIdentity {
        val entryId: String get() = key
    }

    data class Weak(
        override val manufacturer: String,
        override val model: String,
        override val device: String,
    ) : ArchiveIdentity {
        val entryId: String get() = weakEntryId(manufacturer, model, device)
    }

    data class Incomplete(val missing: List<String>) : ArchiveIdentity {
        override val manufacturer: String get() = ""
        override val model: String get() = ""
        override val device: String get() = ""
    }
}

/** 弱键 entryId：`weak-` + SHA-256(norm(manufacturer)|norm(model)|norm(device)) 前 16 位（独立命名空间）。 */
fun weakEntryId(manufacturer: String, model: String, device: String): String {
    val raw = listOf(manufacturer, model, device).joinToString("|") { IdentityKey.normalize(it) }
    return "weak-" + DeviceArchiveCodec.sha256Hex(raw).take(16)
}

/**
 * P10 · 档案规则（纯函数、无 I/O；DC-028 §7）。
 *
 *  - 识别键：P9 identityKey 已知 → FULL；厂商 / 型号 / 代号已知但 SoC 家族未知 → WEAK；否则不可归档（不猜）。
 *  - 稳定字段更新：按可信序（来源 > 可信度）决定替换 / 保持；没有任何操作单独提升来源或可信度。
 *  - 一致性：条目 / 观测与重算规则逐一比对，违规即记录级排除。
 */
object DeviceArchiveRules {

    const val WEAK_PREFIX = "weak-"
    const val HISTORY_LIMIT = 32
    const val CONFLICT_LIMIT = 32

    // ── 识别键 ─────────────────────────────────────────────────────────────

    fun resolveIdentity(profile: DeviceProfile): ArchiveIdentity {
        val m = profile.manufacturer?.trim()?.takeIf { it.isNotEmpty() }
        val md = profile.model?.trim()?.takeIf { it.isNotEmpty() }
        val d = profile.device?.trim()?.takeIf { it.isNotEmpty() }
        if (m == null || md == null || d == null) {
            return ArchiveIdentity.Incomplete(
                listOfNotNull(
                    if (m == null) "manufacturer" else null,
                    if (md == null) "model" else null,
                    if (d == null) "device" else null,
                ),
            )
        }
        // 全键按三元组 + 家族重算（不信任 identity.identityKey 与扁平字段可能不一致的输入）；
        // 重算结果与 P9 识别键不一致时以重算为准——档案的自洽优先
        val family = profile.identity.soc.family.value
        val key = family?.takeIf { it != SocFamily.UNKNOWN }?.let { IdentityKey.of(m, md, d, it) }
        return if (key != null && family != null) {
            ArchiveIdentity.Full(m, md, d, family, key)
        } else {
            ArchiveIdentity.Weak(m, md, d)
        }
    }

    /** 归一化三元组比对（厂商 | 型号 | 代号；大小写 / 空白归一）。 */
    fun sameTriple(entry: DeviceArchiveEntry, manufacturer: String, model: String, device: String): Boolean =
        same(entry.manufacturer.value, manufacturer) && same(entry.model.value, model) && same(entry.device.value, device)

    /**
     * 身份元组比对（碰撞检测 / 绑定用）：FULL 额外要求 SoC 家族一致（弱键档案不满足 FULL 比对）；
     * WEAK 只比三元组（全键档案与弱键档案都可满足——弱键观测可绑定到同三元组的全键档案）。
     */
    fun tupleMatches(entry: DeviceArchiveEntry, identity: ArchiveIdentity): Boolean = when (identity) {
        is ArchiveIdentity.Full -> entry.strength == IdentityStrength.FULL &&
            sameTriple(entry, identity.manufacturer, identity.model, identity.device) &&
            entry.socFamily.value == identity.socFamily
        is ArchiveIdentity.Weak -> sameTriple(entry, identity.manufacturer, identity.model, identity.device)
        is ArchiveIdentity.Incomplete -> false
    }

    private fun same(a: String?, b: String): Boolean = a != null && IdentityKey.normalize(a) == IdentityKey.normalize(b)

    // ── 观测构建 ───────────────────────────────────────────────────────────

    fun buildObservation(
        profile: DeviceProfile,
        identity: ArchiveIdentity,
        provenance: ArchiveProvenance,
        nowMs: Long,
        appVersion: String,
    ): DeviceObservation {
        val id = profile.identity
        val digest = DeviceDigest.of(profile)
        return DeviceObservation(
            observationId = DeviceArchiveCodec.observationId(observationEntryId(identity), digest, nowMs, id.androidBuild.apiLevel.value, provenance),
            entryId = when (identity) {
                is ArchiveIdentity.Full -> identity.entryId
                is ArchiveIdentity.Weak -> identity.entryId
                is ArchiveIdentity.Incomplete -> ""
            },
            provenance = provenance,
            observedAtEpochMs = nowMs,
            appVersion = appVersion,
            deviceDigest = digest,
            emulator = id.boot.emulator,
            androidBuild = id.androidBuild,
            boot = id.boot,
            privilege = id.privilege,
            kernel = id.kernel,
            selinux = id.selinux,
            cpuCoreCount = id.cpu.coreCount,
        )
    }

    private fun observationEntryId(identity: ArchiveIdentity): String = when (identity) {
        is ArchiveIdentity.Full -> identity.entryId
        is ArchiveIdentity.Weak -> identity.entryId
        is ArchiveIdentity.Incomplete -> ""
    }

    /** 型号档案的稳定字段读数（全部来自 P9 识别结果与 Build.* 声明值）。 */
    data class StableReadings(
        val manufacturer: FieldReading<String>,
        val brand: FieldReading<String>,
        val model: FieldReading<String>,
        val device: FieldReading<String>,
        val product: FieldReading<String>,
        val socFamily: FieldReading<SocFamily>,
        val socManufacturer: FieldReading<String>,
        val socModel: FieldReading<String>,
        val socHardware: FieldReading<String>,
        val socBoard: FieldReading<String>,
        val socPlatform: FieldReading<String>,
        val cpuArchitecture: FieldReading<String>,
        val cpuImplementer: FieldReading<String>,
        val cpuVendorId: FieldReading<String>,
        val cpuClusterSummary: FieldReading<String>,
        val gpuFamily: FieldReading<GpuFamily>,
        val gpuVendor: FieldReading<String>,
        val gpuRenderer: FieldReading<String>,
    )

    fun stableReadings(profile: DeviceProfile): StableReadings {
        val id = profile.identity
        fun declared(field: String, value: String?): FieldReading<String> {
            val base = FieldReading.declaredOrUnknown(value, ReadingChannel.BUILD_API, "$field 读数缺失")
            val conflictNote = profile.fieldNotes[field]
            return if (base.isKnown && conflictNote != null) base.degraded(conflictNote) else base
        }
        return StableReadings(
            manufacturer = declared("manufacturer", profile.manufacturer),
            brand = declared("brand", profile.brand),
            model = declared("model", profile.model),
            device = declared("device", profile.device),
            product = declared("product", profile.product),
            socFamily = id.soc.family,
            socManufacturer = id.soc.manufacturer,
            socModel = id.soc.model,
            socHardware = id.soc.hardware,
            socBoard = id.soc.board,
            socPlatform = id.soc.platform,
            cpuArchitecture = id.cpu.architecture,
            cpuImplementer = id.cpu.implementer,
            cpuVendorId = id.cpu.vendorId,
            cpuClusterSummary = id.cpu.clusterSummary,
            gpuFamily = id.gpu.family,
            gpuVendor = id.gpu.vendor,
            gpuRenderer = id.gpu.renderer,
        )
    }

    /** 稳定读数的确定性文本形态（与会话去重指纹合并——稳定字段变化同样必须触发登记）。 */
    fun fingerprintInput(r: StableReadings): String = listOf(
        r.manufacturer, r.brand, r.model, r.device, r.product, r.socFamily, r.socManufacturer, r.socModel,
        r.socHardware, r.socBoard, r.socPlatform, r.cpuArchitecture, r.cpuImplementer, r.cpuVendorId,
        r.cpuClusterSummary, r.gpuFamily, r.gpuVendor, r.gpuRenderer,
    ).joinToString("|") { f -> "${f.source.name}:${f.confidence.name}:${render(f.value)}" }

    // ── 稳定字段更新（P10-D3） ─────────────────────────────────────────────

    /** 可信序：来源优先（MEASURED > DECLARED > INFERRED），再可信度；UNKNOWN 最低。 */
    fun trustRank(r: FieldReading<*>): Int {
        if (!r.isKnown) return 0
        val source = when (r.source) {
            EvidenceSource.MEASURED -> 3
            EvidenceSource.DECLARED -> 2
            EvidenceSource.INFERRED -> 1
            EvidenceSource.UNKNOWN -> 0
        }
        val conf = when (r.confidence) {
            Confidence.HIGH -> 3
            Confidence.MEDIUM -> 2
            Confidence.LOW -> 1
            Confidence.NONE -> 0
        }
        return source * 10 + conf
    }

    /** 单字段合并结果。 */
    data class FieldMerge<T>(
        val merged: FieldReading<T>,
        val change: FieldChange?,
        val conflict: FieldConflict?,
    ) {
        val changed: Boolean get() = change != null
    }

    fun <T> mergeField(field: String, old: FieldReading<T>, incoming: FieldReading<T>, nowMs: Long): FieldMerge<T> = when {
        !old.isKnown && incoming.isKnown -> FieldMerge(incoming, FieldChange(field, "", old.source.name, render(incoming.value), incoming.source.name, nowMs), null)
        !incoming.isKnown -> FieldMerge(old, null, null)
        old.value == incoming.value -> FieldMerge(old, null, null)
        trustRank(incoming) > trustRank(old) -> FieldMerge(
            incoming,
            FieldChange(field, render(old.value), old.source.name, render(incoming.value), incoming.source.name, nowMs),
            null,
        )
        else -> FieldMerge(
            old,
            null,
            FieldConflict(field, render(old.value), render(incoming.value), nowMs),
        )
    }

    fun render(value: Any?): String = when (value) {
        null -> "null"
        is Collection<*> -> value.joinToString("/")
        else -> value.toString()
    }

    /** 验证级别（P10-D4）：只描述被观测次数，不是硬件验证。 */
    fun verificationLevel(observationCount: Int, conflicts: List<FieldConflict>): VerificationLevel = when {
        observationCount <= 0 -> VerificationLevel.UNVERIFIED
        observationCount == 1 -> VerificationLevel.SINGLE_OBSERVATION
        conflicts.isEmpty() -> VerificationLevel.REPEATED_OBSERVATION
        else -> VerificationLevel.SINGLE_OBSERVATION
    }

    // ── 一致性检查（DC-028 §8 记录级排除） ────────────────────────────────

    /**
     * @param verifyDigests 是否按类型化重编码复核条目摘要。候选文档（内存态新档案）传 true；
     *        装载后的文档传 false——摘要在解码时已按原始 JSON 树复核（条目内新增未知字段不误判）。
     */
    fun checkDocument(document: DeviceArchiveDocument, verifyDigests: Boolean = true): List<ConsistencyIssue> {
        val issues = mutableListOf<ConsistencyIssue>()
        val entryIds = HashSet<String>()
        val badEntries = HashSet<String>()
        for (e in document.entries) {
            fun bad(detail: String) {
                issues += ConsistencyIssue(e.entryId, detail)
                badEntries += e.entryId
            }
            if (!entryIds.add(e.entryId)) bad("entryId 重复")
            if (e.contentDigest.isBlank()) bad("contentDigest 缺失")
            else if (verifyDigests && e.contentDigest != DeviceArchiveCodec.entryDigest(e)) bad("contentDigest 不符")
            when (e.strength) {
                IdentityStrength.FULL -> {
                    val key = IdentityKey.of(e.manufacturer.value, e.model.value, e.device.value, e.socFamily.value)
                    if (key == null || key != e.entryId) bad("FULL entryId 与字段重算不一致")
                    if (!e.identityKey.isKnown || e.identityKey.value != e.entryId) bad("FULL identityKey 应已知且等于 entryId")
                }
                IdentityStrength.WEAK -> {
                    if (e.entryId != weakEntryId(e.manufacturer.value ?: "", e.model.value ?: "", e.device.value ?: "")) bad("WEAK entryId 与字段重算不一致")
                    if (e.socFamily.isKnown || e.identityKey.isKnown) bad("WEAK 档案的 socFamily / identityKey 应为未知")
                }
            }
            if (!e.manufacturer.isKnown || !e.model.isKnown || !e.device.isKnown) bad("厂商 / 型号 / 代号必须已知")
            checkReading("manufacturer", e.manufacturer, ::bad)
            checkReading("brand", e.brand, ::bad)
            checkReading("model", e.model, ::bad)
            checkReading("device", e.device, ::bad)
            checkReading("product", e.product, ::bad)
            checkReading("socFamily", e.socFamily, ::bad)
            checkReading("socManufacturer", e.socManufacturer, ::bad)
            checkReading("socModel", e.socModel, ::bad)
            checkReading("socHardware", e.socHardware, ::bad)
            checkReading("socBoard", e.socBoard, ::bad)
            checkReading("socPlatform", e.socPlatform, ::bad)
            checkReading("cpuArchitecture", e.cpuArchitecture, ::bad)
            checkReading("cpuImplementer", e.cpuImplementer, ::bad)
            checkReading("cpuVendorId", e.cpuVendorId, ::bad)
            checkReading("cpuClusterSummary", e.cpuClusterSummary, ::bad)
            checkReading("gpuFamily", e.gpuFamily, ::bad)
            checkReading("gpuVendor", e.gpuVendor, ::bad)
            checkReading("gpuRenderer", e.gpuRenderer, ::bad)
            if (e.revision < 1) bad("revision 应 ≥ 1")
            if (e.observationCount < 0) bad("observationCount 不应为负")
            val retained = document.observations.count { it.entryId == e.entryId }
            if (e.observationCount < retained) bad("observationCount 低于保留观测数（${e.observationCount} < $retained）")
            if (e.firstObservedAtEpochMs > e.lastObservedAtEpochMs || e.lastObservedAtEpochMs > e.updatedAtEpochMs) bad("时间序异常（首 ≤ 末 ≤ 更新）")
            if (e.verification != verificationLevel(e.observationCount, e.fieldConflicts)) bad("verification 与观测计数不符")
            for (k in e.supersededKeys) {
                if (k == e.entryId) bad("supersededKeys 不得自引用")
            }
        }
        // 被并入的弱键档案不应仍然存在；同三元组的弱键与全键档案不得并存（弱键应已升键并入）
        val superseded = document.entries.flatMap { it.supersededKeys }.toSet()
        for (e in document.entries) {
            if (e.entryId in superseded) {
                issues += ConsistencyIssue(e.entryId, "已被升键并入，不应仍然存在")
                badEntries += e.entryId
            }
            if (e.strength == IdentityStrength.WEAK && e.entryId !in badEntries) {
                val fullSibling = document.entries.any { o ->
                    o !== e && o.strength == IdentityStrength.FULL && o.entryId !in badEntries &&
                        sameTriple(e, o.manufacturer.value ?: "", o.model.value ?: "", o.device.value ?: "")
                }
                if (fullSibling) {
                    issues += ConsistencyIssue(e.entryId, "同三元组全键档案已存在，弱键档案应已升键并入")
                    badEntries += e.entryId
                }
            }
        }
        val observationIds = HashSet<String>()
        for (o in document.observations) {
            fun bad(detail: String) {
                issues += ConsistencyIssue(o.observationId, detail)
            }
            // 观测层读数同样遵守来源钳制（DC-028 §4 对每个字段生效）
            checkReading("emulator", o.emulator, ::bad)
            checkReading("apiLevel", o.androidBuild.apiLevel, ::bad)
            checkReading("release", o.androidBuild.release, ::bad)
            checkReading("buildType", o.androidBuild.type, ::bad)
            checkReading("buildTags", o.androidBuild.tags, ::bad)
            checkReading("securityPatch", o.androidBuild.securityPatch, ::bad)
            checkReading("verifiedBootState", o.boot.verifiedBootState, ::bad)
            checkReading("bootloaderLocked", o.boot.bootloaderLocked, ::bad)
            checkReading("debuggable", o.boot.debuggable, ::bad)
            checkReading("emulatorClue", o.boot.emulator, ::bad)
            checkReading("adbEnabled", o.privilege.adbEnabled, ::bad)
            checkReading("suPath", o.privilege.suPath, ::bad)
            checkReading("rootManagerFamilies", o.privilege.rootManagerFamilies, ::bad)
            checkReading("shellIdentity", o.privilege.shellIdentity, ::bad)
            checkReading("kernel", o.kernel, ::bad)
            checkReading("selinux", o.selinux, ::bad)
            checkReading("cpuCoreCount", o.cpuCoreCount, ::bad)
            if (!observationIds.add(o.observationId)) bad("observationId 重复")
            if (o.entryId !in entryIds || o.entryId in badEntries) bad("引用的档案不存在或已排除：${o.entryId}")
            val expected = DeviceArchiveCodec.observationId(o.entryId, o.deviceDigest, o.observedAtEpochMs, o.androidBuild.apiLevel.value, o.provenance)
            if (expected != o.observationId) bad("observationId 重算不一致")
            if (o.provenance == ArchiveProvenance.EMULATOR_CI && o.emulator.value != true) bad("EMULATOR_CI 观测要求模拟器线索为真")
        }
        return issues
    }

    private fun checkReading(field: String, r: FieldReading<*>, bad: (String) -> Unit) {
        if (r.source == EvidenceSource.UNKNOWN && r.confidence != Confidence.NONE) bad("$field：UNKNOWN 可信度应为 NONE")
        if (r.source != EvidenceSource.UNKNOWN && r.confidence == Confidence.NONE) bad("$field：已知读数可信度不应为 NONE")
        if ((r.source == EvidenceSource.DECLARED || r.source == EvidenceSource.INFERRED) && r.confidence == Confidence.HIGH) {
            bad("$field：${r.source.name} 不得为 HIGH")
        }
    }
}
