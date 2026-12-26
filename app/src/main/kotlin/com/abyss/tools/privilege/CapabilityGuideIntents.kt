package com.abyss.tools.privilege

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.SHIZUKU_ADB_START_COMMAND
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.ShizukuStatus

/**
 * 「去授权」落点（FEAT-038 FR-007）：能力 → 系统页 / 请求。
 *
 * 纪律：跳转一律 runCatching —— OEM 裁剪设置项时 ActivityNotFoundException
 * 只吞掉不崩；返回 false 让调用方知道没有可达路径（UI 可给一句话提示）。
 * 授权结果不在此缓存：返回 App 后由 onResume 重读真值。
 */
object CapabilityGuideIntents {

    fun open(
        context: Context,
        capability: Capability,
        shizukuStatus: ShizukuStatus,
        onRequestShizukuPermission: () -> Unit,
        onOpenShizuku: () -> Unit,
    ): Boolean = when (capability) {
        Capability.SHIZUKU_SHELL -> {
            val running = shizukuStatus as? ShizukuStatus.Running
            if (running != null && !running.authorized) {
                // NB-SH-001：请求本身可能因为 binder 未送达 / 旧服务端 /
                // 「不再询问」而发不出去；可见提示与自动跳转兜底由
                // MainActivity.requestShizukuPermission 按 outcome 统一处理。
                onRequestShizukuPermission()
            } else {
                // N-PRW-001 F7 · SHIZUKU_ACTIVATION 分支（T0/T1）：未装 →
                // 官方下载页；已装未运行 → 变体管理器。本 App 无 shell 身份
                //（鸡生蛋），绝不 exec 激活命令 —— 命令仅由提权工作台展示
                //（[SHIZUKU_ADB_START_COMMAND]，用户自行执行）。
                if (!openShizukuActivation(context)) onOpenShizuku()
            }
            // true = 动作已派发（不是「授权已成功」），调用方据此不再二次跳转。
            true
        }
        Capability.ACCESSIBILITY -> startActivity(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        Capability.DEVICE_ADMIN_ACTIVE -> startActivity(context, addDeviceAdminIntent(context))
        Capability.DHIZUKU_ACTIVE -> openDhizuku(context)
        Capability.INSTALL_UNKNOWN -> startActivity(
            context,
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ),
        )
        Capability.OVERLAY -> startActivity(
            context,
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ),
        )
        Capability.SELF_BRANDING, Capability.APP_OBSERVE -> false
    }

    /** 添加设备管理员（系统确认页；EXTRA_ADD_EXPLANATION 如实说明影响）。 */
    fun addDeviceAdminIntent(context: Context): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(
                DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                ComponentName(context, AbyssDeviceAdminReceiver::class.java),
            )
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "激活后可解锁 abyss-ultra 档能力；设备策略动作见「设备管理器」，可随时在设置中取消激活",
            )
        }

    /**
     * N-PRW-001 F7 · SHIZUKU_ACTIVATION：Shizuku 未运行时的启动引导 ——
     * 已装任一变体 → 跳变体管理器（注册表逐个探测）；一个未装 → 兜底官方
     * 下载页（[ShizukuMonitor.shizukuEntryIntent] 统一裁决）。
     *
     * 纪律（N-NXS-003 §4 同源）：本分支**只发 Intent，零 Runtime.getRuntime() /
     * 零 exec** —— 启动 Shizuku 服务需 adb shell 级命令，App 此刻无 shell 身份；
     * 电脑 ADB 启动命令见 [SHIZUKU_ADB_START_COMMAND]，仅供提权工作台展示。
     */
    fun openShizukuActivation(context: Context): Boolean =
        startActivity(context, ShizukuMonitor.shizukuEntryIntent(context))

    /** Dhizuku：已装提供端 → 发授权请求；未装 → 退到设备管理员确认页（至少可达）。 */
    private fun openDhizuku(context: Context): Boolean {
        if (DhizukuBridge.providerInstalled(context) && DhizukuBridge.requestPermission(context)) return true
        return startActivity(context, addDeviceAdminIntent(context))
    }

    private fun startActivity(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)
}
