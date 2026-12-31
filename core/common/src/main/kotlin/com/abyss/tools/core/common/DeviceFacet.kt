package com.abyss.tools.core.common

/**
 * 设备环境读数在统一权限快照里的展示 facet（N-DPR-001 §5 快照并入方式，ARC-011
 * FR-004 同款纪律；P3 批次）。
 *
 * 为什么放在 `core:common`：[PrivilegeSnapshot] 住在 `core:common` 且不能依赖
 * `:core:device`（纯 JVM 边界单向），因此这里只保留展示所需的值类型（字符串形态），
 * 由 app 侧从 `DeviceRepository` 的 `DeviceProfile` 映射进来——与 [NexusFacet]
 * 同构的「facet 即值类型 + 宿主映射」模式。
 *
 * 判定纪律：本 facet **不参与**功能放行——放行仍唯一走 [PrivilegeSnapshot.allows]；
 * 它只决定仪表盘 / 权限中心 / 诊断文本如何描述设备这一路读数。`bootloaderLocked`
 * 是系统属性读数推断（线索），非硬件证明，同样不参与任何判定（N-DPR-001 FR-005
 * 澄清句）。
 */
data class DeviceFacet(
    /** 是否已探测（false = 探测未发生或失败收敛）。 */
    val probed: Boolean = false,
    /** 概览人话（「厂商 机型 · Android xx」）。 */
    val summary: String = "",
    /** 特权通道是否可用（false 时特权字段为读数缺失 + 降级说明）。 */
    val privilegedChannelAvailable: Boolean = false,
    /** 特权字段降级人话（null = 无降级；如「需授权后可读」）。 */
    val channelNote: String? = null,
    /** 内核版本（null = 读数缺失）。 */
    val kernelVersion: String? = null,
    /** 安全补丁级 YYYY-MM-DD（null = 读数缺失）。 */
    val securityPatch: String? = null,
    /** SELinux 状态（ENFORCING / PERMISSIVE / DISABLED / UNKNOWN）。 */
    val selinux: String = "UNKNOWN",
    /** Bootloader 线索（null = 不可判；仅展示）。 */
    val bootloaderLocked: Boolean? = null,
    /** 读数冲突 / 坏行计数的人话汇总（空 = 无异常）。 */
    val readingNotes: List<String> = emptyList(),
    val probedAtEpochMs: Long = 0L,
    /**
     * P9 识别摘要（N-DPR-001 0.5 FR-012；全部默认值——既有构造零改动）。只放展示用的
     * 字符串 / 布尔，完整证据来源见 `DeviceProfile.identity`；null = 未知（不猜）。
     */
    val socFamily: String? = null,
    val cpuCores: Int? = null,
    val gpuRenderer: String? = null,
    val buildType: String? = null,
    val verifiedBootState: String = "UNKNOWN",
    val adbEnabled: Boolean? = null,
    /** 模拟器线索（null = 未发现线索，不代表一定不是）。 */
    val emulatorClue: Boolean? = null,
    val identityKey: String? = null,
    val identityConfidence: String = "UNKNOWN",
) {
    companion object {
        val UNPROBED: DeviceFacet = DeviceFacet()
    }
}
