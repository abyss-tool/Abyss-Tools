package com.abyss.tools.feature.blueprint

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import com.abyss.tools.core.shell.ShizukuShellGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * N-BP-002 事件触发接收器（Android 侧薄壳）。
 *
 * 把系统广播化为 [TriggerEvent]，交给纯 JVM 判定内核（[TriggerArbiter] /
 * [TriggerMatcher] / [TriggerCooldownGate]），命中即经 [BlueprintEngine] 执行。
 * 生命周期与 [ScheduleAlarmReceiver] 同构：goAsync + 独立协程，try/finally
 * 恒收尾，不持有 Compose 状态、不泄漏。
 *
 * 开机事件不在此处处理（FR-005：复用 [BootReceiver]，不新增重复接收器）。
 *
 * 诚实边界：goAsync 窗口约 10 秒（与定时执行同款约束）；冷却窗口为进程内
 * 记忆（进程重启即重置 —— 「一次且不重复」保证的是同一窗口内不重复触发）。
 */
class TriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = eventFor(context, intent) ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runTriggeredBlueprints(BlueprintStore.create(context), event)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {

        /** 事件冷却窗口（60 秒）：防广播风暴重复执行同一蓝图（FR-003）。 */
        const val COOLDOWN_MILLIS = 60_000L

        /** 广播 → 事件（未支持的 action → null）。 */
        fun eventFor(context: Context, intent: Intent): TriggerEvent? = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED ->
                TriggerEvent(TriggerType.POWER_CONNECTED, batteryPercent(context))

            Intent.ACTION_POWER_DISCONNECTED ->
                TriggerEvent(TriggerType.POWER_DISCONNECTED, batteryPercent(context))

            Intent.ACTION_BATTERY_LOW ->
                TriggerEvent(TriggerType.BATTERY_LOW, batteryPercent(context))

            Intent.ACTION_BATTERY_OKAY ->
                TriggerEvent(TriggerType.BATTERY_OKAY, batteryPercent(context))

            Intent.ACTION_PACKAGE_ADDED ->
                TriggerEvent(TriggerType.PACKAGE_ADDED, packageName = intent.packageNameOfData())

            Intent.ACTION_PACKAGE_REMOVED ->
                TriggerEvent(TriggerType.PACKAGE_REMOVED, packageName = intent.packageNameOfData())

            else -> null
        }

        /** 安装 / 卸载广播自带 `package:<包名>` 数据 URI，取 schemeSpecificPart。 */
        private fun Intent.packageNameOfData(): String? =
            data?.schemeSpecificPart?.takeIf { it.isNotBlank() }

        /** 当前电量（0..100）；取不到 → null（有阈值的触发器因此不命中，绝不猜测）。 */
        private fun batteryPercent(context: Context): Int? {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val level = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: return null
            return level.takeIf { it in 1..100 }
        }
    }
}

/** 进程内冷却闸（跨多次接收器回调共用；进程重启即重置）。 */
private val triggerCooldownGate = TriggerCooldownGate(TriggerReceiver.COOLDOWN_MILLIS)

/**
 * 执行本次事件命中的事件蓝图（两个接收器共用：TriggerReceiver + BootReceiver 的开机事件）。
 *
 * 跳过被冷却闸拦下 / 类型不命中的蓝图；逐条经 [BlueprintEngine] 执行并落盘执行历史
 * （与定时执行同款 fail-closed：通道失败记人话原因，绝不静默跳过或假装成功）。
 */
internal suspend fun runTriggeredBlueprints(store: BlueprintStore, event: TriggerEvent) {
    val armed = TriggerArbiter.armed(store.loadAll().blueprints)
    val now = System.currentTimeMillis()
    for (manifest in TriggerArbiter.triggered(armed, event)) {
        if (!triggerCooldownGate.shouldFire(manifest.id, event.type, now)) continue
        val run = try {
            BlueprintEngine.execute(
                manifest,
                ShizukuShellGateway(),
                // N-BP-001：子蓝图解析器与前台执行同源（loadById）
                resolver = { id -> store.loadById(id) },
            )
        } catch (e: Exception) {
            channelFailureRun(manifest, e.message ?: e.javaClass.simpleName)
        }
        store.appendRun(run)
    }
}

/** 通道直接建立失败（连步骤都没跑起来）时的整链失败记录。 */
private fun channelFailureRun(manifest: BlueprintManifest, reason: String): BlueprintRun =
    BlueprintRun(
        blueprintId = manifest.id,
        startedAt = System.currentTimeMillis(),
        totalMs = 0,
        success = false,
        results = manifest.steps.mapIndexed { index, step ->
            StepResult(
                index = index,
                type = step.type,
                ok = false,
                message = "命令通道建立失败：$reason",
            )
        },
    )
