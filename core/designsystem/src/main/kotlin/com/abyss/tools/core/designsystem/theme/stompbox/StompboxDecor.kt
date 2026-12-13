package com.abyss.tools.core.designsystem.theme.stompbox

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * ARC-015 §4.1 · 硬投影（Hard Offset Shadow）—— 风格卡签名语汇。
 *
 * 「投影不是投影，是形状的实心黑色副本向右下推 5pt」：同一 shape 的
 * 实心副本平移绘制，零模糊、零透明度衰减、零 elevation（与液态玻璃
 * / M3 soft shadow 的本质差异）。绘制顺序在 background 之前 —— 副本
 * 与本体重叠区被本体覆盖，仅右下偏移条外露（贴边可见的墨色条带）。
 *
 * 深色档投影色翻奶油（[StompboxNightColors.HardShadow]）—— 剪影在
 * 墨墙上保持可见（§2 Android 化调整）。
 */
fun Modifier.stompboxHardShadow(
    shape: androidx.compose.ui.graphics.Shape,
    offset: Dp = StompboxDimens.ShadowOffset,
    color: Color = StompboxColors.Ink,
): Modifier = drawBehind {
    val outline: Outline = shape.createOutline(size, layoutDirection, this)
    val d = offset.toPx()
    translate(left = d, top = d) {
        drawOutline(outline, color)
    }
}

/**
 * ARC-015 §4.6 · 按压态 = 元素位移 5dp「压进自己的硬投影」。
 *
 * 风格卡 §6：「Pressed: the element moves 5pt into its shadow. No
 * opacity changes.」—— 直切位移（无动效 spec、无透明度变化），与
 * [com.abyss.tools.core.designsystem.component.pressScale] 的果冻缩放
 * 互为档位变体：海报档用位移语义替代缩放语义。
 */
@Composable
fun Modifier.stompboxPressIntoShadow(
    interactionSource: MutableInteractionSource,
    offset: Dp = StompboxDimens.ShadowOffset,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val shift = if (pressed) offset else 0.dp
    return this.offset(x = shift, y = shift)
}

/**
 * ARC-015 §4.2 · 斜贴贴纸（Tilted Sticker）—— 第二签名件。
 *
 * 平涂色块 + 2.5pt 墨描边 + 4pt 硬投影 + 手贴旋转（−6°~+7°，风格卡
 * §1「never level」）。只用于主张与徽章，不用于导航（风格卡 §4）。
 */
@Composable
fun StompboxSticker(
    text: String,
    modifier: Modifier = Modifier,
    fill: Color = StompboxColors.Green,
    rotation: Float = -6f,
) {
    val shape = RoundedCornerShape(StompboxDimens.BoxRadius)
    Box(
        modifier = modifier
            .graphicsLayer { rotationZ = rotation }
            .stompboxHardShadow(
                shape = shape,
                offset = StompboxDimens.StickerShadowOffset,
                color = StompboxColors.Ink,
            )
            .clip(shape)
            .background(fill)
            .border(StompboxDimens.StickerBorder, StompboxColors.Ink, shape)
            .padding(
                horizontal = StompboxDimens.StickerPaddingH,
                vertical = StompboxDimens.StickerPaddingV,
            ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = StompboxColors.Ink,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Black,
        )
    }
}

/**
 * ARC-015 §4.4 · 旋钮排（踏板卡顶排三只黑旋钮）。
 *
 * 黑色实心圆 + 2.5pt 白指针（角度以 −135°~+135° 摆幅内取值，风格卡
 * §6「Knobs as meters」的静态展示形态）。设置页预览与海报预览共用。
 */
