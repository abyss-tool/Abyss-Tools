package com.abyss.tools.core.designsystem.theme.candywheel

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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import kotlin.math.cos
import kotlin.math.sin

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-021 §4 · Candy Wheel 装饰件 —— 糖果机身画布 / 投影 / 按压 / 格栅
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡 §1 的机身纪律（「moulded candy plastic」）：
 *  - **机身画布**：整屏单色糖果塑料（五机身之一）+ 3% 单色颗粒 +
 *    6pt 内缩 1pt 亮倒角（r44）+ 四角 8pt 螺丝 —— 一台摸得到的掌上
 *    糖果机；外观无关（单模设备脸，明暗同值）；
 *  - **投影纪律**：全系统唯一投影在控制环（black 25% / r12 / y6，
 *    §2「Drop black 25% / r12 / y6」）；卡 / 窗 / 开关零投影，靠
 *    发丝线与色阶分离；
 *  - **按压**：keys scale 0.97（§6「Pressed: keys scale 0.97,
 *    shadow y6 → y2」—— 缩放纪律，投影收敛由 [candyWheelRingShadow]
 *    的 blur/offset 参数在消费点表达）；
 *  - **禁用**：40% 不透明度同色（§6，[CandyWheelColors.DisabledOpacity]）。
 *
 * 动效均受 [rememberReducedMotion] 总闸约束（命中即直切，fail-open）。
 */

/**
 * 糖果机身画布绘制内核（drawBehind 消费 —— AbyssRoot / PagingShellRoot
 * 底色位与标本位同构复用）。
 *
 * 四笔：① 机身平涂；② 3% 单色颗粒（4dp 栅格步长、确定性伪随机 ——
 * 同屏稳定不闪帧）；③ 6pt 内缩 1pt 亮倒角（r44 圆角描边）；④ 四角
 * 8pt 螺丝（深一档圆 + 一字槽）。全部按容器尺寸参数化 —— 不硬编码
 * 绝对坐标。
 */
internal fun DrawScope.drawCandyWheelCanvas(body: CandyWheelBody) {
    // ① 机身平涂（模塑糖果塑料，无渐变 —— §7 Don't「Never use body
    //    gradients」）
    drawRect(color = body.color, size = size)

    // ② 3% 单色颗粒：4dp 栅格、确定性散点（同种子同图案，重组不闪）
    val step = CandyWheelDimens.GrainStep.toPx()
    if (step > 0f) {
        val grain = Color.Black.copy(alpha = CandyWheelColors.GrainAlpha)
        val cols = (size.width / step).toInt() + 2
        val rows = (size.height / step).toInt() + 2
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                // 确定性散点：约 1/4 栅格位有颗粒，偏移由行列散列
                val hash = (row * 73856093) xor (col * 19349663)
                if (hash and 3 == 0) {
                    val jitterX = ((hash ushr 4) and 0xF) / 15f * step
                    val jitterY = ((hash ushr 8) and 0xF) / 15f * step
                    drawCircle(
                        color = grain,
                        radius = 0.8f,
                        center = Offset(col * step + jitterX, row * step + jitterY),
                    )
                }
            }
        }
    }

    // ③ 1pt 亮倒角：6pt 内缩、r44 圆角描边（模塑边缘的高光）
    val insetPx = CandyWheelDimens.BevelInset.toPx()
    val bevelRadius = CandyWheelDimens.DeviceRadius.toPx() - insetPx
    drawRoundRect(
        color = body.bevel,
        topLeft = Offset(insetPx, insetPx),
        size = androidx.compose.ui.geometry.Size(
            size.width - insetPx * 2f,
            size.height - insetPx * 2f,
        ),
        cornerRadius = CornerRadius(
            bevelRadius.coerceAtLeast(1f),
            bevelRadius.coerceAtLeast(1f),
        ),
        style = Stroke(width = CandyWheelDimens.BevelWidth.toPx()),
    )

    // ④ 四角 8pt 螺丝：深一档圆 + 一字槽（模塑件的固定件语汇）
    val screw = CandyWheelDimens.ScrewSize.toPx()
    val inset = CandyWheelDimens.ScrewInset.toPx()
    val dark = body.well
    val light = body.bevel
    val corners = listOf(
        Offset(inset, inset),
        Offset(size.width - inset - screw, inset),
        Offset(inset, size.height - inset - screw),
        Offset(size.width - inset - screw, size.height - inset - screw),
    )
    corners.forEach { corner ->
        drawCircle(
            color = dark,
            radius = screw / 2f,
            center = Offset(corner.x + screw / 2f, corner.y + screw / 2f),
        )
        drawCircle(
            color = light,
            radius = screw / 2f,
            center = Offset(corner.x + screw / 2f, corner.y + screw / 2f),
            style = Stroke(width = CandyWheelDimens.BevelWidth.toPx()),
        )
        // 一字槽（45° 斜线）
        val cx = corner.x + screw / 2f
        val cy = corner.y + screw / 2f
        val r = screw / 4f
        drawLine(
            color = light,
            start = Offset(cx - r * cos(0.7854f), cy - r * sin(0.7854f)),
            end = Offset(cx + r * cos(0.7854f), cy + r * sin(0.7854f)),
            strokeWidth = CandyWheelDimens.BevelWidth.toPx(),
        )
    }
}

