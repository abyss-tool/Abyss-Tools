package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-018 §4 · Ember Ribbon 装饰件 —— 熔岩缎带场 / 细缎带 / 周图峰
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡 §1 的缎带纪律（「一场一细」双尺度 + 严格预算）：
 *  - **场（field）**：每屏恰一次 —— hero 卡 / 统计图 / 全出血舞台。
 *    六条正弦带（紫→洋红→珊瑚→橙→金自下而上堆叠），每带 = 正弦中线
 *    + 慢正弦调制厚度（§4「a sine centre line with a slower sine
 *    modulating its thickness」），两停渐变填充 + 1pt 白 28% 峰线，
 *    先画模糊孪生（26–34pt）再画清晰层（§1「drawn twice: blurred
 *    for heat, then crisp on top」），下三分之二叠画布纱罩
 *    （0 → 62 → 97%）保文字可读；
 *  - **细（strand）**：系统唯一装饰线 —— 三带 12pt，振幅 24%，~130pt
 *    一周期，左→右着色（§4）。分隔区块（右向渐隐）/ 显示进度（彩色
 *    缎带按进度宽遮罩在单色轨道上）/ 量占比（§6）。
 *  - 除此之外全系统仅琥珀主操作按钮允许渐变填充（§1「Nothing else
 *    is gradient-filled except the amber primary button」）。
 *
 * 按压语义（§6「Pressed scales to 0.97」）：与本仓既有
 * [com.abyss.tools.core.designsystem.component] pressScale(1f→0.97)
 * 逐字一致 —— ember 分支直接复用该修饰符，不另造。
 */

/** 缎带光谱序（§2 恒此序；紫 / 洋红每场必含 —— §7 Do）。 */
internal val EmberSpectrum = listOf(
    EmberRibbonColors.Violet,
    EmberRibbonColors.Magenta,
    EmberRibbonColors.Coral,
    EmberRibbonColors.Orange,
    EmberRibbonColors.Gold,
)

/**
 * ARC-018 §4.1 · 顶缘径向辉光 —— 画布的固定开场语汇。
 *
 * 风格卡 §1「one faint radial glow from the top edge (22%, 420pt
 * radius)」：金色 22% 自顶缘中心径向衰减（浅档收敛 14%），一眼即逝。
 * 挂画布根 Box（AbyssRoot / PagingShellRoot 背景链 ember 分支）。
 */
fun Modifier.emberTopGlow(
    color: Color = EmberRibbonColors.TopGlow,
    radius: Dp = EmberRibbonDimens.GlowRadius,
): Modifier = drawBehind {
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color, Color.Transparent),
            center = Offset(size.width * 0.5f, 0f),
            radius = radius.toPx(),
        ),
    )
}

/**
 * ARC-018 §4.2 · 熔岩缎带场（ribbon field）—— 每屏恰一次的签名位。
 *
 * 六带正弦自下而上紫→金堆叠；每带两停渐变（色[i]→色[i+1]，顶带金
 * 实色）+ 1pt 白 28% 峰线；模糊孪生（26→34pt 随带索引递增）先画、
 * 清晰层后画；下三分之二画布纱罩（0 → 62 → 97%）。参数化振幅 / 厚度
 *（占容器高比例），调用方按 hero 卡 / 舞台尺度给容器即可，不硬编码
 * 绝对坐标。
 *
 * @param amplitude 每带中线振幅（容器高比例）
 * @param thickness 每带基准厚度（容器高比例）
 * @param waves 每带中线周期数（跨容器宽）
 * @param modWaves 厚度调制周期数（慢于中线 —— 「slower sine」）
 * @param scrim 纱罩色（默认深档画布；浅档传 DayColors.Canvas）
 */
