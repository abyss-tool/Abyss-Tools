package com.abyss.tools.feature.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 开机自启接收器：开机后若「自动检查与拦截」处于开启态，拉起触发守护服务。
 *
 * 这是自保护的一环（重启复活），但只在用户显式开启自动防护时生效 ——
 * 绝不静默常驻（对齐护盾的 fail-safe 缺省）。
 */
class GuardBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!GuardSettings(context).autoGuard) return
        runCatching {
            context.startForegroundService(Intent(context, GuardTriggerService::class.java))
        }
    }
}
