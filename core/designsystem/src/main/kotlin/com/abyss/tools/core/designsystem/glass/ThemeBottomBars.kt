// 主题底栏族（单色 / Stompbox / TuftTally / PosyLaurel / EmberRibbon / IvoryTide / TideLamp / CandyWheel）。N-ENG-012 拆分批自 AbyssGlassBottomBar.kt 迁出。
package com.abyss.tools.core.designsystem.glass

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
import com.abyss.tools.core.designsystem.component.abyssCrossfadeColor
import com.abyss.tools.core.designsystem.component.pressScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 底栏选中态双色交叉淡入（N-UI-002 §4.4 徽章色变同族）：图标 / 文字 / 选中
 * 底随 selectedIndex 翻面时以 effects spec 渐变，不再硬跳；reduced motion 与
 * Mono 档（ARC-012「不引入新动效」）由 [abyssCrossfadeColor] 直切。
 */
@Composable
private fun selectionTint(selected: Boolean, on: Color, off: Color, label: String): Color =
    abyssCrossfadeColor(if (selected) on else off, label)

/**
 * ARC-012 §7.5 单色档底栏：实底 `#1C1C1C` + 顶部 1dp 分割线，选中项
 * 顶部 2dp 白色指示条（32dp 宽，2dp 圆角）；无 blur / lens / 液滴 / 彩色。
 *
 *  - 选中 = 白色线框图标 + `#FFFFFF` 11sp 文字；未选中 = `#888888`
 *    （实测 4.81:1，AA）；
 *  - badge 收敛为 4dp 白点且不带数字（不用红色 badge —— 零色相）；
 *  - 不用白色填充块区分选中（会与 Hero 主按钮白块竞争，D-3 同源裁决）。
 */
@Composable
internal fun MonoBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MonoColors.Surface),
    ) {
        // 顶部 1dp 分割线（§7.5：实底 + 分割线替代玻璃 rim）
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MonoColors.Track),
        )
        Row(Modifier.fillMaxWidth().height(MonoBarHeight)) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val tint = selectionTint(selected, MonoColors.On, MonoColors.NavUnselected, "mono_bar_tint")
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // 项顶部 2dp 白色指示条（选中）；未选中保持同槽位，文字基线不跳
                    Box(
                        Modifier
                            .width(32.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(selectionTint(selected, MonoColors.On, Color.Transparent, "mono_bar_indicator")),
                    )
                    Spacer(Modifier.size(6.dp))
                    if (item.badge != null) {
                        // §7.5：badge 用 4dp 白点且不带数字
                        BadgedBox(
                            badge = {
                                Box(
                                    Modifier
                                        .size(4.dp)
                                        .clip(CircleShape)
                                        .background(MonoColors.On),
                                )
                            },
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = tint,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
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
            val slab = selectionTint(selected, StompboxColors.Ink, StompboxColors.Surface, "stompbox_bar_slab")
            val labelTint = selectionTint(selected, StompboxColors.Yellow, StompboxColors.Ink, "stompbox_bar_label")
            val interaction = remember { MutableInteractionSource() }
            val slot = RoundedCornerShape(StompboxDimens.BoxRadius)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(StompboxDimens.BarHeight)
                    .stompboxPressIntoShadow(interaction)
                    .stompboxHardShadow(
                        shape = slot,
                        offset = StompboxDimens.ShadowOffset,
                        color = shadowColor,
                    )
                    .clip(slot)
                    .background(slab)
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
                        BarGlyph(item, labelTint)
                    }
                } else {
                    BarGlyph(item, labelTint)
                }
                Spacer(Modifier.size(StompboxDimens.BarGlyphGap))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = labelTint,
                )
            }
        }
    }
}

/** 海报档底栏字形：选中 = 荧光黄（墨 slab 上），未选中 = 墨（白底上）；色值由调用方过渡后传入。 */
@Composable
private fun BarGlyph(item: AbyssNavItem, tint: Color) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = tint,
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


/**
 * 槽位字形（静态图标层 ③ / 取景窗 4c 共用，R02 单一基准）：图标 + 标签
 * 两段列（[NavGlyphRowVerticalPadding] 统一垂直 padding）；[iconScale] 对
 * 整个字形块 `graphicsLayer` 缩放并固定 [TransformOrigin.Center] —— 放大后
 * 几何中心不漂移（旧实现只缩 Icon 且用 -8dp 跨高度补偿，视觉重心上移）。
 */
