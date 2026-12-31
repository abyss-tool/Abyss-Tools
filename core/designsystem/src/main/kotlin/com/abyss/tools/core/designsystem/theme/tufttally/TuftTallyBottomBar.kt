// 主题底栏 · 归属各主题包（主题完全隔离批自 glass/ThemeBottomBars.kt 迁出）。
package com.abyss.tools.core.designsystem.theme.tufttally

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
 * ARC-016 §4.4：毛线计数档底栏 —— 悬浮贴纸胶囊（风格卡 §4「floating
 * outlined tab bar」）：22dp 左右留边 + 7dp 内距 + 30dp 胶囊圆角 +
 * 1.5dp 深红描边 + 4dp 实心投影边；选中项展开为描边火焰橙药丸（图标 +
 * 白标签），未选中 = 裸 ink 图标；60dp 高；按压态 = 下沉压进投影边
 *（§6 直切位移，涟漪让位 —— 与 Mono / Stompbox 底栏同款纪律）。
 *
 * 与 [StompboxBottomBar] 同构的早退委托：badge 在本档收敛为图标右上
 * 4dp 火焰点（底栏选中态即每屏唯一火焰语义）；文字 / 图标 / 底色全部
 * 取 [TuftTallyColors] 平涂令牌，不随玻璃色板漂移。
 */
@Composable
internal fun TuftTallyBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 深色档：描边 / 投影翻奶白剪影、卡面走深档 Surface（风格卡 dark 原生）。
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val edge = if (darkCanvas) TuftTallyNightColors.Edge else TuftTallyColors.Ink
    val barFill = if (darkCanvas) TuftTallyNightColors.Surface else TuftTallyColors.Surface
    val flame = if (darkCanvas) TuftTallyNightColors.Flame else TuftTallyColors.Flame
    val barShape = RoundedCornerShape(TuftTallyDimens.TabBarRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TuftTallyDimens.TabSideMargin),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TuftTallyDimens.TabHeight)
                .tuftDropEdge(
                    shape = barShape,
                    offset = TuftTallyDimens.DropEdge,
                    color = edge,
                )
                .clip(barShape)
                .background(barFill)
                .border(TuftTallyDimens.Outline, edge, barShape)
                .padding(TuftTallyDimens.TabInnerPadding),
            horizontalArrangement = Arrangement.spacedBy(TuftTallyDimens.TabItemGap),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                if (selected) {
                    // 选中项：展开为描边火焰橙药丸（图标 + 白标签）。
                    val pillShape = TuftTallyPillShape
                    Row(
                        modifier = Modifier
                            .barSelectionScale(selected)
                            .weight(1f)
                            .fillMaxHeight()
                            .tuftPressIntoEdge(interaction, TuftTallyDimens.RowDropEdge)
                            .clip(pillShape)
                            .background(flame)
                            .border(TuftTallyDimens.Outline, edge, pillShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClickLabel = "切换到${item.label}",
                                role = Role.Button,
                            ) { onSelect(index) },
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = TuftTallyColors.OnFlame,
                            modifier = Modifier.size(TuftTallyDimens.PillGlyphSize),
                        )
                        Spacer(Modifier.size(TuftTallyDimens.BarGlyphGap))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = TuftTallyColors.OnFlame,
                        )
                    }
                } else {
                    // 未选中项：裸 ink 图标（无标签 —— 风格卡「the rest are
                    // Ink icons only」）。
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .tuftPressIntoEdge(interaction, TuftTallyDimens.RowDropEdge)
                            .clip(barShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClickLabel = "切换到${item.label}",
                                role = Role.Button,
                            ) { onSelect(index) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (item.badge != null) {
                            BadgedBox(
                                badge = {
                                    Box(
                                        Modifier
                                            .size(TuftTallyDimens.BadgeDot)
                                            .clip(CircleShape)
                                            .background(flame),
                                    )
                                },
                            ) {
                                TuftBarGlyph(item, edge)
                            }
                        } else {
                            TuftBarGlyph(item, edge)
                        }
                    }
                }
            }
        }
    }
}

/** 毛线计数档底栏字形：未选中 = ink 图标（选中药丸内直接 Icon 白）。 */
@Composable
private fun TuftBarGlyph(item: AbyssNavItem, tint: Color) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = tint,
        modifier = Modifier.size(TuftTallyDimens.BarGlyphSize),
    )
}
