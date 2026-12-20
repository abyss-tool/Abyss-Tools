package com.abyss.tools.core.privilege

/**
 * Binder 死亡后的重连退避（N-NXS-003 §5：指数退避 1s / 2s / 4s，上限 3 次）。
 *
 * 纯函数、输入显式：Android 侧只负责按返回的时长 `delay` 后重探，不做任何判定。
 */
class ReconnectPolicy(
    private val delaysMs: List<Long> = DEFAULT_DELAYS_MS,
) {
    init {
        require(delaysMs.all { it > 0L }) { "重连退避时长必须为正数：$delaysMs" }
    }

    /** 最多重试次数（用尽即转 Failed）。 */
    val maxAttempts: Int get() = delaysMs.size

    /**
     * 第 [attempt] 次重试（从 1 开始）之前应等待的时长；超出上限返回 null（不再重试）。
     */
    fun delayFor(attempt: Int): Long? {
        if (attempt < 1) return null
        return delaysMs.getOrNull(attempt - 1)
    }

    companion object {
        val DEFAULT_DELAYS_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L)
    }
}

/** 一次重连安排：等待 [delayMs] 后重探；[attempt] 是第几次重试（从 1 开始）。 */
data class ReconnectPlan(val attempt: Int, val delayMs: Long)

/**
 * 归墟运行态状态机（N-NXS-001 §6 / N-NXS-003 §5，纯 JVM 可单测）。
 *
 * 覆盖的迁移：
 *  - `Idle`（服务不存在）→ `Ready`（探测到 Binder 且可读运行信息）；
 *  - `Ready` → `Dead`（Binder 死亡回调）→ `Reconnecting`（按 [ReconnectPolicy] 重探）
 *    → `Ready`（重连成功）或 `Failed`（重试用尽）；`Dead` 是独立的中间态，
 *    由调用方先扇出再安排重连；
 *  - 重入幂等：重新探测成功即回到 Ready 并清零重试计数；死亡后再次死亡不叠加计数。
 *
 * 启动期相位（EnvMissing / Preserved / Spawning / Bound）由 starter 与首次绑定流程
 * 持有，本状态机只在「服务已存在之后」的运行期内迁移，不替 starter 猜测启动结果。
 */
class NexusRuntimeTracker(
    private val policy: ReconnectPolicy = ReconnectPolicy(),
) {
    @Volatile
    var phase: NexusPhase = NexusPhase.Idle
        private set

    /** 当前重试序号（0 = 未处于重连中）。 */
    @Volatile
    var attempt: Int = 0
        private set

    /** 最近一次状态迁移的人话说明（诊断 / 控制台展示）。 */
    @Volatile
    var note: String? = null
        private set

    /** 服务不存在（未启动 / 未激活 / 已退出且不重连）。 */
    @Synchronized
    fun onServiceMissing(reason: String): NexusPhase = transition(NexusPhase.Idle, 0, reason)

    /** 探测到 Binder 且运行信息可读。 */
    @Synchronized
    fun onReady(): NexusPhase = transition(NexusPhase.Ready, 0, null)

    /**
     * Binder 死亡：进入 Dead（可观测的独立状态，V-011）。重连由 [nextReconnect] 另行安排，
     * 便于调用方先扇出「已死亡」再扇出「重连中」。
     * 重连途中再次收到死亡回调不是一次新的死亡：保持现状、不重置也不推进重试计数
     * （死亡回调可能重复触发），此时返回 false，调用方不得再安排重连。
     *
     * @return true = 进入 Dead，调用方应接着调用 [nextReconnect]；false = 重连途中的重复回调，忽略。
     */
    @Synchronized
    fun onBinderDied(reason: String): Boolean {
        if (phase == NexusPhase.Reconnecting) return false
        transition(NexusPhase.Dead, 0, reason)
        return true
    }

    /**
     * 安排下一次重连（在 Dead 或 Reconnecting 之后调用）：按退避返回等待计划；
     * 重试用尽则转 Failed 并返回 null。不在重连流程中调用时返回 null，不做任何迁移。
     *
     * @param reason 本次重探失败的人话原因（可空；为空时沿用此前的说明）。
     */
    @Synchronized
    fun nextReconnect(reason: String? = null): ReconnectPlan? {
        if (phase != NexusPhase.Dead && phase != NexusPhase.Reconnecting) return null
        return advance(reason ?: note ?: RECONNECT_REASON)
    }

    /** 用户重新发起（控制台「重新探测」/ Root 启动）：清零重试计数，回到 Idle。 */
    @Synchronized
    fun reset(reason: String? = null): NexusPhase = transition(NexusPhase.Idle, 0, reason)

    /** 当前是否处于重连中。 */
    val reconnecting: Boolean get() = phase == NexusPhase.Reconnecting

    private fun advance(reason: String): ReconnectPlan? {
        val nextAttempt = attempt + 1
        val delay = policy.delayFor(nextAttempt)
        if (delay == null) {
            attempt = 0
            transition(NexusPhase.Failed, 0, "$reason；已重试 ${policy.maxAttempts} 次仍未恢复")
            return null
        }
        attempt = nextAttempt
        transition(NexusPhase.Reconnecting, nextAttempt, reason)
        return ReconnectPlan(attempt = nextAttempt, delayMs = delay)
    }
    private fun transition(next: NexusPhase, nextAttempt: Int, reason: String?): NexusPhase {
        phase = next
        attempt = nextAttempt
        note = reason
        return next
    }

    private companion object {
        const val RECONNECT_REASON: String = "abyss_nexus Binder 已死亡，等待重连"
    }
}
