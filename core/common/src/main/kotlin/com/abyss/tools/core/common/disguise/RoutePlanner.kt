package com.abyss.tools.core.common.disguise

import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.DisguiseMode

/**
 * 策略路由选择内核（N-DSG-001，纯 JVM、可单测）—— 报告第六章「选择键」与
 * 「三档而非裸枚举」的代码化。
 *
 * 纯函数：输入能力快照 + 探测事实 + 本地历史 + OEM，输出主路与有界降级链；
 * 不含任何 I/O、时间或随机 —— 同输入必得同输出（可确定性单测）。
 */

/** 用户选择呈现三档（报告第六章「让用户自行选择」）。 */
enum class RouteTier(val label: String) {
    /** 省电 / 最稳：只选可自动恢复的路由（排除持久写入与手动交还）。 */
    POWER_SAFE("省电 / 最稳"),

    /** 最像：全部可用路由参与排序，优先真实态。 */
    MOST_LIKE("最像"),

    /** 只看截图：只允许仅像素 / 档案层，零系统真值写入。 */
    SCREENSHOT_ONLY("只看截图"),
}

/**
 * 选择上下文：能力快照 + 探测事实 + 本地历史 + OEM。
 *
 *  - [verifiedLayers]：某路由「已拿到回读相等证据」的最高层（报告第六章
 *    「可达层只在有验证证据时计分」）；缺省视为无证据，不计入层分；
 *  - [failureRates]：本地统计的失败率（0~100），仅本地消费，不做云端回传；
 *  - [oemTag]：厂商标识小写（如 "samsung"），用于黑名单排除。
 */
data class RouteContext(
    val capabilities: Set<Capability>,
    val verifiedLayers: Map<DisguiseRoute, EffectLayer> = emptyMap(),
    val failureRates: Map<DisguiseRoute, Int> = emptyMap(),
    val oemTag: String? = null,
)

/** 路由计划：主路 + 有界降级链（≤ [RoutePlanner.MAX_CHAIN] 条）+ 人话理由。 */
data class RoutePlan(
    val suite: DisguiseSuite,
    val primary: DisguiseRoute?,
    val chain: List<DisguiseRoute>,
    val reason: String,
)

/**
 * 五级模式 × 路由放行真值（报告第九章验收项）。
 *
 * LOW / MEDIUM 只放行零系统真值写入的 P 层路由（requires 为空），HIGH 起
 * 放行全部路由 ——「可达层随能力升级而放宽」的显式真值，避免「模式高就一定
 * 写得动系统」的错觉。
 */
object RouteModeTruth {

    fun enabledRoutes(mode: DisguiseMode): Set<DisguiseRoute> = when (mode) {
        DisguiseMode.LOW, DisguiseMode.MEDIUM -> DisguiseRoute.entries
            .filter { it.maxLayer == EffectLayer.P && it.requires.isEmpty() }
            .toSet()

        else -> DisguiseRoute.entries.toSet()
    }

    fun isEnabled(mode: DisguiseMode, route: DisguiseRoute): Boolean = route in enabledRoutes(mode)
}

/**
 * 策略路由选择（报告第六章「选择键」，纯函数）。
 *
 * 排序键（字典序，前者优先）：
 *  1. 用户显式锁定且当前可用 → 置顶（仅当锁定路由属于本套件、能力足够、
 *     未被 OEM / 档位排除时生效，否则忽略锁定回落到自动选择）；
 *  2. 已验证层 [EffectLayer.rank] 降序（无证据记 -1，永不计高层分）；
 *  3. 可达层 [EffectLayer.rank] 降序（同证据下优先宣称更高层）；
 *  4. 失败率升序（本地历史，缺省 0）；
 *  5. 恢复对称性 [RecoveryKind.rank] 升序（可写回优先）；
 *  6. 枚举 ordinal 升序（确定性兜底）。
 *
 * 降级链有界（≤ [MAX_CHAIN] 条），杜绝「无限回退」。
 */
object RoutePlanner {

    const val MAX_CHAIN = 3

    fun plan(
        suite: DisguiseSuite,
        context: RouteContext,
        tier: RouteTier = RouteTier.MOST_LIKE,
        locked: DisguiseRoute? = null,
    ): RoutePlan {
        val lockedUsable = locked?.takeIf {
            it.suite == suite &&
                it.availableWith(context.capabilities) &&
                !it.blockedFor(context.oemTag) &&
                tierAllows(it, tier)
        }

        val candidates = DisguiseRoute.bySuite(suite)
            .filter { it.availableWith(context.capabilities) }
            .filter { !it.blockedFor(context.oemTag) }
            .filter { tierAllows(it, tier) }

        if (candidates.isEmpty()) {
            return RoutePlan(
                suite = suite,
                primary = null,
                chain = emptyList(),
                reason = "无可用路由：能力不足或被档位 / OEM 排除",
            )
        }

        val ordered = candidates.sortedWith(
            compareByDescending<DisguiseRoute> { it == lockedUsable }
                .thenByDescending { verifiedRank(context, it) }
                .thenByDescending { it.maxLayer.rank }
                .thenBy { context.failureRates[it] ?: 0 }
                .thenBy { it.recovery.rank }
                .thenBy { it.ordinal },
        )

        val chain = ordered.take(MAX_CHAIN)
        val reason = when {
            lockedUsable != null -> "按用户锁定走 ${lockedUsable.name}"
            chain.size > 1 -> "按已验证层 / 可达层排序，降级链 ${chain.size} 条"
            else -> "仅一条可用路由"
        }
        return RoutePlan(suite = suite, primary = chain.first(), chain = chain, reason = reason)
    }

    private fun tierAllows(route: DisguiseRoute, tier: RouteTier): Boolean = when (tier) {
        RouteTier.POWER_SAFE -> !route.persistent && route.recovery != RecoveryKind.MANUAL_HANDOFF
        RouteTier.MOST_LIKE -> true
        RouteTier.SCREENSHOT_ONLY -> route.maxLayer == EffectLayer.P
    }

    /** 已验证层 rank；无证据记 -1（永不计高层分）。 */
    private fun verifiedRank(context: RouteContext, route: DisguiseRoute): Int =
        context.verifiedLayers[route]?.rank ?: -1
}
