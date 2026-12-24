package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * N-UI-008 §4.5 · 深渊 HUD 样貌升级 chrome（M5 → §17 视觉精化 → §18 鲜艳化
 * → §20 无边框 → **§28 视频贴近重构**）。
 *
 * 全部为**静态几何绘制**（零持续 invalidation、无 pointerInput）：
 *  - [hudPanelChrome]：§28 起恢复为**面板锁定框** —— 1dp 线族描边（内缩
 *    半线宽，切角处不出界）+ 左上角顶缘实心色签；与参考视频「细线描边 +
 *    斜切面板」同构。§20（2026-12-14「取消掉所有边框但保留原本布局」）
 *    的全直通退役 —— 本批用户明确指令「让其更加贴近这段视频，允许完全
 *    重构结构，UI，风格」，线宽回到 1dp 细线（§17 的粗角标 + 角位方点
 *    堆叠语汇不回潮，规避 §18「装饰互相遮挡」病灶）；
 *  - [drawHudSteppedRule]：§28 阶梯分隔线（参考视频「左高右低 + 中段
 *    45° 跌落」的粗分隔线语汇），章节头 / 页头 / 页顶装饰条共用；
 *  - [drawHudGlobalChrome]：全屏顶部线→黑纵向辉光（单笔 [DrawScope]
 *    直画，无 Path 重建，§8 性能预算）；
 *  - [HudHexRadar]：§28 起为**圆形雷达盘**（外环 + 内接六边形网格 + 四向
 *    准星刻度 + 导航指针；函数名沿用 —— 消费锚点 / 地标 / 门禁同构保持）；
 *  - [drawHudDotStrip]：点阵数据流带（胶片孔式方点行，纯装饰；页顶装饰条
 *    唯一装配点）。
 *
 * 合并批次（赛博朋克2077 = 深渊HUD主线）：结构线色不固定读
 * [HudTokens.Red]，由调用方传入强调色线族色（HUD 作用域内 =
 * `MaterialTheme.colorScheme.primary`，随 [CyberpunkAccent][com.abyss.tools.core.designsystem.theme.CyberpunkAccent]
 * 整档换装 + 420ms 过渡）。
 *
 * §30 高对比霓虹重构（2026-12-24）：chrome 透明度族随「霓虹实色」批次
 * 整体重定标 —— 描边 0.85 → **1.0 实色**、粗横带 0.80 → 0.92、点阵带
 * 0.70 → 0.85、顶辉光 0.28 → 0.32；扫描线 4% → 7%（CRT 纹理回归可见
 * 档，步距 4dp → 3dp 见 [HudBackdropChrome]）；栅格 20% 维持（基座
 * 压暗后读感自然变硬）。全部纯静态几何绘制纪律不变（零持续
 * invalidation、无 pointerInput）。
 *
 * 隔离纪律：本文件不向任何既有 Local / pref 回写；非 HUD 态调用方不得
 * 组合本件（消费面在 `LocalHudTheme.current != null` 分支内），关闭态零
 * 额外绘制（AC-1）。
 */
object HudChrome {
    /** 顶部线→黑纵向辉光终点高度占比（§4.5）。 */
    const val GlowEndFraction = 0.42f

    /** 辉光顶 alpha（§4.5；§30：0.28 → 0.32 —— 顶缘辉光随实色批次
     *  同步提浓一档）。 */
    const val GlowTopAlpha = 0.32f

    /** 页顶 / 章节头 / 页头粗横带高度（§4.5）。 */
    val BandHeight = 3.dp

    /** 粗横带 alpha（§18 鲜艳化：0.55 → 0.80；**§30 实色**：0.80 → 0.92
     *  —— 阶梯分隔线近实色，雾感清除）。 */
    const val BandAlpha = 0.92f

    /** 左右侧竖轨 / 信息行行首竖条宽度（§4.5）。 */
    val SideRailWidth = 2.dp

    /** 四角 L 角标臂长（§4.5；§17 锁定框语汇；§20 起仅作几何冻结值
     *  保留 —— 锁定框绘制退役，本 token 无消费方）。 */
    val CornerArm = 10.dp

    /** 点阵数据流带：方点边长（§17：纯装饰，不承载信息）。 */
    val DotSize = 3.dp

    /** 点阵数据流带：方点间距（§17）。 */
    val DotGap = 5.dp

    /** 点阵数据流带 alpha（§18 鲜艳化：0.45 → 0.70；§30 实色：0.70 →
     *  0.85，随强调色换装）。 */
    const val DotAlpha = 0.85f

