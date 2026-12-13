package com.abyss.tools.core.designsystem.theme.tufttally

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ARC-016 §4.1 · 贴纸投影边（Solid Drop Edge）—— 风格卡签名语汇。
 *
 * 「投影不是投影，是卡片的实心牛血红副本向正下方推 3~5pt」：同一
 * shape 的实心副本仅向下平移绘制（水平 0~1pt，风格卡 §1「offset
 * 3–5pt downward」），零模糊、零透明度衰减、零 elevation（与硬投影
 * 模糊语汇的本质差异 —— 本风格连模糊投影都禁，风格卡 §7）。绘制顺序
 * 在 background 之前 —— 副本与本体重叠区被本体覆盖，仅下缘偏移条外露。
 *
 * 深色档投影边翻奶白（[TuftTallyNightColors.Edge]）—— 浅色剪影在
 * 深酒红画布上保持可见（风格卡 dark 块的 ink 翻转语义）。
 */
fun Modifier.tuftDropEdge(
    shape: androidx.compose.ui.graphics.Shape,
    offset: Dp = TuftTallyDimens.DropEdge,
    color: Color = TuftTallyColors.Ink,
): Modifier = drawBehind {
    val outline: Outline = shape.createOutline(size, layoutDirection, this)
    val d = offset.toPx()
    translate(left = 0f, top = d) {
        drawOutline(outline, color)
    }
}

/**
 * ARC-016 §4.6 · 按压态 = 表面下沉 4dp「压进自己的投影边」。
 *
 * 风格卡 §6：「Pressed: the surface moves down by its edge height and
 * the edge disappears.」—— 直切位移（无动效 spec、无透明度变化、无
 * 涟漪），与 [com.abyss.tools.core.designsystem.component.pressScale]
 * 的果冻缩放互为档位变体（本档用位移语义替代缩放语义，与 stompbox
 * 位移按压同构 —— 投影边被本体覆盖即在视觉上「消失」）。
 */
@Composable
fun Modifier.tuftPressIntoEdge(
    interactionSource: MutableInteractionSource,
    offset: Dp = TuftTallyDimens.DropEdge,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val shift = if (pressed) offset else 0.dp
    return this.offset(x = 0.dp, y = shift)
}

/**
 * 波浪底缘曲线（左低右高的懒 S，风格卡 §4：单条不对称 S 曲线、深约
 * 34pt、左端更低）。返回**未闭合**的曲线 Path —— 填充面与针迹虚线
 * 共用同一条曲线（保证描线永远贴着波浪边缘）。
 */
private fun tuftWaveCurve(width: Float, height: Float, depthPx: Float): Path = Path().apply {
    moveTo(0f, height - depthPx * 0.35f)
    cubicTo(
        width * 0.18f, height - depthPx * 0.05f,
        width * 0.32f, height,
        width * 0.5f, height,
    )
    cubicTo(
        width * 0.68f, height,
        width * 0.82f, height - depthPx * 0.75f,
        width, height - depthPx * 0.9f,
    )
}

/**
 * ARC-016 §4.2 · 玫瑰粉波浪头 —— 每个分页屏的固定开场语汇。
 *
 * Wave 平涂自状态栏下沿倾泻而下，底缘一条懒 S 曲线收尾（左低右高，
 * 深约 [TuftTallyDimens.WaveDepth]）；曲线上方平行走一条奶白**虚线
 * 针迹线**（6dp 针距 / 4dp 针隙 —— 「drawn stitch by stitch」的
 * 平面化表达，风格卡 §1）。零模糊 / 零渐变（§7 Don't）。
 *
 * [content] 直接落在波浪上（标题块起点 = 安全区下 10pt，风格卡 §5）。
 */
@Composable
fun TuftWaveHeader(
    modifier: Modifier = Modifier,
    height: Dp = TuftTallyDimens.WaveHeight,
    waveColor: Color = TuftTallyColors.Wave,
    stitchColor: Color = TuftTallyColors.Canvas,
    showStitchLine: Boolean = true,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .drawBehind {
                val depth = TuftTallyDimens.WaveDepth.toPx()
                val curve = tuftWaveCurve(size.width, size.height, depth)
                val fill = Path().apply {
                    addPath(curve)
                    lineTo(size.width, 0f)
                    lineTo(0f, 0f)
                    close()
                }
                drawPath(fill, waveColor)
                if (showStitchLine) {
                    translate(top = -depth * 0.45f) {
                        drawPath(
                            path = curve,
                            color = stitchColor,
                            style = Stroke(
                                width = TuftTallyDimens.StitchLine.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(
                                        TuftTallyDimens.StitchDash.toPx(),
                                        TuftTallyDimens.StitchGap.toPx(),
                                    ),
                                ),
                            ),
                        )
                    }
                }
            },
    ) {
        content()
    }
}

