package com.abyss.tools.feature.statusbar

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.abyss.tools.core.statusbar.BarContent
import com.abyss.tools.core.statusbar.BarContentBuilder
import com.abyss.tools.core.statusbar.BarSnapshot
import com.abyss.tools.core.statusbar.LrcFile
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.StatusBarContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * N-SBAR-001 · 状态栏调整引擎（前台服务）。
 *
 * 一个服务承担三件事（同一份数据源，各显示面同源）：
 *  1. **覆盖层**：`TYPE_APPLICATION_OVERLAY` 自绘状态栏（悬浮窗授权；不拦触摸）；
 *  2. **通知行**：前台服务通知本身即「通知内容行」显示面（零权限可达）；
 *  3. **小组件 / 磁贴推送**：把同一份内容推给桌面小组件与快捷磁贴副标题。
 * 没有悬浮窗授权时仍可运行 2 / 3。应用内实时条不走这里 —— 功能页自带一份采样
 * （既是预览也是 IN_APP_BAR 显示面，引擎关着也能看效果）。
 *
 * 诚实边界（ADR-021）：覆盖层**不是**系统状态栏 —— 画在本应用的悬浮窗像素上，
 * 锁屏与下拉面板不显示；Z 序在系统状态栏窗口之下，底色不透明的 ROM 会被盖住；
 * 进程被杀后小组件 / 通知停留在最后一帧；不注册 BOOT_COMPLETED 自启。
 *
 * 生命周期：`START_STICKY`，进程重建时从 [StatusBarPrefs] 恢复契约与显示面集合
 * （磁盘真相源）；总开关关闭 / 契约被拒即停。
 */
class StatusBarOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlay: StatusBarOverlayView? = null
    private var feeds: BarFeeds? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cursor = MarqueeCursor()

    @Volatile private var lrc: LrcFile? = null
    @Volatile private var lastRowPushAt = 0L
    @Volatile private var lastContent: BarContent? = null

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // 旋转 / 分屏 / 深浅色切换：重取窗口度量，窗口本体不重挂
            val view = overlay ?: return
            runCatching { windowManager.updateViewLayout(view, buildLayoutParams()) }
                .onFailure { BarDiagnostics.warn("覆盖层布局更新失败：${it.javaClass.simpleName}") }
            view.postInvalidate()
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            StatusBarPrefs.KEY_CONTRACT -> applyContract()
            StatusBarPrefs.KEY_SURFACES -> applySurfaces(restartOverlay = true)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // FGS 时序纪律：startForeground 先于一切（Android 12+ 后台启动窗口）
        StatusBarNotifications.ensureChannel(this)
        startForeground(StatusBarNotifications.ENGINE_NOTIFICATION_ID, StatusBarNotifications.buildEngine(this))
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        registerConfigReceiver()
        StatusBarPrefs.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
        applyContract()
        if (contract == null) return // 契约被拒：已 stopSelf，不再起采样（onDestroy 负责收尾）
        feeds = BarFeeds(this, scope).also { it.start() }
        feeds?.snapshot?.onEach(::render)?.launchIn(scope)
        running = true
        applySurfaces(restartOverlay = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // ACTION_STOP 来自通知「关闭」按钮：总开关落盘 + 全部回滚，再停服务
        if (intent?.action == StatusBarNotifications.ACTION_STOP) {
            StatusBarLaunchController.stopEverything(this)
            stopSelf()
            return START_NOT_STICKY
        }
        // START_STICKY 进程重建：intent == null，契约与显示面已从磁盘真相源恢复
        return START_STICKY
    }

    override fun onDestroy() {
        detachOverlay()
        feeds?.close()
        feeds = null
        scope.cancel()
        runCatching { unregisterReceiver(configReceiver) }
            .onFailure { BarDiagnostics.warn("配置广播注销失败：${it.javaClass.simpleName}") }
        runCatching { StatusBarPrefs.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener) }
            .onFailure { BarDiagnostics.warn("配置监听注销失败：${it.javaClass.simpleName}") }
        running = false
        contract = null
        super.onDestroy()
    }

    // ── 契约 / 数据 ──────────────────────────────────────────────────

    private fun applyContract() {
        val state = StatusBarPrefs.read(this)
        val next = state.contract
        if (next == null) {
            // 配置损坏：不静默回落默认冒充正常 —— 停引擎，功能页给「恢复默认」
            lastError = state.rejection?.message ?: "配置无法识别"
            BarDiagnostics.warn("配置被拒，引擎停止：$lastError")
            stopSelf()
            return
        }
        val previous = contract
        contract = next
        // 歌词指纹没变就不重读文件（每次编辑契约都会到这里，避免主线程重复解析 1 MiB 歌词）
        if (previous == null ||
            previous.lyrics.localFileSha256 != next.lyrics.localFileSha256 ||
            previous.lyrics.localFileName != next.lyrics.localFileName
        ) {
            lrc = runCatching { LyricsStore.load(this, next) }
                .onFailure { BarDiagnostics.warn("歌词读取失败：${it.javaClass.simpleName}") }
                .getOrNull()
        }
        feeds?.metricsIntervalSec = next.tokens.metrics.intervalSec
        feeds?.refreshNow()
        pushAll(force = true)
    }

    private fun render(snapshot: BarSnapshot) {
        val current = contract ?: return
        val playing = LyricsBus.now.value
        val line = LyricsResolver.resolve(lrc, playing, current.lyrics.maxChars)
        val content = BarContentBuilder.build(
            current,
            snapshot.copy(lyric = line?.text, lyricPlaying = line != null && playing?.playing == true),
        )
        lastContent = content
        liveContent = content
        overlay?.update(current, content, System.currentTimeMillis())
        val now = System.currentTimeMillis()
        if (now - lastRowPushAt >= rowPushIntervalMs(current)) {
            pushAll(force = false)
            lastRowPushAt = now
        }
    }

    /** 通知行节流：歌词行 5 秒一换，其余 60 秒（通知频繁重排打扰用户）。 */
    private fun rowPushIntervalMs(current: StatusBarContract): Long =
        if (current.features.lyrics) ROW_PUSH_LYRICS_MS else ROW_PUSH_MS

    /** 通知行 / 小组件 / 磁贴副标题统一推送（共用同一份内容）。 */
    private fun pushAll(force: Boolean) {
        val current = contract ?: return
        val content = lastContent ?: return
        val surfaces = activeSurfaces()
        StatusBarNotifications.refresh(
            this, current, content, rowActive = MethodId.NOTIFICATION_ROW in surfaces,
        )
        StatusBarWidgetProvider.push(this, current, content, enabled = MethodId.LAUNCHER_WIDGET in surfaces)
        StatusBarTileService.pushSubtitle(this)
        if (force) lastRowPushAt = System.currentTimeMillis()
    }

    private fun activeSurfaces(): Set<MethodId> = StatusBarPrefs.activeSurfaces(this)

    // ── 显示面开关 ────────────────────────────────────────────────────

    private fun applySurfaces(restartOverlay: Boolean) {
        val surfaces = activeSurfaces()
        // 没有需要引擎供数的显示面（只剩应用内条 / 系统黑名单，或总开关已关且无显示面）→ 不占前台服务
        if (surfaces.none { it in ENGINE_SURFACES } || (!StatusBarPrefs.enabled(this) && surfaces.isEmpty())) {
            detachOverlay()
            stopSelf()
            return
        }
        if (restartOverlay) detachOverlay()
        if (MethodId.OVERLAY_BAR in surfaces) attachOverlay()
        // 采样节拍：覆盖层在屏 1 秒；仅通知 / 小组件时放宽到 15 秒
        feeds?.intervalMs = if (MethodId.OVERLAY_BAR in surfaces) BarFeeds.DEFAULT_INTERVAL_MS else BarFeeds.SLOW_INTERVAL_MS
        pushAll(force = true)
    }

    private fun attachOverlay() {
        if (overlay != null) return
        if (!Settings.canDrawOverlays(this)) {
            lastError = "缺少悬浮窗授权（SYSTEM_ALERT_WINDOW）"
            return
        }
        val view = StatusBarOverlayView(this)
        try {
            windowManager.addView(view, buildLayoutParams())
        } catch (t: Throwable) {
            // 授权被系统收回 / 窗口被拒：原因进诊断，功能页读 lastError（不静默吞错）
            lastError = "覆盖层添加失败：${t.message ?: t.javaClass.simpleName}"
            BarDiagnostics.warn(lastError ?: "覆盖层添加失败")
            return
        }
        overlay = view
        lastError = null
    }

    private fun detachOverlay() {
        val view = overlay ?: return
        runCatching { windowManager.removeView(view) }
            .onFailure { BarDiagnostics.warn("覆盖层移除失败：${it.javaClass.simpleName}") }
        overlay = null
        attached = false
    }

    private fun buildLayoutParams(): WindowManager.LayoutParams {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val height = if (id > 0) resources.getDimensionPixelSize(id) else (24f * resources.displayMetrics.density).toInt()
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WINDOW_FLAGS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
    }

    private fun registerConfigReceiver() {
        val filter = IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(configReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(configReceiver, filter)
        }
    }

    // ── 覆盖层视图 ────────────────────────────────────────────────────

    /** onDraw 直读当前契约与内容；深浅色跟随系统，动效遵守「减少动态效果」。 */
    private inner class StatusBarOverlayView(context: Context) : View(context) {
        @Volatile private var current: StatusBarContract? = null
        @Volatile private var content: BarContent? = null
        @Volatile private var renderedAt = 0L

        init {
            isFocusable = false
        }

        fun update(next: StatusBarContract, nextContent: BarContent, nowMs: Long) {
            current = next
            content = nextContent
            renderedAt = nowMs
            postInvalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            attached = true
        }

        override fun onDetachedFromWindow() {
            attached = false
            super.onDetachedFromWindow()
        }

        private fun night(): Boolean =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        private fun reduceMotion(spec: StatusBarContract): Boolean =
            spec.tokens.motion.followReduceMotion && isReduceMotionPreferred(this.context)

        private val metrics: BarMetrics
            get() = BarMetrics(resources.displayMetrics.density, resources.displayMetrics.scaledDensity)

        override fun onDraw(canvas: Canvas) {
            val spec = current ?: return
            val data = content ?: return
            val colors = BarColors.resolve(spec, night())
            val reduce = reduceMotion(spec)
            BarRenderer.draw(
                canvas, width.toFloat(), height.toFloat(), metrics, spec, data, colors,
                renderedAt, cursor, reduce,
            )
            // 只有文字确实超宽才逐帧重绘；放得下 / 关滚动 / 减少动态效果 → 不耗电
            if (BarRenderer.isMarqueeActive(width.toFloat(), height.toFloat(), metrics, spec, data, reduce)) {
                renderedAt = System.currentTimeMillis()
                postInvalidateOnAnimation()
            }
        }
    }

    companion object {

        /** 需要引擎持续供数的显示面；其余（应用内条 / 系统黑名单）不需要前台服务。 */
        private val ENGINE_SURFACES = setOf(
            MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.NOTIFICATION_SMALL_ICON,
            MethodId.LAUNCHER_WIDGET, MethodId.QS_TILE,
        )
        private const val ROW_PUSH_MS = 60_000L
        private const val ROW_PUSH_LYRICS_MS = 5_000L
        private const val FALLBACK_STATUS_BAR_DP = 24f

        private const val WINDOW_FLAGS =
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        /** 引擎进程存活标志（onCreate 置位、onDestroy 清零）。 */
        @Volatile
        var running: Boolean = false
            private set

        /** 覆盖层窗口已真正挂上（读回断言用：addView 不抛 ≠ 已显示）。 */
        @Volatile
        var attached: Boolean = false
            private set

        @Volatile
        var lastError: String? = null
            private set

        /** 当前生效契约（功能页回显 + 启动控制器读回用）。 */
        @Volatile
        var contract: StatusBarContract? = null
            private set

        /** 引擎最近一帧内容（磁贴被系统重新绑定后读取；进程内不落盘）。 */
        @Volatile
        var liveContent: BarContent? = null
            private set

        /** 引擎最近一帧内容（磁贴 / 小组件被系统拉起时读取）。 */
        @Volatile
        var content: BarContent? = null
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, StatusBarOverlayService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StatusBarOverlayService::class.java))
        }

        /** 系统「减少动态效果」（动画时长缩放为 0）= 不滚动。 */
        fun isReduceMotionPreferred(context: Context): Boolean =
            runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
                .getOrDefault(false)
    }
}
