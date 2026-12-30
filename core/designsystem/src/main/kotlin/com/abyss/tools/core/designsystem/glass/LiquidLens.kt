// 液态透镜动画（N-UI-013 光学件）。N-ENG-012 拆分批自 AbyssGlassBottomBar.kt 迁出。
package com.abyss.tools.core.designsystem.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import kotlin.math.roundToInt

/**
 * 液态透镜（N-UI-013）：可变宽胶囊 —— 左右缘 = [resolveLensEdges]（前缘与
 * 尾缘之间），高度恒 [LensHeight]、垂直居中于栏体。所有几何在 layout /
 * graphicsLayer 阶段读 motion State：动画期间只有本节点重布局 + 重绘，
 * 组合树零感知；尾缘追上前缘后 State 不再写 → 零 invalidate。
 *
 * 层序（自下而上）：4a 玻璃透镜 → 4a′ 膜阶差平滑带（N-UI-014 F3）→
 * 4b 选中色薄膜 → 4c 取景窗字形（交接档）→ 4d 边缘渐变流光 → 4d-2 触碰
 * 弧光 → 4e 轮廓渐变描边。
 *
 * @param handoff 取景窗内容；null = 零位移模式（透镜只留玻璃材质与光效）。
 */
@Composable
internal fun LiquidLens(
    motion: AbyssLiquidMotion,
    backdrop: Backdrop?,
    style: AbyssGlassStyle,
    tint: Color,
    indicatorAlpha: Float,
    indicatorPressGain: Float,
    rimMode: AbyssRimMode,
    rimColor: Color,
    edgeColor: Color,
    edgeGlow: Float,
    touchRim: Float,
    /** N-UI-014 F3 · 膜阶差平滑带刷（null = 无采样源，本层不绘制）。 */
    membraneBand: Brush?,
    padPx: Float,
    slotPx: Float,
    stridePx: Float,
    modifier: Modifier = Modifier,
    handoff: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val heightPx = with(density) { LensHeight.toPx() }.roundToInt().coerceAtLeast(1)
    val topPx = with(density) { ((BarBodyHeight - LensHeight) / 2f).toPx() }
    val deformAmplitude = motion.deformAmplitude
    Box(
        modifier = modifier
            .layout { measurable, constraints ->
                val edges = resolveLensEdges(
                    motion.visualIndex.value,
                    motion.anchorIndex.value,
                    padPx,
                    slotPx,
                    stridePx,
                )
                val width = (edges.right - edges.left).roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(width, heightPx))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    // 绝对定位（非 placeRelative）：槽位几何以栏左缘为基准，
                    // 与 ③ 图标行的 Row 布局同一条基准线。
                    placeable.place(edges.left.roundToInt(), topPx.roundToInt())
                }
            }
            .graphicsLayer {
                // 按压等轴膨胀 × 长按形变（FR-TOUCH-002 独立 deform 通道）
                // × 拉伸变薄（体积守恒体感），全部纯函数 [resolveLensScale]。
                val scale = resolveLensScale(
                    motion.press.value,
                    motion.deform.value,
                    deformAmplitude,
                    motion.stretch.value,
                )
                scaleX = scale.scaleX
                scaleY = scale.scaleY
            }
            .clip(CircleShape),
    ) {
        // 4a 玻璃透镜（真实采样背景：blur + lens 折射 + 透镜凸起）
        AbyssGlassSurface(
            backdrop = backdrop,
            shape = CircleShape,
            style = style,
            m3Container = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.matchParentSize(),
        ) {}

        // 4a′ N-UI-014 F3 · 液滴-整栏膜阶差平滑带：沿液滴外沿 4dp 的 sweep
        // 交叉渐变（液滴膜 alpha ↔ 整栏膜 alpha 按角向权重插值）—— 修
        //「胶囊套胶囊」断裂感（D4）。只加不改：液滴本体参数逐字零触碰；
        // 描边沿外沿居中、外半被液滴 clip 裁去，净剩内 4dp 渐变带；与 4e
        // 1dp 轮廓光描边层序固定（本层在下、光描边在上，无双描边）。
        if (membraneBand != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val outline = CircleShape.createOutline(size, layoutDirection, this)
                        drawOutline(
                            outline = outline,
                            brush = membraneBand,
                            style = Stroke(DROPLET_MEMBRANE_BAND_WIDTH.toPx() * 2f),
                        )
                    },
            )
        }

        // 4b 选中色薄膜（FEAT-033：FROSTED palette.dropletIndicatorAlpha
        // + press*0.08；CLEAR clearIndicatorAlpha + press*0.04，压低保证
        // 背景文字 / 图标清晰可读）
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = indicatorAlpha + motion.press.value * indicatorPressGain
                }
                .background(tint, CircleShape),
        )

        // 4c 取景窗字形（交接档；零位移模式为空）
        handoff?.invoke()

        // 4d 边缘渐变流光（FEAT-033：FROSTED = FLOW 速度甩光带；CLEAR =
        // 静态玻璃高光，光带冻结中心、rim 增益、四角点光）。N-UI-013：
        // 甩带由前缘 − 尾缘的有向拉伸驱动（[AbyssLiquidMotion.velocity]）——
        // 拉伸时光带被甩向透镜根部一侧，前缘拉伸方向保持透亮。
        Box(
            Modifier
                .matchParentSize()
                .abyssLiquidRim(
                    motion,
                    mode = rimMode,
                    rimColor = rimColor,
                    glow = edgeGlow,
                ),
        )

        // 4d-2 触碰弧光（FR-TOUCH-001）：按压 / 拖动中透镜边缘的触碰高光
        // —— 径向光晕 + 近侧上下渐隐短弧；与整栏边缘光同一色温与总闸。
        Box(
            Modifier
                .matchParentSize()
                .abyssTouchRim(
                    motion,
                    rimColor = edgeColor,
                    strength = touchRim,
                    glow = edgeGlow,
                ),
        )

        // 4e 轮廓渐变描边（v0.11.22）：与整栏 ① 的边缘渐变高光同一色温、
        // 同一总闸；关闭时整条不绘制。N-UI-007：停靠位置由
        // [resolveRimSweepBrush] 从 225° 受光角推导 —— 与整栏描边、AGSL
        // 高光同一光源。
        if (edgeGlow > 0f) {
            val lensBorder = remember(edgeColor) { resolveRimSweepBrush(edgeColor) }
            Box(
                Modifier
                    .matchParentSize()
                    .clip(CircleShape)
                    .border(1.dp, lensBorder, CircleShape)
                    .graphicsLayer { alpha = edgeGlow },
            )
        }
    }
}
