package com.abyss.tools.core.designsystem.glass

/*
 * LG-NAV-002 · 液态玻璃导航栏实验版 —— 栏本体。
 * 令牌 / 链接见 LiquidGlassNav.kt，光学见 LiquidOptics.kt，动效见 LiquidDropMotion.kt。
 *
 * 层结构（z 序自下而上）：
 *  ① 容器：主流清玻璃控制条（容器外观档决定形状 / 边距 / 模糊）；
 *  ② 液滴：背景折射 + 亮边 + 主题色薄膜（液滴外观档），位置 / 宽度 / 挤压在
 *     layout 与 graphicsLayer 阶段直读运动状态（零重组）；
 *  ②' 图标透镜：HazeInput.Content 玻璃节点 —— 内容 = 字形副本（与底行逐像素同位、
 *     按液滴中心放大），被折射环带折弯并叠上细亮边与左上打光；底行在液滴
 *     胶囊内裁空（clipPath Difference）避免重影 → 液滴经过的图标被「透镜化」；
 *  ③ 字形行：图标 + 标签零位移（Role.Tab 语义 / 点按在这里），透镜开启时液滴
 *     范围内不绘制（由 ②' 承担）。
 *
 * 交互契约不变：槽位几何、拖动 → 画布连续平移（AbyssNavPagerSync）、点按 →
 * animateScrollToPage 全部沿用已实证的接线，1 槽 = 1 页基准不变；液滴位置源 =
 * 同步器的连续位置（pagerPosition），动效是实验栏自己的双质点弹簧。
 * 渲染安全模式（玻璃总闸关闭）下整栏实底（无透镜、无裁空）。
 */

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.abyssCrossfadeColor
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.glass.GlassReducedMotionPolicy
import dev.chrisbanes.haze.glass.GlassTransformPivot
import dev.chrisbanes.haze.glass.hazeGlass
import kotlin.math.roundToInt

/** 图标透镜里字形副本的提亮比例（光穿过的观感）。 */
private const val ECHO_BRIGHTEN = 0.18f

