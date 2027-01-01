package com.abyss.tools.feature.island

import android.app.Notification
import android.media.session.MediaController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 灵动岛的数据模型与进程内总线（媒体会话 / 通知摘要）。
 *
 * 生产者是 [IslandListenerService]（通知监听，系统绑定），消费者是
 * FloatingBallService 的两个 Compose 窗口（collectAsState 订阅）与功能页。
 * 全部状态只在内存流转，进程死亡即清空。
 *
 * 隐私纪律（通知摘要）：
 *  - 标题 / 正文只保留 [IslandToast.MAX_*] 长度、只在 [IslandToastBus] 的
 *    StateFlow 里停留 [IslandToastBus.DISPLAY_MS]，到期自动清空；
 *  - 不落盘（无 SharedPreferences / 文件 / 数据库）、不写日志、不联网；
 *  - 本应用自己的通知、前台服务 / 常驻 / 分组摘要通知一律忽略（见
 *    [NotificationFilter]）。
 */
internal data class MediaNow(
    val title: String,
    /** 歌手；元数据缺失时为 null（UI 不显示占位）。 */
    val artist: String?,
    val isPlaying: Boolean,
    /** 播放器声明支持「下一曲」（ACTION_SKIP_TO_NEXT）；不支持时按钮禁用。 */
    val hasNext: Boolean,
    /** 播放器声明支持「上一曲」（ACTION_SKIP_TO_PREVIOUS）；不支持时按钮禁用。 */
    val hasPrevious: Boolean,
) {
    companion object {
        /** 元数据无标题时的诚实占位（不猜测曲目名）。 */
        const val UNKNOWN_TITLE = "未知曲目"

        /** 球体一行可容纳的标题上限（超出截断加省略号；本仓无 basicMarquee 用例，不引）。 */
        const val BALL_TITLE_MAX_CHARS = 12

        /** 面板标题 / 歌手的清洗上限。 */
        const val PANEL_TITLE_MAX_CHARS = 120
        const val PANEL_ARTIST_MAX_CHARS = 60
    }

    /** 球体用标题：超过 [maxChars] 截断并加省略号。 */
    fun displayTitle(maxChars: Int = BALL_TITLE_MAX_CHARS): String =
        if (title.length <= maxChars) title else title.take(maxChars) + "…"
}

/** 通知摘要（应用名 + 标题 + 正文，均经 [cleanText] 清洗限长）。 */
internal data class IslandToast(
    val appLabel: String,
    val title: String?,
    val text: String?,
    /** StatusBarNotification.key：自动清空时只清自己这一次。 */
    val key: String,
) {
    companion object {
        const val MAX_LABEL_CHARS = 24
        const val MAX_TITLE_CHARS = 80
        const val MAX_TEXT_CHARS = 160
    }
}

/** 媒体会话总线：当前会话快照 + 透传到 MediaController 的播放控制。 */
internal object MediaNowBus {

    private val _flow = MutableStateFlow<MediaNow?>(null)
    private val _connected = MutableStateFlow(false)

    /** 当前媒体会话快照；null = 无会话（或未授权通知访问）。 */
    val flow: StateFlow<MediaNow?> = _flow.asStateFlow()

    /** 通知监听是否已连接（功能页 / 面板据此区分「没在播放」与「未授权」）。 */
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private var controller: MediaController? = null

    /** 由监听服务维护当前控制器（会话切换 / 销毁时传 null）。 */
    internal fun attach(mediaController: MediaController?) {
        controller = mediaController
    }

    internal fun setConnected(connected: Boolean) {
        _connected.value = connected
        if (!connected) {
            controller = null
            _flow.value = null
        }
    }

    internal fun publish(now: MediaNow?) {
        _flow.value = now
    }

    fun play() {
        controller?.transportControls?.play()
    }

    fun pause() {
        controller?.transportControls?.pause()
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    /** 面板播放 / 暂停按钮：按当前快照取反（无会话时空操作）。 */
    fun togglePlayPause() {
        if (_flow.value?.isPlaying == true) pause() else play()
    }
}

/** 通知摘要总线：最新一条摘要，[DISPLAY_MS] 后由监听服务自动清空。 */
internal object IslandToastBus {

    /** 摘要在面板停留时长。 */
    const val DISPLAY_MS = 5_000L

    private val _flow = MutableStateFlow<IslandToast?>(null)

    val flow: StateFlow<IslandToast?> = _flow.asStateFlow()

    internal fun publish(toast: IslandToast?) {
        _flow.value = toast
    }

    /** 用户点掉摘要 / 监听断开时立即清空。 */
    fun dismiss() {
        _flow.value = null
    }
}

/**
 * 通知摘要过滤（纯逻辑）：本应用自己的通知、前台服务 / 常驻 / 分组摘要
 * 通知一律不进灵动岛（它们要么是噪音，要么会把自己的前台通知反复弹出来）。
 */
internal object NotificationFilter {

    private const val EXCLUDED_FLAGS: Int =
        Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE

    fun isEligible(packageName: String, selfPackage: String, flags: Int): Boolean =
        packageName.isNotEmpty() && packageName != selfPackage && (flags and EXCLUDED_FLAGS) == 0
}

/**
 * 文本清洗（纯逻辑）：去 ISO 控制字符、首尾空白，限长 [maxChars]；空结果返回 null。
 * 通知与媒体元数据都来自第三方应用，不可信 —— 不清洗直接显示会出现控制字符 /
 * 超长文本撑爆面板。
 */
internal fun cleanText(raw: CharSequence?, maxChars: Int): String? {
    val cleaned = raw?.filterNot { it.isISOControl() }?.toString()?.trim()
        ?.take(maxChars.coerceAtLeast(0))
    return cleaned?.takeIf { it.isNotEmpty() }
}