fun Modifier.emberRibbonField(
    amplitude: Float = 0.13f,
    thickness: Float = 0.17f,
    waves: Float = 1.35f,
    modWaves: Float = 0.55f,
    scrim: Color = EmberRibbonColors.Canvas,
): Modifier = drawBehind {
    val w = size.width
    val h = size.height
    val bands = EmberRibbonDimens.FieldBands
    val samples = EmberRibbonDimens.FieldSamples
    val crestPaint = android.graphics.Paint().apply {
        color = Color.White.copy(alpha = EmberRibbonDimens.CrestAlpha).toArgb()
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = EmberRibbonDimens.CrestStroke.toPx()
        isAntiAlias = true
    }
    data class BandSpec(
        val fill: Path,
        val crest: Path,
        val c1: Color,
        val c2: Color,
        val blurPx: Float,
    )

    val specs = ArrayList<BandSpec>(bands)
    for (i in 0 until bands) {
        // 带自下而上堆叠：带 0（紫）最低，带 5（金）最高（§1 光谱序）。
        val baseY = h * (1.04f - i * 0.148f)
        val phase = i * 0.9f
        val modPhase = i * 1.7f
        val c1 = EmberSpectrum[i.coerceAtMost(EmberSpectrum.lastIndex)]
        val c2 = EmberSpectrum[(i + 1).coerceAtMost(EmberSpectrum.lastIndex)]
        val fill = Path()
        val crest = Path()
        var started = false
        // 上缘（峰线位）：中线 − 半厚
        for (s in 0..samples) {
            val t = s.toFloat() / samples
            val x = w * t
            val mid = baseY - h * amplitude * sin(2f * PI.toFloat() * waves * t + phase)
            val half = h * thickness * 0.5f *
                (0.55f + 0.45f * sin(2f * PI.toFloat() * modWaves * t + modPhase))
            val y = mid - half
            if (!started) {
                fill.moveTo(x, y); crest.moveTo(x, y); started = true
            } else {
                fill.lineTo(x, y); crest.lineTo(x, y)
            }
        }
        // 下缘：反向收拢闭合
        for (s in samples downTo 0) {
            val t = s.toFloat() / samples
            val x = w * t
            val mid = baseY - h * amplitude * sin(2f * PI.toFloat() * waves * t + phase)
            val half = h * thickness * 0.5f *
                (0.55f + 0.45f * sin(2f * PI.toFloat() * modWaves * t + modPhase))
            fill.lineTo(x, mid + half)
        }
        fill.close()
        // 模糊孪生 26→34pt 随带索引递增（§1「blurred 26–34pt」）
        val blur = EmberRibbonDimens.FieldBlurMin.toPx() +
            (EmberRibbonDimens.FieldBlurMax - EmberRibbonDimens.FieldBlurMin).toPx() *
            (i.toFloat() / (bands - 1).coerceAtLeast(1))
        specs += BandSpec(fill, crest, c1, c2, blur)
    }
    // 第一遍：模糊孪生（heat 层 —— nativeCanvas + BlurMaskFilter）
    for (spec in specs) {
        val paint = android.graphics.Paint().apply {
            color = spec.c1.copy(alpha = 0.62f).toArgb()
            isAntiAlias = true
            maskFilter = android.graphics.BlurMaskFilter(
                spec.blurPx,
                android.graphics.BlurMaskFilter.Blur.NORMAL,
            )
        }
        drawContext.canvas.nativeCanvas.drawPath(spec.fill.asAndroidPath(), paint)
    }
    // 第二遍：清晰层（crisp —— 两停渐变填充）
    for (spec in specs) {
        drawPath(
            path = spec.fill,
            brush = Brush.horizontalGradient(listOf(spec.c1, spec.c2)),
        )
        // 1pt 白 28% 峰线（§4「1pt 28%-white crest」）
        drawContext.canvas.nativeCanvas.drawPath(spec.crest.asAndroidPath(), crestPaint)
    }
    // 画布纱罩：下三分之二 0 → 62 → 97%（文字恒压在纱罩上，§1）
    drawRect(
        brush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.33f to scrim.copy(alpha = 0f),
                0.66f to scrim.copy(alpha = 0.62f),
                1f to scrim.copy(alpha = 0.97f),
            ),
        ),
    )
}

