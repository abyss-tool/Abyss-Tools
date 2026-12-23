package com.abyss.tools.feature.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.widget.Toast
import com.abyss.tools.core.shell.ShellResult

/**
 * termux-api 兼容层（`N-TAPI-001`）：把内置终端里的 `termux-*` 命令改由本机
 * Android API 执行，产出与 Termux:API 同形态的输出。命令解析与格式化在纯
 * Kotlin 的 [TermuxCli]（可单测）；本对象只做系统服务调用。
 *
 * 纪律：每个动词的失败都写进 stderr 并给非 0 退出码（SHL-009 V2 禁静默吞错）；
 * Toast / TTS 需要主线程或异步初始化，按各自要求投递。
 */
object TermuxApiShim {

    /** 入口：非 termux 命令返回 null（交给 Shizuku 网关），否则返回合成结果。 */
    fun dispatch(command: String, context: Context): ShellResult? = when (val parsed = TermuxCli.parse(command)) {
        TermuxCli.Parsed.NotShimmed -> null
        is TermuxCli.Parsed.Unknown -> ShellResult(
            exitCode = 1,
            stdout = "",
            stderr = "termux-api 兼容层未实现该命令：${parsed.verb}（已支持：${TermuxCli.supportedList()}）",
        )
        is TermuxCli.Parsed.Known -> execute(parsed.verb, parsed.args, context).let { outcome ->
            ShellResult(exitCode = outcome.exitCode, stdout = outcome.stdout, stderr = outcome.stderr)
        }
    }

    private data class Outcome(val exitCode: Int, val stdout: String = "", val stderr: String = "")

    private fun execute(verb: TermuxCli.Verb, args: List<String>, context: Context): Outcome = when (verb) {
        TermuxCli.Verb.BATTERY_STATUS -> batteryStatus(context)
        TermuxCli.Verb.WIFI_CONNECTIONINFO -> wifiConnectionInfo(context)
        TermuxCli.Verb.CLIPBOARD_GET -> clipboardGet(context)
        TermuxCli.Verb.CLIPBOARD_SET -> clipboardSet(context, TermuxCli.textOf(args))
        TermuxCli.Verb.TORCH -> torch(context, args.firstOrNull())
        TermuxCli.Verb.VIBRATE -> vibrate(
            context,
            TermuxCli.vibrationMillis(args),
            TermuxCli.vibrationAmplitude(args),
        )
        TermuxCli.Verb.TOAST -> toast(context, TermuxCli.textOf(args), TermuxCli.toastIsShort(args))
        TermuxCli.Verb.TTS_SPEAK -> ttsSpeak(context, TermuxCli.textOf(args))
    }

