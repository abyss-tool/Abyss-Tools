package com.abyss.tools.device

import android.os.Build
import com.abyss.tools.core.common.DeviceFacet
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.DeviceProbe
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.device.parse.PropParsers
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult

/** 特权字段降级人话（N-DPR-001 FR-002；facet 映射与本文件共用同一常量）。 */
internal const val NEED_GRANT: String = "需授权后可读"

/**
 * U8 · 通道一读数入参（Android `Build.*` 快照）。
 *
 * 为什么入参化：`Build.*` 是静态不可注入的 Android 全局——把快照抽成显式入参后，
 * 双通道合成逻辑（[AndroidDeviceProbe] 主体）成为**纯函数**，可全量单测；
 * 生产快照经 [current] 一处采集（唯一 Android 触点）。
 */
data class BuildSnapshot(
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val brand: String,
    val socManufacturer: String?,
    val socModel: String?,
    val abis: List<String>,
    val apiLevel: Int,
    val releaseVersion: String?,
    val fingerprint: String?,
    val securityPatch: String?,
) {
    companion object {
        /** 生产快照（唯一 Android 触点；SOC_* 为 API 31+ 字段，低版本如实 null）。 */
        fun current(): BuildSnapshot = BuildSnapshot(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            product = Build.PRODUCT,
            brand = Build.BRAND,
            socManufacturer = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else null,
            socModel = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
            abis = Build.SUPPORTED_ABIS.toList(),
            apiLevel = Build.VERSION.SDK_INT,
            releaseVersion = Build.VERSION.RELEASE,
            fingerprint = Build.FINGERPRINT,
            securityPatch = Build.VERSION.SECURITY_PATCH,
        )
    }
}

/** 通道二单命令结果（stdout 或失败人话；不抛异常）。 */
internal sealed interface ChannelRead {
    data class Ok(val stdout: String) : ChannelRead
    data class Fail(val reason: String) : ChannelRead
}

/**
 * U8 · 双通道设备探测（N-DPR-001 FR-002/003/004/005/007/010；P3 装配批）。
 *
 * 通道一 = [BuildSnapshot]（零权限，恒走）；通道二 = 特权 shell 三条固定命令
 * （[DeviceShellCommands]，经注入的 [ShellGateway]——装配层接线
 * `registry.nexusShellGateway`，I-10 取权纪律）。
 *
 * fail-closed 纪律：通道二不可用 → 特权字段 null + `fieldNotes` 人话降级原因，
 * **绝不本地猜测默认值**；单命令失败 → 对应字段收敛（null / UNKNOWN）+ 失败摘要
 * notes，探测整体不失败（通道一照常返回）；`bootloaderLocked` 取值域 {true, null}
 * （P2A-D-6(b)/D-9，解析内核已实现并测过）。
 */
