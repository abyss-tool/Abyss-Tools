package com.abyss.tools.core.update

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import java.io.IOException

/**
 * N-UPD-004 §5.9 → v2（v0.12.17）· WiFi 闲时预热内置化。
 *
 * v1（实验开关期）：仅「用户显式开启 + WiFi + 电量 > 30% + 非低电量」
 * 四条件同时满足才预热。v2 起开关删除、预热内置：enabled 由装配侧恒
 * 注入 true（[Conditions.enabled]），WiFi / 电量 / 低电量三门槛保留为
 * **自动安全门**（ConnectivityManager / BatteryManager 实测，任何一项
 * 读取失败 → 保守值不预热）。
 *
 * v2 方案自动检测（每次检查到新版本后自动择优预热 —— 下载量最小方案优先）：
 *  - 补丁链可用（直达 / 聚合 / BFS 全链）→ [prefetchPatchChain] 只预热
 *    补丁文件（通常为整包的 ≤ 25%，D_ratio 门禁）；用户点安装时补丁
 *    缓存命中秒回（UpdateManager.downloadPatch 缓存纪律）；
 *  - 无补丁链 → [prefetch] 预热整包 APK（命中 downloadVerifiedApk 的
 *    「同名 + SHA-256 通过秒回」缓存）。
 *
 * 诚实边界（全部 fail-closed，纪律不变）：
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
     * 执行整包预热：命中 [UpdateManager.downloadVerifiedApk] 既有「同名 +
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

    /**
     * v2 内置 · 补丁链预热（下载量最小方案优先）：逐跳下载补丁并验
     * SHA-256（复用 [UpdateManager.downloadPatch] 的缓存命中秒回 ——
     * 已预热的补丁，安装管线直接复用，不重付流量）。
     *
     * 只下载不安装、不合成（合成留在用户显式点击「下载并安装」的管线里，
     * 基 APK 读取与终态校验语义不变）；任一跳失败仅写诊断并停止（已缓存
     * 的跳保留，下次检查自然续传）。
     */
    suspend fun prefetchPatchChain(
        manager: UpdateManager,
        chain: List<PatchInfo>,
    ) {
        if (chain.isEmpty()) return
        if (!shouldPrefetch(currentConditions(), hasUpdate = true)) return
        var done = 0
        runCatching {
            chain.forEach { hop ->
                val file = manager.downloadPatch(hop).getOrThrow()
                // 双重校验：缓存命中路径已在 downloadPatch 内验过；新下载
                // 路径在此验 —— 坏文件就地删除，绝不留给安装管线猜。
                if (!Digests.verify(file, hop.sha256)) {
                    runCatching { file.delete() }
                    throw IOException("预热补丁 SHA-256 校验失败：${hop.fromTag} → ${hop.toTag ?: "?"}（已丢弃）")
                }
                done++
            }
            DiagnosticsLog.info(
                DiagnosticsLog.Kind.UPDATE_DOWNLOAD,
                "prefetch",
                "补丁链预热完成：${done}/${chain.size} 跳已缓存并通过校验（未合成未安装）",
            )
        }.onFailure {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.UPDATE_DOWNLOAD,
                "prefetch",
                "补丁链预热中止于第 ${done + 1} 跳（不打扰用户，下次检查自然重试）：${it.message ?: it.javaClass.simpleName}",
            )
        }
    }

    /**
     * v2 内置 · 预热统一入口（自动方案检测）：补丁链非空 → 只预热补丁
     * （下载量最小）；为空 → 预热整包。条件不满足时零后台动作。
     */
    suspend fun prefetchBest(
        manager: UpdateManager,
        info: DownloadInfo?,
        patchChain: List<PatchInfo>,
    ) {
        if (!shouldPrefetch(currentConditions(), hasUpdate = true)) return
        if (patchChain.isNotEmpty()) {
            prefetchPatchChain(manager, patchChain)
        } else if (info != null) {
            prefetch(manager, info)
        }
    }

    /** 进程内条件快照（Android 侧调用方在触发点刷新；纯 JVM 测试注入）。 */
    @Volatile
    var currentConditions: () -> Conditions = {
        Conditions(enabled = false, wifi = false, batteryPct = 0, lowPower = true)
    }
}
