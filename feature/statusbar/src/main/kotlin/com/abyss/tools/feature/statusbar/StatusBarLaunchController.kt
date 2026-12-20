package com.abyss.tools.feature.statusbar

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ShortcutManager
import android.net.TrafficStats
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.shell.ActionEvent
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.ActionSink
import com.abyss.tools.core.shell.EffectScope
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.VerifiedAction
import com.abyss.tools.core.statusbar.AttemptState
import com.abyss.tools.core.statusbar.FeatureId
import com.abyss.tools.core.statusbar.IconHidingMode
import com.abyss.tools.core.statusbar.IconBlacklistPlan
import com.abyss.tools.core.statusbar.LaunchGate
import com.abyss.tools.core.statusbar.LaunchLedger
import com.abyss.tools.core.statusbar.LaunchMethod
import com.abyss.tools.core.statusbar.LaunchPlan
import com.abyss.tools.core.statusbar.LaunchPolicy
import com.abyss.tools.core.statusbar.LaunchRegistry
import com.abyss.tools.core.statusbar.LaunchScope
import com.abyss.tools.core.statusbar.LaunchSummary
import com.abyss.tools.core.statusbar.MethodAttempt
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.MethodProbe
import com.abyss.tools.core.statusbar.ProbeKind
import com.abyss.tools.core.statusbar.PlanReason
import com.abyss.tools.core.statusbar.ProbeReasons
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.planLaunch
import kotlinx.coroutines.delay

/**
 * Android 侧真实探测（零猜测）：每种 [ProbeKind] 对应一条系统读数，失败给人话原因。
 * 探测结果同时供决策纯函数（`planLaunch`）与功能页「方式可用性」列表使用。
 * Shizuku 可用性不由这里读（磁贴入口没有 gateway）—— 调用方按事实回填。
 */
internal object SurfaceProbes {

    /** `gateway != null` = 有 shell 入口；`shizukuReady` = binder 在且本应用已授权。 */
    fun probe(context: Context, contract: StatusBarContract, shizukuReady: Boolean): Map<MethodId, MethodProbe> {
        val byKind: Map<ProbeKind, Boolean> = mapOf(
            ProbeKind.OVERLAY_GRANTED to Settings.canDrawOverlays(context),
            ProbeKind.NOTIFICATION_CHANNEL to StatusBarNotifications.notificationsEnabled(context),
            ProbeKind.WIDGET_INSTANCES to StatusBarWidgetProvider.hasInstances(context),
            ProbeKind.TILE_ADDED to StatusBarPrefs.tileAdded(context),
            ProbeKind.LISTENER_ENABLED to listenerEnabled(context),
            ProbeKind.LRC_FILE to (LyricsStore.load(context, contract) != null),
            ProbeKind.BROADCAST to (batterySticky(context) != null),
            ProbeKind.TRAFFIC_SUPPORTED to (TrafficStats.getTotalRxBytes() >= 0L),
            ProbeKind.SHORTCUT_SUPPORT to shortcutsSupported(context),
            ProbeKind.DEEPLINK_RESOLVER to deepLinkResolvable(context),
            ProbeKind.SHIZUKU_BINDER to shizukuReady,
            ProbeKind.DEVICE_OWNER to isDeviceOwner(context),
        )
        return LaunchRegistry.methods
            .filter { it.probe != ProbeKind.ALWAYS }
            .associate { method ->
                val ok = byKind[method.probe] == true
                method.id to MethodProbe(method.id, ok, if (ok) "" else ProbeReasons.text(method.probe))
            }
    }

    fun shizukuReady(status: ShizukuStatus?): Boolean = (status as? ShizukuStatus.Running)?.authorized == true

