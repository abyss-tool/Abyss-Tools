package com.abyss.tools.core.designsystem.theme.tidelamp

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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-020 §4（续）· Tide Lamp 交互件 —— 板钮 / 顶铬 / 会话行 / 标本
 * ═══════════════════════════════════════════════════════════════════
 *
 * 板钮（Slab Button，风格卡 §4 唯一主操作）：全宽 56pt、10pt 连续圆角
 *（刻意比方卡更方 —— §7 Don't「Don't round the slab button into a
 * capsule」）、黄油填充、墨 17pt 粗体标签、可选 14pt 前导字形。黄油
 * 是全屏唯一暖音（§2「Use butter once per screen as the thing to
 * tap」）。
 *
 * 顶铬（Progress Chrome，§4）：34pt 白返回圆（13pt 粗体青蓝 chevron）
 * + 10pt 间距 + 20pt 高药丸轨道（track 75%）与青蓝药丸填充（最小
 * 20pt 宽）。
 *
 * 会话行（Session Row，§4）：60pt 奶油卡、14pt 圆角、12pt 内距、38pt
 * 井位图标片（10pt 圆角 + 15pt 青蓝字形）+ 标题与详情 + 尾部 24pt
 * 青蓝完成✓圆片或描边色 chevron。
 *
 * 视觉 / 交互双件纪律（R1 死点击红线，与前档同构）：不可交互的展示位
 * 禁止挂 clickable 空体 —— 预览 / 标本消费 Visual 件，业务位消费
 * 交互件。
 */

/**
 * ARC-020 §4.5 · 黄油板钮（视觉件）—— 全屏唯一暖音主操作。
 *
 * 全宽 56pt、10pt 连续圆角、黄油填充、墨 17pt 粗体标签、可选 14pt
 * 前导字形（§4 Slab button 原值）；禁用态 = 45% 不透明度同色
 *（§6 Disabled）。零投影（描边档 —— 板钮靠黄油饱和度自身分离）。
 */
@Composable
fun TideLampSlabButtonVisual(
    label: String,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    glyph: ImageVector? = null,
    enabled: Boolean = true,
) {
    val butter = if (dark) TideLampNightColors.Butter else TideLampColors.Butter
    val ink = if (dark) TideLampNightColors.OnPrimary else TideLampColors.Ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TideLampDimens.ButtonHeight)
            .clip(RoundedCornerShape(TideLampDimens.ButtonRadius))
            .background(
                if (enabled) butter else butter.copy(alpha = TideLampColors.DisabledOpacity),
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(TideLampDimens.ButtonGlyph),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = ink,
        )
    }
}

/**
 * ARC-020 §4.5 · 黄油板钮（交互件）—— 业务位消费。
 *
 * 视觉体同 [TideLampSlabButtonVisual]；按压 = 0.98 缩放无变色
 *（§6 原值 —— [Modifier.tideLampPressScale]）。
 */
@Composable
fun TideLampSlabButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    glyph: ImageVector? = null,
    enabled: Boolean = true,
    onClickLabel: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .tideLampPressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = onClickLabel,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        TideLampSlabButtonVisual(label = label, dark = dark, glyph = glyph, enabled = enabled)
    }
}

/**
 * ARC-020 §4.6 · 顶铬（视觉件）—— 白返回圆 + 药丸进度。
 *
 * 34pt 白圆（微投影零 —— 白圆靠描边语义分离，风格卡 §4「34pt white
 * circle」无投影）内 13pt 粗体青蓝 chevron；10pt 间距；20pt 高药丸
 * 轨道（track #9AD3DC 75%）+ 青蓝药丸填充（progress ∈ [0,1]，最小
 * 20pt 宽）。深档色对随 NightColors。
 */
