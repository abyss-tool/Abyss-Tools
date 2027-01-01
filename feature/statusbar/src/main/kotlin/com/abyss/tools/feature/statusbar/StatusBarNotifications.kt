package com.abyss.tools.feature.statusbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.abyss.tools.core.statusbar.AbyssIconSlot
import com.abyss.tools.core.statusbar.BarContent
import com.abyss.tools.core.statusbar.StatusBarContract

/**
 * 通知面（N-SBAR-001）：一条前台服务通知承担「引擎常驻」与「通知内容行」两个角色。
 *
 *  - 内容行未点亮：通知只写「引擎运行中」（低重要性、无声音、无角标）；
 *  - 内容行点亮：通知本体就是状态条在通知区的显示面 —— 标题 / 正文与覆盖层、
 *    小组件**同一份** [BarContent]（单一数据源，五个显示面同源）。
 *
 * 诚实边界：通知在通知区，**不在**系统状态栏左侧图标位（那是 NOTIFICATION_SMALL_ICON
 * 的事）；用户可在系统层关闭本渠道，关闭后读回断言失败 → 该面记「被拦截」而非假装成功。
 */
internal object StatusBarNotifications {

    const val CHANNEL_ID = "abyss_statusbar"
    const val ENGINE_NOTIFICATION_ID = 4301
    const val ACTION_STOP = "com.abyss.tools.action.STOP_STATUS_BAR"
    private const val STOP_REQUEST_CODE = 4302
    private const val OPEN_REQUEST_CODE = 4303

    /** 引擎在跑但内容行未点亮时的占位标题（读回断言据此区分「占位」与「内容行」）。 */
    private const val IDLE_TITLE = "状态栏调整运行中"
    private const val IDLE_TEXT = "正在为已点亮的显示面提供数据"
    private const val CHANNEL_NAME = "状态栏调整"
    // keep-text: 渠道说明（系统设置页展示，需说清「无声音」以免用户误以为会响）
    private const val CHANNEL_DESCRIPTION = "状态栏内容行与调整引擎的常驻通知（低重要性、无声音）"
    private const val STOP_ACTION = "关闭"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = CHANNEL_DESCRIPTION
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            NotificationManagerCompat.from(context).getNotificationChannelCompat(CHANNEL_ID)?.importance !=
            NotificationManagerCompat.IMPORTANCE_NONE

    /** 引擎常驻通知（内容行未点亮时用；点亮时直接用 [buildRow]）。 */
    fun buildEngine(context: Context): Notification =
        base(context)
            .setSmallIcon(R.drawable.ic_stat_statusbar)
            .setContentTitle(IDLE_TITLE)
            .setContentText(IDLE_TEXT)
            .setOngoing(true)
            .build()

    /** 内容行通知（与覆盖层 / 小组件同一份 [content]）。 */
    fun buildRow(context: Context, contract: StatusBarContract, content: BarContent): Notification {
        val abyssIcon = contract.features.abyssIcon && contract.icon.slot != AbyssIconSlot.OVERLAY_SELF_DRAW
        return base(context)
            .setSmallIcon(if (abyssIcon) R.drawable.ic_stat_abyss else R.drawable.ic_stat_statusbar)
            .setContentTitle(content.headline)
            .setContentText(content.detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.marqueeText))
            .setContentIntent(openAppIntent(context))
            .setOngoing(true)
            .addAction(0, STOP_ACTION, stopIntent(context))
            .build()
    }

    /**
     * 刷新引擎通知：[rowActive] 为真则换成内容行，否则回落占位通知。
     * 同一 id 复用 —— `notify()` 更新前台服务通知本体（不产生第二条通知）。
     */
    fun refresh(context: Context, contract: StatusBarContract, content: BarContent, rowActive: Boolean) {
        val notification = if (rowActive) buildRow(context, contract, content) else buildEngine(context)
        NotificationManagerCompat.from(context).notify(ENGINE_NOTIFICATION_ID, notification)
    }

    /** 读回：引擎通知是否在线且承载的是内容行（非占位标题）。 */
    fun rowVisible(context: Context): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        val posted = manager.activeNotifications.firstOrNull { it.id == ENGINE_NOTIFICATION_ID } ?: return false
        val title = posted.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        return title != null && title != IDLE_TITLE
    }

    /** 读回：已发布通知的小图标是否为深渊图标（`Notification.icon` = 资源型小图标的 resId）。 */
    fun smallIconIsAbyss(context: Context): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return manager.activeNotifications.any {
            it.id == ENGINE_NOTIFICATION_ID && it.notification.icon == R.drawable.ic_stat_abyss
        }
    }

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(ENGINE_NOTIFICATION_ID)
    }

    private fun base(context: Context): NotificationCompat.Builder {
        ensureChannel(context)
        // CATEGORY_STATUS + 仅可见于未锁屏：与系统状态栏语义一致（锁屏不展示读数）
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
    }

    private fun openAppIntent(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE, launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun stopIntent(context: Context): PendingIntent {
        val intent = Intent(context, StatusBarOverlayService::class.java).setAction(ACTION_STOP)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, STOP_REQUEST_CODE, intent, flags)
        } else {
            PendingIntent.getService(context, STOP_REQUEST_CODE, intent, flags)
        }
    }
}