/**
 * ARC-021 §4.2 · 糖果机身画布修饰符 —— 整屏模塑塑料观感。
 *
 * 画在底色之上、内容之下（含底栏之后）；机身子档经
 * [LocalCandyWheelBody] 在组合期读取（AbyssTheme 注入，缺省青机身）
 * 后捕获进 drawBehind —— draw lambda 内不可读 CompositionLocal。
 * 挂画布根 Box（AbyssRoot / PagingShellRoot 背景链 candyWheel 分支）。
 * 外观无关（单模设备脸 —— 无 dark 参数，风格卡 §1 原值裁决）。
 */
@Composable
fun Modifier.candyWheelCanvas(): Modifier {
    val body = LocalCandyWheelBody.current
    return drawBehind {
        drawCandyWheelCanvas(body = body)
    }
}

/**
 * ARC-021 §6 · 按压缩放 —— 本档唯一按压语义。
 *
 * 风格卡 §6：「Pressed: keys scale 0.97」—— 按压只做 0.97 缩放，
 * 松手弹簧回 1.0（stiffness [CandyWheelDimens.PressSpringStiffness]）。
 * 复用本仓 interactionSource 同构签名（涟漪让位给缩放，与前档纪律
 * 同构）。reduced motion 命中时直切不弹（fail-open）。
 */
@Composable
fun Modifier.candyWheelPressScale(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val target = if (pressed) CandyWheelDimens.PressScale else 1f
    val scale: Float = if (reduced) {
        target
    } else {
        animateFloatAsState(
            targetValue = target,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = CandyWheelDimens.PressSpringStiffness.toFloat(),
            ),
            label = "candy_wheel_press",
        ).value
    }
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * ARC-021 §4.3 · 控制环投影 —— 全系统唯一投影（风格卡 §2「Drop
 * black 25% / r12 / y6」）。
 *
 * black 25%、模糊 r12、纵偏移 y6；仅控制环语汇（本档底栏的环语汇）
 * 允许投影，其余表面零投影。按压收敛语义（§6 shadow y6 → y2）由
 * 消费点传更小 offsetY/blurRadius 表达。
 */
fun Modifier.candyWheelRingShadow(
    shape: Shape,
    shadow: Color = Color.Black.copy(alpha = CandyWheelDimens.RingShadowAlpha),
    offsetY: Dp = CandyWheelDimens.RingShadowOffsetY,
    blurRadius: Dp = CandyWheelDimens.RingShadowBlur,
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

/**
 * ARC-021 §4.4 · 扬声器格栅（视觉件）—— 机身硬件语汇的 Canvas 载体。
 *
 * 风格卡 §4：「Grille: 120×30pt, 2pt holes, body −30%」—— 两排 2pt
 * 圆孔阵列；宽高经 [modifier] 尺寸参数化（默认 120×30pt 原值），孔
 * 距按孔数均分（spec §3 登记的派生：卡内未给孔距）。零描边零投影
 *（模塑件开口）。
 */
@Composable
fun CandyWheelGrille(
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
    rows: Int = 2,
    holesPerRow: Int = 12,
) {
    Canvas(modifier = modifier) {
        val hole = CandyWheelDimens.GrilleHole.toPx()
        val pitchX = size.width / holesPerRow
        val pitchY = size.height / rows
        for (row in 0 until rows) {
            for (col in 0 until holesPerRow) {
                drawCircle(
                    color = body.grille,
                    radius = hole / 2f,
                    center = Offset(
                        pitchX * (col + 0.5f),
                        pitchY * (row + 0.5f),
                    ),
                )
            }
        }
    }
}