    /** 雷达盘外接圆半径（§4.5；缺省直径 28dp，调用方可外包 size 放缩）。 */
    val HexRadius = 14.dp

    /** 常规描边宽度（§4.5）。 */
    val StrokeWidth = 1.dp

    /** HIGH_CONTRAST 档加粗描边宽度（§4.5）。 */
    val StrokeThick = 2.dp

    // ── 合并批次 · 强调色线族透明度族 ──────────────────────────────────
    // §16 红艳修订：强调色线族切角描边曾冻结 55%；§18 鲜艳化：55% → 85%
    // —— 暗底混色发糊的口径修正；§28 面板锁定框恢复后本 alpha 即面板描边
    // 实发值（细线 1dp，靠线宽而非透明度控制轻重）。

    /** 背景栅格线 alpha（= HudTokens.GridLine 同口径 20%；§27 方格回归；
     *  §30 基座压暗后同一 20% 在更黑底上读感更硬，维持不动）。 */
    const val GridLineAlpha = 0.20f

    /** 扫描线 alpha（= HudTokens.ScanLine 同口径 **7%**；§30：4% 近黑底
     *  不可感 → CRT 纹理回归可见档；步距同步 4dp → 3dp，见
     *  [HudBackdropChrome.ScanStep]）。 */
    const val ScanLineAlpha = 0.07f

    /** 切角描边 alpha（强调色线族口径；§18 鲜艳化 0.55 → 0.85；**§30
     *  实色到顶 0.85 → 1.0** —— 零 alpha 雾感，与冻结红族
     *  [HudTokens.Stroke] 双双到顶；§28 面板锁定框 / 舰坞括号框共用）。 */
    const val StrokeAlpha = 1.00f

    /** HUD 内容顶部净空（= [HudOverlayChrome.Height]，页顶装饰条总高；由
     *  App 壳 AbyssRoot 开启态内容舱挂载，关闭态零消费）。**惰性求值** ——
     *  两个常量对象互相引用（装饰条高度表读本对象的 RuleHeight / DotSize），
     *  做成 getter 避免类初始化环读到半初始化值。 */
    val ContentTopClearance: Dp get() = HudOverlayChrome.Height

    /** 信息行行首竖条高度（§5.1 锚点 2）。 */
    val InfoRowTickHeight = 14.dp

    // ── §28 视频贴近重构 · 面板 / 分隔线 chrome ─────────────────────────

    /** 阶梯分隔线高度（左高右低两级 + 中段 45° 跌落）。 */
    val RuleHeight = 8.dp

    /** 阶梯分隔线左段（高段）宽度占比。 */
    const val RuleStepFraction = 0.46f

    /** 面板顶缘实心色签宽度（左上角内缘，与描边同色）。 */
    val TabWidth = 12.dp

    /** 标题签水平内距。 */
    val TabInsetHorizontal = 10.dp

    /** 标题签垂直内距。 */
    val TabInsetVertical = 2.dp

    /** 章节头标题行与阶梯分隔线间距。 */
    val RuleTopGap = 3.dp

    /** 雷达内六边形网格半径占比。 */
    const val RadarGridFraction = 0.74f

    /** 雷达内六边形网格 alpha。 */
    const val RadarGridAlpha = 0.38f

    /** 雷达准星刻度长度占比（外环向内）。 */
    const val RadarTickFraction = 0.24f

    /** 面板行首粗竖条宽度（行卡 / 动作按钮的左舷强调条）。 */
    val RowBarWidth = 3.dp

    /** §29 面板霓虹辉光：外层辉光描边宽度（海报「细线描边 + 微弱外发光」）。 */
    val PanelGlowOuterWidth = 3.dp

    /** §29 面板霓虹辉光：内层辉光描边宽度。 */
    val PanelGlowInnerWidth = 2.dp

    /** §29 面板霓虹辉光：外层 alpha（与 [paint][drawHudPanelFrame] 原 alpha
     *  相乘 —— 未选/选中档辉光强度保持相对层级）。 */
    const val PanelGlowOuterAlpha = 0.14f

    /** §29 面板霓虹辉光：内层 alpha（同外层口径）。 */
    const val PanelGlowInnerAlpha = 0.28f

    /** 强调色换装过渡时长（animateHudScheme 消费；减弱动效降级直切）。 */
    const val AccentSwapDurationMs: Int = 420

