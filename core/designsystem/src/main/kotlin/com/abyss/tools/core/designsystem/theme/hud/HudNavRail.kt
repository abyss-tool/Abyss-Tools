package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.glass.AbyssNavItem
import java.util.Locale

/**
 * N-UI-008 §14 · 赛博布局批次 —— 右舷舰轨（开启态整体布局的导航轨，
 * §15 修订：用户指令「把导航栏移到右边」）。
 *
 * 用户裁决（2026-12-13）：「我允许你更改应用整体布局，不过仅限于
 * 赛博朋克2077开启时。不开启时还是原来那样」—— 开启态（`LocalHudTheme`
 * 作用域内）导航从底部玻璃栏迁至右侧全高舰轨（编号槽位语汇），全宽度
 * 统一（不再按 compactWidth 派发 NavigationSuiteScaffold / 底栏双形态）；
 * 关闭态本组件**不被组合**（AbyssRoot 布局派发分支之外，AC-1 零漂移）。
 *
 * 隔离纪律（§13.5 红线延续）：
 *  - 消费面唯一：App 壳 `AbyssRoot` 的 `LocalHudTheme.current != null`
 *    布局分支；分页桥壳（编译期关闭的灰度路径）不在本批次覆盖面；
 *  - 槽位为**真实导航控件**（整槽可点、`Role.Button`、`onClickLabel`
 *    与既有底栏同构口径）—— 与 HudOverlay 纯装饰层的语义清空红线分层：
 *    编号微码 / 底部节点标识为战术装饰，`clearAndSetSemantics { }` 不进
 *    无障碍树；图标 contentDescription 与标签承载可朗读语义；
 *  - 色彩全部消费 [HudTokens] 冻结令牌 + HUD 作用域 colorScheme 结构线
 *    （选中态语汇与 [HudGlassBottomBar] 槽位同源：选中 cyan / 未选
 *    textDim / 结构框随强调色线族换装）；零 strings.xml 文案。
 */
@Composable
fun HudGlassNavRail(
    items: List<AbyssNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val hud = LocalHudTheme.current ?: return
    val tokens = hud.tokens
    val profile = hud.resolvedMotionProfile()
    // 结构线 = 强调色线族（HUD 作用域 colorScheme.primary，随
    // CyberpunkAccent 整档换装 + 420ms 过渡；透明度口径 HudChrome 冻结）。
    val line = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(if (expanded) HudRailChrome.RailWidthExpanded else HudRailChrome.RailWidthCompact)
            .drawBehind {
                // 舰轨结构底：深红黑（与 HudGlassBottomBar 无活源档同口径）
                drawRect(color = tokens.Surface.copy(alpha = HudRailChrome.RailSurfaceAlpha))
                // 左缘发丝线：舰轨 / 内容舱的结构分界（§15 右舷 —— 分界在
                // 左缘；强调色线族 @55%）
                val hairline = HudChrome.StrokeWidth.toPx()
                drawRect(
                    color = line.copy(alpha = HudChrome.StrokeAlpha),
                    topLeft = Offset(0f, 0f),
                    size = Size(hairline, size.height),
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = HudRailChrome.RailPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 让位 HudOverlay 顶部簇（微码两行 + 3dp 粗横带，含余量）
            Spacer(Modifier.height(HudRailChrome.TopClearance))
            HudHexRadar()
            Spacer(Modifier.height(HudRailChrome.RadarGap))
            items.forEachIndexed { index, item ->
                if (index > 0) Spacer(Modifier.height(HudRailChrome.SlotSpacing))
                HudRailSlot(
                    tokens = tokens,
                    line = line,
                    thick = profile.strokeThick,
                    number = hudSlotNumber(index),
                    item = item,
                    selected = index == selectedIndex,
                    expanded = expanded,
                    onSelect = { onSelect(index) },
                )
            }
            Spacer(Modifier.weight(1f))
            // §17 底部点阵数据流带（参考图「点阵分隔带」语汇；纯装饰，
            // 随强调色线族换装；不进无障碍树）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HudChrome.DotSize)
                    .hudDotStrip(line.copy(alpha = HudChrome.DotAlpha)),
            )
            Spacer(Modifier.height(HudRailChrome.NodeGap))
            // 底部节点标识（战术装饰：不进无障碍树、零 strings.xml）
            Text(
                text = HudDecor.NODE,
                style = hudMonoStyle(HudMono.Micro),
                color = tokens.TextDim,
                modifier = Modifier.clearAndSetSemantics { },
            )
        }
    }
}

/**
 * 舰轨槽位：编号 + 图标（compact）/ 编号 + 图标 + 标签（expanded）。
 *
 * 触控目标 56dp 高 × 轨宽（≥64dp，M3 最低触控线之上）；选中态 =
 * 强调色实色块底座 + 切角描边 + 四角角标（[hudPanelChrome]，FEAT-046
 * M4「实色块底座」语汇延续）+ §17 左舷方向标（指向内容舱的实心
 * 三角，纯装饰绘制层零语义），编号 / 图标 / 标签 cyan（与既有 HUD 底栏
 * 槽位同源口径）。
 */
