package com.abyss.tools.core.designsystem.glass

/*
 * LG-NAV-001 · 液态玻璃导航栏实验版 —— 栏本体。设计令牌与材质见 LiquidGlassNav.kt。
 *
 * 三层结构（z 序自下而上）：
 *  ① 外壳：磨砂厚玻璃胶囊（Haze hazeGlass，[liquidShellStyle]）；
 *  ② 液滴：选中槽位的清透玻璃透镜（[liquidLensStyle]），位置 / 宽度在 layout
 *     阶段按 [AbyssLiquidMotion] 前缘 − 尾缘解析（零重组），拉伸时变薄；
 *  ③ 字形行：图标 + 标签，零位移（恒定可见，只换 tint / 按压缩放）。
 *
 * 与旧栏的差异是材质与结构，不是交互契约：槽位几何、拖动 → 画布连续平移
 * （AbyssNavPagerSync）、点按 → animateScrollToPage 全部沿用已实证的接线，
 * 1 槽 = 1 页基准不变。渲染安全模式（玻璃总闸关闭）下整栏实底（[LiquidNavRenderMode.SOLID]）。
 */

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.abyssCrossfadeColor
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import dev.chrisbanes.haze.glass.GlassReducedMotionPolicy
import dev.chrisbanes.haze.glass.GlassTransformPivot
import dev.chrisbanes.haze.glass.hazeGlass
import kotlin.math.roundToInt

/** 槽位字形行的垂直内距（外壳 64dp 内留边）。 */
private val GlyphRowVerticalPadding = 6.dp