class AndroidDeviceProbe(
    private val gateway: ShellGateway,
    private val build: () -> BuildSnapshot = BuildSnapshot::current,
    private val clockMs: () -> Long = System::currentTimeMillis,
) : DeviceProbe {

    override suspend fun probe(shellAvailable: Boolean): DeviceProfile {
        val b = build()
        val notes = mutableMapOf<String, String>()
        var kernel: KernelVersion? = null
        var selinux = SelinuxState.UNKNOWN
        var bootloaderLocked: Boolean? = null
        // 通道一：securityPatch 形态校验（坏形态 → null，不猜，FR-002 同款纪律）
        var securityPatch = b.securityPatch?.let { PropParsers.parseSecurityPatch(it) }

        if (shellAvailable) {
            readGetprop(b, notes).let { readings ->
                bootloaderLocked = readings?.let { r ->
                    r.values["ro.boot.verifiedbootstate"]?.let { vbs ->
                        PropParsers.parseVerifiedBootState(vbs, r.values["ro.boot.flash.locked"])
                    }
                }
                // securityPatch 交叉：Build 侧缺失/坏形态而特权读数合法 → 采用特权读数；
                // 双侧在场但不一致 → notes 提示（不改值，同源属性差异属异常提示）
                val shellPatch = readings?.values?.get("ro.build.version.security_patch")
                    ?.let { PropParsers.parseSecurityPatch(it) }
                when {
                    shellPatch != null && securityPatch != null && shellPatch != securityPatch ->
                        notes["securityPatch"] = "与系统属性读数不一致（$securityPatch ↔ $shellPatch），以本地版本为准"
                    securityPatch == null && shellPatch != null -> securityPatch = shellPatch
                }
            }
            kernel = readKernel(notes)
            selinux = readSelinux(notes)
        } else {
            // 仅特权专属字段降级注记；securityPatch 非「特权专属」——通道一
            // （Build.VERSION.SECURITY_PATCH，API 24+）零权限可读，不注「需授权」
            for (f in listOf("kernelVersion", "selinux", "bootloaderLocked")) notes[f] = NEED_GRANT
        }

        return DeviceProfile(
            manufacturer = blankToNull(b.manufacturer),
            model = blankToNull(b.model),
            device = blankToNull(b.device),
            product = blankToNull(b.product),
            brand = blankToNull(b.brand),
            socManufacturer = b.socManufacturer?.let(::blankToNull),
            socModel = b.socModel?.let(::blankToNull),
            abis = b.abis,
            apiLevel = b.apiLevel,
            releaseVersion = b.releaseVersion?.let(::blankToNull),
            fingerprint = b.fingerprint?.let(::blankToNull),
            kernelVersion = kernel,
            securityPatch = securityPatch,
            selinux = selinux,
            bootloaderLocked = bootloaderLocked,
            probedAtEpochMs = clockMs(),
            fieldNotes = notes,
        )
    }

    /** getprop 全量 dump → 白名单键消费（FR-006/007）。失败 → null（调用方按通道缺失收敛）。 */
    private suspend fun readGetprop(b: BuildSnapshot, notes: MutableMap<String, String>) =
        when (val r = exec(DeviceShellCommands.GETPROP)) {
            is ChannelRead.Ok -> {
                val readings = PropParsers.parseGetpropOutput(r.stdout)
                // 重复键冲突：白名单键冲突 → 对应字段不可判（FR-007「重复键值冲突」）
                val conflicts = readings.conflictingKeys.intersect(DeviceShellCommands.PROP_KEYS)
                if (conflicts.isNotEmpty()) {
                    notes["getprop"] = "重复键值冲突：${conflicts.sorted().joinToString("、")}"
                }
                crossCheck(b, readings.values, notes)
                readings
            }
            is ChannelRead.Fail -> {
                notes["getprop"] = "通道读取失败（getprop：${r.reason}）"
                null
            }
        }

    private suspend fun readKernel(notes: MutableMap<String, String>): KernelVersion? =
        when (val r = exec(DeviceShellCommands.UNAME_RELEASE)) {
            is ChannelRead.Ok -> PropParsers.parseKernelVersion(r.stdout) ?: run {
                notes["kernelVersion"] = "形态不可解析（${r.stdout.trim()}）"
                null
            }
            is ChannelRead.Fail -> {
                notes["kernelVersion"] = "通道读取失败（uname -r：${r.reason}）"
                null
            }
        }

    private suspend fun readSelinux(notes: MutableMap<String, String>): SelinuxState =
        when (val r = exec(DeviceShellCommands.GETENFORCE)) {
            is ChannelRead.Ok -> PropParsers.parseSelinux(r.stdout)
            is ChannelRead.Fail -> {
                notes["selinux"] = "通道读取失败（getenforce：${r.reason}）"
                SelinuxState.UNKNOWN
            }
        }

    /**
     * 通道二单命令执行：失败 / 非零退出 / 异常一律收敛为 [ChannelRead.Fail]（人话）。
     * 理由（吞没注释）：探测入口即兜底层——通道二任何异常收敛为该命令读数缺失，
     * 绝不抛到调用方（探测整体不失败，通道一照常返回，B-002 纪律）。
     */
    private suspend fun exec(command: String): ChannelRead = try {
        gateway.exec(command, DeviceShellCommands.TIMEOUT_MS).fold(
            onSuccess = { r: ShellResult ->
                if (r.isSuccess) ChannelRead.Ok(r.stdout) else ChannelRead.Fail("退出码 ${r.exitCode}")
            },
            onFailure = { ChannelRead.Fail(it.message ?: "通道异常") },
        )
    } catch (e: Exception) {
        ChannelRead.Fail(e.message ?: "未知异常")
    }

    /** 通道一 × 通道二交叉核验（FR-002）：差异只入 notes 不改值（提示性，不否定）。 */
    private fun crossCheck(b: BuildSnapshot, values: Map<String, String>, notes: MutableMap<String, String>) {
        val pairs = listOf(
            "manufacturer" to (blankToNull(b.manufacturer) to values["ro.product.manufacturer"]),
            "model" to (blankToNull(b.model) to values["ro.product.model"]),
            "device" to (blankToNull(b.device) to values["ro.product.device"]),
            "brand" to (blankToNull(b.brand) to values["ro.product.brand"]),
        )
        for ((field, pair) in pairs) {
            val shell = pair.second?.let { blankToNull(it) } ?: continue
            if (shell != pair.first) notes[field] = "与系统属性读数不一致（${pair.first} ↔ $shell），以本地版本为准"
        }
    }

    private fun blankToNull(s: String?): String? = if (s.isNullOrBlank()) null else s
}

/** DeviceProfile → 快照 facet 映射（展示最小聚合；不含完整指纹值，FR-010 纪律）。 */
fun DeviceProfile.toDeviceFacet(): DeviceFacet = DeviceFacet(
    probed = true,
    summary = listOfNotNull(manufacturer, model, releaseVersion?.let { "Android $it" })
        .joinToString(" ").ifEmpty { "已探测（部分字段缺失）" },
    privilegedChannelAvailable = !fieldNotes.containsValue(NEED_GRANT),
    channelNote = if (fieldNotes.containsValue(NEED_GRANT)) NEED_GRANT else null,
    kernelVersion = kernelVersion?.raw,
    securityPatch = securityPatch,
    selinux = selinux.name,
    bootloaderLocked = bootloaderLocked,
    readingNotes = fieldNotes.values.filter { it != NEED_GRANT }.distinct(),
    probedAtEpochMs = probedAtEpochMs,
)
