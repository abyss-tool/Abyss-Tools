package com.abyss.tools.core.statusbar

import com.abyss.tools.core.common.Capability

/**
 * N-SBAR-001 · 启动策略（DC-023 `launch` 节的纯函数形态）。
 *
 * 三档策略：
 *  - [LaunchStrategy.MANUAL]：每项功能只试用户指定的**一种**方式，失败即报错，不兜底；
 *  - [LaunchStrategy.AUTO_FALLBACK]（默认）：按用户排序依次尝试，**成功即停**（单活，省电、不叠窗）；
 *  - [LaunchStrategy.ONLY_SPECIFIED]：白名单内**全部可用方式同开**（多显示面，供极客 / 多屏场景）。
 */
data class LaunchPolicy(
    val strategy: LaunchStrategy = LaunchStrategy.AUTO_FALLBACK,
    val manualChoice: Map<FeatureId, MethodId> = emptyMap(),
    val order: Map<FeatureId, List<MethodId>> = emptyMap(),
    val allowlist: Map<FeatureId, List<MethodId>> = emptyMap(),
    val cooldownMs: Long = 800,
    val maxRetries: Int = 2,
) {
    /** 某功能在当前策略下的候选显示面（未过滤；缺失的顺序回落注册表默认序）。 */
    fun candidatesOf(feature: FeatureId): List<MethodId> = when (strategy) {
        LaunchStrategy.MANUAL -> listOfNotNull(manualChoice[feature])
        LaunchStrategy.AUTO_FALLBACK -> order[feature] ?: LaunchRegistry.defaultOrder(feature)
        LaunchStrategy.ONLY_SPECIFIED -> allowlist[feature] ?: emptyList()
    }

    /** 本策略下某功能是否允许同时点亮多个显示面。 */
    val multiSurface: Boolean get() = strategy == LaunchStrategy.ONLY_SPECIFIED

    companion object {
        /** 从契约还原策略：列表 → 映射（契约校验已保证同功能至多一条）。 */
        fun from(contract: StatusBarContract): LaunchPolicy {
            val launch = contract.launch
            return LaunchPolicy(
                strategy = launch.strategy,
                manualChoice = launch.manualChoice.associate { it.feature to it.method },
                order = launch.order.associate { it.feature to it.methods },
                allowlist = launch.allowlist.associate { it.feature to it.methods },
                cooldownMs = launch.cooldownMs,
                maxRetries = launch.maxRetries,
            )
        }
    }
}

/** 一条跳过 / 不可用原因（[method] 为 null = 功能级原因）。 */
data class PlanReason(val feature: FeatureId, val method: MethodId?, val message: String)

/** 一项功能的执行计划。 */
data class PlannedFeature(
    val feature: FeatureId,
    /** 已解析到的数据源（依赖名 → 方式）。 */
    val dataSources: Map<String, MethodId>,
    /** 将按序尝试（或同开）的显示面。 */
    val display: List<MethodId>,
    val reasons: List<PlanReason>,
) {
    val runnable: Boolean get() = display.isNotEmpty()
}

data class LaunchPlan(val features: List<PlannedFeature>) {
    val runnableFeatures: List<PlannedFeature> get() = features.filter { it.runnable }
    val allReasons: List<PlanReason> get() = features.flatMap { it.reasons }
    val isEmpty: Boolean get() = runnableFeatures.isEmpty()

    companion object {
        val EMPTY = LaunchPlan(emptyList())
    }
}

/**
 * 覆盖层闸门探测结果（N-SBAR-002 `planLaunch` ⓪ 的输入）。
 *
 *  - [ownerFree]：状态栏覆盖层所有权空闲或归本功能（信号显示伪装持有即 false，R0）；
 *  - [geometryReady]：几何可探测（尺寸可得；信任分级由裁决器按 L0–L3 保守处理）。
 * 两者都只约束 `OVERLAY_BAR`；未探测（null）一律按不可用处理（fail-closed）。
 */
data class OverlayGateProbe(val ownerFree: Boolean, val geometryReady: Boolean) {
    companion object {
        val READY = OverlayGateProbe(ownerFree = true, geometryReady = true)
    }
}

/** 覆盖层闸门未探测时的拒绝人话（未探测一律按不可用处理，fail-closed）。 */
const val OVERLAY_GATE_UNPROBED = "状态栏覆盖层所有权未探测"

/**
 * 决策纯函数：给定能力快照 + 策略 + 探测结果 → 有序可执行方法表（零 Android 调用）。
 *
 * 过滤顺序（任一不满足即跳过并记原因，**不静默丢弃**）：
 *  ⓪ 覆盖层单活所有权 / 几何可用性（只约束 `OVERLAY_BAR`）→ ① 未登记为该功能的显示面
 *  → ② 实验性方式不进自动兜底 → ③ 本批次未接线
 *  → ④ 能力不足（`caps ⊇ required`，与 ARC-011 放行公式同构）→ ⑤ 探测不通过。
 * 数据依赖列整列不可用 = 该功能无数据源，不进尝试序列。
 */
