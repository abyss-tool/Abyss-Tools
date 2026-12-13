package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
 * N-UI-008 §4.5 · 深渊 HUD 样貌升级 chrome（M5 → §17 视觉精化 → §18 鲜艳化）。
 *
 * 全部为**静态几何绘制**（零持续 invalidation、无 pointerInput）：
 *  - [drawHudGlobalChrome]：全屏顶部线→黑纵向辉光 + 左右 2dp 侧竖轨，
 *    单笔 [DrawScope] 直画（无 Path 重建，§8 性能预算；§18 去遮挡：
 *    屏幕级顶带 / 四角角标退役 —— 页顶粗横带由 [HudOverlay] 在状态栏
 *    下方绘制，角标语汇归锁定框面板 chrome 承载，不再叠在状态栏 /
 *    右舷舰轨之上）；
 *  - [hudPanelChrome]：切角面板描边 + 四角角标 + 顶缘实心色签 + 角位
 *    方点（[drawWithContent] 叠加，与既有面板语汇同构但只消费 HUD 令牌；
 *    §17 参考图精化：锁定框角标加粗断离；§18 鲜艳化：角标全亮、描边
 *    提浓，层级断离）；
 *  - [HudHexRadar]：六边形雷达盘（复用 [HudShapes.hexagonVertices]
 *    纯函数，青色内环 + 指针）；
 *  - [drawHudDotStrip]：点阵数据流带（§17：胶片孔式方点行，纯装饰；
 *    §18 装配面收口：仅页顶装饰条一处）。
 *
 * 合并批次（赛博朋克2077 = 深渊HUD主线）：结构线色不再固定读
 * [HudTokens.Red]，由调用方传入强调色线族色（HUD 作用域内 =
 * `MaterialTheme.colorScheme.primary`，随 [CyberpunkAccent][com.abyss.tools.core.designsystem.theme.CyberpunkAccent]
 * 整档换装 + 420ms 过渡）；语义色（雷达青 / 告警琥珀）继续冻结
 * [HudTokens]。
 *
 * 隔离纪律：本文件不向任何既有 Local / pref 回写；非 HUD 态调用方不得
 * 组合本件（消费面在 `LocalHudTheme.current != null` 分支内），关闭态零
 * 额外绘制（AC-1）。
 */
object HudChrome {
    /** 顶部线→黑纵向辉光终点高度占比（§4.5）。 */
    const val GlowEndFraction = 0.42f

    /** 辉光顶 alpha（§4.5）。 */
    const val GlowTopAlpha = 0.28f

    /** 页顶 / 章节头 / 页头粗横带高度（§4.5）。 */
    val BandHeight = 3.dp

    /** 粗横带 alpha（§18 鲜艳化：0.55 → 0.80，用户裁决「更鲜艳」）。 */
    const val BandAlpha = 0.8f

    /** 左右侧竖轨 / 信息行行首竖条宽度（§4.5）。 */
    val SideRailWidth = 2.dp

    /** 四角 L 角标臂长（§4.5；§17 锁定框语汇：臂长不变、线宽加粗断离）。 */
    val CornerArm = 10.dp

    // ── §17 视觉精化批次（2026-12-14 用户指令「根据三张图优化赛博朋克
    //    主题」）：锁定框边框语汇 —— 角标线宽 ×1.5 提重、顶缘实心色签 +
    //    角位方点；点阵数据流带（胶片孔式方点行）常量族。

    /** 锁定框角标臂线宽倍率（§17：相对描边基准 ×1.5 —— 目标锁定框提重）。 */
    const val BracketArmStrokeScale = 1.5f

    /** 顶缘实心色签宽度（§17：参考图「实心红条压框」语汇；自角标臂 +
     *  断口隙之后起笔，安全避开切角区）。 */
    val EdgeTabWidth = 20.dp

    /** 顶缘实心色签高度（§17）。 */
    val EdgeTabHeight = 3.dp

    /** 顶缘实心色签 alpha（§18 鲜艳化：0.85 → 1.0 全亮，随强调色换装）。 */
    const val EdgeTabAlpha = 1.0f

    /** 角位方点边长（§17：参考图 ■ 角标编号语汇，右上角顶缘）。 */
    val CornerDot = 3.dp

    /** 角位方点与角标臂末端的额外间隙（§17）。 */
    val CornerDotGap = 6.dp

    /** 点阵数据流带：方点边长（§17：纯装饰，不承载信息）。 */
    val DotSize = 3.dp

    /** 点阵数据流带：方点间距（§17）。 */
    val DotGap = 5.dp

