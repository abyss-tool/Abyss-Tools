package com.abyss.tools.core.device.archive

import com.abyss.tools.core.device.identification.BuildReadings
import com.abyss.tools.core.device.identification.DeviceIdentifier
import com.abyss.tools.core.device.identification.DeviceReadings
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.SelinuxState

/** P10 测试支撑：内存存储 + 经真实 P9 识别内核产出 identity 的设备档案构造器。 */
internal class MemStore(
    var text: String? = null,
    var failRead: String? = null,
    var failWrite: String? = null,
) : DeviceArchiveStore {
    var writes = 0
    var quarantined: Pair<String, String>? = null

    override fun read(): StoreRead = when {
        failRead != null -> StoreRead.Failed(failRead!!)
        text == null -> StoreRead.Missing
        else -> StoreRead.Data(text!!)
    }

    override fun write(text: String): StoreWrite = if (failWrite != null) {
        StoreWrite.Failed(failWrite!!)
    } else {
        this.text = text
        writes += 1
        StoreWrite.Written
    }

    override fun quarantine(reason: String): Boolean {
        quarantined = (text ?: "") to reason
        text = null
        return true
    }

    fun document(): DeviceArchiveDocument = (DeviceArchiveCodec.decode(text!!) as ArchiveDecodeResult.Decoded).document
}

/** 设备夹具：参数全显式，默认 = Pixel 8（Tensor）。 */
internal fun device(
    manufacturer: String? = "Google",
    model: String? = "Pixel 8",
    device: String? = "shiba",
    brand: String? = "google",
    product: String? = "shiba",
    socManufacturer: String? = "Google",
    socModel: String? = "Tensor G3",
    hardware: String? = "zuma",
    board: String? = null,
    api: Int? = 34,
    release: String? = "14",
    buildId: String? = "UQ1A.240105.002",
    securityPatch: String? = "2024-01-05",
    type: String? = "user",
    emulatorClue: Boolean = false,
    glRenderer: String? = "Mali-G715",
    glVendor: String? = "ARM",
    coreCount: Int? = 9,
    adbEnabled: Boolean? = true,
    suPath: String? = null,
    fieldNotes: Map<String, String> = emptyMap(),
    clockMs: Long = 1_000L,
): DeviceProfile {
    val hardwareForFamily = if (emulatorClue) "ranchu" else hardware
    val identity = DeviceIdentifier.identify(
        DeviceReadings(
            build = BuildReadings(
                manufacturer = manufacturer, model = model, device = device, brand = brand, product = product,
                socManufacturer = socManufacturer, socModel = socModel, hardware = hardwareForFamily, board = board,
                abis = listOf(if (emulatorClue) "x86_64" else "arm64-v8a"), apiLevel = api, release = release,
                buildId = buildId, type = type, tags = "release-keys",
                fingerprint = if (emulatorClue) "generic/x86_64/generic:14/UE1A.230829.050/11206611:userdebug/dev-keys" else null,
            ),
            local = com.abyss.tools.core.device.identification.LocalReadings(
                availableProcessors = coreCount, glVendor = glVendor, glRenderer = glRenderer,
                adbEnabled = adbEnabled, suPath = suPath,
            ),
            clockMs = clockMs,
        ),
    )
    return DeviceProfile(
        manufacturer = manufacturer?.trim()?.takeIf { it.isNotEmpty() },
        model = model?.trim()?.takeIf { it.isNotEmpty() },
        device = device?.trim()?.takeIf { it.isNotEmpty() },
        product = product, brand = brand, socManufacturer = socManufacturer, socModel = socModel,
        abis = identity.cpu.architecture.value?.let { listOf(it) } ?: emptyList(),
        apiLevel = api ?: 0, releaseVersion = release,
        // 构建指纹随厂商 / 型号 / 代号变化（真实设备各不相同；DeviceDigest 由此派生）
        fingerprint = if (emulatorClue) "generic/x86_64/generic:14/UE1A.230829.050/11206611:userdebug/dev-keys"
        else "${manufacturer?.lowercase() ?: "generic"}/${device ?: "generic"}/${device ?: "generic"}:14/${buildId ?: "BUILD"}/11223344:user/release-keys",
        kernelVersion = null, securityPatch = securityPatch, selinux = SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = clockMs, fieldNotes = fieldNotes, identity = identity,
    )
}
