package com.abyss.tools.privilege

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog

/**
 * UsageStats 前台应用传感器（N-ACC-001 FR-002 / N-POL-001 触发源预留）。
 *
 * 「代点」下线后的前台包名感知迁移载体：官方路径是
 * [UsageStatsManager]（需用户在系统设置授予「使用情况访问」特殊权限），
 * 而非 AccessibilityService。诚实边界（FR-002 原文）：
 *  - 未授予使用情况访问权限 → 传感器优雅停摆（poll 循环空转，
 *    不推断、不回退无障碍），UI 侧给出人话引导；
 *  - UsageStatsManager 无数据 ≠ 无前台应用 —— [latestForeground]
 *    返回 null 时调用方必须「当作未知」而非「当作桌面」（fail-closed）。
 *
 * 轮询纪律：单守护线程（与 v0.7.0 图标自愈线程同款 Thread 形态，不新建
 * FGS / 不注册 BOOT_COMPLETED —— Android 16 行为变更合规）；每轮先读
 * 策略开关（SharedPreferences 读，纳秒级），未启用即空转；跨触发集边界
 * 才回调 [IconAutoSwitch.onForeground]（防抖由其内部纪律承担）。
 */
object UsageStatsForegroundSensor {

    /** 轮询间隔：前台感知 3s 粒度（图标切换场景的人手速度足够）。 */
    private const val POLL_INTERVAL_MS = 3_000L

    /** 事件回看窗口：取近 10s 的 ACTIVITY_RESUMED（容忍一轮丢帧）。 */
    private const val LOOKBACK_MS = 10_000L

    private const val OP_GET_USAGE_STATS = AppOpsManager.OPSTR_GET_USAGE_STATS

    @Volatile
    private var running = false

    @Volatile
    private var lastReported: String? = null

    private var worker: Thread? = null

    /** 使用情况访问权限（AppOps 双端口径：MODE_ALLOWED 即已授予）。 */
    fun hasUsageAccess(context: Context): Boolean = runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return@runCatching false
        // checkOpNoThrow（API 19 起可用，29 起被 unsafeCheckOpNoThrow 取代但语义
        // 相同）：minSdk 26 兼容的唯一选择；targetSdk 28 下无运行时豁免差异。
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(
            OP_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    /**
     * 最近一次前台应用包名（近 [LOOKBACK_MS] 窗口内最后一条
     * ACTIVITY_RESUMED）；无权限 / 无数据 / 解析失败 → null（绝不猜）。
     */
    fun latestForeground(context: Context): String? = runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return@runCatching null
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - LOOKBACK_MS, now)
        var foreground: String? = null
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            // ACTIVITY_RESUMED（= 1，API 29 命名；26–28 设备上即 MOVE_TO_FOREGROUND
            // 同值常量，编译期内联无运行时差异）
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                foreground = event.packageName
            }
        }
        foreground?.takeIf { it != context.packageName && it !in SYSTEM_UI_PACKAGES }
    }.getOrNull()

    /**
     * 启动轮询（幂等）：应用进程存活期内常驻一条轻量守护线程。未启用
     * 策略 / 未授权时空转（每轮只读一次开关 + 一次 AppOps 探测），授权且
     * 启用后开始感知。 [stop] 由进程终止自然回收，无显式调用方。
     */
    @Synchronized
    fun start(context: Context) {
        if (running) return
        running = true
        val appContext = context.applicationContext
        worker = Thread({
            while (running) {
                runCatching { pollOnce(appContext) }
                    .onFailure {
                        // 传感器自身故障不静默：落诊断中心（N-EXP-003 分账）
                        DiagnosticsLog.warn(
                            DiagnosticsLog.Kind.GENERAL,
                            subject = "usage-stats-sensor",
                            message = "轮询失败：${it.message ?: it.javaClass.simpleName}",
                        )
                    }
                try {
                    Thread.sleep(POLL_INTERVAL_MS)
                } catch (interrupted: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }, "abyss-fg-sensor").apply {
            isDaemon = true
            start()
        }
    }

    /** 停止轮询（测试 / 进程收尾用；start 可再次拉起）。 */
    @Synchronized
    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        lastReported = null
    }

    private fun pollOnce(context: Context) {
        if (!ServiceRegistry.ready) return
        val policy = ServiceRegistry.settings.iconAutoSwitchPolicy()
        if (!policy.enabled || policy.triggerPackages.isEmpty()) {
            lastReported = null
            return
        }
        if (!hasUsageAccess(context)) {
            // 未授权：优雅停摆（不猜前台、不回退无障碍）；授权后下一轮自动恢复
            lastReported = null
            return
        }
        val foreground = latestForeground(context) ?: return
        if (foreground == lastReported) return
        lastReported = foreground
        IconAutoSwitch.onForeground(foreground)
    }

    private val SYSTEM_UI_PACKAGES = setOf("com.android.systemui", "com.android.launcher3")
}
