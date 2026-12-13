package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * N-UI-008 §6 · HUD 背景层（页面根底色位）。
 *
 * 性能预算（§6）：
 *  - 单个 [Modifier.drawBehind] Canvas 承载全部背景层（栅格 + 扫描线），
 *    不 per-item 绘制；线条用 `drawLine` 直画（无 Path 重建）；
 *  - [HudMotion.STATIC] / [HudMotion.HIGH_CONTRAST] 档**零持续
 *    invalidation**（无 infiniteTransition 组合 —— AC-4）；
 *  - [HudMotion.FULL] 档仅一条 2000ms 线性扫掠带（≤1 invalidation/帧）。
 *
 * 装配点：AbyssRoot 根 Box 底色位（与原赛博档背景修饰符同位，§2.5
 * 「应用内页顶装饰条 + 全屏栅格」）—— 由 abyss 主题档之外的独立分支
 * 消费，既有 mono / 默认底色分支逐字不变。
 */
@Composable
fun Modifier.hudBackdrop(): Modifier {
    val hud = LocalHudTheme.current ?: return this
    val profile = hud.resolvedMotionProfile()
    val tokens = hud.tokens
    // 合并批次：结构线色 = 强调色线族（HUD 作用域内 colorScheme.primary，
    // 随义眼红 / 霓虹青 / 荧光黄整档换装 + 420ms 过渡）；骨架色
    //（近黑底 / 正文）继续消费冻结令牌。
    val line = MaterialTheme.colorScheme.primary
    val gridLine = line.copy(alpha = HudChrome.GridLineAlpha)
    val scanLine = line.copy(alpha = HudChrome.ScanLineAlpha)
    // FULL 扫掠带：2000ms 线性，单条 2dp 亮带（REDUCED/STATIC/HIGH_CONTRAST
    // 不组合 infiniteTransition —— 结构性零重绘，AC-4）。
    val sweep: Float = if (profile.scanline == HudScanline.SWEEP) {
        val transition = rememberInfiniteTransition(label = "hud-scan")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = HudBackdropChrome.SweepDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hud-scan-phase",
        )
        phase
    } else {
        HudBackdropChrome.SweepParked
    }
    return drawBehind {
        // 1. 全屏底色（hud.bg —— 近黑基底）
        drawRect(tokens.Bg)
        // 2. 结构线栅格（强调色线族 @6%；HIGH_CONTRAST 档结构性不画）
        if (profile.grid) {
            val step = HudBackdropChrome.GridStep.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(gridLine, Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridLine, Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
        }
        // 3. 静态扫描线（强调色线族 @4%，每 4dp 一条 —— CRT 纹理；
        //    STATIC / HIGH_CONTRAST 档结构性不画）
        if (profile.scanline != HudScanline.OFF) {
            val step = HudBackdropChrome.ScanStep.toPx()
            var y = 0f
            while (y < size.height) {
                drawLine(scanLine, Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
        }
        // 4. FULL 扫掠亮带（2dp @ 线族色 24% —— 单条扫掠，非整屏呼吸）
        if (profile.scanline == HudScanline.SWEEP) {
            val bandY = sweep * size.height
            drawLine(
                line.copy(alpha = HudBackdropChrome.SweepBandAlpha),
                Offset(0f, bandY),
                Offset(size.width, bandY),
                HudBackdropChrome.SweepBandWidth.toPx(),
            )
        }
        // 5. M5 样貌升级 → §18 去遮挡收口：全屏辉光 + 侧竖轨（单笔
        //    drawBehind 内完成 —— 每屏只画一次，§8；屏幕 y=0 顶带 / 四角
        //    角标随 §18 退役，页顶粗横带由 HudOverlay 承载）
        drawHudGlobalChrome(line)
    }
}

/** 背景层 chrome 常量（单一事实源，避免散落字面量）。 */
object HudBackdropChrome {
    val GridStep = 32.dp
    val ScanStep = 4.dp
    val SweepBandWidth = 2.dp
    const val SweepDurationMs = 2000
    const val SweepBandAlpha = 0.24f
    const val SweepParked = 0f

    /** 警示三角闪烁：3 次 × 900ms 后停（§3.4 FULL 档；半程 450ms）。 */
    const val WarnFlashTimes = 3
    const val WarnFlashHalfMs = 450
    const val WarnFlashLow = 0.25f
    val WarnTriangle = 12.dp
    val WarnTriangleStroke = 1.dp

    /** §17 ZONE 警示牌描边 alpha（告警琥珀口径，不随强调色漂移）。 */
    const val ZoneTagStrokeAlpha = 0.7f
}

/**
 * N-UI-008 §2.5 · HUD 页顶装饰条覆盖层（应用内，纯装饰）。
 *
 * 工程红线（与既有 HUD 装饰层同源纪律，FEAT-046 §8 对齐）：
 *  - **纯装饰、禁承载信息**：微码 / ZONE 状态 / 读数全部为固定文案，
 *    不冒充系统状态；装饰读数（84 40）明示非真实遥测（§8）；
 *  - **不进无障碍树**：整条 `clearAndSetSemantics { }`（T07 / AC-5）；
 *  - **穿透点击**：无 pointerInput，命中测试结构性不拦截触摸；
 *  - **零组合成本**：非 HUD 态整层 if 早退不组合 —— 关闭态与基线
 *    零差异（AC-1）；警示三角闪烁仅 FULL 档（3 次 × 900ms 后停，
 *    §3.4 —— 静置后 0 invalidation，AC-4）；
 *  - 装配点：AbyssRoot 内容之上、底栏之下（与既有 HUD 覆盖层同 z 序）。
 *
 * §18 去遮挡（用户指令「有些装饰互相遮挡，修复问题」）：
 *  - [contentInsetEnd] —— 右舷舰轨在位时传舰轨宽度（App 壳
 *    `hudRailWidth(...)`），页顶装饰簇（ZONE 警示牌 / 雷达盘 / 粗横
 *    带 / 点阵带）收缩到内容舱内绘制，不再越过舰轨分界与舰轨顶部
 *    装饰互相遮挡；默认 0（详情页 / mpkg / 分页桥壳整宽原样）。
 */
@Composable
fun HudOverlay(modifier: Modifier = Modifier, contentInsetEnd: Dp = 0.dp) {
    val hud = LocalHudTheme.current ?: return
    val tokens = hud.tokens
    val profile = hud.resolvedMotionProfile()
    val density = hud.decoration.density
    // 合并批次：结构线色组合期捕获（drawBehind 内不可调用组合性取色）。
    val line = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxSize()
            // 装饰层红线：整条清空语义 —— 不进无障碍树（T07 / AC-5）。
            .clearAndSetSemantics { },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
                // §18 去遮挡：右舷舰轨在位时，页顶装饰簇（ZONE 警示牌 /
                // 雷达盘 / 粗横带 / 点阵带）收缩到内容舱内绘制 —— 不再
                // 越过舰轨分界线与舰轨顶部簇（雷达盘）互相遮挡；
                // 详情页 / 其余宿主（contentInsetEnd = 0）整宽原样。
                .padding(end = contentInsetEnd)
                .padding(horizontal = 16.dp, vertical = 2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左簇：系统微码 + 装饰读数（Canvas 语义，等宽三层 micro 档）
                Column(Modifier.weight(1f)) {
                    HudDecorText(
                        text = HudDecor.MICROCODE,
                        color = tokens.TextDim,
                    )
                    if (density > 0f) {
                        HudDecorText(
                            text = "${HudDecor.LINK} · ${HudDecor.READOUT}",
                            color = tokens.TextDim,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                // 右簇：ZONE 警示牌（§17：描边切角框化，参考图「ZONE : DANGER」
                // 警示牌语汇）+ 六边形雷达盘（M5 样貌升级；amber 警示 +
                // cyan 雷达读数，青色面积仍 <15%）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HudZoneTag(tokens.Amber, profile)
                    Spacer(Modifier.width(8.dp))
                    HudHexRadar()
                }
            }
            Spacer(Modifier.height(4.dp))
            // 条底 3dp 粗横带（M5：结构线色 @55%，随强调色换装）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.BandHeight)
                    // drawBehind 单笔绘制（装饰色不进无障碍树）
                    .drawBehind {
                        drawRect(line.copy(alpha = HudChrome.BandAlpha))
                    },
            )
            // §17 点阵数据流带（参考图「点阵分隔带」语汇；纯装饰，随强调色换装
            // ；§18 装配面收口：页顶装饰条为唯一装配点，章节头 / 舰轨底部
            // 两处随去遮挡批次退役）
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.DotSize)
                    .hudDotStrip(line.copy(alpha = HudChrome.DotAlpha)),
            )
        }
    }
}