/**
 * ARC-016 §4.7 · 胶囊标签（24pt 高、1.2pt 描边）。
 *
 * 未选中 = Surface 底 + Ink 描边 + Ink 字；选中 = 整胶囊反转为 Ink
 * 填充 + 白字（风格卡 §4「selected filter inverts to Ink fill with
 * white label」）。纯展示件 —— 可交互筛选位由业务页套 clickable。
 */
@Composable
fun TuftTag(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    fill: Color = TuftTallyColors.Surface,
) {
    Box(
        modifier = modifier
            .height(TuftTallyDimens.TagHeight)
            .clip(CircleShape)
            .background(if (selected) TuftTallyColors.Ink else fill)
            .border(TuftTallyDimens.TagBorder, TuftTallyColors.Ink, CircleShape)
            .padding(horizontal = TuftTallyDimens.TagHPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) TuftTallyColors.OnFlame else TuftTallyColors.Ink,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** 织片样本的针法族（风格卡 §4「swatch drawn stitch by stitch」）。 */
enum class TuftSwatchKind { CHEVRON, STRIPES, GRANNY }

/**
 * ARC-016 §4.8 · 织片样本块（Canvas 逐针绘制，永不用照片）。
 *
 * 64dp 方块 / 16dp 圆角 / 1.5pt Ink 描边；织纹按「约 5 针横贯块宽」
 * 缩放（风格卡 §4 Swatch tile）。三针法：
 *  - [TuftSwatchKind.CHEVRON]：人字针（V 形连续 —— 参考图主项目样本）；
 *  - [TuftSwatchKind.STRIPES]：条纹针（横条交替）；
 *  - [TuftSwatchKind.GRANNY]：祖母方格针（网格圆点）。
 */
@Composable
fun TuftSwatchTile(
    modifier: Modifier = Modifier,
    kind: TuftSwatchKind = TuftSwatchKind.CHEVRON,
    base: Color = TuftTallyColors.Butter,
    stitch: Color = TuftTallyColors.Brick,
) {
    val shape = RoundedCornerShape(TuftTallyDimens.SwatchRadius)
    Box(
        modifier = modifier
            .size(TuftTallyDimens.SwatchSize)
            .clip(shape)
            .background(base)
            .border(TuftTallyDimens.Outline, TuftTallyColors.Ink, shape),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val stitches = 5f
            val cell = w / stitches
            when (kind) {
                TuftSwatchKind.CHEVRON -> {
                    val rows = 5
                    val rowH = h / rows
                    for (row in 0..rows) {
                        val y = row * rowH
                        var x = -cell * 0.5f
                        while (x < w) {
                            drawLine(
                                color = stitch,
                                start = Offset(x, y),
                                end = Offset(x + cell * 0.5f, y + rowH * 0.9f),
                                strokeWidth = cell * 0.14f,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = stitch,
                                start = Offset(x + cell * 0.5f, y + rowH * 0.9f),
                                end = Offset(x + cell, y),
                                strokeWidth = cell * 0.14f,
                                cap = StrokeCap.Round,
                            )
                            x += cell
                        }
                    }
                }
                TuftSwatchKind.STRIPES -> {
                    val stripes = 5
                    val stripeH = h / stripes
                    repeat(stripes) { i ->
                        if (i % 2 == 0) {
                            drawRect(
                                color = stitch,
                                topLeft = Offset(0f, i * stripeH),
                                size = Size(w, stripeH * 0.55f),
                            )
                        }
                    }
                }
                TuftSwatchKind.GRANNY -> {
                    val grid = 5
                    val cellSize = w / grid
                    for (i in 0 until grid) {
                        for (j in 0 until grid) {
                            drawCircle(
                                color = stitch,
                                radius = cellSize * 0.16f,
                                center = Offset(
                                    cellSize * (i + 0.5f),
                                    cellSize * (j + 0.5f),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * ARC-016 §4.9 · 线轴吉祥物（Thread Spool Mascot）。
 *
 * 黄油色上下法兰 + 砖红绕线筒身 + 腮红脸片 + 点眼笑弧 + 两条小短腿 +
 * 一根拖尾线（风格卡 §4 Mascot：「butter flanges, brick thread,
 * blush face patch, two short legs and a trailing thread」）。全 Canvas
 * 平涂 + Ink 描边（贴纸语汇）；每屏至多出现一次（风格卡纪律）。
 */
@Composable
fun TuftSpoolMascot(
    modifier: Modifier = Modifier,
    size: Dp = TuftTallyDimens.MascotSize,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val ink = TuftTallyColors.Ink
        val stroke = s * 0.045f

        // 拖尾线（先画 —— 压在腿后一层）
        drawLine(
            color = TuftTallyColors.Brick,
            start = Offset(s * 0.86f, s * 0.78f),
            end = Offset(s * 1.0f, s * 0.95f),
            strokeWidth = s * 0.035f,
            cap = StrokeCap.Round,
        )

        // 两条小短腿
        drawLine(
            color = ink,
            start = Offset(s * 0.38f, s * 0.80f),
            end = Offset(s * 0.38f, s * 0.95f),
            strokeWidth = s * 0.07f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = ink,
            start = Offset(s * 0.62f, s * 0.80f),
            end = Offset(s * 0.62f, s * 0.95f),
            strokeWidth = s * 0.07f,
            cap = StrokeCap.Round,
        )

        // 上法兰（黄油）
        val flange = Size(s * 0.92f, s * 0.15f)
        drawRoundRect(
            color = TuftTallyColors.Butter,
            topLeft = Offset(s * 0.04f, s * 0.03f),
            size = flange,
            cornerRadius = CornerRadius(s * 0.05f),
        )
        drawRoundRect(
            color = ink,
            topLeft = Offset(s * 0.04f, s * 0.03f),
            size = flange,
            cornerRadius = CornerRadius(s * 0.05f),
            style = Stroke(stroke),
        )

        // 绕线筒身（砖红）
        val body = Size(s * 0.68f, s * 0.55f)
        drawRoundRect(
            color = TuftTallyColors.Brick,
            topLeft = Offset(s * 0.16f, s * 0.16f),
            size = body,
            cornerRadius = CornerRadius(s * 0.04f),
        )
        drawRoundRect(
            color = ink,
            topLeft = Offset(s * 0.16f, s * 0.16f),
            size = body,
            cornerRadius = CornerRadius(s * 0.04f),
            style = Stroke(stroke),
        )

        // 下法兰（黄油，压住筒身下缘 —— 线轴构造）
        drawRoundRect(
            color = TuftTallyColors.Butter,
            topLeft = Offset(s * 0.04f, s * 0.62f),
            size = Size(s * 0.92f, s * 0.15f),
            cornerRadius = CornerRadius(s * 0.05f),
        )
        drawRoundRect(
            color = ink,
            topLeft = Offset(s * 0.04f, s * 0.62f),
            size = Size(s * 0.92f, s * 0.15f),
            cornerRadius = CornerRadius(s * 0.05f),
            style = Stroke(stroke),
        )

        // 腮红脸片
        drawRoundRect(
            color = TuftTallyColors.Blush,
            topLeft = Offset(s * 0.26f, s * 0.30f),
            size = Size(s * 0.48f, s * 0.26f),
            cornerRadius = CornerRadius(s * 0.08f),
        )

        // 点眼 + 笑弧
        drawCircle(color = ink, radius = s * 0.028f, center = Offset(s * 0.40f, s * 0.40f))
        drawCircle(color = ink, radius = s * 0.028f, center = Offset(s * 0.60f, s * 0.40f))
        drawArc(
            color = ink,
            startAngle = 25f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = Offset(s * 0.43f, s * 0.42f),
            size = Size(s * 0.14f, s * 0.12f),
            style = Stroke(s * 0.028f, cap = StrokeCap.Round),
        )
    }
}

/**
 * ARC-016 §4.5 · 毛线计数标本（设置页主题卡内嵌样式标本，也可单独预览）。
 *
 * 语汇齐备的最小屏：玫瑰粉波浪头（虚线针迹）+ 牛血红粗黑标题 + 贴纸
 * 计数卡（Blush 减号圆钮 / 大数字 / Flame 加号圆钮 / 进度条 / 反转
 * 选中标签）+ 线轴吉祥物。直接消费 [TuftTallyColors] /
 * [TuftTallyDimens] 字面令牌（调色板层合法持有，不随宿主主题漂移
 * —— 预览即所得）。
 */
@Composable
fun TuftTallyHeroPreview(modifier: Modifier = Modifier) {
    val cardShape = RoundedCornerShape(TuftTallyDimens.CardRadius)
    Box(modifier = modifier.fillMaxWidth()) {
        // 波浪头 + 标题块（眉标 + 粗黑标题，全大写语汇）
        TuftWaveHeader(
            height = TuftTallyPreviewDimens.WaveHeight,
            showStitchLine = true,
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = TuftTallyDimens.Margin,
                        top = TuftTallyPreviewDimens.TitleTop,
                        end = TuftTallyDimens.Margin,
                    ),
            ) {
                Text(
                    text = "ROW COUNTER · 每行有数",
                    style = MaterialTheme.typography.labelSmall,
                    color = TuftTallyColors.Ink,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "毛线计数",
                    style = TextStyle(
                        fontFamily = TuftTallyDisplayFont,
                        fontWeight = FontWeight.Black,
                        fontSize = TuftTallyPreviewDimens.TitleSize,
                        lineHeight = TuftTallyPreviewDimens.TitleLineHeight,
                    ),
                    color = TuftTallyColors.Ink,
                )
            }
            // 吉祥物：波浪右上角，每屏仅此一只
            TuftSpoolMascot(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = TuftTallyPreviewDimens.MascotTop, end = TuftTallyDimens.Margin),
                size = TuftTallyPreviewDimens.MascotSize,
            )
        }
        // 贴纸计数卡：上缘压住波浪下缘（风格卡 §5「first card overlaps
        // the wave's lower edge」—— 奶油与粉底同屏可见）
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = TuftTallyPreviewDimens.CardOverlap)
                .fillMaxWidth()
                .padding(horizontal = TuftTallyDimens.Margin)
                .tuftDropEdge(
                    shape = cardShape,
                    offset = TuftTallyDimens.DropEdge,
                    color = TuftTallyColors.Ink,
                )
                .clip(cardShape)
                .background(TuftTallyColors.Surface)
                // 精修批次：贴纸卡微渐变占位（位图补强接口 ——
                // TuftTallyTextureSlot.STICKER_SHEEN，出图参数见素材
                // 切图需求清单）
                .tuftTexture(TuftTallyTextureSlot.STICKER_SHEEN)
                .border(TuftTallyDimens.Outline, TuftTallyColors.Ink, cardShape)
                .padding(TuftTallyDimens.CardPadding),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(TuftTallyPreviewDimens.RowGap),
            ) {
                // 计数行：Blush 减号 / 大数字 / Flame 加号（唯一主操作）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val roundShape = RoundedCornerShape(TuftTallyDimens.RoundButton)
                    Box(
                        modifier = Modifier
                            .size(TuftTallyDimens.RoundButton)
                            .tuftDropEdge(
                                shape = CircleShape,
                                offset = TuftTallyDimens.RowDropEdge,
                                color = TuftTallyColors.Ink,
                            )
                            .clip(CircleShape)
                            .background(TuftTallyColors.Blush)
                            .border(TuftTallyDimens.Outline, TuftTallyColors.Ink, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "−",
                            style = MaterialTheme.typography.titleLarge,
                            color = TuftTallyColors.Ink,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "86",
                            style = TextStyle(
                                fontFamily = TuftTallyDisplayFont,
                                fontWeight = FontWeight.Black,
                                fontSize = TuftTallyPreviewDimens.CounterSize,
                                lineHeight = TuftTallyPreviewDimens.CounterLineHeight,
                                letterSpacing = TuftTallyPreviewDimens.CounterTracking,
                                fontFeatureSettings = "tnum",
                            ),
                            color = TuftTallyColors.Ink,
                        )
                        Text(
                            text = "of 214 rows · 40%",
                            style = MaterialTheme.typography.bodySmall,
                            color = TuftTallyColors.Secondary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(TuftTallyDimens.RoundButton)
                            .tuftDropEdge(
                                shape = roundShape,
                                offset = TuftTallyDimens.RowDropEdge,
                                color = TuftTallyColors.Ink,
                            )
                            .clip(roundShape)
                            .background(TuftTallyColors.Flame)
                            .border(TuftTallyDimens.Outline, TuftTallyColors.Ink, roundShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+",
                            style = MaterialTheme.typography.titleLarge,
                            color = TuftTallyColors.OnFlame,
                        )
                    }
                }
                // 进度条：Blush 轨道 + Flame 填充 + Ink 细描边
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TuftTallyDimens.ProgressHeight)
                        .clip(CircleShape)
                        .background(TuftTallyColors.Blush)
                        .border(TuftTallyDimens.TagBorder, TuftTallyColors.Ink, CircleShape),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .fillMaxSize()
                            .background(TuftTallyColors.Flame),
                    )
                }
                // 标签行：选中反转 Ink + 未选中白底
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TuftTallyPreviewDimens.TagGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TuftTag(text = "All 4", selected = true)
                    TuftTag(text = "Knit 3")
                    TuftTag(text = "Crochet 1")
                    Spacer(Modifier.width(TuftTallyPreviewDimens.TagSpacer))
                    TuftSwatchTile(
                        kind = TuftSwatchKind.CHEVRON,
                        base = TuftTallyColors.Butter,
                        stitch = TuftTallyColors.Brick,
                        modifier = Modifier.size(TuftTallyPreviewDimens.SwatchSize),
                    )
                }
            }
        }
    }
}