    fun listenerEnabled(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    private fun batterySticky(context: Context): Intent? = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    private fun shortcutsSupported(context: Context): Boolean =
        (context.getSystemService(Context.SHORTCUT_SERVICE) as? ShortcutManager)?.isRequestPinShortcutSupported == true

    private fun deepLinkResolvable(context: Context): Boolean {
        val intent = runCatching { Intent(Intent.ACTION_VIEW, Uri.parse("abyss://statusbar")) }.getOrNull() ?: return false
        return context.packageManager.resolveActivity(intent, 0) != null
    }

    private fun isDeviceOwner(context: Context): Boolean =
        (context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager)
            ?.isDeviceOwnerApp(context.packageName) == true
}

/**
 * 启动控制器：把纯 JVM 决策（[planLaunch]）落到 Android —— 每个显示面一条 [VerifiedAction]
 * （apply 下发 → verify 读回 → rollback 兜底，SHL-009），终态进台账。
 *
 * 纪律：
 *  - 读回断言一律来自系统真相（窗口已挂载 / 通知已发布 / 小组件已更新 / 系统设置读回），
 *    **绝不**用「命令没报错」当成功；
 *  - 全部显示面失败 → 已产生的半生效残留整体回滚（零残留）；
 *  - 应用内实时条不是系统动作（功能页局部状态），只做配置读回，不伪造「系统断言」。
 */
internal class StatusBarLaunchController(
    private val context: Context,
    private val gateway: ShellGateway?,
    private val runner: ActionRunner = ActionRunner(BridgeSink),
) {

    sealed interface Outcome {
        /** 已有启动在进行（并发闸门），不叠加。 */
        data object Busy : Outcome

        data class Done(
            val plan: LaunchPlan,
            val summary: LaunchSummary,
            /** 已点亮并持久化的显示面（含应用内条）。 */
            val surfaces: Set<MethodId>,
            /** 全部失败、已整体回滚。 */
            val rolledBackAll: Boolean,
        ) : Outcome
    }

    val ledger = LaunchLedger()

    private val gateLock = Any()

    @Volatile
    private var activeGate: LaunchGate? = null

    suspend fun launch(
        contract: StatusBarContract,
        caps: Set<Capability>,
        shizukuReady: Boolean = false,
    ): Outcome {
        val policy = LaunchPolicy.from(contract)
        val probes = SurfaceProbes.probe(context, contract, gateway != null && shizukuReady)
        val plan = reconcileHidingMode(
            planLaunch(contract.features.enabled(), caps, policy, probes),
            contract, caps, probes,
        )
        // 并发闸门：控制器实例级单活（同一页面 / 同一磁贴入口的第二次启动被拒，不叠加窗口）
        val gate = synchronized(gateLock) {
            val held = activeGate
            if (held != null) return Outcome.Busy
            LaunchGate(policy.cooldownMs, policy.maxRetries, System::currentTimeMillis).also { activeGate = it }
        }
        try {
            ledger.clear()
            // 先恢复上次未能回滚的实验性黑名单（关闭时可能没有 shell 连接）
            restoreStaleBlacklist()
            StatusBarPrefs.setEnabled(context, true)
            for (planned in plan.runnableFeatures) {
                if (policy.multiSurface) {
                    planned.display.forEach { applyOnce(it, planned.feature, gate, policy, contract) }
                } else {
                    for (method in planned.display) {
                        if (ledger.surfaceApplied(method)) {
                            ledger.record(MethodAttempt(planned.feature, method, AttemptState.APPLIED, "复用已点亮的显示面"))
                            break
                        }
                        if (applyOnce(method, planned.feature, gate, policy, contract)) break
                    }
                }
            }
            plan.features.filterNot { it.runnable }.forEach { planned ->
                planned.reasons.forEach { reason -> ledger.recordBlocked(planned.feature, reason.message) }
            }
            val summary = ledger.summary()
            if (summary.shouldRollbackAll) {
                val noted = summary.blocked.mapValues { (_, reasons) -> reasons + ROLLBACK_NOTE }
                rollbackAll(contract)
                return Outcome.Done(plan, summary.copy(blocked = noted), emptySet(), rolledBackAll = true)
            }
            val surfaces = summary.appliedSurfaces.toSet()
            StatusBarPrefs.setActiveSurfaces(context, surfaces)
            return Outcome.Done(plan, summary, surfaces, rolledBackAll = false)
        } finally {
            synchronized(gateLock) {
                gate.leave()
                activeGate = null
            }
        }
    }

    /**
     * 「图标隐藏」的模式即显式选择：选了「系统图标黑名单」= 用户点名实验性方式，只试它、
     * 不再兜底到覆盖层；没选它 = 黑名单方式绝不进尝试序列（否则会把遮罩模式写成系统设置）。
     */
    private fun reconcileHidingMode(
        plan: LaunchPlan,
        contract: StatusBarContract,
        caps: Set<Capability>,
        probes: Map<MethodId, MethodProbe>,
    ): LaunchPlan {
        if (!contract.features.iconHiding) return plan
        val blacklist = LaunchRegistry.method(MethodId.SHIZUKU_ICON_BLACKLIST)
        return plan.copy(
            features = plan.features.map { planned ->
                if (planned.feature != FeatureId.ICON_HIDING) return@map planned
                if (contract.iconHiding.mode != IconHidingMode.SHIZUKU_BLACKLIST) {
                    planned.copy(display = planned.display - MethodId.SHIZUKU_ICON_BLACKLIST)
                } else {
                    val missing = blacklist.required - caps
                    val probe = probes[MethodId.SHIZUKU_ICON_BLACKLIST]
                    val why = when {
                        missing.isNotEmpty() -> "缺少：" + missing.joinToString("、") { it.label }
                        probe?.ok != true -> probe?.reason?.ifBlank { null } ?: ProbeReasons.text(blacklist.probe)
                        else -> null
                    }
                    if (why == null) {
                        planned.copy(display = listOf(MethodId.SHIZUKU_ICON_BLACKLIST), reasons = emptyList())
                    } else {
                        planned.copy(
                            display = emptyList(),
                            reasons = planned.reasons + PlanReason(FeatureId.ICON_HIDING, MethodId.SHIZUKU_ICON_BLACKLIST, why),
                        )
                    }
                }
            },
        )
    }

    /** 一键关闭：总开关落盘、显示面清空、实验性黑名单恢复、引擎停止。 */
    suspend fun stop(contract: StatusBarContract) {
        StatusBarPrefs.setEnabled(context, false)
        StatusBarPrefs.setActiveSurfaces(context, emptySet())
        val shell = gateway
        if (shell != null) {
            val restored = runCatching { restoreBlacklist(shell) }
            restored.onFailure { BarDiagnostics.warn("实验性黑名单恢复失败：${it.javaClass.simpleName}") }
        }
        // 没有 shell：「改动前原值」记录留在磁盘，功能页拿到 shell 后自动恢复（见 restoreStaleBlacklist）
        stopEngine()
        StatusBarWidgetProvider.push(context, contract, null, enabled = false, force = true)
        StatusBarTileService.pushSubtitle(context)
        StatusBarNotifications.cancel(context)
        ledger.clear()
    }

    /**
     * 未恢复的黑名单（上次关闭时没有 shell）：功能页拿到 shell 后自动恢复。
     * 「改动前原值」记录在手 = 我们改过系统设置且尚未还原 —— 只在黑名单面未点亮时还原。
     */
    suspend fun restoreStaleBlacklist(): Boolean {
        val shell = gateway ?: return false
        if (StatusBarPrefs.blacklistPrevious(context) == null) return true
        if (MethodId.SHIZUKU_ICON_BLACKLIST in StatusBarPrefs.activeSurfaces(context)) return true
        val restored = runCatching { restoreBlacklist(shell) }
        restored.onFailure { BarDiagnostics.warn("实验性黑名单恢复失败：${it.javaClass.simpleName}") }
        return restored.isSuccess
    }

    // ── 逐方式应用 ────────────────────────────────────────────────────

    private suspend fun applyOnce(
        methodId: MethodId,
        feature: FeatureId,
        gate: LaunchGate,
        policy: LaunchPolicy,
        contract: StatusBarContract,
    ): Boolean {
        if (!gate.mayTry(methodId)) {
            ledger.record(MethodAttempt(feature, methodId, AttemptState.BLOCKED, "重试预算已用尽（本会话最多 ${policy.maxRetries + 1} 次）"))
            return false
        }
        val wait = gate.cooldownRemainingMs()
        if (wait > 0) delay(wait.coerceAtMost(MAX_COOLDOWN_WAIT_MS))
        if (!gate.beginAttempt(methodId)) {
            ledger.record(MethodAttempt(feature, methodId, AttemptState.BLOCKED, "冷却中，请稍候"))
            return false
        }
        return when (methodId) {
            MethodId.IN_APP_BAR -> applyInApp(feature, methodId)
            MethodId.SHIZUKU_ICON_BLACKLIST -> {
                val action = blacklistAction(contract)
                if (action == null) {
                    ledger.record(MethodAttempt(feature, methodId, AttemptState.BLOCKED, "未选择要隐藏的系统图标，或 Shizuku 不可用"))
                    false
                } else {
                    runAction(feature, methodId, gate, action)
                }
            }
            else -> runAction(feature, methodId, gate, surfaceAction(methodId, contract))
        }
    }

    /** 应用内实时条：功能页局部状态，做配置读回（不是系统动作，不伪造系统断言）。 */
    private fun applyInApp(feature: FeatureId, methodId: MethodId): Boolean {
        val surfaces = StatusBarPrefs.activeSurfaces(context)
        StatusBarPrefs.setActiveSurfaces(context, surfaces + methodId)
        val readBack = methodId in StatusBarPrefs.activeSurfaces(context)
        ledger.record(
            MethodAttempt(
                feature, methodId,
                if (readBack) AttemptState.APPLIED else AttemptState.BLOCKED,
                if (readBack) "应用内实时条在功能页内生效" else "应用内实时条配置写入失败",
            ),
        )
        return readBack
    }

    /** 显示面通用动作：登记显示面 → 引擎起（通知行 / 小组件也靠它推数据）→ 系统读回。 */
    private fun surfaceAction(methodId: MethodId, contract: StatusBarContract): VerifiedAction<Boolean> {
        val method = LaunchRegistry.method(methodId)
        return VerifiedAction(
            id = "statusbar.surface.${methodId.name.lowercase()}",
            scope = toEffectScope(method.scope),
            apply = {
                markSurface(methodId, add = true)
                ensureEngine()
            },
            verify = { if (surfaceReady(methodId, contract)) true else null },
            rollback = {
                markSurface(methodId, add = false)
                if (StatusBarPrefs.activeSurfaces(context).isEmpty()) stopEngine()
            },
            expect = { it },
        )
    }

    /** 引擎在跑则显示面登记已由 SharedPreferences 监听触发重算；不在跑就冷启动（onCreate 读盘恢复）。 */
    private suspend fun ensureEngine() {
        if (!StatusBarOverlayService.running) StatusBarOverlayService.start(context)
        delay(ENGINE_SETTLE_MS)
    }

    private fun surfaceReady(methodId: MethodId, contract: StatusBarContract): Boolean = when (methodId) {
        MethodId.OVERLAY_BAR -> StatusBarOverlayService.attached
        MethodId.NOTIFICATION_ROW -> StatusBarNotifications.rowVisible(context)
        MethodId.NOTIFICATION_SMALL_ICON -> StatusBarNotifications.smallIconIsAbyss(context)
        MethodId.LAUNCHER_WIDGET -> StatusBarWidgetProvider.push(context, contract, null, enabled = true, force = true)
        MethodId.QS_TILE -> tileRefreshRequested() && StatusBarPrefs.tileAdded(context)
        else -> false
    }

    private fun tileRefreshRequested(): Boolean = StatusBarTileService.requestRefresh(context, force = true)

    private fun markSurface(methodId: MethodId, add: Boolean) {
        val surfaces = StatusBarPrefs.activeSurfaces(context)
        val next = if (add) surfaces + methodId else surfaces - methodId
        if (next != surfaces) StatusBarPrefs.setActiveSurfaces(context, next)
    }

    // ── 实验性：Shizuku 系统图标黑名单（apply → 读回 → 回滚，一条 VerifiedAction）──

    private fun blacklistAction(contract: StatusBarContract): VerifiedAction<String>? {
        val shell = gateway ?: return null
        val keys = contract.iconHiding.systemIcons.map { it.key }.distinct().sorted()
        if (keys.isEmpty()) return null
        // 期望值 = 写入前已有项 ∪ 本次要隐藏的项（读回必须与之**完全相等**才算生效）
        var expected: Set<String> = emptySet()
        return VerifiedAction(
            id = ACTION_ID_BLACKLIST,
            scope = EffectScope(
                target = "系统 secure 设置 icon_blacklist",
                visibleTo = "系统状态栏（是否生效取决于 ROM）",
                invalidatedBy = setOf("ROM 回写设置", "恢复出厂设置"),
                needsGuard = false,
                // keep-text: 免责声明（实验性方式的诚实标注，随 EffectScope 上屏）
                honestLabel = "实验性：写系统 secure 设置；只读回设置值，实际是否隐藏取决于 ROM",
            ),
            apply = {
                val before = execGet(shell, READ_BLACKLIST)
                // 只在第一次改动时记录原值（重复下发不覆盖，保证回滚回到最初状态）
                if (StatusBarPrefs.blacklistPrevious(context) == null) {
                    StatusBarPrefs.setBlacklistPrevious(context, IconBlacklistPlan.restoreValue(before) ?: StatusBarPrefs.BLACKLIST_UNSET)
                }
                expected = IconBlacklistPlan.parse(before) + keys
                execChecked(shell, "settings put secure icon_blacklist " + expected.sorted().joinToString(","))
                markSurface(MethodId.SHIZUKU_ICON_BLACKLIST, add = true)
            },
            verify = { execGet(shell, READ_BLACKLIST) },
            rollback = {
                restoreBlacklist(shell)
                markSurface(MethodId.SHIZUKU_ICON_BLACKLIST, add = false)
            },
            expect = { raw -> IconBlacklistPlan.parse(raw) == expected },
        )
    }

    /** 恢复改动前的原值：没有原值记录则什么都不做（不猜）；哨兵 = 系统原本无此项 → delete。 */
    private suspend fun restoreBlacklist(shell: ShellGateway) {
        val previous = StatusBarPrefs.blacklistPrevious(context) ?: return
        val restore = IconBlacklistPlan.restoreValue(previous)
        if (restore == null || previous == StatusBarPrefs.BLACKLIST_UNSET) {
            execChecked(shell, "settings delete secure icon_blacklist")
        } else {
            execChecked(shell, "settings put secure icon_blacklist $restore")
        }
        StatusBarPrefs.setBlacklistPrevious(context, null)
    }

    private suspend fun execGet(shell: ShellGateway, command: String): String? =
        shell.exec(command).getOrNull()
            ?.takeIf { it.exitCode == 0 }
            ?.stdout?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }

    private suspend fun execChecked(shell: ShellGateway, command: String) {
        val result = shell.exec(command)
            .getOrElse { failure -> throw IllegalStateException("shell 不可用：${failure.javaClass.simpleName}") }
        if (result.exitCode != 0) throw IllegalStateException("exit=${result.exitCode} ${result.stderr.take(200)}")
    }

    private suspend fun runAction(feature: FeatureId, methodId: MethodId, gate: LaunchGate, action: VerifiedAction<*>): Boolean {
        val state = runner.run(action)
        return when (state) {
            is EffectState.Applied -> {
                ledger.record(MethodAttempt(feature, methodId, AttemptState.APPLIED, ""))
                true
            }
            is EffectState.Reverted -> {
                gate.noteFailure(methodId)
                // keep-text: 结果反馈（读回失败原因 + 下手指引两段拼接上屏）
                ledger.record(MethodAttempt(feature, methodId, AttemptState.REVERTED, "${state.reason}；${hintFor(methodId)}"))
                false
            }
            is EffectState.Blocked -> {
                gate.noteFailure(methodId)
                ledger.record(MethodAttempt(feature, methodId, AttemptState.BLOCKED, state.error.humanMessage))
                false
            }
            is EffectState.ProfileOnly -> {
                gate.noteFailure(methodId)
                ledger.record(MethodAttempt(feature, methodId, AttemptState.BLOCKED, state.note))
                false
            }
        }
    }

