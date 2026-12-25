package com.abyss.tools.feature.syspower

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 自动套用编排（N-SCN-002 §6.4 / FR-010 / FR-014 / FR-016）。
 *
 * 编排内核 [ScenarioAutoApplyPlanner] 是**纯 JVM**（冷却裁决 / 还原先于套用 /
 * 失效事件 / 周期核验），Android 薄壳只负责取前台快照与提交 WorkManager 任务。
 *
 * 红线：不新增前台服务、不新增开机自启接收器、不新增无障碍能力；周期核验
 * 走 WorkManager（≥15min，Android 16 配额友好），冷启动零后台作业。
 *
 * 覆盖与还原模型：前台从 P 切到 Q 时**先还原 P 的会话覆写再套用 Q**；还原
 * 永不受冷却门控（冷却只压制「套用」），避免上一应用的全局键污染当前应用。
 */

/** 会话状态（持久化：进程被杀后仍能还原残留的会话覆写）。 */
@Serializable
data class ScenarioSessionState(
    val activeProfileId: String? = null,
    /** 当前持有会话覆写的应用（null = 无）。 */
    val overriddenPkg: String? = null,
    /** 会话覆写字段 → 下发前旧态 token（键 = [ScenarioFieldV2] 名称）。 */
    val priorTokens: Map<String, String> = emptyMap(),
    val lastSwitchAtMs: Long = 0L,
) {
    val hasOverride: Boolean get() = overriddenPkg != null && priorTokens.isNotEmpty()

    fun cleared(): ScenarioSessionState = copy(overriddenPkg = null, priorTokens = emptyMap())
}

/** 会话失效事件（一律回全局档）。 */
enum class ScenarioInvalidation(val reason: String) {
    REBOOT("重启后系统键已复位，回全局档"),
    REAUTHORIZE("Shizuku 重新授权，回全局档"),
    GUARD_LOST("失去前台感知，回全局档"),
    USAGE_ACCESS_LOST("使用情况访问权限缺失，前台未知，回全局档"),
    THERMAL("温度达到阈值，回全局档"),
    USER("手动还原到全局档"),
}

sealed interface ScenarioAutoDecision {
    /** 不动作（人话原因供状态条展示）。 */
    data class Noop(val reason: String) : ScenarioAutoDecision

    /** 先还原 [restoreTokens]，再套用 [entry] 的会话覆写集。 */
    data class Switch(
        val restoreTokens: Map<String, String>,
        val entry: ScenarioPerAppV2,
        val cooldownSec: Int,
    ) : ScenarioAutoDecision

    /** 回全局档：还原 [restoreTokens]（为空 = 无需写命令）。 */
    data class RestoreGlobal(
        val reason: String,
        val restoreTokens: Map<String, String>,
    ) : ScenarioAutoDecision
}

object ScenarioAutoApplyPlanner {

    /** 页面打开期间的前台快照拉取间隔（无常驻线程：页面不在前台即停止）。 */
    const val POLL_INTERVAL_MS = 3_000L

    /** 周期核验间隔（≥ 官方最小周期 15 分钟）。 */
    const val RECONCILE_INTERVAL_MINUTES = 15L

    const val THERMAL_MIN_C = 35
    const val THERMAL_MAX_C = 55
    const val THERMAL_DEFAULT_C = 45

    /** 前台快照裁决：null = 前台未知，不动作、不猜（AC-010）。 */
    fun onForeground(
        state: ScenarioSessionState,
        profile: ScenarioProfileV2?,
        foregroundPkg: String?,
        nowMs: Long,
    ): ScenarioAutoDecision {
        if (state.activeProfileId == null || profile == null) return ScenarioAutoDecision.Noop("未选择生效档位")
        if (foregroundPkg == null) return ScenarioAutoDecision.Noop("前台未知，自动套用未动作")
        if (foregroundPkg == state.overriddenPkg) return ScenarioAutoDecision.Noop("当前应用覆写已生效")
        val entry = profile.perApp.firstOrNull {
            it.pkg == foregroundPkg && !it.inherit && ScenarioValidationV2.hasSessionOverride(it)
        }
        if (entry == null) {
            return if (state.hasOverride) {
                ScenarioAutoDecision.RestoreGlobal("前台已切到其他应用，还原上一应用的会话覆写", state.priorTokens)
            } else {
                ScenarioAutoDecision.Noop("当前应用未配置会话覆写")
            }
        }
        val cooldown = cooldownOf(entry)
        val inCooldown = state.lastSwitchAtMs > 0L && nowMs - state.lastSwitchAtMs < cooldown * 1000L
        if (inCooldown) {
            return if (state.hasOverride) {
                ScenarioAutoDecision.RestoreGlobal("切换冷却期内不套用新覆写，先回全局档", state.priorTokens)
            } else {
                ScenarioAutoDecision.Noop("切换冷却中，稍后再套用")
            }
        }
        return ScenarioAutoDecision.Switch(restoreTokens = state.priorTokens, entry = entry, cooldownSec = cooldown)
    }

