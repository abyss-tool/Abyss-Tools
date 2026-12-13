package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import kotlin.math.abs

/**
 * N-UI-009 §5.5 · 主题开 / 关信号幕布（单活页、纯绘制层）。
 *
 * 工程红线（与 N-ANIM-003 裁决同源）：
 *  - **单活页**：幕布只是覆盖层，不承载路由、不双页组合、不截图、不持有
 *    全屏 Bitmap（`Canvas` 静态绘制 + `Animatable` 驱动，静止时零持续
 *    invalidation，§8.2）；
 *  - **输入拦截**：`pointerInput` 消费全部指针事件（`clearAndSetSemantics`
 *    只清语义、不拦点击 —— 两者都要）；返回拦截由宿主 `BackHandler`
 *    承接（§5.4）；
 *  - **无障碍隔离**：幕布自身 `clearAndSetSemantics { }` —— 装饰串
 *    `THEME ONLINE` / `THEME OFFLINE` 不进无障碍树（真实状态由设置页
 *    Switch 朗读，FR-016）；宿主在转场期间对底层内容做语义隔离；
 *  - **降级档**（D-09 / FR-014）：系统减弱动效 / REDUCED / STATIC /
 *    HIGH_CONTRAST → 取消扫描 / 故障切片 / 炫光，只保留 ≤120ms 的纯黑
 *    淡出；
 *  - **固定 token**：颜色全部来自 [HudTransitionTokens]，不随即将切换的
 *    主题跳动；无圆角、无投影、无图片（§5.5 视觉红线）。
 *
 * 放在 `core:designsystem`（theme/hud），不进 motion_transition_lint 的
 * M123 扫描面（AbyssRoot / PagingTabContent / component/**）—— 幕布是
 * token 定义层的一部分，AbyssRoot 换页链路保持直切纪律零动画（§7.1）。
 */
@Composable
fun HudSignalCurtain(
    phase: HudThemeCurtainPhase,
    targetEnabled: Boolean,
    generation: Int,
    motion: HudMotion,
    onCovered: (Int) -> Unit,
    onRevealed: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 降级裁决：FULL + 系统未减弱才走完整序列；其余档只允许 ≤120ms 淡出。
    val systemReduced = rememberReducedMotion()
    val fullFx = resolveHudMotion(motion, systemReducedMotion = systemReduced)
        .scanline == HudScanline.SWEEP
    val coverMs = if (fullFx) HudTransitionTokens.CoverMs else HudTransitionTokens.ReducedFadeMs
    val revealMs = if (targetEnabled) HudTransitionTokens.RevealMs else HudTransitionTokens.RevealOffMs

    val cover = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val textMeasurer = rememberTextMeasurer()
    val statusLayout = remember(targetEnabled) {
        textMeasurer.measure(
            text = AnnotatedString(
                if (targetEnabled) HudDecor.THEME_ONLINE else HudDecor.THEME_OFFLINE,
            ),
            style = TextStyle(
                fontFamily = HudRajdhani,
                fontWeight = FontWeight.SemiBold,
                fontSize = HudMono.Label,
                lineHeight = 14.sp,
                letterSpacing = 1.4.sp,
                color = HudTransitionTokens.ScanCyan,
            ),
        )
    }

    // 相位驱动：COVERING 覆盖 → 回执；REVEALING 揭示 → 回执。取消 / 越相
    // 位由状态机 fail-open 收口（宿主直接移除幕布 = IDLE 清屏）。
    LaunchedEffect(phase, generation) {
        when (phase) {
            HudThemeCurtainPhase.COVERING -> {
                cover.snapTo(0f)
                reveal.snapTo(0f)
                cover.animateTo(1f, tween(coverMs))
                onCovered(generation)
            }
            HudThemeCurtainPhase.SWAPPING -> {
                // 全黑保持（HoldMs 由状态机换帧等待承接）：幕布恒满 alpha。
                cover.snapTo(1f)
            }
            HudThemeCurtainPhase.REVEALING -> {
                reveal.animateTo(1f, tween(revealMs))
                onRevealed(generation)
            }
            HudThemeCurtainPhase.IDLE -> Unit
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .zIndex(1f)
            // 输入全拦截：幕布期间点击 / 多指不穿透（FR-006；clearAndSetSemantics
            // 只清语义不拦指针，两者缺一不可）。
            .pointerInput(generation) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            // 装饰串与幕布整体不进无障碍树（FR-016：真实状态由 Switch 朗读）。
            .clearAndSetSemantics { },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCurtain(
                cover = cover.value,
                reveal = reveal.value,
                fullFx = fullFx,
                generation = generation,
                statusLayout = statusLayout,
            )
        }
    }
}

/** 幕布宿主便捷装配：读控制器状态，IDLE 时不组合幕布（零常驻开销）。 */
@Composable
fun HudSignalCurtainHost(
    controller: CyberpunkThemeTransitionController,
    motion: HudMotion,
    modifier: Modifier = Modifier,
) {
    if (!controller.isTransitioning.value) return
    val target = controller.target.value ?: return
    HudSignalCurtain(
        phase = controller.phase.value,
        targetEnabled = target,
        generation = controller.generation.value,
        motion = motion,
        onCovered = controller::onCovered,
        onRevealed = controller::onRevealed,
        modifier = modifier,
    )
}

// ── 绘制内核（纯 draw 层，无 second composition）─────────────────────────

/**
 * 确定性故障切片 Y 坐标表（单次事件最多 [HudTransitionTokens.MaxGlitchSlices]
 * 条、仅揭示前 18% 窗口、不循环、禁 Random —— §5.5 红线）。
 */
