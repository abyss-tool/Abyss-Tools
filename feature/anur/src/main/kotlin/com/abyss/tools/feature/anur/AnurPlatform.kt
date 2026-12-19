package com.abyss.tools.feature.anur

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import com.abyss.tools.core.anur.AnurAvailability
import com.abyss.tools.core.anur.AnurBus
import com.abyss.tools.core.anur.AnurCallContext
import com.abyss.tools.core.anur.AnurCapabilityExecutor
import com.abyss.tools.core.anur.AnurCapabilitySpec
import com.abyss.tools.core.anur.AnurExecResult
import com.abyss.tools.core.anur.AnurHostException
import com.abyss.tools.core.anur.AnurLinks
import com.abyss.tools.core.anur.AnurProvider
import com.abyss.tools.core.anur.AnurSpec
import com.abyss.tools.core.shell.ShellGateway
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.min

/**
 * 能力执行器的 Android 实现：shell 能力走 [ShellGateway]（Shizuku adb 上下文，
 * 由 app 壳装配时决定直连还是归墟门面），宿主能力用平台 API 兑现。
 *
 * 职责边界：裁决（声明 / 风险 / 同意 / 限速）全部在 `AnurCapabilityGateway`，
 * 这里只负责「怎么执行」—— 执行器永远不说「不」，只说「失败」。
 */
class AnurPlatformExecutor(
    private val context: Context,
    private val shell: ShellGateway,
    private val bus: AnurBus,
    private val availabilityProvider: () -> AnurAvailability,
) : AnurCapabilityExecutor {

    override val availability: AnurAvailability get() = availabilityProvider()

    override suspend fun shell(command: String, provider: AnurProvider, ctx: AnurCallContext): AnurExecResult {
        // v1 只有一条 adb 通道（ROOT 与 SHIZUKU 同路）；provider 记进审计侧的信息由网关负责
        val result = shell.exec(command, AnurSpec.CAPABILITY_TIMEOUT_MS)
        return result.fold(
            onSuccess = { r ->
                if (r.isSuccess) {
                    AnurExecResult(ok = true, stdout = r.stdout, stderr = r.stderr)
                } else {
                    AnurExecResult.failed(when {
                        r.timedOut -> "命令超时（${AnurSpec.CAPABILITY_TIMEOUT_MS / 1000} 秒）"
                        r.streamAbandoned -> "输出流异常中断"
                        else -> "退出码 ${r.exitCode}${r.stderr.take(80).takeIf { it.isNotBlank() }?.let { "：$it" } ?: ""}"
                    })
                }
            },
            onFailure = { e -> AnurExecResult.failed(e.message ?: e::class.simpleName ?: "命令通道不可用") },
        )
    }

    override suspend fun host(spec: AnurCapabilitySpec, args: Map<String, String>, ctx: AnurCallContext): AnurExecResult = try {
        when (spec.tag) {
            "ui.toast" -> {
                val text = args.getValue("text")
                mainHandler.post { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
                AnurExecResult(ok = true)
            }
            "ui.haptic" -> {
                val timings = HAPTIC[args.getValue("pattern")] ?: HAPTIC.getValue("medium")
                vibrate(timings)
                AnurExecResult(ok = true)
            }
            "ui.notify" -> {
                notify(ctx.moduleId, args.getValue("title"), args.getValue("text"))
                AnurExecResult(ok = true)
            }
            "ui.open" -> {
                val url = args["url"]
                val pkg = args["package"]
                when {
                    url != null -> {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        AnurExecResult(ok = true)
                    }
                    pkg != null -> {
                        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                            ?: return AnurExecResult.failed("设备上没有可打开的「$pkg」")
                        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        AnurExecResult(ok = true)
                    }
                    else -> AnurExecResult.failed("url 与 package 至少给一个")
                }
            }
            "net.fetch" -> AnurExecResult(ok = true, value = HttpsOnly.fetch(args.getValue("url"), args["maxBytes"]?.toIntOrNull() ?: 65_536))
            "media.tone" -> {
                tone(args.getValue("tone"), args["durationMs"]?.toIntOrNull() ?: 300)
                AnurExecResult(ok = true)
            }
            "bus.emit" -> {
                val outcome = bus.publish(ctx.moduleId, args.getValue("event"), args["payload"] ?: "{}")
                when (val r = outcome) {
                    is com.abyss.tools.core.anur.AnurBusResult.Published -> AnurExecResult(ok = true, value = r.receivers)
                    is com.abyss.tools.core.anur.AnurBusResult.Rejected -> AnurExecResult.failed(r.reason)
                }
            }
            "bus.subscribe" -> {
                val event = args.getValue("event")
                if (bus.subscribe(ctx.moduleId, event)) {
                    AnurExecResult(ok = true, value = bus.namespaced(ctx.moduleId, event))
                } else {
                    AnurExecResult.failed("事件名「$event」不合法，或订阅数已满")
                }
            }
            else -> AnurExecResult.failed("宿主没有实现「${spec.tag}」（需要更新宿主）")
        }
    } catch (e: Exception) {
        AnurExecResult.failed(e.message ?: e::class.simpleName ?: "宿主能力执行失败")
    }

    // ── 平台兑现 ───────────────────────────────────────────────────────────

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun vibrate(timings: LongArray) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
    }

    private fun notify(moduleId: String, title: String, text: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.getNotificationChannel(NOTIFY_CHANNEL) ?: manager.createNotificationChannel(
                NotificationChannel(NOTIFY_CHANNEL, "anurjs 模块", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, NOTIFY_CHANNEL)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(context)
        }
        // 点开通知直达发通知的模块（通知凭据见 AnurRuntimeHub）：意图显式指向本应用、
        // 不可变，别的应用既改不了也读不到里面的令牌
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(AnurLinks.build(moduleId, emptyMap())))
            .setPackage(context.packageName)
            .putExtra(AnurRuntimeHub.EXTRA_NOTIFICATION_TOKEN, AnurRuntimeHub.issueNotificationToken(moduleId))
        val tap = PendingIntent.getActivity(
            context,
            title.hashCode(),
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(NOTIFY_TAG, title.hashCode(), builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title.take(64))
            .setContentText(text.take(160))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build())
    }

    private fun tone(name: String, durationMs: Int) {
        val constant = when (name) {
            "ack" -> ToneGenerator.TONE_PROP_ACK
            "nack" -> ToneGenerator.TONE_PROP_NACK
            "prompt" -> ToneGenerator.TONE_PROP_PROMPT
            "beep" -> ToneGenerator.TONE_PROP_BEEP
            "dtmf0" -> ToneGenerator.TONE_DTMF_0
            "dtmf1" -> ToneGenerator.TONE_DTMF_1
            "dtmf2" -> ToneGenerator.TONE_DTMF_2
            "dtmf3" -> ToneGenerator.TONE_DTMF_3
            "dtmf4" -> ToneGenerator.TONE_DTMF_4
            "dtmf5" -> ToneGenerator.TONE_DTMF_5
            "dtmf6" -> ToneGenerator.TONE_DTMF_6
            "dtmf7" -> ToneGenerator.TONE_DTMF_7
            "dtmf8" -> ToneGenerator.TONE_DTMF_8
            "dtmf9" -> ToneGenerator.TONE_DTMF_9
            "dtmfstar" -> ToneGenerator.TONE_DTMF_S
            else -> ToneGenerator.TONE_DTMF_P
        }
        val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        mainHandler.postDelayed({
            try {
                generator.startTone(constant, durationMs)
            } finally {
                mainHandler.postDelayed({ generator.release() }, (durationMs + 400).toLong())
            }
        }, 0)
    }

    private companion object {
        const val NOTIFY_CHANNEL = "anur.modules"
        const val NOTIFY_TAG = "anur.module"

        /** 震动节奏（毫秒）：light / medium / heavy / tick / double。 */
        val HAPTIC = mapOf(
            "light" to longArrayOf(0, 15),
            "medium" to longArrayOf(0, 40),
            "heavy" to longArrayOf(0, 120),
            "tick" to longArrayOf(0, 10),
            "double" to longArrayOf(0, 20, 80, 20),
        )
    }
}