/** 实底档液滴色不透明度（实底面上仍读得出选中）。 */
private const val SOLID_LENS_ALPHA = 0.9f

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
    val motion = rememberAbyssLiquidMotion(
        selectedIndex = selectedIndex,
        itemCount = items.size,
        // 移除动画：弹动档同步关闭（液滴不再过冲），交互链不变。
        bounce = LocalGlassLiquidBounce.current && !reducedMotion,
        pressDeform = LocalGlassPressDeform.current,
        reboundDamping = LocalGlassReboundDamping.current,
    )
    // 画布同步器挂接（幂等）：液滴位置改由画布位置流驱动。
    if (pagerSync != null) {
        LaunchedEffect(pagerSync, motion) {
            pagerSync.attach(motion)
        }
    }
    val render = resolveLiquidNavRenderMode(link.glassEnabled)
    val colorScheme = MaterialTheme.colorScheme
    // 明暗取 App 主题底色而非系统 uiMode：应用内深浅档可独立于系统。
    val dark = colorScheme.background.luminance() < 0.5f
    val surface = colorScheme.surface
    val solidSurface = resolveLiquidSolidSurface(surface)
    val shellStyle = remember(dark, surface, render) {
        liquidShellStyle(dark, resolveLiquidShellTint(surface, dark), solidSurface)
    }
    val motionScheme = MaterialTheme.motionScheme
    val pressTo = remember(motionScheme) { motionScheme.fastEffectsSpec<Float>() }
    val pressFrom = remember(motionScheme) { motionScheme.defaultEffectsSpec<Float>() }
    val lensTint = resolveLiquidLensTint(colorScheme.primary)
    val lensStyle = remember(dark, lensTint, pressTo, pressFrom, solidSurface) {
        liquidLensStyle(dark, lensTint, solidSurface.copy(alpha = LiquidGlassTokens.LensFallbackAlpha), pressTo, pressFrom)
    }
    val motionPolicy = if (reducedMotion) GlassReducedMotionPolicy.Reduced else GlassReducedMotionPolicy.System
    val capsule = remember { RoundedCornerShape(50) }
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val density = LocalDensity.current

    val count = items.size.coerceAtLeast(1)
    var barWidthPx by remember { mutableIntStateOf(0) }
    val padPx = with(density) { LiquidGlassTokens.BarHorizontalPadding.toPx() }
    val spacingPx = with(density) { LiquidGlassTokens.SlotSpacing.toPx() }
    val slotWidthPx = if (barWidthPx > 0) {
        ((barWidthPx - 2f * padPx - spacingPx * (count - 1)) / count).coerceAtLeast(1f)
    } else {
        0f
    }
    val stridePx = slotWidthPx + spacingPx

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
            .onGloballyPositioned { barWidthPx = it.size.width }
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
                    // 独立管线（未挂画布，如预览）：拖动拉伸液滴，松手吸附后提交路由。
                    detectHorizontalDragGestures(
                        onDragStart = { motion.beginDrag() },
                        onDragEnd = {
                            motion.endDrag { target ->
                                if (target != currentSelectedIndex) currentOnSelect(target)
                            }
                        },
                        onDragCancel = { motion.cancelDrag() },
                    ) { change, dragAmount ->
                        change.consume()
                        if (stridePx > 0f) {
                            motion.onDrag(dragAmount / stridePx)
                        }
                    }
                }
            },
    ) {
        // ① 外壳：垂直居中的胶囊；玻璃档由 Haze 材质绘制，实底档为实色面。
        val shellModifier = Modifier
            .fillMaxWidth()
            .height(LiquidGlassTokens.ShellHeight)
            .shadow(6.dp, shape = capsule, clip = false)
            .then(
                if (render == LiquidNavRenderMode.GLASS) {
                    Modifier.hazeGlass(
                        input = link.input,
                        style = shellStyle,
                        interactionReducedMotionPolicy = motionPolicy,
                    )
                } else {
                    Modifier
                        .background(solidSurface, capsule)
                        .border(
                            LiquidGlassTokens.OutlineWidth,
                            Color.White.copy(
                                alpha = if (dark) LiquidGlassTokens.ShellOutlineAlphaDark else LiquidGlassTokens.ShellOutlineAlphaLight,
                            ),
                            capsule,
                        )
                },
            )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(modifier = shellModifier)
        }

        // 槽位交互源：液滴的按压响应挂在「当前选中槽」的交互源上。
        val interactions = remember(count) { List(count) { MutableInteractionSource() } }
        val safeIndex = selectedIndex.coerceIn(0, count - 1)
        val selectedInteraction = interactions[safeIndex]
        val lensHeightPx = with(density) { LiquidGlassTokens.LensHeight.toPx() }

        // ② 液滴：位置 / 宽度在 layout 阶段解析（零重组），拉伸变薄。
        if (barWidthPx > 0) {
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val edges = resolveLensEdges(
                            motion.visualIndex.value,
                            motion.anchorIndex.value,
                            padPx,
                            slotWidthPx,
                            stridePx,
                        )
                        val height = (lensHeightPx * resolveLiquidLensSquash(motion.stretch.value))
                            .roundToInt().coerceAtLeast(1)
                        val width = (edges.right - edges.left).roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        val top = ((constraints.maxHeight - height) / 2f).roundToInt()
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(edges.left.roundToInt(), top)
                        }
                    }
                    .then(
                        if (render == LiquidNavRenderMode.GLASS) {
                            Modifier.hazeGlass(
                                input = link.input,
                                style = lensStyle,
                                interactionSource = selectedInteraction,
                                interactionTransformPivot = GlassTransformPivot.Center,
                                interactionReducedMotionPolicy = motionPolicy,
                            )
                        } else {
                            Modifier.background(
                                colorScheme.secondaryContainer.copy(alpha = SOLID_LENS_ALPHA),
                                capsule,
                            )
                        },
                    ),
            )
        }

        // ③ 字形行：图标 + 标签零位移，Role.Tab 选中语义随 selectedIndex 下发。
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = LiquidGlassTokens.BarHorizontalPadding, vertical = GlyphRowVerticalPadding),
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
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clipToBounds()
                        .selectable(
                            selected = selected,
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { currentOnSelect(index) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    LiquidNavGlyph(item = item, tint = tint, scale = { glyphScale })
                }
            }
        }
    }
}

/** 槽位字形块：图标（可带角标）+ 标签；[scale] 在 graphicsLayer 读状态（零重组）。 */
@Composable
private fun LiquidNavGlyph(item: AbyssNavItem, tint: Color, scale: () -> Float) {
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
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 4.dp),
                    )
                },
            ) {
                NavGlyphIcon(item.icon, tint)
            }
        } else {
            NavGlyphIcon(item.icon, tint)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
        )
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
