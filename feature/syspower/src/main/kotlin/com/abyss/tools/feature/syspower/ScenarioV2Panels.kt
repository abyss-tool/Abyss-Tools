package com.abyss.tools.feature.syspower

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.LabeledStatusChip
import com.abyss.tools.core.designsystem.component.AbyssOutlinedTextField

/**
 * v2 面板与选择器（N-SCN-002 §6.1）：全局六轴编辑、单应用行、档位与应用选择器。
 * 面板只改内存草稿（`draft`），下发一律经「差异预览 → 确认」。
 */

@Composable
internal fun GlobalSixAxisPanel(
    profile: ScenarioProfileV2,
    enabled: Boolean,
    onChange: (ScenarioProfileV2) -> Unit,
) {
    val presetActive = profile.quality.preset != null && profile.quality.preset != ScenarioContractV2.PRESET_CUSTOM

    Text(text = "画质组合档", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    ChoiceChips(
        options = listOf(
            null to "不使用",
            "standard" to "标准",
            "sharp" to "锐利",
            "smooth" to "流畅",
            "saver" to "省电",
            ScenarioContractV2.PRESET_CUSTOM to "自定义",
        ),
        selected = profile.quality.preset,
        enabled = enabled,
        onSelect = { picked -> onChange(profile.copy(quality = profile.quality.copy(preset = picked))) },
    )
    if (presetActive) {
        Text(
            text = "组合档已展开刷新率、分辨率与动画速度，逐项自定义请选自定义",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    AxisDivider()
    RefreshRateEditor(profile = profile, enabled = enabled && !presetActive, onChange = onChange)

    AxisDivider()
    Text(text = "分辨率", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    ResolutionEditor(
        resolution = profile.display.resolution,
        enabled = enabled && !presetActive,
        inheritLabel = "不触碰",
        onChange = { next -> onChange(profile.copy(display = profile.display.copy(resolution = next))) },
    )

    AxisDivider()
    Text(text = "屏幕密度", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    ChoiceChips(
        options = listOf(null to "不触碰", "custom" to "自定义"),
        selected = if (profile.display.density == null) null else "custom",
        enabled = enabled,
        onSelect = { picked ->
            val density = if (picked == null) null else (profile.display.density ?: 400)
            onChange(profile.copy(display = profile.display.copy(density = density)))
        },
    )
    profile.display.density?.let { density ->
        SliderRow(
            title = "密度",
            value = density.toFloat(),
            range = ScenarioContractV2.DENSITY_MIN.toFloat()..ScenarioContractV2.DENSITY_MAX.toFloat(),
            steps = ScenarioContractV2.DENSITY_MAX - ScenarioContractV2.DENSITY_MIN - 1,
            valueLabel = "${density}dpi",
            enabled = enabled,
            onChange = { value -> onChange(profile.copy(display = profile.display.copy(density = value.toInt()))) },
        )
    }

    AxisDivider()
    Text(text = "动画速度", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    ChoiceChips(
        options = listOf(null to "不触碰") + ScenarioContractV2.ANIMATION_SCALES.map { scale ->
            ScenarioCommandsV2.animationTarget(scale) to "${ScenarioCommandsV2.animationTarget(scale)}x"
        },
        selected = profile.display.animationScale?.let { ScenarioCommandsV2.animationTarget(it) },
        enabled = enabled && !presetActive,
        onSelect = { picked ->
            onChange(profile.copy(display = profile.display.copy(animationScale = picked?.toFloatOrNull())))
        },
    )

    AxisDivider()
    Text(text = "亮度", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    ChoiceChips(
        options = listOf(null to "不触碰", "auto" to "自动亮度", "manual" to "手动"),
        selected = when (profile.display.brightness) {
            null -> null
            ScenarioBrightness.Auto -> "auto"
            is ScenarioBrightness.Manual -> "manual"
        },
        enabled = enabled,
        onSelect = { picked ->
            val next = when (picked) {
                null -> null
                "auto" -> ScenarioBrightness.Auto
                else -> (profile.display.brightness as? ScenarioBrightness.Manual) ?: ScenarioBrightness.Manual(128)
            }
            onChange(profile.copy(display = profile.display.copy(brightness = next)))
        },
    )
    (profile.display.brightness as? ScenarioBrightness.Manual)?.let { manual ->
        SliderRow(
            title = "亮度值",
            value = manual.value.toFloat(),
            range = ScenarioContractV2.BRIGHTNESS_MIN.toFloat()..ScenarioContractV2.BRIGHTNESS_MAX.toFloat(),
            steps = ScenarioContractV2.BRIGHTNESS_MAX - ScenarioContractV2.BRIGHTNESS_MIN - 1,
            valueLabel = "${manual.value}",
            enabled = enabled,
            onChange = { value ->
                onChange(profile.copy(display = profile.display.copy(brightness = ScenarioBrightness.Manual(value.toInt()))))
            },
        )
    }

    AxisDivider()
    Text(text = "后台缓存进程上限", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    val cache = profile.memory.cacheProcesses
    val cacheCustom = cache != null && cache != "default"
    ChoiceChips(
        options = listOf(null to "不触碰", "default" to "系统默认", "custom" to "自定义"),
        selected = when {
            cache == null -> null
            cacheCustom -> "custom"
            else -> "default"
        },
        enabled = enabled,
        onSelect = { picked ->
            val next = when (picked) {
                null -> null
                "default" -> "default"
                else -> cache?.takeIf { it != "default" } ?: "32"
            }
            onChange(profile.copy(memory = profile.memory.copy(cacheProcesses = next)))
        },
    )
    if (cacheCustom) {
        SliderRow(
            title = "缓存进程",
            value = (cache?.toIntOrNull() ?: 32).toFloat(),
            range = ScenarioContractV2.CACHE_MIN.toFloat()..ScenarioContractV2.CACHE_MAX.toFloat(),
            steps = ScenarioContractV2.CACHE_MAX - ScenarioContractV2.CACHE_MIN - 1,
            valueLabel = "$cache 个",
            enabled = enabled,
            onChange = { value -> onChange(profile.copy(memory = profile.memory.copy(cacheProcesses = value.toInt().toString()))) },
        )
    }
}

@Composable
private fun RefreshRateEditor(
    profile: ScenarioProfileV2,
    enabled: Boolean,
    onChange: (ScenarioProfileV2) -> Unit,
) {
    Text(text = "刷新率", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    val refresh = profile.display.refreshRate
    ChoiceChips(
        options = listOf(null to "不触碰", "auto" to "自适应", "fixed" to "固定", "range" to "区间"),
        selected = refresh?.mode,
        enabled = enabled,
        onSelect = { mode ->
            val next = when (mode) {
                null -> null
                "auto" -> ScenarioRefreshRateV2.auto()
                "fixed" -> ScenarioRefreshRateV2.fixed(refresh?.peakHz ?: 120)
                else -> ScenarioRefreshRateV2.range(refresh?.minHz ?: 60, refresh?.peakHz ?: 120)
            }
            onChange(profile.copy(display = profile.display.copy(refreshRate = next)))
        },
    )
    if (refresh != null && refresh.mode != ScenarioRefreshRateV2.MODE_AUTO) {
        val range = ScenarioContractV2.REFRESH_MIN_HZ.toFloat()..ScenarioContractV2.REFRESH_MAX_HZ.toFloat()
        val steps = ScenarioContractV2.REFRESH_MAX_HZ - ScenarioContractV2.REFRESH_MIN_HZ - 1
        SliderRow(
            title = "峰值 Hz",
            value = (refresh.peakHz ?: 120).toFloat(),
            range = range,
            steps = steps,
            valueLabel = "${refresh.peakHz ?: 120}Hz",
            enabled = enabled,
            onChange = { value ->
                val peak = value.toInt().coerceAtLeast(refresh.minHz ?: ScenarioContractV2.REFRESH_MIN_HZ)
                val next = if (refresh.mode == ScenarioRefreshRateV2.MODE_FIXED) refresh.copy(peakHz = peak, minHz = peak) else refresh.copy(peakHz = peak)
                onChange(profile.copy(display = profile.display.copy(refreshRate = next)))
            },
        )
        if (refresh.mode == ScenarioRefreshRateV2.MODE_RANGE) {
            SliderRow(
                title = "下限 Hz",
                value = (refresh.minHz ?: 60).toFloat(),
                range = range,
                steps = steps,
                valueLabel = "${refresh.minHz ?: 60}Hz",
                enabled = enabled,
                onChange = { value ->
                    val min = value.toInt().coerceAtMost(refresh.peakHz ?: ScenarioContractV2.REFRESH_MAX_HZ)
                    onChange(profile.copy(display = profile.display.copy(refreshRate = refresh.copy(minHz = min))))
                },
            )
        }
    }
    if (refresh != null) {
        Text(
            text = "读回是设置真值而非实际渲染帧率，面板不支持的 Hz 会被系统夹取",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 分辨率编辑（全局面板与单应用详情共用）：不触碰 / 物理分辨率 / 自定义宽高。 */
@Composable
internal fun ResolutionEditor(
    resolution: String?,
    enabled: Boolean,
    inheritLabel: String,
    onChange: (String?) -> Unit,
) {
    val custom = resolution != null && resolution != ScenarioContractV2.RESOLUTION_RESET
    ChoiceChips(
        options = listOf(null to inheritLabel, ScenarioContractV2.RESOLUTION_RESET to "物理分辨率", "custom" to "自定义"),
        selected = when {
            resolution == null -> null
            custom -> "custom"
            else -> resolution
        },
        enabled = enabled,
        onSelect = { picked ->
            val next = when (picked) {
                null -> null
                ScenarioContractV2.RESOLUTION_RESET -> ScenarioContractV2.RESOLUTION_RESET
                else -> resolution?.takeIf { it != ScenarioContractV2.RESOLUTION_RESET } ?: "1080x2400"
            }
            onChange(next)
        },
    )
    if (custom) {
        val size = ScenarioContractV2.parseResolutionToken(resolution ?: "") ?: (1080 to 2400)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AbyssOutlinedTextField(
                value = size.first.toString(),
                onValueChange = { text ->
                    text.toIntOrNull()?.let { width -> onChange("${width}x${size.second}") }
                },
                label = { Text(text = "宽", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                enabled = enabled,
            )
            AbyssOutlinedTextField(
                value = size.second.toString(),
                onValueChange = { text ->
                    text.toIntOrNull()?.let { height -> onChange("${size.first}x${height}") }
                },
                label = { Text(text = "高", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                enabled = enabled,
            )
        }
        Text(
            text = "下发前按物理分辨率校验面积与长宽比，越界拒收",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ── 单应用行 / 选择器 ─────────────────────────────────────────────────

@Composable
internal fun PerAppRow(
    entry: ScenarioPerAppV2,
    label: String,
    sessionActive: Boolean,
    enabled: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = if (entry.inherit) "继承全局" else "已自定义 ${ScenarioLabelsV2.customizedCount(entry)} 项",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (sessionActive) LabeledStatusChip(text = "会话覆写生效中", tone = ChipTone.OK)
        TextButton(enabled = enabled, onClick = onEdit) { Text("编辑", color = MaterialTheme.colorScheme.primary) }
        TextButton(enabled = enabled, onClick = onRemove) { Text("移除", color = MaterialTheme.colorScheme.primary) }
    }
}

@Composable
internal fun ProfilePickerDialog(
    profiles: List<ScenarioProfileV2>,
    selectedId: String,
    onPick: (ScenarioProfileV2) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "选择生效档位", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                profiles.forEach { profile ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = profile.title.ifBlank { profile.id },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = ScenarioLabelsV2.summary(profile),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (profile.id == selectedId) {
                            LabeledStatusChip(text = "生效中", tone = ChipTone.OK)
                        } else {
                            TextButton(onClick = { onPick(profile) }) { Text("使用", color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
internal fun AppPickerDialog(
    apps: List<InstalledAppInfo>?,
    excluded: Set<String>,
    onPick: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query, excluded) {
        apps.orEmpty()
            .filter { it.packageName !in excluded }
            .filter {
                query.isBlank() || it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
            }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "选择应用", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AbyssOutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(text = "搜索应用名或包名", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (apps == null) {
                    Text(text = "应用清单加载中", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        TextButton(onClick = { onPick(app) }) {
                            Column {
                                Text(text = app.label, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