    /** 条目触发器声明的冷却秒数（缺省 60，封顶 3600）。 */
    fun cooldownOf(entry: ScenarioPerAppV2): Int =
        entry.triggers.firstOrNull { it.type == "FOREGROUND_PACKAGE" }?.cooldownSec
            ?: ScenarioContractV2.COOLDOWN_DEFAULT_SEC

    fun onInvalidate(state: ScenarioSessionState, event: ScenarioInvalidation): ScenarioAutoDecision =
        if (state.hasOverride) {
            ScenarioAutoDecision.RestoreGlobal(event.reason, state.priorTokens)
        } else {
            ScenarioAutoDecision.Noop("无会话覆写，无需还原")
        }

    /** 温度阈值守护：只触发还原动作，不做任何温控写入（FR-023）。 */
    fun onThermal(state: ScenarioSessionState, tempC: Double?, thresholdC: Int, enabled: Boolean): ScenarioAutoDecision {
        if (!enabled) return ScenarioAutoDecision.Noop("温度守护未开启")
        if (tempC == null) return ScenarioAutoDecision.Noop("温度不可读，温度守护未动作")
        if (tempC < thresholdC) return ScenarioAutoDecision.Noop("温度未达阈值")
        return if (state.hasOverride) {
            ScenarioAutoDecision.RestoreGlobal("温度达到阈值 $thresholdC℃，回全局档", state.priorTokens)
        } else {
            ScenarioAutoDecision.Noop("温度达到阈值，当前无会话覆写")
        }
    }

    /** 周期核验：读回一致 → 不动作（不重复写）；不一致 → 回全局档兜底。 */
    fun onReadBack(state: ScenarioSessionState, allMatch: Boolean): ScenarioAutoDecision = when {
        !state.hasOverride -> ScenarioAutoDecision.Noop("无会话覆写")
        allMatch -> ScenarioAutoDecision.Noop("会话覆写读回一致")
        else -> ScenarioAutoDecision.RestoreGlobal("周期核验读回不一致，回全局档", state.priorTokens)
    }

    /** 套用完成后的新会话状态（只登记实际下发过的会话字段旧态）。 */
    fun afterSwitch(
        state: ScenarioSessionState,
        foregroundPkg: String,
        report: ScenarioEngineV2.Report,
        nowMs: Long,
    ): ScenarioSessionState {
        val sessionFields = report.outcomes.filter {
            it.field.scope == ScenarioScope.GLOBAL_OVERRIDABLE && it.state is EffectState.Applied<*>
        }.map { it.field }.toSet()
        val tokens = report.priorTokens().filterKeys { it in sessionFields }.mapKeys { it.key.name }
        return state.copy(
            overriddenPkg = if (sessionFields.isNotEmpty()) foregroundPkg else null,
            priorTokens = tokens,
            lastSwitchAtMs = nowMs,
        )
    }

    fun tokensToFields(tokens: Map<String, String>): Map<ScenarioFieldV2, String> =
        tokens.mapNotNull { (name, token) ->
            ScenarioFieldV2.entries.firstOrNull { it.name == name }?.let { it to token }
        }.toMap()
}

// ── Android 薄壳 ────────────────────────────────────────────────────────

/** 前台快照源（app 壳注入 UsageStatsForegroundSensor.latestForeground；null = 未知）。 */
fun interface ScenarioForegroundSource {
    fun latestForeground(): String?
}

object ScenarioPackageLookup {

    /** `PackageManager.getApplicationInfo(pkg, 0).uid`；取不到 → null（调用方判 Blocked）。 */
    fun uidOf(context: Context, pkg: String): Int? =
        runCatching { context.packageManager.getApplicationInfo(pkg, 0).uid }.getOrNull()
}

/** v2 灰度与自动套用偏好（SharedPreferences 极薄壳）。 */
object ScenarioV2Prefs {
    private const val FILE = "scenario_v2"
    private const val KEY_V2_ENABLED = "v2_enabled"
    private const val KEY_AUTO_APPLY = "auto_apply"
    private const val KEY_ACTIVE_PROFILE = "active_profile"
    private const val KEY_SESSION = "session"
    private const val KEY_THERMAL_ENABLED = "thermal_guard_enabled"
    private const val KEY_THERMAL_THRESHOLD = "thermal_threshold_c"

    private val sessionJson = Json { ignoreUnknownKeys = true }