    /** 按动效档解析描边宽度（HIGH_CONTRAST → 2dp，其余 1dp）。 */
    fun strokeWidth(thick: Boolean): Dp = if (thick) StrokeThick else StrokeWidth
}

/**
 * 切角面板 chrome —— §28 起为**面板锁定框** + **§29 霓虹辉光**：线族
 * 1dp 描边 + 左上角顶缘实心色签（[drawHudPanelFrame]），描边之下垫两层
 * 低透明度宽描边（海报「细线描边 + 微弱外发光」语汇）。
 *
 * 退役史：M5 首发为「连续切角描边 + 四角 L 角标」；§17 参考图精化加
 * 顶缘实心色签 / 角位方点；§18 鲜艳化提浓；§20（2026-12-14 用户指令
 * 「取消掉所有边框但保留原本布局」）锁定框整族退役改直通；**§28**（2026-12-21
 * 用户指令「让其更加贴近这段视频，允许完全重构结构，UI，风格」）恢复
 * 描边 —— 本批只取参考视频的「细线轮廓 + 色签」两要素，§17 粗角标 /
 * 角位方点（§18「装饰互相遮挡」病灶源）不回潮。签名与调用面零改动
 * （十处消费锚点 / 地标 / 门禁同构保持）。§29（2026-12-23，用户指令
 * 「根据海报继续优化赛博朋克2077主题」）：主描边外增辉光双层。
 *
 * 绘制纪律：`drawWithContent` 叠加层（描边在内容之上，不占布局空间）；
 * 描边**内缩半线宽** —— 线心贴 bounds 内缘，切角处不出界、不被外层
 * clip 削边（辉光各层同纪律，线心各缩各自半宽）。组合期取色，
 * DrawScope 内零主题读取；参数不变时经 `remember` 复用同一绘制节点
 * （零逐帧重建）。关闭态（LocalHudTheme = null）直通。
 *
 * @param shape 面板形状（右上 / 左下切角轮廓，左上角须为直角以容纳色签）。
 * @param thick HIGH_CONTRAST 档加粗至 2dp 且**关辉光**（炫光关闭口径）。
 * @param line 结构线色（HUD 作用域内传 `MaterialTheme.colorScheme.primary`）。
 */
@Composable
fun Modifier.hudPanelChrome(
    shape: Shape,
    thick: Boolean = false,
    line: Color,
): Modifier {
    if (LocalHudTheme.current == null) return this
    val stroke = HudChrome.strokeWidth(thick)
    val paint = line.copy(alpha = HudChrome.StrokeAlpha)
    return remember(shape, stroke, paint, thick) {
        this.drawWithContent {
            drawContent()
            drawHudPanelFrame(shape, paint, stroke.toPx(), glow = !thick)
        }
    }
}

/**
 * 面板锁定框绘制（§28 → §29 海报贴近增辉光）：主描边之下垫两层霓虹
 * 辉光（外 3dp / 内 2dp，各乘 [paint] 原 alpha 的 [HudChrome.PanelGlowOuterAlpha]
 * / [HudChrome.PanelGlowInnerAlpha]）+ 内缩半线宽的 1dp 线族描边 + 左上角
 * 顶缘实心色签。
 *
 * 纯几何直画（无运行期随机、静态零 invalidation）；[tab] 传 false 时
 * 只画描边（供四角全切的八边形 / 六边形 —— 左上角本身是斜边，色签会
 * 伸出轮廓）；[glow] 传 false 时只画主描边（HIGH_CONTRAST 炫光关闭口径）。
 *
 * @param paint 描边色（调用方已按 [HudChrome.StrokeAlpha] 调配透明度；
 *  辉光各层 alpha 与之相乘 —— 未选 / 选中档辉光保持相对层级）。
 * @param strokePx 主描边线宽（px）。
 * @param tab 左上角顶缘色签开关。
 * @param glow 霓虹辉光双层开关（§29；HIGH_CONTRAST 档关）。
 */
