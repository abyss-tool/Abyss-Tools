package com.abyss.tools.core.designsystem.theme.emberribbon

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.designsystem.component.pressScale

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-018 §4（续）· Ember Ribbon 交互件 —— 琥珀药丸 / 大数字锁扣 / 标本
 * ═══════════════════════════════════════════════════════════════════
 */

/**
 * ARC-018 §4.9 · 琥珀主按钮视觉件（纯展示 —— 预览 / 标本专用）。
 *
 * 与 [EmberAmberButton] 同视觉、零交互：R1 死点击红线裁决 —— 不可交互
 * 的展示位禁止挂 clickable 空体，拆分视觉 / 交互双件（Posy 同构先例）。
 */
@Composable
fun EmberAmberButtonVisual(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .height(EmberRibbonDimens.ButtonHeight)
            .clip(EmberRibbonPillShape)
            .background(
                if (enabled) {
                    emberAmberBrush()
                } else {
                    // 禁用态：琥珀降为 38% 单色（§6 无第二投影语义）
                    SolidColor(EmberRibbonColors.Gold.copy(alpha = 0.38f))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = EmberRibbonColors.OnAmber,
        )
    }
}

/**
 * ARC-018 §4.9 · 琥珀主按钮 —— 金→橙对角 + 暖黑字形 + 橙辉光。
 *
 * 风格卡 §4 amber pill：「gold → orange diagonal, warm-black glyph,
 * shadow orange 55% / r16 / y6」46pt 高全圆角药丸；§1 严格预算 ——
 * 全系统仅此件与播放盘允许渐变填充与辉光。按压 = 缩放 0.97
 *（§6「Pressed scales to 0.97」—— 复用本仓 [pressScale]，参数逐字
 * 一致）。视觉体同 [EmberAmberButtonVisual]。
 */
@Composable
fun EmberAmberButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(EmberRibbonDimens.ButtonHeight)
            .pressScale(interaction)
            .emberAmberShadow(EmberRibbonPillShape)
            .clip(EmberRibbonPillShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .background(
                if (enabled) {
                    emberAmberBrush()
                } else {
                    SolidColor(EmberRibbonColors.Gold.copy(alpha = 0.38f))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = EmberRibbonColors.OnAmber,
        )
    }
}

/**
 * ARC-018 §3 · 大数字锁扣（figure lockup）—— 每屏恰一个统计大数字。
 *
 * 风格卡 §3：「The one big stat numeral; unit 18pt 700」—— 金 56/800/−1.6
 * 大数字恒与暖白 18/700 单位位基线成组；caption 走 meta 12.5/500。
 * 数值色 = Gold（on Surface 11.72:1，「金 = 状态色」的数字位）。
 */
@Composable
fun EmberHeroFigure(
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    figureSize: androidx.compose.ui.unit.TextUnit = 56.sp,
    figureColor: Color = EmberRibbonColors.Gold,
    unitColor: Color = EmberRibbonColors.Text,
    captionColor: Color = EmberRibbonColors.Secondary,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = TextStyle(
                    fontFamily = EmberRibbonDisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = figureSize,
                    lineHeight = figureSize,
                    letterSpacing = (-1.6).sp,
                ),
                color = figureColor,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = unit,
                style = TextStyle(
                    fontFamily = EmberRibbonTextFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 20.sp,
                ),
                color = unitColor,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (caption != null) {
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = captionColor,
            )
        }
    }
}

/**
 * ARC-018 §4 · 玻璃圆钮（视觉件）—— 缎带上的控件位。
 *
 * 平涂玻璃语汇：白 12% 底 + 14% 描边 46pt 圆钮（§2 Glass「controls
 * sitting on ribbons」）；纯展示位（R1 死点击红线 —— 交互位由调用方
 * 以 [EmberAmberButton] / 业务按钮接线）。
 */
@Composable
fun EmberGlassIconButtonVisual(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = EmberRibbonDimens.IconButtonSize,
    tint: Color = EmberRibbonColors.Text,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(EmberRibbonColors.Glass)
            .border(EmberRibbonDimens.Hairline, EmberRibbonColors.GlassStroke, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint)
    }
}

/**
 * ARC-018 §4 · 试听者圆点（视觉件）—— hero 动作行的重叠彩点。
 *
 * 26pt 圆点重叠排布（洋红 / 紫罗兰 / 橙三色，§4 hero card「overlapped
 * 26pt listener dots」）。
 */
@Composable
fun EmberListenerDots(
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(
        EmberRibbonColors.Magenta,
        EmberRibbonColors.Violet,
        EmberRibbonColors.Orange,
    ),
) {
    Row(modifier = modifier) {
        colors.forEachIndexed { i, c ->
            Box(
                modifier = Modifier
                    .offset(x = (-10 * i).dp)
                    .size(EmberRibbonDimens.ListenerDot)
                    .clip(CircleShape)
                    .background(c),
            )
        }
    }
}

