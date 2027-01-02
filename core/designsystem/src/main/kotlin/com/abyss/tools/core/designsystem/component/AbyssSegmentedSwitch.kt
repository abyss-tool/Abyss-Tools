package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import kotlin.math.floor
import kotlin.math.roundToInt

/*
 * UI-FORM-002 · 单选滑块切换（负责人 2027-01-02：「切换都改成滑块 UI」）。
 *
 * M3 `SingleChoiceSegmentedButtonRow` 是描边分段按钮（外框 + 端帽直角），全仓页签 /
 * 筛选切换都是这副样子。本组件改成主流「药丸轨道 + 滑动选中块」：
 *  - 轨道：主题形状的浅槽（surfaceContainerHigh + 细边），一行等宽分段；
 *  - 选中块：secondaryContainer 药丸，随选中项经 motionScheme.fastSpatialSpec 平移
 *    （减弱动效 / 动效总闸命中时直切），内半径 = 外半径 − 内距（光学嵌套圆角）；
 *  - 文案：labelLarge，颜色随选中态经 defaultEffectsSpec 渐变；语义 = 单选按钮组
 *    （selectable + Role.RadioButton + selectableGroup，与 M3 原组件同读法）。
 * HUD 态（§15 赛博直角、契约冻结）原样回落 M3 分段按钮 + HudSegmentedButton，外观零变化。
 */

/** 滑块切换的尺寸与间距令牌（测试与预览可直接引用）。 */
object AbyssSegmentedSwitchDefaults {
    /** 轨道最小高度（选中块 = 轨道 − 上下内距）。 */
    val TrackHeight: Dp = 40.dp

    /** 选中块与轨道边缘的内距。 */
    val TrackInset: Dp = 4.dp

    /** 分段内距（文案两侧；点击 / 波纹占满整段）。 */
    val ContentPadding = PaddingValues(horizontal = 8.dp)

    /** 轨道细边不透明度（outlineVariant 之上）。 */
    const val TrackBorderAlpha = 0.6f

    /**
     * 各段左缘（px，长度 = 段数 + 1，末项 = 总宽）：可用宽度整数等分，余数
     * 依次分给前几段（相差 ≤ 1px），总宽恰等于可用宽度——取整不产生累加误差。纯函数，单测钉死。
     */
    fun segmentLefts(widthPx: Int, count: Int): IntArray {
        if (count <= 0 || widthPx <= 0) return IntArray(0)
        val base = widthPx / count
        val remainder = widthPx % count
        return IntArray(count + 1) { i ->
            i * base + minOf(i, remainder)
        }
    }
}

/**
 * 单选滑块切换行。[items] 等宽排布，满足 [selected] 的段落显示滑动选中块（无匹配 = 不显示）；
 * [label] 收到条目与其选中态（文案色 / 字重由调用方决定，默认取组件给的
 * labelLarge + LocalContentColor）。[onSelect] 在点击分段时回调（与 M3 分段按钮同口径：
 * 点击已选中也回调）。
 */
