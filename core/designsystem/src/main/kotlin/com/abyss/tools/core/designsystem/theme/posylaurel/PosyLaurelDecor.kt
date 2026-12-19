package com.abyss.tools.core.designsystem.theme.posylaurel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-017 §4 · Posy Laurel 装饰件 —— 扇贝家族 / 日光放射 / 月桂 / 丝带
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡 §1 的小家族纪律：「One polar-curve blob is reused at every
 * scale」—— 同一条极坐标扇贝曲线在全部尺度复用：
 *  - 7 瓣 depth 0.30 旋转 12° = 向阳吉祥物（sunny + 眼 / 腮 / 笑弧）；
 *  - 13 瓣 depth 0.09 = 丁香坐垫（恒大于前方吉祥物）；
 *  - 9 瓣 depth 0.14 = 图标徽章与清单勾选（28~50pt）。
 * 一条环游丝带（Ribbon 15pt 圆头）是产品里唯一饱和红（§2）。
 */

/**
 * 极坐标扇贝路径（风格卡 §4 的 polar-curve blob 唯一实现）。
 *
 * r(θ) = baseR × (1 + depth × cos(lobes × θ))，θ 步进采样折线闭合。
 * baseR 收敛到 size / (2 × (1 + depth)) 保证最大半径不越界。
 */
