package com.abyss.tools.core.designsystem.theme.tidelamp

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.sin

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-020 §4 · Tide Lamp 装饰件 —— 渐变画布 / 正弦浪带 / 按压 / 投影
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡 §1 的画布纪律（「浅水黄昏」）：
 *  - **渐变画布**：每屏同一垂直渐变 —— 海玻璃水色 #B2E4EB（状态栏）
 *    → #D3F0F2 → 泡沫白 #F6FCFB（home indicator），三停线性；「Nothing
 *    is ever placed on flat white」—— 渐变画在一切之后（含底栏之后，
 *    §7 Do「Keep the gradient running behind everything, including
 *    the tab bar」）；
 *  - **器物分离靠描边**：奶油面 + 1.2pt 海玻璃描边、零投影（§1
 *   「the outline, not elevation, separates them from the water」）；
 *  - **浪带插画**：Canvas 专用 3–4 条正弦浪带（#8FD3DD 渐深至
 *    #14748B），风格卡 §6「Illustration is flat Canvas scenery —
 *    layered sine waves」—— 本仓消费位：标本 / hero 卡景。
 *
 * 动效（§6 Motion / States）：按压 = scale 0.98 无变色（§6「Pressed:
 *    scale 0.98, no colour change」）；禁用 = 45% 不透明度同色
 *   （[TideLampColors.DisabledOpacity]）。按压与回弹均受
 *    [rememberReducedMotion] 总闸约束（命中即直切，fail-open 沿用）。
 */

/**
 * 潮灯渐变画布绘制内核（drawBehind 消费 —— AbyssRoot / PagingShellRoot
 * 底色位与标本位同构复用）。
 *
 * 一笔三停垂直渐变：CanvasTop（顶 / 状态栏位）→ CanvasMid →
 * CanvasBottom（底 / home indicator 位）。参数化容器尺寸 —— 不硬编码
 * 绝对坐标。
 */
internal fun DrawScope.drawTideLampCanvas(dark: Boolean) {
    val (top, mid, bottom) = if (dark) {
        Triple(TideLampNightColors.CanvasTop, TideLampNightColors.CanvasMid, TideLampNightColors.CanvasBottom)
    } else {
        Triple(TideLampColors.CanvasTop, TideLampColors.CanvasMid, TideLampColors.CanvasBottom)
    }
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to top,
                0.5f to mid,
                1f to bottom,
            ),
            startY = 0f,
            endY = size.height,
        ),
        size = size,
    )
}

/**
 * ARC-020 §4.2 · 潮灯画布修饰符 —— 每屏同一垂直渐变（海玻璃 → 泡沫白）。
 *
 * 画在画布底色之上、内容之下（含底栏之后）；深档走深水夜潮三停。
 * 挂画布根 Box（AbyssRoot / PagingShellRoot 背景链 tideLamp 分支）。
 */
fun Modifier.tideLampCanvas(dark: Boolean = false): Modifier = drawBehind {
    drawTideLampCanvas(dark = dark)
}

/**
 * ARC-020 §4.3 · 正弦浪带（视觉件）—— 插画语汇的唯一 Canvas 载体。
 *
 * 风格卡 §6：「3–4 sine-wave bands from #8FD3DD down to #14748B」——
 * [bands] 条正弦浪带自 [TideLampColors.WaveCrest] 渐深至
 * [TideLampColors.WaveDeep]，底对齐、逐条抬升（层叠的平涂水面；
 * 「flat Canvas scenery」零描边零投影）。振幅 / 波长按容器宽比例
 * 参数化 —— 不硬编码绝对坐标。
 *
 * @param bands 浪带条数（风格卡 3–4，默认 4）
 * @param amplitude 正弦振幅（占带宽高的比例，默认 0.16）
 */