/**
 * ARC-018 §4.3 · 细缎带（strand）—— 系统唯一装饰线。
 *
 * 三带 12pt、振幅 24%、~130pt 一周期、左→右着色（§4）；[fadeRight]
 * 时右端渐隐（区块头位「a 12pt strand fading out to the right」）。
 * 宽度由调用方 modifier 决定（区块头 = weight 占位、标本 = 定宽）；
 * 单色轨道位（进度未播段）传 [mono]（白 11%）。
 */
@Composable
fun EmberRibbonStrand(
    modifier: Modifier = Modifier,
    fadeRight: Boolean = false,
    mono: Boolean = false,
) {
    Canvas(modifier = modifier.height(EmberRibbonDimens.StrandHeight)) {
        drawStrand(width = size.width, mono = mono, fadeRight = fadeRight)
    }
}

/** 细缎带绘制内核（Canvas / drawBehind 双消费 —— 进度条轨道同构复用）。 */
internal fun DrawScope.drawStrand(
    width: Float,
    mono: Boolean,
    fadeRight: Boolean,
    heightScale: Float = 1f,
    progress: Float = 1f,
) {
    val h = size.height * heightScale
    val amplitude = h * EmberRibbonDimens.StrandAmplitude
    val waveSpanPx = EmberRibbonDimens.StrandWaveSpan.toPx()
    val cycles = (width / waveSpanPx).coerceAtLeast(0.6f)
    // 三带色对：紫→洋红 / 珊瑚→橙 / 橙→金（左→右跨光谱，§4）
    val pairs = listOf(
        EmberRibbonColors.Violet to EmberRibbonColors.Magenta,
        EmberRibbonColors.Coral to EmberRibbonColors.Orange,
        EmberRibbonColors.Orange to EmberRibbonColors.Gold,
    )
    val strokeW = h / 5.2f
    for (k in 0 until EmberRibbonDimens.StrandBands) {
        val phase = k * 0.85f
        val midOffset = (k - 1) * h * 0.22f
        val path = Path()
        val steps = 48
        for (s in 0..steps) {
            val t = s.toFloat() / steps
            val x = width * t
            val y = size.height / 2f + midOffset +
                amplitude * sin(2f * PI.toFloat() * cycles * t + phase)
            if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val c1 = pairs[k].first
        val c2 = pairs[k].second
        val brush = when {
            mono -> Brush.horizontalGradient(
                listOf(EmberRibbonColors.StrandTrack, EmberRibbonColors.StrandTrack),
            )
            fadeRight -> Brush.horizontalGradient(
                listOf(c1, c2.copy(alpha = 0.55f), c2.copy(alpha = 0f)),
            )
            else -> Brush.horizontalGradient(listOf(c1, c2))
        }
        drawPath(path, brush, style = Stroke(strokeW, cap = StrokeCap.Round))
    }
}

/**
 * ARC-018 §6 · 细缎带进度（strand progress）。
 *
 * 彩色缎带按 [progress] 宽遮罩在单色轨道（白 11%）上（§6「coloured
 * strand masked to the progress width over the mono track」）；scrubber
 * 位（26pt）加 14pt 奶油旋钮 + 橙辉光，表计位（14pt）无旋钮。
 */
@Composable
fun EmberStrandProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    scrubber: Boolean = false,
) {
    val height = if (scrubber) EmberRibbonDimens.ScrubberHeight else EmberRibbonDimens.MeterHeight
    Canvas(modifier = modifier.height(height).fillMaxWidth()) {
        val w = size.width
        // 单色轨道（未播段）
        drawStrand(width = w, mono = true, fadeRight = false)
        // 彩色缎带按进度宽遮罩（clip 矩形内重画）
        clipRect(right = w * progress.coerceIn(0f, 1f)) {
            drawStrand(width = w, mono = false, fadeRight = false)
        }
        if (scrubber) {
            // 14pt 奶油旋钮 + 橙辉光（§6「14pt cream knob with an orange
            // glow」—— 仅 scrubber 有）
            val knobX = w * progress.coerceIn(0f, 1f)
            val knobR = EmberRibbonDimens.ScrubberKnob.toPx() / 2f
            val glowPaint = android.graphics.Paint().apply {
                color = EmberRibbonColors.Orange.copy(alpha = 0.55f).toArgb()
                isAntiAlias = true
                maskFilter = android.graphics.BlurMaskFilter(
                    EmberRibbonDimens.AmberShadowBlur.toPx() * 0.5f,
                    android.graphics.BlurMaskFilter.Blur.NORMAL,
                )
            }
            drawContext.canvas.nativeCanvas.drawCircle(
                knobX, size.height / 2f, knobR, glowPaint,
            )
            drawCircle(
                color = EmberRibbonColors.Text,
                radius = knobR,
                center = Offset(knobX, size.height / 2f),
            )
        }
    }
}

