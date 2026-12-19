package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-021 §4（续）· Candy Wheel 交互件
 * ═══════════════════════════════════════════════════════════════════
 *
 * 窗读出件族（风格卡 §4 Readout）：眉题 → 像素 hero 词 → 副题 →
 * 分段表（8 格 8×5pt）→ 发丝线 → 计时数字 + 右对齐 off at → 进度条。
 * 硬件件族：状态芯片（6pt 黄点 + 全大写计数）、胶囊开关（52×26pt
 * 井 + 环色旋钮三握脊）、石墨保存条、窗内行（27pt 等宽索引行）。
 *
 * 视觉 / 交互双件纪律（R1 死点击红线，与前档同构）：不可交互的
 * 展示位禁止挂 clickable 空体 —— 预览 / 标本消费 Visual 件，业务位
 * 消费交互件。
 */

/**
 * ARC-021 §4.5 · 状态芯片（视觉件）—— 右上全大写计数。
 *
 * 6pt 黄点 #F5D442 + 10/600/+0.8 计数字（风格卡 §1「Status chip
 * top-right: 6pt yellow dot + caps counter」；黄点为黄唯二用途之一）。
 * 字色随画布：机身上用 on-body。
 */
@Composable
fun CandyWheelStatusChipVisual(
    counter: String,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(CandyWheelDimens.StatusDot)
                .clip(CircleShape)
                .background(CandyWheelColors.Accent),
        )
        Spacer(Modifier.width(CandyWheelDimens.StatusGap))
        Text(
            text = counter,
            style = MaterialTheme.typography.labelMedium,
            color = body.onBody,
        )
    }
}

/**
 * ARC-021 §4.6 · 分段表（视觉件）—— 窗内 8 格读出表。
 *
 * 风格卡 §4「Segment meter: 8 cells 8×5pt, 2pt gap; filled ring
 * tint, empty #2E2E34」—— 填充格 = 环色（窗 accent 唯一来源，§2），
 * 空格 = 发丝线色；格距 2pt；r1 方角（信息密集件刻意方角）。
 */
@Composable
fun CandyWheelMeterVisual(
    filled: Int,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
) {
    Canvas(modifier = modifier) {
        val cellW = CandyWheelDimens.MeterCellWidth.toPx()
        val cellH = CandyWheelDimens.MeterCellHeight.toPx()
        val gap = CandyWheelDimens.MeterGap.toPx()
        val corner = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        val cells = CandyWheelDimens.MeterCells
        for (i in 0 until cells) {
            drawRoundRect(
                color = if (i < filled.coerceIn(0, cells)) body.tint else CandyWheelColors.WindowHairline,
                topLeft = Offset(i * (cellW + gap), 0f),
                size = Size(cellW, cellH),
                cornerRadius = corner,
            )
        }
    }
}

/**
 * ARC-021 §4.7 · 胶囊开关（视觉件）—— 边缘硬件开关语汇。
 *
 * 风格卡 §4「Capsule toggle: 52×26pt well (body −35%), knob in
 * ring tint with three grip ridges, white rim」+ 全大写标签与 ON
 * 微字（14pt 间距）。井位 = 机身 −35%；旋钮 = 环色 + 三条握脊 +
 * 白描边。禁用态 40% 同色（§6）。
 */