fun DrawScope.drawHudPanelFrame(
    shape: Shape,
    paint: Color,
    strokePx: Float,
    tab: Boolean = true,
    glow: Boolean = true,
) {
    // §29 海报贴近：辉光双层打底 —— 外 3dp ×（alpha·0.14）+ 内 2dp ×
    //（alpha·0.28）；线心各内缩各自半宽（最宽档也不越 bounds，与主描边
    // 同纪律）。纯静态（无动画、无逐帧重绘）。
    if (glow) {
        drawHudFramePass(
            shape,
            paint.copy(alpha = paint.alpha * HudChrome.PanelGlowOuterAlpha),
            HudChrome.PanelGlowOuterWidth.toPx(),
        )
        drawHudFramePass(
            shape,
            paint.copy(alpha = paint.alpha * HudChrome.PanelGlowInnerAlpha),
            HudChrome.PanelGlowInnerWidth.toPx(),
        )
    }
    drawHudFramePass(shape, paint, strokePx)
    if (tab) {
        val innerW = size.width - strokePx
        val innerH = size.height - strokePx
        if (strokePx <= 0f || innerW <= 0f || innerH <= 0f) return
        val half = strokePx / 2f
        val tabW = HudChrome.TabWidth.toPx().coerceAtMost(innerW)
        val tabH = HudChrome.BandHeight.toPx().coerceAtMost(innerH)
        drawRect(paint, topLeft = Offset(half, half), size = Size(tabW, tabH))
    }
}

/**
 * 单层内缩描边通道（[drawHudPanelFrame] 的辉光 / 主描边共用）：内缩
 * 一个线宽的轮廓（切角形状 → Outline.Generic 自带 Path；圆角 / 直角
 * 轮廓 → 回落同尺寸矩形 / 圆角矩形路径）—— 描边线心贴内缘，不出界。
 */
private fun DrawScope.drawHudFramePass(shape: Shape, color: Color, strokePx: Float) {
    val innerW = size.width - strokePx
    val innerH = size.height - strokePx
    if (strokePx <= 0f || innerW <= 0f || innerH <= 0f) return
    val half = strokePx / 2f
    val inner = Size(innerW, innerH)
    val path = when (val outline = shape.createOutline(inner, layoutDirection, this)) {
        is Outline.Generic -> outline.path
        is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        is Outline.Rectangle -> Path().apply { addRect(Rect(0f, 0f, innerW, innerH)) }
    }
    translate(half, half) {
        drawPath(
            path,
            color = color,
            style = Stroke(strokePx, cap = StrokeCap.Square, join = StrokeJoin.Miter),
        )
    }
}

/**
 * 点阵数据流带（§17）：胶片孔式方点行 —— 参考图「点阵分隔带 / 弹匣孔」
 * 语汇，纯装饰（不承载信息、不进无障碍树 —— 调用方负责语义清空）。
 *
 * 静态几何直画：方点 [HudChrome.DotSize] 见方、间距 [HudChrome.DotGap]，
 * 在当前 bounds 内纵向居中横向铺满（确定性排布，无运行期随机）。
 *
 * @param color 点阵色（调用方传结构线族派生色，随强调色整档换装）。
 */
fun DrawScope.drawHudDotStrip(color: Color) {
    val dot = HudChrome.DotSize.toPx()
    val gap = HudChrome.DotGap.toPx()
    val y = (size.height - dot) / 2f
    var x = 0f
    while (x < size.width) {
        drawRect(color, topLeft = Offset(x, y), size = Size(dot, dot))
        x += dot + gap
    }
}

/**
 * 点阵数据流带修饰符入口（§17）：典型用法为
 * `Box(Modifier.fillMaxWidth().height(HudChrome.DotSize).hudDotStrip(color))`。
 *
 * 非组合修饰符（颜色由调用方组合期捕获传入，DrawScope 内零主题读取），
 * 与 [hudPanelChrome] 同纪律 —— 不含 clip、不改语义、零持续 invalidation。
 */
fun Modifier.hudDotStrip(color: Color): Modifier = this.drawBehind {
    drawHudDotStrip(color)
}

/**
 * §28 阶梯分隔线：参考视频「左段高位粗线 → 中段 45° 跌落 → 右段低位
 * 粗线」的分隔线语汇（页顶装饰条 / 章节头 / 页头三处共用）。
 *
 * 纯几何直画（无 Path 重建，三段 drawLine）；[height] 不足两级时退化为
 * 单条水平粗线（fail-closed：极矮容器不画出界）。
 *
 * @param color 线色（调用方已调配透明度，如粗横带 [HudChrome.BandAlpha]）。
 * @param band 线宽（缺省 [HudChrome.BandHeight]）。
 * @param left / [top] / [width] / [height] 绘制矩形（缺省 = 当前 bounds）。
 */