@Composable
internal fun AbyssLiquidGlassBar(
    link: LiquidGlassNavLink,
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier,
    pagerSync: AbyssNavPagerSync?,
) {
    val reducedMotion = rememberReducedMotion()
    val render = resolveLiquidNavRenderMode(link.glassEnabled)
    val glass = render == LiquidNavRenderMode.GLASS
    val colorScheme = MaterialTheme.colorScheme
    // 明暗取 App 主题底色而非系统 uiMode：应用内深浅档可独立于系统。
    val dark = colorScheme.background.luminance() < 0.5f
    val surface = colorScheme.surface
    val solidSurface = resolveLiquidSolidSurface(surface)
    val container = link.containerSpec
    val drop = link.dropSpec
    val shellStyle = remember(dark, surface, container) {
        resolveLiquidShellStyle(dark, container, surface, solidSurface)
    }
    val motionScheme = MaterialTheme.motionScheme
    val pressTo = remember(motionScheme) { motionScheme.fastEffectsSpec<Float>() }
    val pressFrom = remember(motionScheme) { motionScheme.defaultEffectsSpec<Float>() }
    val lensFallback = remember(surface) { surface.copy(alpha = LiquidGlassTokens.LensFallbackAlpha) }
    val dropStyle = remember(dark, colorScheme.primary, drop, pressTo, pressFrom, lensFallback) {
        resolveLiquidDropStyle(dark, drop, colorScheme.primary, lensFallback, pressTo, pressFrom)
    }
    val iconLensStyle = remember(drop) { resolveLiquidIconLensStyle(drop) }
    val solidLens = remember(colorScheme.secondaryContainer) {
        resolveLiquidSolidLens(colorScheme.secondaryContainer)
    }
    val motionPolicy = if (reducedMotion) GlassReducedMotionPolicy.Reduced else GlassReducedMotionPolicy.System
    val lensing = glass && link.iconLens
    // LG-NAV-003：触碰弹性倍率 / 标签模式 / 换页触感反馈。
    val impactGain = drop.impactGain
    val showLabels = link.labelMode == LiquidNavLabelMode.ICON_LABEL
    val haptics = LocalHapticFeedback.current
    var hapticIndex by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) {
        if (hapticIndex != selectedIndex) {
            hapticIndex = selectedIndex
            if (link.haptics) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    val count = items.size.coerceAtLeast(1)
    val motion = rememberLiquidDropMotion(selectedIndex.coerceIn(0, count - 1), count, drop, reducedMotion)

    // 位置源：画布连续位置流（有同步器）/ 外部选中索引（独立管线，如预览）。
    if (pagerSync != null) {
        LaunchedEffect(pagerSync, motion) {
            snapshotFlow { pagerSync.pagerPosition.value }.collect { motion.follow(it) }
        }
    } else {
        LaunchedEffect(motion, selectedIndex) {
            motion.follow(selectedIndex.coerceIn(0, count - 1).toFloat())
        }
    }

    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val density = LocalDensity.current

    var barSizePx by remember { mutableStateOf(IntSize.Zero) }
    val barWidthPx = barSizePx.width
    val barHeightPx = barSizePx.height
    val padPx = with(density) { LiquidGlassTokens.BarHorizontalPadding.toPx() }
    val spacingPx = with(density) { LiquidGlassTokens.SlotSpacing.toPx() }
    val slotWidthPx = if (barWidthPx > 0) {
        ((barWidthPx - 2f * padPx - spacingPx * (count - 1)) / count).coerceAtLeast(1f)
    } else {
        0f
    }
    val stridePx = slotWidthPx + spacingPx
    val strideOverSlot = if (slotWidthPx > 0f) stridePx / slotWidthPx else 1f
    val dropHeightPx = with(density) { drop.height.toPx() }
    val shellHeightPx = with(density) { container.height.toPx() }
    // 容器中心在栏盒内的纵坐标（贴底坞底对齐，其余垂直居中）—— 液滴随容器。
    val shellCentrePx = if (container.alignBottom) barHeightPx - shellHeightPx / 2f else barHeightPx / 2f
    // 字形行框架（= 容器高度 × 对齐）在栏盒内的上缘 / 高度：透镜放大锚点的纵向基准。
    val frameHeightPx = shellHeightPx
    val frameTopPx = if (container.alignBottom) barHeightPx - frameHeightPx else (barHeightPx - frameHeightPx) / 2f

    // 槽宽上报（1 槽 = 1 页的归一基准）。
    if (pagerSync != null) {
        LaunchedEffect(pagerSync, stridePx) {
            pagerSync.onBarStrideMeasured(stridePx)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(LiquidGlassTokens.BoxHeight)
            .onGloballyPositioned { barSizePx = it.size }
            .pointerInput(items.size, motion, stridePx, pagerSync) {
                if (pagerSync != null) {
                    // 画布管线：手势 → 画布连续平移；液滴由画布位置流驱动。
                    detectHorizontalDragGestures(
                        onDragStart = { pagerSync.onBarDragStart() },
                        onDragEnd = { pagerSync.onBarDragEnd() },
                        onDragCancel = { pagerSync.onBarDragCancel() },
                    ) { change, dragAmount ->
                        change.consume()
                        if (stridePx > 0f) {
                            pagerSync.onBarDragDelta(
                                dragAmountPx = dragAmount,
                                positionXPx = change.position.x,
                                timeMs = change.uptimeMillis,
                            )
                        }
                    }
                } else {
                    // 独立管线（未挂画布，如预览）：拖动拉动液滴，松手吸附后提交路由。
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val target = motion.endDrag()
                            if (target != currentSelectedIndex) currentOnSelect(target)
                        },
                        onDragCancel = { motion.cancelDrag() },
                    ) { change, dragAmount ->
                        change.consume()
                        if (stridePx > 0f) {
                            motion.dragBy(dragAmount / stridePx)
                        }
                    }
                }
            },
    ) {
        // ① 容器：玻璃档由 Haze 材质绘制（边缘 = 折射环带 + 细亮边，无描边），实底档为实色面。
        val shellShape = container.shape
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(container.height)
                .shadow(container.shadowElevationDp, shape = shellShape, clip = false)
                .then(
                    if (glass) {
                        Modifier.hazeGlass(
                            input = link.input,
                            style = shellStyle,
                            interactionReducedMotionPolicy = motionPolicy,
                        )
                    } else {
                        Modifier.background(solidSurface, shellShape)
                    },
                )
                .align(if (container.alignBottom) Alignment.BottomCenter else Alignment.Center),
        )

        // 槽位交互源：液滴的按压响应挂在「当前选中槽」的交互源上。
        val interactions = remember(count) { List(count) { MutableInteractionSource() } }
        val safeIndex = selectedIndex.coerceIn(0, count - 1)
        val selectedInteraction = interactions[safeIndex]

        if (barWidthPx > 0 && barHeightPx > 0) {
            // ② 液滴：位置 / 宽度在 layout 阶段解析，拉伸变薄 + 触碰冲量在 graphicsLayer。
            Box(
                modifier = Modifier
                    .dropPlacement(motion, padPx, slotWidthPx, stridePx, dropHeightPx, shellCentrePx, strideOverSlot, impactGain)
                    .then(
                        if (glass) {
                            Modifier.hazeGlass(
                                input = link.input,
                                style = dropStyle,
                                interactionSource = selectedInteraction,
                                interactionTransformPivot = GlassTransformPivot.Center,
                                interactionReducedMotionPolicy = motionPolicy,
                            )
                        } else {
                            Modifier.background(solidLens, LiquidCapsuleShape)
                        },
                    ),
            )

            // ②' 图标透镜：字形副本 + HazeInput.Content 折射 + 细亮边 + 打光（触碰冲量时打光增强）。
            if (lensing) {
                Box(
                    modifier = Modifier
                        .dropPlacement(motion, padPx, slotWidthPx, stridePx, dropHeightPx, shellCentrePx, strideOverSlot, impactGain)
                        .drawWithContent {
                            drawContent()
                            drawDropKeyLight(impact = motion.impact, dark = dark, gain = impactGain)
                        }
                        // 副本是整栏尺寸的图层（负偏移摆放）：显式裁在液滴胶囊内，
                        // 不依赖 Haze 在各渲染档的裁剪行为。
                        .clip(LiquidCapsuleShape)
                        .hazeGlass(
                            input = HazeInput.Content,
                            style = iconLensStyle,
                            interactionReducedMotionPolicy = motionPolicy,
                        )
                        .clearAndSetSemantics { },
                ) {
                    LensEchoHost(
                        items = items,
                        count = count,
                        selectedIndex = selectedIndex,
                        interactions = interactions,
                        reducedMotion = reducedMotion,
                        motion = motion,
                        padPx = padPx,
                        slotWidthPx = slotWidthPx,
                        stridePx = stridePx,
                        shellCentrePx = shellCentrePx,
                        magnification = drop.iconMagnification,
                        barWidthPx = barWidthPx.toFloat(),
                        barHeightPx = barHeightPx.toFloat(),
                        frameHeightPx = frameHeightPx,
                        frameTopPx = frameTopPx,
                        containerHeight = container.height,
                        containerAlignBottom = container.alignBottom,
                        showLabels = showLabels,
                    )
                }
            }
        }

        // ③ 字形行：图标 + 标签零位移，Role.Tab 选中语义随 selectedIndex 下发；
        // 透镜开启时液滴胶囊内裁空（由 ②' 的副本承担绘制）。
        Box(
            modifier = Modifier.matchParentSize().dropCutout(
                lensing, motion, padPx, slotWidthPx, stridePx, dropHeightPx, shellCentrePx, strideOverSlot, impactGain,
            ),
        ) {
            NavGlyphRow(
                items = items,
                count = count,
                selectedIndex = selectedIndex,
                interactions = interactions,
                reducedMotion = reducedMotion,
                showLabels = showLabels,
                tintTransform = { it },
                onSelect = { currentOnSelect(it) },
                modifier = glyphRowFrame(container.height, container.alignBottom),
            )
        }
    }
}