    /** 读回失败后的下手指引（按方式给人话，不含英文栈）。 */
    private fun hintFor(methodId: MethodId): String = when (methodId) {
        MethodId.OVERLAY_BAR -> "请确认悬浮窗授权，或该 ROM 状态栏底色把覆盖层盖住了"
        MethodId.NOTIFICATION_ROW, MethodId.NOTIFICATION_SMALL_ICON -> "请检查「状态栏调整」通知渠道是否开启、应用通知是否被屏蔽"
        MethodId.LAUNCHER_WIDGET -> "请先在桌面添加「深渊状态条」小组件"
        MethodId.QS_TILE -> "请先把「状态栏」磁贴拖入快捷设置"
        MethodId.SHIZUKU_ICON_BLACKLIST -> "该 ROM 可能不支持 icon_blacklist，原值已恢复"
        else -> "请检查对应授权后重试，或换一种启动方式"
    }

    private fun toEffectScope(scope: LaunchScope): EffectScope = EffectScope(
        target = "${scope.target}（${scope.honestLabel}）",
        visibleTo = scope.visibleTo.joinToString("、"),
        invalidatedBy = scope.invalidatedBy,
        needsGuard = scope.needsGuard,
        honestLabel = scope.honestLabel,
    )

    private suspend fun rollbackAll(contract: StatusBarContract) {
        StatusBarPrefs.setEnabled(context, false)
        val surfaces = StatusBarPrefs.activeSurfaces(context)
        StatusBarPrefs.setActiveSurfaces(context, emptySet())
        val shell = gateway
        if (MethodId.SHIZUKU_ICON_BLACKLIST in surfaces && shell != null) {
            val restored = runCatching { restoreBlacklist(shell) }
            restored.onFailure { BarDiagnostics.warn("实验性黑名单回滚失败：${it.javaClass.simpleName}") }
        }
        stopEngine()
        StatusBarWidgetProvider.push(context, contract, null, enabled = false, force = true)
    }

