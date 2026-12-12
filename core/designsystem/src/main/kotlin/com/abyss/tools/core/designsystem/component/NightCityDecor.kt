package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme
import com.abyss.tools.core.designsystem.theme.NightCityColors
import com.abyss.tools.core.designsystem.theme.NightCityDecor
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * FEAT-046 · 夜之城 HUD 装饰层（v0.12.29 M1 §8；v0.12.32 M2 全局骨架；
 * v0.12.33 合并批次 · UI 重构深化）。
 *
 * 复刻参考图顶部 HUD 状态条语汇：左簇「//SYS 微码 + 条码」、右簇
 * 「ZONE : DANGER 三角 + 静态雷达圆盘」、仪表条组「青色细进度条 +
 * 红色粗电量条 + 红色竖线刻度条码」、**胶片条行（v0.12.33 增量，参考图
 * 顶条下方全宽小红方块 film-strip 行）**、条底 1dp 暗红结构分隔线、
 * 左缘 + **右缘**竖排微码（v0.12.33 增量：参考图两侧边缘均有旋转装饰
 * 文字，左缘 rotate 90° / 右缘 rotate -90° 镜像），外加全屏低透明度
 * 斜切装饰线。
 *
 * 合并批次（v0.12.33）：皮肤档删除 —— 本装饰层随赛博档整体生效
 * （LocalCyberpunkTheme 单一判定）；同时输出两个共享词汇件供
 * Glass.kt / HudPanel / 底栏消费：
 *  - [NightCityFilmStrip]：胶片条方块行（顶条 + dock 顶部 chrome 同源）；
 *  - [Modifier.nightCityPanelBrackets]：卡面四角 L 角标（参考图 HUD
 *    brackets「[ ]」语汇，整档卡面 chrome）。
 *
 * 工程红线（与 CyberpunkHudOverlay 同源纪律，FEAT-046 §8）：
 *  - **纯装饰层，禁承载信息**：时间 / 电量 / 信号等真实系统状态一律
 *    不画（不冒充系统状态栏）；微码 / DANGER / 条码 / 雷达全部为固定
 *    文案装饰；
 *  - **不进无障碍树**：整条 `clearAndSetSemantics {}`，无
 *    contentDescription，TalkBack 顺序与基线零变化（T07）；
 *  - **穿透点击**：无 pointerInput，Compose 命中测试结构性不拦截触摸；
 *  - **M1 全静态**：雷达针固定角度、无动画无状态 —— 减弱动效零特判；
 *  - **零组合成本**：非赛博档整层 if 早退不组合 —— 关闭态与基线零
 *    差异（T01）；
 *  - 装配点：`AbyssRoot` 内容之上、底栏之下，与 CyberpunkHudOverlay
 *    同 z 序（底栏近黑实底，装饰不覆盖底栏）。
 */
