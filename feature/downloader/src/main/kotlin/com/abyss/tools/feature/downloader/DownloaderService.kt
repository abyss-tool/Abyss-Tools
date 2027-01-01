package com.abyss.tools.feature.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.IBinder
import android.widget.Toast
import com.abyss.tools.feature.downloader.engine.ApkInstallPolicy
import com.abyss.tools.feature.downloader.engine.TaskSnapshot
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * N-DL-001 FR-014 —— 下载前台服务。
 *
 * 存活语义：**用户发起型、非常驻** —— 只由 UI 前台动作（新建 / 继续）或
 * 完成通知的「安装」动作 `startForegroundService` 拉起；任务全部到达终态
 * 且无在途安装作业后自停。无 BOOT_COMPLETED、无周期任务（与 N-BG-009 同纪律）。
 * targetSdk 28 豁免期不声明 foregroundServiceType；升 target 时按 N-CMP-002
 * 清单整组改造（建议 dataSync）。
 *
 * N-DL-006：APK 任务转入 COMPLETED 且通过 [ApkInstallPolicy] 时，在进度通知之外
 * **另发一条可自清除的「下载完成」通知**（独立 notificationId，服务自停后仍留在栏里），
 * 携带「安装」动作 —— PendingIntent 回本服务的 [ACTION_INSTALL]，经
 * [DownloaderRepository.installApk] 走宿主的 PackageInstaller 通道（同签名门禁 /
 * 用户确认 / 结果等待可长达 120s，故安装作业计入 [installing] 阻止服务自停）。
 */
