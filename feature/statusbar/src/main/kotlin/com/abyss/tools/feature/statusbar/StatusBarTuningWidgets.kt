package com.abyss.tools.feature.statusbar

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.entranceStagger
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.statusbar.BarContentBuilder
import com.abyss.tools.core.statusbar.LrcFile
import com.abyss.tools.core.statusbar.OverlapDecision
import com.abyss.tools.core.statusbar.StatusBarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 页头（与灵动岛功能页同构：返回键 + 标题 + 右舷 HUD 手性）。 */
@Composable
internal fun StatusBarHeader(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = "状态栏调整",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (backOnEnd) {
            // 右舷态箭头指向右舷（与灵动岛页头同款）；Row 宿主键不挂 hudRightHand（N-UI-008 §24）
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

/**
 * 应用内实时条（IN_APP_BAR 显示面，兼作预览）：与覆盖层**同一渲染器** [BarRenderer]，
 * 杜绝「预览与真机不一致」。自带一份采样（引擎关着也能看效果）。
 * 跑马灯只在文字确实超宽时逐帧驱动（[BarRenderer.isMarqueeActive]）。
 */
@Composable
internal fun InAppStatusBar(
    contract: StatusBarContract,
    feeds: BarFeeds,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val snapshot by feeds.snapshot.collectAsState()
    val playing by LyricsBus.now.collectAsState()
    val lrc by produceLrc(context, contract)
    val cursor = remember { MarqueeCursor() }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var frameNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val metrics = remember(density.density, density.fontScale) {
        BarMetrics(density.density, density.density * density.fontScale)
    }

    // 在线歌词的结果不是 Compose 状态：跟着每秒一次的快照重算即可拿到最新结果
    val line = remember(lrc, playing, snapshot, contract) {
        LyricsResolver.resolve(contract.lyrics, lrc, playing, OnlineLyricsStore.current(playing))
    }
    val content = remember(contract, snapshot, line, playing) {
        BarContentBuilder.build(
            contract,
            snapshot.copy(lyric = line?.text, lyricPlaying = line != null && playing?.playing == true),
        )
    }
    val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val themeInk = MaterialTheme.colorScheme.onSurface.toArgb()
    val colors = remember(contract, night, themeInk) { BarColors.resolve(contract, night, themeInk) }
    val reduceMotion = contract.tokens.motion.followReduceMotion && StatusBarOverlayService.isReduceMotionPreferred(context)
    val widthPx = boxSize.width.toFloat()
    val heightPx = boxSize.height.toFloat()
    // 应用内条不在状态栏区域：没有占用区与禁区，拿一份「无占用区」裁决走与覆盖层
    // 相同的渲染入口（N-SBAR-002：渲染器只认裁决，不直接读契约开关）
    val decision = remember(contract) { OverlapDecision.unrestricted(contract) }
    val marqueeActive = remember(content, contract, boxSize, reduceMotion, metrics, decision) {
        boxSize != IntSize.Zero &&
            BarRenderer.isMarqueeActive(widthPx, heightPx, metrics, contract, content, decision, reduceMotion)
    }
    // 冒号闪烁与时钟开关 / 冒号开关 / 裁决有关，与瞬时读数无关
    val blinkActive = remember(contract, content, boxSize, reduceMotion, metrics, decision) {
        boxSize != IntSize.Zero &&
            BarRenderer.isColonBlinkActive(widthPx, heightPx, metrics, contract, content, decision, reduceMotion)
    }
    // 只有需要滚动或冒号闪烁才逐帧重绘；其余情况零帧开销
    LaunchedEffect(marqueeActive, blinkActive) {
        while (marqueeActive || blinkActive) {
            withFrameNanos { frameNow = it / 1_000_000L }
        }
    }

    val barHeight = contract.tokens.barHeightDp.dp
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .onSizeChanged { boxSize = it }
            .clip(MaterialTheme.shapes.small),
    ) {
        BarRenderer.draw(
            canvas = drawContext.canvas.nativeCanvas,
            width = size.width,
            height = size.height,
            metrics = metrics,
            contract = contract,
            content = content,
            decision = decision,
            colors = colors,
            nowMs = frameNow,
            cursor = cursor,
            reduceMotion = reduceMotion,
        )
    }
}

/** 歌词读取（最多 1 MiB + 解析）放 IO 线程；指纹变了才重读。 */
/** 由契约读回已导入的本地歌词（IO 线程；文件指纹变了才重读）。 */
@Composable
internal fun produceLrc(context: Context, contract: StatusBarContract) =
    produceState<LrcFile?>(
        initialValue = null,
        key1 = contract.lyrics.localFileSha256,
        key2 = contract.lyrics.localFileName,
        key3 = contract.lyrics.maxChars,
    ) {
        value = withContext(Dispatchers.IO) { LyricsStore.load(context, contract) }
    }

/** 分区卡：标题 + 可选尾部 + 内容。 */
@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    AbyssCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            trailing?.invoke()
        }
        Spacer(Modifier.size(4.dp))
        content()
    }
}