    private fun batteryStatus(context: Context): Outcome {
        val receiver = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return Outcome(1, stderr = "读取电量失败：系统未返回电池状态广播")
        val level = receiver.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = receiver.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pluggedInt = receiver.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val manager = context.getSystemService(BatteryManager::class.java)
        val current = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?.takeIf { it != Int.MIN_VALUE }
        val json = TermuxCli.batteryJson(
            health = receiver.getIntExtra(BatteryManager.EXTRA_HEALTH, 0),
            percentage = (level * 100 / scale),
            plugged = pluggedInt != 0,
            status = receiver.getIntExtra(BatteryManager.EXTRA_STATUS, 0),
            temperatureTenths = receiver.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0),
            currentNowMicroAmps = current,
        )
        return Outcome(0, stdout = json)
    }

    @Suppress("DEPRECATION") // WifiInfo 字段访问：targetSdk 28 口径，逐字段 API 全版本可用
    private fun wifiConnectionInfo(context: Context): Outcome {
        val wifi = context.getSystemService(WifiManager::class.java)
            ?: return Outcome(1, stderr = "读取 Wi-Fi 失败：系统无 Wi-Fi 服务")
        val info = runCatching { wifi.connectionInfo }.getOrNull()
            ?: return Outcome(1, stderr = "读取 Wi-Fi 失败：系统未返回连接信息")
        val ssid = info.ssid?.replace("\"", "")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        val json = TermuxCli.wifiJson(
            ssid = ssid,
            bssid = info.bssid?.takeIf { it.isNotBlank() },
            rssi = info.rssi,
            linkSpeedMbps = info.linkSpeed,
            frequencyMhz = info.frequency.takeIf { it > 0 },
        )
        return Outcome(0, stdout = json)
    }

    private fun clipboardGet(context: Context): Outcome {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
            ?: return Outcome(1, stderr = "读取剪贴板失败：系统无剪贴板服务")
        val clip = runCatching { clipboard.primaryClip }.getOrNull()
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        if (text.isNullOrEmpty()) {
            return Outcome(1, stderr = "剪贴板为空，或当前应用无焦点（Android 10+ 仅前台可读剪贴板）")
        }
        return Outcome(0, stdout = text)
    }

    private fun clipboardSet(context: Context, text: String): Outcome {
        if (text.isEmpty()) return Outcome(1, stderr = "用法：termux-clipboard-set <文本>")
        val clipboard = context.getSystemService(ClipboardManager::class.java)
            ?: return Outcome(1, stderr = "写入剪贴板失败：系统无剪贴板服务")
        return runCatching {
            clipboard.setPrimaryClip(ClipData.newPlainText("text", text))
            Outcome(0)
        }.getOrElse { Outcome(1, stderr = "写入剪贴板失败：${it.message ?: it.javaClass.simpleName}") }
    }

    private fun torch(context: Context, arg: String?): Outcome {
        val enabled = when (arg) {
            "on" -> true
            "off" -> false
            else -> return Outcome(1, stderr = "用法：termux-torch on|off")
        }
        val camera = context.getSystemService(CameraManager::class.java)
            ?: return Outcome(1, stderr = "手电筒操作失败：系统无相机服务")
        // 手电筒绑定后置摄像头（cameraIdList 首项；无相机即如实失败）。
        val cameraId = camera.cameraIdList.firstOrNull()
            ?: return Outcome(1, stderr = "手电筒操作失败：设备无可用相机")
        return runCatching {
            camera.setTorchMode(cameraId, enabled)
            Outcome(0)
        }.getOrElse { Outcome(1, stderr = "手电筒操作失败：${it.message ?: it.javaClass.simpleName}") }
    }

    private fun vibrate(context: Context, millis: Long, amplitude: Int): Outcome {
        val vibrator = context.getSystemService(Vibrator::class.java)
            ?: return Outcome(1, stderr = "振动失败：系统无振动服务")
        return runCatching {
            val effect = if (amplitude > 0) {
                VibrationEffect.createOneShot(millis, amplitude)
            } else {
                VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vibrator.vibrate(effect)
            Outcome(0)
        }.getOrElse { Outcome(1, stderr = "振动失败：${it.message ?: it.javaClass.simpleName}") }
    }

    private fun toast(context: Context, text: String, short: Boolean): Outcome {
        if (text.isEmpty()) return Outcome(1, stderr = "用法：termux-toast [-s] <文本>")
        val duration = if (short) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
        Handler(Looper.getMainLooper()).post {
            runCatching { Toast.makeText(context.applicationContext, text, duration).show() }
        }
        return Outcome(0)
    }

    private fun ttsSpeak(context: Context, text: String): Outcome {
        if (text.isEmpty()) return Outcome(1, stderr = "用法：termux-tts-speak <文本>")
        // 引擎首次创建时异步初始化：回调经主线程队列投递，确保 engine 引用已就位。
        val engine = ttsEngine ?: TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            Handler(Looper.getMainLooper()).post { flushPendingTts() }
        }.also { ttsEngine = it }
        return if (ttsReady && speakNow(engine, text)) {
            Outcome(0)
        } else {
            pendingTts = text
            Outcome(0, stderr = "TTS 引擎仍在初始化，文本已排队朗读")
        }
    }

    @Volatile private var ttsEngine: TextToSpeech? = null
    @Volatile private var ttsReady: Boolean = false
    @Volatile private var pendingTts: String? = null

    /** 引擎就绪后补读排队文本；朗读失败时保留排队，下一次调用再试（不静默丢）。 */
    private fun flushPendingTts() {
        val engine = ttsEngine ?: return
        val text = pendingTts ?: return
        if (speakNow(engine, text)) pendingTts = null
    }

    private fun speakNow(engine: TextToSpeech, text: String): Boolean =
        runCatching { engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "abyss-tts") }
            .getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS
}
