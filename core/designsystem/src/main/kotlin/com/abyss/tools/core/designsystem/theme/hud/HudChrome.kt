package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * N-UI-008 §4.5 · 深渊 HUD 样貌升级 chrome（M5）。
 *
 * 全部为**静态几何绘制**（零持续 invalidation、无 pointerInput）：
 *  - [drawHudGlobalChrome]：全屏顶部红→黑纵向辉光 + 3dp 粗横带 + 左右
 *    2dp 侧竖轨 + 四角 L 角标，单笔 [DrawScope] 直画（无 Path 重建，
 *    §8 性能预算）；
 *  - [hudPanelChrome]：切角面板描边 + 四角角标（[drawWithContent] 叠加，
 *    与既有赛博档面板语汇同构但只消费 `hud.*` 令牌）；
 *  - [HudHexRadar]：六边形雷达盘（复用 [HudShapes.hexagonVertices]
 *    纯函数，青色内环 + 指针）。
 *
 * 隔离纪律：本文件只读 [HudTokens]，不向任何既有 Local / pref 回写；
 * 非 HUD 态调用方不得组合本件（消费面在 `LocalHudTheme.current != null`
 * 分支内），关闭态零额外绘制（AC-1）。
 */
object HudChrome {
    /** 顶部红→黑纵向辉光终点高度占比（§4.5）。 */
    const val GlowEndFraction = 0.42f

    /** 辉光顶 alpha（§4.5）。 */
    const val GlowTopAlpha = 0.28f

    /** 页顶 / 章节头 / 页头粗横带高度（§4.5）。 */
    val BandHeight = 3.dp

    /** 粗横带 alpha（§4.5）。 */
    const val BandAlpha = 0.55f

    /** 左右侧竖轨 / 信息行行首竖条宽度（§4.5）。 */
    val SideRailWidth = 2.dp

    /** 四角 L 角标臂长（§4.5）。 */
    val CornerArm = 10.dp

    /** 六边形雷达外接圆半径（§4.5）。 */
    val HexRadius = 14.dp

    /** 常规描边宽度（§4.5）。 */
    val StrokeWidth = 1.dp

    /** HIGH_CONTRAST 档加粗描边宽度（§4.5）。 */
    val StrokeThick = 2.dp

    /** 按动效档解析描边宽度（HIGH_CONTRAST → 2dp，其余 1dp）。 */
    fun strokeWidth(thick: Boolean): Dp = if (thick) StrokeThick else StrokeWidth
}

/**
 * 切角面板 chrome：描边 + 四角角标。
 *
 * 修饰符**不内含 clip** —— 调用方按需先 `clip(shape)` 裁内容，本件叠加
 * 在裁剪之外绘制，保证切角处的 L 角标仍可见（与 AbyssCard Surface /
 * Glass Surface 的内层 clip 互补，不重复裁剪）。
 */
fun Modifier.hudPanelChrome(
    shape: Shape,
    thick: Boolean = false,
    tokens: HudTokens = HudTokens,
): Modifier = this.drawWithContent {
    drawContent()
    val stroke = HudChrome.strokeWidth(thick).toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    drawOutline(outline, color = tokens.Stroke, style = Stroke(stroke))
    drawHudCornerArms(tokens.Stroke, stroke)
}

/**
 * 全屏 HUD chrome：顶部辉光 + 粗横带 + 侧竖轨 + 四角角标。
 *
 * 由 [hudBackdrop] 的单个 `drawBehind` 在底色 / 栅格 / 扫描线之后调用，
 * 每屏只画一次（§8），不 per-item 绘制。
 */
fun DrawScope.drawHudGlobalChrome(
    tokens: HudTokens,
    profile: HudMotionProfile,
) {
    val width = size.width
    val height = size.height
    // 1. 顶部红→黑纵向辉光（GlowTopAlpha → 透明，止于 42% 高度）
    val glowHeight = height * HudChrome.GlowEndFraction
    if (glowHeight > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    tokens.Red.copy(alpha = HudChrome.GlowTopAlpha),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = glowHeight,
            ),
            size = Size(width, glowHeight),
        )
    }
    // 2. 页顶 3dp 粗横带（结构主红，不随动效档闪烁）
    drawRect(
        color = tokens.Red.copy(alpha = HudChrome.BandAlpha),
        size = Size(width, HudChrome.BandHeight.toPx()),
    )
    // 3. 左右侧竖轨（2dp；与信息行行首竖条同宽同色）
    val rail = HudChrome.SideRailWidth.toPx()
    drawRect(color = tokens.Stroke, size = Size(rail, height))
    drawRect(
        color = tokens.Stroke,
        topLeft = Offset(width - rail, 0f),
        size = Size(rail, height),
    )
    // 4. 四角 L 角标（HIGH_CONTRAST 档随 strokeThick 加粗）
    val stroke = HudChrome.strokeWidth(profile.strokeThick).toPx()
    drawHudCornerArms(tokens.Stroke, stroke)
}

/** 四角 L 角标（确定性端点，无运行期随机）。 */
private fun DrawScope.drawHudCornerArms(color: Color, stroke: Float) {
    val arm = HudChrome.CornerArm.toPx()
    val inset = stroke / 2f
    val right = size.width - inset
    val bottom = size.height - inset
    // 左上
    drawLine(color, Offset(inset, inset), Offset(inset + arm, inset), stroke)
    drawLine(color, Offset(inset, inset), Offset(inset, inset + arm), stroke)
    // 右上
    drawLine(color, Offset(right, inset), Offset(right - arm, inset), stroke)
    drawLine(color, Offset(right, inset), Offset(right, inset + arm), stroke)
    // 左下
    drawLine(color, Offset(inset, bottom), Offset(inset + arm, bottom), stroke)
    drawLine(color, Offset(inset, bottom), Offset(inset, bottom - arm), stroke)
    // 右下
    drawLine(color, Offset(right, bottom), Offset(right - arm, bottom), stroke)
    drawLine(color, Offset(right, bottom), Offset(right, bottom - arm), stroke)
}

/**
 * 六边形雷达盘（纯装饰）：青色外六边形 + 内环 + 指针。
 *
 * 不进无障碍树（[clearAndSetSemantics]）、无 pointerInput（穿透点击），
 * 尺寸由 [HudChrome.HexRadius] 冻结（直径 28dp），调用方可按需外包
 * `Modifier.size(...)` 放缩。
 */
@Composable
fun HudHexRadar(modifier: Modifier = Modifier) {
    val hud = LocalHudTheme.current ?: return
    val tokens = hud.tokens
    Canvas(
        modifier = modifier
            .size(HudChrome.HexRadius * 2)
            .clearAndSetSemantics { },
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = HudChrome.HexRadius.toPx()
        val stroke = HudChrome.StrokeWidth.toPx()
        val vertices = HudShapes.hexagonVertices(
            center = center,
            radius = radius,
            startAngleDeg = -90f,
        )
        val hex = Path().apply {
            moveTo(vertices[0].x, vertices[0].y)
            for (i in 1 until vertices.size) {
                lineTo(vertices[i].x, vertices[i].y)
            }
            close()
        }
        drawPath(hex, tokens.Cyan, style = Stroke(stroke))
        drawCircle(
            color = tokens.Cyan.copy(alpha = 0.45f),
            radius = radius * 0.45f,
            center = center,
            style = Stroke(stroke),
        )
        // 指针：自中心指向正上方（参考图雷达盘静态读数语汇）
        drawLine(
            color = tokens.Cyan,
            start = center,
            end = Offset(center.x, center.y - radius * 0.72f),
            strokeWidth = stroke,
        )
    }
}
