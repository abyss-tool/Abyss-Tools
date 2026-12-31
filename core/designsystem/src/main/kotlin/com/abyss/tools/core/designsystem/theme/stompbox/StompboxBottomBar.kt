// 主题底栏 · 归属各主题包（主题完全隔离批自 glass/ThemeBottomBars.kt 迁出）。
package com.abyss.tools.core.designsystem.theme.stompbox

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
 * ARC-015 §4.4：演出海报档底栏 —— 50dp 高度条排（10pt 间隔，风格卡
 * §4「Bottom bar」）：选中项 = 墨色 slab（图标 + 荧光黄标签），未选中 =
 * 白底 3dp 墨描边方格；每格自带 5dp 硬投影，按压态 = 元素位移 5dp
 * 「压进自己的硬投影」（§6 直切位移，无透明度变化、无涟漪 —— 涟漪让位
 * 给位移语义，与 Mono 底栏同款纪律）。
 *
 * 与 [MonoBottomBar] 同构的早退委托：badge 在海报档收敛为格右上 4dp
 * 墨点（零色相纪律不适用本档 —— 墨点即海报语汇）；文字色 / 图标色 /
 * 底色全部取 [StompboxColors] 平涂令牌，不随玻璃色板漂移。
 */
@Composable
internal fun StompboxBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 深色档投影翻奶油色（剪影在墨墙上可见，ARC-015 §2 Android 化）。
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val shadowColor = if (darkCanvas) StompboxNightColors.HardShadow else StompboxColors.Ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = StompboxDimens.Margin,
                vertical = StompboxDimens.BarOuterPaddingV,
            ),
        horizontalArrangement = Arrangement.spacedBy(StompboxDimens.BarItemGap),
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val slot = RoundedCornerShape(StompboxDimens.BoxRadius)
            Row(
                modifier = Modifier
                    .barSelectionScale(selected)
                    .weight(1f)
                    .height(StompboxDimens.BarHeight)
                    .stompboxPressIntoShadow(interaction)
                    .stompboxHardShadow(
                        shape = slot,
                        offset = StompboxDimens.ShadowOffset,
                        color = shadowColor,
                    )
                    .clip(slot)
                    .background(if (selected) StompboxColors.Ink else StompboxColors.Surface)
                    .border(StompboxDimens.Border, StompboxColors.Ink, slot)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = "切换到${item.label}",
                        role = Role.Button,
                    ) { onSelect(index) },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.badge != null) {
                    BadgedBox(
                        badge = {
                            Box(
                                Modifier
                                    .size(StompboxDimens.BadgeDot)
                                    .clip(CircleShape)
                                    .background(StompboxColors.Ink),
                            )
                        },
                    ) {
                        BarGlyph(item, selected)
                    }
                } else {
                    BarGlyph(item, selected)
                }
                Spacer(Modifier.size(StompboxDimens.BarGlyphGap))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) StompboxColors.Yellow else StompboxColors.Ink,
                )
            }
        }
    }
}

/** 海报档底栏字形：选中 = 荧光黄（墨 slab 上），未选中 = 墨（白底上）。 */
@Composable
private fun BarGlyph(item: AbyssNavItem, selected: Boolean) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = if (selected) StompboxColors.Yellow else StompboxColors.Ink,
        modifier = Modifier.size(StompboxDimens.BarGlyphSize),
    )
}

@Preview(name = "ARC-015 · Stompbox 底栏", showBackground = true, backgroundColor = StompboxPreviewConsts.CANVAS_BG)
@Composable
private fun StompboxBottomBarPreview() {
    AbyssTheme(stompbox = true, darkTheme = false) {
        var selected by remember { mutableIntStateOf(0) }
        StompboxBottomBar(
            items = listOf(
                AbyssNavItem(AbyssIcons.icon("dashboard"), "仪表盘"),
                AbyssNavItem(AbyssIcons.icon("explore"), "功能"),
                AbyssNavItem(AbyssIcons.icon("extension"), "插件"),
                AbyssNavItem(AbyssIcons.icon("settings"), "设置"),
            ),
            selectedIndex = selected,
            onSelect = { selected = it },
        )
    }
}
