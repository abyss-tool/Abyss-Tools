package com.abyss.tools.feature.downloader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import com.abyss.tools.feature.downloader.engine.DeviceScene
import com.abyss.tools.feature.downloader.engine.DownloadScene
import com.abyss.tools.feature.downloader.engine.SceneRatePolicy

/**
 * N-DL-005 —— 蜂窝 / 省电分场景限速的 Android 采集面。
 *
 * 只做「读系统真值 → 喂纯策略 [SceneRatePolicy]」，零限速逻辑（策略在引擎侧，
 * 纯 JVM 可单测）。生命周期 = 下载前台服务：服务起则注册、停则注销
 * （无常驻、无周期轮询、无新权限 —— ConnectivityManager / PowerManager /
 * BatteryManager 都是无权限官方 API）。
 *
 * fail-closed 口径：
 *  - 网络能力读不到（activeNetwork 为 null / 抛异常）→ 按**计量网络**保守限速；
 *  - 电量读不到 → null（不当作 0）；充电态读不到 → 按未充电；
 *  - PowerManager.isPowerSaveMode 抛异常 → false（不误判）。
 */
class DownloadSceneMonitor(
    private val context: Context,
    private val onScene: (DownloadScene) -> Unit,
) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    @Volatile
    private var started = false

    /** 最近一次判定出的场景（UI / 诊断可读）。 */
    @Volatile
    var current: DownloadScene = DownloadScene.UNRESTRICTED
        private set

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()

        override fun onLost(network: Network) = refresh()

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = refresh()
    }

    /** 注册网络回调 + 省电 / 电量广播（幂等）。 */
    fun start() {
        if (started) return
        started = true
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }
        runCatching {
            context.registerReceiver(
                stateReceiver,
                IntentFilter().apply {
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) // 常量定义在 PowerManager 而非 Intent
                    addAction(Intent.ACTION_BATTERY_CHANGED)
                },
            )
        }
        refresh()
    }

    /** 注销全部监听（幂等）。 */
    fun stop() {
        if (!started) return
        started = false
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        runCatching { context.unregisterReceiver(stateReceiver) }
    }

    /** 读当前系统真值（纯读取，无副作用；异常全部按保守值收敛）。 */
    fun snapshot(): DeviceScene {
        val metered = runCatching {
            val caps = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            if (caps == null) {
                true // 能力不可读：按计量网络保守处理（宁慢不超流量）
            } else {
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }
        }.getOrDefault(true)
        val powerSave = runCatching { powerManager.isPowerSaveMode }.getOrDefault(false)
        val charging = runCatching { batteryManager.isCharging }.getOrDefault(false)
        val percent = runCatching {
            batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrNull()?.takeIf { it in 0..100 }
        return DeviceScene(
            metered = metered,
            powerSave = powerSave,
            batteryPercent = percent,
            charging = charging,
        )
    }

    private fun refresh() {
        val scene = SceneRatePolicy.sceneOf(snapshot())
        current = scene
        onScene(scene)
    }
}