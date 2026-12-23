package com.abyss.tools.feature.clipboard

import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.shell.ClipboardChannelListener
import com.abyss.tools.core.shell.ClipboardChannelState
import com.abyss.tools.core.shell.ClipboardClipEvent
import com.abyss.tools.core.shell.ClipboardShellGateway
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 「后台记录」开关的持久化（Android 侧由 SharedPreferences 实现）。 */
interface ClipboardCapturePreference {
    val backgroundEnabled: Boolean

    fun setBackgroundEnabled(enabled: Boolean)
}

/**
 * 剪贴板历史进程级协调器（N-CLP-001）：唯一写入 `history.json` 的入口。
 *
 * 为什么是进程级单例：后台捕获（Shizuku 用户服务）必须在页面关闭后继续记录，
 * 而前台捕获只活在页面生命周期里 —— 两条入口汇聚到这里串行落盘，否则
 * 「读-改-写」并发会互相覆盖丢记录（与 BlueprintStore 的 NB-17 同因）。
 *
 * 两档捕获共用同一条去重规则：同一段内容先由前台监听、再由后台服务各推一次时，
 * 第二次只更新时间，不会出现重复条目。
 *
 * 失败口径（fail-closed，不静默吞错）：
 *  - 历史读档失败 → [history] 落 `UiState.Error`，此后拒绝一切记录与修改，
 *    直到用户清空（原文件保留，可自愈重建）；
 *  - 落盘失败 → 内存态照常更新，[saveError] 给出人话（改动重启后丢失）；
 *  - 历史已满且全部置顶 → 新内容拒收并计入 [rejectedWhileFull]（页面横幅）。
 *
 * 本类不含 Android 类型，单测可用假通道与临时目录直接覆盖。
 */