@Composable
fun <T> AbyssSegmentedSwitchRow(
    items: List<T>,
    selected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: @Composable (item: T, selected: Boolean) -> Unit,
) {
    if (items.isEmpty()) return
    if (LocalHudTheme.current != null) {
        // HUD：外观契约冻结 —— 与迁移前逐项等价的 M3 分段按钮。
        SingleChoiceSegmentedButtonRow(modifier = modifier) {
            items.forEachIndexed { index, item ->
                HudSegmentedButton(
                    selected = selected(item),
                    onClick = { onSelect(item) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = items.size),
                    label = { label(item, selected(item)) },
                )
            }
        }
        return
    }
    val scheme = MaterialTheme.colorScheme
    val motionScheme = MaterialTheme.motionScheme
    val reduced = rememberReducedMotion()
    val count = items.size
    val index = items.indexOfFirst(selected)
    val hasSelection = index in items.indices
    val thumbIndex by animateFloatAsState(
        targetValue = if (hasSelection) index.toFloat() else 0f,
        animationSpec = if (reduced) snap() else motionScheme.fastSpatialSpec(),
        label = "segmented_switch_thumb_index",
    )
    val thumbAlpha by animateFloatAsState(
        targetValue = if (hasSelection) 1f else 0f,
        animationSpec = if (reduced) snap() else motionScheme.defaultEffectsSpec(),
        label = "segmented_switch_thumb_alpha",
    )
    val insetPx = with(LocalDensity.current) { AbyssSegmentedSwitchDefaults.TrackInset.toPx() }
    val trackMinPx = with(LocalDensity.current) { AbyssSegmentedSwitchDefaults.TrackHeight.toPx() }
    val trackShape = MaterialTheme.shapes.extraLarge
    val thumbColor = scheme.secondaryContainer
    val borderColor = scheme.outlineVariant.copy(alpha = AbyssSegmentedSwitchDefaults.TrackBorderAlpha)
    // 各段左缘由测量写入，绘制阶段直读（只重绘不重排）。
    var segmentLefts by remember { mutableStateOf(IntArray(0)) }
    Layout(
        content = {
            items.forEachIndexed { i, item ->
                val active = i == index
                val contentColor by animateColorAsState(
                    targetValue = if (active) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    animationSpec = if (reduced) snap() else motionScheme.defaultEffectsSpec(),
                    label = "segmented_switch_label_color",
                )
                Box(
                    modifier = Modifier
                        .clipToBounds()
                        .selectable(
                            selected = active,
                            onClick = { onSelect(item) },
                            role = Role.RadioButton,
                            enabled = enabled,
                        )
                        .padding(AbyssSegmentedSwitchDefaults.ContentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(
                        LocalTextStyle provides MaterialTheme.typography.labelLarge,
                        LocalContentColor provides contentColor,
                    ) {
                        label(item, active)
                    }
                }
            }
        },
        modifier = modifier
            .selectableGroup()
            .defaultMinSize(minHeight = AbyssSegmentedSwitchDefaults.TrackHeight)
            // 波纹 / 选中块 / 背景全部裁在轨道形状内（端段的矩形波纹不溢出药丸圆角）。
            .clip(trackShape)
            .background(color = scheme.surfaceContainerHigh, shape = trackShape)
            .border(BorderStroke(1.dp, borderColor), trackShape)
            .drawBehind {
                // 选中块：draw 阶段直读动画状态（零重组、零重排）；在相邻两段左缘之间插值，
                // 位置 = 前段左缘 + (索引小数) × 前段宽，跨不等宽段（相差 ≤1px）也无跳变。
                val lefts = segmentLefts
                if (lefts.size == count + 1 && size.height > 2f * insetPx) {
                    val i0 = floor(thumbIndex).toInt().coerceIn(0, count - 1)
                    val i1 = (i0 + 1).coerceAtMost(count - 1)
                    val x = lefts[i0] + (thumbIndex - i0) * (lefts[i1] - lefts[i0]).toFloat()
                    val width = lefts[i0 + 1] - lefts[i0]
                    val thumbHeight = size.height - 2f * insetPx
                    drawRoundRect(
                        color = thumbColor.copy(alpha = thumbColor.alpha * thumbAlpha),
                        topLeft = Offset(x + insetPx, insetPx),
                        size = Size(width - 2f * insetPx, thumbHeight),
                        cornerRadius = CornerRadius(thumbHeight / 2f, thumbHeight / 2f),
                    )
                }
            },
    ) { measurables, constraints ->
        val lefts: IntArray = if (constraints.hasBoundedWidth && constraints.maxWidth > 0) {
            AbyssSegmentedSwitchDefaults.segmentLefts(constraints.maxWidth, count)
        } else {
            // 无界宽度（父级按内容量）：等宽段 = 最宽一段。
            val raw = measurables.map { it.measure(Constraints()) }
            val slot = raw.maxOf { it.width }.coerceAtLeast(1)
            IntArray(count + 1) { i -> i * slot }
        }
        val widths = IntArray(count) { lefts[it + 1] - lefts[it] }
        val placeables = measurables.mapIndexed { i, m ->
            val w = widths[i].coerceAtLeast(1)
            m.measure(Constraints(minWidth = w, maxWidth = w))
        }
        val contentHeight = placeables.maxOf { it.height }
        val maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE
        val height = (contentHeight + 2f * insetPx).roundToInt()
            .coerceAtLeast(trackMinPx.roundToInt())
            .coerceIn(constraints.minHeight.coerceAtMost(maxHeight), maxHeight)
        val width = lefts[count]
        segmentLefts = lefts
        layout(width, height) {
            placeables.forEachIndexed { i, p ->
                p.place(lefts[i] + (widths[i] - p.width) / 2, (height - p.height) / 2)
            }
        }
    }
}