    /** 点阵数据流带 alpha（§18 鲜艳化：0.45 → 0.70，随强调色换装）。 */
    const val DotAlpha = 0.7f

    /** 六边形雷达外接圆半径（§4.5）。 */
    val HexRadius = 14.dp

    /** 常规描边宽度（§4.5）。 */
    val StrokeWidth = 1.dp

    /** HIGH_CONTRAST 档加粗描边宽度（§4.5）。 */
    val StrokeThick = 2.dp

    // ── 合并批次 · 强调色线族透明度族（与 HudTokens.GridLine/ScanLine
    //    三值同源；结构线色改由 colorScheme.primary 承载后，透明度口径在此
    //    单点冻结，杜绝散落字面量）────────────────────────────────────
    //    §16 红艳修订：强调色线族切角描边曾冻结 55%（黄 / 青高亮度线族
    //    当时用户未裁决加浓）；§18 鲜艳化（用户裁决「要更鲜艳」）：
    //    55% → 85% —— 暗底混色发糊的口径修正扩展到全部强调色线族；
    //    HudTokens.Stroke（冻结红族描边 95%）口径不变，注释互指防漂移。

    /** 背景栅格线 alpha（= HudTokens.GridLine 同口径 6%）。 */
    const val GridLineAlpha = 0.06f

    /** 扫描线 alpha（= HudTokens.ScanLine 同口径 4%）。 */
    const val ScanLineAlpha = 0.04f

    /** 切角描边 alpha（强调色线族口径；§18 鲜艳化 0.55 → 0.85，用户裁决
     *  「要更鲜艳」；与 HudTokens.Stroke（冻结红族 95%）分道口径延续）。 */
    const val StrokeAlpha = 0.85f

    /** 锁定框角标全亮 alpha（§18 鲜艳化：角标 = 描边 ×1.5 线宽之上再
     *  全亮，与 0.85 描边形成层级断离 —— 消除 §17 截图反馈「角标与
     *  描边糊成双框」观感）。 */
    const val BracketAlpha = 1.0f

    /** HUD 内容顶部净空（§18 去遮挡：页顶装饰条（微码两行 + 粗横带 +
     *  点阵带 ≈ 状态栏下 38dp）与页面标题互不遮挡的最小让位高度；由
     *  App 壳 AbyssRoot 开启态内容舱挂载，关闭态零消费）。 */
    val ContentTopClearance = 40.dp

    /** 信息行行首竖条高度（§5.1 锚点 2；合并批次随 FEAT-046 token 退役迁入）。 */
    val InfoRowTickHeight = 14.dp

    // ── §14 赛博布局批次 · DockFloat* 退役（2026-12-13）────────────────
    // 用户裁决「我允许你更改应用整体布局，不过仅限于赛博朋克2077开启时」：
    // 开启态导航迁至左舷舰轨（HudGlassNavRail），底部玻璃栏在 HUD 档不再
    // 组合 —— 原「悬浮模块」内缩 token（DockFloatHorizontal 14dp /
    // DockFloatBottom 10dp）随之退役删除；关闭态底栏胶囊悬浮边距（16/10dp
    // 字面量于调用点）逐字保留，原用户指令在关闭态继续成立。

    /** 强调色换装过渡时长（animateHudScheme 消费；减弱动效降级直切）。 */
    const val AccentSwapDurationMs: Int = 420

    /** 按动效档解析描边宽度（HIGH_CONTRAST → 2dp，其余 1dp）。 */
    fun strokeWidth(thick: Boolean): Dp = if (thick) StrokeThick else StrokeWidth
}

/**
 * 切角面板 chrome：描边 + 四角角标 + 顶缘实心色签 + 角位方点。
 *
 * 修饰符**不内含 clip** —— 调用方按需先 `clip(shape)` 裁内容，本件叠加
 * 在裁剪之外绘制，保证切角处的 L 角标仍可见（与 AbyssCard Surface /
 * Glass Surface 的内层 clip 互补，不重复裁剪）。
 *
 * §17 视觉精化（三张参考图「断口锁定框 / 实心红条压框 / ■ 角位编号」
 * 语汇）：连续描边（随切角形状走）之上叠加 —— 角标臂线宽 ×1.5 提重、
 * 顶缘左舷实心色签（BandAlpha 口径）、右上角顶缘全亮方点；全部静态
 * 几何直画，零持续 invalidation（§8 预算延续）。
 * §18 鲜艳化：描边提浓至 [HudChrome.StrokeAlpha] 0.85、角标全亮
 * （[HudChrome.BracketAlpha]）—— 角标与描边层级断离。
 *
 * @param shape 面板形状（描边经 `createOutline` 跟随切角几何）。
 * @param line 结构线色（HUD 作用域内传 `MaterialTheme.colorScheme.primary`
 *  —— 随强调色整档换装；描边透明度 [HudChrome.StrokeAlpha] 冻结）。
 */
