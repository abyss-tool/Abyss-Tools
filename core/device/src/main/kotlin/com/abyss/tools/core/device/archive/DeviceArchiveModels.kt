package com.abyss.tools.core.device.archive

import com.abyss.tools.core.device.identification.AndroidBuildIdentity
import com.abyss.tools.core.device.identification.BootEnvironment
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.GpuFamily
import com.abyss.tools.core.device.identification.PrivilegeEnvironment
import com.abyss.tools.core.device.identification.SocFamily
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import kotlinx.serialization.Serializable

/**
 * P10 · 设备档案模型（DC-028 abyss-device-archive-v1；N-DPR-001 0.7）。
 *
 * 两层分离（P10-D1）：
 *  - [DeviceArchiveEntry] 型号档案：跨 OTA、跨同型号个体稳定的维度（识别键 / 厂商 / 型号 / 代号 / SoC / CPU / GPU 家族）；
 *  - [DeviceObservation] 运行时观测：随系统更新 / 用户设置 / 会话变化的维度（Android 版本与构建 / 启动环境 / 权限环境 / 内核）。
 *
 * 纪律：权限环境只存在于观测层——动态状态永不固化为型号永久属性；每个字段都是 P9 [FieldReading]
 * （值 + 来源 + 通道 + 可信度 + 证据），缺失即 UNKNOWN，不猜默认值；档案不参与任何放行判定。
 */

/** 档案来源（P10-D5）。 */
@Serializable
enum class ArchiveProvenance {
    /** 本机观测（普通进程一律此值——含用户自己的模拟器，我们无法区分，如实标注）。 */
    LOCAL_OBSERVED,

    /** CI 仪器化用例在模拟器上的观测；注册时强制要求模拟器线索已知为真。 */
    EMULATOR_CI,
}

/** 识别键强度（P10-D2）。 */
@Serializable
enum class IdentityStrength {
    /** 厂商 | 型号 | 代号 | SoC 家族四维全部已知（= P9 identityKey）。 */
    FULL,

    /** 厂商 | 型号 | 代号已知，SoC 家族未知（独立命名空间 `weak-`，全键到达时升键并入）。 */
    WEAK,
}

/** 验证级别（P10-D4）：只描述「被观测过几次」，不是「硬件已验证」。 */
@Serializable
enum class VerificationLevel { UNVERIFIED, SINGLE_OBSERVATION, REPEATED_OBSERVATION }

/** 字段异值冲突：新读数可信序不高于现值时被拒收的记录（防覆盖，P10-D3）。 */
@Serializable
data class FieldConflict(
    val field: String,
    val keptValue: String,
    val rejectedValue: String,
    val atEpochMs: Long,
)

/** 字段替换历史：更高可信读数取代旧值时可追溯（推断永不单独升级，只有整体替换）。 */
@Serializable
data class FieldChange(
    val field: String,
    val oldValue: String,
    val oldSource: String,
    val newValue: String,
    val newSource: String,
    val atEpochMs: Long,
)

/** 型号档案（稳定层）。 */
@Serializable
data class DeviceArchiveEntry(
    /** FULL = identityKey；WEAK = `weak-` + SHA-256(manufacturer|model|device) 前 16 位。 */
    val entryId: String,
    val identityKey: FieldReading<String>,
    val strength: IdentityStrength,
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
    /** 首条观测的来源。 */
    val provenance: ArchiveProvenance,
    val verification: VerificationLevel,
    /** 内容版本：稳定字段变化或升键时 +1。 */
    val revision: Int,
    /** 历累计数（含已淘汰观测）。 */
    val observationCount: Int,
    val firstObservedAtEpochMs: Long,
    val lastObservedAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val fieldConflicts: List<FieldConflict> = emptyList(),
    val history: List<FieldChange> = emptyList(),
    /** 升键并入的弱键 entryId。 */
    val supersededKeys: List<String> = emptyList(),
    /** 其余字段规范 JSON 的 SHA-256（记录级完整性）。 */
    val contentDigest: String = "",
)