@Composable
fun CandyWheelToggleVisual(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else CandyWheelColors.DisabledOpacity
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = CandyWheelDimens.ToggleWidth, height = CandyWheelDimens.ToggleHeight)
                .clip(CandyWheelPillShape)
                .background(body.well.copy(alpha = alpha))
                .border(CandyWheelDimens.BevelWidth, CandyWheelColors.OnBody.copy(alpha = alpha), CandyWheelPillShape),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            // 旋钮：环色圆片（高度 26−4，留 2dp 边距）+ 三条握脊
            val knob = CandyWheelDimens.ToggleHeight - 4.dp
            Box(
                modifier = Modifier
                    .padding(2.dp)
                    .size(knob)
                    .clip(CircleShape)
                    .background(body.tint.copy(alpha = alpha))
                    .border(CandyWheelDimens.BevelWidth, CandyWheelColors.OnBody.copy(alpha = alpha), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(knob / 2f)) {
                    val ridge = body.onTint
                    val stroke = 1.dp.toPx()
                    val w = size.width
                    for (i in 0 until CandyWheelDimens.ToggleRidges) {
                        val x = w * (i + 1) / (CandyWheelDimens.ToggleRidges + 1)
                        drawLine(
                            color = ridge,
                            start = Offset(x, size.height * 0.25f),
                            end = Offset(x, size.height * 0.75f),
                            strokeWidth = stroke,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(CandyWheelDimens.ToggleLabelGap))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = body.onBody.copy(alpha = alpha),
        )
        Spacer(Modifier.width(CandyWheelDimens.StatusGap))
        // ON / OFF 微字（风格卡 §3 micro 7/600/+1.2 —— labelSmall 的
        // 缩位变体，令牌层 labelSmall 基准 + 消费点微缩）
        Text(
            text = if (checked) "ON" else "OFF",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp),
            color = CandyWheelColors.OnBody.copy(alpha = alpha * 0.5f),
        )
    }
}

/**
 * ARC-021 §4.7 · 胶囊开关（交互件）—— 业务位消费。
 */
@Composable
fun CandyWheelToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .candyWheelPressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onClickLabel = label,
            ) { onCheckedChange(!checked) },
    ) {
        CandyWheelToggleVisual(label = label, checked = checked, body = body, enabled = enabled)
    }
}

/**
 * ARC-021 §4.8 · 石墨保存条（视觉件）—— 保存操作唯一正位。
 *
 * 风格卡 §2「save is a graphite bar #3A3A3A with white label」——
 * 石墨条 + 白字（保存不用黄、不用珊瑚 —— 黄仅状态点 / 电池格）。
 * 窗圆角 14；零投影（唯一投影在转盘）。禁用态 40% 同色。
 */
@Composable
fun CandyWheelSaveBarVisual(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(CandyWheelDimens.SaveBarHeight)
            .clip(RoundedCornerShape(CandyWheelDimens.WindowRadius))
            .background(
                if (enabled) CandyWheelColors.SaveBar else CandyWheelColors.SaveBar.copy(alpha = CandyWheelColors.DisabledOpacity),
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = CandyWheelColors.OnBody,
        )
    }
}

/**
 * ARC-021 §4.8 · 石墨保存条（交互件）—— 业务位消费（按压 0.97）。
 */
@Composable
fun CandyWheelSaveBar(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClickLabel: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .candyWheelPressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            ),
    ) {
        CandyWheelSaveBarVisual(label = label, enabled = enabled)
    }
}

/**
 * ARC-021 §4.9 · 窗内行（视觉件）—— 窗读出的列表语汇单元。
 *
 * 风格卡 §4「List: 27pt rows: mono index, title, duration right.
 * Playing row in ring tint + ▶. Selected row inverted #F4F4F4/
 * #1F2224, 44pt, 11pt detail line」—— 等宽索引（窗上次字）+ 行标题
 *（窗字）+ 右对齐时长；选中态整行反转（白底墨字、44pt、11pt 细节
 * 行）；播放态环色 + ▶。零投影，窗内发丝线分层。
 */
