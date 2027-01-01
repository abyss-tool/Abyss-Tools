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
import com.abyss.tools.core.statusbar.OverlapAction
import com.abyss.tools.core.statusbar.OverlapDecision
import com.abyss.tools.core.statusbar.OverlapReason
import com.abyss.tools.core.statusbar.StatusBarContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch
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
 * 重叠消解（N-SBAR-002）：覆盖层与系统状态栏同区域，挂窗前必过
 * [StatusBarOverlapGuard] 的「单活所有权 → 几何探测 → 重叠裁决」闸门，绘制只消费
 * 裁决后的内容；几何 / 配置变化即重探重裁决并重做一次读回断言，不一致就摘窗回滚 ——
 * **挂上不等于不重叠**，不拿「addView 不抛」当成功。
 *
 * 生命周期：`START_STICKY`，进程重建时从 [StatusBarPrefs] 恢复契约与显示面集合
 * （磁盘真相源）；总开关关闭 / 契约被拒即停。
 */
class StatusBarOverlayService : Service(), StatusBarOverlapGuard.Host {

    private lateinit var windowManager: WindowManager
    private var overlay: StatusBarOverlayView? = null
    private var feeds: BarFeeds? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cursor = MarqueeCursor()

    @Volatile private var lrc: LrcFile? = null
    @Volatile private var lastRowPushAt = 0L
    @Volatile private var lastContent: BarContent? = null
    private var reverifyJob: Job? = null

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // 旋转 / 分屏 / 深浅色切换：重取窗口度量，窗口本体不重挂
            val view = overlay ?: return
            runCatching { windowManager.updateViewLayout(view, buildLayoutParams()) }
                .onFailure { BarDiagnostics.warn("覆盖层布局更新失败：${it.javaClass.simpleName}") }
            // 几何真值（挖孔 / RTL / 旋转）可能已变：重探 → 比对指纹 → 重裁决 → 一次读回断言，
            // 不直接重绘旧帧（布局完成后 onSizeChanged 会按新尺寸再裁决一次）
            // 每帧绘制时都向守卫取当前裁决：布局更新后的一次 invalidate 不会沿用旧裁决
            contract?.let { revalidate(it) }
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
        StatusBarOverlapGuard.attachService(this, this)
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
        StatusBarOverlapGuard.detachService()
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
        // 在线歌词开关跟着契约走：刚打开时对当前这首歌补查一次，关掉就清掉内存里的歌词
        OnlineLyricsStore.enabled = next.lyrics.online
        if (next.lyrics.online) {
            if (previous?.lyrics?.online != true) OnlineLyricsStore.request(LyricsBus.now.value)
        } else {
            OnlineLyricsStore.clear()
        }
        // 契约变了：重叠裁决必须重算（复刻项许可 / 避让策略 / 校准区都可能在契约里）
        StatusBarOverlapGuard.invalidate()
        overlay?.let { revalidate(next) }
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
        val line = LyricsResolver.resolve(current.lyrics, lrc, playing, OnlineLyricsStore.current(playing))
        val enriched = snapshot.copy(lyric = line?.text, lyricPlaying = line != null && playing?.playing == true)
        val content = BarContentBuilder.build(current, enriched)
        lastContent = content
        liveContent = content
        overlay?.let { view ->
            // 覆盖层喂「裁决后」的内容（通知行 / 小组件不在状态栏区域，仍用全量内容）；
            // 裁决在每帧绘制时再向守卫取一次，这里只是提前一拍
            val decision = StatusBarOverlapGuard.decisionForDraw(this, current)
            view.update(current, enriched, decision, System.currentTimeMillis())
            // 几何 TTL 到期：守卫就地重探重裁决，裁决变了会回调 onDecisionChanged 重做读回断言
            StatusBarOverlapGuard.refreshIfExpired(this, current)
        }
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
        val current = contract ?: return
        // N-SBAR-002：挂窗前先过所有权 CAS + 几何探测 + 重叠裁决 —— DROP 即不挂窗并兜底
        val displayMetrics = resources.displayMetrics
        val decision = StatusBarOverlapGuard.beginAttach(this, current, BarMetrics(displayMetrics.density, displayMetrics.scaledDensity))
        if (decision.action == OverlapAction.DROP_OVERLAY) {
            // 原因可能不止一条：摘窗那一条的 detail 以 DROP 开头，优先取它
            val reason = decision.reasons.lastOrNull { it.detail?.startsWith("DROP") == true }
                ?: decision.reasons.last()
            lastError = reason.message
            BarDiagnostics.info("覆盖层未启动：${reason.message}｜${reason.detail}")
            // 信号伪装可能马上回来的「预留」只是等一等：显示面清单不动，2 s 后由守卫回调再试；
            // 其余摘窗（真被抢占 / 几何不可用 / 放不下）才改写显示面走兜底
            if (reason.detail != StatusBarOverlapGuard.RESERVED_DETAIL) fallbackAfterDrop(reason)
            return
        }
        val view = StatusBarOverlayView(this)
        try {
            windowManager.addView(view, buildLayoutParams())
        } catch (t: Throwable) {
            // 授权被系统收回 / 窗口被拒：原因进诊断，功能页读 lastError（不静默吞错）
            lastError = "覆盖层添加失败：${t.message ?: t.javaClass.simpleName}"
            BarDiagnostics.warn(lastError ?: "覆盖层添加失败")
            StatusBarOverlapGuard.endAttach(this, OverlapReason(lastError ?: "覆盖层添加失败", t.javaClass.simpleName))
            return
        }
        overlay = view
        lastError = null
        scheduleReverify()
        // 视图只画「已喂给它的内容」：不等下一拍采样（≤ 1 s），挂上即出首帧
        feeds?.snapshot?.value?.let(::render)
    }

    private fun detachOverlay() = removeOverlayWindow(null)

    /** 摘窗并清所有权（[reason] 非空 = 回滚，原因落盘进诊断）。 */
    private fun removeOverlayWindow(reason: OverlapReason?) {
        overlay?.let { view ->
            runCatching { windowManager.removeView(view) }
                .onFailure { BarDiagnostics.warn("覆盖层移除失败：${it.javaClass.simpleName}") }
            overlay = null
            attached = false
        }
        reverifyJob?.cancel()
        StatusBarOverlapGuard.endAttach(this, reason)
    }

    /**
     * 覆盖层被摘除后的兜底（R0 / R7 / R8）：点亮一个仍可用的显示面；一个都没有就如实
     * 全部停止 —— 绝不留一条空窗口，也绝不静默停摆（原因落 `overlap_reasons`）。
     */
    private fun fallbackAfterDrop(reason: OverlapReason) {
        val surfaces = activeSurfaces() - MethodId.OVERLAY_BAR
        val note = when {
            surfaces.any { it in ENGINE_SURFACES } -> null
            StatusBarNotifications.notificationsEnabled(this) -> MethodId.NOTIFICATION_ROW
            StatusBarWidgetProvider.hasInstances(this) -> MethodId.LAUNCHER_WIDGET
            else -> null
        }
        val next = if (note != null && surfaces.none { it in ENGINE_SURFACES }) surfaces + note else surfaces
        val fallbackNote = when {
            note == MethodId.NOTIFICATION_ROW -> "已改用通知内容行显示"
            note == MethodId.LAUNCHER_WIDGET -> "已改用桌面小组件显示"
            surfaces.any { it in ENGINE_SURFACES } -> "其余显示面照常显示"
            else -> "没有可用的替代显示面，已全部停止"
        }
        StatusBarPrefs.setOverlapReasons(
            this,
            StatusBarOverlapGuard.readReasons(this) + OverlapReason(fallbackNote, "fallback surface=${note?.name ?: "none"}"),
        )
        if (next.none { it in ENGINE_SURFACES }) StatusBarPrefs.setEnabled(this, false)
        StatusBarPrefs.setActiveSurfaces(this, next)
    }

    private fun revalidate(current: StatusBarContract) {
        // 重探 → 重裁决；裁决内容变了（含指纹漂移）或变为摘窗时，守卫回调 onDecisionChanged
        StatusBarOverlapGuard.revalidate(this, current)
    }

    private fun dropOverlay(reasons: List<OverlapReason>) {
        val reason = reasons.lastOrNull { it.detail?.startsWith("DROP") == true } ?: reasons.last()
        lastError = reason.message
        removeOverlayWindow(reason)
        fallbackAfterDrop(reason)
    }

    /**
     * 读回节拍（300 ms 首验 + 1200 ms 复验，与 ActionRunner 同口径）：不一致即摘窗回滚。
     * 磁贴入口 / 进程重建没有启动控制器，这次断言是它们唯一的生效态证据。
     */
    private fun scheduleReverify() {
        reverifyJob?.cancel()
        reverifyJob = scope.launch {
            var waited = 0L
            for (at in VERIFY_AT_MS) {
                delay(at - waited)
                waited = at
                val current = contract ?: return@launch
                if (overlay == null) return@launch
                if (StatusBarOverlapGuard.verifyOverlap(applicationContext, current) == null) {
                    dropOverlay(listOf(OverlapReason("覆盖层几何读回不一致，已摘窗回滚", "readback failed at ${at}ms")))
                    return@launch
                }
            }
        }
    }

    // ── StatusBarOverlapGuard.Host（主线程回调）──────────────────────────

    override fun onDecisionChanged(decision: OverlapDecision) {
        if (decision.action == OverlapAction.DROP_OVERLAY) dropOverlay(decision.reasons) else scheduleReverify()
    }

    override fun onOverlayRevoked(reasons: List<OverlapReason>) {
        // 被信号显示伪装抢占：守卫已释放所有权，这里同步摘窗再由对方登记 —— 永不双挂
        removeOverlayWindow(null)
        fallbackAfterDrop(reasons.last())
    }

    override fun onReservedExpired() {
        if (MethodId.OVERLAY_BAR in activeSurfaces()) attachOverlay()
    }

    private fun buildLayoutParams(): WindowManager.LayoutParams {
        // 高度与几何探测同源：平台 status_bar_height（取不到时探测侧按 24 dp 兜底）
        val height = StatusBarGeometryProbe.statusBarHeightPx(this)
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

        /** 引擎最近一拍的原始快照（歌词行已并入）；裁决变了才据此重建「裁决后」内容。 */
        @Volatile private var snapshot: BarSnapshot? = null
        @Volatile private var content: BarContent? = null
        @Volatile private var decidedFor: OverlapDecision? = null
        @Volatile private var renderedAt = 0L

        init {
            isFocusable = false
        }

        fun update(next: StatusBarContract, nextSnapshot: BarSnapshot, decision: OverlapDecision, nowMs: Long) {
            current = next
            snapshot = nextSnapshot
            applyDecision(decision)
            renderedAt = nowMs
            postInvalidate()
        }

        /** 按裁决重建「裁决后」内容；同一裁决下逐帧绘制不重复构建。 */
        private fun applyDecision(decision: OverlapDecision): BarContent? {
            val spec = current
            val snap = snapshot
            if (spec == null || snap == null) return null
            if (decidedFor !== decision || content == null) {
                content = BarContentBuilder.buildEffective(spec, snap, decision)
                decidedFor = decision
            }
            return content
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            // 首次布局不触发（挂窗流程已裁决）；之后尺寸变化 = 旋转 / 分屏 / 折叠 → 重探重裁决
            if (oldw > 0 || oldh > 0) current?.let { revalidate(it) }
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
            val colors = BarColors.resolve(spec, night())
            val reduce = reduceMotion(spec)
            // 画在哪只认裁决（N-SBAR-002）：每帧向守卫取当前裁决，绝不沿用上一帧的；
            // 裁决变了（被裁项增减）就按新裁决重建内容，再画
            val decided = StatusBarOverlapGuard.decisionForDraw(context, spec)
            val data = applyDecision(decided) ?: return
            // 每帧落位回报守卫，供读回断言核对
            val plan = BarRenderer.draw(
                canvas, width.toFloat(), height.toFloat(), metrics, spec, data, decided, colors,
                renderedAt, cursor, reduce,
            )
            StatusBarOverlapGuard.noteFrame(decided, plan)
            // 只有文字确实超宽、或开了冒号闪烁才逐帧重绘；其余情况不耗电
            if (BarRenderer.isMarqueeActive(width.toFloat(), height.toFloat(), metrics, spec, data, decided, reduce) ||
                BarRenderer.isColonBlinkActive(width.toFloat(), height.toFloat(), metrics, spec, data, decided, reduce)
            ) {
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

        /** 读回断言节拍（与 `ActionRunner` 的 300 ms / 1200 ms 同口径）。 */
        private val VERIFY_AT_MS = longArrayOf(300L, 1_200L)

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
