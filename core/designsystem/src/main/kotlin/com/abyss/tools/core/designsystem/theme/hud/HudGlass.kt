package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.BadgedBox
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.designsystem.glass.AbyssGlassBottomBar
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import com.abyss.tools.core.designsystem.glass.AbyssGlassStyle
import com.abyss.tools.core.designsystem.glass.AbyssGlassSurface
import com.abyss.tools.core.designsystem.glass.resolveBarGlassStyle
import com.abyss.tools.core.designsystem.glass.GlassBackdrop

/**
 * N-UI-008 §2.2 · `HudGlassSpec` —— 「玻璃长什么样」的外观变体（**不是**
 * 玻璃开关）。
 *
 * 概念拆分（§2.2 隔离裁决，保证液态玻璃选项零影响）：
 *  - 「是否启用液态玻璃」开关及参数 → 既有设计选项：本主题**不读、不写、
 *    不覆盖**（AC-11）；
 *  - 「启用玻璃时，玻璃长什么样」外观变体 → 本类：仅在 HUD 作用域内被
 *    选用（底栏 / 仪表盘玻璃卡经 [toBarStyle] 派生件级样式）。
 *
 * 冻结值（§2.2 表 + [HudThemeTest] 快照）：
 *  - 底色 `hud.surface` @ 82%；blur 感知更硬 ×0.6；lens 折射开启失真
 *    幅度 ×0.4（仍复用 vendor/backdrop 真实折射管线）；描边
 *    `hud.stroke` 1dp 切角；叠加 20% 红色栅格（§27 方格回归）
 *    + 4% 扫描线。
 *
 * 派生样式是 `copy` 出的新实例 —— 既有 [AbyssGlassStyle] 实例与
 * LocalAbyssGlassPalette 注入通道零改动（AC-11：仅改变外观参数，
 * 不改变开关值与 GlassSpec 既有实例）。
 */
data class HudGlassSpec(
    val baseColor: Color = HudTokens.Surface.copy(alpha = 0.82f),
    val blurFactor: Float = 0.6f,
    val lensFactor: Float = 0.4f,
    val strokeColor: Color = HudTokens.Stroke,
    val strokeWidth: Dp = 1.dp,
    val gridOverlay: Color = HudTokens.GridLine,
    val scanOverlay: Color = HudTokens.ScanLine,
) {
    init {
        require(blurFactor in 0f..1f) { "hud blurFactor must be within 0f..1f" }
        require(lensFactor in 0f..1f) { "hud lensFactor must be within 0f..1f" }
    }

    /**
     * 件级样式派生：以底栏既有光学参数（`resolveBarGlassStyle()`，N-UI-006
     * 冻结面）为基线做乘性变体 —— blur ×[blurFactor]、lens ×[lensFactor]、
     * tint 换 [baseColor]。基线实例零改动，返回值是纯新对象。
     */
    fun toBarStyle(base: AbyssGlassStyle = resolveBarGlassStyle()): AbyssGlassStyle = base.copy(
        blurRadius = base.blurRadius * blurFactor,
        lensHeight = base.lensHeight * lensFactor,
        lensAmount = base.lensAmount * lensFactor,
        solidTint = baseColor,
    )
}

/**
 * N-UI-008 §4 · 深渊 HUD 底栏外观变体（M1 首发面）。
 *
 * 由 [AbyssGlassBottomBar] 的 HUD 分支委托（与 mono / cyberpunk 早退
 * 分支同构的旁路入口，组件签名与既有注入通道零改动）：
 *  - 四 tab 结构不变、触控目标不缩水（整槽位可点、`Role.Button`、
 *    `onClickLabel` 与既有底栏同构）；
 *  - 玻璃开关为开（`backdrop != null` 活源）→ 玻璃管线 + [HudGlassSpec]
 *    外观变体（低透近黑 + 更硬 blur + ×0.4 折射；§30 起 Surface 中性
 *    冷黑）；无活源 → 实底
 *    Surface，**不激活任何玻璃渲染**（AC-11 前半）；
 *  - 选中态用 `hud.cyan` 指示器，[indicatorStyle] 选项值照常消费
 *    （FROSTED = 实心青条 / CLEAR = 青描边环 —— 选项本身的值不被改写）；
 *  - 本层零 strings.xml 文案；色彩全部消费 [HudTokens] 冻结令牌。
 *
 * 合并批次：结构线三处（切角描边 / 栅格叠加 / 扫描线叠加）改随强调色
 * 线族（HUD 作用域内 colorScheme.primary）—— [HudGlassSpec] 冻结基线
 *（义眼红口径）保留为规格快照面（HudThemeTest 锚点），本层不再直接
 * 消费其三色字段，改在组合期从派生色板取线。
 */