/** DrawScope 矩形裁剪（Canvas 接口原生 save/clipRect/restore —— 进度遮罩位消费）。 */
private inline fun DrawScope.clipRect(
    right: Float,
    block: DrawScope.() -> Unit,
) {
    drawContext.canvas.save()
    drawContext.canvas.clipRect(0f, 0f, right, size.height)
    try {
        block()
    } finally {
        drawContext.canvas.restore()
    }
}

/**
 * ARC-018 §4.4 · 琥珀辉光（amber glow）—— 主操作与播放盘的唯一投影。
 *
 * 风格卡 §4 amber pill：「gold → orange diagonal, warm-black glyph,
 * shadow orange 55% / r16 / y6」—— 橙 55% 模糊 16dp、下移 6dp 的
 * 单一辉光（除琥珀件外全系统零投影，表面靠填充 + 发丝线分离）。
 * [Modifier.emberAmberShadow] 为静态版（按钮 / 播放盘消费）。
 */
fun Modifier.emberAmberShadow(
    shape: androidx.compose.ui.graphics.Shape,
    glow: Color = EmberRibbonColors.OrangeGlow,
    elevation: Dp = EmberRibbonDimens.AmberShadowOffsetY,
): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val yOffset = elevation.toPx()
    when (outline) {
        is androidx.compose.ui.graphics.Outline.Rounded -> {
            val rr = outline.roundRect
            val cr = rr.topLeftCornerRadius
            drawContext.canvas.nativeCanvas.drawRoundRect(
                rr.left,
                rr.top + yOffset,
                rr.right,
                rr.bottom + yOffset,
                cr.x,
                cr.y,
                android.graphics.Paint().apply {
                    color = glow.toArgb()
                    isAntiAlias = true
                    maskFilter = android.graphics.BlurMaskFilter(
                        EmberRibbonDimens.AmberShadowBlur.toPx(),
                        android.graphics.BlurMaskFilter.Blur.NORMAL,
                    )
                },
            )
        }
        else -> {
            // 非圆角形态：DrawScope 平移描一次橙辉（柔降级，视觉语义
            // 保持「辉光在下方」）。
            translate(top = yOffset) {
                drawOutline(outline, glow)
            }
        }
    }
}

/**
 * ARC-018 §6 · 周图峰（week chart）—— 统计卡的场位签名。
 *
 * 七个余弦平滑日值画成三层堆叠峰（100% / 68% / 38%，紫→洋红 /
 * 洋红→橙 / 橙→金，§6「three stacked crests」）；峰值日 9pt 金点 +
 * 画布描圈 + 虚线茎（标签由调用方在卡内排布）。图表占卡底 150pt，
 * 峰值标签与下一区块头互不遮挡（§6 布局裁决）。
 *
 * @param values 七个日值（0..1 归一；不足七位时按尾值补齐）
 */
