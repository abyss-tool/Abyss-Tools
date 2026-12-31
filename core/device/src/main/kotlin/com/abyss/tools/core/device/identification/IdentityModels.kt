package com.abyss.tools.core.device.identification

import kotlinx.serialization.Serializable
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState

/**
 * P9 · 统一设备识别结果（N-DPR-001 0.5 FR-012 / FR-013）。
 *
 * 每个字段都是 [FieldReading]：值 + 证据来源 + 读取通道 + 可信度 + 证据 + 人话备注。
 * 本类型随 [com.abyss.tools.core.device.model.DeviceProfile.identity] 一次探测产出，
 * **只作展示、诊断与兼容性裁决输入**（P10-B）——不参与 `PrivilegeSnapshot.allows()` 放行判定（FR-015）。
 */
data class DeviceIdentity(
    val soc: SocIdentity,
    val cpu: CpuIdentity,
    val gpu: GpuIdentity,
    val androidBuild: AndroidBuildIdentity,
    val boot: BootEnvironment,
    val privilege: PrivilegeEnvironment,
    /** 内核版本（复用既有 DeviceProfile.kernelVersion 语义，多源兜底见 KernelResolver）。 */
    val kernel: FieldReading<KernelVersion>,
    /** SELinux 状态（既有 getenforce 读数）。 */
    val selinux: FieldReading<SelinuxState>,
    /** 稳定识别键（FR-014）：跨 OTA 稳定维度的 SHA-256 前 16 位；任一维度未知 → UNKNOWN。 */
    val identityKey: FieldReading<String>,
    val identifiedAtEpochMs: Long,
) {
    companion object {
        val EMPTY: DeviceIdentity = DeviceIdentity(
            soc = SocIdentity.EMPTY,
            cpu = CpuIdentity.EMPTY,
            gpu = GpuIdentity.EMPTY,
            androidBuild = AndroidBuildIdentity.EMPTY,
            boot = BootEnvironment.EMPTY,
            privilege = PrivilegeEnvironment.EMPTY,
            kernel = FieldReading.unknown(),
            selinux = FieldReading.unknown(note = "未探测"),
            identityKey = FieldReading.unknown(note = "未探测"),
            identifiedAtEpochMs = 0L,
        )
    }
}

// ── SoC ─────────────────────────────────────────────────────────────────────

@Serializable
enum class SocFamily(val displayName: String) {
    QUALCOMM_SNAPDRAGON("Qualcomm Snapdragon"),
    MEDIATEK("MediaTek"),
    SAMSUNG_EXYNOS("Samsung Exynos"),
    GOOGLE_TENSOR("Google Tensor"),
    HISILICON_KIRIN("HiSilicon Kirin"),
    UNISOC("Unisoc"),
    AMLOGIC("Amlogic"),
    ROCKCHIP("Rockchip"),
    INTEL("Intel"),
    VIRTUAL("虚拟平台（模拟器）"),
    OTHER("其他"),
    UNKNOWN("未知"),
}

@Serializable
data class SocIdentity(
    val manufacturer: FieldReading<String>,
    val model: FieldReading<String>,
    val hardware: FieldReading<String>,
    val board: FieldReading<String>,
    val platform: FieldReading<String>,
    val family: FieldReading<SocFamily>,
) {
    companion object {
        val EMPTY = SocIdentity(
            manufacturer = FieldReading.unknown(note = "未探测"),
            model = FieldReading.unknown(note = "未探测"),
            hardware = FieldReading.unknown(note = "未探测"),
            board = FieldReading.unknown(note = "未探测"),
            platform = FieldReading.unknown(note = "未探测"),
            family = FieldReading.unknown(note = "未探测"),
        )
    }
}

// ── CPU ─────────────────────────────────────────────────────────────────────

/** 一个 CPU 簇：同一（implementer, part）的核心数。 */
@Serializable
data class CpuPart(val implementer: String?, val partCode: String?, val count: Int)

@Serializable
data class CpuIdentity(
    val coreCount: FieldReading<Int>,
    val architecture: FieldReading<String>,
    val implementer: FieldReading<String>,
    val vendorId: FieldReading<String>,
    val clusterSummary: FieldReading<String>,
    val coreNames: FieldReading<List<String>>,
    val description: FieldReading<String>,
) {
    companion object {
        val EMPTY = CpuIdentity(
            coreCount = FieldReading.unknown(note = "未探测"),
            architecture = FieldReading.unknown(note = "未探测"),
            implementer = FieldReading.unknown(note = "未探测"),
            vendorId = FieldReading.unknown(note = "未探测"),
            clusterSummary = FieldReading.unknown(note = "未探测"),
            coreNames = FieldReading.unknown(note = "未探测"),
            description = FieldReading.unknown(note = "未探测"),
        )
    }
}

// ── GPU ─────────────────────────────────────────────────────────────────────

@Serializable
enum class GpuFamily(val displayName: String) {
    ADRENO("Adreno"),
    MALI("Mali"),
    POWERVR("PowerVR"),
    XCLIPSE("Xclipse"),
    TEGRA("Tegra"),
    INTEL("Intel"),
    VIVANTE("Vivante"),
    SOFTWARE_TRANSLATOR("软件渲染 / 翻译层"),
    OTHER("其他"),
    UNKNOWN("未知"),
}

