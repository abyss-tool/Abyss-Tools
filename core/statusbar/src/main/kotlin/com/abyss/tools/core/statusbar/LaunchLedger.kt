package com.abyss.tools.core.statusbar

/** 单方式终态（与 SHL-009 的 EffectState 同构：**已生效之外全部不是成功**）。 */
enum class AttemptState(val label: String) {
    APPLIED("已生效"),
    REVERTED("已回滚"),
    BLOCKED("被拦截"),
}

data class MethodAttempt(
    val feature: FeatureId,
    val method: MethodId,
    val state: AttemptState,
    /** 人话原因（失败必填；成功可空）。 */
    val message: String,
)

data class LaunchSummary(
    val applied: List<MethodAttempt>,
    /** 各功能被拦截的原因（逐条人话，UI 如实展示）。 */
    val blocked: Map<FeatureId, List<String>>,
    /** 覆盖层重叠裁决人话（N-SBAR-002：裁剪 / 降级 / 摘窗逐条上屏，不折叠成一句「失败」）。 */
    val overlap: List<String> = emptyList(),
) {
    val success: Boolean get() = applied.isNotEmpty()

    /** 全部失败 → 已产生的半生效残留全部回滚（零残留，FR-LCH-006）。 */
    val shouldRollbackAll: Boolean get() = applied.isEmpty()

    /** 生效中的显示面（去重：同一显示面只启一次）。 */
    val appliedSurfaces: List<MethodId> get() = applied.map { it.method }.distinct()
}

/**
 * 启动台账：逐方式登记终态，汇总「谁生效了 / 谁为什么被拦」。
 * 纯 Kotlin 容器，Android 侧把每次 apply→verify→rollback 的结果登记进来。
 */
class LaunchLedger {
    private val attempts = ArrayList<MethodAttempt>()

    /** 功能级拦截（如「无可用数据源」）—— 不归属某一显示面，人话原样登记。 */
    private val featureBlocks = ArrayList<Pair<FeatureId, String>>()

    /** 覆盖层重叠裁决人话（N-SBAR-002：不归属某一功能，独立成列）。 */
    private val overlapReasons = ArrayList<OverlapReason>()

    @Synchronized
    fun record(attempt: MethodAttempt) {
        attempts.add(attempt)
    }

    /** 登记重叠裁决（[OverlapReason.message] 上屏，`detail` 只进诊断）。 */
    @Synchronized
    fun recordOverlap(reasons: Collection<OverlapReason>) {
        reasons.forEach { overlapReasons.add(it) }
    }

    /** 登记功能级拦截原因（无具体显示面可归属时用；[message] 已是人话）。 */
    @Synchronized
    fun recordBlocked(feature: FeatureId, message: String) {
        featureBlocks.add(feature to message)
    }

    @Synchronized
    fun clear() {
        attempts.clear()
        featureBlocks.clear()
        overlapReasons.clear()
    }

    @Synchronized
    fun snapshot(): List<MethodAttempt> = attempts.toList()

    /** 某显示面是否已被任一功能点亮（去重：多功能共用一个覆盖层窗口）。 */
    @Synchronized
    fun surfaceApplied(method: MethodId): Boolean =
        attempts.any { it.method == method && it.state == AttemptState.APPLIED }

    @Synchronized
    fun summary(): LaunchSummary {
        val applied = attempts.filter { it.state == AttemptState.APPLIED }
        val blocked = attempts.filter { it.state != AttemptState.APPLIED }
            .groupBy({ it.feature }) { attempt -> "${methodLabel(attempt.method)}：${attempt.message}" }
            .toMutableMap()
        // 功能级原因排在最前（它解释了「为什么这项功能一个显示面都没点」）
        featureBlocks.forEach { (feature, message) ->
            blocked[feature] = listOf(message) + blocked.orEmpty()[feature].orEmpty()
        }
        return LaunchSummary(applied, blocked, overlapReasons.map { it.message }.distinct())
    }

    private fun methodLabel(method: MethodId): String = LaunchRegistry.method(method).label
}
