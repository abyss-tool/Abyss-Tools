package com.abyss.tools.nexus

import android.os.IBinder
import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusPhase
import com.abyss.tools.core.privilege.NexusRuntimeTracker
import com.abyss.tools.core.privilege.NexusSnapshot
import com.abyss.tools.core.privilege.ReconnectPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.CopyOnWriteArrayList

/** 归墟运行态（供控制台与 PrivilegeClient 消费）。 */
data class NexusRuntimeState(
    val phase: NexusPhase = NexusPhase.Idle,
    val binderAlive: Boolean = false,
    val uid: Int? = null,
    val pid: Int? = null,
    val niceName: String? = null,
    val capabilities: Set<NexusCapability> = emptySet(),
    val note: String? = null,
    val probedAtEpochMs: Long = 0L,
    /** 自动重连的第几次重试（0 = 未处于重连中；N-NXS-003 §5 Reconnecting）。 */
    val reconnectAttempt: Int = 0,
) {
    /**
     * 转成取权快照：只有 Binder 在且服务自报 Ready 时才采信其能力（fail-closed）。
     * 外部 Provider 的能力由 [NexusPrivilegeClient] 从统一权限快照另行并入。
     */
    fun toSnapshot(): NexusSnapshot = NexusSnapshot(
        phase = if (binderAlive && phase == NexusPhase.Ready) NexusPhase.Ready else NexusPhase.Dead,
        capabilities = if (binderAlive && phase == NexusPhase.Ready) capabilities else emptySet(),
        note = note,
        serverUid = uid,
        probedAtEpochMs = probedAtEpochMs,
    )

    /**
     * 是否就绪到可以执行命令：相位 Ready、Binder 存活、且自报 NEW_PROCESS
     * （能起新进程）。取权门面据此在归墟与 Shizuku 之间选通道；缺任何一项都
     * 不选归墟（fail-closed）。
     */
    val execReady: Boolean
        get() = binderAlive && phase == NexusPhase.Ready && NexusCapability.NEW_PROCESS in capabilities
}

/**
 * 归墟 Binder 监控：发现服务 / 读运行信息 / 挂死亡回调 / 自动重连。
 *
 * 状态机（N-NXS-003 §5）：
 *  - 探测成功 → Ready；
 *  - Binder 死亡 → Dead → 按指数退避（1s / 2s / 4s，上限 3 次）自动重探 →
 *    重连成功回到 Ready，重试用尽转 Failed（用户可见，等待重新发起）；
 *  - 重入幂等：每次成功 bind 都先摘掉旧死亡回调再挂新的；重新探测会取消未决的重连，
 *    不复用旧 Binder。
 *
 * 纪律：
 *  - 探测失败一律保守降级（Idle / Dead / Failed），不猜 Ready；
 *  - 所有 binder 调用包在 runCatching，异常转人话 note，不抛到 UI；
 *  - 迁移与判定全部交给纯 JVM 的 [NexusRuntimeTracker]，本类只做 Binder 接线与调度。
 */