@Composable
fun NightCityHudOverlay(modifier: Modifier = Modifier) {
    val cyber = LocalCyberpunkTheme.current
    if (!cyber) return
    val lineDim = MaterialTheme.colorScheme.outline
    Box(
        modifier = modifier
            .fillMaxSize()
            // ── 全屏斜切装饰线（LineDim @0.10，确定性两端点，无运行期随机）──
            .drawBehind {
                val stroke = NightCityDecor.SlashStroke.toPx()
                val c = lineDim.copy(alpha = NightCityDecor.SlashAlpha)
                drawLine(
                    c,
                    start = Offset(size.width * 0.04f, size.height * 0.80f),
                    end = Offset(size.width * 0.22f, size.height * 0.68f),
                    strokeWidth = stroke,
                )
                drawLine(
                    c,
                    start = Offset(size.width * 0.88f, size.height * 0.34f),
                    end = Offset(size.width * 0.99f, size.height * 0.22f),
                    strokeWidth = stroke,
                )
            },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 装饰层红线：整条清空语义 —— 不进无障碍树（T07）。
                    .clearAndSetSemantics { }
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // ── 左簇：微码 + 条码（参考图 1/3 顶条「多行微型乱码/条码」）──
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(NightCityDecor.MicrocodeSpacing),
                ) {
                    Text(
                        text = "//SYS.NCITY_V2",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                    NightCityBarcode()
                }
                Spacer(Modifier.width(12.dp))
                // ── 右簇：DANGER 三角 + 警告文案 + 雷达圆盘（参考图 1 顶条）──
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NightCityDangerTag()
                    Text(
                        text = "ZONE : DANGER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(Modifier.width(4.dp))
                    NightCityRadarDisc()
                }
            }
            // ── 仪表条组（参考图顶条「青色细进度条 + 红色粗电量条 + 红色
            //    竖线刻度条码」语汇复刻，纯装饰定宽零随机）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { }
                    .padding(horizontal = 16.dp)
                    .padding(top = NightCityDecor.GaugeRowSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NightCityGaugeStrips()
            }
            // ── v0.12.33 · 胶片条行（参考图顶条下「全宽小红方块 film-strip」）──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { }
                    .padding(horizontal = 16.dp, vertical = 2.dp),
            ) {
                NightCityFilmStrip(count = NightCityDecor.FilmSquareCount)
            }
            // ── 条底 1dp 暗红结构分隔线（参考图「顶部红色分隔线」）──────────
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .height(NightCityDecor.StripDividerStroke)
                    .background(lineDim.copy(alpha = 0.6f)),
            )
        }
        // ── 左缘竖排微码（参考图左缘旋转 90° 装饰文字，TextGhost 装饰色）。
        Text(
            text = NightCityDecor.SideMicrocode,
            style = MaterialTheme.typography.labelSmall,
            color = NightCityColors.TextGhost.copy(alpha = NightCityDecor.SideMicrocodeAlpha),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .rotate(90f)
                .clearAndSetSemantics { },
        )
        // ── v0.12.33 · 右缘竖排微码（参考图右缘旋转 -90° 装饰文字，
        //    左缘镜像 —— 「NO SIGNAL」类终端读出语汇，纯装饰禁承载信息）。
        Text(
            text = NightCityDecor.SideMicrocode,
            style = MaterialTheme.typography.labelSmall,
            color = NightCityColors.TextGhost.copy(alpha = NightCityDecor.SideMicrocodeAlpha),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .rotate(-90f)
                .clearAndSetSemantics { },
        )
    }
}

/**
 * v0.12.33 · 卡面 HUD 四角 L 角标修饰符（参考图「HUD brackets [ ]」语汇）。
 *
 * 消费面：HudPanel / Glass.kt HUD 卡面分支 / 底栏 dock —— 整档卡面统一
 * 获得「四角 L 形瞄准角标」chrome。工程红线：
 *  - `drawWithContent` 先画内容再叠角标（角标压在卡面之上、bounding box
 *    直角处，切角卡面处角标压过斜边 = 参考图「角标骑在框上」的原生观感）；
 *  - 角标 = outline 结构线（LineDim，1.83:1 —— 仅装饰层禁承载信息），
 *    色彩经 colorScheme 语义 role 消费（本层零 hex）；
 *  - 纯绘制无语义：调用方负责组合语境（HUD 态才挂本修饰符）。
 */
