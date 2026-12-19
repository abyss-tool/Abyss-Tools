package com.abyss.tools.core.update

import com.abyss.tools.core.common.UpdateMode

/**
 * 更新模式裁决层（N-UPD-005 · FR-002，纯 JVM 零 IO）。
 *
 * 设计定位：模式裁决放在 [UpdateChecker] 决策表**之后**（独立纯函数），
 * 不改决策表本身、不动 BFS、不动签名 / 解析层 —— 最小侵入 + 可单测，
 * UPD-004 规格无需重写（§4.1 分层视图）。
 *
 * 决策矩阵（§4.2，[resolve] 单点实现；chainUsable 三判据上移至此，
 * 杜绝 UI 层与 core 层两处漂移）：
 *
 * | 模式 | 链可用（chainUsable） | 链不可用 |
 * | --- | --- | --- |
 * | AUTO（默认，等价基线） | PATCH_CHAIN；下载 / 合成 / 期望违约失败自动回退 FULL_APK | FULL_APK |
 * | PATCH（优先补丁） | PATCH_CHAIN；失败**不静默回退**，人话原因 + 显式「改用完整包」 | UNAVAILABLE：禁用主按钮 + 人话原因 |
 * | FULL（完整包覆盖） | FULL_APK（不解析 / 不下载补丁资产） | FULL_APK；无整包资产时 UNAVAILABLE |
 *
 * chainUsable 判据（复用 SettingsScreen 既有三条件 + baseApk 可得性）：
 *  1. 链非空；
 *  2. 每跳都有 baseSha256 / targetSha256（旧清单缺摘要 → 盲合成必拒）；
 *  3. 链尾 toTag == manifest.resolvedTag（防清单漂移）；
 *  4. [baseApkAvailable]（本机安装包可得，Android 依赖隔离在调用点 ——
 *     ARC-008 纯 JVM 纪律）。
 */
enum class UpdatePlanKind { PATCH_CHAIN, FULL_APK, UNAVAILABLE }

/**
 * 补丁链四判据的裁决结果（N-UPD-005 诊断可归因：chainUsable 为 false 时
 * 必须能说清是哪一条判据失败 —— 链空 / 缺双摘要 / 链尾漂移 / 基线不可得）。
 * [storageKey] 即诊断 extra 里的 `chainReject` 取值。
 */
enum class ChainVerdict(val storageKey: String) {
    USABLE("usable"),
    EMPTY("chain-empty"),
    MISSING_DIGEST("missing-digest"),
    TAIL_DRIFT("tail-drift"),
    BASE_UNAVAILABLE("base-unavailable"),
}

/**
 * 一次检查更新后的执行计划（UI 文案 / 下载编排 / 诊断事件的单一事实源）。
 *
 * @param kind               执行形态（补丁链 / 整包 / 不可用）
 * @param mode               产生本计划的用户模式（诊断 extra 用）
 * @param chain              PATCH_CHAIN 时的补丁链全路径（一次合成到终态）
 * @param reason             UNAVAILABLE 时的人话原因（UI / 诊断直出）
 * @param allowSilentFallback 仅 AUTO 为 true —— 允许失败静默回退整包；
 *                           PATCH 模式恒 false（R7：静默改走整包违背「可选」语义）
 */
data class UpdatePlan(
    val kind: UpdatePlanKind,
    val mode: UpdateMode,
    val chain: List<PatchInfo> = emptyList(),
    val reason: String? = null,
    val allowSilentFallback: Boolean = false,
    /** 整包计划字节数（manifest.download.sizeBytes；PATCH_CHAIN / UNAVAILABLE 恒 0）。 */
    val fullSizeBytes: Long = 0L,
    /** 补丁链四判据裁决（全模式计算 —— FULL 档也记录，解释 deliveryPatch=true 却走整包）。 */
    val chainVerdict: ChainVerdict = ChainVerdict.USABLE,
    /** 通道返回的补丁链跳数（无链 = 0；诊断 extra 用）。 */
    val chainHops: Int = 0,
) {
    /** 计划字节数（按钮 / 文案用）：补丁链 = 各跳 sizeBytes 之和；整包 = [fullSizeBytes]。 */
    val sizeBytes: Long
        get() = when (kind) {
            UpdatePlanKind.PATCH_CHAIN -> chain.sumOf { it.sizeBytes }
            UpdatePlanKind.FULL_APK -> fullSizeBytes
            UpdatePlanKind.UNAVAILABLE -> 0L
        }

    val isPatchChain: Boolean get() = kind == UpdatePlanKind.PATCH_CHAIN
    val isFullApk: Boolean get() = kind == UpdatePlanKind.FULL_APK
    val isUnavailable: Boolean get() = kind == UpdatePlanKind.UNAVAILABLE
}

