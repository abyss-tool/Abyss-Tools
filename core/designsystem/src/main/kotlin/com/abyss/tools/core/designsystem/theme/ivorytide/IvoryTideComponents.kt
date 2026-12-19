package com.abyss.tools.core.designsystem.theme.ivorytide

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-019 §4（续）· Ivory Tide 交互件 —— 胶囊 / 紧凑药丸 / 状态说明
 * ═══════════════════════════════════════════════════════════════════
 *
 * 胶囊（The Capsule，风格卡 §4 主控制器）：半透白壳（白 42% + 1pt 白
 * 70% 描边 + #3A4250@10% r18 y8 投影，5pt 内缩）盛三颗 66pt 圆钮
 *（22pt 间距）—— 白加 / 墨心主操作 / 白关；**每屏恰一枚墨心圆**
 *（§7 Do「Keep exactly one ink circle per screen」—— 墨心圆是全屏
 * 唯一实心墨形）。深档墨心圆反转为象牙 #F2EEE6 + 墨字形。
 *
 * 紧凑药丸（Compact Pill，§4 浏览面位）：半透壳 5pt 内缩 + 44pt 墨
 * 圆（waveform 字形）+ 16pt medium 标签「New conversation」—— 浮在
 * 低沙潮上（§4「floats on a low sand tide」）。
 *
 * 视觉 / 交互双件纪律（R1 死点击红线，Posy / Ember 同构）：不可交互
 * 的展示位禁止挂 clickable 空体 —— 预览 / 标本消费 Visual 件，业务
 * 位消费交互件。
 */

/**
 * ARC-019 §4.6 · 白圆钮（视觉件）—— 胶囊两侧的白色 66pt 圆。
 *
 * CapsuleButton 白底 + 21pt light 字形（plus / xmark）Ink 色 + 微投影
 *（黑 5% r3，Level 1 —— 风格卡 §4 side circles 原值）。深档圆底取
 * NightColors.CapsuleButton #2A2928 + 象牙字形。
 */
@Composable
fun IvorySideButtonVisual(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    size: Dp = IvoryTideDimens.CapsuleButton,
) {
    val bg = if (dark) IvoryTideNightColors.CapsuleButton else IvoryTideColors.CapsuleButton
    val glyph = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .ivoryCapsuleShadow(
                CircleShape,
                shadow = if (dark) IvoryTideNightColors.MicroShadow else IvoryTideColors.MicroShadow,
                offsetY = 1.dp,
                blurRadius = 3.dp,
            )
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = glyph,
            modifier = Modifier.size(IvoryTideDimens.CapsuleSideGlyph),
        )
    }
}

/**
 * ARC-019 §4.7 · 墨心主操作圆（视觉件）—— 每屏唯一的实心墨形。
 *
 * 浅档：实心 Ink 圆 + 17pt medium 白字形（arrow.up 发送 / stop.fill
 * 打断 / waveform 开始，§4 centre circle）。深档反转：象牙圆 + 墨字形
 *（风格卡 dark 节原值）。禁用态 = 38%（InkDim 语义）。
 */
@Composable
fun IvoryPrimaryCircleVisual(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    enabled: Boolean = true,
    size: Dp = IvoryTideDimens.CapsuleButton,
) {
    val circle = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    val glyph = if (dark) IvoryTideNightColors.OnInk else IvoryTideColors.OnInk
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (enabled) circle else circle.copy(alpha = 0.38f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = glyph,
            modifier = Modifier.size(IvoryTideDimens.CapsulePrimaryGlyph),
        )
    }
}

/**
 * ARC-019 §4.8 · 胶囊（视觉件）—— 预览 / 标本专用。
 *
 * 壳 = 胶囊形白 42% 填充 + 1pt 白 70% 描边 + #3A4250@10% r18 y8 投影
 * + 5pt 内缩；内排三颗 66pt 圆钮 22pt 间距（加 / 主操作 / 关）。
 */
