package com.abyss.tools.feature.disguise

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.common.disguise.EffectEvidence
import com.abyss.tools.core.common.disguise.EffectPresentations
import com.abyss.tools.core.common.disguise.EffectVerdict
import com.abyss.tools.core.common.disguise.RoutePlan
import com.abyss.tools.core.common.disguise.RouteTier
import com.abyss.tools.core.common.disguise.SessionEntry
import com.abyss.tools.core.common.disguise.SessionLedger
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.theme.AbyssSpacing

/**
 * 伪装策略选择 UI 接线（N-DSG-002，报告第十二章）。
 *
 * 只做「把 core:common 的纯 JVM 内核如实画出来」：三档选择、主路与降级链、
 * 四层证据时间线、六态判定徽章、会话账本逆序恢复入口。零命令下发、零
 * Shizuku 调用、零持久化写入 —— 执行仍由 VerifiedAction 与 RouteSession
 * 承载，本文件不越层，也不把「未验证」画成成功。
 *
 * 视觉纪律：间距走 [AbyssSpacing]，颜色走 MaterialTheme 语义 role，
 * 文案全为短句（UI-001 预算内），Text 一律显式取色（ARC-013 §7.2）。
 */

/** 策略总览页：五屏 IA 的单页骨架，可由任意伪装页嵌入。 */
@Composable
internal fun DisguiseRouteStrategyUi(
    plan: RoutePlan,
    tier: RouteTier,
    onTier: (RouteTier) -> Unit,
    locked: DisguiseRoute?,
    onLock: (DisguiseRoute?) -> Unit,
    route: DisguiseRoute?,
    evidence: EffectEvidence,
    verdict: EffectVerdict?,
    entries: List<SessionEntry>,
    onRestore: ((List<DisguiseRoute>) -> Unit)? = null,
    capabilities: Set<Capability> = emptySet(),
    oemTag: String? = null,
    /** 嵌入 LazyColumn 时关掉自身滚动，避免嵌套滚动与无限高度约束。 */
    scrollable: Boolean = true,
    /** 独立页加屏边距；嵌入已有 padding 的页面时关掉，避免双重缩进。 */
    screenPadding: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .let { if (scrollable) it.verticalScroll(scrollState) else it }
            .let { if (screenPadding) it.padding(horizontal = AbyssSpacing.Screen) else it },
        verticalArrangement = Arrangement.spacedBy(AbyssSpacing.Section),
    ) {
        StrategyTierCard(tier = tier, onTier = onTier)
        RoutePlanCard(plan = plan, locked = locked, onLock = onLock)
        RouteRegistryCard(
            capabilities = capabilities,
            oemTag = oemTag,
            locked = locked,
            onLock = onLock,
        )
        if (route != null) EvidenceTimelineCard(route = route, evidence = evidence)
        if (verdict != null) VerdictBadge(verdict = verdict)
        RestorePlanCard(entries = entries, onRestore = onRestore)
        InfoCard(
            title = "像素所有者唯一",
            body = "显示层路由仅一条生效",
            tone = ChipTone.WARN,
        )
    }
}

/** 三档用户选择（报告第六章「三档而非裸枚举」）。 */
@Composable
internal fun StrategyTierCard(tier: RouteTier, onTier: (RouteTier) -> Unit) {
    InfoCard(title = "策略档位", body = "选择主路与降级链的取舍") {
        Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S)) {
            RouteTier.entries.forEach { item ->
                SelectableChip(
                    text = item.label,
                    selected = tier == item,
                    onClick = { onTier(item) },
                )
            }
        }
    }
}

/** 主路 / 有界降级链 + 逐条 Route 手动锁定。 */
@Composable
internal fun RoutePlanCard(
    plan: RoutePlan,
    locked: DisguiseRoute?,
    onLock: (DisguiseRoute?) -> Unit,
) {
    KeyValueCard(
        title = "当前计划",
        rows = listOf(
            "套件" to plan.suite.label,
            "主路" to (plan.primary?.name ?: "无"),
            "降级链" to plan.chain.size.toString(),
            "理由" to plan.reason,
        ),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(AbyssSpacing.S)) {
        SelectableChip(
            text = "自动选路",
            selected = locked == null,
            onClick = { onLock(null) },
        )
        plan.chain.forEach { candidate ->
            SelectableChip(
                text = candidate.name,
                selected = locked == candidate,
                onClick = { onLock(candidate) },
            )
        }
    }
}

/**
 * 全路由清单（N-DSG-003）：按套件列出全部 14 条路由，逐条锁定。
 *
 * 每条 chip 由 [DisguiseRoute.registryRow] 的事实驱动：可达层 / 能力 / 恢复代价，
 * 能力不足或 OEM 黑名单命中即置灰（disabled 而非隐藏，保留「为何不可选」）；
 * 选中态即用户显式锁定的路由 —— 与顶层 [RoutePlanCard] 共享同一 locked 状态。
 */
@Composable
internal fun RouteRegistryCard(
    capabilities: Set<Capability>,
    oemTag: String?,
    locked: DisguiseRoute?,
    onLock: (DisguiseRoute?) -> Unit,
) {
    InfoCard(title = "全部伪装方式", body = "置灰 = 能力不足") {
        Column(verticalArrangement = Arrangement.spacedBy(AbyssSpacing.XS)) {
            DisguiseSuite.entries.forEach { suite ->
                Text(
                    text = suite.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = AbyssSpacing.S),
                )
                DisguiseRoute.bySuite(suite).forEach { route ->
                    val row = route.registryRow(capabilities, oemTag)
                    SelectableChip(
                        text = "${row.name} · ${row.layer} · ${row.requires}",
                        selected = locked == route,
                        enabled = row.available,
                        onClick = { onLock(if (locked == route) null else route) },
                    )
                    Text(
                        text = "${route.maxLayer.honestHint()} · ${row.recovery}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 四层生效证据时间线：命令 / 配置 / 像素 / App 读数，未取得即如实显示。 */
@Composable
internal fun EvidenceTimelineCard(route: DisguiseRoute, evidence: EffectEvidence) {
    KeyValueCard(
        title = "四层证据",
        rows = EffectPresentations.evidenceRows(evidence) +
            listOf("决定性层" to EffectPresentations.decisiveLayer(route)),
    )
}

/** 判定内核 → 六态徽章（只有 APPLIED 走成功主色）。 */
@Composable
internal fun VerdictBadge(verdict: EffectVerdict, verifiedAtText: String? = null) {
    val presentation = EffectPresentations.of(verdict)
    EffectBadge(
        tone = verdict.badgeTone(),
        honestLabel = presentation.honestLabel,
        verifiedAtText = verifiedAtText,
    )
}

/** 会话账本逆序恢复入口（后开先关，只列需恢复动作）。 */
@Composable
internal fun RestorePlanCard(
    entries: List<SessionEntry>,
    onRestore: ((List<DisguiseRoute>) -> Unit)?,
) {
    val restorePlan = SessionLedger.restorePlan(entries)
    KeyValueCard(
        title = "恢复计划",
        rows = listOf(
            "待恢复" to restorePlan.size.toString(),
            "顺序" to "后开先关",
        ),
    )
    if (onRestore != null && restorePlan.isNotEmpty()) {
        Button(onClick = { onRestore(restorePlan) }) {
            Text(
                text = "一键恢复",
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    } else {
        Text(
            text = "无需恢复",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