fun Modifier.hudPanelChrome(
    shape: Shape,
    thick: Boolean = false,
    line: Color,
): Modifier = this.drawWithContent {
    drawContent()
    val stroke = HudChrome.strokeWidth(thick).toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    drawOutline(outline, color = line.copy(alpha = HudChrome.StrokeAlpha), style = Stroke(stroke))
    drawHudLockBrackets(line, stroke)
}

/**
 * §17 锁定框角标族：加粗 L 角标 + 顶缘实心色签 + 右上角方点。
 *
 * 全部确定性端点（无运行期随机）；几何均从组件 bounds 推导，小尺寸
 * 组件（舰轨槽位 / 警示牌）自动降级 —— 越界的片段被 `coerceAtMost`
 * 收口，不产生负坐标绘制。
 *
 * §18 鲜艳化：角标改 [HudChrome.BracketAlpha] 全亮、方点全亮 ——
 * 与连续描边（0.85）层级断离（用户裁决「要更鲜艳」；病灶：§17 截图
 * 反馈角标与描边糊成双框）。
 */
private fun DrawScope.drawHudLockBrackets(line: Color, stroke: Float) {
    // 1. 四角 L 角标（§17 臂线宽 ×1.5 提重；§18 全亮 —— 锁定框提重，
    //    层级：全亮角标 > 0.85 连续描边）
    drawHudCornerArms(line.copy(alpha = HudChrome.BracketAlpha), stroke * HudChrome.BracketArmStrokeScale)
    val w = size.width
    val arm = HudChrome.CornerArm.toPx()
    val lead = arm + HudChrome.CornerDotGap.toPx()
    // 2. 顶缘左舷实心色签（参考图「实心红条压框」；起笔避开切角区）
    val tabWidth = HudChrome.EdgeTabWidth.toPx().coerceAtMost((w - lead * 2f).coerceAtLeast(0f))
    if (tabWidth > 0f) {
        drawRect(
            color = line.copy(alpha = HudChrome.EdgeTabAlpha),
            topLeft = Offset(lead, 0f),
            size = Size(tabWidth, HudChrome.EdgeTabHeight.toPx()),
        )
    }
    // 3. 右上角顶缘方点（■ 角位编号语汇；§18 全亮强调色）
    val dot = HudChrome.CornerDot.toPx()
    val dotX = w - lead - dot
    if (dotX > lead) {
        drawRect(
            color = line.copy(alpha = HudChrome.BracketAlpha),
            topLeft = Offset(dotX, 0f),
            size = Size(dot, dot),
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
 * 全屏 HUD chrome：顶部辉光 + 左右侧竖轨。
 *
 * 由 [hudBackdrop] 的单个 `drawBehind` 在底色 / 栅格 / 扫描线之后调用，
 * 每屏只画一次（§8），不 per-item 绘制。
 *
 * §18 去遮挡收口（用户指令「有些装饰互相遮挡，修复问题」）：
 *  - 屏幕 y=0 顶带退役 —— 原位置被系统状态栏压住只余半截，与
 *    [HudOverlay] 的页顶粗横带（状态栏下方完整绘制）叠成双横带；
 *  - 屏幕四角 L 角标退役 —— 右舷两角被舰轨盖住、左舷两角与状态栏 /
 *    手势区互叠，且与面板锁定框角标语汇重复；角标自此归
 *    [hudPanelChrome] 锁定框专属；
 *  - 侧竖轨保留（全高结构线，与舰轨分界发丝线 / 信息行行首竖条同宽
 *    同色，无互相遮挡面）。
 *
 * @param line 结构线色（HUD 作用域内传 `MaterialTheme.colorScheme.primary`）。
 */
fun DrawScope.drawHudGlobalChrome(line: Color) {
    val width = size.width
    val height = size.height
    // 1. 顶部线→黑纵向辉光（GlowTopAlpha → 透明，止于 42% 高度）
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
    // 2. 左右侧竖轨（2dp；与信息行行首竖条同宽同色）
    val rail = HudChrome.SideRailWidth.toPx()
    drawRect(color = line.copy(alpha = HudChrome.StrokeAlpha), size = Size(rail, height))
    drawRect(
        color = line.copy(alpha = HudChrome.StrokeAlpha),
        topLeft = Offset(width - rail, 0f),
        size = Size(rail, height),
    )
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
