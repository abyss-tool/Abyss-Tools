package com.abyss.tools.feature.statusbar

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.statusbar.BarSnapshot
import com.abyss.tools.core.statusbar.BatteryArt
import com.abyss.tools.core.statusbar.LrcFile
import com.abyss.tools.core.statusbar.LyricSources
import com.abyss.tools.core.statusbar.LunarCalendar
import com.abyss.tools.core.statusbar.LyricsConfig
import com.abyss.tools.core.statusbar.SessionLyrics
import com.abyss.tools.core.statusbar.NetSpeedSample
import com.abyss.tools.core.statusbar.NetSpeedSampler
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 诊断落点（统一 subject；歌词 / 标题正文永不入日志，N-SBAR-001 §7 隐私）。 */
internal object BarDiagnostics {
    private const val SUBJECT = "status-bar"

    fun warn(message: String) = DiagnosticsLog.warn(DiagnosticsLog.Kind.GENERAL, SUBJECT, message)

    fun info(message: String) = DiagnosticsLog.info(DiagnosticsLog.Kind.GENERAL, SUBJECT, message)
}

/**
 * 媒体会话总线：通知监听服务写入「正在播放」的标题与播放进度，覆盖层 / 应用内条 /
 * 通知行读取。只在本进程内流转，**不落盘、不写日志正文**；默认不出端 —— 只有用户开启
 * 在线歌词后，查询用的曲目信息（歌名、歌手、专辑、时长）才会发往歌词库。
 */
internal object LyricsBus {

    data class NowPlaying(
        val title: String?,
        val artist: String?,
        private val positionMs: Long,
        private val positionAtElapsedMs: Long,
        private val speed: Float,
        val playing: Boolean,
        /** 曲目时长（毫秒）；播放器没给为 null。 */
        val durationMs: Long? = null,
        val album: String? = null,
        /** 播放器写进媒体会话的歌词（没有就是空）。 */
        val session: SessionLyrics.Extracted = SessionLyrics.Extracted(null, null),
    ) {
        /** 当前播放位置（播放中按速度推进；暂停则停在上次报告的位置）。 */
        fun positionNow(): Long {
            val elapsed = if (playing) (SystemClock.elapsedRealtime() - positionAtElapsedMs).coerceAtLeast(0) else 0L
            return (positionMs + (elapsed * speed).toLong()).coerceAtLeast(0L)
        }
    }

    private val _now = MutableStateFlow<NowPlaying?>(null)

    /** 当前会话快照（null = 无正在播放）。 */
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    fun update(value: NowPlaying?) {
        _now.value = value
    }
}

/**
 * 歌词行解析：时间轴来自 [LyricsBus]（媒体会话进度），正文按 [LyricSources] 的顺序取
 * 播放器提供的歌词、在线歌词、本地 `.lrc`；都没有时只做「标题滚动」并如实标注
 * 「无歌词，滚动标题」。
 */
internal object LyricsResolver {

    data class Line(val text: String, val fromLyrics: Boolean, val origin: LyricSources.Origin)

    fun resolve(config: LyricsConfig, local: LrcFile?, playing: LyricsBus.NowPlaying?, online: LrcFile?): Line? {
        if (playing == null) return null
        val limit = config.maxChars.coerceIn(8, 64)
        val chosen = LyricSources.choose(config, local, playing.session, online)
        val lyric = chosen.line
            ?: LyricSources.lineAt(chosen.lrc, playing.positionNow(), config.offsetMs, limit)
        if (!lyric.isNullOrBlank()) return Line(lyric.take(limit), fromLyrics = true, chosen.origin)
        val title = playing.title?.trim().orEmpty()
        if (title.isEmpty()) return null
        val artist = playing.artist?.trim().orEmpty()
        val text = if (artist.isEmpty()) title else "$title - $artist"
        return Line(text.take(limit), fromLyrics = false, LyricSources.Origin.NONE)
    }
}

/** 最近一次快照（小组件被系统拉起时读；进程被杀后为 null）。 */
internal object BarContentCache {
    @Volatile
    var last: BarSnapshot? = null
}