fun planLaunch(
    enabled: Set<FeatureId>,
    caps: Set<Capability>,
    policy: LaunchPolicy,
    probes: Map<MethodId, MethodProbe>,
    overlayGate: OverlayGateProbe? = null,
): LaunchPlan {
    // 单一拒绝判据：显示面与数据源共用（null = 可用）。未探测一律按不可用处理（fail-closed）。
    fun rejection(method: LaunchMethod): String? {
        // ⓪ 覆盖层闸门：所有权被占用优先于几何（R0 先于 R1）；未探测即不可用。
        // 独立前置检查而非 when 的一个分支 —— 闸门就绪时必须继续走 ①~⑤，
        // 写成分支会让 null 直接终结判定（无悬浮窗授权也能选中覆盖层，单测钉死）。
        if (method.id == MethodId.OVERLAY_BAR) {
            val gate = overlayGate ?: return OVERLAY_GATE_UNPROBED
            if (!gate.ownerFree) return ProbeReasons.OVERLAY_OWNER_BUSY
            if (!gate.geometryReady) return ProbeReasons.text(ProbeKind.OVERLAY_GEOMETRY)
        }
        return when {
        !method.wired -> ProbeReasons.NOT_WIRED
        !caps.containsAll(method.required) ->
            "缺少：" + method.required.filter { it !in caps }.joinToString("、") { it.label }
        method.probe == ProbeKind.ALWAYS -> null
        else -> {
            val probe = probes[method.id]
            when {
                probe == null -> ProbeReasons.text(method.probe)
                !probe.ok -> probe.reason.ifBlank { ProbeReasons.text(method.probe) }
                else -> null
            }
        }
        }
    }

    val features = FeatureId.entries.filter { it in enabled }.map { feature ->
        val reasons = ArrayList<PlanReason>()
        val sources = LinkedHashMap<String, MethodId>()
        LaunchRegistry.dataOf(feature).forEachIndexed { index, candidates ->
            val chosen = candidates.firstOrNull { rejection(LaunchRegistry.method(it)) == null }
            if (chosen != null) {
                sources["依赖$index"] = chosen
            } else {
                val detail = candidates.joinToString(" / ") { id ->
                    val method = LaunchRegistry.method(id)
                    "${method.label}（${rejection(method)}）"
                }
                reasons.add(PlanReason(feature, null, "无可用数据源：$detail"))
            }
        }
        val display = if (reasons.isNotEmpty()) {
            emptyList()
        } else {
            val eligible = policy.candidatesOf(feature).distinct()
                .filter { it in LaunchRegistry.displaysOf(feature) }
                .mapNotNull { methodId ->
                    val method = LaunchRegistry.method(methodId)
                    // 未接线的先报「规划中」（更根本的事实）；已接线的实验性方式在自动兜底下须显式指定
                    val why = if (method.experimental && method.wired && policy.strategy == LaunchStrategy.AUTO_FALLBACK) {
                        "实验性方式不进自动兜底，需手动指定"
                    } else {
                        rejection(method)
                    }
                    if (why == null) {
                        methodId
                    } else {
                        reasons.add(PlanReason(feature, methodId, why))
                        null
                    }
                }
            if (policy.multiSurface) eligible else eligible.take(1)
        }
        PlannedFeature(feature, sources, display, reasons)
    }
    return LaunchPlan(features)
}

/**
 * 并发闸门 + 冷却 + 重试预算（纯状态机，时钟注入可单测）。
 *
 *  - [tryEnter]：同一时刻只放行一个启动请求（`gateConcurrency = 1`，不叠加窗口）；
 *  - 冷却 [cooldownMs]：两次尝试之间至少间隔（防重试风暴）；
 *  - [noteFailure]：按方式计失败次数，超过 [maxRetries] 即不再放行。
 */
class LaunchGate(
    private val cooldownMs: Long,
    private val maxRetries: Int,
    private val now: () -> Long,
) {
    private var held = false
    private var lastAttemptAt = Long.MIN_VALUE
    private val failures = HashMap<MethodId, Int>()

    /** 试图独占闸门；已被占用返回 false（调用方应提示「正在启动，请稍候」而不是排队叠加）。 */
    @Synchronized
    fun tryEnter(): Boolean {
        if (held) return false
        held = true
        return true
    }

    @Synchronized
    fun leave() {
        held = false
    }

    /** 距下一次允许尝试还需等待的毫秒数（0 = 可以立即开始）。 */
    @Synchronized
    fun cooldownRemainingMs(): Long {
        if (lastAttemptAt == Long.MIN_VALUE) return 0
        return (cooldownMs - (now() - lastAttemptAt)).coerceAtLeast(0)
    }

    /** 记一次尝试；需先满足 [cooldownRemainingMs] 为 0（返回 false 表示冷却中）。 */
    @Synchronized
    fun beginAttempt(method: MethodId): Boolean {
        if (cooldownRemainingMs() > 0) return false
        lastAttemptAt = now()
        return true
    }

    /** 该方式是否仍有重试预算。 */
    @Synchronized
    fun mayTry(method: MethodId): Boolean = (failures[method] ?: 0) <= maxRetries

    /** 记一次失败；返回 true = 还可以重试，false = 预算耗尽。 */
    @Synchronized
    fun noteFailure(method: MethodId): Boolean {
        val count = (failures[method] ?: 0) + 1
        failures[method] = count
        return count <= maxRetries
    }

    @Synchronized
    fun resetRetries() {
        failures.clear()
    }
}
