package com.abyss.tools.core.device.identification

import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState

/**
 * P9 · 识别输入（N-DPR-001 0.5 技术方案 §3.3）。
 *
 * 全部是纯值：Android 侧（`:app`）负责把 `Build.*` / 本地文件 / GL / 设置 / shell 输出采集为字符串
 * 与布尔值，识别内核（[DeviceIdentifier]）只做纯函数推导——Android 触点与识别逻辑分离，识别
 * 规则可全量 JVM 单测。
 */

/** 单次读取结果：stdout 或失败人话（本地 / shell 共用；不抛异常）。 */
sealed interface ReadResult {
    data class Ok(val stdout: String) : ReadResult
    data class Fail(val reason: String) : ReadResult

    val ok: Boolean get() = this is Ok
}

/** 通道一：`Build.*` 字符串快照（全部为系统声明值；空白由采集侧归一为 null）。 */
data class BuildReadings(
    val manufacturer: String? = null,
    val model: String? = null,
    val device: String? = null,
    val product: String? = null,
    val brand: String? = null,
    val socManufacturer: String? = null,
    val socModel: String? = null,
    val hardware: String? = null,
    val board: String? = null,
    val abis: List<String> = emptyList(),
    val apiLevel: Int? = null,
    val release: String? = null,
    val buildId: String? = null,
    val display: String? = null,
    val incremental: String? = null,
    val baseOs: String? = null,
    val codename: String? = null,
    val type: String? = null,
    val tags: String? = null,
    /** 只用于模拟器线索匹配，识别结果不输出它（FR-010）。 */
    val fingerprint: String? = null,
)

/** 本地通道读数（`:app` 以 Android 实现填充；JVM 测试用假值）。 */
data class LocalReadings(
    /** `Runtime.availableProcessors()`；null = 不可用。 */
    val availableProcessors: Int? = null,
    /** GL 字符串；[glFailure] 非空表示上下文创建失败。 */
    val glVendor: String? = null,
    val glRenderer: String? = null,
    val glVersion: String? = null,
    val glFailure: String? = null,
    /** `Settings.Global.ADB_ENABLED`；null = 读取失败（原因在 failure）。 */
    val adbEnabled: Boolean? = null,
    val adbEnabledFailure: String? = null,
    val developerSettingsEnabled: Boolean? = null,
    val developerSettingsFailure: String? = null,
    /** 本地 PATH 枚举 su 结果；[suPathFailure] 非空 = 枚举异常。 */
    val suPath: String? = null,
    val suPathFailure: String? = null,
    /** 包可见性查询到的 root 管理器家族显示名（宿主经既有 RootAvailabilityProbe 换算）；null = 查询失败。 */
    val rootManagers: Set<String>? = null,
)

/**
 * 一次探测的全部原始读数。
 *
 * @param shellAvailable 特权通道是否可用（调用方按归墟状态判定；不可用时 shell 类字段应为 null）。
 * @param kernel 既有内核解析结果（[KernelResolver] 产出，多源兜底）。
 * @param securityPatch 既有安全补丁级读数（Build + getprop 交叉，FR-002）。
 * @param selinux 既有 SELinux 读数。
 * @param bootloaderLocked 既有 Bootloader 线索（取值域 {true, null}）。
 */
data class DeviceReadings(
    val build: BuildReadings = BuildReadings(),
    val shellAvailable: Boolean = false,
    val getprop: ReadResult? = null,
    val unameRelease: ReadResult? = null,
    val getenforce: ReadResult? = null,
    val cpuinfoShell: ReadResult? = null,
    val whichSu: ReadResult? = null,
    val shellId: ReadResult? = null,
    val local: LocalReadings = LocalReadings(),
    val cpuinfoLocal: ReadResult? = null,
    val kernel: FieldReading<KernelVersion> = FieldReading.unknown(note = "未探测"),
    val securityPatch: FieldReading<String> = FieldReading.unknown(note = "未探测"),
    val selinux: FieldReading<SelinuxState> = FieldReading.unknown(note = "未探测"),
    val bootloaderLocked: Boolean? = null,
    val bootloaderNote: String? = null,
    val clockMs: Long = 0L,
)
