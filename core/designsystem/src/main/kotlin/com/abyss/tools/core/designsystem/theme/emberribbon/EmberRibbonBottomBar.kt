// 主题底栏 · 归属各主题包（主题完全隔离批自 glass/ThemeBottomBars.kt 迁出）。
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
 * ARC-018 §4.4 · 余烬缎带档底栏：画布地板 + 平涂玻璃胶囊 tab。
 *
 * 风格卡 §4 Tab capsule + §1 底部栈：「ultraThinMaterial 胶囊（Android
 * 化 = 白 12% 平涂 + 14% 描边）四 tab，选中 = 金；胶囊坐在实底画布
 * 地板上，地板顶缘 26pt 渐隐 —— 内容永不透底」。字面 tab 10.5/600 由
 * labelSmall（11sp）+ SemiBold 字重位承担；选中色 = 金（状态色，深档
 * Gold on 画布 12.77:1 / 浅档 GoldInk on 画布 4.63:1），未选 =
 * Secondary；角标 = 橙通知点（能量色，§2）。
 */
@Composable
internal fun EmberRibbonBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val floor = if (darkCanvas) EmberRibbonColors.Canvas else EmberRibbonDayColors.Canvas
    val capsuleFill = if (darkCanvas) EmberRibbonColors.Glass else EmberRibbonDayColors.Glass
    val capsuleRim = if (darkCanvas) EmberRibbonColors.GlassStroke else EmberRibbonDayColors.GlassStroke
    val selectedTint = if (darkCanvas) EmberRibbonColors.Gold else EmberRibbonDayColors.GoldInk
    val unselectedTint = if (darkCanvas) EmberRibbonColors.Secondary else EmberRibbonDayColors.Secondary
    val badgeColor = if (darkCanvas) EmberRibbonColors.Orange else EmberRibbonDayColors.OrangeInk
    // 地板 = 顶缘 26pt 从透明画布渐入实底画布（内容不透底，风格卡 §4）
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(EmberRibbonDimens.BottomFadeHeight)
                .background(
                    Brush.verticalGradient(
                        listOf(floor.copy(alpha = 0f), floor),
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .padding(horizontal = EmberRibbonDimens.Margin)
                .fillMaxWidth()
                .padding(bottom = 4.dp)
                .height(EmberRibbonDimens.TabBarContentHeight)
                .clip(EmberRibbonPillShape)
                .background(floor)
                .background(capsuleFill, EmberRibbonPillShape)
                .border(EmberRibbonDimens.Hairline, capsuleRim, EmberRibbonPillShape),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val interaction = remember { MutableInteractionSource() }
                val tint = if (selected) selectedTint else unselectedTint
                Column(
                    modifier = Modifier
                        .barSelectionScale(selected)
                        .weight(1f)
                        .fillMaxHeight()
                        .pressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 图标固定 24pt 槽（四 tab 标签共享同一基线，§4）+ 橙
                    // 通知点（能量色 —— §2「notification dot」）。
                    if (item.badge != null) {
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(EmberRibbonDimens.ActiveDot + 3.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(EmberRibbonDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(EmberRibbonDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = tint,
                    )
                }
            }
        }
    }
}