@Composable
internal fun NavGlyph(
    item: AbyssNavItem,
    tint: Color,
    modifier: Modifier = Modifier,
    iconScale: Float = 1f,
) {
    Column(
        modifier = modifier
            .then(
                if (iconScale != 1f) Modifier.graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    transformOrigin = TransformOrigin.Center
                } else Modifier,
            )
            .padding(vertical = NavGlyphRowVerticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (item.badge != null) {
            BadgedBox(
                badge = {
                    Text(
                        text = item.badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.error)
                            .padding(horizontal = 4.dp),
                    )
                },
            ) {
                GlyphIcon(item, tint)
            }
        } else {
            GlyphIcon(item, tint)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}

@Composable
private fun GlyphIcon(item: AbyssNavItem, tint: Color) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = tint,
        modifier = Modifier.size(24.dp),
    )
}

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

/**
 * ARC-017 §4.4 · 花环月桂档底栏：贴底白色顶圆角条（30pt top corners）。
 *
 * 风格卡 §4 Tab bar：「white, 30pt top corners, four items; selected
 * is coral-deep, others tertiary. Icons sit in a fixed 24pt-high slot so
 * all four labels share one baseline.」角标收敛为 ribbon 红 11pt 通知点
 *（§2「the 11pt notification dot」—— 唯一饱和红的第二用途）；字阶走
 * labelSmall（tab 11/600 的字重位）。深色档：卡面 / 文字色随 NightColors。
 */
@Composable
internal fun PosyLaurelBottomBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val darkCanvas = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val barFill = if (darkCanvas) PosyLaurelNightColors.Surface else PosyLaurelColors.Surface
    val selectedTint = if (darkCanvas) PosyLaurelNightColors.CoralDeep else PosyLaurelColors.CoralDeep
    val unselectedTint = if (darkCanvas) PosyLaurelNightColors.Tertiary else PosyLaurelColors.Tertiary
    val barShape = RoundedCornerShape(
        topStart = PosyLaurelDimens.TabBarRadius,
        topEnd = PosyLaurelDimens.TabBarRadius,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(PosyLaurelDimens.TabBarContentHeight)
            .clip(barShape)
            .background(barFill),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            val tint = selectionTint(selected, selectedTint, unselectedTint, "theme_bar_tint")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .posyPressIntoShadow(interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClickLabel = "切换到${item.label}",
                        role = Role.Button,
                    ) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // 图标固定 24pt 槽（四 tab 标签共享同一基线，§4）+ ribbon
                // 11pt 通知点（唯一饱和红的第二用途）。
                if (item.badge != null) {
                    BadgedBox(
                        badge = {
                            Box(
                                Modifier
                                    .size(PosyLaurelDimens.Dot)
                                    .clip(CircleShape)
                                    .background(PosyLaurelColors.Ribbon),
                            )
                        },
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(PosyLaurelDimens.TabGlyphSlot),
                        )
                    }
                } else {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(PosyLaurelDimens.TabGlyphSlot),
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
                val tint = selectionTint(selected, selectedTint, unselectedTint, "theme_bar_tint")
                Column(
                    modifier = Modifier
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
                    val tint = selectionTint(selected, selectedTint, unselectedTint, "theme_bar_tint")
                    Column(
                        modifier = Modifier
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
                val tile = selectionTint(selected, selectedTile, Color.Transparent, "tide_lamp_bar_tile")
                val glyphTint = selectionTint(selected, onTile, unselectedTint, "tide_lamp_bar_tint")
                // 选中 = 青蓝 14pt 圆角瓷片 + 白字形白字面；未选 = 透明底
                // Secondary 字（选中态反转，§1「Selected state inverts」）。
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .tideLampPressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) }
                        // 选中瓷片：底色随选中态交叉淡入（未选中即透明）
                        .clip(RoundedCornerShape(TideLampDimens.SelectedTileRadius))
                        .background(tile),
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
                                tint = glyphTint,
                                modifier = Modifier.size(TideLampDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = glyphTint,
                            modifier = Modifier.size(TideLampDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = glyphTint,
                    )
                }
            }
        }
    }
}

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
                val keyTileTint = selectionTint(selected, keyTile, Color.Transparent, "candy_bar_key")
                val glyphTint = selectionTint(selected, onKey, unselectedTint, "candy_bar_tint")
                // 选中 = 珍珠中心键瓷片 + 墨字形；未选 = 环上字形色
                //（浅环墨 / 深环白 —— onTint 纪律）。
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .candyWheelPressScale(interaction)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = "切换到${item.label}",
                            role = Role.Button,
                        ) { onSelect(index) }
                        // 选中键瓷片：底色随选中态交叉淡入（未选中即透明）
                        .clip(RoundedCornerShape(CandyWheelDimens.DeviceRadius / 2f))
                        .background(keyTileTint),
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
                                tint = glyphTint,
                                modifier = Modifier.size(CandyWheelDimens.TabGlyphSlot),
                            )
                        }
                    } else {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = glyphTint,
                            modifier = Modifier.size(CandyWheelDimens.TabGlyphSlot),
                        )
                    }
                    Spacer(Modifier.size(2.dp))
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = glyphTint,
                    )
                }
            }
        }
    }
}
