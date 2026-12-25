package com.abyss.tools.feature.syspower

import com.abyss.tools.core.shell.ShellGateway

/**
 * 能力探测（N-SCN-002 §3.4 / FR-013）：每字段一条只读探测命令，结果
 * `SUPPORTED` / `UNSUPPORTED` / `UNKNOWN`（未探测或读不到，保守按不支持处理）。
 *
 * 只读：探测全部是 `settings get` / `wm` / `appops get` / `cmd … get` 读命令，
 * 零写入。探测失败只让对应字段在预览 / 报告里标 `Blocked`，其余字段独立继续，
 * 绝不整档拒绝、绝不整档假成功。
 */
data class ScenarioProbeResult(
    val capabilities: Map<ScenarioFieldV2, ScenarioCapability> = emptyMap(),
    /** `wm size` 读回的物理分辨率（分辨率安全校验的基准）。 */
    val physicalSize: Pair<Int, Int>? = null,
) {
    fun capability(field: ScenarioFieldV2): ScenarioCapability =
        capabilities[field] ?: ScenarioCapability.UNKNOWN

    /** 已探测字段中可用的数量（状态条「能力探测 X/Y 可用」）。 */
    fun supportedCount(): Int = capabilities.values.count { it == ScenarioCapability.SUPPORTED }

    fun probedCount(): Int = capabilities.size

    fun merge(other: ScenarioProbeResult): ScenarioProbeResult = ScenarioProbeResult(
        capabilities = capabilities + other.capabilities,
        physicalSize = other.physicalSize ?: physicalSize,
    )

    companion object {
        val EMPTY = ScenarioProbeResult()
    }
}

object ScenarioProbe {

    /** 全局字段探测（进入页面时执行一次，只读）。 */
    suspend fun probeGlobal(gateway: ShellGateway): ScenarioProbeResult {
        val caps = LinkedHashMap<ScenarioFieldV2, ScenarioCapability>()
        var physical: Pair<Int, Int>? = null

        read(gateway, ScenarioCommandsV2.readResolution())?.let { raw ->
            physical = ScenarioCommandsV2.physicalSize(raw)
            caps[ScenarioFieldV2.RESOLUTION] = supported(physical != null)
        } ?: run { caps[ScenarioFieldV2.RESOLUTION] = ScenarioCapability.UNKNOWN }

        read(gateway, ScenarioCommandsV2.readDensity())?.let { raw ->
            caps[ScenarioFieldV2.DENSITY] = supported(DisplayCommands.parseDensity(raw) != null)
        } ?: run { caps[ScenarioFieldV2.DENSITY] = ScenarioCapability.UNKNOWN }

        val peak = read(gateway, ScenarioCommandsV2.readPeakRefreshRate())
        val min = read(gateway, ScenarioCommandsV2.readMinRefreshRate())
        caps[ScenarioFieldV2.REFRESH_RATE] = when {
            peak == null || min == null -> ScenarioCapability.UNKNOWN
            else -> supported(ScenarioCommandsV2.refreshPriorToken(listOf(peak, min)) != null)
        }

        read(gateway, ScenarioCommandsV2.readAnimationScale())?.let { raw ->
            caps[ScenarioFieldV2.ANIMATION_SCALE] = supported(ScenarioCommandsV2.animationPriorToken(listOf(raw)) != null)
        } ?: run { caps[ScenarioFieldV2.ANIMATION_SCALE] = ScenarioCapability.UNKNOWN }

        val brightness = read(gateway, DisplayCommands.readBrightness())
        val mode = read(gateway, DisplayCommands.readAutoBrightness())
        caps[ScenarioFieldV2.BRIGHTNESS] = when {
            brightness == null || mode == null -> ScenarioCapability.UNKNOWN
            else -> supported(ScenarioCommandsV2.brightnessPriorToken(listOf(brightness, mode)) != null)
        }

        read(gateway, ScenarioCommandsV2.readCacheProcesses())?.let { raw ->
            caps[ScenarioFieldV2.CACHE_PROCESSES] = supported(ScenarioCommandsV2.cachePriorToken(listOf(raw)) != null)
        } ?: run { caps[ScenarioFieldV2.CACHE_PROCESSES] = ScenarioCapability.UNKNOWN }

        read(gateway, ScenarioCommandsV2.readDozeWhitelist())?.let { raw ->
            caps[ScenarioFieldV2.BACKGROUND_DOZE] = supported(raw.isNotBlank())
        } ?: run { caps[ScenarioFieldV2.BACKGROUND_DOZE] = ScenarioCapability.UNKNOWN }

        return ScenarioProbeResult(capabilities = caps, physicalSize = physical)
    }

    /** 单应用字段探测（首次进入应用详情时以该包为样本，只读）。 */
    suspend fun probePerApp(gateway: ShellGateway, samplePkg: String, sampleUid: Int?): ScenarioProbeResult {
        val caps = LinkedHashMap<ScenarioFieldV2, ScenarioCapability>()

        read(gateway, ScenarioCommandsV2.getGameMode(samplePkg))?.let { raw ->
            caps[ScenarioFieldV2.GAME_MODE] = supported(ScenarioCommandsV2.parseGameMode(raw) != null)
        } ?: run { caps[ScenarioFieldV2.GAME_MODE] = ScenarioCapability.UNKNOWN }

        read(gateway, ScenarioCommandsV2.getAppOps(samplePkg))?.let { raw ->
            caps[ScenarioFieldV2.BACKGROUND_APP_OPS] = supported(AppOpsCommands.parseMode(raw) != null)
        } ?: run { caps[ScenarioFieldV2.BACKGROUND_APP_OPS] = ScenarioCapability.UNKNOWN }

        caps[ScenarioFieldV2.BACKGROUND_NET_POLICY] = when (sampleUid) {
            null -> ScenarioCapability.UNKNOWN
            else -> read(gateway, ScenarioCommandsV2.getNetPolicy(sampleUid))?.let { raw ->
                supported(NetPolicyCommands.parseUidPolicy(raw) != null)
            } ?: ScenarioCapability.UNKNOWN
        }

        read(gateway, ScenarioCommandsV2.getResidency(samplePkg))?.let { raw ->
            caps[ScenarioFieldV2.RESIDENCY] = supported(ScenarioCommandsV2.parseResidency(raw) != null)
        } ?: run { caps[ScenarioFieldV2.RESIDENCY] = ScenarioCapability.UNKNOWN }

        read(gateway, ScenarioCommandsV2.pmPath(samplePkg))?.let { raw ->
            caps[ScenarioFieldV2.RECLAIM] = supported(raw.isNotBlank())
        } ?: run { caps[ScenarioFieldV2.RECLAIM] = ScenarioCapability.UNKNOWN }

        return ScenarioProbeResult(capabilities = caps)
    }

    private suspend fun read(gateway: ShellGateway, command: String): String? {
        val result = gateway.exec(command).getOrNull() ?: return null
        if (result.timedOut || result.streamAbandoned) return null
        return result.stdout
    }

    private fun supported(ok: Boolean): ScenarioCapability =
        if (ok) ScenarioCapability.SUPPORTED else ScenarioCapability.UNSUPPORTED
}
