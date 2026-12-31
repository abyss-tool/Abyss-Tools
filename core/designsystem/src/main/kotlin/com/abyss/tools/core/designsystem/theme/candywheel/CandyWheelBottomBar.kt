// 主题底栏 · 归属各主题包（主题完全隔离批自 glass/ThemeBottomBars.kt 迁出）。
package com.abyss.tools.core.designsystem.theme.candywheel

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDimens
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxPreviewConsts
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxHardShadow
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxPressIntoShadow
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelDimens
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelNightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.posyPressIntoShadow
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDayColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDimens
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonPillShape
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideHue
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideNightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTidePillShape
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryCapsuleShadow
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryPressDim
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDimens
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampNightColors
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampPressScale
import com.abyss.tools.core.designsystem.theme.tidelamp.tideLampTabBarShadow
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelDimens
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelPressScale
import com.abyss.tools.core.designsystem.theme.candywheel.candyWheelRingShadow
import com.abyss.tools.core.designsystem.theme.ivorytide.ivoryTide
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDimens
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyPillShape
import com.abyss.tools.core.designsystem.theme.tufttally.tuftDropEdge
import com.abyss.tools.core.designsystem.theme.tufttally.tuftPressIntoEdge
import com.abyss.tools.core.designsystem.theme.AbyssTheme
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.pressScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.glass.barSelectionScale
import com.abyss.tools.core.designsystem.glass.MonoBarHeight
import com.abyss.tools.core.designsystem.glass.NavGlyph
import com.abyss.tools.core.designsystem.glass.NavGlyphRowVerticalPadding
import com.abyss.tools.core.designsystem.theme.mono.MonoLedStrip
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * ARC-021 §4.4 · Candy Wheel 底栏 —— 控制环语汇浮动条。
 *
 * 结构（风格卡 §2/§4 环语汇的底栏化承载，与 TideLampBottomBar 同构）：
 *  - 环色沉井条（tint −15% recessed well 语义）+ r44 设备圆角 +
 *    6dp 内距 + **全系统唯一投影**（black 25% / r12 / y6，风格卡 §2
 *    「Drop black 25% / r12 / y6」）；
 *  - 机身画布从条后穿过（机身塑料连续 —— 环浮在机身上）；
 *  - 选中 tab = 珍珠中心键 #F2F1EE 圆角瓷片（r44/2 + 墨字形全大写
 *    labelSmall；风格卡 §4「84pt centre key」+ §2「key-button
 *    #F2F1EE」）；未选 = 环上字形色（浅环墨 / 深环白，onTint 纪律）；
 *  - 角标 = 6pt 黄点（状态纪律 —— 黄唯二用途之一，§1 status chip）；
 *  - 按压 = 0.97 缩放（§6 原值，[candyWheelPressScale]）。
 */
@Composable
internal fun CandyWheelBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val body = LocalCandyWheelBody.current
    val ringWell = body.ringWell
    val keyTile = CandyWheelColors.KeyButton
    val onKey = CandyWheelColors.OnBodyInk
    val unselectedTint = body.onTint
    val badgeColor = CandyWheelColors.Accent
    val barShape = RoundedCornerShape(CandyWheelDimens.DeviceRadius)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(horizontal = CandyWheelDimens.PageMargin)
                .padding(bottom = CandyWheelDimens.StatusGap)
                .fillMaxWidth()
                .height(CandyWheelDimens.TabBarContentHeight + CandyWheelDimens.TabBarInnerPadding * 2)
                .clip(barShape)
                .candyWheelRingShadow(barShape)
                .background(ringWell)
                .padding(CandyWheelDimens.TabBarInnerPadding),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                // 选中 = 珍珠中心键瓷片 + 墨字形；未选 = 环上字形色
                //（浅环墨 / 深环白 —— onTint 纪律）。
                Column(
                    modifier = Modifier
                        .barSelectionScale(selected)
                        .weight(1f)
                        .fillMaxHeight()
                        .candyWheelPressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) }
                        .then(
                            if (selected) {
                                Modifier
                                    .clip(RoundedCornerShape(CandyWheelDimens.DeviceRadius / 2f))
                                    .background(keyTile)
                            } else {
                                Modifier
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 图标固定 24dp 槽（四 tab 标签共享同一基线）+ 6pt
                    // 黄点状态角标（黄唯二用途之一）。
                    if (item.badge != null) {
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(CandyWheelDimens.StatusDot)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (selected) onKey else unselectedTint,
                                modifier = Modifier.size(CandyWheelDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (selected) onKey else unselectedTint,
                            modifier = Modifier.size(CandyWheelDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) onKey else unselectedTint,
                    )
                }
            }
        }
    }
}
