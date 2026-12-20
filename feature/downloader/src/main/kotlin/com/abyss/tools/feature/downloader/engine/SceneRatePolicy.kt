package com.abyss.tools.feature.downloader.engine

/**
 * N-DL-005 —— 蜂窝 / 省电分场景限速（**纯 JVM** 策略，Android 侧只负责喂 [DeviceScene]）。
 *
 * 场景 → 单任务限速（`0 = 不限`）：
 *  - [DownloadScene.UNRESTRICTED]：非计量网络 + 非省电 → 透传（0，零开销）；
 *  - [DownloadScene.CELLULAR]：计量网络（蜂窝 / 热点）→ 2 MiB/s（防不知不觉跑流量）；
 *  - [DownloadScene.POWER_SAVE]：系统省电模式，或 未充电且电量 ≤ 20% → 512 KiB/s；
 *  - [DownloadScene.CELLULAR_SAVING]：计量网络 ∧ 省电 → 256 KiB/s（最严）。
 *
 * 纪律：电量不可读（null）**不**当作 0（不误判省电）；网络能力不可读由 Android
 * 采集面按计量网络保守处理（单测覆盖的 [DeviceScene] 只需如实表达真值）。
 */
enum class DownloadScene(val label: String, val perTaskBps: Long) {
    UNRESTRICTED("不限速", 0L),
    CELLULAR("移动网络", SceneRatePolicy.CELLULAR_BPS),
    POWER_SAVE("省电", SceneRatePolicy.POWER_SAVE_BPS),
    CELLULAR_SAVING("移动网络 + 省电", SceneRatePolicy.CELLULAR_SAVING_BPS),
}

/** 设备瞬时状态（Android 采集面从 ConnectivityManager / PowerManager / BatteryManager 读出）。 */
data class DeviceScene(
    /** 当前网络是否计量（蜂窝 / 热点 / 非 UNMETERED）。 */
    val metered: Boolean = false,
    /** 系统省电模式（PowerManager.isPowerSaveMode）。 */
    val powerSave: Boolean = false,
    /** 电量百分比 0..100；null = 不可读（绝不当作 0）。 */
    val batteryPercent: Int? = null,
    /** 是否正在充电（BatteryManager.isCharging）；未知按未充电。 */
    val charging: Boolean = true,
) {
    /** 未充电且电量 ≤ 20%（batteryPercent 不可读时 false —— 不猜）。 */
    val lowBattery: Boolean
        get() = batteryPercent != null && batteryPercent <= SceneRatePolicy.LOW_BATTERY_PERCENT

    /** 是否进入省电档：系统省电模式 ∨ (未充电 ∧ 低电)。 */
    val saving: Boolean
        get() = powerSave || (!charging && lowBattery)
}

object SceneRatePolicy {

    /** 计量网络下的单任务限速（2 MiB/s）。 */
    const val CELLULAR_BPS: Long = 2L * 1024 * 1024

    /** 省电档的单任务限速（512 KiB/s）。 */
    const val POWER_SAVE_BPS: Long = 512L * 1024

    /** 计量网络 ∧ 省电档（256 KiB/s）。 */
    const val CELLULAR_SAVING_BPS: Long = 256L * 1024

    /** 低电阈值（不含）：电量 ≤ 20% 且未充电进省电档。 */
    const val LOW_BATTERY_PERCENT = 20

    /** 设备状态 → 场景（纯函数，优先级：计量 ∧ 省电最高）。 */
    fun sceneOf(device: DeviceScene): DownloadScene = when {
        device.metered && device.saving -> DownloadScene.CELLULAR_SAVING
        device.metered -> DownloadScene.CELLULAR
        device.saving -> DownloadScene.POWER_SAVE
        else -> DownloadScene.UNRESTRICTED
    }

    /** 设备状态 → 单任务限速（字节/秒；0 = 不限）。 */
    fun bpsFor(device: DeviceScene): Long = sceneOf(device).perTaskBps

    /**
     * 手动单任务限速（`EngineConfig.perTaskBps`）与场景限速合并：
     * **谁更严谁生效**（都 > 0 取较小；一方为 0 = 未限制则取另一方；都为 0 = 不限）。
     */
    fun combine(manualBps: Long, sceneBps: Long): Long {
        val manual = manualBps.coerceAtLeast(0L)
        val scene = sceneBps.coerceAtLeast(0L)
        return if (manual > 0L && scene > 0L) minOf(manual, scene) else maxOf(manual, scene)
    }
}