/**
 * §17 ZONE 警示牌：切角描边框 + 警示三角 + 冻结串（参考图警示牌语汇）。
 *
 * 纯装饰（外层 [HudOverlay] 已整层 `clearAndSetSemantics`）；描边色 =
 * 告警语义琥珀（四通道表意不动），闪烁档位接既有 [HudWarnTriangle]。
 */
@Composable
private fun HudZoneTag(color: Color, profile: HudMotionProfile) {
    Row(
        modifier = Modifier
            .border(
                width = HudChrome.StrokeWidth,
                color = color.copy(alpha = HudBackdropChrome.ZoneTagStrokeAlpha),
                shape = HudShapes.cutSmallShape(),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HudWarnTriangle(color, profile)
        Spacer(Modifier.width(4.dp))
        HudDecorText(
            text = HudDecor.ZONE_ACTIVE,
            color = color,
        )
    }
}

/** 等宽装饰微码（micro 档 9sp —— 不进 strings.xml、不参与朗读）。 */
@Composable
private fun HudDecorText(text: String, color: Color) {
    Text(
        text = text,
        style = hudMonoStyle(HudMono.Micro),
        color = color,
    )
}

/**
 * N-UI-008 §3.3 · HUD 等宽字阶组装器（公开单点，M3 `labelSmall` 基座）。
 *
 * - 基座取 `MaterialTheme.typography.labelSmall`（行高 / 字距跟 M3 基线走，
 *   只覆写字号与字族）—— 与 M0 批次 `HudDecorText` 的既有组装逐字节一致
 *   （本函数即那次组装的收口，非新视觉）；
 * - 冻结档位见 [HudMono]（micro 9sp / label 11sp / readout 14sp）；
 * - 仅供 HUD 作用域内的装饰 / 读数消费面取用 —— 语义文案继续走
 *   `MaterialTheme.typography` 正常字阶（§2.3 文案治理红线不动）。
 */
@Composable
fun hudMonoStyle(size: TextUnit): TextStyle =
    MaterialTheme.typography.labelSmall.copy(
        fontSize = size,
        fontFamily = FontFamily.Monospace,
    )

/** 警示三角（HUD 战术语汇；FULL 档 3 次 × 900ms 闪烁后常亮）。 */
@Composable
private fun HudWarnTriangle(color: Color, profile: HudMotionProfile) {
    if (!profile.warnFlash) {
        HudTriangleShape(color)
        return
    }
    // 一次性 3 闪（LaunchedEffect 一次性动画，停驻后 0 invalidation）
    val alpha = remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        repeat(HudBackdropChrome.WarnFlashTimes) {
            alpha.snapTo(HudBackdropChrome.WarnFlashLow)
            alpha.animateTo(1f, tween(HudBackdropChrome.WarnFlashHalfMs))
            alpha.animateTo(HudBackdropChrome.WarnFlashLow, tween(HudBackdropChrome.WarnFlashHalfMs))
        }
        alpha.snapTo(1f)
    }
    Box(
        modifier = Modifier
            .size(HudBackdropChrome.WarnTriangle)
            .drawBehind {
                // 等边三角（确定性顶点，无运行期随机）
                val stroke = HudBackdropChrome.WarnTriangleStroke.toPx()
                drawLine(color.copy(alpha = alpha.value), Offset(size.width / 2f, 0f), Offset(size.width, size.height), stroke)
                drawLine(color.copy(alpha = alpha.value), Offset(size.width, size.height), Offset(0f, size.height), stroke)
                drawLine(color.copy(alpha = alpha.value), Offset(0f, size.height), Offset(size.width / 2f, 0f), stroke)
            },
    )
}

@Composable
private fun HudTriangleShape(color: Color) {
    Box(
        modifier = Modifier
            .size(HudBackdropChrome.WarnTriangle)
            .drawBehind {
                val stroke = HudBackdropChrome.WarnTriangleStroke.toPx()
                drawLine(color, Offset(size.width / 2f, 0f), Offset(size.width, size.height), stroke)
                drawLine(color, Offset(size.width, size.height), Offset(0f, size.height), stroke)
                drawLine(color, Offset(0f, size.height), Offset(size.width / 2f, 0f), stroke)
            },
    )
}
