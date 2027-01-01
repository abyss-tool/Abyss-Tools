package com.abyss.tools.feature.island

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.StatusChip
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 灵动岛设置页的配置卡：显示内容 / 手势动作 / 外观（含贴边半隐藏）/ 样张预览。
 * 所有写入都经 [onChange]（= IslandScreen 的 updatePrefs → 同源 SharedPreferences），
 * 运行中的悬浮球监听同源实时重绘。
 */

/** 「显示内容」卡：四种内容模式的单选 chips + 当前模式的数据来源说明。 */
@Composable
internal fun ContentModeCard(
    prefs: IslandPrefs,
    onChange: ((IslandPrefs) -> IslandPrefs) -> Unit,
) {
    IslandCard {
        IslandCardTitle("显示内容")
        Spacer(Modifier.size(10.dp))
        OptionChipRow(
            options = BallContent.entries,
            selected = { it == prefs.contentMode },
            label = { it.label },
            onSelect = { mode -> onChange { it.copy(contentMode = mode) } },
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = when (prefs.contentMode) {
                BallContent.NET_SPEED -> "每秒采样系统流量统计，按真实时间差折算"
                BallContent.BATTERY -> "取自系统电池广播（非估算）"
                BallContent.TIME -> "分钟级刷新的系统时间"
                BallContent.MEDIA -> "当前媒体会话歌名，需通知访问权限"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 「手势」卡：单击 / 双击 / 长按三行，各用 chips 从 [BallAction] 选择。 */
@Composable
internal fun GestureCard(
    prefs: IslandPrefs,
    onChange: ((IslandPrefs) -> IslandPrefs) -> Unit,
) {
    IslandCard {
        IslandCardTitle("手势")
        Spacer(Modifier.size(10.dp))
        ActionPickerRow(
            title = "单击",
            detail = "轻触球体（延迟 0.3 秒确认，以便识别双击）",
            selected = prefs.tapAction,
            onSelect = { action -> onChange { it.copy(tapAction = action) } },
        )
        Spacer(Modifier.size(12.dp))
        ActionPickerRow(
            title = "双击",
            detail = "快速连触两次",
            selected = prefs.doubleTapAction,
            onSelect = { action -> onChange { it.copy(doubleTapAction = action) } },
        )
        Spacer(Modifier.size(12.dp))
        ActionPickerRow(
            title = "长按",
            detail = "按住 0.5 秒",
            selected = prefs.longPressAction,
            onSelect = { action -> onChange { it.copy(longPressAction = action) } },
        )
    }
}

/** 「外观」卡：球大小 / 透明度 / 主题色 + 贴边半隐藏开关。 */
@Composable
internal fun AppearanceCard(
    prefs: IslandPrefs,
    onChange: ((IslandPrefs) -> IslandPrefs) -> Unit,
) {
    IslandCard {
        IslandCardTitle("外观")
        Spacer(Modifier.size(10.dp))

        // 球大小（44–72dp，2dp 一档）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "球大小",
                style = MaterialTheme.typography.bodyMedium,
                // N-UI-002 FR-003：行主文本显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${prefs.ballSizeDp} dp",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = prefs.ballSizeDp.toFloat(),
            onValueChange = { raw ->
                onChange {
                    it.copy(
                        ballSizeDp = raw.roundToInt()
                            .coerceIn(IslandPrefs.SIZE_MIN_DP, IslandPrefs.SIZE_MAX_DP),
                    )
                }
            },
            valueRange = IslandPrefs.SIZE_MIN_DP.toFloat()..IslandPrefs.SIZE_MAX_DP.toFloat(),
            steps = 13,
        )
        Spacer(Modifier.size(8.dp))

        // 透明度（50%–100%，5% 一档）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "透明度",
                style = MaterialTheme.typography.bodyMedium,
                // N-UI-002 FR-003：行主文本显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(prefs.ballAlpha * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = prefs.ballAlpha,
            onValueChange = { raw ->
                onChange {
                    it.copy(ballAlpha = ((raw * 100).roundToInt() / 100f)
                        .coerceIn(IslandPrefs.ALPHA_MIN, IslandPrefs.ALPHA_MAX))
                }
            },
            valueRange = IslandPrefs.ALPHA_MIN..IslandPrefs.ALPHA_MAX,
            steps = 9,
        )
        Spacer(Modifier.size(8.dp))

        // 主题色（预设 4 色，避开蓝紫）
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IslandColorPreset.entries.forEach { preset ->
                val selected = prefs.ballColor == preset
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.medium)
                        .clickable {
                            onChange { it.copy(ballColor = preset) }
                        }
                        .padding(4.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(preset.color)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = CircleShape,
                            ),
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = preset.label,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Spacer(Modifier.size(12.dp))

        // 贴边半隐藏：松手吸边时滑出屏幕一半，触摸恢复
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "贴边半隐藏",
                    style = MaterialTheme.typography.bodyMedium,
                    // N-UI-002 FR-003：行主文本显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "吸边后滑出一半，触摸球体即恢复",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = prefs.edgeHide,
                onCheckedChange = { want -> onChange { it.copy(edgeHide = want) } },
            )
        }
        Spacer(Modifier.size(4.dp))
        Text(
            text = "改动即时生效（运行中的悬浮球实时重绘）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 「预览」卡：用真实的 [FloatingBall] / [IslandPanel] composable 渲染样张
 * （跟随上方选中的内容模式 / 大小 / 配色）。数据为固定样张，已标注。
 */
@Composable
internal fun PreviewCard(prefs: IslandPrefs) {
    IslandCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IslandCardTitle(
                text = "预览",
                modifier = Modifier.weight(1f),
            )
            StatusChip(text = "样张", tone = ChipTone.NEUTRAL)
        }
        Spacer(Modifier.size(4.dp))
        Text(
            text = "以下为样张数据，运行中的悬浮球为系统实时读数",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.size(12.dp))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            FloatingBall(
                prefs = prefs,
                battery = PREVIEW_BATTERY,
                timeText = PREVIEW_TIME,
                net = PREVIEW_NET,
                media = PREVIEW_MEDIA,
            )
        }
        Spacer(Modifier.size(14.dp))
        IslandPanel(
            timeText = PREVIEW_TIME,
            battery = PREVIEW_BATTERY,
            net = PREVIEW_NET,
            media = PREVIEW_MEDIA,
            listenerConnected = true,
            toast = IslandToast(
                appLabel = "示例应用（样张）",
                title = "示例通知标题",
                text = "这是一条通知摘要样张，仅用于预览面板样式",
                key = "preview",
            ),
            // 样张：按钮不接线任何真实动作
            onOpenApp = {},
            onHideBall = {},
            onCollapse = {},
            onPrevious = {},
            onTogglePlayPause = {},
            onNext = {},
        )
    }
}