@Composable
fun Modifier.nightCityPanelBrackets(): Modifier {
    val bracketColor = MaterialTheme.colorScheme.outline
    return drawWithContent {
        drawContent()
        val arm = NightCityDecor.PanelBracketArm.toPx()
        val stroke = NightCityDecor.PanelBracketStroke.toPx()
        val w = size.width
        val h = size.height
        if (w > 0f && h > 0f) {
            // 四角 L 形角标：角点 + 两臂（横 / 竖），臂长受卡片尺寸钳制。
            val armX = arm.coerceAtMost(w / 3f)
            val armY = arm.coerceAtMost(h / 3f)
            // 左上角
            drawLine(bracketColor, Offset(0f, 0f), Offset(armX, 0f), stroke)
            drawLine(bracketColor, Offset(0f, 0f), Offset(0f, armY), stroke)
            // 右上角
            drawLine(bracketColor, Offset(w, 0f), Offset(w - armX, 0f), stroke)
            drawLine(bracketColor, Offset(w, 0f), Offset(w, armY), stroke)
            // 左下角
            drawLine(bracketColor, Offset(0f, h), Offset(armX, h), stroke)
            drawLine(bracketColor, Offset(0f, h), Offset(0f, h - armY), stroke)
            // 右下角
            drawLine(bracketColor, Offset(w, h), Offset(w - armX, h), stroke)
            drawLine(bracketColor, Offset(w, h), Offset(w, h - armY), stroke)
        }
    }
}

/**
 * v0.12.33 · 胶片条方块行（参考图顶条 / 底栏 chrome「小红方块 film-strip」）。
 *
 * 确定性方块数（无运行期随机，截图可复现），明暗交替（primary 亮 /
 * outline 暗）；纯装饰：不进无障碍树（调用方整行 clearAndSetSemantics）、
 * 禁承载信息、无点击。色彩经 colorScheme 语义 role 消费（本层零 hex）。
 */
@Composable
fun NightCityFilmStrip(
    modifier: Modifier = Modifier,
    count: Int = NightCityDecor.FilmSquareCount,
) {
    val bright = MaterialTheme.colorScheme.primary.copy(alpha = NightCityDecor.FilmBrightAlpha)
    val dim = MaterialTheme.colorScheme.outline.copy(alpha = NightCityDecor.FilmDimAlpha)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(NightCityDecor.FilmSquareSpacing),
    ) {
        repeat(count) { i ->
            Box(
                modifier = Modifier
                    .size(NightCityDecor.FilmSquareSize)
                    .background(if (i % 2 == 0) bright else dim),
            )
        }
    }
}

/** 仪表条组（青细条 / 红粗条 / 竖线刻度行，确定性定宽，无运行期随机）。 */
@Composable
private fun NightCityGaugeStrips() {
    val cyan = MaterialTheme.colorScheme.secondary.copy(alpha = NightCityDecor.GaugeAlpha)
    val red = MaterialTheme.colorScheme.primary.copy(alpha = NightCityDecor.GaugeAlpha)
    val tick = MaterialTheme.colorScheme.outline.copy(alpha = NightCityDecor.GaugeTickAlpha)
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // 青色细仪表条（参考图「青色细进度条」；secondary = AccentCyan）
            Box(
                Modifier
                    .width(NightCityDecor.GaugeCyanWidth)
                    .height(2.dp)
                    .background(cyan),
            )
            // 红色粗仪表条（参考图「红色粗电量条」；primary = Line）
            Box(
                Modifier
                    .width(NightCityDecor.GaugeRedWidth)
                    .height(NightCityDecor.GaugeStripHeight)
                    .background(red),
            )
        }
        // 竖线刻度行（参考图「红色竖线刻度条码」，LineDim 消费）
        Row(horizontalArrangement = Arrangement.spacedBy(NightCityDecor.GaugeTickSpacing)) {
            repeat(NightCityGaugeTickCount) {
                Box(
                    Modifier
                        .width(NightCityDecor.GaugeTickWidth)
                        .height(NightCityDecor.GaugeTickHeight)
                        .background(tick),
                )
            }
        }
    }
}

/** 刻度行竖线数（确定性常量，与条码段宽表同款纪律 —— 截图可复现）。 */
private const val NightCityGaugeTickCount = 28

/** 条码装饰（确定性段宽表，明暗交替；M1 静态，无运行期随机）。 */
@Composable
private fun NightCityBarcode() {
    val bright = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val dim = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        NightCityBarcodeSegments.forEachIndexed { i, seg ->
            Box(
                modifier = Modifier
                    .width((NightCityDecor.BarcodeSegmentBase.value * seg).dp)
                    .height(NightCityDecor.BarcodeSegmentHeight)
                    .background(if (i % 2 == 0) bright else dim),
            )
        }
    }
}

