package com.abyss.tools.core.anur

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 一条总线消息。`event` 永远是带命名空间的全名（`<模块 id>:<事件名>`），
 * `payload` 是纯 JSON 文本（≤ 4 KiB）—— 总线上只传数据，不传代码。
 */
data class AnurBusMessage(
    val event: String,
    val payload: String,
    val fromModuleId: String,
    val atMs: Long,
) {
    /** 事件名里的命名空间部分（发布模块 id）。 */
    val namespace: String get() = event.substringBefore(':')

    /** 去掉命名空间的短名。 */
    val shortName: String get() = event.substringAfter(':')

    fun matches(subscription: String, subscriberId: String): Boolean {
        val full = if (':' in subscription) subscription else "$subscriberId:$subscription"
        return full == event
    }
}

sealed interface AnurBusResult {
    data class Published(val receivers: Int) : AnurBusResult

    data class Rejected(val reason: String) : AnurBusResult
}

/** 连线图上的一条线：一个事件，谁在发，谁在收。 */
data class AnurBusLink(
    val event: String,
    val publishers: List<String>,
    val subscribers: List<String>,
) {
    /** 只有发没有收（或反之）的线在图上画成虚线，提示用户「这里可以连一根」。 */
    val dangling: Boolean get() = publishers.isEmpty() || subscribers.isEmpty()
}

/**
 * 模块间总线（进程内）。这是「单个玩具只能玩一次，能组合的玩具能玩一年」的落地：
 * 一个模块发事件，别的模块订阅 —— 比如「番茄钟」在专注结束时发 `focus.done`，
 * 「夜间模式」收到后自动调暗屏幕。
 *
 * 三条护栏：payload ≤ 4 KiB、单模块 10 秒 30 条、单模块最多 16 个订阅。
 * 命名空间强制带模块 id：模块只能往自己的命名空间里发，订阅别人必须写全名。
 */
class AnurBus(
    private val maxPayloadBytes: Int = AnurSpec.BUS_MAX_PAYLOAD_BYTES,
    private val rateLimit: Int = AnurSpec.BUS_RATE_LIMIT,
    private val windowMs: Long = AnurSpec.BUS_RATE_WINDOW_MS,
    private val maxSubscriptions: Int = AnurSpec.BUS_MAX_SUBSCRIPTIONS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val subscriptions = HashMap<String, MutableSet<String>>()
    private val emitters = HashMap<String, HashSet<String>>()
    private val publishTimes = HashMap<String, ArrayList<Long>>()
    private var publishedCount = 0L

    private val _messages = MutableSharedFlow<AnurBusMessage>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** 全部已发布的消息；订阅方自己按 [AnurBusMessage.matches] 过滤。慢的订阅者丢旧消息，不拖垮别人。 */
    val messages: SharedFlow<AnurBusMessage> = _messages.asSharedFlow()

    private val _version = MutableStateFlow(0L)

    /** 连线图每变一次（新订阅 / 新发布方 / 撤销）加一：接线台页面跟着它刷新，不用定时轮询。 */
    val version: StateFlow<Long> = _version.asStateFlow()

    val published: Long get() = synchronized(lock) { publishedCount }

    /** 把发布方的短名补全成带命名空间的全名。 */
    fun namespaced(moduleId: String, event: String): String = if (':' in event) event else "$moduleId:$event"

    /**
     * 订阅：写全名（`com.example.weather:rain.start`）订阅别人的事件；不带冒号
     * 表示订阅自己命名空间里的事件。重复订阅幂等。
     */
    fun subscribe(moduleId: String, event: String): Boolean {
        if (!EVENT.matches(event)) return false
        return synchronized(lock) {
            val set = subscriptions.getOrPut(moduleId) { HashSet() }
            val full = namespaced(moduleId, event)
            if (full in set) return true
            if (set.size >= maxSubscriptions) return false
            set.add(full)
            bump()
            true
        }
    }

    fun unsubscribe(moduleId: String, event: String) {
        synchronized(lock) {
            val set = subscriptions[moduleId] ?: return@synchronized
            if (!set.remove(namespaced(moduleId, event))) return@synchronized
            if (set.isEmpty()) subscriptions.remove(moduleId)
            bump()
        }
    }

    /** 模块运行结束：撤销它的全部订阅（订阅不跨运行存活，避免幽灵监听）。 */
    fun release(moduleId: String) {
        synchronized(lock) {
            if (subscriptions.remove(moduleId)?.isNotEmpty() == true) bump()
        }
    }

    suspend fun publish(moduleId: String, event: String, payload: String): AnurBusResult {
        if (!SHORT.matches(event)) {
            return AnurBusResult.Rejected("事件名「$event」不合法：只允许小写字母 / 数字 / _ . -，且不能自带命名空间（宿主会加上你的模块 id）")
        }
        val bytes = payload.toByteArray(Charsets.UTF_8).size
        if (bytes > maxPayloadBytes) return AnurBusResult.Rejected("消息体 $bytes 字节，上限 $maxPayloadBytes 字节")
        val now = clock()
        val message = AnurBusMessage("$moduleId:$event", payload, moduleId, now)
        val receivers = synchronized(lock) {
            val times = publishTimes.getOrPut(moduleId) { ArrayList() }
            times.removeAll { it <= now - windowMs }
            if (times.size >= rateLimit) return AnurBusResult.Rejected("10 秒内已发 ${times.size} 条，上限 $rateLimit 条")
            times.add(now)
            if (emitters.getOrPut(message.event) { HashSet() }.add(moduleId)) bump()
            publishedCount++
            subscriptions.values.count { message.event in it }
        }
        _messages.emit(message)
        return AnurBusResult.Published(receivers)
    }

    /** 模块此刻的订阅（全名）。 */
    fun subscriptionsOf(moduleId: String): List<String> = synchronized(lock) { subscriptions[moduleId].orEmpty().toList() }

    /** 连线图数据：每个事件一条线（本次宿主会话里观察到的发布方与当前的订阅方）。 */
    fun links(): List<AnurBusLink> = synchronized(lock) {
        val events = emitters.keys + subscriptions.values.flatten().toSet()
        events.sorted().map { event ->
            AnurBusLink(
                event = event,
                publishers = emitters[event].orEmpty().sorted(),
                subscribers = subscriptions.filterValues { event in it }.keys.sorted(),
            )
        }
    }

    /** 端点 = 出现在连线图里的模块。 */
    fun endpoints(): List<String> = links().flatMap { it.publishers + it.subscribers }.distinct().sorted()

    fun forget(moduleId: String) {
        synchronized(lock) {
            subscriptions.remove(moduleId)
            publishTimes.remove(moduleId)
            emitters.entries.forEach { it.value.remove(moduleId) }
            emitters.entries.removeIf { it.value.isEmpty() }
            bump()
        }
    }

    fun reset() {
        synchronized(lock) {
            subscriptions.clear()
            emitters.clear()
            publishTimes.clear()
            publishedCount = 0
            bump()
        }
    }

    private fun bump() {
        _version.value = _version.value + 1
    }

    companion object {
        /** 全名：`<模块 id>:<短名>` 或模块自身命名空间里的短名。 */
        private val EVENT = Regex("^[a-z0-9](?:[a-z0-9_.]{0,254})?(?::[a-z0-9][a-z0-9_.-]{0,95})?$")

        /** 发布用的短名（不能带冒号）。 */
        private val SHORT = Regex("^[a-z0-9][a-z0-9_.-]{0,95}$")
    }
}