@Composable
fun IvoryTideCapsuleVisual(
    primaryIcon: ImageVector = Icons.Rounded.ArrowUpward,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    leadingIcon: ImageVector = Icons.Rounded.Add,
    trailingIcon: ImageVector = Icons.Rounded.Close,
    primaryEnabled: Boolean = true,
) {
    val shell = if (dark) IvoryTideNightColors.CapsuleShell else IvoryTideColors.CapsuleShell
    val rim = if (dark) IvoryTideNightColors.CapsuleShellStroke else IvoryTideColors.CapsuleShellStroke
    Row(
        modifier = modifier
            .clip(IvoryTidePillShape)
            .ivoryCapsuleShadow(IvoryTidePillShape)
            .background(shell)
            .border(IvoryTideDimens.Hairline, rim, IvoryTidePillShape)
            .padding(IvoryTideDimens.CapsuleInset),
        horizontalArrangement = Arrangement.spacedBy(IvoryTideDimens.CapsuleGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IvorySideButtonVisual(icon = leadingIcon, dark = dark)
        IvoryPrimaryCircleVisual(icon = primaryIcon, dark = dark, enabled = primaryEnabled)
        IvorySideButtonVisual(icon = trailingIcon, dark = dark)
    }
}

/**
 * ARC-019 §4.8 · 胶囊（交互件）—— 业务位消费。
 *
 * 视觉体同 [IvoryTideCapsuleVisual]；按压 = 0.6 不透明度（无缩放回弹，
 * §6 原值 —— [Modifier.ivoryPressDim]）。中心圆 = 主操作，左右 = 副操作。
 */
@Composable
fun IvoryTideCapsule(
    primaryIcon: ImageVector,
    onPrimaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    onLeadingClick: (() -> Unit)? = null,
    onTrailingClick: (() -> Unit)? = null,
    leadingIcon: ImageVector = Icons.Rounded.Add,
    trailingIcon: ImageVector = Icons.Rounded.Close,
    primaryEnabled: Boolean = true,
    primaryLabel: String? = null,
    leadingLabel: String? = null,
    trailingLabel: String? = null,
) {
    val shell = if (dark) IvoryTideNightColors.CapsuleShell else IvoryTideColors.CapsuleShell
    val rim = if (dark) IvoryTideNightColors.CapsuleShellStroke else IvoryTideColors.CapsuleShellStroke
    Row(
        modifier = modifier
            .clip(IvoryTidePillShape)
            .ivoryCapsuleShadow(IvoryTidePillShape)
            .background(shell)
            .border(IvoryTideDimens.Hairline, rim, IvoryTidePillShape)
            .padding(IvoryTideDimens.CapsuleInset),
        horizontalArrangement = Arrangement.spacedBy(IvoryTideDimens.CapsuleGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CapsuleSideAction(icon = leadingIcon, dark = dark, label = leadingLabel, onClick = onLeadingClick)
        CapsulePrimaryAction(icon = primaryIcon, dark = dark, enabled = primaryEnabled, label = primaryLabel, onClick = onPrimaryClick)
        CapsuleSideAction(icon = trailingIcon, dark = dark, label = trailingLabel, onClick = onTrailingClick)
    }
}

/** 胶囊白圆钮交互原子（visual + clickable + pressDim 复合）。 */
@Composable
private fun CapsuleSideAction(
    icon: ImageVector,
    dark: Boolean,
    label: String?,
    onClick: (() -> Unit)?,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(IvoryTideDimens.CapsuleButton)
            .ivoryPressDim(interaction)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = label,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        IvorySideButtonVisual(icon = icon, dark = dark)
    }
}

/** 胶囊墨心圆交互原子（每屏唯一实心墨形 —— 主操作）。 */
@Composable
private fun CapsulePrimaryAction(
    icon: ImageVector,
    dark: Boolean,
    enabled: Boolean,
    label: String?,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(IvoryTideDimens.CapsuleButton)
            .ivoryPressDim(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = label,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        IvoryPrimaryCircleVisual(icon = icon, dark = dark, enabled = enabled)
    }
}

/**
 * ARC-019 §4.9 · 紧凑药丸（视觉件）—— 浏览面的「New conversation」位。
 *
 * 半透壳 5pt 内缩 + 44pt 墨圆（waveform 字形）+ 16pt medium 标签
 *（§4 Compact Pill 原值）；同款软投影（Level 2）。浮在低沙潮上。
 */
@Composable
fun IvoryTideCompactPillVisual(
    label: String,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    circleIcon: ImageVector = Icons.Rounded.GraphicEq,
) {
    val shell = if (dark) IvoryTideNightColors.CapsuleShell else IvoryTideColors.CapsuleShell
    val rim = if (dark) IvoryTideNightColors.CapsuleShellStroke else IvoryTideColors.CapsuleShellStroke
    val circle = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    val glyph = if (dark) IvoryTideNightColors.OnInk else IvoryTideColors.OnInk
    val text = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    Row(
        modifier = modifier
            .clip(IvoryTidePillShape)
            .ivoryCapsuleShadow(IvoryTidePillShape)
            .background(shell)
            .border(IvoryTideDimens.Hairline, rim, IvoryTidePillShape)
            .padding(IvoryTideDimens.CapsuleInset)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(IvoryTideDimens.CompactPillCircle)
                .clip(CircleShape)
                .background(circle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = circleIcon,
                contentDescription = null,
                tint = glyph,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = text,
        )
        Spacer(Modifier.width(4.dp))
    }
}

/**
 * ARC-019 §4.10 · 状态说明（status caption）—— 胶囊上方 18pt 的灰字。
 *
 * SF Pro 15pt regular Secondary 居中；「plain present-tense words; no
 * ellipsis animations, no emoji」（§4 原值 —— 恒现在时短句，无省略号
 * 动画，无 emoji）。
 */
@Composable
fun IvoryTideStatusCaption(
    text: String,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (dark) IvoryTideNightColors.Secondary else IvoryTideColors.Secondary,
        modifier = modifier,
    )
}