/**
 * 模块网络出口：只认 `https://`（明文 HTTP 是规范红线），带连接 / 读取超时与体积上限，
 * 跨协议重定向（https → http）由 HttpsURLConnection 天然拒绝 —— 不跟随。
 */
object HttpsOnly {

    fun urlProblem(url: String): String? = when {
        !url.startsWith("https://", ignoreCase = true) -> "只允许 https:// 链接"
        url.length > 2048 -> "链接过长（上限 2048 字符）"
        else -> null
    }

    suspend fun fetch(url: String, maxBytes: Int): String = withContext(Dispatchers.IO) {
        urlProblem(url)?.let { throw AnurHostException(it) }
        val capped = min(maxBytes.coerceAtLeast(256), 262_144)
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            connection.instanceFollowRedirects = true
            val length = connection.contentLengthLong
            if (length > capped) throw AnurHostException("响应 ${length} 字节，超过上限 $capped 字节")
            val stream = connection.errorStream ?: connection.inputStream
            val bytes = stream.use { it.readNBytesCompat(capped) }
            if (connection.responseCode !in 200..299) {
                throw AnurHostException("HTTP ${connection.responseCode}")
            }
            String(bytes, Charsets.UTF_8).also { if (it.toByteArray(Charsets.UTF_8).size > capped) throw AnurHostException("响应超过上限 $capped 字节") }
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val buffer = ByteArray(limit)
        var read = 0
        while (read < limit) {
            val n = read(buffer, read, limit - read)
            if (n < 0) break
            read += n
        }
        return buffer.copyOf(read)
    }
}
