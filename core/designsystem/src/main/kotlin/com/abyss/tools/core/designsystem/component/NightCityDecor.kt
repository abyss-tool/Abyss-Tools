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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.CyberpunkSkin
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkSkin
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme
import com.abyss.tools.core.designsystem.theme.NightCityDecor
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * FEAT-046 · 夜之城 HUD 皮肤装饰层（v0.12.29 M1，§8）。
 *
 * 复刻参考图顶部 HUD 状态条语汇：左簇「//SYS 微码 + 条码」、右簇
 * 「ZONE : DANGER 三角 + 静态雷达圆盘」、条底 1dp 暗红结构分隔线，
 * 外加全屏低透明度斜切装饰线（参考图 1「红色斜切装饰片零星分布」）。
 *
 * 工程红线（与 [CyberpunkHudOverlay] 同源纪律，FEAT-046 §8）：
 *  - **纯装饰层，禁承载信息**：时间 / 电量 / 信号等真实系统状态一律
 *    不画（不冒充系统状态栏，不与「信号显示伪装」功能重叠 —— 二者
 *    互不干扰）；微码 / DANGER / 条码 / 雷达全部为固定文案装饰；
 *  - **不进无障碍树**：整条 `clearAndSetSemantics {}`，无
 *    contentDescription，TalkBack 顺序与基线零变化（T07）；
 *  - **穿透点击**：无 pointerInput，Compose 命中测试结构性不拦截触摸；
 *  - **M1 全静态**：雷达针固定角度、无动画无状态 —— 减弱动效零特判
 *    （动效气质 D6 的雷达旋转 / 描边呼吸随 M2 批次）；
 *  - **零组合成本**：非 NCITY_HUD 态（含赛博 VIDEO_NEON 档与关闭态）
 *    整层 if 早退不组合 —— 关闭态与基线零差异（T01）；
 *  - 装配点：`AbyssRoot` 内容之上、底栏之下，与 [CyberpunkHudOverlay]
 *    同 z 序（底栏近黑实底，装饰不覆盖底栏）。
 */
@Composable
fun NightCityHudOverlay(modifier: Modifier = Modifier) {
    val cyber = LocalCyberpunkTheme.current
    val skin = LocalCyberpunkSkin.current
    // 双重判定：皮肤装饰仅赛博档 + NCITY_HUD 皮肤态组合（档外零成本）。
    if (!cyber || skin != CyberpunkSkin.NCITY_HUD) return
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
            // ── 条底 1dp 暗红结构分隔线（参考图「顶部红色分隔线」）──────────
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
                    .height(NightCityDecor.StripDividerStroke)
                    .background(lineDim.copy(alpha = 0.6f)),
            )
        }
    }
}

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

/** 条码段宽表（单位 = [NightCityDecor.BarcodeSegmentBase] 倍数，8 段一循环）。 */
private val NightCityBarcodeSegments = intArrayOf(2, 1, 3, 1, 2, 2, 1, 3)
