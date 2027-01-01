package com.abyss.tools.feature.disguise

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.common.disguise.EffectEvidence
import com.abyss.tools.core.common.disguise.EffectJudgement
import com.abyss.tools.core.common.disguise.EffectVerdict
import com.abyss.tools.core.common.disguise.RouteContext
import com.abyss.tools.core.common.disguise.RoutePlanner
import com.abyss.tools.core.common.disguise.RouteTier
import com.abyss.tools.core.common.disguise.SessionEntry
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.ShellGateway
import kotlinx.coroutines.launch

/**
 * 伪装四件套现有页面共用的「策略路由」入口（N-DSG-004 挂载 / N-DSG-005 执行链 /
 * N-DSG-006 白名单扩展）。
 *
 * 能力取自当前 [PrivilegeSnapshot]，OEM 取自 [Build.MANUFACTURER]，主路与降级链由
 * [RoutePlanner] 按能力 / 档位 / 用户锁定实时计算。执行与恢复由
 * [DisguiseStrategyCoordinator] 承接：仅白名单路由可点「执行主路」，经
 * [EffectJudgement] 产出四层证据与六态判定，成功留痕进 [SessionEntry]，
 * 「一键恢复」按账本逆序真实回滚；其余路由保持置灰 / 禁用，不虚报生效。
 * [DisguiseRoute.needsConfirm] 为真的真断网路由必须用户显式锁定后才放行，
 * 绝不经自动主路或降级链触发。
 *
 * 展开后关闭内层滚动，避免 LazyColumn 嵌套 verticalScroll 的无限高度约束。
 */
@Composable
internal fun DisguiseStrategyEntry(
    suite: DisguiseSuite,
    capabilities: Set<Capability>,
    gateway: ShellGateway,
    runner: ActionRunner,
    level: Int = DisguiseStrategyCoordinator.DEFAULT_BATTERY_LEVEL,
    deviceName: String = DisguiseStrategyCoordinator.DEFAULT_DEVICE_NAME,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var tier by remember { mutableStateOf(RouteTier.MOST_LIKE) }
    var locked by remember { mutableStateOf<DisguiseRoute?>(null) }
    var lastRoute by remember { mutableStateOf<DisguiseRoute?>(null) }
    var lastEvidence by remember { mutableStateOf<EffectEvidence?>(null) }
    var lastVerdict by remember { mutableStateOf<EffectVerdict?>(null) }
    var entries by remember { mutableStateOf<List<SessionEntry>>(emptyList()) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val coordinator = remember(gateway, runner) {
        DisguiseStrategyCoordinator(runner, gateway)
    }
    val oemTag = remember { Build.MANUFACTURER.lowercase() }
    val context = remember(capabilities, oemTag) {
        RouteContext(capabilities = capabilities, oemTag = oemTag)
    }
    val plan = remember(context, tier, locked) {
        RoutePlanner.plan(suite, context, tier, locked)
    }

    val primary = plan.primary
    val needsLock = primary?.needsConfirm == true && locked != primary
    val canExecute = !busy && primary != null && primary in coordinator.supportedRoutes && !needsLock

    fun executePrimary() {
        val route = plan.primary ?: return
        if (route !in coordinator.supportedRoutes) return
        if (route.needsConfirm && locked != route) return
        busy = true
        feedback = null
        scope.launch {
            val execution = coordinator.execute(route, level, deviceName)
            val verdict = EffectJudgement.judge(route.maxLayer, execution.evidence, execution.rolledBack)
            lastRoute = route
            lastEvidence = execution.evidence
            lastVerdict = verdict
            if (verdict != EffectVerdict.BLOCKED && verdict != EffectVerdict.REVERTED) {
                entries = entries + SessionEntry(
                    route = route,
                    seq = entries.size + 1,
                    startedAtEpochMs = System.currentTimeMillis(),
                    verdict = verdict,
                )
            }
            busy = false
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(AbyssSpacing.S),
    ) {
        SelectableChip(
            text = "策略路由",
            selected = expanded,
            onClick = { expanded = !expanded },
        )
        if (expanded) {
            InfoCard(
                title = "策略执行",
                body = if (needsLock) "真断网路由须先锁定" else "仅主路已接执行器",
                tone = ChipTone.INFO,
            )
            Button(
                onClick = { executePrimary() },
                enabled = canExecute,
            ) {
                Text(
                    text = "执行主路",
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            feedback?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DisguiseRouteStrategyUi(
                plan = plan,
                tier = tier,
                onTier = { tier = it },
                locked = locked,
                onLock = { locked = it },
                route = lastRoute ?: plan.primary,
                evidence = lastEvidence ?: EffectEvidence(commandOk = false),
                verdict = lastVerdict,
                entries = entries,
                onRestore = { routes ->
                    busy = true
                    scope.launch {
                        val outcome = coordinator.restore(routes)
                        entries = emptyList()
                        lastEvidence = null
                        lastVerdict = null
                        lastRoute = null
                        feedback = if (outcome.unsupported.isEmpty()) "已恢复" else "部分未恢复"
                        busy = false
                    }
                },
                capabilities = capabilities,
                oemTag = oemTag,
                scrollable = false,
                screenPadding = false,
            )
        }
    }
}