@Composable
fun TideLampProgressChromeVisual(
    progress: Float,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    val circle = if (dark) TideLampNightColors.SurfaceHighest else TideLampColors.SurfaceHighest
    val chevron = if (dark) TideLampNightColors.Primary else TideLampColors.Primary
    val track = (if (dark) TideLampNightColors.Track else TideLampColors.Track)
        .copy(alpha = TideLampColors.TrackOpacity)
    val fill = if (dark) TideLampNightColors.Primary else TideLampColors.Primary
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(TideLampDimens.BackButton)
                .tideLampPressScale(interaction)
                .then(
                    if (onBack != null) {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "返回",
                            role = Role.Button,
                            onClick = onBack,
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(CircleShape)
                .background(circle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "返回",
                tint = chevron,
                modifier = Modifier.size(TideLampDimens.BackChevronGlyph),
            )
        }
        Spacer(Modifier.width(TideLampDimens.ProgressChromeGap))
        // 药丸轨道 + 填充（最小 20pt 宽 —— 进度极小时仍是完整药丸）
        Box(
            modifier = Modifier
                .weight(1f)
                .height(TideLampDimens.ProgressHeight)
                .clip(TideLampPillShape)
                .background(track),
        ) {
            val fraction = progress.coerceIn(0f, 1f)
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clip(TideLampPillShape)
                        .background(fill)
                        .then(
                            // 宽度 = max(最小 20pt, 比例宽)：比例足够时按比例，
                            // 极小进度退化为最小宽药丸（§4「minimum 20pt wide」）
                            if (fraction >= TideLampMinProgressFraction) {
                                Modifier.fillMaxWidth(fraction)
                            } else {
                                Modifier.width(TideLampDimens.ProgressFillMin)
                            },
                        ),
                )
            }
        }
    }
}

/** 进度填充最小宽与轨道宽的换算下限（轨道满宽 < 20pt 时退化为最小宽）。 */
private val TideLampMinProgressFraction: Float = 0.25f

/**
 * ARC-020 §4.7 · 会话行（视觉件）—— 列表语汇单元。
 *
 * 60pt 高奶油卡、14pt 圆角、12pt 内距；38pt 井位图标片（10pt 圆角 +
 * 15pt 青蓝字形）；标题 row-title 16/600 + 详情 meta 13/500 Secondary；
 * 尾部 24pt 青蓝完成✓圆片（done）或描边色 chevron（未完成）。深档
 * 色对随 NightColors。零投影（描边分离）。
 */
