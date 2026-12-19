package com.abyss.tools.core.designsystem.theme.ivorytide

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.rememberReducedMotion

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-019 §4 · Ivory Tide 装饰件 —— 潮汐场 / 结果细条 / 潮柱 / 按压
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡 §1 的潮汐纪律（「潮汐即状态」）：
 *  - **潮汐（tide）**：自底缘升起的柔和垂直渐变 —— 峰顶透明、底缘
 *    （home indicator）全饱和，其下叠一枚模糊的深色椭圆涌（20pt blur）
 *    让颜色读作「光」而非「填充」（§1「so the colour feels like light
 *    rather than a fill」）。高度承载分量：语音面 ~45% 屏高，浏览面
 *    12–20%（此处只是一道暖色地平线）；
 *  - **色即状态**：粉蓝 = 聆听 / 陶土腮红 = 播讲 / 沙金 = 静息浏览；
 *    全局映射恒定（§7 Do「keep the mapping identical everywhere」）；
 *  - **数据回声**：行内 3pt 全圆角细条 / 图表柱 / 7pt 线程点 —— 每
 *    个回声都用同款 crest→deep 上下渐变；结果映射：plan = 蓝 / draft
 *    = 腮红 / reminder = 沙金（本仓工具箱语境的默认回声 = 沙金静息）；
 *  - 除此之外纸上无第二处颜色（§7 Don't「no colour anywhere but the
 *    tide」—— 文字 / 图标 / 按钮永不取潮汐色）。
 *
 * 动效（§6 Motion）：潮汐换色 0.6s ease-in-out 交叉淡化（绝无硬切）；
 * 聆听态深涌 ±4% 高度 4s 呼吸循环；按钮按压 0.6 不透明度、无缩放
 * 回弹（[Modifier.ivoryPressDim]）。呼吸与换色均受
 * [rememberReducedMotion] 总闸约束（命中即静态直切，fail-open 沿用）。
 */

/**
 * 潮汐状态色对（crest → deep swell）—— 潮汐与数据回声的唯一色源。
 *
 * 明暗档由 [pair] 裁决：深档色相同值 70% 透明度（风格卡 dark 节
 * 「Tide hues stay the same but render at 70% opacity so they glow
 * rather than flood」）。
 */
enum class IvoryTideHue(internal val lightCrest: Color, internal val lightDeep: Color) {
    /** 聆听：粉蓝（live conversation awaiting you）。 */
    LISTENING(IvoryTideColors.TideListening, IvoryTideColors.TideListeningDeep),

    /** 播讲：陶土腮红（live conversation while the app talks）。 */
    SPEAKING(IvoryTideColors.TideSpeaking, IvoryTideColors.TideSpeakingDeep),

    /** 静息：沙金（lists / summaries / settings —— 本仓工具箱默认态）。 */
    IDLE(IvoryTideColors.TideIdle, IvoryTideColors.TideIdleDeep),
}

/** 潮汐色对解析：深档色相不变 alpha=0.7（「发光而非灌水」）。 */
internal fun IvoryTideHue.pair(dark: Boolean): Pair<Color, Color> =
    if (dark) {
        lightCrest.copy(alpha = 0.7f) to lightDeep.copy(alpha = 0.7f)
    } else {
        lightCrest to lightDeep
    }

/**
 * 潮汐绘制内核（drawBehind 双消费 —— 底色位 / 底栏位同构复用）。
 *
 * 两笔：① 深色椭圆涌（nativeCanvas + BlurMaskFilter 20pt，中心压在
 * 底缘，宽 = 容器宽 ×1.4，高 = 潮高 ×0.9）② 主渐变（峰顶 0% → 35%
 * 处 55% → 底缘 100%，两段停靠模拟「光从底部涨上来」的长距漫射）。
 * [swellScale] 呼吸缩放只作用于椭圆涌（±4%，§6「the deep swell may
 * breathe ±4% in height on a 4s loop」）。参数化 [heightFraction] 与
 * 容器尺寸 —— 不硬编码绝对坐标。
 */