class DownloaderService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null

    /** N-DL-005：随服务生灭的场景限速监听（蜂窝 / 省电切换就地改速率）。 */
    private var sceneMonitor: DownloadSceneMonitor? = null

    /** N-DL-006：在途安装作业数（> 0 时不得因无活跃下载而自停）。 */
    private val installing = AtomicInteger(0)

    /** N-DL-006：本服务实例里见过「活跃」的任务 id —— 用于识别 活跃→终态 转变，避免重复发完成通知。 */
    private val seenActive = HashSet<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        ensureDoneChannel()
        startForeground(NOTIFICATION_ID, buildNotification("任务启动中"))
        val repo = DownloaderRepository.get(this)
        sceneMonitor = DownloadSceneMonitor(this) { scene ->
            repo.applySceneRate(scene.perTaskBps)
        }.also { it.start() }
        collectJob = serviceScope.launch {
            repo.snapshots.collect { list ->
                trackCompletions(list)
                if (list.none { it.state.isActive } && installing.get() <= 0) {
                    stopSelf()
                } else {
                    val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                    val text = if (list.none { it.state.isActive } && installing.get() > 0) {
                        "等待系统安装确认"
                    } else {
                        summarize(list)
                    }
                    runCatching { nm.notify(NOTIFICATION_ID, buildNotification(text)) }
                }
            }
        }
    }

    override fun onDestroy() {
        sceneMonitor?.stop()
        sceneMonitor = null
        collectJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // N-DL-006：完成通知「安装」动作入口（PendingIntent.getForegroundService）
        if (intent?.action == ACTION_INSTALL) {
            val taskId = intent.getStringExtra(EXTRA_TASK_ID)
            if (!taskId.isNullOrBlank()) startInstall(taskId)
        }
        return START_NOT_STICKY
    }

    /** N-DL-006：把已完成的 APK 交给安装通道；阻塞段在 IO，结果以 Toast 人话回执。 */
    private fun startInstall(taskId: String) {
        installing.incrementAndGet()
        serviceScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    DownloaderRepository.get(this@DownloaderService).installApk(taskId)
                }
                result.onFailure { err ->
                    Toast.makeText(
                        this@DownloaderService,
                        err.message ?: "安装失败",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            } finally {
                installing.decrementAndGet()
                if (DownloaderRepository.get(this@DownloaderService).snapshots.value.none { it.state.isActive }) {
                    stopSelf()
                }
            }
        }
    }

    /**
     * N-DL-006：识别 活跃 → COMPLETED 转变并补发「下载完成 · 安装」通知。
     * 服务冷起时已在完成态的任务不在 [seenActive] 里，不会重复弹通知。
     */
    private fun trackCompletions(list: List<TaskSnapshot>) {
        list.filter { it.state.isActive }.forEach { seenActive.add(it.taskId) }
        list.filter { it.taskId in seenActive && !it.state.isActive }.forEach { snap ->
            seenActive.remove(snap.taskId)
            if (ApkInstallPolicy.canOffer(snap)) postDoneNotification(snap)
        }
    }

    /** 聚合摘要：首个活跃任务名 + 百分比 + 活跃数（通知单行口径）。 */
    private fun summarize(list: List<TaskSnapshot>): String {
        val active = list.filter { it.state.isActive }
        val first = active.firstOrNull() ?: return "全部任务已结束"
        val percent = if (first.totalBytes > 0) {
            (first.receivedBytes * 100 / first.totalBytes).toInt()
        } else {
            0
        }
        return if (active.size > 1) {
            "${first.fileName} $percent% · 共${active.size}个任务"
        } else {
            "${first.fileName} $percent%"
        }
    }

    private fun ensureChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "下载任务",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "多线程下载进行中"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    /** N-DL-006：完成通知通道（独立于进度通道：进度 LOW 静默，完成 DEFAULT 可见可点）。 */
    private fun ensureDoneChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_DONE_ID,
            "下载完成",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "下载完成与安装入口"
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val smallIcon = applicationInfo.icon.takeIf { it != 0 }
            ?: android.R.drawable.sym_def_app_icon
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val content = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle("多线程下载器")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
        if (content != null) builder.setContentIntent(content)
        return builder.build()
    }

    /** N-DL-006：完成通知（可自清除，带「安装」动作；服务自停后仍留在通知栏）。 */
    private fun postDoneNotification(snap: TaskSnapshot) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val smallIcon = applicationInfo.icon.takeIf { it != 0 }
            ?: android.R.drawable.stat_sys_download_done
        val requestCode = snap.taskId.hashCode()
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val installIntent = Intent(this, DownloaderService::class.java)
            .setAction(ACTION_INSTALL)
            .putExtra(EXTRA_TASK_ID, snap.taskId)
        val installPending = PendingIntent.getForegroundService(this, requestCode, installIntent, flags)
        val installAction = Notification.Action.Builder(
            Icon.createWithResource(this, smallIcon),
            "安装",
            installPending,
        ).build()
        val builder = Notification.Builder(this, CHANNEL_DONE_ID)
            .setSmallIcon(smallIcon)
            .setContentTitle("下载完成")
            .setContentText(snap.fileName)
            .setAutoCancel(true)
            .addAction(installAction)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            builder.setContentIntent(PendingIntent.getActivity(this, requestCode, launch, flags))
        }
        runCatching { nm.notify(doneNotificationId(snap.taskId), builder.build()) }
    }

    companion object {
        private const val CHANNEL_ID = "abyss_downloader"
        private const val CHANNEL_DONE_ID = "abyss_downloader_done"
        private const val NOTIFICATION_ID = 40_10
        private const val DONE_NOTIFICATION_BASE = 41_00

        /** N-DL-006：完成通知「安装」动作。 */
        private const val ACTION_INSTALL = "com.abyss.tools.feature.downloader.action.INSTALL"
        private const val EXTRA_TASK_ID = "taskId"

        private fun doneNotificationId(taskId: String): Int =
            DONE_NOTIFICATION_BASE + (taskId.hashCode() and 0x0FFF)

        /** 仅在 UI 前台动作（新建 / 继续）时调用（FR-014 拉起点纪律）。 */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, DownloaderService::class.java))
        }
    }
}