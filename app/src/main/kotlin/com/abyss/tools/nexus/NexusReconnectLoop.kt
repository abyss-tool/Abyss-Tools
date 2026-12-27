package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.ReconnectPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 一次探测的结果：新状态，以及（自动重连中失败时）下一步应等待的重试计划。 */
internal data class ProbeOutcome(
    val state: NexusRuntimeState,
    val nextRetry: ReconnectPlan?,
)

/**
 * 自动重连循环的纯 JVM 内核（无 Android 依赖，可单测）。
 *
 * 只负责「等待 → 重探 → 发布状态 → 审计 → 取下一步计划」：重探失败时调用方的探测
 * 已经推进退避并给出下一步计划，循环据此继续或结束（用尽即 Failed，状态由探测写入）。
 * 循环自己不取消自己；结束时只清理自己占的槽位 —— 期间若已被新一轮重连或手动重探
 * 替换，旧循环结束时不动新槽位。
 */
internal class NexusReconnectLoop(
    private val scope: CoroutineScope,
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val clock: () -> Long = System::currentTimeMillis,
    private val audit: ((NexusAuditEvent) -> Unit)? = null,
) {
    private var current: Job? = null

    /** 是否有重连循环在跑。 */
    @get:Synchronized
    val isRunning: Boolean
        get() = current?.isActive == true

    /** 取消未决的重连循环（手动重探时调用），槽位随之清空。 */
    @Synchronized
    fun cancelPending() {
        current?.cancel()
        current = null
    }

    /**
     * 启动重连循环，替换未决的旧循环。调用方须持有自己的锁，与 [cancelPending] 互斥。
     *
     * @param first 第一次重试的等待计划
     * @param attempt 一次重探（按「自动重连中的一次尝试」语义推进退避）
     * @param publish 状态发布出口
     */
    @Synchronized
    fun start(first: ReconnectPlan, attempt: suspend () -> ProbeOutcome, publish: (NexusRuntimeState) -> Unit) {
        current?.cancel()
        val job = scope.launch {
            var plan: ReconnectPlan? = first
            while (isActive) {
                val currentPlan = plan ?: break
                wait(currentPlan.delayMs)
                val outcome = attempt()
                publish(outcome.state)
                val following = outcome.nextRetry
                audit?.invoke(
                    NexusAuditEvent(
                        kind = NexusAuditKind.RECONNECT,
                        atEpochMs = clock(),
                        detail = if (following == null) {
                            "reconnect attempt #${currentPlan.attempt} finished: ${outcome.state.phase}"
                        } else {
                            "reconnect attempt #${currentPlan.attempt} finished: ${outcome.state.phase}; next #${following.attempt}"
                        },
                    ),
                )
                plan = following
            }
        }
        current = job
        job.invokeOnCompletion { clearIfCurrent(job) }
    }

    @Synchronized
    private fun clearIfCurrent(job: Job) {
        if (current === job) current = null
    }
}