@Composable
fun TideLampSessionRowVisual(
    title: String,
    detail: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    done: Boolean = false,
) {
    val surface = if (dark) TideLampNightColors.Surface else TideLampColors.Surface
    val outline = if (dark) TideLampNightColors.Outline else TideLampColors.Outline
    val well = if (dark) TideLampNightColors.Well else TideLampColors.Well
    val primary = if (dark) TideLampNightColors.Primary else TideLampColors.Primary
    val ink = if (dark) TideLampNightColors.Ink else TideLampColors.Ink
    val secondary = if (dark) TideLampNightColors.Secondary else TideLampColors.Secondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TideLampDimens.RowHeight)
            .clip(RoundedCornerShape(TideLampDimens.CardRadius))
            .background(surface)
            .border(TideLampDimens.OutlineWidth, outline, RoundedCornerShape(TideLampDimens.CardRadius))
            .padding(TideLampDimens.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(TideLampDimens.IconTile)
                .clip(RoundedCornerShape(TideLampDimens.IconTileRadius))
                .background(well),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(TideLampDimens.TileGlyph),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = ink,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
        if (done) {
            Box(
                modifier = Modifier
                    .size(TideLampDimens.CheckDisc)
                    .clip(CircleShape)
                    .background(primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "已完成",
                    tint = if (dark) TideLampNightColors.OnPrimary else TideLampColors.OnPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = outline,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/**
 * ARC-020 §4.7 · 会话行（交互件）—— 业务位消费。
 *
 * 视觉体同 [TideLampSessionRowVisual]；按压 = 0.98 缩放（无变色）。
 */
@Composable
fun TideLampSessionRow(
    title: String,
    detail: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    done: Boolean = false,
    onClickLabel: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .tideLampPressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            ),
    ) {
        TideLampSessionRowVisual(title = title, detail = detail, icon = icon, dark = dark, done = done)
    }
}

/**
 * ARC-020 §4.8 · 选中反转行（视觉件）—— 步进行的选中态。
 *
 * 风格卡 §4 Step row（selected）：同卡形 58pt、青蓝填充、白字、黄油
 * 30pt 数字圆片（墨数字）、尾部白色扬声器字形。深档：青蓝提亮
 * Primary + OnPrimary 深墨字。
 */
@Composable
fun TideLampSelectedStepVisual(
    number: String,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    trailingIcon: ImageVector = Icons.Rounded.PlayArrow,
) {
    val primary = if (dark) TideLampNightColors.Primary else TideLampColors.Primary
    val onPrimary = if (dark) TideLampNightColors.OnPrimary else TideLampColors.OnPrimary
    val butter = if (dark) TideLampNightColors.Butter else TideLampColors.Butter
    val ink = if (dark) TideLampNightColors.OnPrimary else TideLampColors.Ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TideLampDimens.StepRowHeight)
            .clip(RoundedCornerShape(TideLampDimens.CardRadius))
            .background(primary)
            .padding(TideLampDimens.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(TideLampDimens.NumberDisc)
                .clip(CircleShape)
                .background(butter),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.titleSmall,
                color = ink,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = onPrimary,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = onPrimary.copy(alpha = 0.85f),
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = onPrimary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * ARC-020 §4.9 · 图表柱（视觉件）—— 七日静息分钟柱语汇。
 *
 * 风格卡 §6 Bars：26pt 宽、8pt 圆角、青蓝；今日柱 = 黄油 + 黄油深
 * 描边；未来日 = 22pt 虚线描边柱桩；值标签 12pt 粗体墨坐在 surface
 * 色补丁上（本件只画柱，标签由调用方排布 —— [TideLampBarsSample]）。
 */
@Composable
fun TideLampBars(
    values: List<Float>,
    modifier: Modifier = Modifier,
    currentIndex: Int = 6,
    dark: Boolean = false,
    upcomingFrom: Int = Int.MAX_VALUE,
) {
    val primary = if (dark) TideLampNightColors.Primary else TideLampColors.Primary
    val butter = if (dark) TideLampNightColors.Butter else TideLampColors.Butter
    val butterDeep = if (dark) TideLampNightColors.ButterDeep else TideLampColors.ButterDeep
    val outline = if (dark) TideLampNightColors.Outline else TideLampColors.Outline
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val n = 7
        val pts = List(n) { i -> values.getOrElse(i) { 0f } }
        val gap = TideLampDimens.RowGap.toPx()
        val barW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(0f)
        val radius = TideLampDimens.BarRadius.toPx()
        for (i in 0 until n) {
            val x = i * (barW + gap)
            val upcoming = i >= upcomingFrom
            val w = if (upcoming) barW * (TideLampDimens.UpcomingBarWidth / TideLampDimens.BarWidth) else barW
            if (upcoming) {
                // 未来日：22pt 虚线描边柱桩（stub 高 = 柱高 18%）
                val stubH = size.height * 0.18f
                drawRoundRect(
                    color = outline,
                    topLeft = androidx.compose.ui.geometry.Offset(x + (barW - w) / 2f, size.height - stubH),
                    size = androidx.compose.ui.geometry.Size(w, stubH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = TideLampDimens.OutlineWidth.toPx()),
                )
            } else {
                val h = (size.height * 0.96f) * pts[i].coerceIn(0f, 1f)
                val today = i == currentIndex.coerceIn(0, n - 1)
                if (today) {
                    // 今日柱：黄油 + 黄油深描边（唯一暖音标记）
                    drawRoundRect(
                        color = butter,
                        topLeft = androidx.compose.ui.geometry.Offset(x, size.height - h),
                        size = androidx.compose.ui.geometry.Size(barW, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                    )
                    drawRoundRect(
                        color = butterDeep,
                        topLeft = androidx.compose.ui.geometry.Offset(x, size.height - h),
                        size = androidx.compose.ui.geometry.Size(barW, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = TideLampDimens.OutlineWidth.toPx()),
                    )
                } else {
                    drawRoundRect(
                        color = primary,
                        topLeft = androidx.compose.ui.geometry.Offset(x, size.height - h),
                        size = androidx.compose.ui.geometry.Size(barW, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                    )
                }
            }
        }
    }
}

/**
 * ARC-020 §4.10 · 潮灯标本（设置页主题卡内嵌样式标本）。
 *
 * 语汇齐备的最小屏（固定浅档设计档 token 平涂 —— 预览即所得，与
 * IvoryTideHeroPreview 同构）：
 *  - **顶铬**：白返回圆 + 药丸进度（42%）；
 *  - **标题块**：title 28/700 眉题 + 标题；
 *  - **会话行 ×2**：井位图标片 + 标题 / 详情 + 完成✓ / chevron；
 *  - **选中反转行**：青蓝底 + 黄油数字圆片 + 白字；
 *  - **图表柱**：今日黄油柱 + 未来虚线桩 + 值标签；
 *  - **板钮**：黄油主操作（全屏唯一暖音 tap 位）。
 */
@Composable
fun TideLampHeroPreview(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .tideLampCanvas(),
        verticalArrangement = Arrangement.spacedBy(TideLampDimens.RowGap),
    ) {
        // ── 顶铬：白返回圆 + 药丸进度 ─────────────────────────────
        TideLampProgressChromeVisual(progress = 0.42f, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(6.dp))
        // ── 标题块：眉题 + 屏幕标题 ───────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TideLampDimens.PageMargin),
        ) {
            Text(
                text = "12月19日 · 周六",
                style = MaterialTheme.typography.bodySmall,
                color = TideLampColors.Text,
            )
            Text(
                text = "潮汐工具箱",
                style = MaterialTheme.typography.displayMedium,
                color = TideLampColors.Ink,
            )
        }
        Spacer(Modifier.height(4.dp))
        // ── 会话行 ×2（done ✓ / 未完成 chevron）──────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TideLampDimens.PageMargin),
            verticalArrangement = Arrangement.spacedBy(TideLampDimens.RowGap),
        ) {
            TideLampSessionRowVisual(
                title = "网络测速",
                detail = "Slow belly breaths · 4 min",
                icon = Icons.Rounded.PlayArrow,
                done = true,
            )
            TideLampSessionRowVisual(
                title = "单位换算",
                detail = "A gentle blessing · 2 min",
                icon = Icons.Rounded.Check,
                done = false,
            )
            TideLampSelectedStepVisual(
                number = "1",
                title = "选定基准",
                detail = "Three tide breaths · 1 min",
            )
        }
        Spacer(Modifier.height(6.dp))
        // ── 图表柱（今日黄油 + 未来虚线桩 + 值标签）───────────────
        TideLampBarsSample()
        Spacer(Modifier.height(4.dp))
        // ── 板钮（全屏唯一暖音 tap 位）────────────────────────────
        TideLampSlabButtonVisual(
            label = "开始安静时光",
            glyph = Icons.Rounded.PlayArrow,
            modifier = Modifier.padding(horizontal = TideLampDimens.PageMargin),
        )
        Spacer(Modifier.height(10.dp))
    }
}

/**
 * ARC-020 §4.11 · 图表行标本（data）—— 柱 + 值标签 + 日字母。
 *
 * 值标签 12pt 粗体墨（今日半粗加重）坐 surface 补丁上、日字母 12pt
 * Secondary（§6 Bars 原值；值在柱顶之上 —— 指南线永不穿字）。
 */
@Composable
fun TideLampBarsSample(
    modifier: Modifier = Modifier,
    values: List<Float> = listOf(0.32f, 0.55f, 0.74f, 0.28f, 0.60f, 0.9f, 0f),
    days: List<String> = listOf("一", "二", "三", "四", "五", "六", "日"),
    valueLabels: List<String> = listOf("6", "9", "12", "5", "10", "7", "—"),
    currentIndex: Int = 5,
    dark: Boolean = false,
) {
    val ink = if (dark) TideLampNightColors.Ink else TideLampColors.Ink
    val secondary = if (dark) TideLampNightColors.Secondary else TideLampColors.Secondary
    val surface = if (dark) TideLampNightColors.Surface else TideLampColors.Surface
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TideLampDimens.PageMargin),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 16.dp)) {
            values.indices.forEach { i ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = valueLabels.getOrElse(i) { "" },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (i == currentIndex) ink else secondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(surface)
                            .padding(horizontal = 4.dp),
                    )
                }
            }
        }
        TideLampBars(
            values = values,
            currentIndex = currentIndex,
            dark = dark,
            upcomingFrom = 6,
            modifier = Modifier
                .fillMaxWidth()
                .height(TideLampPreviewDimens.BarsHeight),
        )
        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { i, d ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = d,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                        color = if (i == currentIndex) ink else secondary,
                    )
                }
            }
        }
    }
}
