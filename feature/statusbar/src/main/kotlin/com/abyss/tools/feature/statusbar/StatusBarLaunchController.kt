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
import com.abyss.tools.core.statusbar.OverlapAction
import com.abyss.tools.core.statusbar.OverlapReason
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
        // N-SBAR-002 ⓪：覆盖层闸门（单活所有权 / 几何可用），与 planLaunch 同一读回
        val gate = StatusBarOverlapGuard.gateProbe(context, contract)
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
            ProbeKind.OVERLAY_OWNER_FREE to gate.ownerFree,
            ProbeKind.OVERLAY_GEOMETRY to gate.geometryReady,
        )
        return LaunchRegistry.methods
            .filter { it.probe != ProbeKind.ALWAYS }
            .associate { method ->
                val ok = byKind[method.probe] == true
                // 覆盖层还须过闸门：所有权被占优先报，其次几何不可用（逐条人话，不静默）
                val gateBlocked = method.id == MethodId.OVERLAY_BAR && (!gate.ownerFree || !gate.geometryReady)
                val reason = when {
                    gateBlocked && !gate.ownerFree -> ProbeReasons.text(ProbeKind.OVERLAY_OWNER_FREE)
                    gateBlocked -> ProbeReasons.text(ProbeKind.OVERLAY_GEOMETRY)
                    ok -> ""
                    else -> ProbeReasons.text(method.probe)
                }
                method.id to MethodProbe(method.id, ok && !gateBlocked, reason)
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
 *  - 应用内实时条不是系统动作（功能页局部状态），只做配置读回，不伪造「系统断言」；
 *  - 覆盖层（N-SBAR-002）：规划期先过「单活所有权 / 几何可用性」闸门（planLaunch ⓪，
 *    被信号伪装占用或几何不可用即自动兜底）；挂窗读回是几何断言（挂上 ≠ 不重叠），
 *    每条裁剪 / 降级 / 摘窗的人话进台账 `overlap` 列。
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
            planLaunch(contract.features.enabled(), caps, policy, probes, StatusBarOverlapGuard.gateProbe(context, contract)),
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
            // N-SBAR-002：规划期被覆盖层闸门跳过的原因 + 本次挂窗 / 摘窗的重叠裁决人话，逐条进台账
            plan.allReasons.filter { it.method == MethodId.OVERLAY_BAR }
                .forEach { reason -> ledger.recordOverlap(listOf(OverlapReason(reason.message, "plan ${reason.feature.name}"))) }
            if (ledger.snapshot().any { it.method == MethodId.OVERLAY_BAR }) {
                ledger.recordOverlap(StatusBarOverlapGuard.readReasons(context))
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
        StatusBarOverlapGuard.invalidate()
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
            MethodId.OVERLAY_BAR -> runAction(feature, methodId, gate, overlayAction(contract))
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

    /**
     * 覆盖层（N-SBAR-002 §8）：`apply` 登记显示面并起引擎（引擎挂窗前过所有权 CAS +
     * 几何探测 + 重叠裁决，`DROP_OVERLAY` 即不挂窗）；`verify` 是几何读回断言
     * （挂载 / 所有权 / 指纹 / 落位不压禁区 / 遮罩 / 黑名单，任一不满足即读不到）；
     * `rollback` 摘窗并清 owner。
     */
    private fun overlayAction(contract: StatusBarContract): VerifiedAction<StatusBarOverlapGuard.OverlapReadback> {
        val method = LaunchRegistry.method(MethodId.OVERLAY_BAR)
        return VerifiedAction(
            id = ACTION_ID_OVERLAY,
            scope = toEffectScope(method.scope),
            apply = {
                StatusBarOverlapGuard.resetVerifyFailure()
                markSurface(MethodId.OVERLAY_BAR, add = true)
                ensureEngine()
            },
            verify = { StatusBarOverlapGuard.verifyOverlap(context, contract) },
            rollback = {
                StatusBarOverlapGuard.endAttach(context, OverlapReason("覆盖层读回不一致，已摘窗回滚", "rollback by $ACTION_ID_OVERLAY"))
                markSurface(MethodId.OVERLAY_BAR, add = false)
                if (StatusBarPrefs.activeSurfaces(context).isEmpty()) stopEngine()
            },
            expect = { readback -> readback.fingerprint.isNotEmpty() && readback.action != OverlapAction.DROP_OVERLAY },
        )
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
                // F-1（P11-C）：原值含异常字符 → 拒绝写入（fail-closed——绝不把
                // 不可信原值二次插值进 `settings put` 命令串；写入路径与回滚
                // 路径同源收口）。拒绝时不动 previous 记录（未发生修改）。
                val target = IconBlacklistPlan.safeMergeTarget(before, keys)
                    ?: throw IllegalStateException("icon_blacklist 原值含异常字符，已拒绝修改（避免命令注入）")
                // 只在第一次改动时记录原值（重复下发不覆盖，保证回滚回到最初状态）
                if (StatusBarPrefs.blacklistPrevious(context) == null) {
                    StatusBarPrefs.setBlacklistPrevious(context, IconBlacklistPlan.restoreValue(before) ?: StatusBarPrefs.BLACKLIST_UNSET)
                }
                expected = IconBlacklistPlan.parse(before) + keys
                execChecked(shell, "settings put secure icon_blacklist $target")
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

    /**
     * 恢复改动前的原值：没有原值记录则什么都不做（不猜）；哨兵 = 系统原本
     * 无此项 → delete。F-1（P11-C）：原值含异常字符时**不猜原值、不原样
     * 插值**——改走 delete + 人话提示（二阶注入面收口）。
     */
    private suspend fun restoreBlacklist(shell: ShellGateway) {
        val previous = StatusBarPrefs.blacklistPrevious(context) ?: return
        val decision =
            if (previous == StatusBarPrefs.BLACKLIST_UNSET) {
                IconBlacklistPlan.RestoreDecision.DeleteUnset
            } else {
                IconBlacklistPlan.restoreDecision(previous)
            }
        when (decision) {
            is IconBlacklistPlan.RestoreDecision.WriteBack ->
                execChecked(shell, "settings put secure icon_blacklist ${decision.value}")
            IconBlacklistPlan.RestoreDecision.DeleteUnset ->
                execChecked(shell, "settings delete secure icon_blacklist")
            IconBlacklistPlan.RestoreDecision.DeleteUnsafe -> {
                // 原值不可安全插值：删除恢复 + 人话（不猜原值——绝不把污染值写回）
                execChecked(shell, "settings delete secure icon_blacklist")
                // keep-text: 错误提示（F-1 安全修复必需的敌意原值处置说明，登记表 §1 验收要求）
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL,
                    "status-bar",
                    "icon_blacklist 原值含异常字符，已改用删除恢复（不猜原值——请检查是否有其他工具污染了该设置项）",
                )
            }
        }
        StatusBarPrefs.setBlacklistPrevious(context, null)
    }

    /** 执行并取标准输出；通道不可用时抛出带原因的异常（不吞成「读不到」）。 */
    private suspend fun execGet(shell: ShellGateway, command: String): String? =
        shell.exec(command).getOrElse { failure -> throw channelFailure(failure) }
            .takeIf { it.exitCode == 0 }
            ?.stdout?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }

    private fun channelFailure(failure: Throwable): IllegalStateException =
        IllegalStateException(failure.message ?: failure.javaClass.simpleName)

    private suspend fun execChecked(shell: ShellGateway, command: String) {
        val result = shell.exec(command)
            .getOrElse { failure -> throw channelFailure(failure) }
        if (result.exitCode != 0) throw IllegalStateException("exit=${result.exitCode} ${result.stderr.take(200)}")
    }

    private suspend fun runAction(feature: FeatureId, methodId: MethodId, gate: LaunchGate, action: VerifiedAction<*>): Boolean {
        val state = runner.run(action)
        return when (state) {
            is EffectState.Applied -> {
                // 覆盖层挂上了、读回也通过，但此刻一帧内容都没画（最常见：只开网速且空闲时隐藏）——
                // 在结果卡的覆盖层一栏如实说明，不让用户以为「已生效」却什么都没看到
                if (methodId == MethodId.OVERLAY_BAR && StatusBarOverlapGuard.lastFrameDrewNothing()) {
                    ledger.recordOverlap(
                        listOf(
                            OverlapReason(
                                "已挂上，但此刻没有可显示的内容（例如开启了「空闲时隐藏网速」且当前没有流量）",
                                "frame empty",
                            ),
                        ),
                    )
                }
                ledger.record(MethodAttempt(feature, methodId, AttemptState.APPLIED, ""))
                true
            }
            is EffectState.Reverted -> {
                gate.noteFailure(methodId)
                // 覆盖层：优先用守卫落盘的摘窗人话（如「安全空档过窄」），比通用读回失败更具体。
                // 守卫在摘窗原因之后还会追加兜底说明（「已改用通知…」），取最后一条会把兜底说明
                // 当成失败原因 —— 摘窗那一条的 detail 以 DROP 开头，优先取它。
                val guardReasons = if (methodId == MethodId.OVERLAY_BAR) {
                    StatusBarOverlapGuard.readReasons(context)
                } else {
                    emptyList()
                }
                val dropReason = guardReasons.lastOrNull { it.detail?.startsWith("DROP") == true }
                // 顺序：守卫的摘窗原因 → 读回失败的具体原因 → 守卫的其它原因 → 执行器的通用原因
                val why = dropReason?.message
                    ?: StatusBarOverlapGuard.lastVerifyFailure
                    ?: guardReasons.lastOrNull()?.message
                    ?: state.reason
                val hint = if (dropReason != null) {
                    "状态栏可用间隙太窄：请校准后重试，或换一种显示方式"
                } else {
                    hintFor(methodId)
                }
                // keep-text: 结果反馈（读回失败原因 + 下手指引两段拼接上屏）
                ledger.record(MethodAttempt(feature, methodId, AttemptState.REVERTED, "${why}；${hint}"))
                false
            }
            is EffectState.Blocked -> {
                gate.noteFailure(methodId)
                // 执行器的通用文案写的是「Shizuku 未就绪或系统拒绝」，对悬浮窗 / 通知 / 小组件 /
                // 磁贴并不成立 —— 有具体原因（下发的真实报错）就优先写具体原因
                val why = state.error.technicalDetail ?: state.error.humanMessage
                ledger.record(MethodAttempt(feature, methodId, AttemptState.BLOCKED, why))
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
        private const val ACTION_ID_OVERLAY = "statusbar.surface.overlay_bar"
        private const val MAX_COOLDOWN_WAIT_MS = 2_000L

        /**
         * 关闭路径（通知「关闭」/ 磁贴再点）：没有 shell —— 总开关落盘、显示面清空、
         * 引擎停止；实验性黑名单若有改动保留原值记录，功能页拿到 shell 后自动恢复。
         */
        fun stopEverything(context: Context) {
            StatusBarPrefs.setEnabled(context, false)
            StatusBarPrefs.setActiveSurfaces(context, emptySet())
            // 覆盖层所有权即刻释放（不等引擎 onDestroy），裁决缓存作废
            StatusBarOverlapGuard.endAttach(context, null)
            StatusBarOverlapGuard.invalidate()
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
