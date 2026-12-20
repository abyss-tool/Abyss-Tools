package com.abyss.tools.feature.statusbar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.statusbar.FeatureId
import com.abyss.tools.core.statusbar.FeatureMethodChoice
import com.abyss.tools.core.statusbar.FeatureMethodOrder
import com.abyss.tools.core.statusbar.LaunchMethod
import com.abyss.tools.core.statusbar.LaunchRegistry
import com.abyss.tools.core.statusbar.LaunchStrategy
import com.abyss.tools.core.statusbar.MethodId
import com.abyss.tools.core.statusbar.MethodProbe
import com.abyss.tools.core.statusbar.ProbeKind
import com.abyss.tools.core.statusbar.ProbeReasons
import com.abyss.tools.core.statusbar.StatusBarContract

/** 可用性结论：一句话 + 语义色（「规划中」不冒充可用）。 */
internal data class Availability(val text: String, val tone: ChipTone)

internal fun availabilityOf(method: LaunchMethod, probes: Map<MethodId, MethodProbe>): Availability {
    if (!method.wired) return Availability(ProbeReasons.NOT_WIRED, ChipTone.NEUTRAL)
    if (method.experimental) {
        val probe = probes[method.id]
        return if (probe?.ok == true) Availability("实验性 · 需手动指定", ChipTone.WARN) else Availability("实验性 · ${probe?.reason?.ifBlank { "" } ?: "未探测"}", ChipTone.WARN)
    }
    val probe = probes[method.id]
    return when {
        method.probe == ProbeKind.ALWAYS -> Availability("随时可用", ChipTone.OK)
        probe == null -> Availability("未探测", ChipTone.NEUTRAL)
        probe.ok -> Availability("可用", ChipTone.OK)
        else -> Availability(probe.reason.ifBlank { "不可用" }, ChipTone.WARN)
    }
}

/** 某功能在当前策略下的已选显示面（顺序即尝试顺序）。 */
internal fun selectedMethods(contract: StatusBarContract, feature: FeatureId): List<MethodId> {
    val launch = contract.launch
    return when (launch.strategy) {
        LaunchStrategy.MANUAL -> listOfNotNull(launch.manualChoice.firstOrNull { it.feature == feature }?.method)
        LaunchStrategy.AUTO_FALLBACK -> launch.order.firstOrNull { it.feature == feature }?.methods
            ?: LaunchRegistry.defaultOrder(feature)
        LaunchStrategy.ONLY_SPECIFIED -> launch.allowlist.firstOrNull { it.feature == feature }?.methods ?: emptyList()
    }
}

/**
 * 写回某功能的显示面选择（纯函数，三档策略共用）：
 *  - MANUAL：单选 → 覆盖 manualChoice；
 *  - AUTO_FALLBACK：排序 → 写 order（清空 = 回落注册表默认序，删除该条目）；
 *  - ONLY_SPECIFIED：多选 → 写 allowlist（清空 = 删除该条目，即该功能不点亮任何面）。
 */
internal fun withMethods(contract: StatusBarContract, feature: FeatureId, methods: List<MethodId>): StatusBarContract {
    val launch = contract.launch
    return contract.copy(
        launch = when (launch.strategy) {
            LaunchStrategy.MANUAL -> launch.copy(
                manualChoice = launch.manualChoice.filterNot { it.feature == feature } + methods.take(1).map { FeatureMethodChoice(feature, it) },
            )
            LaunchStrategy.AUTO_FALLBACK -> launch.copy(
                order = replaceOrder(launch.order, feature, methods, LaunchRegistry.defaultOrder(feature)),
            )
            LaunchStrategy.ONLY_SPECIFIED -> launch.copy(
                allowlist = replaceOrder(launch.allowlist, feature, methods, null),
            )
        },
    )
}

private fun replaceOrder(
    orders: List<FeatureMethodOrder>,
    feature: FeatureId,
    methods: List<MethodId>,
    fallback: List<MethodId>?,
): List<FeatureMethodOrder> {
    val others = orders.filterNot { it.feature == feature }
    val effective = methods.ifEmpty { fallback } ?: return others
    return others + FeatureMethodOrder(feature, effective)
}

/**
 * 一项功能的启动方式编辑卡：候选显示面逐条给出可用性原因；自动兜底档可上下移动
 * （顺序即尝试顺序），未接线的方式置灰并标「规划中」。
 */
@Composable
internal fun LaunchMethodEditor(
    feature: FeatureId,
    contract: StatusBarContract,
    probes: Map<MethodId, MethodProbe>,
    edit: ((StatusBarContract) -> StatusBarContract) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strategy = contract.launch.strategy
    val selected = selectedMethods(contract, feature)
    val candidates = LaunchRegistry.displaysOf(feature)
    val ordered = selected + candidates.filterNot { it in selected }
    Column(modifier = modifier.fillMaxWidth()) {
        ordered.forEachIndexed { index, id ->
            val method = LaunchRegistry.method(id)
            val isSelected = id in selected
            val availability = availabilityOf(method, probes)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = isSelected,
                    enabled = method.wired,
                    onClick = {
                        val next = if (isSelected) selected - id else selected + id
                        edit { current -> withMethods(current, feature, next) }
                    },
                    label = { Text(if (strategy == LaunchStrategy.AUTO_FALLBACK && isSelected) "${index + 1}·${method.label}" else method.label) },
                )
                if (strategy == LaunchStrategy.AUTO_FALLBACK && isSelected) {
                    IconButton(
                        onClick = {
                            val position = selected.indexOf(id)
                            if (position > 0) {
                                val moved = selected.toMutableList().apply { add(position - 1, removeAt(position)) }
                                edit { current -> withMethods(current, feature, moved) }
                            }
                        },
                        enabled = selected.indexOf(id) > 0,
                    ) {
                        Icon(imageVector = Icons.Rounded.KeyboardArrowUp, contentDescription = "上移${method.label}")
                    }
                    IconButton(
                        onClick = {
                            val position = selected.indexOf(id)
                            if (position in 0 until selected.lastIndex) {
                                val moved = selected.toMutableList().apply { add(position + 1, removeAt(position)) }
                                edit { current -> withMethods(current, feature, moved) }
                            }
                        },
                        enabled = selected.indexOf(id) in 0 until selected.lastIndex,
                    ) {
                        Icon(imageVector = Icons.Rounded.KeyboardArrowDown, contentDescription = "下移${method.label}")
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = availability.text,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = availability.tone.content,
                    modifier = Modifier.width(132.dp),
                    maxLines = 2,
                )
            }
            Spacer(Modifier.size(2.dp))
        }
        val honest = candidates.firstOrNull { it in selected }?.let { LaunchRegistry.method(it).scope.honestLabel }
        if (honest != null) NoteText(honest, ChipTone.NEUTRAL)
    }
}
