package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkAccent

/**
 * N-UI-008 §28 · 视频贴近重构 —— **底部舰坞**（紧凑宽度的开启态导航）。
 *
 * 用户指令（2026-12-21）：「优化赛博朋克2077主题，让其更加贴近这段视频，
 * 允许完全重构结构，UI，风格，主题，文字，仅限于赛博朋克2077主题开启时」
 * —— 参考视频的导航形态是**底部括号页签行**（`01《区域切换》/ 02《模式
 * 切换》/ 03《人格》`）。开启态紧凑宽度（<600dp）导航由本件接管：
 *  - 每页签 = 括号框（[HudShapes.bracketShape] 右上 / 左下切角 + 1dp 线族
 *    描边，§29 起描边下垫霓虹辉光双层 —— HIGH_CONTRAST 档关）+ 框上编号
 *    （`01`..，战术装饰）+ 顶缘小签；
 *  - 框内 = 「《中文标签》」（动作项括号语汇）+ 下一行英文全大写微码
 *    （[NAV_LABEL_EN] 冻结映射，未登记不渲染）；
 *  - **选中态**：舰坞线色实线框 + 同色文字 + 线色 14% 填充；未选：舰坞线
 *    55% 框 + 白色过渡文字；
 *  - 底部结构基线（结构线色 2dp）。
 *  - 关闭态（LocalHudTheme = null）整层不组合（AC-1 零漂移）。
 *
 * 展开宽度（≥600dp）仍由 [HudGlassNavRail] 右舷舰轨接管（App 壳派发），
 * 本件只在紧凑宽度装配。
 *
 * 舰坞线色（参考视频：红档下页签框仍为青色 —— 「结构线归主色调、页签
 * 归副色调」）：霓虹青档取 `primary`（副色调是红，页签不随副色调变红），
 * 其余两档取 `secondary`。随强调色换装经 colorScheme 动画集同步渐变。
 *
 * 隔离纪律（§13.5 红线延续）：页签为**真实导航控件**（整框可点、
 * `Role.Tab`、`onClickLabel` 与既有底栏 / 舰轨同构口径）—— 编号 / 括号 /
 * 英文微码为战术装饰，`clearAndSetSemantics { }` 不进无障碍树；图标
 * 不出现（文字页签）；零 strings.xml 文案。
 */