/** 运行时观测（易变层）。 */
@Serializable
data class DeviceObservation(
    /** SHA-256(deviceDigest|observedAtEpochMs|apiLevel|provenance) 前 16 位。 */
    val observationId: String,
    val entryId: String,
    val provenance: ArchiveProvenance,
    val observedAtEpochMs: Long,
    val appVersion: String,
    /** `DeviceDigest.of(profile)`：执行记录联动摘要；不持久化完整构建指纹。 */
    val deviceDigest: String,
    val emulator: FieldReading<Boolean>,
    val androidBuild: AndroidBuildIdentity,
    val boot: BootEnvironment,
    val privilege: PrivilegeEnvironment,
    val kernel: FieldReading<KernelVersion>,
    val selinux: FieldReading<SelinuxState>,
    val cpuCoreCount: FieldReading<Int>,
)

/** 查询视图：型号档案 + 其观测（最新在前）。 */
data class DeviceArchiveRecord(
    val entry: DeviceArchiveEntry,
    val observations: List<DeviceObservation>,
)

/** 登记产生的变化类型。 */
enum class ChangeKind { CREATED, OBSERVATION_APPENDED, STABLE_FIELDS_UPDATED, UPGRADED_FROM_WEAK, UNCHANGED }

/** 拒收码（注册不得抛异常，一律返回人话原因）。 */
enum class ArchiveErrorCode { IDENTITY_INCOMPLETE, KEY_COLLISION, EMULATOR_CLUE_REQUIRED, READ_ONLY }

/** 登记结果。 */
sealed interface ArchiveWriteResult {
    data class Recorded(val entryId: String, val change: ChangeKind) : ArchiveWriteResult
    data class Rejected(val code: ArchiveErrorCode, val reason: String) : ArchiveWriteResult
}

/** 存储状态（UI 明示）。 */
enum class StoreStatus {
    /** 正常（含「记录级排除后可用」——问题已落事件）。 */
    OK,

    /** 读取失败：内存态可用，写入照常尝试。 */
    READ_FAILED,

    /** 文件损坏：已隔离原文件、空库启动、可写。 */
    CORRUPT,

    /** 文件 schema 高于当前客户端：只读、原样保留。 */
    SCHEMA_TOO_NEW,
}

/** 档案仓库快照。 */
data class DeviceArchiveState(
    val entries: List<DeviceArchiveEntry> = emptyList(),
    val observations: List<DeviceObservation> = emptyList(),
    val storeStatus: StoreStatus = StoreStatus.OK,
    val storeRevision: Int = 0,
    val note: String? = null,
    /** 本会话登记计数（成功写入次数，含新建 / 更新）。 */
    val recordedCount: Int = 0,
) {
    val readOnly: Boolean get() = storeStatus == StoreStatus.SCHEMA_TOO_NEW
}

/** 诊断事件出口（不含档案内容全文）。 */
sealed interface DeviceArchiveEvent {
    data class Loaded(val status: StoreStatus, val entries: Int, val observations: Int, val revision: Int) : DeviceArchiveEvent
    data class StoreCorrupt(val reason: String, val quarantined: Boolean) : DeviceArchiveEvent
    data class RecordsRejected(val issues: List<String>) : DeviceArchiveEvent
    data class Recorded(val entryId: String, val change: ChangeKind) : DeviceArchiveEvent
    data class Rejected(val code: ArchiveErrorCode, val reason: String) : DeviceArchiveEvent
    data class WriteFailed(val reason: String) : DeviceArchiveEvent
    data class Evicted(val entryId: String) : DeviceArchiveEvent
}

/** 容量上限（防膨胀；保留最新）。 */
data class ArchiveLimits(
    val maxEntries: Int = 64,
    val observationsPerEntry: Int = 8,
) {
    init {
        require(maxEntries >= 1 && observationsPerEntry >= 1) { "容量上限必须为正" }
    }
}

/** 一致性问题。 */
data class ConsistencyIssue(val recordId: String, val detail: String)

/** 一致性报告。 */
data class ConsistencyReport(val ok: Boolean, val issues: List<ConsistencyIssue>) {
    companion object {
        val CLEAN = ConsistencyReport(true, emptyList())
    }
}