@Serializable
data class GpuIdentity(
    val vendor: FieldReading<String>,
    val renderer: FieldReading<String>,
    val version: FieldReading<String>,
    val family: FieldReading<GpuFamily>,
) {
    companion object {
        val EMPTY = GpuIdentity(
            vendor = FieldReading.unknown(note = "未探测"),
            renderer = FieldReading.unknown(note = "未探测"),
            version = FieldReading.unknown(note = "未探测"),
            family = FieldReading.unknown(note = "未探测"),
        )
    }
}

// ── Android 构建 ────────────────────────────────────────────────────────────

@Serializable
enum class BuildType(val displayName: String) { USER("user"), USERDEBUG("userdebug"), ENG("eng"), UNKNOWN("未知") }

@Serializable
enum class BuildTags(val displayName: String) {
    RELEASE_KEYS("release-keys"),
    TEST_KEYS("test-keys"),
    OTHER("其他签名标签"),
    UNKNOWN("未知"),
}

@Serializable
data class AndroidBuildIdentity(
    val apiLevel: FieldReading<Int>,
    val release: FieldReading<String>,
    val codename: FieldReading<String>,
    val buildId: FieldReading<String>,
    val display: FieldReading<String>,
    val incremental: FieldReading<String>,
    val baseOs: FieldReading<String>,
    val type: FieldReading<BuildType>,
    val tags: FieldReading<BuildTags>,
    val securityPatch: FieldReading<String>,
    val trebleEnabled: FieldReading<Boolean>,
) {
    companion object {
        val EMPTY = AndroidBuildIdentity(
            apiLevel = FieldReading.unknown(note = "未探测"),
            release = FieldReading.unknown(note = "未探测"),
            codename = FieldReading.unknown(note = "未探测"),
            buildId = FieldReading.unknown(note = "未探测"),
            display = FieldReading.unknown(note = "未探测"),
            incremental = FieldReading.unknown(note = "未探测"),
            baseOs = FieldReading.unknown(note = "未探测"),
            type = FieldReading.unknown(note = "未探测"),
            tags = FieldReading.unknown(note = "未探测"),
            securityPatch = FieldReading.unknown(note = "未探测"),
            trebleEnabled = FieldReading.unknown(note = "未探测"),
        )
    }
}

// ── 启动环境 ────────────────────────────────────────────────────────────────

/** Android verified boot 状态（ro.boot.verifiedbootstate）。 */
@Serializable
enum class VerifiedBootState(val displayName: String) {
    GREEN("green"),
    YELLOW("yellow"),
    ORANGE("orange"),
    RED("red"),
    UNKNOWN("未知"),
}

@Serializable
data class BootEnvironment(
    val verifiedBootState: FieldReading<VerifiedBootState>,
    val vbmetaDeviceState: FieldReading<String>,
    val verityMode: FieldReading<String>,
    /** 既有线索语义（取值域 {true, null}），INFERRED；不是硬件证明。 */
    val bootloaderLocked: FieldReading<Boolean>,
    val debuggable: FieldReading<Boolean>,
    val secure: FieldReading<Boolean>,
    val adbSecure: FieldReading<Boolean>,
    /** 模拟器线索（INFERRED，多线索）。 */
    val emulator: FieldReading<Boolean>,
) {
    companion object {
        val EMPTY = BootEnvironment(
            verifiedBootState = FieldReading.unknown(note = "未探测"),
            vbmetaDeviceState = FieldReading.unknown(note = "未探测"),
            verityMode = FieldReading.unknown(note = "未探测"),
            bootloaderLocked = FieldReading.unknown(note = "未探测"),
            debuggable = FieldReading.unknown(note = "未探测"),
            secure = FieldReading.unknown(note = "未探测"),
            adbSecure = FieldReading.unknown(note = "未探测"),
            emulator = FieldReading.unknown(note = "未探测"),
        )
    }
}

// ── 权限环境 ────────────────────────────────────────────────────────────────

/** 特权 shell 通道的进程身份（`id` 输出）。 */
@Serializable
data class ShellIdentity(val uid: Int?, val name: String?, val selinuxContext: String?) {
    val summary: String
        get() = buildString {
            append(if (uid != null) "uid=$uid" else "uid=?")
            if (!name.isNullOrBlank()) append("($name)")
            if (!selinuxContext.isNullOrBlank()) append(" $selinuxContext")
        }
}

/**
 * 权限环境（FR-015）：只作展示与诊断。**五面分离**——发现 su ≠ 可调用 ≠ 授权获批 ≠ 取得身份 ≠
 * 操作成功；本结构只记录「环境里有什么」，不代表任何授权事实。
 */
@Serializable
data class PrivilegeEnvironment(
    val adbEnabled: FieldReading<Boolean>,
    val developerSettingsEnabled: FieldReading<Boolean>,
    val suPath: FieldReading<String>,
    val rootManagerFamilies: FieldReading<List<String>>,
    val shellIdentity: FieldReading<ShellIdentity>,
) {
    companion object {
        val EMPTY = PrivilegeEnvironment(
            adbEnabled = FieldReading.unknown(note = "未探测"),
            developerSettingsEnabled = FieldReading.unknown(note = "未探测"),
            suPath = FieldReading.unknown(note = "未探测"),
            rootManagerFamilies = FieldReading.unknown(note = "未探测"),
            shellIdentity = FieldReading.unknown(note = "未探测"),
        )
    }
}