/** 字形行的框架 = 容器高度 × 容器对齐（贴底坞底对齐，其余垂直居中）—— 底行与副本共用同一几何。 */
private fun BoxScope.glyphRowFrame(containerHeight: Dp, alignBottom: Boolean): Modifier =
    Modifier
        .fillMaxWidth()
        .height(containerHeight)
        .align(if (alignBottom) Alignment.BottomCenter else Alignment.Center)

/**
 * 液滴摆放（layout 阶段直读运动状态，零重组）：左 / 右缘由前缘 − 尾缘解析，
 * 纵向随容器中心；高度 = 液滴规格高度 × 挤压（面积守恒 + 触碰冲量）。
 */
private fun Modifier.dropPlacement(
    motion: LiquidDropMotion,
    padPx: Float,
    slotWidthPx: Float,
    stridePx: Float,
    heightPx: Float,
    centreYPx: Float,
    strideOverSlot: Float,
    impactGain: Float,
): Modifier = layout { measurable, constraints ->
    val edges = resolveDropEdges(motion.head, motion.tail, padPx, slotWidthPx, stridePx)
    val height = (heightPx * resolveDropSquash(motion.head - motion.tail, strideOverSlot, motion.impact, impactGain))
        .roundToInt().coerceAtLeast(1)
    val width = (edges.right - edges.left).roundToInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    val top = (centreYPx - height / 2f).roundToInt()
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(edges.left.roundToInt(), top)
    }
}

