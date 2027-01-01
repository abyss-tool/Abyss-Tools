package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * N-UI-008 §17 · 分段式数据条（参考图「弹药 / 生命体征条」语汇）。
 *
 * 数据绑定的确定态进度件：进度映射为 N 段离散方段（满段 + 边界段按比例
 * 部分填充），底槽整段常亮 —— 参考 HUD 的「分段刻度读数」而非连续条。
 *
 * 消费面（唯一）：[com.abyss.tools.core.designsystem.component.AbyssLoadingIndicator] /
 * [com.abyss.tools.core.designsystem.component.AbyssWavyProgress] 的 HUD
 * 档确定态分支（20 个下载 / 备份 / 扫描类调用点经该封装自动继承）。
 *
 * 纪律：
 *  - **零新增动画**：静态直画（进度推进由调用方状态驱动重绘，无
 *    infiniteTransition —— AC-4 口径，四档动效全兼容，reduced-motion
 *    无需降级分支）；
 *  - **draw 阶段读进度**：`progress` 为 `() -> Float`，在 `drawBehind`
 *    内调用 —— 与 M3 LinearProgressIndicator 同取值链，逐帧进度不触发
 *    重组（§8 性能预算）；
 *  - **fail-closed**：NaN / 越界经 [hudSegmentFillCount] /
 *    [hudSegmentPartial] 纯函数收口（拒绝猜测，与 HudMotion.parse 同构）；
 *  - **色语义**：填充 = `colorScheme.secondary`（状态族 —— 义眼红档为
 *    霓虹青，与 PullToRefresh HUD 指示器 /「进度条用青」口径同源，随
 *    强调色档位互换）；底槽 = 同色低透明度；
 *  - **仅 HUD 作用域**：`LocalHudTheme` 为 null 时整件不组合（双保险
 *    早退，调用方分支之外的防护 —— AC-1 关闭态零漂移）。
 */
@Composable
fun HudSegmentBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    segments: Int = HudSegmentBarChrome.SegmentCount,
    barHeight: androidx.compose.ui.unit.Dp = HudSegmentBarChrome.BarHeight,
) {
    if (LocalHudTheme.current == null) return
    // 数据线色：义眼红 / 荧光黄档 = 副色调（青，与 PullToRefresh HUD 指示器 /
    //「进度条用青」口径同源）；霓虹青档 = 主色调（线族副色调为红 —— 参考视频
    // 青档下数据条仍为青，不随副色调变红）
    val fill = hudDataLine()
    val track = fill.copy(alpha = HudSegmentBarChrome.TrackAlpha)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .drawBehind {
                val segCount = segments.coerceAtLeast(1)
                val gap = HudSegmentBarChrome.SegmentGap.toPx()
                val cellW = ((size.width - gap * (segCount - 1)) / segCount)
                    .coerceAtLeast(0f)
                if (cellW <= 0f) return@drawBehind
                val p = progress()
                val full = hudSegmentFillCount(p, segCount)
                val partial = hudSegmentPartial(p, segCount) * cellW
                var x = 0f
                for (i in 0 until segCount) {
                    // 底槽整段常亮（低透明度）
                    drawRect(track, topLeft = Offset(x, 0f), size = Size(cellW, size.height))
                    if (i < full) {
                        drawRect(fill, topLeft = Offset(x, 0f), size = Size(cellW, size.height))
                    } else if (i == full && partial > 0f) {
                        // 边界段按比例部分填充
                        drawRect(fill, topLeft = Offset(x, 0f), size = Size(partial, size.height))
                    }
                    x += cellW + gap
                }
            },
    )
}

/**
 * 满段计数（纯函数，JVM 单测锚点）。
 *
 * fail-closed：`segments <= 0` / NaN / 非正进度 → 0；`>= 1f` → 满段
 * （与 CyberpunkAccent.parse / hudSlotNumber 同构的拒绝猜测裁决）。
 */
fun hudSegmentFillCount(progress: Float, segments: Int): Int {
    if (segments <= 0) return 0
    if (progress.isNaN() || progress <= 0f) return 0
    if (progress >= 1f) return segments
    return (progress * segments).toInt()
}

/**
 * 边界段填充比例 0..1（纯函数，JVM 单测锚点）。
 *
 * 满档（0 / 1）与 fail-closed 输入一律 0 —— 边界段只承载「不足一段」
 * 的尾部进度，不与满段计数叠加。
 */
fun hudSegmentPartial(progress: Float, segments: Int): Float {
    if (segments <= 0) return 0f
    if (progress.isNaN() || progress <= 0f || progress >= 1f) return 0f
    val scaled = progress * segments
    return scaled - scaled.toInt()
}

/** 分段条 chrome 常量（单一事实源，避免散落字面量）。 */
object HudSegmentBarChrome {

    /** 默认段数（参考图弹药条密度：16 段 / 屏宽）。 */
    const val SegmentCount = 16

    /** 条高（离散方段的战术读数高度，低于 M3 轨道 4dp 以内）。 */
    val BarHeight = 4.dp

    /** 段间距。 */
    val SegmentGap = 2.dp

    /** 底槽 alpha（同色低透明度常亮）。 */
    const val TrackAlpha = 0.16f
}