@Composable
internal fun HudGlassBottomBar(
    hud: HudThemeContract,
    backdrop: GlassBackdrop?,
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    indicatorStyle: AbyssIndicatorStyle,
    modifier: Modifier = Modifier,
) {
    val tokens = hud.tokens
    val spec = hud.glassAppearance
    val profile = hud.resolvedMotionProfile()
    val shape = HudShapes.cutMediumShape()
    val stroke = if (profile.strokeThick) 2.dp else spec.strokeWidth
    // 合并批次：强调色线族（colorScheme.primary）接管结构线三色
    //（透明度口径与 HudGlassSpec 冻结基线同源：描边 55% 基线快照 /
    // 栅格 20%（§27 方格回归，随 HudChrome.GridLineAlpha 提浓） /
    // 扫描 4% —— 描边实发值走 HudChrome.StrokeAlpha §18 提浓口径 85%）。
    val line = MaterialTheme.colorScheme.primary
    val lineStroke = line.copy(alpha = HudChrome.StrokeAlpha)
    val lineGrid = line.copy(alpha = HudChrome.GridLineAlpha)
    val lineScan = line.copy(alpha = HudChrome.ScanLineAlpha)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            // 外观变体叠加层（§2.2「叠加」行）：栅格 + 扫描线 + 切角描边 ——
            // 静态纹理，零持续 invalidation（FULL 扫掠只在页面背景层）。
            .drawBehind {
                val gridStep = HudBarChrome.GridStep.toPx()
                var x = 0f
                while (x < size.width) {
                    drawLine(lineGrid, Offset(x, 0f), Offset(x, size.height), 1f)
                    x += gridStep
                }
                val scanStep = HudBarChrome.ScanStep.toPx()
                var y = 0f
                while (y < size.height) {
                    drawLine(lineScan, Offset(0f, y), Offset(size.width, y), 1f)
                    y += scanStep
                }
            }
            // 切角描边（线族色 @55%；HIGH_CONTRAST 档加粗至 2dp）
            .border(width = stroke, color = lineStroke, shape = shape),
    ) {
        if (backdrop != null) {
            AbyssGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                backdrop = backdrop,
                shape = shape,
                style = spec.toBarStyle(),
                m3Container = tokens.Surface,
            ) {
                HudBarSlots(tokens, items, selectedIndex, onSelect, indicatorStyle)
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = shape,
                color = tokens.Surface.copy(alpha = 0.92f),
            ) {
                HudBarSlots(tokens, items, selectedIndex, onSelect, indicatorStyle)
            }
        }
    }
}

/** 底栏 chrome 常量（单一事实源，避免散落字面量）。 */
internal object HudBarChrome {
    val BarHeight = 76.dp
    val GridStep = 9.dp
    val ScanStep = 3.dp
    val IndicatorWidth = 32.dp
    val IndicatorHeight = 2.dp
}

@Composable
private fun HudBarSlots(
    tokens: HudTokens,
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    indicatorStyle: AbyssIndicatorStyle,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(HudBarChrome.BarHeight),
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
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
                // 选中指示器：hud.cyan（FROSTED 实心条 / CLEAR 描边环 ——
                // 消费既有指示器选项值，不覆写）。
                if (indicatorStyle == AbyssIndicatorStyle.FROSTED) {
                    Box(
                        Modifier
                            .size(HudBarChrome.IndicatorWidth, HudBarChrome.IndicatorHeight)
                            .background(tokens.Cyan),
                    )
                } else {
                    Box(
                        Modifier
                            .size(HudBarChrome.IndicatorWidth, HudBarChrome.IndicatorHeight)
                            .border(1.dp, tokens.Cyan),
                    )
                }
                Spacer(Modifier.size(6.dp))
                if (item.badge != null) {
                    BadgedBox(
                        badge = {
                            Box(
                                Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) tokens.Amber else tokens.Red),
                            )
                        },
                    ) {
                        HudSlotIcon(item, selected, tokens)
                    }
                } else {
                    HudSlotIcon(item, selected, tokens)
                }
                Spacer(Modifier.size(3.dp))
                Text(
                    text = item.label,
                    color = if (selected) tokens.Cyan else tokens.TextDim,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun HudSlotIcon(
    item: AbyssNavItem,
    selected: Boolean,
    tokens: HudTokens,
) {
    Icon(
        imageVector = item.icon,
        contentDescription = item.label,
        tint = if (selected) tokens.Cyan else tokens.TextDim,
        modifier = Modifier.size(24.dp),
    )
}