/**
 * 字形副本宿主：以栏尺寸量副本并按液滴左 / 上缘负偏移 —— 副本与底行逐像素同位
 * （纵向偏移取透镜节点自身的固定高度 = 液滴挤压后的高度，与 [dropPlacement] 同一口径，
 * 拉伸 / 触碰压扁时也逐帧对齐），再以液滴中心为锚放大（graphicsLayer 直读运动状态）。
 * 副本只是绘制层：零语义、零点击（语义与点按在底行），无障碍树不重复。
 */
@Composable
private fun LensEchoHost(
    items: List<AbyssNavItem>,
    count: Int,
    selectedIndex: Int,
    interactions: List<MutableInteractionSource>,
    reducedMotion: Boolean,
    motion: LiquidDropMotion,
    padPx: Float,
    slotWidthPx: Float,
    stridePx: Float,
    shellCentrePx: Float,
    magnification: Float,
    barWidthPx: Float,
    barHeightPx: Float,
    frameHeightPx: Float,
    frameTopPx: Float,
    containerHeight: Dp,
    containerAlignBottom: Boolean,
    showLabels: Boolean,
) {
    Box(
        modifier = Modifier.layout { measurable, constraints ->
            val edges = resolveDropEdges(motion.head, motion.tail, padPx, slotWidthPx, stridePx)
            val placeable = measurable.measure(Constraints.fixed(barWidthPx.roundToInt(), barHeightPx.roundToInt()))
            // 本节点的固定高度 = 液滴挤压后的高度（dropPlacement 给定），其上缘 = 容器中心 − 高度/2。
            val lensTopPx = shellCentrePx - constraints.maxHeight / 2f
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.place(-edges.left.roundToInt(), -lensTopPx.roundToInt())
            }
        },
    ) {
        NavGlyphRow(
            items = items,
            count = count,
            selectedIndex = selectedIndex,
            interactions = interactions,
            reducedMotion = reducedMotion,
            showLabels = showLabels,
            tintTransform = { lerp(it, Color.White, ECHO_BRIGHTEN) },
            onSelect = null,
            modifier = glyphRowFrame(containerHeight, containerAlignBottom)
                .graphicsLayer {
                    val edges = resolveDropEdges(motion.head, motion.tail, padPx, slotWidthPx, stridePx)
                    scaleX = magnification
                    scaleY = magnification
                    // 锚点相对字形行框架自身：x 以栏宽归一，y 以框架上缘 / 高度归一
                    // （贴底坞底对齐时框架不居中，直接用栏盒比例会偏）。
                    transformOrigin = TransformOrigin(
                        ((edges.left + edges.right) / 2f / barWidthPx).coerceIn(0f, 1f),
                        ((shellCentrePx - frameTopPx) / frameHeightPx).coerceIn(0f, 1f),
                    )
                },
        )
    }
}

/** 底行在液滴胶囊内裁空（避免与透镜副本重影）；透镜关闭 = 原样绘制。 */
private fun Modifier.dropCutout(
    enabled: Boolean,
    motion: LiquidDropMotion,
    padPx: Float,
    slotWidthPx: Float,
    stridePx: Float,
    heightPx: Float,
    centreYPx: Float,
    strideOverSlot: Float,
    impactGain: Float,
): Modifier {
    if (!enabled) return this
    return drawWithContent {
        val edges = resolveDropEdges(motion.head, motion.tail, padPx, slotWidthPx, stridePx)
        val h = heightPx * resolveDropSquash(motion.head - motion.tail, strideOverSlot, motion.impact, impactGain)
        val top = centreYPx - h / 2f
        val r = h / 2f
        val path = Path().apply {
            addRoundRect(RoundRect(edges.left, top, edges.right, top + h, radiusX = r, radiusY = r))
        }
        clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
    }
}

