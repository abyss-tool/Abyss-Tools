package com.abyss.tools.core.designsystem.theme.posylaurel

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-017 §4（续）· Posy Laurel 交互件 —— 珊瑚按钮 / 数字锁扣 / 标本
 * ═══════════════════════════════════════════════════════════════════
 */

/**
 * ARC-017 §4.9 · 珊瑚主按钮视觉件（纯展示 —— 预览 / 标本专用）。
 *
 * 与 [PosyCoralButton] 同视觉、零交互：R1 死点击红线裁决 —— 不可交互
 * 的展示位禁止挂 clickable 空体，拆分视觉 / 交互双件。
 */
@Composable
fun PosyCoralButtonVisual(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PosyLaurelDimens.ButtonHeight)
            .clip(RoundedCornerShape(PosyLaurelDimens.ButtonRadius))
            .background(
                if (enabled) {
                    PosyLaurelColors.CoralAction
                } else {
                    PosyLaurelColors.CoralAction.copy(alpha = 0.38f)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = PosyLaurelColors.OnCoral,
        )
    }
}

/**
 * ARC-017 §4.9 · 珊瑚主按钮 —— 每屏恰一个。
 *
 * 风格卡 §4 Coral button：「full width, 56pt tall, 18pt continuous
 * radius, coral fill, white 17pt semibold label. No shadow, no
 * gradient. One per screen.」底色取 Android 化修正
 * [PosyLaurelColors.CoralAction]（白标签 3.48:1 ≥ 3:1 大字线）；
 * 按压 = 下沉 2dp 直切（[posyPressIntoShadow]，零涟漪 / 零弹性 ——
 * §1「celebratory」气质）。视觉体同 [PosyCoralButtonVisual]。
 */
@Composable
fun PosyCoralButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(PosyLaurelDimens.ButtonHeight)
            .posyPressIntoShadow(interaction)
            .clip(RoundedCornerShape(PosyLaurelDimens.ButtonRadius))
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
                    PosyLaurelColors.CoralAction
                } else {
                    PosyLaurelColors.CoralAction.copy(alpha = 0.38f)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = PosyLaurelColors.OnCoral,
        )
    }
}

/**
 * ARC-017 §3 · 月桂数字锁扣（laurel figure）—— 每屏恰一个数字的加冕位。
 *
 * 风格卡 §3：「A laurel figure always pairs a coral numeral with an
 * 17–18pt semibold ink caption directly beneath, with negative
 * spacing so they read as one lockup.」数字走 figure 字阶（ExtraBold
 * 负字距）+ [PosyLaurelDimens.FigureLockupGap] 负间距锁扣（以 offset
 * 承载 —— padding 拒负值，负值即合成崩溃）；数字色 = CoralAction
 * （on LilacSoft 大字线 3.2:1）。
 */
@Composable
fun PosyHeroFigure(
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    figureSize: TextUnit = 44.sp,
    figureColor: Color = PosyLaurelColors.CoralAction,
    captionColor: Color = PosyLaurelColors.Ink,
    laurelHeight: Dp = PosyLaurelPreviewDimens.LaurelHeight,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PosyLaurelBranch(height = laurelHeight)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = value,
                style = TextStyle(
                    fontFamily = PosyLaurelDisplayFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = figureSize,
                    lineHeight = figureSize,
                    letterSpacing = (-1).sp,
                ),
                color = figureColor,
            )
            // 负间距锁扣：caption 视觉上压 4dp（§3「negative spacing …one
            // lockup」）。负向错位必须用 offset 承载 —— padding 拒收负值
            // （PaddingElement 红线：v0.12.93 崩溃报告 20261219-234249 实证
            // IllegalArgumentException: Padding must be non-negative，设置页
            // 外观标本一组合成即整进程崩溃）。
            Text(
                text = caption,
                style = TextStyle(
                    fontFamily = PosyLaurelTextFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = PosyLaurelPreviewDimens.CaptionSize,
                    lineHeight = 20.sp,
                ),
                color = captionColor,
                modifier = Modifier.offset(y = PosyLaurelDimens.FigureLockupGap),
            )
        }
        PosyLaurelBranch(height = laurelHeight, mirrored = true)
    }
}

