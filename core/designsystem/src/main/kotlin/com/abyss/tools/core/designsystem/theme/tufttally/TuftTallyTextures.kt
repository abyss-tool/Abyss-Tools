package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-016 §4 补强（v0.12.x 精修批次）· 纹理占位与位图补强接口
 * ═══════════════════════════════════════════════════════════════════
 *
 * 毛线计数档的「织物语汇」当前由 Canvas 逐针绘制承担（swatch / mascot
 * —— 风格卡 §7「Draw fabric with stitches」），但大面积的**画布纸纹**
 * 与**贴纸卡微渐变**在矢量平涂下缺少温度，需要位图补强。本文件把「现在
 * 就能用的占位绘制」与「未来位图资产」收口到同一接口：
 *
 *  - [TuftTallyTextureAssets]：位图资产注入面（三槽 Painter，null 即占位）；
 *  - [LocalTuftTallyTextureAssets]：CompositionLocal 注入通道（宿主装配）；
 *  - [Modifier.tuftTexture]：消费位 Modifier —— 有位图画位图，没位图画
 *    占位程序纹理（同尺寸语义，替换零改码）。
 *
 * 纹理纪律（风格卡 §7 Don't 的边界内）：
 *  - 占位程序纹理 = 低透明度针脚 / 颗粒的平面化表达，零模糊、零大渐变
 *    （贴纸卡「微渐变」位图落地前，用极低透明度垂直纱向微渐变做示意，
 *    透明度上限 [TuftTallyTextureTokens.StickerSheenAlpha] 钉死 ——
 *    位图到位后即被 Painter 替换）；
 *  - 占位 / 位图共用 [TuftTallyTextureTokens]（透明度与针距从令牌层取值，
 *    位图按同参数出图才能视觉无缝）。
 *
 * 使用位次：`.background(填充).tuftTexture(槽位)` —— 纹理画在填充之上、
 * 内容之下（drawBehind 链序：先到先画）。
 */

/** 纹理槽位（与 [TuftTallyTextureAssets] 的三槽一一对应）。 */
enum class TuftTallyTextureSlot {
    /** 奶油画布的暖纸颗粒（整屏底）。 */
    CANVAS_PAPER,

    /** 贴纸卡面微渐变（卡 / 药丸 / 圆钮的纸感高光）。 */
    STICKER_SHEEN,

    /** 织片织物纹理（大面积卡面的针织底纹，逐针绘制的低保真替代）。 */
    KNIT_FABRIC,
}

/** 位图资产注入面：三槽 Painter，null = 该槽仍用占位程序纹理。 */
class TuftTallyTextureAssets(
    val canvasPaper: Painter? = null,
    val stickerSheen: Painter? = null,
    val knitFabric: Painter? = null,
)

/** 宿主装配点：位图到位时 provide 本 Local，业务面零改动换图。 */
val LocalTuftTallyTextureAssets = compositionLocalOf { TuftTallyTextureAssets() }

/** 纹理令牌：占位与位图共用（出图参数的单一事实源）。 */
object TuftTallyTextureTokens {
    /** 暖纸颗粒透明度（可感不可读 —— 「warm paper」的平面化保底）。 */
    const val PaperGrainAlpha: Float = 0.05f

    /** 暖纸颗粒点距（7pt —— 比 stompbox 略疏，纸感更松）。 */
    val PaperGrainSpacing: Dp = 7.dp

    /** 贴纸微渐变透明度上限（占位微渐变从 Surface 到透明，上缘仅此一次）。 */
    const val StickerSheenAlpha: Float = 0.10f

    /** 贴纸微渐变带高（卡面上缘 30%）。 */
    const val StickerSheenHeightRatio: Float = 0.30f

    /** 针织底纹透明度（大面积卡面 —— 织物是「底」，不是主角）。 */
    const val KnitAlpha: Float = 0.06f

    /** 针织底纹针距（8pt —— V 形人字针的横向步进）。 */
    val KnitStitchSpacing: Dp = 8.dp
}

/**
 * 消费位：槽位纹理 Modifier（位图优先，占位兜底）。Composable 工厂
 * （读 [LocalTuftTallyTextureAssets]，与 tuftPressIntoEdge 同构）。
 */
@Composable
fun Modifier.tuftTexture(slot: TuftTallyTextureSlot): Modifier {
    val assets = LocalTuftTallyTextureAssets.current
    return drawBehind {
        when (slot) {
            TuftTallyTextureSlot.CANVAS_PAPER ->
                assets.canvasPaper?.let { drawAssetScaled(it) } ?: drawPaperGrain()
            TuftTallyTextureSlot.STICKER_SHEEN ->
                assets.stickerSheen?.let { drawAssetScaled(it) } ?: drawStickerSheen()
            TuftTallyTextureSlot.KNIT_FABRIC ->
                assets.knitFabric?.let { drawAssetScaled(it) } ?: drawKnitFabric()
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
    val step = TuftTallyTextureTokens.PaperGrainSpacing.toPx()
    if (step <= 0f) return
    val ink = TuftTallyColors.Ink.copy(alpha = TuftTallyTextureTokens.PaperGrainAlpha)
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = 0f
        var col = 0
        while (x < size.width) {
            // 确定性伪随机（行列哈希）：颗粒错位排布，无真随机闪烁
            val jitter = (abs((row * 29 + col * 13) % 7) - 3) * step * 0.14f
            drawCircle(
                color = ink,
                radius = step * 0.15f,
                center = Offset(x + jitter, y + jitter),
            )
            x += step
            col++
        }
        y += step
        row++
    }
}

private fun DrawScope.drawStickerSheen() {
    // 「贴纸卡微渐变」的占位示意：Surface → 透明的极低透明度纱向渐变
    // （透明度上限由令牌钉死 —— 位图位换真实微渐变纸面）
    val bandH = size.height * TuftTallyTextureTokens.StickerSheenHeightRatio
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                TuftTallyColors.Surface.copy(alpha = TuftTallyTextureTokens.StickerSheenAlpha),
                Color.Transparent,
            ),
            startY = 0f,
            endY = bandH,
        ),
        topLeft = Offset.Zero,
        size = Size(size.width, bandH),
    )
}

private fun DrawScope.drawKnitFabric() {
    // 织物底纹：低透明度 V 形人字针网格（swatch 逐针绘制的「底纹版」）
    val step = TuftTallyTextureTokens.KnitStitchSpacing.toPx()
    if (step <= 0f) return
    val ink = TuftTallyColors.Ink.copy(alpha = TuftTallyTextureTokens.KnitAlpha)
    val stitchH = step * 0.9f
    var rowY = 0f
    var row = 0
    while (rowY < size.height) {
        var x = -step
        while (x < size.width) {
            val yTop = if (row % 2 == 0) rowY else rowY + stitchH * 0.5f
            // 一针 = 两条短斜线（V 形）
            drawLine(
                color = ink,
                start = Offset(x, yTop),
                end = Offset(x + step * 0.5f, yTop + stitchH * 0.8f),
                strokeWidth = step * 0.14f,
            )
            drawLine(
                color = ink,
                start = Offset(x + step * 0.5f, yTop + stitchH * 0.8f),
                end = Offset(x + step, yTop),
                strokeWidth = step * 0.14f,
            )
            x += step
        }
        rowY += stitchH
        row++
    }
}