@Composable
fun TideLampWaves(
    modifier: Modifier = Modifier,
    bands: Int = 4,
    amplitude: Float = 0.16f,
    dark: Boolean = false,
) {
    val crest = if (dark) TideLampNightColors.WaveCrest else TideLampColors.WaveCrest
    val deep = if (dark) TideLampNightColors.WaveDeep else TideLampColors.WaveDeep
    Canvas(modifier = modifier) {
        val n = bands.coerceIn(1, 6)
        val bandH = size.height / n
        val wavelength = size.width.coerceAtLeast(1f)
        for (i in 0 until n) {
            val fraction = if (n == 1) 0f else i / (n - 1).toFloat()
            val color = lerp(crest, deep, fraction)
            val baseY = size.height - bandH * (i + 1)
            val amp = bandH * amplitude
            val path = Path()
            path.moveTo(0f, size.height)
            var x = 0f
            // 相位逐带偏移 —— 层叠不平行
            val phase = i * (PI.toFloat() / 3f)
            while (x <= size.width) {
                val y = baseY + amp * sin((x / wavelength) * 4f * PI.toFloat() + phase)
                path.lineTo(x, y)
                x += 8f
            }
            path.lineTo(size.width, size.height)
            path.close()
            drawPath(path, color)
        }
    }
}

/** 线性插色（浪带渐深用 —— Compose Color 无公开 lerp 扩展时本地持有）。 */
private fun lerp(start: Color, stop: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (stop.red - start.red) * f,
        green = start.green + (stop.green - start.green) * f,
        blue = start.blue + (stop.blue - start.blue) * f,
        alpha = start.alpha + (stop.alpha - start.alpha) * f,
    )
}

/**
 * ARC-020 §6 · 按压缩放 —— 本档唯一按压语义。
 *
 * 风格卡 §6：「Pressed: scale 0.98, no colour change」—— 按压只做
 * 0.98 缩放（无变色 / 无暗化），松手无过冲弹簧回 1.0（stiffness
 * [TideLampDimens.PressSpringStiffness]）。复用本仓
 * [com.abyss.tools.core.designsystem.component.pressScale] 的
 * interactionSource 同构签名（graphicsLayer 载体同源）—— 调用方自持
 * [MutableInteractionSource] 同步喂给 clickable（涟漪让位给缩放，
 * 与前档纪律同构）。reduced motion 命中时直切不弹（fail-open）。
 */
@Composable
fun Modifier.tideLampPressScale(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val target = if (pressed) TideLampDimens.PressScale else 1f
    val scale: Float = if (reduced) {
        target
    } else {
        animateFloatAsState(
            targetValue = target,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = TideLampDimens.PressSpringStiffness.toFloat(),
            ),
            label = "tide_lamp_press",
        ).value
    }
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * ARC-020 §4.4 · 底栏软投影 —— 全系统唯一投影（风格卡 §4 Tab bar
 *「the only soft shadow in the system (ink 10% / r16 / y8)」）。
 *
 * ink 10% = 深青墨 #0A5B70 @ 10%（「ink」即档内 Ink 色）；模糊 r16、
 * 纵偏移 y8。仅浮动底栏允许投影，其余表面零投影（奶油面靠描边分离）。
 */
fun Modifier.tideLampTabBarShadow(
    shape: Shape,
    shadow: Color = TideLampColors.Ink.copy(alpha = 0.10f),
    offsetY: Dp = TideLampDimens.TabBarShadowOffsetY,
    blurRadius: Dp = TideLampDimens.TabBarShadowBlur,
): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val paint = android.graphics.Paint().apply {
        color = shadow.toArgb()
        isAntiAlias = true
        maskFilter = android.graphics.BlurMaskFilter(
            blurRadius.toPx(),
            android.graphics.BlurMaskFilter.Blur.NORMAL,
        )
    }
    when (outline) {
        is Outline.Rounded -> {
            val rr = outline.roundRect
            val cr = rr.topLeftCornerRadius
            drawContext.canvas.nativeCanvas.drawRoundRect(
                rr.left,
                rr.top + offsetY.toPx(),
                rr.right,
                rr.bottom + offsetY.toPx(),
                cr.x,
                cr.y,
                paint,
            )
        }
        is Outline.Generic -> {
            val path = outline.path
            path.translate(Offset(0f, offsetY.toPx()))
            drawContext.canvas.nativeCanvas.drawPath(path.asAndroidPath(), paint)
            path.translate(Offset(0f, -offsetY.toPx()))
        }
        else -> Unit
    }
}
