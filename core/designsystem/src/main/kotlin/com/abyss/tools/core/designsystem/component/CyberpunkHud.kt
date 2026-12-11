package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.CyberpunkColors
import com.abyss.tools.core.designsystem.theme.CyberpunkDecor
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme

/**
 * ARC-014 M2 §6.2 · 赛博档 HUD 装饰层（扫描线 + 四角 L 角标）。
 *
 *  - **纯装饰层，禁承载信息**（§6.2 红线）：扫描线 alpha 0.05（≤ 0.06
 *    上限），只制造 CRT 静态纹理，不影响任何文字对比度；四角 L 角标
 *    为义眼 HUD 瞄准框语义，冷青描边（13.98:1 on Bg，装饰性可见）；
 *  - **穿透点击**：本层只有 drawBehind 绘制，无任何 pointerInput ——
 *    Compose 命中测试只命中输入处理节点，纯绘制层结构性不拦截触摸；
 *  - **零组合成本**：档外整层不组合（if 早退），档内无动画、无状态，
 *    drawBehind 每帧重绘 ~200 条 1dp 横线（GPU 一次填充，实测开销可
 *    忽略），减弱动效无需特判（纯静态纹理，非动效）；
 *  - 装配点：`AbyssRoot` 内容之上、底栏之下（z 序见 §9.1）—— 底栏为
 *    近黑实底，扫描线不覆盖底栏，保持指示条语义干净。
 */
@Composable
fun CyberpunkHudOverlay(modifier: Modifier = Modifier) {
    if (!LocalCyberpunkTheme.current) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // ── 扫描线：每 4dp 一条 1dp 横线（alpha 0.05，§6.2 红线内）──
                val scanline = CyberpunkColors.On.copy(alpha = CyberpunkDecor.ScanlineAlpha)
                val lineH = CyberpunkDecor.ScanlineHeight.toPx()
                val step = CyberpunkDecor.ScanlineSpacing.toPx()
                var y = 0f
                while (y < size.height) {
                    drawRect(
                        color = scanline,
                        topLeft = Offset(0f, y),
                        size = Size(size.width, lineH),
                    )
                    y += step
                }
                // ── 四角 L 角标（义眼 HUD 瞄准框，装饰层禁承载信息）──────
                val arm = CyberpunkDecor.HudBracketArm.toPx()
                val inset = CyberpunkDecor.HudBracketInset.toPx()
                val stroke = CyberpunkDecor.HudBracketStroke.toPx()
                val bracket = CyberpunkColors.Secondary.copy(alpha = CyberpunkDecor.HudBracketAlpha)
                val left = inset
                val top = inset
                val right = size.width - inset
                val bottom = size.height - inset
                // 左上
                drawLine(bracket, Offset(left, top + arm), Offset(left, top), stroke)
                drawLine(bracket, Offset(left, top), Offset(left + arm, top), stroke)
                // 右上
                drawLine(bracket, Offset(right - arm, top), Offset(right, top), stroke)
                drawLine(bracket, Offset(right, top), Offset(right, top + arm), stroke)
                // 左下
                drawLine(bracket, Offset(left, bottom - arm), Offset(left, bottom), stroke)
                drawLine(bracket, Offset(left, bottom), Offset(left + arm, bottom), stroke)
                // 右下
                drawLine(bracket, Offset(right - arm, bottom), Offset(right, bottom), stroke)
                drawLine(bracket, Offset(right, bottom), Offset(right, bottom - arm), stroke)
            },
    )
}