fun posyScallopPath(
    size: Float,
    lobes: Int,
    depth: Float,
    rotationDeg: Float = 0f,
): Path = Path().apply {
    val c = size / 2f
    val baseR = size / 2f / (1f + depth)
    val rot = rotationDeg * PI.toFloat() / 180f
    val steps = lobes * 24
    for (i in 0..steps) {
        val t = i.toFloat() / steps * 2f * PI.toFloat()
        val r = baseR * (1f + depth * cos(lobes * t))
        val a = t + rot
        val x = c + r * cos(a)
        val y = c + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** 二次贝塞尔取点（月桂茎曲线复用）。 */
private fun quadPoint(p0: Offset, p1: Offset, p2: Offset, t: Float): Offset {
    val u = 1f - t
    return Offset(
        u * u * p0.x + 2f * u * t * p1.x + t * t * p2.x,
        u * u * p0.y + 2f * u * t * p1.y + t * t * p2.y,
    )
}

/**
 * ARC-017 §4.1 · 日光放射（Sunburst Rays）—— 画布与 hero 卡的固定
 * 开场语汇。
 *
 * 白色楔形自画布低处（默认底部中心）呈扇形展开，白 on 米白（[ ] read
 * as light, not pattern」—— 一眼即逝，§1 / §7 Do「Keep the sunburst
 * white-on-off-white」）。零渐变模糊，纯平涂楔形 + 单一 alpha。
 *
 * @param color 射线色（默认白；深色档建议传 NightColors.Surface）
 * @param rays 射线数（默认 12，风格卡「faint sunburst rays」）
 * @param alpha 整体透明度（默认 0.6 —— 白 on 米白的「光感」上限）
 * @param originFractionX 放射原点横坐标比例（默认 0.5 底部中央）
 */
fun Modifier.posySunburst(
    color: Color = PosyLaurelColors.Surface,
    rays: Int = PosyLaurelDimens.SunburstRays,
    alpha: Float = PosyLaurelDimens.SunburstAlpha,
    originFractionX: Float = 0.5f,
): Modifier = drawBehind {
    val origin = Offset(size.width * originFractionX, size.height * 1.08f)
    val maxR = size.width * 1.6f + size.height
    val wedge = (2f * PI.toFloat() / rays) * 0.42f // 楔形张角占节距 42%
    val rayColor = color.copy(alpha = alpha)
    for (i in 0 until rays) {
        val a = (i + 0.5f) * 2f * PI.toFloat() / rays
        val path = Path().apply {
            moveTo(origin.x, origin.y)
            lineTo(origin.x + maxR * cos(a - wedge), origin.y + maxR * sin(a - wedge))
            lineTo(origin.x + maxR * cos(a + wedge), origin.y + maxR * sin(a + wedge))
            close()
        }
        drawPath(path, rayColor)
    }
}

/**
 * ARC-017 §4.2 · 贺卡柔影（plum 5% / r16 / y6）—— 白卡的唯一分离语汇。
 *
 * 风格卡 §4「Cards: white, no border, shadow plum 5% / r16 / y6」+
 * §7 Don't「Don't outline cards or add hairline borders; surfaces
 * separate by fill alone」—— 表面靠填充 + 这道极淡紫影分离，零描边。
 * [Modifier.posyCardShadow] 为静态版（AbyssCard / 行卡消费）。
 */
fun Modifier.posyCardShadow(
    shape: androidx.compose.ui.graphics.Shape,
    elevation: Dp = PosyLaurelDimens.ShadowOffsetY,
): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    val yOffset = elevation.toPx()
    when (outline) {
        is androidx.compose.ui.graphics.Outline.Rounded -> {
            // 圆角形态（本档全部消费面）：原生 BlurMaskFilter 表达 r16
            // 柔影，y6 平移 —— 装饰层合法持有，与玻璃 blur 渲染管线无关。
            // Outline.Rounded 唯一属性是 roundRect（RoundRect 携带 bounds +
            // cornerRadius）。
            val rr = outline.roundRect
            // RoundRect 圆角为四角分立属性；统一圆角形态下四角同值，
            // 取左上角即整卡圆角。
            val cr = rr.topLeftCornerRadius
            drawContext.canvas.nativeCanvas.drawRoundRect(
                rr.left,
                rr.top + yOffset,
                rr.right,
                rr.bottom + yOffset,
                cr.x,
                cr.y,
                android.graphics.Paint().apply {
                    color = PosyLaurelColors.ShadowTint.copy(
                        alpha = PosyLaurelDimens.ShadowAlpha,
                    ).toArgb()
                    isAntiAlias = true
                    maskFilter = android.graphics.BlurMaskFilter(
                        PosyLaurelDimens.ShadowBlur.toPx(),
                        android.graphics.BlurMaskFilter.Blur.NORMAL,
                    )
                },
            )
        }
        else -> {
            // 非圆角形态：DrawScope 平移描一次淡紫实心（柔降级，视觉
            // 语义保持「影子在下方」）。
            translate(top = yOffset) {
                drawOutline(
                    outline,
                    PosyLaurelColors.ShadowTint.copy(alpha = PosyLaurelDimens.ShadowAlpha),
                )
            }
        }
    }
}

/**
 * ARC-017 §4.6 · 按压态 = 表面下沉 2dp「沉进自己的柔影」。
 *
 * 风格卡未定义按压（§6 仅定义数据件态）；本档对齐 Tuft Tally 的位移
 * 语义（tuftPressIntoEdge 同构）但收敛幅度：直切下沉、零透明度变化、
 * 零涟漪（§1「celebratory」气质 —— 克制、无弹性语汇）。
 */
@Composable
fun Modifier.posyPressIntoShadow(
    interactionSource: MutableInteractionSource,
    offset: Dp = 2.dp,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val shift = if (pressed) offset else 0.dp
    return this.offset(x = 0.dp, y = shift)
}

/**
 * ARC-017 §4.3 · 向阳吉祥物（7 瓣扇贝 + 小脸）—— 每屏至多一次。
 *
 * 风格卡 §4 Mascot：「7-lobe scallop, depth 0.30, rotated 12°. Eyes
 * are 11.5%-width ink circles with a white glint; cheeks are coral at
 * 55%; mouth is a round-capped arc.」三表情：微笑（缺省）/ 惊叹（椭圆
 * 嘴）/ 困倦（弧线闭眼）。最小边长 36pt（[PosyLaurelDimens.
 * MascotMinSize]，调用方约束 —— Canvas 无法自拒小于该值的 size）。
 */
@Composable
fun PosyMascot(
    modifier: Modifier = Modifier,
    size: Dp = PosyLaurelDimens.MascotSize,
    mood: PosyMascotMood = PosyMascotMood.SMILE,
    petal: Color = PosyLaurelColors.Sunny,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val ink = PosyLaurelColors.Ink
        // 7 瓣 0.30 深，旋转 12°（风格卡 §4 原参数）
        drawPath(posyScallopPath(s, lobes = 7, depth = 0.30f, rotationDeg = 12f), petal)
        // 腮红：coral 55%，眼外侧下方
        val cheekR = s * 0.062f
        drawCircle(PosyLaurelColors.Coral.copy(alpha = 0.55f), cheekR, Offset(s * 0.31f, s * 0.56f))
        drawCircle(PosyLaurelColors.Coral.copy(alpha = 0.55f), cheekR, Offset(s * 0.69f, s * 0.56f))
        when (mood) {
            PosyMascotMood.SLEEPY -> {
                // 困倦：弧线闭眼（下弯弧）
                drawArc(
                    color = ink,
                    startAngle = 20f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(s * 0.36f, s * 0.42f),
                    size = androidx.compose.ui.geometry.Size(s * 0.10f, s * 0.07f),
                    style = Stroke(s * 0.026f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = ink,
                    startAngle = 20f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(s * 0.54f, s * 0.42f),
                    size = androidx.compose.ui.geometry.Size(s * 0.10f, s * 0.07f),
                    style = Stroke(s * 0.026f, cap = StrokeCap.Round),
                )
                // 小 o 嘴
                drawCircle(ink, s * 0.022f, Offset(s * 0.5f, s * 0.56f))
            }
            else -> {
                // 点眼：11.5% 宽 ink 圆 + 白 glint
                val eyeR = s * 0.0575f
                drawCircle(ink, eyeR, Offset(s * 0.41f, s * 0.47f))
                drawCircle(ink, eyeR, Offset(s * 0.59f, s * 0.47f))
                drawCircle(
                    PosyLaurelColors.Surface, eyeR * 0.32f,
                    Offset(s * 0.41f + eyeR * 0.30f, s * 0.47f - eyeR * 0.34f),
                )
                drawCircle(
                    PosyLaurelColors.Surface, eyeR * 0.32f,
                    Offset(s * 0.59f + eyeR * 0.30f, s * 0.47f - eyeR * 0.34f),
                )
                if (mood == PosyMascotMood.WOW) {
                    // 惊叹：椭圆嘴
                    drawOval(
                        color = ink,
                        topLeft = Offset(s * 0.472f, s * 0.53f),
                        size = androidx.compose.ui.geometry.Size(s * 0.056f, s * 0.075f),
                    )
                } else {
                    // 微笑：round-cap 弧
                    drawArc(
                        color = ink,
                        startAngle = 15f, sweepAngle = 150f, useCenter = false,
                        topLeft = Offset(s * 0.44f, s * 0.50f),
                        size = androidx.compose.ui.geometry.Size(s * 0.12f, s * 0.10f),
                        style = Stroke(s * 0.026f, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

/** 吉祥物表情（风格卡 §4 Moods：smile / wow / sleepy）。 */
enum class PosyMascotMood { SMILE, WOW, SLEEPY }

/**
 * ARC-017 §4.4 · 丁香坐垫扇贝（13 瓣 depth 0.09）—— 吉祥物的座席。
 *
 * 恒大于前方吉祥物（§4「always larger than the mascot in front of
 * it」）；参考图坐垫中央有一张困倦小脸（[showFace] 缺省开）。
 */
@Composable
fun PosyCushionBlob(
    modifier: Modifier = Modifier,
    size: Dp = PosyLaurelDimens.CushionSize,
    fill: Color = PosyLaurelColors.Lilac,
    showFace: Boolean = true,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        drawPath(posyScallopPath(s, lobes = 13, depth = 0.09f), fill)
        if (showFace) {
            val ink = PosyLaurelColors.Plum
            // 困倦闭眼弧（坐垫上的 tiny sleepy face）
            drawArc(
                color = ink,
                startAngle = 20f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(s * 0.40f, s * 0.46f),
                size = androidx.compose.ui.geometry.Size(s * 0.07f, s * 0.05f),
                style = Stroke(s * 0.016f, cap = StrokeCap.Round),
            )
            drawArc(
                color = ink,
                startAngle = 20f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(s * 0.53f, s * 0.46f),
                size = androidx.compose.ui.geometry.Size(s * 0.07f, s * 0.05f),
                style = Stroke(s * 0.016f, cap = StrokeCap.Round),
            )
            drawArc(
                color = ink,
                startAngle = 15f, sweepAngle = 150f, useCenter = false,
                topLeft = Offset(s * 0.465f, s * 0.52f),
                size = androidx.compose.ui.geometry.Size(s * 0.07f, s * 0.06f),
                style = Stroke(s * 0.016f, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * ARC-017 §4.5 · 扇贝徽章（9 瓣 depth 0.14，28~50pt）。
 *
 * 风格卡 §4 Scallop badge：「pastel fill with a semibold SF Symbol at
 * 38% size in the matching ink」—— Android 化以 Material 图标表达 38%
 * 位（[icon] 由调用方注入，配 [ink] 同系墨色）。
 */
@Composable
fun PosyScallopBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = PosyLaurelDimens.BadgeSize,
    fill: Color = PosyLaurelColors.CoralSoft,
    ink: Color = PosyLaurelColors.CoralDeep,
) {
    Box(modifier = modifier.size(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            drawPath(posyScallopPath(s, lobes = 9, depth = 0.14f), fill)
        }
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(size * 0.38f),
        )
    }
}

/**
 * ARC-017 §6 · 清单勾选扇贝（§6 Checklist：done = coral 扇贝 + 白勾；
 * pending = canvas 灰扇贝留空）。
 */
@Composable
fun PosyScallopTick(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    done: Boolean = true,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        drawPath(
            posyScallopPath(s, lobes = 9, depth = 0.14f),
            if (done) PosyLaurelColors.Coral else PosyLaurelColors.Hairline,
        )
        if (done) {
            // 白勾：两条 round-cap 线段（38% 位）
            val st = Stroke(s * 0.075f, cap = StrokeCap.Round)
            drawLine(
                color = PosyLaurelColors.Surface,
                start = Offset(s * 0.36f, s * 0.52f),
                end = Offset(s * 0.46f, s * 0.62f),
                strokeWidth = st.width,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = PosyLaurelColors.Surface,
                start = Offset(s * 0.46f, s * 0.62f),
                end = Offset(s * 0.66f, s * 0.40f),
                strokeWidth = st.width,
                cap = StrokeCap.Round,
            )
        }
    }
}

/**
 * ARC-017 §4.7 · 月桂枝（单枝）—— pale outlined laurel。
 *
 * 风格卡 §4 Laurel pair：「each branch is a curved stem with six pairs
 * of outlined elliptical leaves and one tip leaf; branch width ≈ 52% of
 * its height」—— 弯茎 + 6 对描边椭圆叶 + 1 顶尖叶；Laurel 粉 2.4pt
 * 描边、白填充叶身（outlined 语汇）。右枝 = [mirrored] 横向镜像。
 */
@Composable
fun PosyLaurelBranch(
    modifier: Modifier = Modifier,
    height: Dp = PosyLaurelDimens.LaurelHeight,
    mirrored: Boolean = false,
    stroke: Color = PosyLaurelColors.Laurel,
) {
    Canvas(
        modifier = modifier
            .size(width = height * 0.52f, height = height),
    ) {
        val w = size.width
        val h = size.height
        val strokePx = PosyLaurelDimens.LaurelStroke.toPx() * (h / 64.dp.toPx())
        val leafFill = PosyLaurelColors.Surface
        val drawBranch: DrawScope.() -> Unit = {
            // 弯茎：底部外侧起笔，向内上扬收于顶点
            val p0 = Offset(w * 0.86f, h * 0.97f)
            val p1 = Offset(w * 0.02f, h * 0.70f)
            val p2 = Offset(w * 0.55f, h * 0.03f)
            val stem = Path().apply {
                moveTo(p0.x, p0.y)
                quadraticTo(p1.x, p1.y, p2.x, p2.y)
            }
            drawPath(stem, stroke, style = Stroke(strokePx, cap = StrokeCap.Round))
            // 六对叶：沿茎 t=0.14..0.84 均布，左右各一片（旋转描边椭圆）
            for (i in 0 until 6) {
                val t = 0.14f + i * 0.14f
                val c = quadPoint(p0, p1, p2, t)
                val tangent = quadPoint(p0, p1, p2, (t + 0.01f)) - c
                val angle = kotlin.math.atan2(tangent.y, tangent.x) * 180f / PI.toFloat()
                val leafLen = h * 0.115f * (1f - t * 0.25f)
                val leafWid = leafLen * 0.52f
                // 外侧叶（茎凸侧）
                rotate(angle - 52f, pivot = c) {
                    drawOval(
                        color = stroke,
                        topLeft = Offset(c.x - leafLen, c.y - leafWid / 2f),
                        size = androidx.compose.ui.geometry.Size(leafLen * 2f, leafWid),
                        style = Stroke(strokePx * 0.8f),
                    )
                    drawOval(
                        color = leafFill,
                        topLeft = Offset(c.x - leafLen, c.y - leafWid / 2f),
                        size = androidx.compose.ui.geometry.Size(leafLen * 2f, leafWid),
                    )
                }
                // 内侧叶（茎凹侧）
                rotate(angle + 52f, pivot = c) {
                    drawOval(
                        color = stroke,
                        topLeft = Offset(c.x - leafLen * 0.9f, c.y - leafWid / 2f),
                        size = androidx.compose.ui.geometry.Size(leafLen * 1.8f, leafWid),
                        style = Stroke(strokePx * 0.8f),
                    )
                    drawOval(
                        color = leafFill,
                        topLeft = Offset(c.x - leafLen * 0.9f, c.y - leafWid / 2f),
                        size = androidx.compose.ui.geometry.Size(leafLen * 1.8f, leafWid),
                    )
                }
            }
            // 顶尖叶：沿茎末切线方向
            val tip = quadPoint(p0, p1, p2, 1f)
            val tipTangent = tip - quadPoint(p0, p1, p2, 0.96f)
            val tipAngle = kotlin.math.atan2(tipTangent.y, tipTangent.x) * 180f / PI.toFloat()
            rotate(tipAngle + 24f, pivot = tip) {
                drawOval(
                    color = stroke,
                    topLeft = Offset(tip.x, tip.y - h * 0.045f),
                    size = androidx.compose.ui.geometry.Size(h * 0.16f, h * 0.09f),
                    style = Stroke(strokePx * 0.8f),
                )
                drawOval(
                    color = leafFill,
                    topLeft = Offset(tip.x, tip.y - h * 0.045f),
                    size = androidx.compose.ui.geometry.Size(h * 0.16f, h * 0.09f),
                )
            }
        }
        if (mirrored) {
            scale(scaleX = -1f, scaleY = 1f) { drawBranch() }
        } else {
            drawBranch()
        }
    }
}

/**
 * ARC-017 §4.7 · 月桂对（左枝 + 右枝镜像）—— 给每屏恰一个数字加冕。
 *
 * 风格卡 §3「A laurel figure always pairs a coral numeral with an
 * 17–18pt semibold ink caption directly beneath」（[PosyHeroFigure]
 * 的组成件）。
 */
@Composable
fun PosyLaurelPair(
    modifier: Modifier = Modifier,
    height: Dp = PosyLaurelDimens.LaurelHeight,
    stroke: Color = PosyLaurelColors.Laurel,
) {
    androidx.compose.foundation.layout.Row(modifier = modifier) {
        PosyLaurelBranch(height = height, stroke = stroke)
        androidx.compose.foundation.layout.Spacer(
            modifier = Modifier.size(width = height * 0.30f, height = height),
        )
        PosyLaurelBranch(height = height, mirrored = true, stroke = stroke)
    }
}

/**
 * ARC-017 §4.8 · 环游丝带（Ribbon）—— 产品唯一饱和红。
 *
 * #F0525C、15pt 宽、圆头端点，一条三段贝塞尔的环游曲线，恒画在
 * 吉祥物 / 插图**后面**（§1「swings behind the illustration」）。
 * §2「the ribbon stroke and the 11pt notification dot. Nothing
 * else.」—— 禁用于按钮 / 文字 / 图表。
 */
@Composable
fun PosyRibbon(
    modifier: Modifier = Modifier,
    width: Dp = 160.dp,
    height: Dp = 96.dp,
    color: Color = PosyLaurelColors.Ribbon,
) {
    Canvas(modifier = modifier.size(width = width, height = height)) {
        val w = size.width
        val h = size.height
        val strokeW = PosyLaurelDimens.RibbonWidth.toPx() * (w / 160.dp.toPx())
        val path = Path().apply {
            moveTo(w * 0.02f, h * 0.88f)
            cubicTo(w * 0.18f, h * 0.52f, w * 0.46f, h * 1.02f, w * 0.68f, h * 0.66f)
            cubicTo(w * 0.86f, h * 0.38f, w * 0.72f, h * 0.04f, w * 0.44f, h * 0.16f)
            cubicTo(w * 0.22f, h * 0.26f, w * 0.30f, h * 0.62f, w * 0.56f, h * 0.46f)
        }
        drawPath(path, color, style = Stroke(strokeW, cap = StrokeCap.Round))
    }
}