fun DrawScope.drawHudSteppedRule(
    color: Color,
    band: Dp = HudChrome.BandHeight,
    left: Float = 0f,
    top: Float = 0f,
    width: Float = size.width,
    height: Float = size.height,
) {
    val b = band.toPx().coerceAtMost(height)
    val yTop = top + b / 2f
    val yBot = top + height - b / 2f
    val right = left + width
    if (width <= 0f || b <= 0f) return
    if (yBot - yTop < b) {
        drawLine(color, Offset(left, top + height / 2f), Offset(right, top + height / 2f), b)
        return
    }
    val stepX = left + width * HudChrome.RuleStepFraction
    val drop = yBot - yTop
    drawLine(color, Offset(left, yTop), Offset(stepX, yTop), b)
    drawLine(color, Offset(stepX, yTop), Offset(stepX + drop, yBot), b)
    drawLine(color, Offset(stepX + drop, yBot), Offset(right, yBot), b)
}

/**
 * §28 雷达盘：外环 + 内接六边形网格 + 四向准星刻度 + 导航指针（参考视频
 * 页顶右侧的雷达语汇）。函数名沿用（消费锚点 / 地标 / 门禁同构保持），
 * 雷达青改随强调色线族换装。
 *
 * 不进无障碍树（[clearAndSetSemantics]）、无 pointerInput（穿透点击），
 * 缺省直径 28dp（[HudChrome.HexRadius]），调用方可按需外包 `Modifier.size(...)`
 * 放缩。
 */
@Composable
fun HudHexRadar(modifier: Modifier = Modifier) {
    val hud = LocalHudTheme.current ?: return
    val line = MaterialTheme.colorScheme.primary
    val thick = hud.resolvedMotionProfile().strokeThick
    Canvas(
        modifier = modifier
            .size(HudChrome.HexRadius * 2)
            .clearAndSetSemantics { },
    ) {
        val stroke = HudChrome.strokeWidth(thick).toPx()
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - stroke
        if (radius <= 0f) return@Canvas
        drawCircle(line, radius, center, style = Stroke(stroke))
        // 内接六边形网格（flat 左右尖 / 上下平，复用 hexagonVertices 纯函数）
        val vertices = HudShapes.hexagonVertices(
            center = center,
            radius = radius * HudChrome.RadarGridFraction,
            startAngleDeg = 0f,
        )
        val hex = Path().apply {
            moveTo(vertices[0].x, vertices[0].y)
            for (i in 1 until vertices.size) {
                lineTo(vertices[i].x, vertices[i].y)
            }
            close()
        }
        drawPath(hex, line.copy(alpha = HudChrome.RadarGridAlpha), style = Stroke(stroke))
        // 四向准星刻度：自外环向内（确定性顶点，无运行期随机）
        val tick = radius * HudChrome.RadarTickFraction
        val faint = line.copy(alpha = 0.70f)
        drawLine(faint, Offset(center.x - radius, center.y), Offset(center.x - radius + tick, center.y), stroke)
        drawLine(faint, Offset(center.x + radius, center.y), Offset(center.x + radius - tick, center.y), stroke)
        drawLine(faint, Offset(center.x, center.y - radius), Offset(center.x, center.y - radius + tick), stroke)
        drawLine(faint, Offset(center.x, center.y + radius), Offset(center.x, center.y + radius - tick), stroke)
        // 导航指针：自中心指向正上方（参考图雷达盘静态读数语汇）
        val arrow = Path().apply {
            moveTo(center.x, center.y - radius * 0.56f)
            lineTo(center.x + radius * 0.40f, center.y + radius * 0.46f)
            lineTo(center.x, center.y + radius * 0.20f)
            lineTo(center.x - radius * 0.40f, center.y + radius * 0.46f)
            close()
        }
        drawPath(arrow, line)
    }
}

/**
 * 全屏 HUD chrome —— §20 后仅余顶部辉光（纵向渐变洗，非边框）。
 *
 * 由 [hudBackdrop] 的单个 `drawBehind` 在底色 / 栅格 / 扫描线之后调用，
 * 每屏只画一次（§8），不 per-item 绘制。
 *
 * @param line 结构线色（HUD 作用域内传 `MaterialTheme.colorScheme.primary`）。
 */
fun DrawScope.drawHudGlobalChrome(line: Color) {
    val width = size.width
    val height = size.height
    // 顶部线→黑纵向辉光（GlowTopAlpha → 透明，止于 42% 高度）
    val glowHeight = height * HudChrome.GlowEndFraction
    if (glowHeight > 0f) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    line.copy(alpha = HudChrome.GlowTopAlpha),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = glowHeight,
            ),
            size = Size(width, glowHeight),
        )
    }
}