// ── 卡内小组件 ────────────────────────────────────────────────────────────

/** 单选 chips 行（FilterChip 为托管容器，label 取色由组件供给）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> OptionChipRow(
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = selected(option),
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
            )
        }
    }
}

/** 手势行：标题 + 一句说明 + 动作 chips。 */
@Composable
private fun ActionPickerRow(
    title: String,
    detail: String,
    selected: BallAction,
    onSelect: (BallAction) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：手势名显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
    Spacer(Modifier.size(6.dp))
    OptionChipRow(
        options = BallAction.entries,
        selected = { it == selected },
        label = { it.label },
        onSelect = onSelect,
    )
}

// ── 样张数据（固定值，仅预览卡使用；运行中的悬浮球永远显示真实读数）──────────

private val PREVIEW_TIME = "12:34"
private val PREVIEW_BATTERY = BatteryInfo(percent = 82, charging = true)
private val PREVIEW_MEDIA = MediaNow(
    title = "晴天（样张）",
    artist = "周杰伦",
    isPlaying = true,
    hasNext = true,
    hasPrevious = true,
)

/** 样张网速：下行 1.2 MB/s、上行 30 KB/s，迷你图用一条正弦波模拟 60 秒历史。 */
private val PREVIEW_NET: NetUiState = NetUiState.Ready(
    rate = RateSample(rxBytesPerSec = 1_258_291, txBytesPerSec = 30_720),
    history = (0 until NetSpeedTracker.HISTORY_MAX).map { i ->
        val wave = (sin(i / 6.0) * 0.5 + 0.5).toFloat()
        RateSample(
            rxBytesPerSec = (wave * 1_600_000f).toLong(),
            txBytesPerSec = (wave * 60_000f).toLong(),
        )
    },
)