@Composable
fun CandyWheelRowVisual(
    index: String,
    title: String,
    duration: String,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
    selected: Boolean = false,
    playing: Boolean = false,
) {
    val rowShape = RoundedCornerShape(2.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (selected) CandyWheelDimens.SelectedRowHeight else CandyWheelDimens.RowHeight)
            .clip(rowShape)
            .background(
                when {
                    selected -> CandyWheelColors.WindowText
                    playing -> body.tint
                    else -> CandyWheelColors.Window
                },
            )
            .then(
                if (!selected && !playing) {
                    Modifier.border(CandyWheelDimens.BevelWidth, CandyWheelColors.WindowHairline, rowShape)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = CandyWheelDimens.WindowPadding / 2f, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = index,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) CandyWheelColors.OnBodyInk else CandyWheelColors.WindowSecondary,
        )
        Spacer(Modifier.width(CandyWheelDimens.WindowPadding / 2))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) CandyWheelColors.OnBodyInk else CandyWheelColors.WindowText,
            )
            if (selected) {
                Text(
                    text = duration,
                    style = MaterialTheme.typography.labelSmall,
                    color = CandyWheelColors.OnBodyInk.copy(alpha = 0.7f),
                )
            }
        }
        if (playing) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = body.onTint,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        if (!selected) {
            Text(
                text = duration,
                style = MaterialTheme.typography.bodyMedium,
                color = CandyWheelColors.WindowSecondary,
            )
        }
    }
}

/**
 * ARC-021 §4.9 · 窗内行（交互件）—— 业务位消费（按压 0.97）。
 */
@Composable
fun CandyWheelRow(
    index: String,
    title: String,
    duration: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
    selected: Boolean = false,
    playing: Boolean = false,
    onClickLabel: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .candyWheelPressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            ),
    ) {
        CandyWheelRowVisual(
            index = index,
            title = title,
            duration = duration,
            body = body,
            selected = selected,
            playing = playing,
        )
    }
}

/**
 * ARC-021 §4.10 · 窗读出（视觉件）—— 右半读出堆栈。
 *
 * 风格卡 §4「Readout: eyebrow → hero word (4pt) → subtitle →
 * meters (18pt) → hairline → timer figure + right-aligned off at →
 * progress strip」—— 眉题（窗上次字）→ 像素 hero 词（窗字）→ 副题
 *（窗上次字）→ 分段表 → 发丝线 → 计时数字（像素等宽）+ 右对齐
 * off at 标签。全部走 token，零派生。
 */
@Composable
fun CandyWheelReadoutVisual(
    eyebrow: String,
    heroWord: String,
    subtitle: String,
    filledCells: Int,
    timer: String,
    offAt: String,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(CandyWheelDimens.WindowPadding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.bodyMedium,
            color = CandyWheelColors.WindowSecondary,
        )
        Text(
            text = heroWord,
            style = MaterialTheme.typography.displayMedium,
            color = CandyWheelColors.WindowText,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.headlineSmall,
            color = CandyWheelColors.WindowSecondary,
        )
        Spacer(Modifier.height(2.dp))
        CandyWheelMeterVisual(
            filled = filledCells,
            body = body,
            modifier = Modifier
                .width(
                    CandyWheelDimens.MeterCellWidth * CandyWheelDimens.MeterCells +
                        CandyWheelDimens.MeterGap * (CandyWheelDimens.MeterCells - 1),
                )
                .height(CandyWheelDimens.MeterCellHeight),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(CandyWheelColors.WindowHairline),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = timer,
                style = MaterialTheme.typography.headlineMedium,
                color = CandyWheelColors.WindowText,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = offAt,
                style = MaterialTheme.typography.bodyMedium,
                color = CandyWheelColors.WindowSecondary,
            )
        }
    }
}

/**
 * ARC-021 §4.10 · 窗像素画占位（视觉件）—— 左半像素画的缺省静态。
 *
 * 风格卡 §6「Empty: dim pixel static in the picture half」—— 真
 * 像素画资产（nearest-neighbour 位图）为待补素材（spec §7 登记）；
 * 缺省画确定性暗阶像素块静态（#16161A 底 + 发丝线色块，8dp 栅格 ——
 * 「don't blur pixel art」纪律下不缩放不失真）。
 */
