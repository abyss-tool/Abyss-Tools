package com.abyss.tools.feature.statusbar

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.abyss.tools.core.common.Capability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 快捷设置磁贴（N-SBAR-001 启动方式 · QS_TILE）。
 *
 * 语义：**总开关**。点一下 = 按当前契约与当前能力启动（有悬浮窗授权则覆盖层，
 * 否则落到通知行）；再点一下 = 全部回滚并停引擎。Android 10 起带副标题
 * （状态条主行，随引擎推送刷新）。
 *
 * 诚实边界：磁贴**不能**由应用自行拖进快捷设置 —— 用户手动添加（onTileAdded 回调
 * 落盘，作为「磁贴面已生效」的读回依据）；磁贴只在下拉面板里可见，不在状态栏上。
 * 磁贴里没有 ShellGateway：实验性方式（Shizuku 图标黑名单）只能从功能页启动。
 */
class StatusBarTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        bound = this
    }

    override fun onDestroy() {
        bound = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onTileAdded() {
        StatusBarPrefs.setTileAdded(applicationContext, true)
    }

    override fun onTileRemoved() {
        StatusBarPrefs.setTileAdded(applicationContext, false)
    }

    override fun onStartListening() {
        render()
    }

    override fun onClick() {
        val context = applicationContext
        if (StatusBarPrefs.enabled(context)) {
            StatusBarLaunchController.stopEverything(context)
            render()
            return
        }
        val contract = StatusBarPrefs.read(context).contract
        if (contract == null) {
            // 配置被拒：磁贴不拿默认值冒充正常，提示到功能页恢复默认
            lastClickError = "配置无法识别，请到功能页恢复默认"
            render()
            return
        }
        if (busy) {
            render()
            return
        }
        busy = true
        scope.launch {
            try {
                lastClickError = null
                StatusBarLaunchController(context, gateway = null).launch(contract, capabilities(context))
                // launch() 内部已把逐方式终态写进台账；失败原因统一在功能页展示
            } finally {
                busy = false
                render()
            }
        }
    }

    private fun render() {
        val tile = qsTile ?: return
        val enabled = StatusBarPrefs.enabled(applicationContext)
        val text = subtitleText(enabled)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = text
        }
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    /** 副标题：点按失败原因 > 读数（网速 / 电量 / 主行截短）> 运行状态。 */
    private fun subtitleText(enabled: Boolean): String {
        lastClickError?.let { return it }
        if (!enabled) return "未开启"
        val content = StatusBarOverlayService.liveContent
        val reading = content?.netText ?: content?.batteryText ?: content?.headline
        return reading?.take(SUBTITLE_MAX) ?: "运行中"
    }

    private fun capabilities(context: Context): Set<Capability> =
        if (Settings.canDrawOverlays(context)) setOf(Capability.OVERLAY) else emptySet()

    companion object {

        private const val SUBTITLE_MAX = 12
        private const val PUSH_THROTTLE_MS = 15_000L

        /** 当前被系统绑定的磁贴实例（仅在下拉面板可见时有值）。 */
        @Volatile
        private var bound: StatusBarTileService? = null

        @Volatile
        private var lastPushAt = 0L

        @Volatile
        private var busy = false

        @Volatile
        private var lastClickError: String? = null

        /**
         * 引擎推送：磁贴在屏则就地刷新副标题；不在屏时 15 秒内至多请求系统重新绑定一次
         * （`requestListeningState` 走系统，频繁调用费电且受系统限流）。
         */
        fun pushSubtitle(context: Context) {
            val instance = bound
            if (instance != null) {
                mainHandler.post { instance.render() }
                return
            }
            requestRefresh(context)
        }

        /**
         * 请求系统重新绑定磁贴（onStartListening → 重绘副标题）。
         * 引擎推送走节流（15 秒内至多一次）；`force` 供启动控制器的读回断言绕过节流
         *（断言不能因为「刚推过」被判成失败）。被系统拒绝时只记诊断并返回 false。
         */
        fun requestRefresh(context: Context, force: Boolean = false): Boolean {
            val now = System.currentTimeMillis()
            if (!StatusBarPrefs.tileAdded(context)) return false
            if (!force && now - lastPushAt < PUSH_THROTTLE_MS) return true
            lastPushAt = now
            return runCatching { requestListeningState(context, ComponentName(context, StatusBarTileService::class.java)) }
                .onFailure { BarDiagnostics.warn("磁贴刷新请求失败：${it.javaClass.simpleName}") }
                .isSuccess
        }

        private val mainHandler = Handler(Looper.getMainLooper())
    }
}
