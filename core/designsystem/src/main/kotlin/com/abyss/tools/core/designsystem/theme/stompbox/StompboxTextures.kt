package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-015 §4 补强（v0.12.x 精修批次）· 纹理占位与位图补强接口
 * ═══════════════════════════════════════════════════════════════════
 *
 * 海报档的纸面颗粒 / 丝印网点 / 卡纸微渐变在矢量语汇下只能「意会」：
 * 平涂 + 硬投影是海报的骨架，但真实海报的纸纹与丝印质感需要**位图补强**。
 * 本文件把「现在就能用的占位绘制」与「未来位图资产」收口到同一接口：
 *
 *  - [StompboxTextureAssets]：位图资产注入面（三槽 Painter，null 即占位）；
 *  - [LocalStompboxTextureAssets]：CompositionLocal 注入通道（宿主装配）；
 *  - [Modifier.stompboxTexture]：消费位 Modifier —— 有位图画位图，没位图
 *    画占位程序纹理（同尺寸语义，替换零改码）。
 *
 * 纹理纪律（风格卡 §7 Don't 的边界内）：
 *  - 占位程序纹理 = 平涂低透明度点阵 / 发丝线，不引入模糊与真实渐变
 *    （微渐变位图落地前，用两条极低透明度平涂带做「印刷留白」的示意，
 *    位图到位后即被 Painter 替换）；
 *  - 占位 / 位图共用 [StompboxTextureTokens]（透明度与纹理密度从令牌层
 *    取值，位图资产按同参数出图才能视觉无缝）。
 *
 * 使用位次：`.background(填充).stompboxTexture(槽位)` —— 纹理画在填充
 * 之上、内容之下（drawBehind 链序：先到先画）。
 */

/** 纹理槽位（与 [StompboxTextureAssets] 的三槽一一对应）。 */
enum class StompboxTextureSlot {
    /** 画布纸面颗粒（奶油画布的纸纹）。 */
    CANVAS_PAPER,

    /** 海报场印刷质感（钴蓝场的丝印网点 / 微渐变）。 */
    POSTER_FIELD,

    /** 贴纸 / 小件卡纸（方格贴纸的卡纸微渐变）。 */
    STICKER_STOCK,
}

/** 位图资产注入面：三槽 Painter，null = 该槽仍用占位程序纹理。 */
class StompboxTextureAssets(
    val canvasPaper: Painter? = null,
    val posterField: Painter? = null,
    val stickerStock: Painter? = null,
)

/** 宿主装配点：位图到位时 provide 本 Local，业务面零改动换图。 */
val LocalStompboxTextureAssets = compositionLocalOf { StompboxTextureAssets() }

/** 纹理令牌：占位与位图共用（出图参数的单一事实源）。 */
object StompboxTextureTokens {
    /** 纸面颗粒透明度（低到「可感不可读」，海报平涂语汇的保底）。 */
    const val PaperGrainAlpha: Float = 0.05f

    /** 纸面颗粒点距（6pt —— 点径约网格 16%）。 */
    val PaperGrainSpacing: Dp = 6.dp

    /** 丝印网点透明度。 */
    const val FieldHatchAlpha: Float = 0.07f

    /** 丝印网点间距（5pt —— 线宽约网格 12%）。 */
    val FieldHatchSpacing: Dp = 5.dp

    /** 卡纸微渐变示意带高（占位 —— 位图位换真实丝印渐变）。 */
    const val SheenBandHeightRatio: Float = 0.35f

    /** 卡纸微渐变示意带透明度（两条平涂带，非真渐变）。 */
    const val SheenBandAlpha: Float = 0.04f
}

/**
 * 消费位：槽位纹理 Modifier（位图优先，占位兜底）。Composable 工厂
 * （读 [LocalStompboxTextureAssets]，与 stompboxPressIntoShadow 同构）。
 */
@Composable
fun Modifier.stompboxTexture(slot: StompboxTextureSlot): Modifier {
    val assets = LocalStompboxTextureAssets.current
    return drawBehind {
        when (slot) {
            StompboxTextureSlot.CANVAS_PAPER ->
                assets.canvasPaper?.let { drawAssetScaled(it) } ?: drawPaperGrain()
            StompboxTextureSlot.POSTER_FIELD ->
                assets.posterField?.let { drawAssetScaled(it) } ?: drawFieldHatch()
            StompboxTextureSlot.STICKER_STOCK ->
                assets.stickerStock?.let { drawAssetScaled(it) } ?: drawSheenBands()
        }
    }
}

// ── 位图资产绘制（等比铺满槽位，透明度全一）────────────────────────

private fun DrawScope.drawAssetScaled(painter: Painter) {
    val target = size
    // Painter.draw 是 DrawScope 上的扩展成员 —— with(painter) 携带双接收者
    // 后调用（Compose 内部同款模式）。
    with(painter) {
        draw(size = target, alpha = 1f, colorFilter = null)
    }
}

// ── 占位程序纹理（全令牌取值，零魔法数）────────────────────────────

private fun DrawScope.drawPaperGrain() {
    val step = StompboxTextureTokens.PaperGrainSpacing.toPx()
    if (step <= 0f) return
    val ink = StompboxColors.Ink.copy(alpha = StompboxTextureTokens.PaperGrainAlpha)
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = 0f
        var col = 0
        while (x < size.width) {
            // 确定性伪随机（行列哈希）：颗粒错位排布，无真随机闪烁
            val jitter = (abs((row * 31 + col * 17) % 7) - 3) * step * 0.12f
            drawCircle(
                color = ink,
                radius = step * 0.16f,
                center = Offset(x + jitter, y + jitter),
            )
            x += step
            col++
        }
        y += step
        row++
    }
}

private fun DrawScope.drawFieldHatch() {
    val step = StompboxTextureTokens.FieldHatchSpacing.toPx()
    if (step <= 0f) return
    val overlay = StompboxColors.OnCobalt.copy(alpha = StompboxTextureTokens.FieldHatchAlpha)
    // 丝印网点的平面化表达：正交细线网格（非模糊、非渐变）
    var x = 0f
    while (x < size.width) {
        drawLine(
            color = overlay,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = step * 0.12f,
        )
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(
            color = overlay,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = step * 0.12f,
        )
        y += step
    }
}

private fun DrawScope.drawSheenBands() {
    // 「微渐变」的占位示意：两条极低透明度平涂带（位图位换真实丝印渐变）
    val bandH = size.height * StompboxTextureTokens.SheenBandHeightRatio
    val top = StompboxColors.Surface.copy(alpha = StompboxTextureTokens.SheenBandAlpha)
    drawRect(color = top, topLeft = Offset.Zero, size = Size(size.width, bandH * 0.6f))
    drawRect(
        color = top.copy(alpha = StompboxTextureTokens.SheenBandAlpha / 2f),
        topLeft = Offset(0f, bandH * 0.6f),
        size = Size(size.width, bandH * 0.4f),
    )
}
