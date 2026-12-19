package com.abyss.tools.feature.anur

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.abyss.tools.core.anur.AnurModuleRecord
import com.abyss.tools.core.anur.AnurTrigger
import com.abyss.tools.core.anur.AnurTriggerParser
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** 开机接收器（清单声明，不导出）：只负责把一次性工作排上，不在这里跑模块。 */
class AnurBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        AnurTriggerScheduler.onBoot(context)
    }
}

/**
 * 开机触发的一次性工作：BOOT_COMPLETED 后 10 秒才跑 —— 开机那几十秒系统在抢
 * CPU，Shizuku 也未必起来了，缓一缓再判断权限源。仓库没装配（进程里没有
 * anurRegistry）直接失败，不重试。
 */
class AnurBootWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = AnurRuntimeHub.repository ?: return Result.failure()
        val failed = runCatching { repository.runBoot() }
            .onFailure {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL,
                    subject = "anur",
                    message = "开机触发执行失败：${it.message ?: it::class.simpleName}",
                )
            }
            .isFailure
        runCatching { repository.applyDueReverts() }
        // 中途被杀（进程被回收等）最多再试 3 次；连续失败就放弃，等下次开机。
        return if (failed && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}

object AnurTriggerScheduler {

    const val BOOT_WORK_NAME = "abyss-anur-boot"

    /** 开机后延迟执行：给系统与权限源留出起来的时间。 */
    const val BOOT_DELAY_SECONDS: Long = 10L

    fun onBoot(context: Context) {
        val repository = AnurRuntimeHub.repository ?: return
        // 没有 boot 模块就不排队，省一次无谓的 Worker。
        if (!repository.hasBootModules()) return
        val request = OneTimeWorkRequestBuilder<AnurBootWorker>()
            .setInitialDelay(BOOT_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(BOOT_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }
}

/**
 * 广播触发注册表：按启用中的模块声明的 `broadcast:ACTION[:category]` 动态注册
 * 接收器，一条 (action, category) 一个。装机记录每变一次对一次账（多退少补）。
 *
 * 接收器一律以 RECEIVER_NOT_EXPORTED 注册：系统广播照常送达，第三方应用伪造的
 * 同名广播送不进来 —— 否则任何应用都能替用户「点」模块。
 */
class AnurBroadcastRegistry(
    private val context: Context,
    private val repository: AnurModuleRepository,
    private val scope: CoroutineScope,
) {
    private val receivers = HashMap<Pair<String, String?>, BroadcastReceiver>()

    /** 对账：不再有人订阅的注销，新出现的注册。幂等，可在任意线程调用。 */
    @Synchronized
    fun sync(records: List<AnurModuleRecord>) {
        val wanted: Set<Pair<String, String?>> = records
            .asSequence()
            .filter { it.status.enabled }
            .flatMap { it.triggers.asSequence() }
            .mapNotNull { AnurTriggerParser.parse(it) as? AnurTrigger.Broadcast }
            .map { it.action to it.category }
            .toSet()
        receivers.keys.filter { it !in wanted }.toList().forEach { key ->
            receivers.remove(key)?.let { runCatching { context.unregisterReceiver(it) } }
        }
        wanted.forEach { key ->
            if (receivers.containsKey(key)) return@forEach
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val pending = goAsync()
                    scope.launch {
                        try {
                            repository.runBroadcast(intent.action.orEmpty(), intent.categories.orEmpty())
                        } finally {
                            runCatching { pending.finish() }
                        }
                    }
                }
            }
            val filter = IntentFilter(key.first).apply { key.second?.let { addCategory(it) } }
            val registered = runCatching {
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            }.isSuccess
            if (registered) {
                receivers[key] = receiver
            } else {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL,
                    subject = "anur",
                    message = "广播触发器注册失败：${key.first}",
                )
            }
        }
    }

    @Synchronized
    fun unregisterAll() {
        receivers.values.forEach { runCatching { context.unregisterReceiver(it) } }
        receivers.clear()
    }
}
