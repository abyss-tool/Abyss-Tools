package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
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
 *  - [HudHexRadar]：六边形雷达盘（复用 [HudShapes.hexagonVertices]
 *    纯函数，青色内环 + 指针）；
 *  - [drawHudDotStrip]：点阵数据流带（§17：胶片孔式方点行，纯装饰；
 *    §18 装配面收口：仅页顶装饰条一处）。
 *
 * §20 无边框批次（2026-12-14 用户指令「取消掉所有边框但保留原本布局」
 * 「仅限于赛博朋克2077主题开启时」）：锁定框整族（连续描边 / 四角
 * L 角标 / 顶缘色签 / 角位方点）与侧竖轨、舰轨分界发丝线、ZONE 牌
 * 描边、状态卡描边、M3 组件描边族全线退役 —— 本文件单点收口
 * （[hudPanelChrome] 直通 + [drawHudGlobalChrome] 仅余辉光）；关闭态
 *（HUD 关）零消费面零改动。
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

    /** 四角 L 角标臂长（§4.5；§17 锁定框语汇；§20 起仅作几何冻结值
     *  保留 —— 锁定框绘制退役，本 token 无消费方）。 */
    val CornerArm = 10.dp

    // ── §17 视觉精化批次（2026-12-14 用户指令「根据三张图优化赛博朋克
    //    主题」）：锁定框边框语汇 —— 角标线宽 ×1.5 提重、顶缘实心色签 +
    //    角位方点；点阵数据流带（胶片孔式方点行）常量族。
    //    §20 无边框批次（2026-12-14 用户指令「取消掉所有边框但保留原本
    //    布局」）：锁定框角标族整档退役 —— 色签 / 角点 / 角标倍率
    //    token 随批删除（无消费方）；点阵带保留（装饰，非边框）。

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

    /** 背景栅格线 alpha（= HudTokens.GridLine 同口径 20%；§27 方格回归：
     *  6% 在近黑底上不可见（用户指令「之前背景好像有方格，加回去」），
     *  提浓到暗红方格清晰可感（线色亮度 ≈ 背景 3.8 倍），32dp 步长不变）。 */
    const val GridLineAlpha = 0.20f

    /** 扫描线 alpha（= HudTokens.ScanLine 同口径 4%）。 */
    const val ScanLineAlpha = 0.04f

    /** 切角描边 alpha（强调色线族口径；§18 鲜艳化 0.55 → 0.85；§20 无
     *  边框批次后仅存消费方为 HudGlassBottomBar 底栏 HUD 外观变体
     *  （§14 后 HUD 档不再组合，代码冻结保留））。 */
    const val StrokeAlpha = 0.85f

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
 * 切角面板 chrome —— §20 无边框批次后**直通修饰符**（零绘制）。
 *
 * 退役史：M5 首发为「连续切角描边 + 四角 L 角标」；§17 参考图精化加
 * 顶缘实心色签 / 角位方点；§18 鲜艳化提浓；§20（2026-12-14 用户指令
 * 「取消掉所有边框但保留原本布局」「仅限于赛博朋克2077主题开启时」）
 * 锁定框整族退役 —— 本函数改为直通，**签名与调用面零改动**（十处消费
 * 锚点 / 地标 / 门禁同构保持，AbyssCard / ListRowCard / Glass HUD
 * 分支 / 舰轨选中槽 / 权限卡自动随之无框化，布局零变动 —— 原绘制
 * 本就是 drawWithContent 叠加层，不占布局空间）。
 *
 * @param shape 面板形状（§20 后不再消费 —— 参数保留维持调用面稳定）。
 * @param line 结构线色（§20 后不再消费 —— 参数保留维持调用面稳定）。
 */
fun Modifier.hudPanelChrome(
    shape: Shape,
    thick: Boolean = false,
    line: Color,
): Modifier = this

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
 * 全屏 HUD chrome —— §20 后仅余顶部辉光（纵向渐变洗，非边框）。
 *
 * 由 [hudBackdrop] 的单个 `drawBehind` 在底色 / 栅格 / 扫描线之后调用，
 * 每屏只画一次（§8），不 per-item 绘制。
 *
 * §18 去遮挡收口（用户指令「有些装饰互相遮挡，修复问题」）：屏幕
 * y=0 顶带与屏幕四角 L 角标退役。
 * §20 无边框批次（2026-12-14 用户指令「取消掉所有边框但保留原本布局」）：
 *  左右侧竖轨（2dp 全高结构线）随边框整族退役 —— 屏缘不再有竖线；
 *  顶部辉光为渐变洗（无硬边），非边框，保留。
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
