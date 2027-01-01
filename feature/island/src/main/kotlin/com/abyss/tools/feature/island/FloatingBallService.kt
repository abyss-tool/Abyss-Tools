package com.abyss.tools.feature.island

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.net.TrafficStats
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 灵动岛前台服务：WindowManager 悬浮球（TYPE_APPLICATION_OVERLAY）+ 点击展开
 * 快捷面板 + 真实数据源（电量 / 时间 / 网速 / 媒体 / 通知摘要）。
 *
 * 窗口拓扑（两个独立 overlay 窗口，共享同一 [ServiceLifecycleOwner]）：
 *  - 球：WRAP_CONTENT，FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_NO_LIMITS；
 *    球本体纯展示 —— 全部手势（拖拽 / 吸边 / 点击 / 双击 / 长按）在 View 层
 *    OnTouchListener 消费（返回 true），判定交给纯状态机 [BallGestureMachine]，
 *    Compose 内不做可点击元素，互不抢事件；
 *  - 面板：[PANEL_WIDTH_DP] 定宽，FLAG_NOT_FOCUSABLE（无焦点窗口仍能收到触摸，
 *    面板内按钮可点）| FLAG_LAYOUT_NO_LIMITS | FLAG_WATCH_OUTSIDE_TOUCH（点外部即收起）。
 *
 * 数据源（全部真实读数，UI 经 collectAsState 订阅）：
 *  - 电量：ACTION_BATTERY_CHANGED 受保护的系统粘性广播 —— 注册即返回当前快照；
 *  - 时间：分钟级 tick，对齐到下一整分钟（比固定 60s 循环不漂移）；
 *  - 网速：TrafficStats 累计字节每秒采样，速率按真实时间差折算（[NetSpeedTracker]）；
 *  - 媒体 / 通知摘要：由 [IslandListenerService] 发布到进程内总线，本服务只订阅；
 *  - 外观 / 手势 / 内容：SharedPreferences("island_prefs") 同源 —— 功能页写、
 *    Service 监听 OnSharedPreferenceChangeListener 实时重绘。
 *
 * 贴边半隐藏：松手吸边时若开启 [IslandPrefs.edgeHide]，球滑出屏幕一半并把窗口
 * alpha 降到 [HIDDEN_ALPHA]；再次触摸（ACTION_DOWN）立即恢复完整位置与不透明。
 */
class FloatingBallService : Service() {

    // ── 窗口与桥接宿主 ────────────────────────────────────────────────────
    private lateinit var windowManager: WindowManager
    private lateinit var gesture: BallGestureMachine
    private var ballView: ComposeView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var panelView: ComposeView? = null
    private var lifecycleOwner: ServiceLifecycleOwner? = null

    /** 球已经吸过边（初始的内缩位置不算）：偏好变化时只对已吸边的球重算位置。 */
    private var snapped = false

    /** 球当前是否处于贴边半隐藏态（ACTION_DOWN 时据此恢复）。 */
    private var snapHidden = false

    /** 面板上一次布局高度（px）：高度变化才重算位置，避免每帧 updateViewLayout。 */
    private var lastPanelHeight = 0

    /** 面板上一次被 ACTION_OUTSIDE 收起的时刻（单调时钟 ms），见 [togglePanel]。 */
    private var panelHiddenByOutsideAt = Long.MIN_VALUE / 4

    // ── 数据源（Compose 经 collectAsState 订阅）──────────────────────────
    // 注：Service 构造时 baseContext 尚未 attach（字段初始化器里不能做
    // SharedPreferences IO）—— prefsFlow 以哨兵值起步，onCreate 里读真值。
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefsFlow = MutableStateFlow(IslandPrefs.DEFAULT)
    private val batteryFlow = MutableStateFlow(BatteryInfo.unknown())
    private val clockFlow = MutableStateFlow("--:--")
    private val netFlow = MutableStateFlow<NetUiState>(NetUiState.Sampling)
    private val tracker = NetSpeedTracker()
    private var netHistory: List<RateSample> = emptyList()