@Composable
private fun HudRailSlot(
    tokens: HudTokens,
    line: Color,
    thick: Boolean,
    number: String,
    item: AbyssNavItem,
    selected: Boolean,
    expanded: Boolean,
    onSelect: () -> Unit,
) {
    val shape = HudShapes.cutSmallShape()
    val contentColor = if (selected) tokens.Cyan else tokens.TextDim
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(HudRailChrome.SlotHeight)
            .let { m -> if (selected) m.clip(shape).background(line.copy(alpha = HudRailChrome.SelectedFillAlpha)) else m }
            // §17 选中态左舷方向标：指向内容舱的实心三角（确定性顶点；
            // 绘制层零语义 —— 槽位朗读语义由图标 contentDescription 承载）
            .drawBehind {
                if (selected) {
                    val cy = size.height / 2f
                    drawHudDirectionMarker(line, Offset(0f, cy), HudRailChrome.MarkerArm.toPx())
                }
            }
            .hudPanelChrome(shape = shape, thick = thick, line = line)
            .clickable(
                onClickLabel = "切换到${item.label}",
                role = Role.Button,
            ) { onSelect() },
    ) {
        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = HudRailChrome.SlotExpandedPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HudRailNumber(number, contentColor)
                Spacer(Modifier.width(HudRailChrome.SlotExpandedPadding))
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(HudRailChrome.SlotExpandedPadding))
                Text(
                    text = item.label,
                    color = contentColor,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                HudRailNumber(number, contentColor)
                Spacer(Modifier.height(2.dp))
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** 槽位编号（等宽 micro 档；战术装饰 —— 不进无障碍树）。 */
@Composable
private fun HudRailNumber(number: String, color: Color) {
    Text(
        text = number,
        style = hudMonoStyle(HudMono.Micro),
        color = color,
        modifier = Modifier.clearAndSetSemantics { },
    )
}

/**
 * 舰轨槽位编号（纯函数，JVM 单测锚点）。
 *
 * fail-closed：负索引（含详情页 tabIndex = -1 语义）回落 "00" ——
 * 与 `CyberpunkAccent.parse` / `HudMotion.parse` 同构的拒绝猜测裁决。
 */
fun hudSlotNumber(index: Int): String =
    if (index < 0) "00" else String.format(Locale.ROOT, "%02d", index + 1)

/**
 * §17 选中槽方向标：自左缘中点向右展开的实心三角（指向内容舱）。
 *
 * 确定性顶点（无运行期随机）：`(0, cy) → (arm, cy-arm) → (arm, cy+arm)`
 * —— 与 HudShapes.hexagonVertices 同构的纯几何绘制。
 */
private fun DrawScope.drawHudDirectionMarker(color: Color, apex: Offset, arm: Float) {
    val path = Path().apply {
        moveTo(apex.x, apex.y)
        lineTo(apex.x + arm, apex.y - arm)
        lineTo(apex.x + arm, apex.y + arm)
        close()
    }
    drawPath(path, color = color.copy(alpha = HudRailChrome.MarkerAlpha))
}

/** 舰轨 chrome 常量（单一事实源，避免散落字面量；与 HudBarChrome 同构）。 */
internal object HudRailChrome {
    /** compact 轨宽（编号 + 图标纵排；M3 rail 触控线之上）。 */
    val RailWidthCompact = 64.dp

    /** expanded（≥600dp）轨宽（编号 + 图标 + 标签横排）。 */
    val RailWidthExpanded = 168.dp

    /** 槽高（触控目标；4 槽 + 间距纵向占位预算）。 */
    val SlotHeight = 56.dp

    /** 槽位纵排间距。 */
    val SlotSpacing = 6.dp

    /** 舰轨内容水平内距。 */
    val RailPadding = 8.dp

    /** expanded 槽内横排元素间距。 */
    val SlotExpandedPadding = 8.dp

    /** 顶部让位高度（HudOverlay 顶部簇：微码两行 + 4dp + 3dp 粗横带
     *  + 2dp + 3dp 点阵带，含余量）。 */
    val TopClearance = 48.dp

    /** 雷达盘与槽位簇间距。 */
    val RadarGap = 24.dp

    /** 舰轨结构底 alpha（= HudGlassBottomBar 无活源档同口径 92%）。 */
    const val RailSurfaceAlpha = 0.92f

    /** 选中槽实色块底座 alpha（FEAT-046 M4 实色块语汇延续）。 */
    const val SelectedFillAlpha = 0.12f

    /** §17 选中槽方向标臂长（实心三角半高，指向内容舱）。 */
    val MarkerArm = 5.dp

    /** §17 选中槽方向标 alpha（强调色线族口径）。 */
    const val MarkerAlpha = 0.9f

    /** §17 底部点阵带与节点标识间距。 */
    val NodeGap = 8.dp
}