/** DANGER 等边三角（琥珀告警色 = tertiary；纯装饰，无语义）。 */
@Composable
private fun NightCityDangerTag() {
    val amber = MaterialTheme.colorScheme.tertiary
    Canvas(modifier = Modifier.size(NightCityDecor.DangerTriangleSize)) {
        val path = Path().apply {
            moveTo(size.width / 2f, 0f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(path, color = amber)
    }
}

/** 静态雷达圆盘：双环 + 十字轴 + 固定角度扫描针 + 青色焦点心点。 */
@Composable
private fun NightCityRadarDisc() {
    val ring = MaterialTheme.colorScheme.outline
    val needle = MaterialTheme.colorScheme.primary
    val focus = MaterialTheme.colorScheme.secondary
    Canvas(modifier = Modifier.size(NightCityDecor.RadarDiscSize)) {
        // toPx 是 DrawScope 扩展 —— 须在 Canvas 绘制域内求值（px 密度相关）
        val stroke = NightCityDecor.RadarRingStroke.toPx()
        val r = min(size.width, size.height) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(ring, radius = r, center = center, style = Stroke(stroke))
        drawCircle(
            ring.copy(alpha = 0.5f),
            radius = r * 0.55f,
            center = center,
            style = Stroke(stroke),
        )
        drawLine(
            ring.copy(alpha = 0.4f),
            start = Offset(center.x - r, center.y),
            end = Offset(center.x + r, center.y),
            strokeWidth = stroke / 2f,
        )
        // 固定 -30° 扫描针（M1 静态口径；旋转动效随 M2 批次接 MotionPolicy 降级）
        val angle = Math.toRadians(-30.0)
        drawLine(
            needle,
            start = center,
            end = Offset(
                center.x + (r * cos(angle)).toFloat(),
                center.y + (r * sin(angle)).toFloat(),
            ),
            strokeWidth = stroke,
        )
        drawCircle(focus, radius = stroke, center = center)
    }
}

/** 条码段宽表（单位 = [NightCityDecor.BarcodeSegmentBase] 值倍数，8 段一循环）。 */
private val NightCityBarcodeSegments = intArrayOf(2, 1, 3, 1, 2, 2, 1, 3)

/**
 * FEAT-046 M3（v0.12.35 · 全页适配批次）· 夜之城红黑渐变底 + 粗线族修饰符。
 *
 * 用户指令落点：「背景从上到下从红到黑，而且还有大量粗线条混合在其中」。
 * [Modifier.nightCityBackdrop] 承载页面底色层：近黑本底之上叠 primary 辉光
 * 纵向渐变（顶部最亮 → [NightCityDecor.BackdropGlowEndFraction] 高度回落
 * 本底），再混入确定性粗线族 —— 4dp 粗横线 ×2（其一伴行 2dp 细线构成
 * 双线 motif）、3dp 侧缘竖粗线 ×2、3dp 斜切粗线 ×2、青焦点短粗线 ×1
 * （参考图「少量青焦点」语汇）。强调色族随 [LocalCyberpunkAccent] 整档
 * 换装（义眼红 = 红 → 黑；霓虹青 / 荧光黄同构）。
 *
 * 工程红线：
 *  - **纯底色层**：drawBehind 首笔绘制（内容之下），无 pointerInput
 *    （穿透点击）、背景绘制无语义不进无障碍树；
 *  - **位置全部确定性分数**（无运行期随机，截图可复现 —— 与条码段宽表
 *    同款纪律）；
 *  - 色彩一律 colorScheme 语义 role（本层零 hex，ARC-006 FR-002）；
 *  - 仅赛博档挂载（调用点分支保证，非赛博档不进组合树 = 关闭态零漂移）；
 *  - 挂载点：`AbyssRoot` 根底色 / 详情页不透明底位（两处同源），透明
 *    透传态（壁纸桥）不挂载 —— 用户壁纸偏好原样生效（ARC-014 裁决不变）。
 */
@Composable
fun Modifier.nightCityBackdrop(): Modifier {
    val base = MaterialTheme.colorScheme.background
    val glow = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.primary
    val edgeLine = MaterialTheme.colorScheme.outline
    val focus = MaterialTheme.colorScheme.secondary
    return drawBehind {
        drawRect(base)
        // ── 红到黑纵向渐变（顶部 primary 辉光 → 55% 高度回落近黑本底）──
        drawRect(
            brush = Brush.verticalGradient(
                0f to glow.copy(alpha = NightCityDecor.BackdropGlowTopAlpha),
                NightCityDecor.BackdropGlowEndFraction * 0.55f to
                    glow.copy(alpha = NightCityDecor.BackdropGlowMidAlpha),
                NightCityDecor.BackdropGlowEndFraction to glow.copy(alpha = 0f),
            ),
        )
        // ── 粗线族（全部确定性分数坐标，无运行期随机）──────────────────────
        val w = size.width
        val h = size.height
        val th = NightCityDecor.BackdropLineStroke.toPx()
        val sub = NightCityDecor.BackdropLineSubStroke.toPx()
        val edge = NightCityDecor.BackdropEdgeStroke.toPx()
        if (w <= 0f || h <= 0f) return@drawBehind
        // 粗横线 1：顶部 HUD 条正下方（全宽 88%，4dp primary）
        drawLine(
            line.copy(alpha = NightCityDecor.BackdropLineAlpha),
            start = Offset(w * 0.06f, h * 0.135f),
            end = Offset(w * 0.94f, h * 0.135f),
            strokeWidth = th,
        )
        // 粗横线 2：下部（部分宽 4dp）+ 伴行 2dp 细线（双线 motif）
        drawLine(
            line.copy(alpha = NightCityDecor.BackdropLineAlpha * 0.7f),
            start = Offset(w * 0.10f, h * 0.72f),
            end = Offset(w * 0.55f, h * 0.72f),
            strokeWidth = th,
        )
        drawLine(
            edgeLine.copy(alpha = NightCityDecor.BackdropLineDimAlpha),
            start = Offset(w * 0.10f, h * 0.72f + th * 2.4f),
            end = Offset(w * 0.34f, h * 0.72f + th * 2.4f),
            strokeWidth = sub,
        )
        // 侧缘竖粗线（左右缘，3dp outline 结构线）
        drawLine(
            edgeLine.copy(alpha = NightCityDecor.BackdropLineDimAlpha),
            start = Offset(w * 0.025f, h * 0.18f),
            end = Offset(w * 0.025f, h * 0.44f),
            strokeWidth = edge,
        )
        drawLine(
            edgeLine.copy(alpha = NightCityDecor.BackdropLineDimAlpha),
            start = Offset(w * 0.975f, h * 0.52f),
            end = Offset(w * 0.975f, h * 0.78f),
            strokeWidth = edge,
        )
        // 斜切粗线 ×2（与 NightCityHudOverlay 的 1dp 斜线错位加粗）
        drawLine(
            line.copy(alpha = 0.30f),
            start = Offset(w * 0.10f, h * 0.88f),
            end = Offset(w * 0.32f, h * 0.745f),
            strokeWidth = edge,
        )
        drawLine(
            line.copy(alpha = 0.26f),
            start = Offset(w * 0.66f, h * 0.335f),
            end = Offset(w * 0.90f, h * 0.215f),
            strokeWidth = edge,
        )
        // 青焦点短粗线（参考图「少量青焦点」语汇，secondary 消费）
        drawLine(
            focus.copy(alpha = 0.50f),
            start = Offset(w * 0.045f, h * 0.565f),
            end = Offset(w * 0.185f, h * 0.565f),
            strokeWidth = sub,
        )
    }
}
