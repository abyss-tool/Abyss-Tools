package com.abyss.tools.core.device.model

import kotlinx.serialization.Serializable

/**
 * U1 · 设备身份与基础信息模型（N-DPR-001 §3 FR-001 / §4）。
 *
 * 设备侧 null = 读数缺失（fail-closed，不可判）；与档案侧「显式通配 null」语义严格区分
 * （N-DCP-001 FR-004 null 双语义）。
 */
@Serializable
data class KernelVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val raw: String,
)

@Serializable
enum class SelinuxState { ENFORCING, PERMISSIVE, DISABLED, UNKNOWN }

data class DeviceProfile(
    val manufacturer: String?,
    val model: String?,
    val device: String?,
    val product: String?,
    val brand: String?,
    val socManufacturer: String?,
    val socModel: String?,
    val abis: List<String>,
    val apiLevel: Int, // 非空：本地通道 Build.VERSION.SDK_INT 恒可读（QA-015 C-006）
    val releaseVersion: String?,
    val fingerprint: String?,
    val kernelVersion: KernelVersion?,
    val securityPatch: String?, // YYYY-MM-DD 或 null
    val selinux: SelinuxState,
    // null = 读数缺失·不可判；P2-A 取值域 {true, null}（P1 裁决 P2A-D-9：不产出 false）；
    // 纯展示线索（系统属性读数推断），不参与任何权限判定。
    val bootloaderLocked: Boolean?,
    val probedAtEpochMs: Long,
    // 人话：每字段来源通道 / 降级原因（FR-002 / QA-015 B-002）。
    val fieldNotes: Map<String, String>,
    /**
     * P9 统一识别结果（N-DPR-001 0.5 FR-012）：每个字段带证据来源 / 通道 / 可信度。
     * 默认 EMPTY——既有构造方（裁决器测试 / 失败收敛路径）零改动；只作展示、诊断与兼容性裁决输入
     * （P10-B v2 维度，可信度不足即不可判定），不参与放行。
     */
    val identity: com.abyss.tools.core.device.identification.DeviceIdentity = com.abyss.tools.core.device.identification.DeviceIdentity.EMPTY,
)

/**
 * 探测接口：:app 实现（P3 装配批）；入参显式、失败保守。
 * P3 起 `suspend`——通道二（特权 shell `getprop` / `getenforce` / `uname -r`）经
 * `ShellGateway.exec` 挂起执行（N-DPR-001 0.4 §4 接口同步）；探测只读不取权，
 * `shellAvailable` 由调用方（`DeviceRepository`）按归墟状态判定后传入。
 */
interface DeviceProbe {
    suspend fun probe(shellAvailable: Boolean): DeviceProfile
}