class ClipboardHub(
    private val file: ClipboardHistoryFile,
    private val channel: ClipboardShellGateway,
    private val preference: ClipboardCapturePreference,
    /** 写系统剪贴板（点击条目复制回去）；可能抛 SecurityException，由调用方上屏。 */
    private val writeClipboard: (String) -> Unit,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val mutex = Mutex()

    private val _history = MutableStateFlow<UiState<List<ClipboardItem>>>(UiState.Loading)

    /** 历史快照（三态：加载中 / 读档失败可自愈 / 数据，展示序）。 */
    val history: StateFlow<UiState<List<ClipboardItem>>> = _history.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)

    /** 最近一次落盘失败的人话原因；null = 磁盘与内存一致。 */
    val saveError: StateFlow<String?> = _saveError.asStateFlow()

    private val _backgroundEnabled = MutableStateFlow(preference.backgroundEnabled)

    /** 「后台记录」开关（持久化，默认关）。 */
    val backgroundEnabled: StateFlow<Boolean> = _backgroundEnabled.asStateFlow()

    /** 后台通道运行态（透传网关，页面只消费这一份）。 */
    val channelState: StateFlow<ClipboardChannelState>
        get() = channel.state

    private val _rejectedWhileFull = MutableStateFlow(0)

    /** 历史写满且全部置顶期间被拒收的条数（大于 0 时页面横幅提示）。 */
    val rejectedWhileFull: StateFlow<Int> = _rejectedWhileFull.asStateFlow()

    /** 后台事件入口：单消费者串行处理，保证多条内容按到达顺序入史。 */
    private val incoming = Channel<ClipboardClipEvent>(Channel.UNLIMITED)

    private val backgroundListener = object : ClipboardChannelListener {
        override fun onClip(event: ClipboardClipEvent) {
            // 网关工作线程：只入队，落盘由下面的单消费者协程完成。
            if (incoming.trySend(event).isFailure) {
                // 队列只会在关闭后拒收（本类从不关闭它）：退回直接记录，不丢内容。
                scope.launch { record(event.text, event.truncated) }
            }
        }

        override fun onError(message: String) {
            // 失败原因已落在 channelState（Failed / Unavailable 带人话），
            // 页面据此横幅、Android 接线层据此落诊断，这里不重复上屏。
        }
    }

    init {
        val initialLoad = scope.launch {
            mutex.withLock { loadLocked() }
        }
        scope.launch {
            // 首次读档完成前不消费事件：否则加载窗口内到达的内容会被当作「历史不可用」丢弃。
            initialLoad.join()
            for (event in incoming) {
                record(event.text, event.truncated)
            }
        }
        if (_backgroundEnabled.value) {
            startBackgroundCapture()
        }
    }

    // ── 读取 ──────────────────────────────────────────────────────────

    /** 重新读档（读档失败后的重试入口）。 */
    fun retryLoad() {
        scope.launch {
            mutex.withLock {
                _history.value = UiState.Loading
                loadLocked()
            }
        }
    }

    fun dismissRejectedNotice() {
        _rejectedWhileFull.value = 0
    }

    // ── 变更（全部串行）───────────────────────────────────────────────

    /** 记录一次剪贴板内容（前台监听与后台服务共用入口）。 */
    suspend fun record(text: String, truncated: Boolean) {
        mutex.withLock {
            val base = loadedItemsOrNull() ?: return@withLock
            val outcome = ClipboardHistoryStore.record(base, text, truncated, clock())
            if (outcome.overflow) {
                _rejectedWhileFull.value += 1
                return@withLock
            }
            if (!outcome.changed) {
                return@withLock
            }
            _history.value = UiState.Data(outcome.items)
            persist(outcome.items)
        }
    }

    /**
     * 把条目复制回系统剪贴板，并把它提到「最近一条」。
     * 返回 false = 历史不可用或条目已不存在；写剪贴板抛出的异常原样上抛。
     */
    suspend fun copyBack(id: Long): Boolean {
        mutex.withLock {
            val base = loadedItemsOrNull() ?: return false
            val item = base.firstOrNull { it.id == id } ?: return false
            // 先写剪贴板再更新时间：写入失败时历史保持原样，不留下「时间更新了
            // 却没复制成功」的假象。
            writeClipboard(item.text)
            val touched = ClipboardHistoryStore.touch(base, id, clock())
            _history.value = UiState.Data(touched)
            persist(touched)
            return true
        }
    }

    suspend fun delete(id: Long) {
        commit { ClipboardHistoryStore.remove(it, id) }
    }

    suspend fun togglePin(id: Long) {
        commit { ClipboardHistoryStore.togglePin(it, id, clock()) }
    }

    /** 清空历史（含置顶）。读档失败状态下同样可用 —— 删除坏文件即自愈重建。 */
    suspend fun clear() {
        mutex.withLock {
            val deleted = withContext(ioDispatcher) { file.delete() }
            val failure = deleted.exceptionOrNull()
            if (failure == null) {
                _saveError.value = null
                _rejectedWhileFull.value = 0
                _history.value = UiState.Data(emptyList())
            } else {
                val reason = "清空失败：${failure.message ?: failure.javaClass.simpleName}"
                _saveError.value = reason
                if (_history.value is UiState.Error) {
                    _history.value = UiState.Error(reason, retryable = false)
                }
            }
        }
    }

    // ── 后台捕获开关 ──────────────────────────────────────────────────

    /** 切换「后台记录」：持久化并即时启停后台通道（值未变化时不动通道）。 */
    fun setBackgroundEnabled(enabled: Boolean) {
        if (_backgroundEnabled.value == enabled) return
        if (preference.backgroundEnabled != enabled) {
            preference.setBackgroundEnabled(enabled)
        }
        _backgroundEnabled.value = enabled
        if (enabled) {
            startBackgroundCapture()
        } else {
            channel.stop()
        }
    }

    /**
     * Shizuku 状态变化（binder 送达 / 授权完成 / 服务重启）时调用：开关开着
     * 就再试一次拉起后台通道（网关内部幂等，运行中不会重复绑定）。
     */
    fun refreshBackgroundCapture() {
        if (_backgroundEnabled.value) {
            startBackgroundCapture()
        }
    }

    private fun startBackgroundCapture() {
        channel.start(backgroundListener)
    }

    // ── 内部 ──────────────────────────────────────────────────────────

    private suspend fun commit(transform: (List<ClipboardItem>) -> List<ClipboardItem>) {
        mutex.withLock {
            val base = loadedItemsOrNull() ?: return@withLock
            val next = transform(base)
            if (next == base) {
                return@withLock
            }
            _history.value = UiState.Data(next)
            persist(next)
        }
    }

    /** 已加载成功的历史；加载中或读档失败时返回 null（此时拒绝一切写入）。 */
    private fun loadedItemsOrNull(): List<ClipboardItem>? =
        (_history.value as? UiState.Data)?.value

    private suspend fun loadLocked() {
        val outcome = withContext(ioDispatcher) { file.load() }
        outcome.fold(
            onSuccess = { items -> _history.value = UiState.Data(ClipboardHistoryStore.sorted(items)) },
            onFailure = { e ->
                _history.value = UiState.Error(
                    message = e.message ?: e.javaClass.simpleName,
                    retryable = true,
                )
            },
        )
    }

    private suspend fun persist(items: List<ClipboardItem>) {
        val failure = withContext(ioDispatcher) { file.save(items).exceptionOrNull() }
        _saveError.value = failure?.let {
            "历史保存失败：${it.message ?: it.javaClass.simpleName}，本次改动仅在内存，重启后丢失"
        }
    }
}