@Composable
fun EmberWeekChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    peakIndex: Int = values.indices.maxByOrNull { values.getOrElse(it) { 0f } } ?: 0,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val n = 7
        val pts = List(n) { i -> values.getOrElse(i) { values.lastOrNull() ?: 0f } }
        // 余弦平滑：相邻点间 (1−cos πt)/2 缓动插值（§6「cosine-smoothed」）
        fun smoothPath(level: Float): Path = Path().apply {
            val bottom = h
            moveTo(0f, bottom)
            val seg = 12
            for (i in 0 until n - 1) {
                val y0 = h - (h * 0.92f) * pts[i] * level
                val y1 = h - (h * 0.92f) * pts[i + 1] * level
                for (s in 0 until seg) {
                    val t = s.toFloat() / seg
                    val eased = (1f - cos(PI.toFloat() * t)) / 2f
                    val x = w * (i + t) / (n - 1)
                    lineTo(x, y0 + (y1 - y0) * eased)
                }
            }
            lineTo(w, h - (h * 0.92f) * pts[n - 1] * level)
            lineTo(w, bottom)
            close()
        }
        // 三层峰：100%（后）→ 68% → 38%（前），各自横向渐变（§6）
        val layers = listOf(
            EmberRibbonColors.Violet to EmberRibbonColors.Magenta,
            EmberRibbonColors.Magenta to EmberRibbonColors.Orange,
            EmberRibbonColors.Orange to EmberRibbonColors.Gold,
        )
        EmberRibbonDimens.WeekCrestLevels.forEachIndexed { li, level ->
            drawPath(
                path = smoothPath(level),
                brush = Brush.horizontalGradient(listOf(layers[li].first, layers[li].second)),
            )
        }
        // 峰值日：9pt 金点 + 画布描圈 + 虚线茎（§6）
        val peakX = w * peakIndex / (n - 1)
        val peakY = h - (h * 0.92f) * pts[peakIndex.coerceIn(0, n - 1)]
        val dashPaint = android.graphics.Paint().apply {
            color = EmberRibbonColors.Gold.copy(alpha = 0.55f).toArgb()
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = 1.dp.toPx()
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 5f), 0f)
            isAntiAlias = true
        }
        drawContext.canvas.nativeCanvas.drawLine(
            peakX, 0f, peakX, peakY, dashPaint,
        )
        drawCircle(
            color = EmberRibbonColors.Canvas,
            radius = EmberRibbonDimens.PeakDot.toPx() / 2f + 2.dp.toPx(),
            center = Offset(peakX, peakY),
        )
        drawCircle(
            color = EmberRibbonColors.Gold,
            radius = EmberRibbonDimens.PeakDot.toPx() / 2f,
            center = Offset(peakX, peakY),
        )
    }
}

/**
 * ARC-018 §4.5 · mini player 珊瑚洗染（coral → violet wash）。
 *
 * SurfaceHi 底上叠珊瑚 42% → 紫罗兰 14% 洗染（§2 Surface-hi）——
 * 浮动底栈 mini player 位的底色语汇。
 */
fun Modifier.emberCoralWash(
    dark: Boolean = true,
): Modifier = drawBehind {
    val wash = if (dark) {
        Brush.horizontalGradient(
            listOf(EmberRibbonColors.CoralWash, EmberRibbonColors.VioletWash),
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                EmberRibbonColors.Coral.copy(alpha = 0.14f),
                EmberRibbonColors.Violet.copy(alpha = 0.06f),
            ),
        )
    }
    drawRect(brush = wash)
}

/**
 * ARC-018 §4.6 · 琥珀渐变笔刷 —— 药丸 / 播放盘唯一渐变填充。
 *
 * 金→橙对角（§4「gold → orange diagonal」）；除琥珀件外全系统禁
 * 渐变填充（§1 严格预算）。
 */
fun emberAmberBrush(): Brush = Brush.linearGradient(
    colors = listOf(EmberRibbonColors.Gold, EmberRibbonColors.Orange),
)

/** DrawScope 平移小工具（非圆角辉光降级位消费 —— Canvas 接口原生 translate）。 */
private inline fun DrawScope.translate(top: Float, block: DrawScope.() -> Unit) {
    drawContext.canvas.translate(0f, top)
    try {
        block()
    } finally {
        drawContext.canvas.translate(0f, -top)
    }
}
