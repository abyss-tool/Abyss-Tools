package com.abyss.tools.feature.island

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssIcons

/**
 * 快捷面板（球点击展开 / 页内预览共用）。
 *
 * 自上而下：状态行（时间 · 网速 · 电量）→ 媒体卡（有会话时；三个按钮经
 * [MediaNowBus] 透传到播放器）→ 通知摘要（有新通知时短暂显示）→ 网速迷你图
 * （最近 60 个采样，Canvas 自绘）→ 快捷动作。全部读数来自真实 API，无估算。
 *
 * 诚实边界：无 shell 通道，面板只做展示 / 跳转类动作，不承诺任何系统级修改。
 */
@Composable
internal fun IslandPanel(
    timeText: String,
    battery: BatteryInfo,
    net: NetUiState,
    media: MediaNow?,
    /** 通知监听是否已连接：未连接（未授权）时媒体位显示授权提示而非空白。 */
    listenerConnected: Boolean,
    toast: IslandToast?,
    onOpenApp: () -> Unit,
    onHideBall: () -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    // 媒体控制默认透传到播放器；页内预览传入空实现（样张不驱动真实播放器）
    onPrevious: () -> Unit = { MediaNowBus.previous() },
    onTogglePlayPause: () -> Unit = { MediaNowBus.togglePlayPause() },
    onNext: () -> Unit = { MediaNowBus.next() },
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = PANEL_SURFACE_ALPHA))
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    shape = MaterialTheme.shapes.large,
                )
                .padding(16.dp),
        ) {
            PanelStatusRow(timeText = timeText, battery = battery, net = net)
            if (media != null) {
                Spacer(Modifier.size(12.dp))
                MediaCard(
                    media = media,
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                )
            } else if (!listenerConnected) {
                Spacer(Modifier.size(10.dp))
                Text(
                    text = "媒体控制需在系统「通知访问」授权",
                    style = MaterialTheme.typography.labelMedium,
                    // N-UI-002 FR-003：授权提示显式取色（onSurfaceVariant）
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (toast != null) {
                Spacer(Modifier.size(12.dp))
                ToastRow(toast)
            }
            Spacer(Modifier.size(12.dp))
            NetSpeedChart(net)
            Spacer(Modifier.size(14.dp))
            // 快捷动作（诚实边界：无 shell 通道，不做 dumpsys battery reset 这类
            // 系统级动作 —— 面板只保留展示 / 跳转类操作）
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onOpenApp,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "打开深渊工具")
                }
                OutlinedButton(
                    onClick = onHideBall,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "隐藏悬浮球")
                }
            }
            Spacer(Modifier.size(10.dp))
            Text(
                text = "深渊工具 · 灵动岛",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        // 收起：右上角关闭键（叠在状态行右侧预留区内）
        IconButton(
            onClick = onCollapse,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "收起面板",
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 状态行：HH:mm + 上下行网速 + 真实电量读数（充电态点亮）。 */
@Composable
private fun PanelStatusRow(timeText: String, battery: BatteryInfo, net: NetUiState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：时间大字显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(10.dp))
        Column {
            val down: String
            val up: String
            when (net) {
                NetUiState.Sampling -> {
                    down = RateSample.DOWN_PREFIX + "--"
                    up = RateSample.UP_PREFIX + "--"
                }

                NetUiState.Unsupported -> {
                    down = "网速不可用"
                    up = ""
                }

                is NetUiState.Ready -> {
                    down = RateSample.DOWN_PREFIX + NetSpeedTracker.formatRate(net.rate.rxBytesPerSec)
                    up = RateSample.UP_PREFIX + NetSpeedTracker.formatRate(net.rate.txBytesPerSec)
                }
            }
            Text(
                text = down,
                style = MaterialTheme.typography.labelMedium,
                // N-UI-002 FR-003：网速读数显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (up.isNotEmpty()) {
                Text(
                    text = up,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        BatteryIndicator(
            levelPercent = battery.percent,
            charging = battery.charging,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(width = 26.dp, height = 14.dp),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = if (battery.percent >= 0) "${battery.percent}%" else "--%",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：电量大字显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        // 右上角关闭键的预留区
        Spacer(Modifier.size(CLOSE_RESERVE_DP.dp))
    }
}

/** 媒体卡：歌名 / 歌手 + 上一曲 / 播放暂停 / 下一曲（经 MediaNowBus 透传播放器）。 */
@Composable
private fun MediaCard(
    media: MediaNow,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = AbyssIcons.icon(if (media.isPlaying) "pause" else "play"),
                contentDescription = if (media.isPlaying) "播放中" else "已暂停",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = media.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：歌名显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                media.artist?.let { artist ->
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.size(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconButton(
                onClick = onPrevious,
                enabled = media.hasPrevious,
            ) {
                SkipGlyph(forward = false, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.size(24.dp))
            FilledTonalButton(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = AbyssIcons.icon(if (media.isPlaying) "pause" else "play"),
                    contentDescription = if (media.isPlaying) "暂停" else "播放",
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.size(24.dp))
            IconButton(
                onClick = onNext,
                enabled = media.hasNext,
            ) {
                SkipGlyph(forward = true, modifier = Modifier.size(24.dp))
            }
        }
    }
}

/**
 * 上一曲 / 下一曲图标：material-icons-core 不含 Skip 系列（扩展包才有），
 * 与电池同一裁决 —— Canvas 自绘「三角 + 竖线」的跳转符号，零新增依赖。
 * 颜色跟随所在按钮的 LocalContentColor（禁用态自动变淡）。
 */
@Composable
private fun SkipGlyph(forward: Boolean, modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val dir = if (forward) 1f else -1f
        val barW = w * 0.12f
        val barX = if (forward) w * 0.76f else w * 0.12f
        drawRect(
            color = color,
            topLeft = Offset(barX, h * 0.22f),
            size = Size(barW, h * 0.56f),
        )
        val cx = w * 0.5f
        val triangle = Path().apply {
            moveTo(cx + dir * w * 0.28f, h * 0.5f)
            lineTo(cx - dir * w * 0.24f, h * 0.22f)
            lineTo(cx - dir * w * 0.24f, h * 0.78f)
            close()
        }
        drawPath(path = triangle, color = color)
    }
}

/** 通知摘要：应用名 + 标题 + 正文（各限行省略），5 秒后由监听服务自动清空。 */
@Composable
private fun ToastRow(toast: IslandToast) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.size(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = toast.appLabel,
                style = MaterialTheme.typography.labelMedium,
                // N-UI-002 FR-003：通知应用名显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            toast.title?.let { title ->
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            toast.text?.let { body ->
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 网速迷你图：最近 [NetSpeedTracker.HISTORY_MAX] 个采样的双序列柱状图
 * （下行 = primary，上行 = tertiary），每格左下行右上行，最新采样在最右。
 * 三态诚实：采样中 / 不支持 / 有数据。
 */
@Composable
private fun NetSpeedChart(net: NetUiState) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // N-UI-002 FR-003：图表标题显式取色（onSurfaceVariant）
            Text(
                text = "网速 · 最近 60 秒",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "↓ 下载",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = "↑ 上传",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        Spacer(Modifier.size(6.dp))
        when (net) {
            NetUiState.Sampling -> ChartPlaceholder("采样中…")
            NetUiState.Unsupported -> ChartPlaceholder("此设备不支持网速统计")
            is NetUiState.Ready -> {
                val history = net.history
                if (history.isEmpty()) {
                    ChartPlaceholder("采样中…")
                } else {
                    val rxColor = MaterialTheme.colorScheme.primary
                    val txColor = MaterialTheme.colorScheme.tertiary
                    val baseline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    Canvas(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                        drawLine(
                            color = baseline,
                            start = Offset(0f, size.height - 1f),
                            end = Offset(size.width, size.height - 1f),
                            strokeWidth = 1f,
                        )
                        val slots = NetSpeedTracker.HISTORY_MAX
                        val slot = size.width / slots
                        val barW = slot * 0.38f
                        val chartH = size.height - 2f
                        // 纵轴刻度：取历史最大值；全为 0 时给 1 KB/s 底噪，避免除零
                        val peak = history.maxOf { maxOf(it.rxBytesPerSec, it.txBytesPerSec) }
                            .coerceAtLeast(MIN_CHART_SCALE_BYTES_PER_SEC)
                            .toFloat()
                        val offset = slots - history.size
                        history.forEachIndexed { index, sample ->
                            val left = (offset + index) * slot
                            val rxH = chartH * (sample.rxBytesPerSec / peak)
                            val txH = chartH * (sample.txBytesPerSec / peak)
                            drawRect(
                                color = rxColor,
                                topLeft = Offset(left, size.height - 1f - rxH),
                                size = Size(barW, rxH),
                            )
                            drawRect(
                                color = txColor,
                                topLeft = Offset(left + barW, size.height - 1f - txH),
                                size = Size(barW, txH),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartPlaceholder(text: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 面板表面不透明度（overlay 上略透一点底，仍保证文字可读）。 */
private const val PANEL_SURFACE_ALPHA = 0.97f

/** 状态行右侧为关闭键预留的宽度（IconButton 40dp，叠放在右上角）。 */
private const val CLOSE_RESERVE_DP = 24

/** 迷你图纵轴下限（字节 / 秒）：历史全 0 时柱高为 0，但刻度不为 0。 */
private const val MIN_CHART_SCALE_BYTES_PER_SEC = 1024L