/**
 * ARC-018 §4.10 · 余烬缎带标本（设置页主题卡内嵌样式标本）。
 *
 * 语汇齐备的最小屏（固定深档 token 平涂 —— 预览即所得，与
 * PosyLaurelHeroPreview 同构）：暖黑 hero 卡（熔岩缎带场 + 画布纱罩
 * + 玻璃 eyebrow + display 标题 + meta + 动作行〔琥珀药丸 + 玻璃圆钮
 * + 重叠彩点〕）+ 统计行卡（大数字锁扣 + 正增量 + 周图峰 + 细缎带
 * 进度）+ 行卡（发丝线 6% 分离）。
 */
@Composable
fun EmberRibbonHeroPreview(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(EmberRibbonDimens.RowGap),
    ) {
        // ── hero 卡：Surface 底 + 缎带场 + 纱罩（§4 hero card）──
        val heroShape = RoundedCornerShape(EmberRibbonDimens.HeroRadius)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(EmberRibbonPreviewDimens.HeroHeight)
                .clip(heroShape)
                .background(EmberRibbonColors.Surface)
                .emberRibbonField(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(EmberRibbonDimens.HeroPadding),
            ) {
                // 玻璃 eyebrow（白 12% + 14% 描边胶囊，全大写眉标）
                Box(
                    modifier = Modifier
                        .clip(EmberRibbonPillShape)
                        .background(EmberRibbonColors.Glass)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "DAILY CURRENT · SUN",
                        style = TextStyle(
                            fontFamily = EmberRibbonTextFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = EmberRibbonPreviewDimens.EyebrowSize,
                            letterSpacing = 1.4.sp,
                        ),
                        color = EmberRibbonColors.Text,
                    )
                }
                Spacer(Modifier.weight(1f))
                // display 标题 + meta（文字压在纱罩上 —— §1「type on the
                // canvas scrim」）
                Text(
                    text = "慢燃长夜 · Slow Burn",
                    style = TextStyle(
                        fontFamily = EmberRibbonDisplayFont,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = EmberRibbonPreviewDimens.DisplaySize,
                        lineHeight = (EmberRibbonPreviewDimens.DisplaySize.value * 1.08f).sp,
                        letterSpacing = (-0.8).sp,
                    ),
                    color = EmberRibbonColors.Text,
                )
                Text(
                    text = "42 项操作 · 2 小时 38 分",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmberRibbonColors.Secondary,
                )
                Spacer(Modifier.height(12.dp))
                // 动作行：琥珀药丸 + 玻璃圆钮 ×2 + 重叠彩点（§4）
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EmberAmberButtonVisual(
                        text = "播放",
                        modifier = Modifier.width(EmberRibbonPreviewDimens.PillWidth),
                    )
                    EmberGlassIconButtonVisual(icon = Icons.Rounded.Shuffle)
                    EmberGlassIconButtonVisual(icon = Icons.Rounded.Add)
                    Spacer(Modifier.weight(1f))
                    EmberListenerDots()
                }
            }
        }
        // ── 统计行卡：Surface + 发丝线 6% + 大数字锁扣 + 正增量 + 周图峰 ──
        val statShape = RoundedCornerShape(EmberRibbonDimens.StatTileRadius)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(statShape)
                .background(EmberRibbonColors.Surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "LISTENING TIME",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmberRibbonColors.Secondary,
                )
                EmberHeroFigure(
                    value = "1,284",
                    unit = "min",
                    figureSize = EmberRibbonPreviewDimens.FigureSize,
                )
                // 正增量 = 金 + 右上箭头（§6「Deltas are gold with an
                // up-right arrow; there is no red or green」）
                Text(
                    text = "↗ 18% warmer than last week",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmberRibbonColors.Gold,
                )
                Spacer(Modifier.height(8.dp))
                // 细缎带进度（表计位 14pt：彩色段遮罩在单色轨道上）
                EmberStrandProgress(progress = 0.62f)
            }
            EmberWeekChart(
                values = listOf(0.3f, 0.55f, 0.4f, 0.7f, 0.5f, 1.0f, 0.75f),
                modifier = Modifier
                    .width(120.dp)
                    .height(EmberRibbonPreviewDimens.WeekChartHeight),
            )
        }
        // ── 行卡：Surface + 发丝线 6%（表面靠填充 + 发丝线分离，§7 禁
        //    row separators —— 分隔由 12pt 空气承担）──
        val rowShape = RoundedCornerShape(EmberRibbonDimens.ArtRowRadius)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(EmberRibbonColors.Surface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(EmberRibbonColors.SurfaceHi),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = EmberRibbonColors.Gold,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "为你准备的今日事项",
                    style = MaterialTheme.typography.titleMedium,
                    color = EmberRibbonColors.Text,
                )
                Text(
                    text = "META 12.5 · 金点标注进行中",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmberRibbonColors.Secondary,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = EmberRibbonColors.Secondary,
            )
        }
    }
}
