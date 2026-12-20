package com.abyss.tools.feature.disguise

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.EffectLayer
import com.abyss.tools.core.common.disguise.EffectPresentations
import com.abyss.tools.core.common.disguise.EffectVerdict
import com.abyss.tools.core.common.disguise.RecoveryKind
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.shell.EffectState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 生效态 → UI 文案 / 徽章语气的纯映射（SHL-009，可纯 JVM 单测）。
 *
 * 纪律：[EffectState.Applied] 之外一律不得映射出绿色「已生效」语气 ——
 * Reverted 是「系统没收下，已回滚」，Blocked 是「下发层失败」，
 * ProfileOnly 是「只产出档案，无消费方」，三者都不是成功。
 */

/** 生效态 → 徽章语气（APPLIED 之外一律不得用绿色「已生效」呈现）。 */
internal fun EffectState<*>.badgeTone(): EffectBadgeTone = when (this) {
    is EffectState.Applied -> EffectBadgeTone.APPLIED
    is EffectState.Reverted -> EffectBadgeTone.REVERTED
    is EffectState.Blocked -> EffectBadgeTone.BLOCKED
    is EffectState.ProfileOnly -> EffectBadgeTone.PROFILE_ONLY
}

/**
 * 判定内核五类 → 六态徽章语气（N-DSG-002 接线）。
 * [EffectVerdict.CONFIG_WRITTEN_ONLY] / [EffectVerdict.UNVERIFIED] 走中性态，
 * 绝不映射 [EffectBadgeTone.APPLIED]；PROFILE_ONLY 仍由 [EffectState] 通道产生。
 */
internal fun EffectVerdict.badgeTone(): EffectBadgeTone = when (this) {
    EffectVerdict.APPLIED -> EffectBadgeTone.APPLIED
    EffectVerdict.CONFIG_WRITTEN_ONLY -> EffectBadgeTone.CONFIG_WRITTEN_ONLY
    EffectVerdict.UNVERIFIED -> EffectBadgeTone.UNVERIFIED
    EffectVerdict.REVERTED -> EffectBadgeTone.REVERTED
    EffectVerdict.BLOCKED -> EffectBadgeTone.BLOCKED
}

/** 判定内核 → 徽章诚实标注（与六态语气同一事实源）。 */
internal fun EffectVerdict.honestLabel(): String = EffectPresentations.of(this).honestLabel

/** 非成功态的一行人话（Applied 返回 null —— 成功文案由各页按上下文组织）。 */
internal fun EffectState<*>.failureHeadline(): String? = when (this) {
    is EffectState.Reverted -> reason
    is EffectState.Blocked -> error.humanMessage
    is EffectState.ProfileOnly -> note
    is EffectState.Applied -> null
}

/** 非成功态的技术细节（诊断回执摘要，随反馈条展示）。 */
internal fun EffectState<*>.failureDetail(): String? = when (this) {
    is EffectState.Reverted -> raw
    is EffectState.Blocked -> error.technicalDetail
    is EffectState.ProfileOnly -> null
    is EffectState.Applied -> null
}

/** 断言时刻的 HH:mm:ss（徽章「读回一致 · 16:20:05」）。 */
private val TIME_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue() = SimpleDateFormat("HH:mm:ss", Locale.US)
}

internal fun formatVerifiedAt(verifiedAtMs: Long): String =
    TIME_FORMAT.get()!!.format(Date(verifiedAtMs))

/**
 * 路由清单的一行诚实摘要（N-DSG-003，纯函数可单测）：可达层 / 能力 / 恢复代价
 * 三通道，全部取自 [DisguiseRoute] 静态元数据，UI 只渲染、不自行判定。
 */
internal data class RouteRegistryRow(
    val name: String,
    val layer: String,
    val requires: String,
    val recovery: String,
    val available: Boolean,
)

internal fun DisguiseRoute.registryRow(
    capabilities: Set<Capability>,
    oemTag: String? = null,
): RouteRegistryRow = RouteRegistryRow(
    name = name,
    layer = maxLayer.code,
    requires = if (requires.isEmpty()) "无需授权" else requires.joinToString("+") { it.label },
    recovery = recovery.label,
    available = availableWith(capabilities) && !blockedFor(oemTag),
)

/** 可达层 → 诚实说明（P 层恒「App 读真值」，R 层「读数会变」）。 */
internal fun EffectLayer.honestHint(): String = when (this) {
    EffectLayer.R -> "真实系统态 · App 读数会变"
    EffectLayer.C -> "配置写入 · 消费方未必存在"
    EffectLayer.P -> "仅显示层 · App 读真值"
}

/** 恢复代价 → 是否需写回（UI 在恢复计划卡据此解释）。 */
internal fun RecoveryKind.needsRestoreHint(): String =
    if (needsRestore) "需写回原值" else "无需写回"
