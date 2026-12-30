package com.abyss.tools.device

import android.os.Build
import com.abyss.tools.core.common.DeviceFacet
import com.abyss.tools.core.device.identification.Confidence
import com.abyss.tools.core.device.identification.DeviceIdentifier
import com.abyss.tools.core.device.identification.DeviceReadings
import com.abyss.tools.core.device.identification.FieldReading
import com.abyss.tools.core.device.identification.KernelResolver
import com.abyss.tools.core.device.identification.LocalReadings
import com.abyss.tools.core.device.identification.ReadingChannel
import com.abyss.tools.core.device.identification.ReadResult
import com.abyss.tools.core.device.identification.BuildReadings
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
 * 生产快照经 [current] 一处采集（唯一 Android 触点）。P9 追加的字段全部带默认值，既有构造零改动。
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
    // —— P9（N-DPR-001 0.5 FR-013）：构建 / 平台声明值 ——
    val hardware: String? = null,
    val board: String? = null,
    val buildId: String? = null,
    val display: String? = null,
    val incremental: String? = null,
    val baseOs: String? = null,
    val codename: String? = null,
    val type: String? = null,
    val tags: String? = null,
) {
    companion object {
        /** 生产快照（唯一 Android 触点；SOC_* 为 API 31+ 字段，低版本如实 null；INCREMENTAL / BASE_OS / CODENAME 为 API 23+，minSdk 26 恒可读）。 */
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
            hardware = Build.HARDWARE,
            board = Build.BOARD,
            buildId = Build.ID,
            display = Build.DISPLAY,
            incremental = Build.VERSION.INCREMENTAL,
            baseOs = Build.VERSION.BASE_OS,
            codename = Build.VERSION.CODENAME,
            type = Build.TYPE,
            tags = Build.TAGS,
        )
    }
}

/**
 * U8 · 双通道设备探测（N-DPR-001 FR-002/003/004/005/007/010；P3 装配批）+ P9 识别扩展（0.5 FR-012～015）。
 *
 * 通道一 = [BuildSnapshot]（零权限，恒走）；通道二 = 特权 shell 六条固定命令
 * （[DeviceShellCommands]，经注入的 [ShellGateway]——装配层接线
 * `registry.nexusShellGateway`，I-10 取权纪律）；P9 新增本地通道（[LocalReaders]：/proc、GL、设置、
 * 包可见性——零权限）。识别合成全部委托纯 JVM 内核 [DeviceIdentifier]。
 *
 * fail-closed 纪律：特权通道不可用 → 特权专属字段 null + `fieldNotes` 人话降级原因，
 * **绝不本地猜测默认值**；单命令失败 → 对应字段收敛（null / UNKNOWN）+ 失败摘要
 * notes，探测整体不失败（通道一照常返回）；`bootloaderLocked` 取值域 {true, null}
 * （P2A-D-6(b)/D-9，解析内核已实现并测过）。
 */
