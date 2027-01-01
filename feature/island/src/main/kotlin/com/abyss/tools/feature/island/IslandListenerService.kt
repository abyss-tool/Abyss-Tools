package com.abyss.tools.feature.island

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 灵动岛通知监听：**只为媒体控制与通知摘要取数**。
 *
 * 为什么自建：`MediaSessionManager.getActiveSessions` 要求「用户已启用的
 * 通知监听组件」（或签名级 MEDIA_CONTENT_CONTROL，第三方拿不到）。
 * feature/statusbar 已有只供歌词的 StatusBarListenerService，但 feature 模块
 * 之间不得互相依赖 —— 本模块必须声明自己的监听组件。系统「通知访问」里
 * 因此会出现两个条目（歌词 / 灵动岛），功能页如实说明并建议都开启。
 *
 * 职责：
 *  - 媒体：取第一个活跃会话（正在播放优先），注册 MediaController.Callback，
 *    把快照发布到 [MediaNowBus]；按钮经 [MediaNowBus] 透传 transportControls；
 *  - 通知：[onNotificationPosted] 提取「应用名 + 标题 + 正文」发布到
 *    [IslandToastBus]，[IslandToastBus.DISPLAY_MS] 后自动清空（协程）。
 *
 * 隐私纪律：通知内容只在内存 StateFlow 里短暂停留，不落盘、不写日志、
 * 不联网（见 [IslandMedia] 类注释）；本应用自己的通知与前台服务 / 常驻 /
 * 分组摘要通知一律忽略。
 */
class IslandListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var toastJob: Job? = null
    private var lastRescanAt = 0L

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()

        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()

        override fun onSessionDestroyed() = rescan(force = true)
    }

    override fun onListenerConnected() {
        MediaNowBus.setConnected(true)
        rescan(force = true)
    }

    override fun onListenerDisconnected() {
        release()
    }

    override fun onDestroy() {
        release()
        scope.cancel()
        super.onDestroy()
    }

    /** 新通知：摘要候选 + 提示可能有新播放器开始播放（只重扫会话，节流 1 秒）。 */
    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        rescan(force = false)
        sbn?.let(::handleNotification)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        rescan(force = false)
    }

    // ── 媒体会话 ──────────────────────────────────────────────────────────

    /** 重扫活跃会话：[force] = 事件驱动（连接建立 / 会话销毁），否则 1 秒内合并一次。 */
    private fun rescan(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastRescanAt < RESCAN_THROTTLE_MS) return
        lastRescanAt = now
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        if (manager == null) {
            clearController()
            publish()
            return
        }
        val sessions = runCatching {
            manager.getActiveSessions(ComponentName(this, IslandListenerService::class.java))
        }.getOrElse {
            // 授权被撤销 / 系统拒绝：无会话可用（如实降级为「无播放」，不猜测）
            emptyList()
        }
        val chosen = pick(sessions)
        val current = controller
        if (current != null && current.sessionToken == chosen?.sessionToken) {
            publish()
            return
        }
        clearController()
        if (chosen == null) {
            publish()
            return
        }
        // 回调注册失败（会话恰好在重扫期间销毁）：当作无会话，下次事件再重扫
        val registered = runCatching { chosen.registerCallback(callback) }.isSuccess
        if (!registered) {
            publish()
            return
        }
        controller = chosen
        publish()
    }

    /** 正在播放的优先；都没有则取最近活跃的一个；全无 → null。 */
    private fun pick(sessions: List<MediaController>): MediaController? =
        sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: sessions.maxByOrNull { it.playbackState?.lastPositionUpdateTime ?: 0L }

    private fun publish() {
        val active = controller
        if (active == null) {
            MediaNowBus.attach(null)
            MediaNowBus.publish(null)
            return
        }
        val state = active.playbackState
        val metadata = active.metadata
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val title = cleanText(metadata?.getString(MediaMetadata.METADATA_KEY_TITLE), MediaNow.PANEL_TITLE_MAX_CHARS)
        if (title == null && !playing) {
            // 无标题且未播放的会话没有可展示内容：不发布（不用占位文字冒充）
            MediaNowBus.attach(null)
            MediaNowBus.publish(null)
            return
        }
        val actions = state?.actions ?: 0L
        MediaNowBus.attach(active)
        MediaNowBus.publish(
            MediaNow(
                title = title ?: MediaNow.UNKNOWN_TITLE,
                artist = cleanText(metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST), MediaNow.PANEL_ARTIST_MAX_CHARS),
                isPlaying = playing,
                hasNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L,
                hasPrevious = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L,
            ),
        )
    }

    private fun clearController() {
        val active = controller ?: return
        runCatching { active.unregisterCallback(callback) }
        controller = null
    }

    // ── 通知摘要 ──────────────────────────────────────────────────────────

    private fun handleNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification
        if (!NotificationFilter.isEligible(sbn.packageName, packageName, notification.flags)) return
        val extras = notification.extras
        val title = cleanText(extras?.getCharSequence(Notification.EXTRA_TITLE), IslandToast.MAX_TITLE_CHARS)
        val text = cleanText(
            extras?.getCharSequence(Notification.EXTRA_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_BIG_TEXT),
            IslandToast.MAX_TEXT_CHARS,
        )
        if (title == null && text == null) return
        val key = sbn.key
        IslandToastBus.publish(
            IslandToast(
                appLabel = appLabelOf(sbn.packageName),
                title = title,
                text = text,
                key = key,
            ),
        )
        scheduleToastClear(key)
    }

    /** 摘要在 [IslandToastBus.DISPLAY_MS] 后自动清空；只清自己这一条（期间来了新通知则由新条接管计时）。 */
    private fun scheduleToastClear(key: String) {
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(IslandToastBus.DISPLAY_MS)
            if (IslandToastBus.flow.value?.key == key) IslandToastBus.dismiss()
        }
    }

    /** 应用名：取不到（包不可见 / 名称为空）时诚实回落为包名。 */
    private fun appLabelOf(packageName: String): String {
        val label = runCatching {
            @Suppress("DEPRECATION") // getApplicationInfo(pkg, flags)：Int 形态全版本可用（Flags 形态 API 33+）
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrNull()
        return label?.takeIf { it.isNotBlank() } ?: packageName
    }

    // ── 清理 ──────────────────────────────────────────────────────────────

    private fun release() {
        toastJob?.cancel()
        toastJob = null
        clearController()
        MediaNowBus.setConnected(false)
        IslandToastBus.dismiss()
    }

    companion object {
        private const val RESCAN_THROTTLE_MS = 1_000L
    }
}