internal fun DrawScope.drawIvoryTide(
    hue: IvoryTideHue,
    heightFraction: Float,
    dark: Boolean,
    swellScale: Float = 1f,
) {
    val (crest, deep) = hue.pair(dark)
    val tideHeight = size.height * heightFraction.coerceIn(0.04f, 0.9f)
    val top = size.height - tideHeight
    // ① 深色椭圆涌（20pt blur —— 「光感」的本体）
    val swellW = size.width * 1.4f
    val swellH = tideHeight * 0.9f * swellScale.coerceIn(0.5f, 1.5f)
    val swellPaint = android.graphics.Paint().apply {
        color = deep.copy(alpha = if (dark) 0.85f else 0.92f).toArgb()
        isAntiAlias = true
        maskFilter = android.graphics.BlurMaskFilter(
            IvoryTideDimens.TideSwellBlur.toPx(),
            android.graphics.BlurMaskFilter.Blur.NORMAL,
        )
    }
    drawContext.canvas.nativeCanvas.drawOval(
        (size.width - swellW) / 2f,
        size.height - swellH * 0.62f,
        (size.width + swellW) / 2f,
        size.height + swellH * 0.38f,
        swellPaint,
    )
    // ② 主渐变：峰顶透明 → 底缘全饱和（两段停靠 = 长距柔射）
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0f to crest.copy(alpha = 0f),
                0.35f to crest.copy(alpha = if (dark) 0.42f else 0.55f),
                1f to crest.copy(alpha = 1f),
            ),
            startY = top,
            endY = size.height,
        ),
    )
}

/**
 * ARC-019 §4.2 · 潮汐底色位修饰符（静态版 —— 无呼吸，供预览 / 标本 /
 * 底栏等非动画位消费；动画版见 [Modifier.ivoryTideCanvas]）。
 *
 * 画在画布背景之上、内容之下；[heightFraction] 按容器高取比例（语音
 * 面 0.45 / 浏览面 0.16，[IvoryTideDimens.TideHeightVoice/Browse]）。
 */
fun Modifier.ivoryTide(
    hue: IvoryTideHue = IvoryTideHue.IDLE,
    heightFraction: Float = IvoryTideDimens.TideHeightBrowse,
    dark: Boolean = false,
): Modifier = drawBehind {
    drawIvoryTide(hue = hue, heightFraction = heightFraction, dark = dark)
}

/**
 * ARC-019 §4.2 · 潮汐底色位修饰符（动画版 —— 画布根 Box 消费）。
 *
 * 聆听态深涌 ±4% 高度 4s 呼吸循环（[breathing] 且非 reduced-motion 时
 * 生效；呼吸原文限定 listening 态 —— 静息地平线本就安静，不呼吸）。
 * 挂画布根 Box（AbyssRoot / PagingShellRoot 背景链 ivory 分支）。
 */
@Composable
fun Modifier.ivoryTideCanvas(
    hue: IvoryTideHue = IvoryTideHue.IDLE,
    heightFraction: Float = IvoryTideDimens.TideHeightBrowse,
    dark: Boolean = false,
    breathing: Boolean = false,
): Modifier {
    val reduced = rememberReducedMotion()
    val animate = breathing && hue == IvoryTideHue.LISTENING && !reduced
    val swellScale: Float = if (animate) {
        val transition = rememberInfiniteTransition(label = "ivory_tide_breathe")
        transition.animateFloat(
            initialValue = 1f - IvoryTideDimens.BreatheAmplitude,
            targetValue = 1f + IvoryTideDimens.BreatheAmplitude,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = IvoryTideDimens.BreatheCycleMs),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "swell",
        ).value
    } else {
        1f
    }
    return drawBehind {
        drawIvoryTide(hue = hue, heightFraction = heightFraction, dark = dark, swellScale = swellScale)
    }
}

/**
 * ARC-019 §4.3 · 结果细条（tide sliver）—— 行内 3pt 全圆角结果标记。
 *
 * 风格卡 §4 Conversation Row：「3pt full-round sliver on the left,
 * tide crest→deep gradient for the outcome, 14pt gap」。宽度恒
 * [IvoryTideDimens.SliverWidth]，高度由调用方 modifier 决定（行高即
 * 条高）；本仓工具箱语境的默认回声 = 沙金静息（[IvoryTideHue.IDLE]）。
 */
