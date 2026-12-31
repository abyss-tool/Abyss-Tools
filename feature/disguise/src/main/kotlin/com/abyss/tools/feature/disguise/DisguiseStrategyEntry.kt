package com.abyss.tools.feature.disguise

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.disguise.DisguiseRoute
import com.abyss.tools.core.common.disguise.DisguiseSuite
import com.abyss.tools.core.common.disguise.EffectEvidence
import com.abyss.tools.core.common.disguise.RouteContext
import com.abyss.tools.core.common.disguise.RoutePlanner
import com.abyss.tools.core.common.disguise.RouteTier
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.theme.AbyssSpacing

/**
 * 伪装四件套现有页面共用的「策略路由」入口（N-DSG-004）。
 *
 * 把 [DisguiseRouteStrategyUi] 挂进四件套页面的 LazyColumn：能力取自当前
 * [PrivilegeSnapshot]，OEM 取自 [Build.MANUFACTURER]，主路与降级链由
 * [RoutePlanner] 按能力 / 档位 / 用户锁定实时计算。
 *
 * 诚实边界：本入口只做**策略预览与选路**，零命令下发、零持久化写入；
 * 证据与会话账本为空（[EffectEvidence.commandOk] = false），因此不显示
 * 生效徽章，也没有可触发的「一键恢复」动作 —— 执行与恢复仍归各套件
 * 现有的 VerifiedAction 页面。展开后关闭内层滚动，避免 LazyColumn 嵌套
 * verticalScroll 的无限高度约束。
 */
@Composable
internal fun DisguiseStrategyEntry(
    suite: DisguiseSuite,
    capabilities: Set<Capability>,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var tier by remember { mutableStateOf(RouteTier.MOST_LIKE) }
    var locked by remember { mutableStateOf<DisguiseRoute?>(null) }
    val oemTag = remember { Build.MANUFACTURER.lowercase() }
    val context = remember(capabilities, oemTag) {
        RouteContext(capabilities = capabilities, oemTag = oemTag)
    }
    val plan = remember(context, tier, locked) {
        RoutePlanner.plan(suite, context, tier, locked)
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
                title = "策略预览",
                body = "选路不执行",
                tone = ChipTone.INFO,
            )
            DisguiseRouteStrategyUi(
                plan = plan,
                tier = tier,
                onTier = { tier = it },
                locked = locked,
                onLock = { locked = it },
                route = plan.primary,
                evidence = EffectEvidence(commandOk = false),
                verdict = null,
                entries = emptyList(),
                onRestore = null,
                capabilities = capabilities,
                oemTag = oemTag,
                scrollable = false,
                screenPadding = false,
            )
        }
    }
}