/**
 * 条数据源集合（真实读数，零权限）：
 *  - 电量 / 温度 / 电压：`ACTION_BATTERY_CHANGED` 粘性广播（注册即得当前快照）；
 *  - 网速与本次开机流量：`TrafficStats` 差分（不支持时读数为 -1，给「—」不猜 0）；
 *  - 可用内存：`ActivityManager.getMemoryInfo`；
 *  - 农历：内核年表换算（官方对照表派生，纯 JVM）。
 * 覆盖层服务与应用内实时条各持一个实例（进程内各自采样，互相不阻塞）。
 */
internal class BarFeeds(
    private val context: Context,
    private val scope: CoroutineScope,
    /** 采样节拍：覆盖层在屏 1 秒；仅通知 / 小组件时由服务放宽到 15 秒。 */
    @Volatile var intervalMs: Long = DEFAULT_INTERVAL_MS,
    /** 监控项采样间隔秒（契约 `tokens.metrics.intervalSec`）。 */
    @Volatile var metricsIntervalSec: Int = DEFAULT_METRICS_INTERVAL_SEC,
) {
    private val sampler = NetSpeedSampler()
    private val ticks = AtomicInteger()

    @Volatile private var batteryPercent = BatteryArt.UNKNOWN_PERCENT
    @Volatile private var charging = false
    @Volatile private var batteryTemp = Float.NaN
    @Volatile private var batteryVolt = Float.NaN
    @Volatile private var availableMem = -1L

    private val _snapshot = MutableStateFlow(BarSnapshot(atMs = System.currentTimeMillis(), zone = ZoneId.systemDefault().id))
    val snapshot: StateFlow<BarSnapshot> = _snapshot.asStateFlow()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.let(::onBattery)
        }
    }

    private var job: Job? = null

    /** 启动：粘性广播先给首帧真实电量，再起采样循环。 */
    fun start() {
        if (job != null) return
        // B-29（N-CMP-001 升级前置）：受保护系统广播显式 RECEIVER_NOT_EXPORTED（与 SignalOverlayService 同模式）
        val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
        sticky?.let(::onBattery)
        refreshMemory()
        job = scope.launch {
            while (isActive) {
                publish()
                val now = System.currentTimeMillis()
                // 整秒 / 整 15 秒对齐：时钟文本恰在边界处变化，不多绘也不漏帧
                delay((intervalMs - now % intervalMs).coerceIn(MIN_DELAY_MS, intervalMs))
            }
        }
    }

    fun close() {
        job?.cancel()
        job = null
        runCatching { context.unregisterReceiver(batteryReceiver) }
            .onFailure { BarDiagnostics.warn("电池广播注销失败：${it.javaClass.simpleName}") }
        sampler.reset()
    }

    /** 立即刷新一次（契约变更 / 电量广播到达后）。 */
    fun refreshNow() {
        publish()
    }

    private fun publish() {
        val now = System.currentTimeMillis()
        val net = sampler.onTick(now, TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes())
        if (net != null || ticks.incrementAndGet() % metricsIntervalSec.coerceAtLeast(1) == 0) refreshMemory()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        val snap = BarSnapshot(
            atMs = now,
            zone = ZoneId.systemDefault().id,
            batteryPercent = batteryPercent,
            charging = charging,
            net = net,
            availableMemBytes = availableMem,
            // TrafficStats 自开机起算：重启归零（诚实口径）；不支持 = -1
            bootTrafficBytes = if (rx >= 0 && tx >= 0) rx + tx else -1L,
            batteryTempCelsius = batteryTemp,
            batteryVolt = batteryVolt,
            lunar = LunarCalendar.of(date),
        )
        _snapshot.value = snap
        BarContentCache.last = snap
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else BatteryArt.UNKNOWN_PERCENT
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        batteryTemp = if (temp == Int.MIN_VALUE) Float.NaN else temp / 10f
        val volt = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        batteryVolt = if (volt > 0) volt / 1000f else Float.NaN
        refreshNow()
    }

    private fun refreshMemory() {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        availableMem = info.availMem
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 1_000L
        const val SLOW_INTERVAL_MS = 15_000L
        const val DEFAULT_METRICS_INTERVAL_SEC = 5
        private const val MIN_DELAY_MS = 50L
    }
}