class NexusRuntimeMonitor(
    private val scope: CoroutineScope,
    private val serviceBinder: () -> IBinder? = { NexusBinderRegistry.current() },
    private val clock: () -> Long = System::currentTimeMillis,
    /** 重连审计出口（可选；装配时接归墟审计桥）。 */
    private val audit: ((NexusAuditEvent) -> Unit)? = null,
) {
    private val _state = MutableStateFlow(NexusRuntimeState())
    val state: StateFlow<NexusRuntimeState> = _state.asStateFlow()

    private val tracker = NexusRuntimeTracker()

    /** Binder 死亡监听（取权侧据此让旧 grant 全部失效 —— N-NXS-003「旧 grant 被清理」）。 */
    private val deathListeners = CopyOnWriteArrayList<() -> Unit>()

    private var recipient: IBinder.DeathRecipient? = null
    private var boundBinder: IBinder? = null

    /** 重连调度循环（纯 JVM 内核，见 [NexusReconnectLoop]）；本类只做 Binder 接线。 */
    private val reconnectLoop = NexusReconnectLoop(scope, clock = clock, audit = audit)

    /** 用户 / 控制台触发的重探：取消未决重连，从头探测。 */
    fun refresh() {
        synchronized(this) {
            reconnectLoop.cancelPending()
        }
        scope.launch {
            val next = withContext(Dispatchers.Default) { probe(reconnecting = false) }
            _state.value = next
        }
    }

    /**
     * 停用常驻服务（ADR-025 撤销闭环）：经 AIDL `shutdown` 让 daemon 吊销全部 grant、释放单实例锁
     * 并退出。daemon 侧只接受归墟宿主（Binder uid 经系统反查）；调用后状态由死亡回调 / 重探收敛为 Idle。
     * daemon 若在事务回复前退出，调用方会收到 DeadObject / 事务失败——只要 Binder 随之死亡，就按
     * 「已停用」处理（停用的目的已经达成）；Binder 仍存活才是真正的失败（鉴权拒绝等），按人话返回。
     */
    suspend fun shutdown(): Result<Unit> = withContext(Dispatchers.IO) {
        val binder = runCatching { serviceBinder() }.getOrNull() // 理由：服务表读取失败等同未连接，由下方如实报错
            ?: return@withContext Result.failure(IllegalStateException("归墟常驻服务未连接——无需停用"))
        val api = INexusRuntime.Stub.asInterface(binder)
        val result = runCatching { api.shutdown() }
        if (result.isFailure && binderDiesWithin(binder, SHUTDOWN_DEATH_WAIT_MS)) {
            audit?.invoke(NexusAuditEvent(kind = NexusAuditKind.GRANT_REVOKED, atEpochMs = clock(), detail = "常驻服务已在停用时退出"))
            Result.success(Unit)
        } else {
            result.map { } // 理由：AIDL 调用失败且常驻服务仍在（鉴权拒绝等）如实返回失败原因
                .onFailure {
                    audit?.invoke(NexusAuditEvent(kind = NexusAuditKind.GRANT_REVOKED, atEpochMs = clock(), detail = it.message ?: it.javaClass.simpleName))
                }
        }
    }

    /** 等 Binder 死亡通知到达（最多 [timeoutMs]）；Binder 已死即常驻服务已退出。 */
    private suspend fun binderDiesWithin(binder: IBinder, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            if (!binder.isBinderAlive) return true
            if (System.currentTimeMillis() >= deadline) return false
            delay(SHUTDOWN_DEATH_POLL_MS)
        }
    }

    /** 注册 Binder 死亡监听（同一个监听只登记一次；监听抛异常不阻断其它监听与重连）。 */
    fun addOnBinderDead(listener: () -> Unit) {
        if (listener !in deathListeners) deathListeners += listener
    }

    /**
     * 同步探测（供已在外层协程/后台线程的调用方使用；UI 不要直接调）。
     *
     * @param reconnecting 本次探测是否属于自动重连中的一次尝试：是则失败按退避推进，
     *        用尽转 Failed；否则按首次探测处理（服务不在 → Idle，Binder 调用失败 → Dead）。
     *        归墟常驻服务尚未激活（Idle / EnvMissing / Failed）不属于可自动恢复的故障，
     *        因此只在「曾经就绪后死亡」的重连流程里推进退避，其余情形一律如实降级。
     */
    fun probe(reconnecting: Boolean = false): NexusRuntimeState = attempt(reconnecting).state

    private fun attempt(reconnecting: Boolean): ProbeOutcome {
        val binder = runCatching { serviceBinder() }.getOrNull()
        if (binder == null) {
            val reason = "未检测到 abyss_nexus 服务（未启动或未激活）"
            return failed(NexusPhase.Idle, reason, binderAlive = false, reconnecting = reconnecting)
        }

        val api = INexusRuntime.Stub.asInterface(binder)
        val info = runCatching { api.getRuntimeInfo() }.getOrNull()
        if (info == null) {
            return failed(
                NexusPhase.Dead,
                "Binder 调用失败，服务可能刚退出",
                binderAlive = false,
                reconnecting = reconnecting,
            )
        }

        synchronized(this) {
            // 只重挂死亡回调；不在这里动重连循环 —— 本方法可能正运行在重连协程里，
            // 在协程内部取消自己会让 withContext 在返回时抛 CancellationException，
            // 重连成功后的 Ready 状态就发布不出去。
            rebindDeath(binder)
        }
        return ProbeOutcome(readyState(info.uid, info.pid, info.niceName, info.capabilities), null)
    }

    @Synchronized
    private fun rebindDeath(binder: IBinder) {
        val oldRecipient = recipient
        val oldBinder = boundBinder
        if (oldRecipient != null && oldBinder != null) {
            runCatching { oldBinder.unlinkToDeath(oldRecipient, 0) }
        }
        // 回调记住自己：onBinderDied 据此识别「迟到的旧回调」（见该方法说明）
        val newRecipient = object : IBinder.DeathRecipient {
            override fun binderDied() = onBinderDied(this)
        }
        runCatching { binder.linkToDeath(newRecipient, 0) }
        recipient = newRecipient
        boundBinder = binder
    }

    /**
     * Binder 死亡回调（Binder 线程）：扇出监听 → 进入 Dead → 启动自动重连。
     *
     * 只有「当前登记的那一个」回调才算数：迟到的旧回调（已被之后某次成功探测替换）不是
     * 新的死亡 —— 否则刚恢复的 Ready 会被误判成 Dead，白白重连一次，或从第 1 次重试
     * 重新开始。重连途中重复触发的死亡回调也不是新的死亡：状态机保持重连进度，
     * 这里也不再调度。
     */
    private fun onBinderDied(deadRecipient: IBinder.DeathRecipient) {
        var repeated = false
        var exhausted = false
        val firstPlan: ReconnectPlan? = synchronized(this) {
            if (recipient !== deadRecipient) return
            recipient = null
            boundBinder = null
            deathListeners.forEach { listener -> runCatching { listener() } }
            if (!tracker.onBinderDied(DEAD_REASON)) {
                repeated = true
                null
            } else {
                // 先记下 Dead 再安排重连。StateFlow 会合并同一同步块内的连续赋值，
                // 界面通常直接看到 Reconnecting / Failed；死亡事实由 note 与审计事件留痕。
                _state.value = disconnectedState(NexusPhase.Dead)
                val plan = tracker.nextReconnect()
                exhausted = plan == null
                if (plan == null) {
                    _state.value = disconnectedState(NexusPhase.Failed)
                } else {
                    _state.value = disconnectedState(NexusPhase.Reconnecting)
                    scheduleReconnectLocked(plan)
                }
                plan
            }
        }
        if (repeated) return
        audit?.invoke(
            NexusAuditEvent(
                kind = NexusAuditKind.RECONNECT,
                atEpochMs = clock(),
                detail = when {
                    exhausted -> "binder dead; reconnect exhausted"
                    firstPlan != null -> "binder dead; reconnect #${firstPlan.attempt} in ${firstPlan.delayMs}ms"
                    else -> "binder dead"
                },
            ),
        )
    }

    /**
     * 启动自动重连循环。必须在持有本对象锁时调用。
     *
     * 循环体只负责「等待 → 重探 → 发布状态」（见 [NexusReconnectLoop]）：重探失败时
     * [attempt] 已经推进了退避并给出下一步计划，循环据此继续或结束。
     */
    private fun scheduleReconnectLocked(first: ReconnectPlan) {
        reconnectLoop.start(
            first = first,
            attempt = { withContext(Dispatchers.Default) { attempt(reconnecting = true) } },
            publish = { _state.value = it },
        )
    }

    private fun failed(
        phase: NexusPhase,
        reason: String,
        binderAlive: Boolean,
        reconnecting: Boolean,
    ): ProbeOutcome {
        val base = NexusRuntimeState(
            phase = phase,
            binderAlive = binderAlive,
            note = reason,
            probedAtEpochMs = clock(),
        )
        if (!reconnecting) {
            tracker.onServiceMissing(reason)
            return ProbeOutcome(base, null)
        }
        val plan = tracker.nextReconnect(reason)
        return ProbeOutcome(
            base.copy(
                phase = if (plan == null) NexusPhase.Failed else NexusPhase.Reconnecting,
                note = tracker.note,
                reconnectAttempt = tracker.attempt,
            ),
            plan,
        )
    }

    private fun disconnectedState(phase: NexusPhase): NexusRuntimeState = NexusRuntimeState(
        phase = phase,
        binderAlive = false,
        note = tracker.note,
        probedAtEpochMs = clock(),
        reconnectAttempt = tracker.attempt,
    )

    private fun readyState(uid: Int, pid: Int, niceName: String, caps: IntArray): NexusRuntimeState {
        tracker.onReady()
        return NexusRuntimeState(
            phase = NexusPhase.Ready,
            binderAlive = true,
            uid = uid,
            pid = pid,
            niceName = niceName,
            capabilities = NexusCapability.fromCodes(caps) ?: emptySet(),
            note = null,
            probedAtEpochMs = clock(),
            reconnectAttempt = 0,
        )
    }

    private companion object {
        const val DEAD_REASON: String = "abyss_nexus Binder 已死亡，等待重连"

        /** 停用时等常驻服务退出的上限（daemon 先回复事务再退出，这里只是兜底）。 */
        const val SHUTDOWN_DEATH_WAIT_MS: Long = 1_500L

        const val SHUTDOWN_DEATH_POLL_MS: Long = 50L
    }
}
