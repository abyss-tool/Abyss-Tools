package com.abyss.tools.core.update

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog

/**
 * N-UPD-004 §5.9 · WiFi 闲时预热编排（P4，默认关闭，FR-015 / AC-014）。
 *
 * 诚实边界（全部 fail-closed）：
 *  - 仅「用户显式开启 + WiFi + 电量 > 30% + 非低电量」四条件同时满足；
 *  - 只做「清单已验签 → 下载（含 .part 续传）→ 完整校验」，产物留在
 *    `filesDir/updates` 缓存 —— **绝不自动安装**；
 *  - 零网络外传（本地下载即唯一流量）、不申请新权限（SEC-009）；
 *  - 约束注入为纯布尔（Android 侧由调用方用 ConnectivityManager /
 *    BatteryManager 判定，core:update 保持纯 JVM 可测）。
 */
object PrefetchScheduler {

    data class Conditions(
        val enabled: Boolean,
        val wifi: Boolean,
        val batteryPct: Int,
        val lowPower: Boolean,
    )

    const val MIN_BATTERY_PCT = 30

    /** 四条件门（AC-014：任一不满足 → 不产生任何后台下载）。 */
    fun shouldPrefetch(c: Conditions, hasUpdate: Boolean): Boolean =
        hasUpdate && c.enabled && c.wifi && !c.lowPower && c.batteryPct > MIN_BATTERY_PCT

    /**
     * 执行预热：命中 [UpdateManager.downloadVerifiedApk] 既有「同名 +
     * SHA-256 通过秒回」缓存 —— 用户点击安装时体感只剩安装耗时。
     * 只下载不安装；失败仅写诊断（不打扰用户，下次检查自然重试）。
     */
    suspend fun prefetch(
        manager: UpdateManager,
        info: DownloadInfo,
    ) {
        if (!shouldPrefetch(currentConditions(), hasUpdate = true)) return
        runCatching {
            val result = manager.downloadVerifiedApk(info)
            if (result.isSuccess) {
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.UPDATE_DOWNLOAD,
                    "prefetch",
                    "预热完成：${info.sizeBytes} B 已缓存并通过校验（未安装）",
                )
            }
        }.onFailure {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.UPDATE_DOWNLOAD,
                "prefetch",
                "预热失败（不打扰用户，下次检查自然重试）：${it.message ?: it.javaClass.simpleName}",
            )
        }
    }

    /** 进程内条件快照（Android 侧调用方在触发点刷新；纯 JVM 测试注入）。 */
    @Volatile
    var currentConditions: () -> Conditions = {
        Conditions(enabled = false, wifi = false, batteryPct = 0, lowPower = true)
    }
}