    /** 灰度开关 `scenario_v2_enabled`：默认关，关即回退 v1 全链路（可回滚）。 */
    fun v2Enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_V2_ENABLED, false)

    fun setV2Enabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_V2_ENABLED, enabled).apply()
    }

    /** 自动套用默认关闭。 */
    fun autoApplyEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_APPLY, false)

    fun setAutoApplyEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_APPLY, enabled).apply()
    }

    fun activeProfileId(context: Context): String? = prefs(context).getString(KEY_ACTIVE_PROFILE, null)

    fun setActiveProfileId(context: Context, profileId: String) {
        prefs(context).edit().putString(KEY_ACTIVE_PROFILE, profileId).apply()
    }

    fun thermalGuardEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_THERMAL_ENABLED, false)

    fun setThermalGuardEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_THERMAL_ENABLED, enabled).apply()
    }

    fun thermalThresholdC(context: Context): Int =
        prefs(context).getInt(KEY_THERMAL_THRESHOLD, ScenarioAutoApplyPlanner.THERMAL_DEFAULT_C)

    fun setThermalThresholdC(context: Context, value: Int) {
        val clamped = value.coerceIn(ScenarioAutoApplyPlanner.THERMAL_MIN_C, ScenarioAutoApplyPlanner.THERMAL_MAX_C)
        prefs(context).edit().putInt(KEY_THERMAL_THRESHOLD, clamped).apply()
    }

    /** 会话状态读回；坏 JSON → 空状态（不猜）。 */
    fun loadSession(context: Context): ScenarioSessionState {
        val raw = prefs(context).getString(KEY_SESSION, null) ?: return ScenarioSessionState()
        return runCatching {
            sessionJson.decodeFromString(ScenarioSessionState.serializer(), raw)
        }.getOrDefault(ScenarioSessionState())
    }

    fun saveSession(context: Context, state: ScenarioSessionState) {
        val raw = sessionJson.encodeToString(ScenarioSessionState.serializer(), state)
        prefs(context).edit().putString(KEY_SESSION, raw).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/** 周期核验的网关挂点（app 壳 ServiceRegistry.init 装配；null = 未装配，Worker 诚实失败）。 */
object ScenarioAutoApplyHub {
    @Volatile
    var gatewayProvider: (() -> ShellGateway?)? = null

    fun resetForTest() {
        gatewayProvider = null
    }
}

/**
 * 周期核验 Worker（≥15min）：只读回会话覆写字段是否仍是登记时的目标，
 * 一致即结束（零写命令）；不一致（ROM 回写 / 重启复位）才回全局档兜底。
 * 自动套用关闭或无会话覆写时直接成功退出 —— 冷启动与日常零后台动作。
 */
class ScenarioReconcileWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val gateway = ScenarioAutoApplyHub.gatewayProvider?.invoke() ?: return Result.failure()
        if (!ScenarioV2Prefs.autoApplyEnabled(applicationContext)) return Result.success()
        val state = ScenarioV2Prefs.loadSession(applicationContext)
        if (!state.hasOverride) return Result.success()
        val store = ScenarioStoreV2.create(applicationContext)
        val profile = store.find(state.activeProfileId, ScenarioTemplatesV2.BUILT_INS) ?: return Result.success()
        val fields = ScenarioAutoApplyPlanner.tokensToFields(state.priorTokens)
        val entry = profile.perApp.firstOrNull { it.pkg == state.overriddenPkg }
        val matches = if (entry == null) {
            emptyMap()
        } else {
            val targets = ScenarioResolver.merge(profile, entry).fields
                .filter { it.field in fields }
                .associate { it.field to it.targetToken }
            ScenarioEngineV2.verifySession(entry, targets, gateway) { pkg ->
                ScenarioPackageLookup.uidOf(applicationContext, pkg)
            }
        }
        val allMatch = matches.isNotEmpty() && matches.values.all { it }
        val decision = ScenarioAutoApplyPlanner.onReadBack(state, allMatch)
        if (decision is ScenarioAutoDecision.RestoreGlobal) {
            val report = ScenarioEngineV2.restore(profile, fields, gateway, ActionRunner())
            if (report.outcomes.all { it.state is EffectState.Applied<*> }) {
                ScenarioV2Prefs.saveSession(applicationContext, state.cleared())
            }
        }
        return Result.success()
    }
}

/** 周期核验调度（自动套用开启才入队，关闭即取消；KEEP 幂等）。 */
object ScenarioReconcileScheduler {

    const val UNIQUE_WORK_NAME = "abyss-scenario-reconcile"
    const val INTERVAL_MINUTES = ScenarioAutoApplyPlanner.RECONCILE_INTERVAL_MINUTES

    fun enable(context: Context) {
        val request = PeriodicWorkRequestBuilder<ScenarioReconcileWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}