@Composable
fun CandyWheelPixelStaticVisual(
    modifier: Modifier = Modifier,
    image: ImageBitmap? = null,
) {
    Canvas(modifier = modifier) {
        drawRect(color = CandyWheelColors.Window)
        if (image != null) {
            drawImage(
                image = image,
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            )
        } else {
            val block = 8.dp.toPx()
            val cols = (size.width / block).toInt()
            val rows = (size.height / block).toInt()
            for (row in 0 until rows) {
                for (col in 0 until cols) {
                    val hash = (row * 2654435761.toInt()) xor (col * 40503)
                    if (hash and 7 == 0) {
                        drawRect(
                            color = CandyWheelColors.WindowHairline,
                            topLeft = Offset(col * block, row * block),
                            size = Size(block, block),
                        )
                    }
                }
            }
        }
    }
}

/**
 * ARC-021 §4.11 · 显示窗（视觉件）—— 左半像素画 / 右半读出。
 *
 * 风格卡 §1「one near-black display window: left half a full-bleed
 * pixel-art picture, right half a terse readout」+ §4「2pt
 * body-darker frame, r18/r14」—— 2dp 机身深一档框（r18 光学外沿
 * 由窗 14 + 框宽近似承载，spec §3 登记）+ 窗内二分。仅标本 / 预览
 * 位消费（业务卡面走 AbyssCard 的 candyWheel 分支）。
 */
@Composable
fun CandyWheelWindowVisual(
    eyebrow: String,
    heroWord: String,
    subtitle: String,
    filledCells: Int,
    timer: String,
    offAt: String,
    modifier: Modifier = Modifier,
    body: CandyWheelBody = LocalCandyWheelBody.current,
    picture: ImageBitmap? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CandyWheelPreviewDimens.WindowHeight)
            .clip(RoundedCornerShape(CandyWheelDimens.WindowRadius))
            .background(CandyWheelColors.Window)
            .border(
                CandyWheelDimens.WindowFrameWidth,
                body.frame,
                RoundedCornerShape(CandyWheelDimens.WindowRadius),
            ),
    ) {
        CandyWheelPixelStaticVisual(
            image = picture,
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f),
        )
        CandyWheelReadoutVisual(
            eyebrow = eyebrow,
            heroWord = heroWord,
            subtitle = subtitle,
            filledCells = filledCells,
            timer = timer,
            offAt = offAt,
            body = body,
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f),
        )
    }
}

/**
 * ARC-021 §4.12 · 机身色板（视觉件）—— 五机身选择器标本位。
 *
 * 风格卡 §4「Swatches: 5 × 30pt circles, 18pt gap, 18pt under
 * window; current body = 2pt white ring」—— 五机身圆片 30pt、间距
 * 18pt；当前机身 2pt 白环。
 */
