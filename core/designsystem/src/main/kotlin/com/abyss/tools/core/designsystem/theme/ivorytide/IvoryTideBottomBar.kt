// 主题底栏 · 归属各主题包（主题完全隔离批自 glass/ThemeBottomBars.kt 迁出）。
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
 * ARC-019 §4.4 · Ivory Tide 底栏 —— 沙潮地板 + 半透白胶囊壳。
 *
 * 结构（风格卡 §1/§4 浏览面位语汇，与 EmberRibbonBottomBar 同构镜像）：
 *  - 潮汐地板 = 自底缘升起的沙金潮（IDLE 静息态 —— 工具箱是浏览面；
 *    顶缘从透明纸渐入，内容不透底）；
 *  - 胶囊壳 = 白 42% 填充 + 1pt 白 70% 描边 + #3A4250@10% r18 y8 投影
 *    + 5pt 内缩（§4 The Capsule 原值 —— 底栏即胶囊，浮在潮上）；
 *  - tab：选中 = Ink（墨字 / 墨形 —— 「每屏恰一枚墨心圆」的底栏表达：
 *    底栏不画墨心圆，选中态取墨色），未选 = Secondary；角标 = 腮红
 *    deep 通知点（潮汐回声位 —— 状态色只出现在潮与回声）；字面
 *    labelSmall 无衬线（§3「SF Pro ≤16pt」）；
 *  - 按压 = 0.6 不透明度暗化（§6 原值，[ivoryPressDim]）。
 */
@Composable
internal fun IvoryTideBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shell = if (darkCanvas) IvoryTideNightColors.CapsuleShell else IvoryTideColors.CapsuleShell
    val rim = if (darkCanvas) IvoryTideNightColors.CapsuleShellStroke else IvoryTideColors.CapsuleShellStroke
    val selectedTint = if (darkCanvas) IvoryTideNightColors.Ink else IvoryTideColors.Ink
    val unselectedTint = if (darkCanvas) IvoryTideNightColors.Secondary else IvoryTideColors.Secondary
    val badgeColor = if (darkCanvas) IvoryTideNightColors.TideSpeakingDeep else IvoryTideColors.TideSpeakingDeep
    // 地板 = 沙潮（顶缘自透明纸渐入 —— 内容不透底；潮区 = 胶囊 + 下方
    // 18pt 潮汐带，胶囊浮在潮上）
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(IvoryTideDimens.TabBarContentHeight + IvoryTideDimens.CapsuleBottom + 8.dp)
                .ivoryTide(
                    hue = IvoryTideHue.IDLE,
                    heightFraction = 1f,
                    dark = darkCanvas,
                ),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = IvoryTideDimens.PageMargin)
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .height(IvoryTideDimens.TabBarContentHeight)
                    .clip(IvoryTidePillShape)
                    .ivoryCapsuleShadow(IvoryTidePillShape)
                    .background(shell)
                    .border(IvoryTideDimens.Hairline, rim, IvoryTidePillShape),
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
                            .ivoryPressDim(interaction)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClickLabel = "切换到${item.label}",
                                role = Role.Button,
                            ) { onSelect(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        // 图标固定 24dp 槽（四 tab 标签共享同一基线）+ 腮红
                        // 通知点（潮汐回声 —— 状态色只住在潮与回声）。
                        if (item.badge != null) {
                            BadgedBox(
                                badge = {
                                    Box(
                                        Modifier
                                            .size(IvoryTideDimens.ThreadDot)
                                            .clip(CircleShape)
                                            .background(badgeColor),
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = tint,
                                    modifier = Modifier.size(IvoryTideDimens.TabGlyphSlot),
                                )
                            }
                        } else {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(IvoryTideDimens.TabGlyphSlot),
                            )
                        }
                        Spacer(Modifier.size(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}
