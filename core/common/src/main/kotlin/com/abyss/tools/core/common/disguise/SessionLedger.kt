package com.abyss.tools.core.common.disguise

/**
 * 会话账本（N-DSG-001，纯 JVM、可单测）—— 报告第六章「一键恢复与状态事实位」。
 *
 * 每次应用尝试留痕为 [SessionEntry]；「一键恢复」按开始时间**逆序**重放
 * （后开先关），只收录需要恢复的动作（[RecoveryKind.needsRestore]），并且同
 * 一动作多次尝试只取最后一次 —— 避免重复写回把原值冲掉。
 *
 * 纪律：回滚失败 / 被拦截的动作不进恢复计划（它们本就没有留下系统改动），
 * 会话级动作（[RecoveryKind.SESSION_ONLY]）也不需要显式恢复。
 */

/** 会话账本条目：一次应用尝试的留痕。 */
data class SessionEntry(
    val route: DisguiseRoute,
    /** 尝试序号（同一会话内递增），仅用于同秒并列时的确定性排序。 */
    val seq: Int,
    val startedAtEpochMs: Long,
    val verdict: EffectVerdict,
)

object SessionLedger {

    /** 需要恢复的判定：真的留下系统改动的三种。 */
    private val RESTORABLE = setOf(
        EffectVerdict.APPLIED,
        EffectVerdict.CONFIG_WRITTEN_ONLY,
        EffectVerdict.UNVERIFIED,
    )

    /**
     * 逆序恢复计划：返回待恢复的路由序列，后开先关。
     * 同一路由多次尝试取最后一次；仅收录 needsRestore 的动作。
     */
    fun restorePlan(entries: List<SessionEntry>): List<DisguiseRoute> {
        val latestByRoute = entries
            .filter { it.verdict in RESTORABLE }
            .filter { it.route.recovery.needsRestore }
            .groupBy { it.route }
            .map { (_, group) ->
                group.maxWith(compareBy<SessionEntry>({ it.startedAtEpochMs }, { it.seq }))
            }

        return latestByRoute
            .sortedWith(
                compareByDescending<SessionEntry> { it.startedAtEpochMs }
                    .thenByDescending { it.seq },
            )
            .map { it.route }
    }
}