/**
 * ARC-017 §4.10 · 花环月桂标本（设置页主题卡内嵌样式标本）。
 *
 * 语汇齐备的最小屏：丁香软底 hero 卡（日光放射 + 环游丝带 + 坐垫吉祥
 * 物 + 月桂数字锁扣 + 白轨胶囊进度条）+ 无描边白卡行（扇贝徽章 +
 * coral-deep 眉标 + 行标题 + chevron）+ 每屏唯一珊瑚按钮。直接消费
 * [PosyLaurelColors] / [PosyLaurelDimens] 字面令牌（调色板层合法持有，
 * 不随宿主主题漂移 —— 预览即所得，与 TuftTallyHeroPreview 同构）。
 */
@Composable
fun PosyLaurelHeroPreview(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PosyLaurelDimens.CardGap),
    ) {
        // ── hero 卡：lilac-soft 底 + 白色日光放射（§1「read as light」）──
        val heroShape = RoundedCornerShape(PosyLaurelDimens.HeroCardRadius)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .background(PosyLaurelColors.LilacSoft)
                .posySunburst(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(PosyLaurelDimens.CardPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    // kicker 药丸（coral-soft 底 + coral-deep 眉标，§2）
                    Box(
                        modifier = Modifier
                            .clip(PosyLaurelPillShape)
                            .background(PosyLaurelColors.CoralSoft)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "WEEK 24 · DAY 3",
                            style = MaterialTheme.typography.labelSmall,
                            color = PosyLaurelColors.CoralDeep,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    // 月桂数字锁扣（每屏恰一个加冕位，§3）
                    PosyHeroFigure(
                        value = "164",
                        caption = "days together",
                    )
                    Spacer(Modifier.height(14.dp))
                    // 白轨胶囊进度条（§6：白轨 on lilac 卡 + coral 填充 +
                    // 两端 plum 13/600 说明）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PosyLaurelDimens.ProgressHeight)
                            .clip(CircleShape)
                            .background(PosyLaurelColors.Surface),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .background(PosyLaurelColors.Coral),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Day 1",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = PosyLaurelColors.Plum,
                        )
                        Text(
                            text = "Day 7",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = PosyLaurelColors.Plum,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                // 吉祥物群：丝带环游在坐垫之后（§1「swings behind」）
                Box(contentAlignment = Alignment.BottomCenter) {
                    PosyRibbon(
                        width = 92.dp,
                        height = 64.dp,
                    )
                    PosyCushionBlob(
                        size = 72.dp,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                    PosyMascot(
                        size = 44.dp,
                        mood = PosyMascotMood.SMILE,
                        modifier = Modifier.padding(bottom = 18.dp),
                    )
                }
            }
        }
        // ── 白卡行：扇贝徽章 + 眉标 + 行标题 + chevron（无描边白卡，
        //    §4「surfaces separate by fill alone」）──
        val rowShape = RoundedCornerShape(PosyLaurelDimens.TileRadius)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .posyCardShadow(rowShape)
                .clip(rowShape)
                .background(PosyLaurelColors.Surface)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PosyScallopBadge(
                icon = Icons.Rounded.Celebration,
                size = PosyLaurelPreviewDimens.BadgeSize,
                fill = PosyLaurelColors.SunnySoft,
                ink = PosyLaurelColors.SunnyInk,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = "TODAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = PosyLaurelColors.CoralDeep,
                )
                Text(
                    text = "为你准备的今日事项",
                    style = MaterialTheme.typography.titleMedium,
                    color = PosyLaurelColors.Ink,
                )
            }
            androidx.compose.material3.Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = PosyLaurelColors.Tertiary,
            )
        }
        // ── 每屏唯一珊瑚按钮（§4「One per screen」；标本为纯展示位 ——
        //    R1 死点击红线裁决，视觉件无 clickable，交互位用
        //    [PosyCoralButton] 接线真实处理）──
        PosyCoralButtonVisual(
            text = "记录今日心情",
        )
    }
}
