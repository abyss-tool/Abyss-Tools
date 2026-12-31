// 主题底栏 · 归属各主题包（主题完全隔离批自 glass/ThemeBottomBars.kt 迁出）。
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
 * ARC-020 §4.4 · Tide Lamp 底栏 —— 浮动奶油圆角条。
 *
 * 结构（风格卡 §4 Tab bar 原值，与 IvoryTideBottomBar 同构镜像）：
 *  - 奶油 #FBFBF0 浮条 + 20pt 圆角 + 1.2pt 海玻璃描边 #7CC5D2 + 6pt
 *    内距 + **全系统唯一软投影**（ink 10% / r16 / y8，风格卡 §4「the
 *    only soft shadow in the system」）；
 *  - 渐变画布从条后穿过（§7 Do「Keep the gradient running behind
 *    everything, including the tab bar」—— 条悬浮于画布之上，四周留
 *    画布呼吸位）；
 *  - 选中 tab = 青蓝 14pt 圆角瓷片（白字形 + 白字面）；未选 = Secondary
 *    字形；字面 labelSmall（tab 11/500）；角标 = 黄油深「今晚」标记点
 *   （暖音回声位 —— butter 只用于待办/今晚语义）；
 *  - 按压 = 0.98 缩放无变色（§6 原值，[tideLampPressScale]）。
 */
@Composable
internal fun TideLampBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surface = if (darkCanvas) TideLampNightColors.Surface else TideLampColors.Surface
    val rim = if (darkCanvas) TideLampNightColors.Outline else TideLampColors.Outline
    val selectedTile = if (darkCanvas) TideLampNightColors.Primary else TideLampColors.Primary
    val onTile = if (darkCanvas) TideLampNightColors.OnPrimary else TideLampColors.OnPrimary
    val unselectedTint = if (darkCanvas) TideLampNightColors.Secondary else TideLampColors.Secondary
    val badgeColor = if (darkCanvas) TideLampNightColors.ButterDeep else TideLampColors.ButterDeep
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(horizontal = TideLampDimens.PageMargin)
                .padding(bottom = TideLampDimens.ButtonBottomGap)
                .fillMaxWidth()
                .height(TideLampDimens.TabBarContentHeight + TideLampDimens.TabBarInnerPadding * 2)
                .clip(RoundedCornerShape(TideLampDimens.HeroRadius))
                .tideLampTabBarShadow(RoundedCornerShape(TideLampDimens.HeroRadius))
                .background(surface)
                .border(TideLampDimens.OutlineWidth, rim, RoundedCornerShape(TideLampDimens.HeroRadius))
                .padding(TideLampDimens.TabBarInnerPadding),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                // 选中 = 青蓝 14pt 圆角瓷片 + 白字形白字面；未选 = 透明底
                // Secondary 字（选中态反转，§1「Selected state inverts」）。
                Column(
                    modifier = Modifier
                        .barSelectionScale(selected)
                        .weight(1f)
                        .fillMaxHeight()
                        .tideLampPressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) }
                        .then(
                            if (selected) {
                                Modifier
                                    .clip(RoundedCornerShape(TideLampDimens.SelectedTileRadius))
                                    .background(selectedTile)
                            } else {
                                Modifier
                            },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 图标固定 24dp 槽（四 tab 标签共享同一基线）+ 黄油深
                    // 「今晚」标记点（暖音回声位）。
                    if (item.badge != null) {
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = if (selected) onTile else unselectedTint,
                                modifier = Modifier.size(TideLampDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (selected) onTile else unselectedTint,
                            modifier = Modifier.size(TideLampDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) onTile else unselectedTint,
                    )
                }
            }
        }
    }
}
