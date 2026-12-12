package com.abyss.tools.nexus

import android.os.IBinder
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusPhase
import com.abyss.tools.core.privilege.NexusSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
) {
    /** 转成取权快照：只有 Binder 在且服务自报 Ready 时才允许放行（fail-closed）。 */
    fun toSnapshot(): NexusSnapshot = NexusSnapshot(
        phase = if (binderAlive && phase == NexusPhase.Ready) NexusPhase.Ready else NexusPhase.Dead,
        capabilities = if (binderAlive && phase == NexusPhase.Ready) capabilities else emptySet(),
        note = note,
        serverUid = uid,
        probedAtEpochMs = probedAtEpochMs,
    )
}

/**
 * 归墟 Binder 监控：发现服务 / 读运行信息 / 挂死亡回调。
 *
 * 纪律：
 *  - 探测失败一律保守降级（Idle/Dead），不猜 Ready；
 *  - 每次成功 bind 都重新挂 death recipient，旧回调先 unlink；
 *  - 所有 binder 调用包在 runCatching，异常转人话 note，不抛到 UI。
 */
class NexusRuntimeMonitor(
    private val scope: CoroutineScope,
    private val serviceBinder: () -> IBinder? = { NexusServiceManager.getService() },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(NexusRuntimeState())
    val state: StateFlow<NexusRuntimeState> = _state.asStateFlow()

    private var recipient: IBinder.DeathRecipient? = null
    private var boundBinder: IBinder? = null

    fun refresh() {
        scope.launch {
            val next = withContext(Dispatchers.Default) { probe() }
            _state.value = next
        }
    }

    /** 同步探测（供已在外层协程/后台线程的调用方使用；UI 不要直接调）。 */
    fun probe(): NexusRuntimeState {
        val binder = runCatching { serviceBinder() }.getOrNull()
            ?: return NexusRuntimeState(
                phase = NexusPhase.Idle,
                note = "未检测到 abyss_nexus 服务（未启动或未激活）",
                probedAtEpochMs = clock(),
            )

        val api = INexusRuntime.Stub.asInterface(binder)
        val info = runCatching { api.getRuntimeInfo() }.getOrNull()
            ?: return NexusRuntimeState(
                phase = NexusPhase.Dead,
                binderAlive = false,
                note = "Binder 调用失败，服务可能刚退出",
                probedAtEpochMs = clock(),
            )

        rebindDeath(binder)
        return NexusRuntimeState(
            phase = NexusPhase.Ready,
            binderAlive = true,
            uid = info.uid,
            pid = info.pid,
            niceName = info.niceName,
            capabilities = NexusCapability.fromCodes(info.capabilities) ?: emptySet(),
            note = null,
            probedAtEpochMs = clock(),
        )
    }

    private fun rebindDeath(binder: IBinder) {
        val oldRecipient = recipient
        val oldBinder = boundBinder
        if (oldRecipient != null && oldBinder != null) {
            runCatching { oldBinder.unlinkToDeath(oldRecipient, 0) }
        }
        val newRecipient = IBinder.DeathRecipient {
            _state.value = NexusRuntimeState(
                phase = NexusPhase.Dead,
                binderAlive = false,
                note = "abyss_nexus Binder 已死亡，等待重连",
                probedAtEpochMs = clock(),
            )
        }
        runCatching { binder.linkToDeath(newRecipient, 0) }
        recipient = newRecipient
        boundBinder = binder
    }
}