/** 液滴左上打光（单一光源，左上 −37°）；触碰冲量时打光增强 = 「碰到图标亮一下」（[gain] = 触碰弹性倍率）。 */
private fun DrawScope.drawDropKeyLight(impact: Float, dark: Boolean, gain: Float) {
    val boost = 1f + 0.6f * (impact * gain).coerceIn(0f, 1f)
    val alpha = ((if (dark) 0.14f else 0.22f) * boost).coerceIn(0f, 0.5f)
    val w = size.width
    val h = size.height
    val centre = Offset(w * 0.22f, h * 0.2f)
    val radius = h * 0.6f
    // 打光裁在液滴胶囊内（不溢到容器上）。
    val capsule = Path().apply {
        addRoundRect(RoundRect(0f, 0f, w, h, radiusX = h / 2f, radiusY = h / 2f))
    }
    clipPath(capsule) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = alpha), Color.Transparent),
                center = centre,
                radius = radius,
            ),
            radius = radius,
            center = centre,
        )
    }
}

/** 槽位字形行：图标（可带角标）+ 标签；[tintTransform] 给透镜副本提亮用。 */
@Composable
private fun NavGlyphRow(
    items: List<AbyssNavItem>,
    count: Int,
    selectedIndex: Int,
    interactions: List<MutableInteractionSource>,
    reducedMotion: Boolean,
    showLabels: Boolean,
    tintTransform: (Color) -> Color,
    onSelect: ((Int) -> Unit)?,
    modifier: Modifier,
) {
    val motionScheme = MaterialTheme.motionScheme
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.padding(
            horizontal = LiquidGlassTokens.BarHorizontalPadding,
            vertical = LiquidGlassTokens.GlyphRowVerticalPadding,
        ),
        horizontalArrangement = Arrangement.spacedBy(LiquidGlassTokens.SlotSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val interaction = interactions[index.coerceIn(0, count - 1)]
            val pressed by interaction.collectIsPressedAsState()
            val glyphScale by animateFloatAsState(
                targetValue = if (pressed) LiquidGlassTokens.GlyphPressScale else 1f,
                animationSpec = if (reducedMotion) snap() else motionScheme.fastEffectsSpec(),
                label = "liquid_nav_glyph_press",
            )
            val selected = index == selectedIndex
            val tint = abyssCrossfadeColor(
                if (selected) colorScheme.primary else colorScheme.onSurfaceVariant,
                "liquid_nav_tint",
            )
            // 导航控件 = 底行（Role.Tab 语义 / 点按）；透镜副本只是绘制层，无 selectable。
            // 仅图标模式（LG-NAV-003）没有文字节点 → 以页签名作 contentDescription，TalkBack 仍可读。
            val clickModifier = if (onSelect != null) {
                Modifier
                    .then(if (showLabels) Modifier else Modifier.semantics { contentDescription = item.label })
                    .selectable(
                    selected = selected,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Tab,
                    onClick = { onSelect(index) },
                )
            } else {
                Modifier
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds()
                    .then(clickModifier),
                contentAlignment = Alignment.Center,
            ) {
                LiquidNavGlyph(item = item, tint = tintTransform(tint), scale = { glyphScale }, showLabels = showLabels)
            }
        }
    }
}

/** 槽位字形块：图标（可带角标）+ 标签；[scale] 在 graphicsLayer 读状态（零重组）。 */
@Composable
private fun LiquidNavGlyph(item: AbyssNavItem, tint: Color, scale: () -> Float, showLabels: Boolean) {
    Column(
        modifier = Modifier.graphicsLayer {
            val s = scale()
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin.Center
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val badge = item.badge
        if (badge != null) {
            BadgedBox(
                badge = {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.error, MaterialTheme.shapes.small)
                            .padding(horizontal = 4.dp),
                    )
                },
            ) {
                NavGlyphIcon(item.icon, tint)
            }
        } else {
            NavGlyphIcon(item.icon, tint)
        }
        // 仅图标模式（LG-NAV-003）：不排标签，图标在槽位内垂直居中。
        if (showLabels) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun NavGlyphIcon(icon: ImageVector, tint: Color) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(LiquidGlassTokens.IconSize),
    )
}