@Composable
fun IvoryTideSliver(
    modifier: Modifier = Modifier,
    hue: IvoryTideHue = IvoryTideHue.IDLE,
    dark: Boolean = false,
) {
    val (crest, deep) = hue.pair(dark)
    Canvas(modifier = modifier) {
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(crest, deep), startY = 0f, endY = size.height),
            topLeft = Offset.Zero,
            size = Size(IvoryTideDimens.SliverWidth.toPx(), size.height),
            cornerRadius = CornerRadius(IvoryTideDimens.SliverWidth.toPx() / 2f),
        )
    }
}

/**
 * ARC-019 §4.4 · 潮柱（tide bars）—— 七日图表的潮汐柱语汇。
 *
 * 风格卡 §4 Data：「Seven rounded (10pt) bars, 12pt gaps, filled with
 * a vertical tide gradient (crest @ 25% → deep @ 90%). The current day
 * uses the blush tide; every other day the listening blue.」当前日柱 =
 * 腮红、其余 = 粉蓝；值标签与日字母由调用方排布（本件只画柱）。
 *
 * @param values 七个日值（0..1 归一；不足七位按尾值补齐）
 * @param currentIndex 当前日下标（0..6，该柱取腮红潮）
 */
@Composable
fun IvoryTideBars(
    values: List<Float>,
    modifier: Modifier = Modifier,
    currentIndex: Int = 6,
    dark: Boolean = false,
) {
    Canvas(modifier = modifier) {
        val n = 7
        val pts = List(n) { i -> values.getOrElse(i) { values.lastOrNull() ?: 0f } }
        val gap = IvoryTideDimens.TideBarGap.toPx()
        val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(0f)
        val radius = IvoryTideDimens.BarRadius.toPx()
        val listen = IvoryTideHue.LISTENING.pair(dark)
        val blush = IvoryTideHue.SPEAKING.pair(dark)
        for (i in 0 until n) {
            val h = (size.height * 0.94f) * pts[i].coerceIn(0.02f, 1f)
            val x = i * (barW + gap)
            val (c1, c2) = if (i == currentIndex.coerceIn(0, n - 1)) blush else listen
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to c1.copy(alpha = 0.25f),
                        0.9f to c2,
                        1f to c2,
                    ),
                    startY = size.height - h,
                    endY = size.height,
                ),
                topLeft = Offset(x, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(radius, radius),
            )
        }
    }
}

/**
 * ARC-019 §6 · 按压暗化 —— 本档唯一按压语义。
 *
 * 风格卡 §6：「Buttons: 0.6 opacity on press, no scale bounce」——
 * 与前六档的果冻缩放 / 压进投影 / 0.97 缩放不同，象牙潮汐按压只做
 * 不透明度 0.6（无缩放、无回弹）。复用本仓
 * [com.abyss.tools.core.designsystem.component.pressScale] 的
 * interactionSource 同构签名 —— 调用方自持 [MutableInteractionSource]
 * 同步喂给 clickable（涟漪让位给暗化，与底栏同款纪律）。
 */
@Composable
fun Modifier.ivoryPressDim(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val target = if (pressed) IvoryTideDimens.PressOpacity else 1f
    return alpha(target)
}

/**
 * ARC-019 §4.5 · 胶囊投影 —— 壳层的唯一投影（Level 2）。
 *
 * 风格卡 §4 The Capsule：「shadow #3A4250 @ 10%, radius 18, y 8」——
 * 全系统仅胶囊与紧凑药丸允许投影（Level 2），白圆钮微投影为 Level 1
 *（黑 5% r3，[IvoryTideColors.MicroShadow]），其余表面零投影（纸面
 * 靠发丝线分离，§6 Depth 表）。
 */
fun Modifier.ivoryCapsuleShadow(
    shape: Shape,
    shadow: Color = IvoryTideColors.CapsuleShadow,
    offsetY: Dp = 8.dp,
    blurRadius: Dp = 18.dp,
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