/**
 * ARC-019 §4.11 · 象牙潮汐标本（设置页主题卡内嵌样式标本）。
 *
 * 语汇齐备的最小屏（固定浅档设计档 token 平涂 —— 预览即所得，与
 * EmberRibbonHeroPreview 同构）：
 *  - **语音面**：暖象牙纸（顶栏细线图标位 + 26pt 边距）+ 衬线提示句
 *    ×2 + 旁白 + 沙潮（~50% 标本位）+ 状态说明 + 三圆胶囊（墨心圆
 *    全标本仅一枚，§7 Do）；
 *  - **浏览面**：会话行 ×2（3pt 细条 —— 沙金静息 / 粉蓝 plan 回声 +
 *    衬线行 + meta + 发丝线）+ 潮柱（当前日腮红）+ 线程行（7pt 粉蓝
 *    点 + 衬线 + 计数）+ 紧凑药丸（低沙潮上）。
 */
@Composable
fun IvoryTideHeroPreview(modifier: Modifier = Modifier) {
    val promptStyle = TextStyle(
        fontFamily = IvoryTideVoiceFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = IvoryTidePreviewDimens.PromptSize,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // ── 语音面标本：纸 + 提示句 + 沙潮 + 胶囊 ─────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(400.dp)
                .background(IvoryTideColors.Paper)
                .ivoryTide(hue = IvoryTideHue.IDLE, heightFraction = 0.52f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = IvoryTideDimens.PageMargin),
            ) {
                // 顶栏位：两枚 19pt 细线图标（48pt 条，无背景）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IvoryTideDimens.TopBarHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = IvoryTideColors.Glyph,
                        modifier = Modifier.size(IvoryTideDimens.TopBarGlyph),
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = IvoryTideColors.Glyph,
                        modifier = Modifier.size(IvoryTideDimens.TopBarGlyph),
                    )
                }
                Spacer(Modifier.height(IvoryTideDimens.PromptTopGap))
                Text(text = "整理这一周的待办", style = promptStyle, color = IvoryTideColors.Ink)
                Spacer(Modifier.height(IvoryTideDimens.PromptGap))
                Text(text = "给安娜写一张便签", style = promptStyle, color = IvoryTideColors.Ink)
                Spacer(Modifier.height(IvoryTideDimens.AsideGap))
                Text(
                    text = "或者直接开口说，我来记下整段。",
                    style = MaterialTheme.typography.bodyLarge,
                    color = IvoryTideColors.Secondary,
                )
            }
            // 状态说明 + 胶囊（潮上居中，距底 18pt）
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = IvoryTideDimens.CapsuleBottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IvoryTideStatusCaption(text = "Ready and listening")
                Spacer(Modifier.height(IvoryTideDimens.CaptionToCapsule))
                IvoryTideCapsuleVisual()
            }
        }
        // ── 浏览面标本：行 / 潮柱 / 线程 / 紧凑药丸 ──────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(IvoryTideColors.Paper)
                .padding(horizontal = IvoryTideDimens.PageMargin),
        ) {
            IvoryConversationRowSample(
                title = "周六：先去市场，再走松树角的长路",
                meta = "Today · 6 min · Plan",
                hue = IvoryTideHue.LISTENING,
            )
            IvoryConversationRowSample(
                title = "换个温和的说法告诉安娜截止日变了",
                meta = "Yesterday · 4 min · Draft",
                hue = IvoryTideHue.SPEAKING,
            )
            Spacer(Modifier.height(14.dp))
            IvoryTideBarsSample()
            Spacer(Modifier.height(6.dp))
            IvoryThreadRowSample(title = "要不要接里斯本那个机会", count = "7×")
            // 低沙潮 + 紧凑药丸（浏览面收尾）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .ivoryTide(hue = IvoryTideHue.IDLE, heightFraction = 0.8f),
                contentAlignment = Alignment.BottomCenter,
            ) {
                IvoryTideCompactPillVisual(
                    label = "New conversation",
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
    }
}