object UpdateModeResolver {

    /**
     * 按模式与检查结果产出执行计划（零 IO、零 Android 依赖，可穷举单测）。
     *
     * @param mode             用户模式（AUTO / PATCH / FULL）
     * @param result           检查更新结果（Available —— UpToDate / Failed 由调用方分流）
     * @param delivery         通道交付声明（可选元数据；不参与矩阵裁决，只细化人话原因）
     * @param baseApkAvailable 本机安装包基线可得（由 UI 侧以布尔传入，Android 依赖隔离）
     */
    fun resolve(
        mode: UpdateMode,
        result: UpdateCheckResult.Available,
        delivery: DeliveryInfo? = null,
        baseApkAvailable: Boolean = true,
    ): UpdatePlan {
        val chain = result.patchChain
        val chainVerdict = evaluateChain(result, baseApkAvailable)
        val chainUsable = chainVerdict == ChainVerdict.USABLE
        val hasFull = result.manifest.download != null
        val fullSizeBytes = result.manifest.download?.sizeBytes ?: 0L
        // delivery 通道面声明（显式入参优先，缺省回退 manifest 内嵌字段 ——
        // 调用方两形态等价；仅细化人话原因，不参与矩阵裁决）。
        val effectiveDelivery = delivery ?: result.manifest.delivery
        val hops = chain.size
        return when (mode) {
            UpdateMode.FULL -> if (hasFull) {
                UpdatePlan(
                    UpdatePlanKind.FULL_APK, mode, fullSizeBytes = fullSizeBytes,
                    chainVerdict = chainVerdict, chainHops = hops,
                )
            } else {
                UpdatePlan(
                    UpdatePlanKind.UNAVAILABLE, mode, reason = "通道未发布整包资产",
                    chainVerdict = chainVerdict, chainHops = hops,
                )
            }

            UpdateMode.PATCH -> if (chainUsable) {
                UpdatePlan(
                    UpdatePlanKind.PATCH_CHAIN, mode, chain = chain,
                    chainVerdict = chainVerdict, chainHops = hops,
                )
            } else {
                UpdatePlan(
                    UpdatePlanKind.UNAVAILABLE,
                    mode,
                    reason = patchUnavailableReason(result, effectiveDelivery, baseApkAvailable),
                    chainVerdict = chainVerdict,
                    chainHops = hops,
                )
            }

            UpdateMode.AUTO -> if (chainUsable) {
                UpdatePlan(
                    UpdatePlanKind.PATCH_CHAIN,
                    mode,
                    chain = chain,
                    allowSilentFallback = true,
                    chainVerdict = chainVerdict,
                    chainHops = hops,
                )
            } else if (hasFull) {
                UpdatePlan(
                    UpdatePlanKind.FULL_APK,
                    mode,
                    allowSilentFallback = true,
                    fullSizeBytes = fullSizeBytes,
                    chainVerdict = chainVerdict,
                    chainHops = hops,
                )
            } else {
                UpdatePlan(
                    UpdatePlanKind.UNAVAILABLE, mode, reason = "通道暂无可用更新资产",
                    chainVerdict = chainVerdict, chainHops = hops,
                )
            }
        }
    }

    /**
     * 补丁链四判据（顺序即归因优先级）：
     * 链空 → 缺双摘要 → 链尾漂移 → 基线 APK 不可得 → 可用。
     * 纯函数、零 IO，诊断 extra 与矩阵裁决共用同一结论。
     */
    fun evaluateChain(
        result: UpdateCheckResult.Available,
        baseApkAvailable: Boolean = true,
    ): ChainVerdict {
        val chain = result.patchChain
        return when {
            chain.isEmpty() -> ChainVerdict.EMPTY
            chain.any { it.baseSha256.isNullOrBlank() || it.targetSha256.isNullOrBlank() } ->
                ChainVerdict.MISSING_DIGEST
            chain.last().toTag != result.manifest.resolvedTag -> ChainVerdict.TAIL_DRIFT
            !baseApkAvailable -> ChainVerdict.BASE_UNAVAILABLE
            else -> ChainVerdict.USABLE
        }
    }

    /** PATCH 档不可用时的人话原因（细分：基线不可得 / 无资产 / 链不完整）。 */
    private fun patchUnavailableReason(
        result: UpdateCheckResult.Available,
        delivery: DeliveryInfo?,
        baseApkAvailable: Boolean,
    ): String = when {
        !baseApkAvailable -> "无法定位本机安装包基线"
        result.patchChain.isNotEmpty() -> "补丁链校验未过（缺摘要或链尾漂移）"
        delivery?.patch == false -> "通道声明本版为整包交付"
        else -> "通道暂无增量补丁资产"
    }
}