@Composable
fun CandyWheelSwatchesVisual(
    selected: CandyWheelBody,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CandyWheelDimens.SwatchGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CandyWheelBody.entries.forEach { body ->
            Box(
                modifier = Modifier
                    .size(CandyWheelDimens.SwatchSize)
                    .clip(CircleShape)
                    .background(body.color)
                    .then(
                        if (body == selected) {
                            Modifier.border(CandyWheelDimens.SwatchRingWidth, CandyWheelColors.OnBody, CircleShape)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

/**
 * ARC-021 §4.12 · 机身色板（交互件）—— 设置页消费（五选一）。
 *
 * 每片 30pt 圆 + 44dp 触达区（无障碍最小目标）；选中 = 2pt 白环。
 */
@Composable
fun CandyWheelSwatches(
    selected: CandyWheelBody,
    onPick: (CandyWheelBody) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CandyWheelDimens.SwatchGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CandyWheelBody.entries.forEach { body ->
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .candyWheelPressScale(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.RadioButton,
                        onClickLabel = body.id,
                    ) { onPick(body) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(CandyWheelDimens.SwatchSize)
                        .clip(CircleShape)
                        .background(body.color)
                        .then(
                            if (body == selected) {
                                Modifier.border(CandyWheelDimens.SwatchRingWidth, CandyWheelColors.OnBody, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

/**
 * ARC-021 §4.13 · 糖果转盘标本（设置页主题卡内嵌样式标本）。
 *
 * 语汇齐备的最小屏（固定 [body] 机身 token 平涂 —— 预览即所得，
 * 与 TideLampHeroPreview 同构）：
 *  - **标题行**：像素屏幕词 UNWIND + 右上状态芯片（黄点 + 计数）；
 *  - **显示窗**：左半像素静态 + 右半读出（眉题 / hero 词 / 副题 /
 *    分段表 / 发丝线 / 计时）；
 *  - **窗内行 ×2**：等宽索引行 + 播放态环色行；
 *  - **机身色板**：五机身圆片 + 当前 2pt 白环；
 *  - **胶囊开关**：52×26 井 + 环色旋钮三握脊；
 *  - **扬声器格栅**：2pt 孔阵列（body −30%）；
 *  - **石墨保存条**：#3A3A3A 白字主操作。
 */
@Composable
fun CandyWheelHeroPreview(
    modifier: Modifier = Modifier,
    body: CandyWheelBody = CandyWheelBody.CYAN,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .candyWheelCanvas(),
        verticalArrangement = Arrangement.spacedBy(CandyWheelDimens.WindowToToggleGap / 2),
    ) {
        // ── 标题行：像素屏幕词 + 状态芯片 ─────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CandyWheelDimens.PageMargin),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = "UNWIND",
                style = MaterialTheme.typography.displayLarge,
                color = body.onBody,
            )
            Spacer(Modifier.weight(1f))
            CandyWheelStatusChipVisual(counter = "02/12", body = body)
        }
        Spacer(Modifier.height(4.dp))
        // ── 显示窗：左半像素静态 / 右半读出 ─────────────────────────
        CandyWheelWindowVisual(
            eyebrow = "TODAY · RAIN",
            heroWord = "SLOW",
            subtitle = "Gentle scenes for focus",
            filledCells = 3,
            timer = "44:12",
            offAt = "OFF 21:30",
            body = body,
            modifier = Modifier.padding(horizontal = CandyWheelDimens.PageMargin),
        )
        Spacer(Modifier.height(CandyWheelDimens.SwatchUnderWindowGap / 2))
        // ── 机身色板：五选一 + 当前白环 ─────────────────────────────
        CandyWheelSwatchesVisual(
            selected = body,
            modifier = Modifier.padding(horizontal = CandyWheelDimens.PageMargin),
        )
        Spacer(Modifier.height(4.dp))
        // ── 窗内行 ×2（等宽索引 + 播放态环色）──────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CandyWheelDimens.PageMargin),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CandyWheelRowVisual(index = "01", title = "网络测速", duration = "4 MIN", body = body, playing = true)
            CandyWheelRowVisual(index = "02", title = "单位换算", duration = "2 MIN", body = body)
            CandyWheelRowVisual(index = "03", title = "设备信息", duration = "1 MIN", body = body, selected = true)
        }
        Spacer(Modifier.height(4.dp))
        // ── 胶囊开关 + 扬声器格栅（机身硬件语汇）────────────────────
        CandyWheelToggleVisual(label = "GRAIN", checked = true, body = body)
        CandyWheelGrille(
            body = body,
            modifier = Modifier
                .size(width = CandyWheelDimens.GrilleWidth, height = CandyWheelPreviewDimens.GrilleHeight),
        )
        Spacer(Modifier.height(4.dp))
        // ── 石墨保存条（保存正位）──────────────────────────────────
        CandyWheelSaveBarVisual(
            label = "保存设置",
            modifier = Modifier.padding(horizontal = CandyWheelDimens.PageMargin),
        )
        Spacer(Modifier.height(CandyWheelDimens.StatusGap))
    }
}
