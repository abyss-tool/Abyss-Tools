package com.abyss.tools.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.CyberpunkColors
import com.abyss.tools.core.designsystem.theme.CyberpunkDecor
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme
import kotlin.math.sin

/**
 * ARC-014 M2 §6.3 · 赛博档换档 glitch 转场宿主（一次性 ~250ms）。
 *
 * 对齐视频「红青双色 glitch 换装」语义：`LocalCyberpunkTheme` 翻转的
 * 瞬间（开启与关闭双向）播放一次性切片位移 + 通道分离 —— 品红与冷青
 * 条带左右错位、白色撕裂线横扫、屏幕两缘红青边带闪烁；进度驱动包络
 * （快起慢收），播完即整层消失，常驻成本为零。
 *
 * 工程纪律（§6.3 / §8 红线）：
 *  - **减弱动效自动降级直切**：`rememberReducedMotion()` 命中时不播
 *    —— 动效检测自身绝不能成为新故障源（fail-open 沿用）；
 *  - **一次性事件**：宿主恒组合（不随档位开关增删节点，state 不丢），
 *    内部以 previous/curr 翻转检测触发，进程重建 / 旋转不误播；
 *  - **确定性切片**：条带表为编译期常量（无运行期随机），绘制期正弦
 *    抖动由进度驱动 —— 真机逐帧与截图测试可复现；
 *  - **装饰层穿透点击**：仅 drawBehind 绘制，无 pointerInput；
 *  - **时长 token 化**：[CyberpunkDecor.GlitchDurationMs]（§9.2 门禁：
 *    动效时长不散落字面量）。
 */
@Composable
fun CyberpunkGlitchHost(modifier: Modifier = Modifier) {
    val cyber = LocalCyberpunkTheme.current
    val reducedMotion = rememberReducedMotion()
    var previous by remember { mutableStateOf(cyber) }
    val progress = remember { Animatable(1f) }
    var active by remember { mutableStateOf(false) }
    LaunchedEffect(cyber) {
        if (cyber != previous) {
            previous = cyber
            // §6.3：减弱动效（系统「移除动画」/ SafeMode / 远程 kill-switch
            // 任一命中）→ 不播，直切；档位切换本身是 CompositionLocal 瞬时
            // 重组，无中间态可残留。
            if (reducedMotion) return@LaunchedEffect
            active = true
            progress.snapTo(0f)
            progress.animateTo(
                1f,
                keyframes {
                    durationMillis = CyberpunkDecor.GlitchDurationMs
                    0.35f at 70
                    0.65f at 150
                },
            )
            active = false
        }
    }
    if (!active) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val p = progress.value
                // 进度包络：0~0.25 快起 / 0.25~0.7 平台 / 0.7~1 慢收（≤ 1）
                val envelope = when {
                    p < 0.25f -> p / 0.25f
                    p > 0.70f -> (1f - p) / 0.30f
                    else -> 1f
                }
                val maxShift = CyberpunkDecor.GlitchSliceMaxShift.toPx()
                // ── 确定性切片条带：错位色带 + 1dp 白色撕裂线 ─────────────
                for (band in CyberpunkGlitchBands) {
                    val shift = sin(p * 26f + band.phase) * maxShift * envelope
                    val top = size.height * band.y
                    drawRect(
                        color = band.tint.copy(
                            alpha = CyberpunkDecor.GlitchSliceAlpha * envelope,
                        ),
                        topLeft = Offset(shift - maxShift, top),
                        size = Size(size.width + 2f * maxShift, size.height * band.h),
                    )
                    drawRect(
                        color = CyberpunkColors.On.copy(alpha = 0.20f * envelope),
                        topLeft = Offset(shift - maxShift, top),
                        size = Size(size.width + 2f * maxShift, 1.dp.toPx()),
                    )
                }
                // ── 红青通道分离边带：左缘品红 / 右缘冷青（低 alpha 闪烁）─
                val edge = 6.dp.toPx()
                drawRect(
                    color = CyberpunkColors.Tertiary.copy(alpha = 0.10f * envelope),
                    topLeft = Offset(0f, 0f),
                    size = Size(edge, size.height),
                )
                drawRect(
                    color = CyberpunkColors.Secondary.copy(alpha = 0.10f * envelope),
                    topLeft = Offset(size.width - edge, 0f),
                    size = Size(edge, size.height),
                )
            },
    )
}

/**
 * 确定性切片条带表（§6.3）：y / h 为屏高占比，phase 为正弦抖动初相，
 * tint 在品红与冷青间交替（通道分离语义）。无运行期随机 —— 真机逐帧
 * 与 Robolectric 截图均可复现。
 */
private data class CyberpunkGlitchBand(
    val y: Float,
    val h: Float,
    val phase: Float,
    val tint: Color,
)

private val CyberpunkGlitchBands = listOf(
    CyberpunkGlitchBand(y = 0.18f, h = 0.030f, phase = 0.0f, tint = CyberpunkColors.Secondary),
    CyberpunkGlitchBand(y = 0.42f, h = 0.018f, phase = 2.1f, tint = CyberpunkColors.Tertiary),
    CyberpunkGlitchBand(y = 0.63f, h = 0.040f, phase = 4.2f, tint = CyberpunkColors.Secondary),
    CyberpunkGlitchBand(y = 0.80f, h = 0.022f, phase = 1.3f, tint = CyberpunkColors.Tertiary),
)
