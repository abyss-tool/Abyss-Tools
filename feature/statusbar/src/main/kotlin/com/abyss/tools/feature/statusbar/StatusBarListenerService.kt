package com.abyss.tools.feature.statusbar

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.abyss.tools.core.statusbar.SessionLyrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 通知监听（N-SBAR-001 启动方式 · MEDIA_SESSION）：**只为歌词取数**。
 *
 * 事实核对（ADR-021 D-3）：`MediaSessionManager.getActiveSessions` 要求签名级
 * `MEDIA_CONTENT_CONTROL` **或**「用户已启用的通知监听组件」—— 歌词不是零权限。
 * 用户须在「设置 → 通知访问」显式授权，可随时撤销（撤销 = 无媒体会话，歌词面如实降级）。
 *
 * 隐私纪律（FR-LYR-004）：本服务**不读取通知内容**（`onNotificationPosted` 只触发
 * 「重扫会话」）；标题 / 歌词正文不落盘、不写日志，仅在本进程 [LyricsBus] 流转。
 * 只有用户在契约里开启在线歌词后，查询用的曲目信息才会发往歌词库（见 [OnlineLyricsStore]）。
 */
class StatusBarListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var driftJob: Job? = null
    private var lastRescanAt = 0L

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()

        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()

        override fun onSessionDestroyed() = rescan(force = true)
    }

    override fun onListenerConnected() {
        rescan(force = true)
        startDriftCorrection()
    }

    override fun onListenerDisconnected() {
        driftJob?.cancel()
        clear()
        LyricsBus.update(null)
    }

    override fun onDestroy() {
        driftJob?.cancel()
        clear()
        scope.cancel()
        LyricsBus.update(null)
        super.onDestroy()
    }

    /** 新通知 ≈ 新播放器可能开始播放：只重扫会话，不读通知内容。 */
    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        rescan(force = false)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        rescan(force = false)
    }

    /** 播放进度按速度外推会漂移：每 10 秒回读一次播放器报告的位置。 */
    private fun startDriftCorrection() {
        driftJob?.cancel()
        driftJob = scope.launch {
            while (isActive) {
                delay(DRIFT_CORRECTION_MS)
                publish()
            }
        }
    }

    /** 重扫活跃会话：`force` = 事件驱动（会话销毁 / 连接建立），否则 1 秒内合并一次。 */
    private fun rescan(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastRescanAt < RESCAN_THROTTLE_MS) return
        lastRescanAt = now
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        if (manager == null) {
            clear()
            return
        }
        val sessions = runCatching {
            manager.getActiveSessions(ComponentName(this, StatusBarListenerService::class.java))
        }.getOrElse {
            // 权限被撤销 / 系统拒绝：无会话可用（如实降级，原因只记异常类名）
            BarDiagnostics.warn("媒体会话读取被拒：${it.javaClass.simpleName}")
            emptyList()
        }
        val chosen = pick(sessions)
        val current = controller
        if (current != null && current.sessionToken == chosen?.sessionToken) {
            publish()
            return
        }
        clear()
        if (chosen == null) {
            LyricsBus.update(null)
            return
        }
        runCatching { chosen.registerCallback(callback) }
            .onFailure { BarDiagnostics.warn("媒体会话回调注册失败：${it.javaClass.simpleName}") }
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
            LyricsBus.update(null)
            return
        }
        val state = active.playbackState
        val playing = state != null && state.state == PlaybackState.STATE_PLAYING
        val positionKnown = state != null && state.state != PlaybackState.STATE_NONE && state.position >= 0L
        val metadata = active.metadata
        val title = sanitize(metadata?.getString(MediaMetadata.METADATA_KEY_TITLE))
        if (!positionKnown || (title == null && !playing)) {
            LyricsBus.update(null)
            return
        }
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }
        val now = LyricsBus.NowPlaying(
            title = title,
            artist = sanitize(metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)),
            positionMs = state.position,
            positionAtElapsedMs = SystemClock.elapsedRealtime(),
            speed = if (playing) state.playbackSpeed.takeIf { it > 0f } ?: 1f else 0f,
            playing = playing,
            durationMs = duration,
            album = sanitize(metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)),
            session = SessionLyrics.extract(
                lookup = { key -> metadata?.getString(key) },
                status = metadata?.getLong(SessionLyrics.STATUS_KEY),
            ),
        )
        LyricsBus.update(now)
        // 在线歌词：换歌时查一次（没开启时这一步什么都不做）
        OnlineLyricsStore.request(now)
    }

    private fun clear() {
        val active = controller ?: return
        runCatching { active.unregisterCallback(callback) }
            .onFailure { BarDiagnostics.warn("媒体会话回调注销失败：${it.javaClass.simpleName}") }
        controller = null
    }

    companion object {
        private const val DRIFT_CORRECTION_MS = 10_000L
        private const val RESCAN_THROTTLE_MS = 1_000L
        private const val MAX_TITLE = 128

        /** 标题 / 艺术家去控制字符并限长（只在内存，不进日志）。 */
        private fun sanitize(raw: String?): String? {
            val text = raw?.filterNot { it.isISOControl() }?.trim()
            return text?.takeIf { it.isNotEmpty() }?.take(MAX_TITLE)
        }
    }
}
