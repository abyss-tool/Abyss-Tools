package com.abyss.tools.feature.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.shell.ClipboardChannelState
import com.abyss.tools.core.shell.ClipboardShellGateway
import com.abyss.tools.core.shell.ShizukuMonitor
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * [ClipboardHub] 的 Android 装配（手动 DI：由 `ServiceRegistry.init` 调用一次）。
 *
 * 职责：把 `filesDir/clipboard/history.json`、SharedPreferences 开关、系统剪贴板
 * 写入接到协调器上；订阅 Shizuku 状态以便在授权 / 重启后恢复后台通道；并把
 * 后台通道的失败落诊断日志（页面不在前台时失败没有人看见，诊断中心至少查得到）。
 */
object ClipboardHubWiring {

    /** 「后台记录」开关的独立 prefs 域（与主壳设置隔离）。 */
    const val PREFS_NAME = "abyss_clipboard"

    private const val KEY_BACKGROUND_ENABLED = "background_enabled"

    /** 历史文件相对 filesDir 的目录与文件名。 */
    fun historyFile(context: Context): File =
        File(File(context.filesDir, "clipboard"), "history.json")

    fun create(
        context: Context,
        channel: ClipboardShellGateway,
        scope: CoroutineScope,
    ): ClipboardHub {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

        val hub = ClipboardHub(
            file = ClipboardHistoryFile(historyFile(appContext)),
            channel = channel,
            preference = object : ClipboardCapturePreference {
                override val backgroundEnabled: Boolean
                    get() = prefs.getBoolean(KEY_BACKGROUND_ENABLED, false)

                override fun setBackgroundEnabled(enabled: Boolean) {
                    prefs.edit().putBoolean(KEY_BACKGROUND_ENABLED, enabled).apply()
                }
            },
            writeClipboard = { text ->
                val manager = clipboard
                    ?: throw IllegalStateException("剪贴板系统服务不可用")
                manager.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, text))
            },
            scope = scope,
        )

        scope.launch {
            channel.state.collect { state -> traceChannelState(state) }
        }

        // Shizuku 状态变化（binder 送达 / 授权完成 / 服务重启）时，开关开着就重新
        // 拉起后台通道：应用启动瞬间 binder 往往还没送达，首次尝试会落到
        // Unavailable，靠这里的回调在送达后自动恢复。
        runCatching { ShizukuMonitor.addListener { hub.refreshBackgroundCapture() } }
            .onFailure { e ->
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.SHIZUKU,
                    subject = "clipboard",
                    message = "剪贴板后台通道的状态监听注册失败：${e.message ?: e.javaClass.simpleName}",
                )
            }
        return hub
    }

    /** 通道失败落诊断（Unavailable 属前置条件不满足，记 info 不刷告警）。 */
    private fun traceChannelState(state: ClipboardChannelState) {
        when (state) {
            is ClipboardChannelState.Failed -> DiagnosticsLog.warn(
                DiagnosticsLog.Kind.SHIZUKU,
                subject = "clipboard",
                message = "剪贴板后台记录失败：${state.reason}",
            )

            is ClipboardChannelState.Unavailable -> DiagnosticsLog.info(
                DiagnosticsLog.Kind.SHIZUKU,
                subject = "clipboard",
                message = "剪贴板后台记录不可用：${state.reason}",
            )

            else -> Unit
        }
    }

    /** 写回剪贴板时的条目标签（系统剪贴板浮层不展示该标签，仅作来源标记）。 */
    private const val CLIP_LABEL = "abyss"
}