@Composable
fun StompboxKnobRow(
    modifier: Modifier = Modifier,
    pointerAngles: List<Float> = listOf(-90f, -20f, 65f),
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(StompboxDimens.PedalGap.div(2f)),
    ) {
        pointerAngles.forEach { angle ->
            Canvas(modifier = Modifier.size(StompboxDimens.KnobSize)) {
                val radius = size.minDimension / 2f
                drawCircle(color = StompboxColors.Ink, radius = radius)
                val radians = angle * kotlin.math.PI.toFloat() / 180f
                val pointerLength = radius * 0.78f
                drawLine(
                    // 白指针 = OnCobalt 语义位（风格卡 §6「2.5pt white
                    // pointer」—— 精修批次起角色化，不再裸写 Color.White）
                    color = StompboxColors.OnCobalt,
                    start = center,
                    end = Offset(
                        x = center.x + pointerLength * cos(radians),
                        y = center.y + pointerLength * sin(radians),
                    ),
                    strokeWidth = StompboxDimens.KnobPointer.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * ARC-015 §4.5 · 海报预览（设置页主题卡内嵌样式标本，也可单独预览）。
 *
 * 语汇齐备的最小海报：钴蓝场 + 3pt 墨描边 + 6pt 硬投影 + 等宽眉标 +
 * 双行堆叠大字（末行换荧光黄）+ 三旋钮排 + 左下斜贴纸 + 右下出血
 * 同心圆（被父容器 clip 裁切 —— 风格卡 §4「bleeding off the corner」）。
 * 直接消费 [StompboxColors]/[StompboxDimens] 字面令牌（调色板层合法持有，
 * 不随宿主主题漂移 —— 预览即所得）。
 */
@Composable
fun StompboxPosterPreview(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(StompboxDimens.BoxRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(StompboxPreviewDimens.PosterHeight)
            .stompboxHardShadow(
                shape = shape,
                offset = StompboxDimens.PosterShadowOffset,
                color = StompboxColors.Ink,
            )
            .clip(shape)
            .background(StompboxColors.Cobalt)
            // 精修批次：海报场丝印质感占位（位图补强接口 —— Stompbox
            // TextureSlot.POSTER_FIELD，出图参数见素材切图需求清单）
            .stompboxTexture(StompboxTextureSlot.POSTER_FIELD)
            .border(StompboxDimens.Border, StompboxColors.Ink, shape)
            .padding(StompboxDimens.PosterPadding),
    ) {
        Column {
            // 眉标：等宽 caps + 中点分隔（票根语汇）
            Text(
                text = "ONE NIGHT ONLY · ABYSS TOOLS",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = StompboxColors.Yellow,
            )
            Spacer(modifier = Modifier.size(StompboxPreviewDimens.EyebrowGap))
            // 堆叠主标：白行 + 荧光黄末行（风格卡 §3 末行换色纪律）
            Text(
                text = "TONIGHT",
                style = TextStyle(
                    fontFamily = StompboxDisplayFont,
                    fontWeight = FontWeight.Black,
                    fontSize = StompboxPreviewDimens.TitleSize,
                    lineHeight = StompboxPreviewDimens.TitleLineHeight,
                ),
                color = StompboxColors.OnCobalt,
            )
            Text(
                text = "深渊工具",
                style = TextStyle(
                    fontFamily = StompboxDisplayFont,
                    fontWeight = FontWeight.Black,
                    fontSize = StompboxPreviewDimens.TitleSize,
                    lineHeight = StompboxPreviewDimens.TitleLineHeight,
                ),
                color = StompboxColors.Yellow,
            )
            Spacer(modifier = Modifier.size(StompboxPreviewDimens.KnobTopGap))
            StompboxKnobRow()
        }
        // 同心圆出血：父容器 clip 兜住出血量（风格卡 §4 构图）
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(StompboxPreviewDimens.BleedSize)
                .graphicsLayer {
                    translationX = StompboxPreviewDimens.BleedOffsetX.toPx()
                },
        ) {
            drawCircle(
                color = StompboxColors.Tomato,
                radius = StompboxPreviewDimens.BleedOuterRadius.toPx(),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = StompboxDimens.Border.toPx()),
            )
            drawCircle(
                color = StompboxColors.Yellow,
                radius = StompboxPreviewDimens.BleedInnerRadius.toPx(),
            )
            drawCircle(
                color = StompboxColors.Ink,
                radius = StompboxPreviewDimens.BleedDotRadius.toPx(),
            )
        }
        StompboxSticker(
            text = "LIVE FEEDBACK",
            modifier = Modifier.align(Alignment.BottomStart),
            fill = StompboxColors.Green,
            rotation = StompboxDimens.StickerRotationMin,
        )
    }
}