    private fun stopEngine() {
        if (StatusBarOverlayService.running) StatusBarOverlayService.stop(context)
    }

    companion object {

        private const val ENGINE_SETTLE_MS = 150L
        private const val ROLLBACK_NOTE = "全部显示面均未生效，已整体回滚"
        private const val READ_BLACKLIST = "settings get secure icon_blacklist"
        private const val ACTION_ID_BLACKLIST = "statusbar.shizuku.icon-blacklist"
        private const val MAX_COOLDOWN_WAIT_MS = 2_000L

        /**
         * 关闭路径（通知「关闭」/ 磁贴再点）：没有 shell —— 总开关落盘、显示面清空、
         * 引擎停止；实验性黑名单若有改动保留原值记录，功能页拿到 shell 后自动恢复。
         */
        fun stopEverything(context: Context) {
            StatusBarPrefs.setEnabled(context, false)
            StatusBarPrefs.setActiveSurfaces(context, emptySet())
            StatusBarOverlayService.stop(context)
            StatusBarWidgetProvider.push(context, null, null, enabled = false, force = true)
            StatusBarTileService.pushSubtitle(context)
            StatusBarNotifications.cancel(context)
        }

        /** 诊断桥：ActionRunner 的阶段事件 → DiagnosticsLog（不改变裁决）。 */
        private object BridgeSink : ActionSink {
            override fun record(event: ActionEvent) {
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.GENERAL, "status-bar",
                    "action=${event.actionId} phase=${event.phase} ok=${event.ok} ${event.detail}",
                )
            }
        }
    }
}