class AndroidDeviceProbe(
    private val gateway: ShellGateway,
    private val build: () -> BuildSnapshot = BuildSnapshot::current,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val local: LocalReaders,
) : DeviceProbe {

    override suspend fun probe(shellAvailable: Boolean): DeviceProfile {
        val b = build()
        val notes = mutableMapOf<String, String>()
        var kernel: KernelVersion? = null
        var selinux = SelinuxState.UNKNOWN
        var bootloaderLocked: Boolean? = null
        var bootloaderNote: String? = null
        // 通道一：securityPatch 形态校验（坏形态 → null，不猜，FR-002 同款纪律）
        var securityPatch = b.securityPatch?.let { PropParsers.parseSecurityPatch(it) }
        var shellPatch: String? = null
        // Build 侧缺失 / 形态坏而采用特权读数时为 true——决定读数的通道与证据标注
        var securityPatchFromShell = false
        var getpropOut: ReadResult? = null
        var uname: ReadResult? = null
        var getenforce: ReadResult? = null

        if (shellAvailable) {
            getpropOut = exec(DeviceShellCommands.GETPROP)
            if (getpropOut is ReadResult.Ok) {
                val readings = PropParsers.parseGetpropOutput(getpropOut.stdout)
                // 重复键冲突：白名单键冲突 → 对应字段不可判（FR-007「重复键值冲突」）
                val conflicts = readings.conflictingKeys.intersect(DeviceShellCommands.PROP_KEYS)
                if (conflicts.isNotEmpty()) {
                    notes["getprop"] = "重复键值冲突：${conflicts.sorted().joinToString("、")}"
                }
                crossCheck(b, readings.values, notes)
                bootloaderLocked = PropParsers.parseVerifiedBootState(
                    readings.values["ro.boot.verifiedbootstate"],
                    readings.values["ro.boot.flash.locked"],
                )
                // securityPatch 交叉：Build 侧缺失/坏形态而特权读数合法 → 采用特权读数；
                // 双侧在场但不一致 → notes 提示（不改值，同源属性差异属异常提示）
                shellPatch = readings.values["ro.build.version.security_patch"]?.let { PropParsers.parseSecurityPatch(it) }
                when {
                    shellPatch != null && securityPatch != null && shellPatch != securityPatch ->
                        notes["securityPatch"] = "与系统属性读数不一致（$securityPatch ↔ $shellPatch），以本地版本为准"
                    securityPatch == null && shellPatch != null -> {
                        securityPatch = shellPatch
                        securityPatchFromShell = true
                    }
                }
            } else {
                notes["getprop"] = "通道读取失败（getprop：${(getpropOut as ReadResult.Fail).reason}）"
            }
            uname = exec(DeviceShellCommands.UNAME_RELEASE)
            getenforce = exec(DeviceShellCommands.GETENFORCE)
            if (getenforce is ReadResult.Ok) {
                selinux = PropParsers.parseSelinux(getenforce.stdout)
            } else {
                notes["selinux"] = "通道读取失败（getenforce：${(getenforce as ReadResult.Fail).reason}）"
            }
        } else {
            // 仅特权专属字段降级注记；securityPatch 非「特权专属」——通道一
            // （Build.VERSION.SECURITY_PATCH，API 24+）零权限可读，不注「需授权」
            for (f in listOf("selinux", "bootloaderLocked")) notes[f] = NEED_GRANT
            bootloaderNote = NEED_GRANT
        }

        // 内核版本多源（0.5 FR-004）：uname -r → os.version → /proc/version
        val kernelReading = KernelResolver.resolve(uname, local.osVersion(), local.procVersion())
        kernel = kernelReading.value
        when {
            kernel != null -> kernelReading.note?.let { notes["kernelVersion"] = it }
            shellAvailable -> notes["kernelVersion"] = when (val u = uname) {
                is ReadResult.Fail -> "通道读取失败（uname -r：${u.reason}）"
                is ReadResult.Ok -> "形态不可解析（${u.stdout.trim()}）"
                null -> "形态不可解析"
            }
            else -> notes["kernelVersion"] = NEED_GRANT
        }

        val securityPatchReading = buildSecurityPatchReading(securityPatch, securityPatchFromShell, notes["securityPatch"])
        val selinuxReading = buildSelinuxReading(selinux, getenforce, shellAvailable)

        // P9：本地通道快照（文件 / GL / 设置 / 包可见性——阻塞 I/O 放到 IO 调度器）
        val now = clockMs()
        val localSnapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { snapshotLocal(local) }
        // 其余固定命令：cpuinfo 只在本地读取受限时才经特权通道兜底（白名单面上少跑一条特权命令）
        val cpuinfoLocal = local.cpuinfo()
        val localCpuinfoUsable = cpuinfoLocal is ReadResult.Ok &&
            com.abyss.tools.core.device.identification.CpuinfoParser.parse(cpuinfoLocal.stdout) != null
        val cpuinfoShell = if (shellAvailable && !localCpuinfoUsable) exec(DeviceShellCommands.CAT_CPUINFO) else null
        // `which su` 未命中时退出码为 1——这是「未找到」的正常形态，不是通道失败
        val whichSu = if (shellAvailable) {
            when (val w = exec(DeviceShellCommands.WHICH_SU)) {
                is ReadResult.Fail -> if (w.reason == "退出码 1") ReadResult.Ok("") else w
                is ReadResult.Ok -> w
            }
        } else {
            null
        }
        val shellId = if (shellAvailable) exec(DeviceShellCommands.ID) else null
        val identity = DeviceIdentifier.identify(
            DeviceReadings(
                build = BuildReadings(
                    manufacturer = blankToNull(b.manufacturer),
                    model = blankToNull(b.model),
                    device = blankToNull(b.device),
                    product = blankToNull(b.product),
                    brand = blankToNull(b.brand),
                    socManufacturer = b.socManufacturer?.let(::blankToNull),
                    socModel = b.socModel?.let(::blankToNull),
                    hardware = b.hardware?.let(::blankToNull),
                    board = b.board?.let(::blankToNull),
                    abis = b.abis,
                    apiLevel = b.apiLevel,
                    release = b.releaseVersion?.let(::blankToNull),
                    buildId = b.buildId?.let(::blankToNull),
                    display = b.display?.let(::blankToNull),
                    incremental = b.incremental?.let(::blankToNull),
                    baseOs = b.baseOs?.let(::blankToNull),
                    codename = b.codename?.let(::blankToNull),
                    type = b.type?.let(::blankToNull),
                    tags = b.tags?.let(::blankToNull),
                    fingerprint = b.fingerprint?.let(::blankToNull),
                ),
                shellAvailable = shellAvailable,
                getprop = getpropOut,
                unameRelease = uname,
                getenforce = getenforce,
                cpuinfoShell = cpuinfoShell,
                whichSu = whichSu,
                shellId = shellId,
                local = localSnapshot,
                cpuinfoLocal = cpuinfoLocal,
                kernel = kernelReading,
                securityPatch = securityPatchReading,
                selinux = selinuxReading,
                bootloaderLocked = bootloaderLocked,
                bootloaderNote = bootloaderNote,
                clockMs = now,
            ),
        )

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
            probedAtEpochMs = now,
            fieldNotes = notes,
            identity = identity,
        )
    }

    /** 通道二单命令执行：失败 / 非零退出 / 异常一律收敛为 [ReadResult.Fail]（人话）。 */
    private suspend fun exec(command: String): ReadResult = try {
        gateway.exec(command, DeviceShellCommands.TIMEOUT_MS).fold(
            onSuccess = { r: ShellResult ->
                if (r.isSuccess) ReadResult.Ok(r.stdout) else ReadResult.Fail("退出码 ${r.exitCode}")
            },
            onFailure = { ReadResult.Fail(it.message ?: "通道异常") },
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e // 协程取消必须向上传播：已取消的探测不得继续跑剩余命令并发布结果
    } catch (e: Exception) {
        // 理由：探测入口即兜底层——通道二任何异常收敛为该命令读数缺失，绝不抛到调用方（探测整体不失败，B-002 纪律）
        ReadResult.Fail(e.message ?: "未知异常")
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

    /** 安全补丁级读数：Build（通道一）与 getprop 同源属性交叉（冲突 → 降级留痕，不改值）。 */
    private fun buildSecurityPatchReading(
        value: String?,
        fromShell: Boolean,
        conflictNote: String?,
    ): FieldReading<String> = when {
        value != null && fromShell -> FieldReading.declared(value, ReadingChannel.SHELL, evidence = "ro.build.version.security_patch")
        value != null && conflictNote != null -> FieldReading
            .declared(value, ReadingChannel.BUILD_API, evidence = "SECURITY_PATCH")
            .degraded(conflictNote)
        value != null -> FieldReading.declared(value, ReadingChannel.BUILD_API, evidence = "SECURITY_PATCH")
        else -> FieldReading.unknown(ReadingChannel.BUILD_API, "Build.VERSION.SECURITY_PATCH 缺失或形态坏，特权读数亦缺失")
    }

    private fun buildSelinuxReading(selinux: SelinuxState, getenforce: ReadResult?, shellAvailable: Boolean): FieldReading<SelinuxState> = when {
        getenforce is ReadResult.Ok && selinux != SelinuxState.UNKNOWN ->
            FieldReading.measured(selinux, ReadingChannel.SHELL, evidence = "getenforce")
        getenforce is ReadResult.Ok ->
            FieldReading.unknown(ReadingChannel.SHELL, "getenforce 输出不可识别：${getenforce.stdout.trim()}")
        shellAvailable ->
            FieldReading.unknown(ReadingChannel.SHELL, "通道读取失败（getenforce：${(getenforce as? ReadResult.Fail)?.reason ?: "未知"}）")
        else -> FieldReading.unknown(ReadingChannel.SHELL, NEED_GRANT)
    }

    private fun snapshotLocal(local: LocalReaders): LocalReadings {
        val gl = local.glStrings()
        val adb = local.adbEnabled()
        val dev = local.developerSettingsEnabled()
        val su = local.suPath()
        return LocalReadings(
            availableProcessors = local.availableProcessors(),
            glVendor = gl.vendor,
            glRenderer = gl.renderer,
            glVersion = gl.version,
            glFailure = gl.failure,
            adbEnabled = adb.value,
            adbEnabledFailure = adb.failure,
            developerSettingsEnabled = dev.value,
            developerSettingsFailure = dev.failure,
            suPath = su.path,
            suPathFailure = su.failure,
            rootManagers = local.rootManagers(),
        )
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
    // P9 识别摘要（证据来源见 DeviceProfile.identity；这里只放展示用字符串 / 布尔）
    socFamily = identity.soc.family.value?.displayName,
    cpuCores = identity.cpu.coreCount.value,
    gpuRenderer = identity.gpu.renderer.value,
    buildType = identity.androidBuild.type.value?.displayName,
    verifiedBootState = identity.boot.verifiedBootState.value?.displayName ?: "UNKNOWN",
    adbEnabled = identity.privilege.adbEnabled.value,
    emulatorClue = identity.boot.emulator.value,
    identityKey = identity.identityKey.value,
    identityConfidence = if (identity.identityKey.confidence == Confidence.NONE) "UNKNOWN" else identity.identityKey.confidence.name,
)