@Composable
fun HudDockBar(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hud = LocalHudTheme.current ?: return
    val tokens = hud.tokens
    val line = hudDataLine()
    val thick = hud.resolvedMotionProfile().strokeThick
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                horizontal = HudDockChrome.HorizontalInset,
                vertical = HudDockChrome.VerticalInset,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(HudDockChrome.TabGap),
        ) {
            items.forEachIndexed { index, item ->
                HudDockTab(
                    item = item,
                    index = index,
                    selected = index == selectedIndex,
                    line = line,
                    tokens = tokens,
                    thick = thick,
                    onSelect = onSelect,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(HudDockChrome.BaselineGap))
        // 结构基线（结构线色 —— 主色调，随强调色换装）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HudDockChrome.BaselineHeight)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

/**
 * 数据线色（组合期取值，随 colorScheme 动画集同步渐变）—— 舰坞页签框 /
 * 分段数据条 / 读数条共用。
 *
 * - 霓虹青档：`primary`（结构线即青，数据线同为青 —— 参考视频青档整屏青）；
 * - 义眼红 / 荧光黄档：`secondary`（副色调青 —— 参考视频红档下页签框与
 *   电池 / 进度条均为青）。
 */
@Composable
fun hudDataLine(): Color {
    val accent = LocalCyberpunkAccent.current
    val scheme = MaterialTheme.colorScheme
    return if (accent == CyberpunkAccent.NEON_CYAN) scheme.primary else scheme.secondary
}

/** 舰坞 chrome 常量（单一事实源，避免散落字面量）。 */
internal object HudDockChrome {
    /** 舰坞水平内距。 */
    val HorizontalInset = 10.dp

    /** 舰坞上下内距。 */
    val VerticalInset = 6.dp

    /** 页签框最小高度（标签行 16dp + 微码行 11dp + 内距 8dp）。 */
    val TabHeight = 36.dp

    /** 页签间距。 */
    val TabGap = 6.dp

    /** 编号行高（9sp 字号取 11sp 行高）。 */
    val NumberLineHeight = 11.sp

    /** 微码行高（9sp 字号取 11sp 行高）。 */
    val SubLineHeight = 11.sp

    /** 编号行与页签框间距。 */
    val NumberGap = 2.dp

    /** 编号行顶缘小签宽 / 高。 */
    val TabTickWidth = 6.dp
    val TabTickHeight = 2.dp

    /** 基线与页签行间距。 */
    val BaselineGap = 6.dp

    /** 基线高度。 */
    val BaselineHeight = 2.dp

    /** 未选页签描边 alpha。 */
    const val InactiveLineAlpha = 0.55f

    /** 选中页签填充 alpha。 */
    const val SelectedFillAlpha = 0.14f

    /** 选中页签英文微码 alpha（同线色）。 */
    const val SelectedSubAlpha = 0.80f

    /** 徽标方点边长（与既有底栏 4dp 圆点同口径的直角变体）。 */
    val BadgeSize = 4.dp

    /** 徽标方点内距。 */
    val BadgeInset = 3.dp

    /** 文字页签框内距。 */
    val TabInset = 4.dp
}

/**
 * 舰坞页签：编号行 + 括号框（文字页签）。
 *
 * 触控目标：整框可点（最小高 [HudDockChrome.TabHeight]，页签等分舰坞宽）；
 * `Role.Tab` + `onClickLabel` 与既有底栏 / 舰轨同构口径。
 */
@Composable
private fun HudDockTab(
    item: AbyssNavItem,
    index: Int,
    selected: Boolean,
    line: Color,
    tokens: HudTokens,
    thick: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val number = hudSlotNumber(index)
    val labelEn = navLabelEn(item.label)
    val textColor = if (selected) line else MaterialTheme.colorScheme.onSurface
    val frame = if (selected) line else line.copy(alpha = HudDockChrome.InactiveLineAlpha)
    val fill = if (selected) line.copy(alpha = HudDockChrome.SelectedFillAlpha) else Color.Transparent
    val numberColor = if (selected) line else tokens.TextDim
    val shape = HudShapes.bracketShape()
    val stroke = HudChrome.strokeWidth(thick)
    val interaction = remember { MutableInteractionSource() }
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // 编号行（战术装饰：顶缘小签 + 两位编号，不进无障碍树）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(HudDockChrome.TabTickWidth, HudDockChrome.TabTickHeight)
                    .background(frame),
            )
            Spacer(Modifier.width(HudDockChrome.NumberGap))
            Text(
                text = number,
                style = hudMonoStyle(HudMono.Micro).copy(lineHeight = HudDockChrome.NumberLineHeight),
                color = numberColor,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
        Spacer(Modifier.height(HudDockChrome.NumberGap))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HudDockChrome.TabHeight)
                .clip(shape)
                .background(fill)
                // 括号框描边（线族 1dp，内缩半线宽；四角有切角故不画顶缘色签；
                // §29 霓虹辉光同接 —— 选中档辉光随主描边提亮，HIGH_CONTRAST 关）
                .drawBehind { drawHudPanelFrame(shape, frame, stroke.toPx(), tab = false, glow = !thick) }
                // 选中态语义（TalkBack 朗读「已选中」）+ 整框可点（Role.Tab）
                .semantics { this.selected = selected }
                .clickable(
                    interactionSource = interaction,
                    indication = null, // 涟漪让位给线族描边（与舰轨 / 底栏同款纪律）
                    onClickLabel = "切换到${item.label}",
                    role = Role.Tab,
                ) { onSelect(index) }
                .padding(horizontal = HudDockChrome.TabInset, vertical = HudDockChrome.TabInset),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HudDockBracket(HudDecor.BRACKET_OPEN, textColor)
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = textColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HudDockBracket(HudDecor.BRACKET_CLOSE, textColor)
                }
                if (labelEn != null) {
                    Text(
                        text = labelEn,
                        style = hudMonoStyle(HudMono.Micro).copy(lineHeight = HudDockChrome.SubLineHeight),
                        color = if (selected) line.copy(alpha = HudDockChrome.SelectedSubAlpha) else tokens.TextDim,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
            if (item.badge != null) {
                // 徽标方点：语义随页签可朗读文本（与既有底栏 4dp 圆点同口径）
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(HudDockChrome.BadgeInset)
                        .size(HudDockChrome.BadgeSize)
                        .background(if (selected) tokens.Amber else HudTokens.Red),
                )
            }
        }
    }
}

/** 动作项括号（《 / 》全角书名号，战术装饰 —— 不进无障碍树）。 */
@Composable
private fun HudDockBracket(glyph: String, color: Color) {
    Text(
        text = glyph,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        modifier = Modifier.clearAndSetSemantics { },
    )
}