/** 单选 / 多选通用小组件行（FilterChip 为托管容器，label 取色由组件供给）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipRow(
    options: List<T>,
    selected: (T) -> Boolean,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: (T) -> Boolean = { true },
) {
    FlowRow(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = selected(option),
                enabled = enabled(option),
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
            )
        }
    }
}

/** 开关行（标题 + 说明 + Switch）。 */
@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** 滑杆行：拖动期间只改本地值（不落盘），松手才提交（一次写一份契约）。 */
@Composable
internal fun SliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onCommit(local) },
            valueRange = range.start..range.endInclusive,
            steps = steps,
        )
    }
}

/** 状态说明（小字 + 语义色）。 */
@Composable
internal fun NoteText(text: String, tone: ChipTone = ChipTone.NEUTRAL, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = tone.content,
        modifier = modifier.padding(top = 2.dp),
    )
}

/** 键值行（标签 + 值，右侧可挂状态章）。 */
@Composable
internal fun ValueRow(label: String, value: String, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (trailing != null) {
            Spacer(Modifier.size(8.dp))
            trailing()
        }
    }
}

/** 提示块（语义色底；用于授权引导 / 配置被拒 / 诚实边界声明）。 */
@Composable
internal fun InlineNotice(title: String, body: String, tone: ChipTone, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(tone.container)
            .padding(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = tone.content,
        )
        Spacer(Modifier.size(4.dp))
        Text(text = body, style = MaterialTheme.typography.bodySmall, color = tone.content)
    }
}

private val GRID_GAP = 12.dp

/**
 * 双列网格：一行两张等宽等高的卡片，间距 12dp；奇数张时最后一张仍占半宽
 * （与仪表盘快捷工具的双列同一口径）。入场按位置错开。
 */
@Composable
internal fun <T> TwoColumnGrid(
    items: List<T>,
    startIndex: Int = 0,
    content: @Composable (item: T, modifier: Modifier, index: Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(GRID_GAP)) {
        items.chunked(2).forEachIndexed { row, pair ->
            val leading = startIndex + row * 2
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(GRID_GAP),
            ) {
                pair.forEachIndexed { column, item ->
                    val index = leading + column
                    content(item, Modifier.weight(1f).fillMaxHeight().entranceStagger(index), index)
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * 网格卡片：标题 + 一句话现状，右侧可挂开关；整张卡片可点，点开是详情弹层。
 * 开启着的卡片换一档容器色，扫一眼就能看出哪些在用。
 */
@Composable
internal fun StatusTile(
    title: String,
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.large
    val active = checked == true
    val iconTone = if (active) ChipTone.OK else ChipTone.NEUTRAL
    AbyssCard(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        containerRole = if (active) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
        contentPadding = AbyssSpacing.M,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTone.content,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (checked != null && onCheckedChange != null) {
                Spacer(Modifier.size(8.dp))
                Switch(checked = checked, onCheckedChange = onCheckedChange)
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 详情弹层（M3 底部弹层）：网格卡片点开后的配置都在这里，内容可滚动。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatusDetailSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
            content()
        }
    }
}