/**
 * ARC-019 §4.12 · 会话行标本（conversation row）—— 列表语汇单元。
 *
 * 3pt 结果细条（潮色回声：plan = 蓝 / draft = 腮红 / reminder = 沙金）
 * + 14pt 间距 + 衬线行 19pt Medium（至多两行）+ meta 13.5pt Secondary
 *（等宽数字位）+ 18pt 垂直内距 + 1pt 发丝线（§4 Conversation Row 全
 * 字段）。全宽命中区、无 chevron。
 */
@Composable
fun IvoryConversationRowSample(
    title: String,
    meta: String,
    modifier: Modifier = Modifier,
    hue: IvoryTideHue = IvoryTideHue.IDLE,
    dark: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val ink = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    val secondary = if (dark) IvoryTideNightColors.Secondary else IvoryTideColors.Secondary
    val hairline = if (dark) IvoryTideNightColors.Hairline else IvoryTideColors.Hairline
    Row(
        modifier = modifier
            .fillMaxWidth()
            .ivoryPressDim(interaction)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(vertical = IvoryTideDimens.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IvoryTideSliver(hue = hue, dark = dark, modifier = Modifier.fillMaxHeight())
        Spacer(Modifier.width(IvoryTideDimens.SliverGap))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ink,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
    }
    HorizontalDivider(thickness = IvoryTideDimens.Hairline, color = hairline)
}

/**
 * ARC-019 §4.13 · 线程行标本（threads）—— 排位行语汇单元。
 *
 * 7pt 潮色点 + 衬线 20pt Medium 行 + 尾部「7×」计数 Tertiary
 *（§4 Threads 原值：ranked serif rows with a 7pt tide-coloured dot
 * leading and a 7× count trailing）。
 */
@Composable
fun IvoryThreadRowSample(
    title: String,
    count: String,
    modifier: Modifier = Modifier,
    hue: IvoryTideHue = IvoryTideHue.LISTENING,
    dark: Boolean = false,
) {
    val ink = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    val tertiary = if (dark) IvoryTideNightColors.Tertiary else IvoryTideColors.Tertiary
    val crest = hue.pair(dark).first
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(IvoryTideDimens.ThreadDot)
                .clip(CircleShape)
                .background(crest),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = count,
            style = MaterialTheme.typography.labelSmall,
            color = tertiary,
        )
    }
}

/**
 * ARC-019 §4.14 · 图表行标本（data）—— 潮柱 + 值标签位。
 *
 * 七柱（当前日腮红、其余粉蓝，crest@25%→deep@90% 渐变）+ 柱顶值
 *（12.5pt Tertiary，当前日半粗 Ink）+ 日字母（§4 Data 原值）。
 */
@Composable
fun IvoryTideBarsSample(
    modifier: Modifier = Modifier,
    values: List<Float> = listOf(0.37f, 0.58f, 0.82f, 0.24f, 0.68f, 1.0f, 0.47f),
    days: List<String> = listOf("一", "二", "三", "四", "五", "六", "日"),
    valueLabels: List<String> = listOf("14", "22", "31", "9", "26", "38", "18"),
    currentIndex: Int = 5,
    dark: Boolean = false,
) {
    val tertiary = if (dark) IvoryTideNightColors.Tertiary else IvoryTideColors.Tertiary
    val ink = if (dark) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    Column(modifier = modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 16.dp)) {
            values.indices.forEach { i ->
                val current = i == currentIndex
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = valueLabels.getOrElse(i) { "" },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (current) FontWeight.SemiBold else null,
                        ),
                        color = if (current) ink else tertiary,
                    )
                }
            }
        }
        IvoryTideBars(
            values = values,
            currentIndex = currentIndex,
            dark = dark,
            modifier = Modifier
                .fillMaxWidth()
                .height(IvoryTidePreviewDimens.TideBarsHeight),
        )
        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { i, d ->
                val current = i == currentIndex
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = d,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (current) FontWeight.SemiBold else null,
                        ),
                        color = if (current) ink else tertiary,
                    )
                }
            }
        }
    }
}
