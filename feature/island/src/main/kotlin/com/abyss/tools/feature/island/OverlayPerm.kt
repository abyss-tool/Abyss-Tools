package com.abyss.tools.feature.island

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * 悬浮窗（SYSTEM_ALERT_WINDOW）授权层。
 *
 * 官方通道直达：Settings.canDrawOverlays 判定 + ACTION_MANAGE_OVERLAY_PERMISSION
 * 带 package Uri 跳到本应用一页的授权开关 —— 不碰任何反射 / 内部 API。
 */
internal object OverlayPerm {

    /** 宿主 applicationId（MainActivity 所在包）。 */
    private const val HOST_PACKAGE = "com.abyss.tools"

    /** 是否已获得「显示在其他应用上层」授权（官方 API，无副作用）。 */
    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    /**
     * 本应用的悬浮窗授权页 Intent（带 package Uri 直达单应用开关页）。
     *
     * 注：包名按本仓库既定 applicationId 直写（模块内无 BuildConfig，且该签名
     * 保持无参 —— 若未来出现不同 applicationId 的构建变体，需改为接收 Context
     * 的重载并以 context.packageName 构造 Uri）。
     */
    fun overlaySettingsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:$HOST_PACKAGE"),
    )
}

/**
 * 通知访问（NotificationListenerService）授权层。
 *
 * 判定用官方 API `NotificationManagerCompat.getEnabledListenerPackages`：它按
 * **包**返回已启用的监听 —— 本包另有歌词模块的监听组件，用户只开了歌词时这里
 * 也会显示已授权；灵动岛组件是否被真正绑定以 [MediaNowBus.connected] 为准
 * （系统绑定成功后监听服务会置位）。设置页如实说明两个条目建议都开启。
 */
internal object ListenerPerm {

    /** 是否已授予通知访问（包级口径，见类注释）。 */
    fun isGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** 系统「通知访问」设置页（官方 Action，不带包 Uri —— 该页按应用列出监听组件）。 */
    fun settingsIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}