private val GlitchSlicePatterns = listOf(
    floatArrayOf(0.22f, 0.61f, 0.84f),
    floatArrayOf(0.14f, 0.47f, 0.77f),
    floatArrayOf(0.31f, 0.68f, 0.55f),
    floatArrayOf(0.09f, 0.52f, 0.91f),
)

private fun DrawScope.drawCurtain(
    cover: Float,
    reveal: Float,
    fullFx: Boolean,
    generation: Int,
    statusLayout: TextLayoutResult,
) {
    val w = size.width
    val h = size.height
    if (cover <= 0f && reveal <= 0f) return

    if (!fullFx) {
        // 降级档：纯黑淡入淡出（≤120ms），无扫描 / 故障 / 文字（D-09）。
        val alpha = (cover * (1f - reveal)).coerceIn(0f, 1f)
        drawRect(color = HudTransitionTokens.OverlayBlack, size = size, alpha = alpha)
        return
    }

    if (reveal <= 0f) {
        // 覆盖 / 保持阶段：整屏近黑（alpha = cover）。
        drawRect(color = HudTransitionTokens.OverlayBlack, size = size, alpha = cover)
        // 上缘红轨随 cover 进入、保持。
        val railH = HudTransitionTokens.RailHeightDp.dp.toPx() * cover
        drawRect(
            color = HudTransitionTokens.ScanRed,
            topLeft = Offset(0f, 0f),
            size = Size(w, railH),
            alpha = 0.9f * cover,
        )
        // 中部青色同步线随 cover 展开。
        val lineH = HudTransitionTokens.SyncLineHeightDp.dp.toPx()
        val lineW = w * 0.42f * cover
        drawRect(
            color = HudTransitionTokens.ScanCyan,
            topLeft = Offset((w - lineW) / 2f, h / 2f - lineH / 2f),
            size = Size(lineW, lineH),
            alpha = 0.85f * cover,
        )
        // 全黑保持期：状态行 + 少量黄色刻度（固定 token，非主题色）。
        if (cover >= 1f) {
            drawText(
                textLayoutResult = statusLayout,
                topLeft = Offset(
                    (w - statusLayout.size.width) / 2f,
                    h / 2f + 28.dp.toPx(),
                ),
            )
            val tickY = h / 2f - 28.dp.toPx()
            val tickH = 1.dp.toPx()
            repeat(4) { i ->
                val tickW = (10 + i * 6).dp.toPx()
                drawRect(
                    color = HudTransitionTokens.ScanYellow,
                    topLeft = Offset(w * 0.72f + i * 14.dp.toPx(), tickY),
                    size = Size(tickW, tickH),
                    alpha = 0.7f,
                )
            }
        }
        return
    }

    // 揭示阶段：12 条横向百叶，自中间向上下揭开（BlindStagger 边缘迟滞）。
    val barH = h / HudTransitionTokens.BlindCount
    val half = (HudTransitionTokens.BlindCount - 1) / 2f
    for (i in 0 until HudTransitionTokens.BlindCount) {
        val centerDist = abs(i - half) / half
        val local = (
            reveal * (1f + HudTransitionTokens.BlindStagger) -
                centerDist * HudTransitionTokens.BlindStagger
            ).coerceIn(0f, 1f)
        val visible = (1f - local) * barH
        if (visible > 0.5f) {
            drawRect(
                color = HudTransitionTokens.OverlayBlack,
                topLeft = Offset(0f, i * barH + (barH - visible)),
                size = Size(w, visible),
            )
        }
    }
    // 红轨保持至尾段、青线随揭示退场。
    val railKeep = (1f - reveal).coerceIn(0f, 1f)
    val railH = HudTransitionTokens.RailHeightDp.dp.toPx() * railKeep
    drawRect(
        color = HudTransitionTokens.ScanRed,
        topLeft = Offset(0f, 0f),
        size = Size(w, railH),
        alpha = 0.9f * railKeep,
    )
    val lineH = HudTransitionTokens.SyncLineHeightDp.dp.toPx()
    val lineW = w * 0.42f * railKeep
    drawRect(
        color = HudTransitionTokens.ScanCyan,
        topLeft = Offset((w - lineW) / 2f, h / 2f - lineH / 2f),
        size = Size(lineW, lineH),
        alpha = 0.85f * railKeep,
    )
    // 状态行淡出（Settle 收口并入选示尾段）：以 TextLayoutResult.copy 换色
    // 控制透明度（版本安全，不依赖 drawText 的 alpha 重载）。
    val textAlpha = (1f - reveal * 2f).coerceIn(0f, 1f)
    if (textAlpha > 0f) {
        drawText(
            textLayoutResult = statusLayout.copy(
                color = HudTransitionTokens.ScanCyan.copy(alpha = textAlpha),
            ),
            topLeft = Offset(
                (w - statusLayout.size.width) / 2f,
                h / 2f + 28.dp.toPx(),
            ),
        )
    }
    // 确定性故障切片：仅揭示前 18% 窗口、≤MaxGlitchSlices 条、不循环。
    if (reveal in 0.02f..0.18f) {
        val pattern = GlitchSlicePatterns[generation % GlitchSlicePatterns.size]
        val sliceH = 2.dp.toPx()
        val fade = 1f - (reveal - 0.02f) / 0.16f
        pattern.take(HudTransitionTokens.MaxGlitchSlices).forEachIndexed { i, yRatio ->
            val xOff = ((generation + i) % 3 - 1) * 8.dp.toPx()
            drawRect(
                color = if (i % 2 == 0) HudTransitionTokens.ScanCyan else HudTransitionTokens.ScanRed,
                topLeft = Offset(xOff, yRatio * h),
                size = Size(w * 0.3f, sliceH),
                alpha = 0.6f * fade,
            )
        }
    }
}