    /** 功能页写入 → 同源 SharedPreferences → 这里实时重绘球（并按新尺寸重算吸边）。 */
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        val after = IslandPrefs.read(this)
        prefsFlow.value = after
        // 已吸边的球按新配置（尺寸 / 半隐藏开关）重算位置；拖拽中改配置由松手兜底
        val view = ballView
        val params = ballParams
        if (view == null || params == null || gesture.isDragging) return@OnSharedPreferenceChangeListener
        if (snapHidden && !after.edgeHide) {
            revealIfHidden(view, params)
        } else if (snapped) {
            snapToEdge(view, params)
        }
    }

    /** 电量广播（粘性：注册返回值即当前快照，见 registerBattery）。 */
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent?.let { batteryFlow.value = BatteryInfo.from(it) }
        }
    }

    /** 手势定时器：长按阈值 / 单击确认窗口到点时向状态机要结论。 */
    private val deadlineCheck = Runnable {
        val view = ballView ?: return@Runnable
        dispatch(gesture.advance(now()))
        scheduleDeadline(view)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        gesture = BallGestureMachine(slopPx = dp(GESTURE_SLOP_DP).toFloat())
        prefsFlow.value = IslandPrefs.read(this)
        startIslandNotification()
        registerBattery()
        startClock()
        startNetSampling()
        islandPrefs().registerOnSharedPreferenceChangeListener(prefsListener)
        addBallOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // 粘性：进程被回收后系统尝试重建服务（悬浮球场景下重建合理；
        // 重建走 onCreate 全新窗口，无状态可恢复 —— 与桥接层「空恢复」取舍一致）
        return START_STICKY
    }

    // ── 前台通知（IMPORTANCE_LOW 无声；点开回主应用）──────────────────────
    private fun startIslandNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "灵动岛悬浮球",
            NotificationManager.IMPORTANCE_LOW, // 低优先级：无声、不弹横幅
        ).apply {
            description = "悬浮球与快捷面板的常驻通知（前台服务的系统要求）"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)

        // 点开通知 → 拉起宿主 launcher Intent（Service 上下文启动 Activity 不强制
        // NEW_TASK，但显式声明意图更稳）
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }

        startForeground(
            NOTIFICATION_ID,
            Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_island_notification)
                .setContentTitle("悬浮球运行中")
                .setContentText("网速 · 媒体 · 通知摘要")
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .build(),
        )
    }

    // ── 悬浮球窗口 ────────────────────────────────────────────────────────
    @SuppressLint("ClickableViewAccessibility")
    private fun addBallOverlay() {
        // 时序（关键）：先起宿主生命周期（create→start→resume，Recomposer 到
        // RESUMED 才驱动首帧），再注入 ViewTree 三 Owner，最后 addView。
        val owner = ServiceLifecycleOwner()
        owner.start()
        lifecycleOwner = owner

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val bounds = screenBounds()
            val ballPx = currentBallPx()
            // 初始位置：屏幕右缘内缩 16dp、屏高 40% 处（首次拖动松手后才吸边）
            x = bounds.width() - ballPx - dp(16)
            y = (bounds.height() * 0.4f).toInt()
        }

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                AbyssTheme {
                    val prefs by prefsFlow.collectAsState()
                    val battery by batteryFlow.collectAsState()
                    val timeText by clockFlow.collectAsState()
                    val net by netFlow.collectAsState()
                    val media by MediaNowBus.flow.collectAsState()
                    FloatingBall(
                        prefs = prefs,
                        battery = battery,
                        timeText = timeText,
                        net = net,
                        media = media,
                    )
                }
            }
        }
        view.setOnTouchListener(ballGesture(view, params))

        val attached = runCatching { windowManager.addView(view, params) }
        if (attached.isFailure) {
            // 典型场景：授权在运行中被系统收回 —— 诚实退出而不是带病运行
            Toast.makeText(this, "悬浮窗权限不可用，悬浮球已停止", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        ballView = view
        ballParams = params
    }

    /**
     * 球体手势接线（全部在 View 层消费 —— 球是纯展示，Compose 内零可点击元素）：
     *  - 事件原样喂给 [BallGestureMachine]，按返回的 [BallGesture] 分发；
     *  - 拖拽：DRAG_START 起 hidePanel（面板锚点失效），DRAG 期间实时 updateViewLayout；
     *  - 定时器：每个事件后按 [BallGestureMachine.deadlineMs] 重挂一次回调，
     *    长按 / 单击确认都由回调里的 [BallGestureMachine.advance] 结算。
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun ballGesture(
        view: View,
        params: WindowManager.LayoutParams,
    ): View.OnTouchListener {
        var originX = 0
        var originY = 0

        return View.OnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // 半隐藏态：先恢复完整位置与不透明，再以恢复后的位置为拖拽原点
                    revealIfHidden(view, params)
                    originX = params.x
                    originY = params.y
                    dispatch(gesture.down(event.rawX, event.rawY, now()))
                    scheduleDeadline(view)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    when (gesture.move(event.rawX, event.rawY, now())) {
                        BallGesture.DRAG_START -> hidePanel()
                        else -> Unit
                    }
                    if (gesture.isDragging) {
                        params.x = originX + gesture.dragDx.roundToInt()
                        params.y = originY + gesture.dragDy.roundToInt()
                        updateViewLayoutSafe(view, params)
                    }
                    scheduleDeadline(view)
                    true
                }

                MotionEvent.ACTION_UP -> {
                    val result = gesture.up(now())
                    if (result == BallGesture.DRAG_END) {
                        // 拖拽后松手 → 吸边（含半隐藏）
                        snapToEdge(view, params)
                    } else {
                        dispatch(result)
                    }
                    scheduleDeadline(view)
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    val result = gesture.cancel()
                    if (result == BallGesture.DRAG_END) snapToEdge(view, params)
                    scheduleDeadline(view)
                    true
                }

                else -> false
            }
        }
    }

    private fun scheduleDeadline(view: View) {
        view.removeCallbacks(deadlineCheck)
        val deadline = gesture.deadlineMs() ?: return
        view.postDelayed(deadlineCheck, (deadline - now()).coerceAtLeast(0L))
    }

    /** 按用户配置分发点击类手势（拖拽类手势在上面就地处理）。 */
    private fun dispatch(result: BallGesture) {
        val prefs = prefsFlow.value
        when (result) {
            BallGesture.TAP -> perform(prefs.tapAction)
            BallGesture.DOUBLE_TAP -> perform(prefs.doubleTapAction)
            BallGesture.LONG_PRESS -> perform(prefs.longPressAction)
            else -> Unit
        }
    }

    private fun perform(action: BallAction) {
        when (action) {
            BallAction.OPEN_PANEL -> togglePanel()
            BallAction.OPEN_APP -> openMainApp()
            BallAction.TOGGLE_CONTENT -> cycleContent()
            BallAction.HIDE_BALL -> hideBall()
            BallAction.NONE -> Unit
        }
    }

    /** 「切换内容」：网速 → 电量 → 时间 → 媒体 → 网速（写回同源 prefs，实时重绘）。 */
    private fun cycleContent() {
        val next = prefsFlow.value.let { it.copy(contentMode = it.contentMode.next()) }
        prefsFlow.value = next
        IslandPrefs.write(this, next)
    }

    /** 「隐藏悬浮球」：停服务；提示用户回到功能页重新开启。 */
    private fun hideBall() {
        hidePanel()
        Toast.makeText(this, "悬浮球已隐藏，可在灵动岛页重新开启", Toast.LENGTH_LONG).show()
        stopSelf()
    }

    // ── 吸边 / 半隐藏 ─────────────────────────────────────────────────────

    /**
     * 松手吸边：球心在左半屏 → 贴左缘，否则贴右缘；纵坐标夹在屏内。
     * 开启贴边半隐藏时滑出屏幕一半并把窗口 alpha 降到 [HIDDEN_ALPHA]。
     */
    private fun snapToEdge(view: View, params: WindowManager.LayoutParams) {
        val bounds = screenBounds()
        val snap = EdgeSnap.resolve(
            x = params.x,
            y = params.y,
            ballPx = currentBallPx(),
            screenWidth = bounds.width(),
            screenHeight = bounds.height(),
            edgeHide = prefsFlow.value.edgeHide,
        )
        params.x = snap.x
        params.y = snap.y
        params.alpha = if (snap.hidden) HIDDEN_ALPHA else 1f
        snapped = true
        snapHidden = snap.hidden
        updateViewLayoutSafe(view, params)
    }

    /** 半隐藏态被触摸：立即恢复同侧完整贴边位置与 alpha = 1（见 [SnapResult.revealed]）。 */
    private fun revealIfHidden(view: View, params: WindowManager.LayoutParams) {
        if (!snapHidden) return
        val bounds = screenBounds()
        val ballPx = currentBallPx()
        val revealed = EdgeSnap.resolve(
            x = params.x,
            y = params.y,
            ballPx = ballPx,
            screenWidth = bounds.width(),
            screenHeight = bounds.height(),
            edgeHide = false,
        )
        params.x = revealed.x
        params.y = revealed.y
        params.alpha = 1f
        snapHidden = false
        updateViewLayoutSafe(view, params)
    }

    // ── 快捷面板窗口 ──────────────────────────────────────────────────────

    /**
     * 面板切换。点球时面板窗口会先收到 ACTION_OUTSIDE 收起（同一按下），球的
     * 抬起若再无条件 showPanel 就会把刚收起的面板又打开 —— 所以「刚被外触收起」
     * 的保护窗口内把这次点击视为关闭而不是打开。
     */
    private fun togglePanel() {
        if (panelView != null) {
            hidePanel()
        } else if (now() - panelHiddenByOutsideAt > PANEL_REOPEN_GUARD_MS) {
            showPanel()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPanel() {
        val owner = lifecycleOwner ?: return
        val anchorParams = ballParams ?: return
        val bounds = screenBounds()
        val ballPx = currentBallPx()
        val panelWidthPx = dp(PANEL_WIDTH_DP)

        val params = WindowManager.LayoutParams(
            panelWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // FLAG_NOT_FOCUSABLE：不抢键盘焦点，但 overlay 无焦点窗口仍收触摸
            // —— 面板内 Compose 按钮可正常点击；WATCH_OUTSIDE_TOUCH：点面板外
            // 一次 ACTION_OUTSIDE → 自动收起（系统弹层的标准做法）。
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // 锚定：球正下方、与球水平居中对齐；超出屏宽 / 屏底时夹回
            // （球贴底时面板翻到球上方，按面板估高 PANEL_ESTIMATED_HEIGHT_DP 处理）
            x = (anchorParams.x + ballPx / 2 - panelWidthPx / 2)
                .coerceIn(dp(10), (bounds.width() - panelWidthPx - dp(10)).coerceAtLeast(dp(10)))
            val belowTop = anchorParams.y + ballPx + dp(12)
            val maxTop = bounds.height() - dp(PANEL_ESTIMATED_HEIGHT_DP)
            y = if (belowTop <= maxTop) {
                belowTop
            } else {
                (anchorParams.y - dp(PANEL_ESTIMATED_HEIGHT_DP) - dp(12))
                    .coerceAtLeast(dp(10))
            }
        }

        val view = ComposeView(this).apply {
            // 与球共享同一 ServiceLifecycleOwner（宿主代表「本服务的窗口存续期」，
            // 面板 removeView 只拆 composition，不动宿主 —— 见桥接层注释）
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                AbyssTheme {
                    val timeText by clockFlow.collectAsState()
                    val battery by batteryFlow.collectAsState()
                    val net by netFlow.collectAsState()
                    val media by MediaNowBus.flow.collectAsState()
                    val listenerConnected by MediaNowBus.connected.collectAsState()
                    val toast by IslandToastBus.flow.collectAsState()
                    IslandPanel(
                        timeText = timeText,
                        battery = battery,
                        net = net,
                        media = media,
                        listenerConnected = listenerConnected,
                        toast = toast,
                        onOpenApp = { openMainApp() },
                        onHideBall = { hideBall() },
                        onCollapse = { hidePanel() },
                    )
                }
            }
        }
        // ACTION_OUTSIDE → 收起；其余事件返回 false 透传给 Compose（按钮才有得点）
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                hidePanel()
                panelHiddenByOutsideAt = now()
                true
            } else {
                false
            }
        }
        // 面板内容随数据增减（媒体卡 / 通知摘要出现与消失）时高度会变：按真实
        // 高度重算纵向位置，防止探出屏底
        view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.height > 0 && v.height != lastPanelHeight) {
                lastPanelHeight = v.height
                repositionPanel(v, params)
            }
        }

        runCatching { windowManager.addView(view, params) }.onFailure { return }
        panelView = view
    }

    private fun hidePanel() {
        val view = panelView ?: return
        runCatching { windowManager.removeView(view) }
        panelView = null
        lastPanelHeight = 0
    }

    /** 按面板真实高度校正纵向位置：优先球正下方；探底则翻到球上方并夹在屏内。 */
    private fun repositionPanel(view: View, params: WindowManager.LayoutParams) {
        val anchorParams = ballParams ?: return
        val bounds = screenBounds()
        val height = view.height
        val belowTop = anchorParams.y + currentBallPx() + dp(12)
        params.y = if (belowTop + height <= bounds.height() - dp(10)) {
            belowTop
        } else {
            (anchorParams.y - height - dp(12))
                .coerceIn(dp(10), (bounds.height() - height - dp(10)).coerceAtLeast(dp(10)))
        }
        updateViewLayoutSafe(view, params)
    }

    /** 打开深渊工具：收起面板 + 拉起宿主 launcher Intent（Service 侧必须 NEW_TASK）。 */
    private fun openMainApp() {
        hidePanel()
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(launch) }
    }

    // ── 数据源：电量（真实广播）+ 时间（分钟对齐 tick）+ 网速（每秒采样）──
    private fun registerBattery() {
        // ACTION_BATTERY_CHANGED 是受保护的系统粘性广播：registerReceiver 的
        // 返回值就是最近一次广播（当前电量快照）—— 读数从第一帧起就是真实值。
        // B-29（N-CMP-001 升级前置）：Android 13+ 显式 RECEIVER_NOT_EXPORTED
        //（受保护系统广播照收，暴露面最小化；与 PackageInstallerApkGateway /
        // SignalOverlayService 同模式），老系统降级默认注册。
        val snapshot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                batteryReceiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                Context.RECEIVER_NOT_EXPORTED,
            )
        } else {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
        snapshot?.let { batteryFlow.value = BatteryInfo.from(it) }
    }

    private fun startClock() {
        scope.launch {
            while (isActive) {
                clockFlow.value = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                val now = System.currentTimeMillis()
                val nextMinute = now / MILLIS_PER_MINUTE * MILLIS_PER_MINUTE + MILLIS_PER_MINUTE
                delay(nextMinute - now)
            }
        }
    }

    /**
     * 网速采样：每 [NET_SAMPLE_INTERVAL_MS] 读一次 TrafficStats 累计字节并交给
     * [NetSpeedTracker] 折算（首采样只建基线 → UI 显示「采样中」而非 0）。
     * TrafficStats 返回负值（UNSUPPORTED）→ 如实进入 [NetUiState.Unsupported]。
     */
    private fun startNetSampling() {
        scope.launch {
            while (isActive) {
                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()
                if (rx < 0 || tx < 0) {
                    tracker.reset()
                    netFlow.value = NetUiState.Unsupported
                } else {
                    val sample = tracker.sample(SystemClock.elapsedRealtime(), rx, tx)
                    if (sample != null) {
                        netHistory = (netHistory + sample).takeLast(NetSpeedTracker.HISTORY_MAX)
                        netFlow.value = NetUiState.Ready(sample, netHistory)
                    }
                }
                delay(NET_SAMPLE_INTERVAL_MS)
            }
        }
    }

    // ── 工具 ──────────────────────────────────────────────────────────────
    private fun updateViewLayoutSafe(view: View, params: WindowManager.LayoutParams) {
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun now(): Long = SystemClock.elapsedRealtime()

    /** 球直径（px）：按当前配置折算（ComposeView 的尺寸就是 prefs.ballSizeDp，同源）。 */
    private fun currentBallPx(): Int = prefsFlow.value.ballSizePx(resources.displayMetrics.density)

    /** 真实屏幕范围（overlay 坐标空间）：R+ 用 WindowMetrics，旧版本 getRealSize。 */
    private fun screenBounds(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds
        } else {
            @Suppress("DEPRECATION")
            Point().also { windowManager.defaultDisplay.getRealSize(it) }
                .let { Rect(0, 0, it.x, it.y) }
        }

    private fun islandPrefs(): SharedPreferences =
        getSharedPreferences(IslandPrefs.PREFS_NAME, Context.MODE_PRIVATE)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    // ── 清理（与建立严格相反的顺序）───────────────────────────────────────
    override fun onDestroy() {
        // 1) 先拆两个 overlay 窗口（removeView 触发 composition 释放 —— 此刻
        //    宿主生命周期必须仍在 RESUMED，顺序不可反）；
        hidePanel()
        ballView?.let { view ->
            view.removeCallbacks(deadlineCheck)
            runCatching { windowManager.removeView(view) }
        }
        ballView = null
        ballParams = null
        // 2) 注销广播 / 偏好监听、取消协程（时钟与网速采样停止）；
        runCatching { unregisterReceiver(batteryReceiver) }
        islandPrefs().unregisterOnSharedPreferenceChangeListener(prefsListener)
        scope.cancel()
        // 3) 最后销毁 ServiceLifecycleOwner（RESUMED → DESTROYED + 清 ViewModelStore）。
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        running = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "abyss_island"
        private const val NOTIFICATION_ID = 6673
        private const val PANEL_WIDTH_DP = 320

        /** 面板估高（dp）：状态行 + 媒体卡 + 通知摘要 + 迷你图 + 动作行，随内容取上限；
         *  实际高度变化后由 repositionPanel 二次校正。 */
        private const val PANEL_ESTIMATED_HEIGHT_DP = 360

        /** 贴边半隐藏时的窗口不透明度。 */
        private const val HIDDEN_ALPHA = 0.35f

        /** 拖拽判定阈值（dp）：位移超过即进入拖拽。 */
        private const val GESTURE_SLOP_DP = 8

        /** 面板被外触收起后，点球不再立即重新打开的保护窗口（ms）。 */
        private const val PANEL_REOPEN_GUARD_MS = 400L

        private const val NET_SAMPLE_INTERVAL_MS = 1_000L
        private const val MILLIS_PER_MINUTE = 60_000L

        /**
         * 进程内运行标记（同进程功能页的开关状态来源；比已废弃的
         * ActivityManager.getRunningServices 可靠 —— 同 app 进程内自证状态）。
         */
        @Volatile
        internal var running = false
            private set

        /** 开：前台服务方式启动（宿主已声明 FOREGROUND_SERVICE 权限）。 */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, FloatingBallService::class.java),
            )
        }

        /** 关：stopService → onDestroy 全量清理窗口。 */
        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingBallService::class.java))
        }
    }
}
