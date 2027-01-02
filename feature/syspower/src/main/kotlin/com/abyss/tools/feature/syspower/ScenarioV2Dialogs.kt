package com.abyss.tools.feature.syspower

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EffectBadge
import com.abyss.tools.core.designsystem.component.EffectBadgeTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

// ── 单应用详情编辑器 ───────────────────────────────────────────────────

/**
 * 单应用详情：每个轴「继承 / 自定义」，选自定义才展开控件；未给出的字段 =
 * 不触碰。刷新率 / 分辨率 / 屏幕密度是会话覆写（页脚常驻诚实标注）。
 */
@Composable
internal fun PerAppEditorDialog(
    entry: ScenarioPerAppV2,
    label: String,
    sessionActive: Boolean,
    probe: ScenarioProbeResult,
    enabled: Boolean,
    canApply: Boolean,
    onProbe: (Int?) -> Unit,
    onPreview: (ScenarioPerAppV2) -> Unit,
    onApply: (ScenarioPerAppV2) -> Unit,
    onRestore: () -> Unit,
    onExport: (ScenarioPerAppV2) -> Unit,
    onSave: (ScenarioPerAppV2) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var working by remember(entry) { mutableStateOf(entry) }
    val sampleUid = remember(entry.pkg) { ScenarioPackageLookup.uidOf(context, entry.pkg) }
    LaunchedEffect(entry.pkg) { onProbe(sampleUid) }

    val cooldown = working.triggers.firstOrNull { it.type == "FOREGROUND_PACKAGE" }?.cooldownSec
        ?: ScenarioContractV2.COOLDOWN_DEFAULT_SEC
    val host = ScenarioProfileV2(id = "entry-check", version = "1.0.0", perApp = listOf(working))
    val invalid = ScenarioValidationV2.validate(ScenarioValidationV2.normalizeGuard(host))
    val gameModeBlocked = working.quality.gameMode != null &&
        working.quality.gameMode != ScenarioContractV2.GAME_MODE_UNCHANGED &&
        probe.capability(ScenarioFieldV2.GAME_MODE) == ScenarioCapability.UNSUPPORTED

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(text = entry.pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (sessionActive) LabeledStatusChip(text = "会话覆写生效中", tone = ChipTone.OK)

                ToggleRow(
                    title = "随全局档自动套用",
                    caption = "开启后本条目只登记触发器，字段全部继承全局档",
                    checked = working.inherit,
                    onCheckedChange = { next ->
                        working = if (next) {
                            ScenarioPerAppV2(pkg = working.pkg, inherit = true, triggers = working.triggers)
                        } else {
                            working.copy(inherit = false)
                        }
                    },
                )

                if (!working.inherit) {
                    AxisDivider()
                    Text(text = "刷新率（会话覆写）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    val refresh = working.display.refreshRate
                    ChoiceChips(
                        options = listOf(null to "继承", "auto" to "自适应", "fixed" to "固定", "range" to "区间"),
                        selected = refresh?.mode,
                        enabled = enabled,
                        onSelect = { mode ->
                            val next = when (mode) {
                                null -> null
                                "auto" -> ScenarioRefreshRateV2.auto()
                                "fixed" -> ScenarioRefreshRateV2.fixed(refresh?.peakHz ?: 120)
                                else -> ScenarioRefreshRateV2.range(refresh?.minHz ?: 60, refresh?.peakHz ?: 120)
                            }
                            working = working.copy(display = working.display.copy(refreshRate = next))
                        },
                    )
                    if (refresh != null && refresh.mode != ScenarioRefreshRateV2.MODE_AUTO) {
                        SliderRow(
                            title = "峰值 Hz",
                            value = (refresh.peakHz ?: 120).toFloat(),
                            range = ScenarioContractV2.REFRESH_MIN_HZ.toFloat()..ScenarioContractV2.REFRESH_MAX_HZ.toFloat(),
                            steps = ScenarioContractV2.REFRESH_MAX_HZ - ScenarioContractV2.REFRESH_MIN_HZ - 1,
                            valueLabel = "${refresh.peakHz ?: 120}Hz",
                            enabled = enabled,
                            onChange = { value ->
                                val peak = value.toInt().coerceAtLeast(refresh.minHz ?: ScenarioContractV2.REFRESH_MIN_HZ)
                                val next = if (refresh.mode == ScenarioRefreshRateV2.MODE_FIXED) refresh.copy(peakHz = peak, minHz = peak) else refresh.copy(peakHz = peak)
                                working = working.copy(display = working.display.copy(refreshRate = next))
                            },
                        )
                    }

                    AxisDivider()
                    Text(text = "分辨率（会话覆写）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    val resolution = working.display.resolution
                    val resolutionCustom = resolution != null && resolution != ScenarioContractV2.RESOLUTION_RESET
                    ChoiceChips(
                        options = listOf(null to "继承", ScenarioContractV2.RESOLUTION_RESET to "物理分辨率", "custom" to "自定义"),
                        selected = when {
                            resolution == null -> null
                            resolutionCustom -> "custom"
                            else -> resolution
                        },
                        enabled = enabled,
                        onSelect = { picked ->
                            val next = when (picked) {
                                null -> null
                                ScenarioContractV2.RESOLUTION_RESET -> ScenarioContractV2.RESOLUTION_RESET
                                else -> resolution?.takeIf { it != ScenarioContractV2.RESOLUTION_RESET } ?: "1080x2400"
                            }
                            working = working.copy(display = working.display.copy(resolution = next))
                        },
                    )
                    if (resolutionCustom) {
                        val size = ScenarioContractV2.parseResolutionToken(resolution ?: "") ?: (1080 to 2400)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AbyssOutlinedTextField(
                                value = size.first.toString(),
                                onValueChange = { text ->
                                    text.toIntOrNull()?.let { width ->
                                        working = working.copy(display = working.display.copy(resolution = "${width}x${size.second}"))
                                    }
                                },
                                label = { Text(text = "宽", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                enabled = enabled,
                            )
                            AbyssOutlinedTextField(
                                value = size.second.toString(),
                                onValueChange = { text ->
                                    text.toIntOrNull()?.let { height ->
                                        working = working.copy(display = working.display.copy(resolution = "${size.first}x${height}"))
                                    }
                                },
                                label = { Text(text = "高", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                enabled = enabled,
                            )
                        }
                    }

                    AxisDivider()
                    Text(text = "屏幕密度（会话覆写）", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    ChoiceChips(
                        options = listOf(null to "继承", "custom" to "自定义"),
                        selected = if (working.display.density == null) null else "custom",
                        enabled = enabled,
                        onSelect = { picked ->
                            val density = if (picked == null) null else (working.display.density ?: 400)
                            working = working.copy(display = working.display.copy(density = density))
                        },
                    )
                    working.display.density?.let { density ->
                        SliderRow(
                            title = "密度",
                            value = density.toFloat(),
                            range = ScenarioContractV2.DENSITY_MIN.toFloat()..ScenarioContractV2.DENSITY_MAX.toFloat(),
                            steps = ScenarioContractV2.DENSITY_MAX - ScenarioContractV2.DENSITY_MIN - 1,
                            valueLabel = "${density}dpi",
                            enabled = enabled,
                            onChange = { value -> working = working.copy(display = working.display.copy(density = value.toInt())) },
                        )
                    }

                    AxisDivider()
                    Text(text = "游戏模式", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    ChoiceChips(
                        options = listOf(null to "不变", "standard" to "标准", "performance" to "性能", "battery" to "省电", "custom" to "自定义"),
                        selected = working.quality.gameMode?.takeIf { it != ScenarioContractV2.GAME_MODE_UNCHANGED },
                        enabled = enabled,
                        onSelect = { picked ->
                            working = working.copy(quality = working.quality.copy(gameMode = picked ?: ScenarioContractV2.GAME_MODE_UNCHANGED))
                        },
                    )
                    if (gameModeBlocked) {
                        Text(
                            text = "该设备无 GameManager 通道，此项不可用",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    AxisDivider()
                    Text(text = "后台运行", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    ChoiceChips(
                        options = listOf(null to "不触碰", "allow" to "允许", "ignore" to "禁止", "default" to "回默认"),
                        selected = working.scheduler.background.appOps,
                        enabled = enabled,
                        onSelect = { picked ->
                            working = working.copy(scheduler = working.scheduler.copy(background = working.scheduler.background.copy(appOps = picked)))
                        },
                    )

                    AxisDivider()
                    Text(text = "后台流量", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    ChoiceChips(
                        options = listOf(null to "不触碰", "default" to "默认", "reject" to "拒绝后台流量"),
                        selected = working.scheduler.background.netPolicy,
                        enabled = enabled,
                        onSelect = { picked ->
                            working = working.copy(scheduler = working.scheduler.copy(background = working.scheduler.background.copy(netPolicy = picked)))
                        },
                    )

                    AxisDivider()
                    Text(text = "Doze 白名单", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    ChoiceChips(
                        options = listOf(null to "不触碰", "add" to "加入", "remove" to "移出"),
                        selected = working.scheduler.background.dozeWhitelist,
                        enabled = enabled,
                        onSelect = { picked ->
                            working = working.copy(scheduler = working.scheduler.copy(background = working.scheduler.background.copy(dozeWhitelist = picked)))
                        },
                    )

                    AxisDivider()
                    Text(text = "后台驻留档", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    ChoiceChips(
                        options = listOf(null to "不触碰") + ScenarioContractV2.RESIDENCIES.map { it to ScenarioLabelsV2.residency(it) },
                        selected = working.memory.residency,
                        enabled = enabled,
                        onSelect = { picked -> working = working.copy(memory = working.memory.copy(residency = picked)) },
                    )
                    if (working.memory.residency != null) {
                        Text(
                            text = "单次显式设置，系统会按使用习惯自行迁移，不构成长效保活",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    AxisDivider()
                    ToggleRow(
                        title = "一次性收编",
                        caption = "下发时强制停止一次，系统应用会被拒绝",
                        checked = working.memory.reclaim == true,
                        onCheckedChange = { next -> working = working.copy(memory = working.memory.copy(reclaim = if (next) true else null)) },
                    )
                }

                if (!working.inherit || working.display.refreshRate != null) {
                    SliderRow(
                        title = "自动套用冷却",
                        value = cooldown.toFloat(),
                        range = 60f..ScenarioContractV2.COOLDOWN_MAX_SEC.toFloat(),
                        steps = (ScenarioContractV2.COOLDOWN_MAX_SEC - 60) / 60 - 1,
                        valueLabel = "${cooldown}s",
                        enabled = enabled,
                        onChange = { value ->
                            val seconds = (value.toInt() / 60) * 60
                            val trigger = ScenarioTriggerV2(type = "FOREGROUND_PACKAGE", value = working.pkg, cooldownSec = seconds)
                            working = working.copy(
                                triggers = working.triggers.filterNot { it.type == "FOREGROUND_PACKAGE" } + trigger,
                            )
                        },
                    )
                }

                Text(
                    text = "刷新率、分辨率、屏幕密度是系统全局键，切换应用时改写，退出还原",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (invalid != null) {
                    Text(text = invalid, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        enabled = enabled && invalid == null,
                        onClick = { onPreview(working) },
                    ) { Text("仅预览此应用") }
                    Button(enabled = enabled && canApply && invalid == null, onClick = { onApply(working) }) { Text("下发此应用覆写") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = enabled, onClick = onRestore) { Text("还原到全局", color = MaterialTheme.colorScheme.primary) }
                    TextButton(enabled = enabled && invalid == null, onClick = { onExport(working) }) { Text("导出此应用覆写", color = MaterialTheme.colorScheme.primary) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled = enabled && invalid == null, onClick = { onSave(working) }) { Text("保存", color = MaterialTheme.colorScheme.primary) }
                    TextButton(onClick = onDismiss) { Text("取消", color = MaterialTheme.colorScheme.primary) }
                }
            }
        }
    }
}

// ── 差异预览对话框（纯函数数据，确认后才走 gateway）────────────────────

@Composable
internal fun PreviewDialogV2(
    preview: ScenarioPlannerV2.Preview,
    authorized: Boolean,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val scopeLabel = preview.pkg?.let { " · $it" } ?: ""
            Text(
                text = "差异预览 · ${preview.profileTitle}$scopeLabel",
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                preview.rows.forEach { row ->
                    Column {
                        Text(
                            text = "${row.field.label} → ${row.targetLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = row.command,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = row.honestLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "失效条件：${row.invalidatedBy.joinToString(" / ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                preview.blockedRows.forEach { row ->
                    Column {
                        Text(
                            text = "${row.field.label} → 不可下发",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = row.reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                preview.profileOnlyRows.forEach { row ->
                    Column {
                        Text(
                            text = "${row.field.label} → 仅档案",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = row.note,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (preview.rows.isEmpty() && preview.blockedRows.isEmpty() && preview.profileOnlyRows.isEmpty()) {
                    Text(
                        text = "没有需要下发的字段（全部不触碰）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                preview.sessionNote?.let {
                    Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                preview.triggerNote?.let {
                    Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (preview.needsGuard) {
                    Text(
                        text = "需要前台守护，当前系统版本可能不保活",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text = "每字段读回断言，不一致自动回滚",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (authorized) {
                Button(enabled = !busy && preview.executable, onClick = onConfirm) { Text("确认下发") }
            } else {
                TextButton(onClick = onDismiss) { Text("未授权，仅可预览") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ── 应用结果卡（四态徽章；ProfileOnly / Blocked / Reverted 不计入成功）────

@Composable
internal fun ReportCardV2(report: ScenarioEngineV2.Report) {
    SectionCard {
        Text(
            text = "已生效 ${report.appliedCount()} / ${report.outcomes.size} 字段，已是目标态 ${report.alreadyOkCount()} 个",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (report.pkg != null) {
            Text(
                text = "应用：${report.pkg}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        report.outcomes.forEach { outcome ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = outcome.field.label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (outcome.origin == ScenarioOrigin.PER_APP && outcome.pkg != null) {
                            Text(
                                text = outcome.pkg ?: "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    EffectBadge(tone = outcome.state.badgeToneV2(), honestLabel = outcome.state.honestNoteV2())
                }
                if (outcome.alreadyOk) {
                    Text(
                        text = "已是目标态，本次未下发",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (outcome.state is EffectState.Blocked || outcome.state is EffectState.Reverted) {
                    Text(
                        text = "可能残留未还原的全局键，请留意状态条告警",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}

private fun EffectState<*>.badgeToneV2(): EffectBadgeTone = when (this) {
    is EffectState.Applied<*> -> EffectBadgeTone.APPLIED
    is EffectState.Reverted -> EffectBadgeTone.REVERTED
    is EffectState.Blocked -> EffectBadgeTone.BLOCKED
    is EffectState.ProfileOnly -> EffectBadgeTone.PROFILE_ONLY
}

private fun EffectState<*>.honestNoteV2(): String = when (this) {
    is EffectState.Applied<*> -> scope.honestLabel
    is EffectState.Reverted -> reason
    is EffectState.Blocked -> error.humanMessage
    is EffectState.ProfileOnly -> note
}