/**
 * N-UI-008 §29 · RAM 插槽排（海报贴近批次）。
 *
 * 参考海报顶区「CYBERDECK RAM」的**内存条插槽行**语汇：一排立式内存条
 * 小字形（插槽主体 + 底缘引脚刻度），满槽 = 数据线色实心（义眼红档下
 * 为青，海报「前半青色」口径），空槽 = 结构线族低透明度描边（红档下为
 * 暗红描边，海报「后半红色」口径）。
 *
 * 纪律（与 [HudSegmentBar] 同源口径）：
 *  - **零新增动画**：静态直画，无 infiniteTransition（AC-4）；
 *  - **draw 阶段读进度**：`progress` 为 `() -> Float`，在 `drawBehind`
 *    内调用（逐帧进度不触发重组，§8 性能预算）；
 *  - **离散无边界段**：内存条为整支语汇，满槽计数复用
 *    [hudSegmentFillCount]（无部分填充 —— 与海报「支为单位」同构）；
 *  - **fail-closed**：宽度不足时按槽宽收口可容纳支数（不截半支、不外推）；
 *  - **仅 HUD 作用域**：`LocalHudTheme` 为 null 时整件不组合（AC-1
 *    关闭态零漂移）；
 *  - 消费面（唯一）：页顶装饰条读数排（[HudOverlay][com.abyss.tools.core.designsystem.theme.hud.HudOverlay]
 *    的读数条中段）—— 装饰位（明示非真实遥测：满槽由装饰档位驱动，
 *    不绑定内存数据）。
 */
@Composable
fun HudRamSlotRow(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    slots: Int = HudRamChrome.SlotCount,
) {
    if (LocalHudTheme.current == null) return
    // 满槽 = 数据线色（义眼红 / 荧光黄档为副色调青 —— 海报 RAM 满槽青）；
    // 空槽 = 结构线族（primary —— 红档下暗红描边，海报空槽红口径）。
    val fill = hudDataLine()
    val track = MaterialTheme.colorScheme.primary.copy(alpha = HudRamChrome.TrackAlpha)
    val stroke = HudChrome.StrokeWidth
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HudRamChrome.RowHeight)
            .drawBehind {
                val slotW = HudRamChrome.SlotWidth.toPx()
                val slotH = HudRamChrome.SlotHeight.toPx()
                val pinW = HudRamChrome.PinWidth.toPx()
                val pinH = HudRamChrome.PinHeight.toPx()
                val gap = HudRamChrome.SlotGap.toPx()
                val strokePx = stroke.toPx()
                if (slotW <= 0f || slotH <= 0f || pinW <= 0f || pinH <= 0f) return@drawBehind
                val step = slotW + gap
                // 可容纳支数（fail-closed：宽度不足收口支数，不截半支）
                val count = ((size.width + gap) / step).toInt().coerceIn(0, slots.coerceAtLeast(0))
                if (count <= 0) return@drawBehind
                val full = hudSegmentFillCount(progress(), count)
                // 横向居中铺排（读数排中段装饰，不贴左缘）
                val rowW = count * step - gap
                val x0 = (size.width - rowW) / 2f
                // 字形纵向布局：插槽主体上、引脚下，整行在 RowHeight 内居中
                val glyphH = slotH + pinH
                val y = (size.height - glyphH) / 2f
                val pins = HudRamChrome.PinCount.coerceAtLeast(0)
                for (i in 0 until count) {
                    val x = x0 + i * step
                    if (i < full) {
                        // 满槽：数据线色实心插槽 + 同色引脚
                        drawRect(fill, topLeft = Offset(x, y), size = Size(slotW, slotH))
                        drawRamPins(fill, x, y, slotW, slotH, pinW, pinH, pins)
                    } else {
                        // 空槽：结构线族细描边 + 同色暗引脚（海报「后半红色」）
                        drawRect(
                            track,
                            topLeft = Offset(x, y),
                            size = Size(slotW, slotH),
                            style = Stroke(strokePx),
                        )
                        drawRamPins(track, x, y, slotW, slotH, pinW, pinH, pins)
                    }
                }
            },
    )
}

/** 内存条底缘引脚刻度（§29）：`pins` 个小竖条在插槽宽度内等距分布。 */
private fun DrawScope.drawRamPins(
    color: Color,
    x: Float,
    y: Float,
    slotW: Float,
    slotH: Float,
    pinW: Float,
    pinH: Float,
    pins: Int,
) {
    if (pins <= 0) return
    for (p in 0 until pins) {
        val px = x + slotW * (p + 1f) / (pins + 1f) - pinW / 2f
        drawRect(color, topLeft = Offset(px, y + slotH), size = Size(pinW, pinH))
    }
}

/** RAM 插槽排 chrome 常量（单一事实源，避免散落字面量）。 */
object HudRamChrome {

    /** 默认支数（与分段条段密度同口径：16 支 / 行）。 */
    const val SlotCount = 16

    /** 插槽主体宽（立式内存条窄身）。 */
    val SlotWidth = 6.dp

    /** 插槽主体高。 */
    val SlotHeight = 12.dp

    /** 支间距。 */
    val SlotGap = 3.dp

    /** 底缘引脚数（内存条触点刻度）。 */
    const val PinCount = 3

    /** 引脚宽。 */
    val PinWidth = 1.dp

    /** 引脚高（插槽主体下方贴排）。 */
    val PinHeight = 2.dp

    /** 行高（插槽主体 + 引脚的总字形高度）。 */
    val RowHeight = 14.dp

    /** 空槽描边 alpha（结构线族口径，红档下为暗红细描边）。 */
    const val TrackAlpha = 0.45f
}
