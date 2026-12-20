package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudPanelChrome
import com.abyss.tools.core.designsystem.theme.hud.hudPanelTint
import com.abyss.tools.core.designsystem.theme.hud.resolvedMotionProfile
import com.abyss.tools.core.designsystem.theme.posylaurel.LocalPosyLaurelTheme
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelColors
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelNightColors
import com.abyss.tools.core.designsystem.theme.posylaurel.posyCardShadow
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDayColors
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDimens
import com.abyss.tools.core.designsystem.theme.emberribbon.LocalEmberRibbonTheme
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideColors
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideDimens
import com.abyss.tools.core.designsystem.theme.ivorytide.IvoryTideNightColors
import com.abyss.tools.core.designsystem.theme.ivorytide.LocalIvoryTideTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.LocalTideLampTheme
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampColors
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDimens
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampNightColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelColors
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelDimens
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelBody
import com.abyss.tools.core.designsystem.theme.candywheel.LocalCandyWheelTheme
import com.abyss.tools.core.designsystem.theme.stompbox.LocalStompboxTheme
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDimens
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.stompbox.stompboxHardShadow
import com.abyss.tools.core.designsystem.theme.tufttally.LocalTuftTallyTheme
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDimens
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.tuftDropEdge

/**
 * 统一卡片容器（N-UI-002 FR-002 / §4.5 组件映射 —— 新增统一件）。
 *
 * 收敛面：各页散落的 `Box/Surface + 手写 background / padding / clip`
 * 组合 —— 颜色与形状一律走 `MaterialTheme.colorScheme` / `shapes`
 * （ARC-006 唯一入口），动效 / 交互由调用方 modifier 附加。
 *
 * 三档投影（§4.1 颜色）：
 *  - 固定深浅 / 动态取色档：容器 = [containerRole]（默认
 *    `surfaceContainerLow`），内容色 = `onSurface`（组件托管 —— 卡内
 *    `Text` 缺省即得 onSurface，与主题层 `LocalContentColor` 双保险）；
 *  - Mono 档（由 [LocalMonoTheme] 驱动，§4.1 Mono 列）：容器强制
 *    [MonoColors.Surface]（#1C1C1C，卡片底唯一值），内容色
 *    [MonoColors.On]（#FFFFFF，≥17:1）—— 即使调用方传入带色相的
 *    role，Mono 档像素也零色相（R=G=B，ARC-012 D-6）；
 *  - HUD 档（N-UI-008 M5 全局覆盖 → 合并批次：赛博朋克2077 主线，由
 *    [LocalHudTheme] 驱动；§28 视频贴近重构）：卡面 = 面板切角 +
 *    hudPanelChrome 锁定框（1dp 线族描边 + 顶缘色签）+ 随强调色预混的
 *    面板底 [hudPanelTint]（HIGH_CONTRAST 档收平为 [HudTokens.Surface] +
 *    2dp 描边），内容色 = colorScheme.onSurface（§26 三色制：白色过渡）。
 *
 * 栅格（§4.3）：内边距默认 [AbyssSpacing.Card]（16dp）、圆角默认
 * `shapes.large`（16dp —— optical roundness：外 16 − padding 16/2 ≈
 * 内 8 = `shapes.small`，嵌套层级自然成立）；信息密集组件（诊断表 /
 * 终端输出 / 指令面板）可显式传 `shape = MaterialTheme.shapes.medium`
 * 收紧圆角（≤28dp 裁决不变）。
 *
 * ARC-015 §4.3：Stompbox 档（[LocalStompboxTheme]）—— 白实底 + 3dp 墨
 * 描边 + 5dp 硬投影（`shapes.large` 在海报档阶梯下已为方角 0dp，调用方
 * 传踏板形容器时自动获得 10dp 圆角）；深色档投影翻奶油色。
 *
 * 兼容（N-UI-002 D-05 / FR-006）：全新增 API，`SectionHeader` /
 * `InfoRow` / `ListRowCard` 等既有 Composable 签名与 landmarks 字面量
 * 零改动；旧页按 PR-2 ~ PR-5 批次迁移，新页一律优先用本组件。
 */
@Composable
fun AbyssCard(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    containerRole: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentPadding: Dp = AbyssSpacing.Card,
    content: @Composable ColumnScope.() -> Unit,
) {
    val mono = LocalMonoTheme.current
    // N-UI-008 M5（全局覆盖）→ 合并批次：默认 M3 玻璃档上叠加深渊 HUD 切角
    // 卡面 —— 仅 mono 未接管时生效（渲染共存裁决：mono 优先，档位值零
    // 读写）；contentPadding 与调用方 modifier 零改动。
    val hud = LocalHudTheme.current
    val hudActive = hud != null && !mono
    // §28：卡面轮廓 = 面板切角（右上 / 左下）。
    val hudShape = HudShapes.panelShape()
    val hudThick = hud?.resolvedMotionProfile()?.strokeThick == true
    // ARC-015 §4.3：海报档卡面 —— 白实底 + 墨描边 + 硬投影（深色档投影
    // 翻奶油色，剪影在墨墙上可见）。
    val stompbox = LocalStompboxTheme.current
    val stompboxShadow = if (stompbox) {
        if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
            StompboxNightColors.HardShadow
        } else {
            StompboxColors.Ink
        }
    } else {
        Color.Transparent
    }
    // ARC-016 §4.3：毛线计数档卡面 —— 贴纸实底 + 1.5dp 深红描边 + 4dp
    // 实心投影边（深色档描边 / 投影翻奶白剪影，卡面随画布走深档 Surface
    // —— 风格卡 dark 原生给定，与 stompbox 恒白卡不同源）。
    val tuft = LocalTuftTallyTheme.current
    val tuftDarkCanvas = tuft && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tuftShadow = if (tuft) {
        if (tuftDarkCanvas) TuftTallyNightColors.Edge else TuftTallyColors.Ink
    } else {
        Color.Transparent
    }
    val tuftFill = if (tuftDarkCanvas) TuftTallyNightColors.Surface else TuftTallyColors.Surface
    // ARC-017 §4.3：花环月桂档卡面 —— 无描边白卡实底 + plum 5% / r16 / y6
    // 淡紫柔影（深色档卡面随画布走深档 Surface；零描边零边框，风格卡 §7
    //「surfaces separate by fill alone」）。
    val posy = LocalPosyLaurelTheme.current
    val posyDarkCanvas = posy && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val posyFill = if (posyDarkCanvas) PosyLaurelNightColors.Surface else PosyLaurelColors.Surface
    // ARC-018 §4.3：余烬缎带档卡面 —— 暖黑实底 + 1dp 发丝线弱档（tile 6%，
    // §2）；零投影（除琥珀主操作 / 播放盘外全系统零投影，表面靠填充 +
    // 发丝线分离；深色档卡面随画布走设计档 Surface，浅档白卡）。
    val ember = LocalEmberRibbonTheme.current
    val emberDarkCanvas = ember && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val emberFill = if (emberDarkCanvas) EmberRibbonColors.Surface else EmberRibbonDayColors.Surface
    val emberRim = if (emberDarkCanvas) EmberRibbonColors.HairlineSoft else EmberRibbonDayColors.HairlineSoft
    // ARC-019 §4.3：象牙潮汐档卡面 —— 纸面暖阶实底 + 1dp 发丝线；零投影
    //（唯一投影预算在胶囊壳，风格卡 §6 Depth 表「Level 0 = flat paper
    // = all content」；深档随画布走夜纸暖阶）。
    val ivory = LocalIvoryTideTheme.current
    val ivoryDarkCanvas = ivory && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ivoryFill = if (ivoryDarkCanvas) IvoryTideNightColors.Card else IvoryTideColors.Card
    val ivoryRim = if (ivoryDarkCanvas) IvoryTideNightColors.Hairline else IvoryTideColors.Hairline
    // ARC-020 §4.3：潮灯档卡面 —— 奶油实底 + 1.2dp 海玻璃描边；零投影
    //（描边而非高度分离器物与水，风格卡 §1；深档卡面随画布走深青面）。
    val tideLamp = LocalTideLampTheme.current
    val tideLampDarkCanvas = tideLamp && MaterialTheme.colorScheme.background.luminance() < 0.5f
    val tideLampFill = if (tideLampDarkCanvas) TideLampNightColors.Surface else TideLampColors.Surface
    val tideLampRim = if (tideLampDarkCanvas) TideLampNightColors.Outline else TideLampColors.Outline
    // ARC-021 §4.3：糖果转盘档卡面 —— 近黑窗实底 + 2dp 机身深一档框
    //（风格卡 §4「2pt body-darker frame, r18/r14」；r18/r14 双圆角在单
    // Surface 下由窗 14 + 框宽近似承载，spec §3 登记）；零投影（唯一投影
    // 在控制环 —— candyWheelRingShadow；单模设备脸明暗同值）。
    val candyWheel = LocalCandyWheelTheme.current
    val candyWheelBody = LocalCandyWheelBody.current
    Surface(
        modifier = when {
            stompbox -> modifier.stompboxHardShadow(
                shape = shape,
                offset = StompboxDimens.ShadowOffset,
                color = stompboxShadow,
            )
            tuft -> modifier.tuftDropEdge(
                shape = shape,
                offset = TuftTallyDimens.DropEdge,
                color = tuftShadow,
            )
            posy -> modifier.posyCardShadow(shape = shape)
            hudActive -> modifier.hudPanelChrome(
                shape = hudShape,
                thick = hudThick,
                line = MaterialTheme.colorScheme.primary,
            )
            else -> modifier
        },
        shape = if (hudActive) hudShape else shape,
        color = when {
            mono -> MonoColors.Surface
            stompbox -> StompboxColors.Surface
            tuft -> tuftFill
            posy -> posyFill
            ember -> emberFill
            ivory -> ivoryFill
            tideLamp -> tideLampFill
            candyWheel -> CandyWheelColors.Window
            // §28：面板底随强调色预混（HIGH_CONTRAST 档收平为冻结近黑）。
            hudActive -> if (hudThick) HudTokens.Surface else hudPanelTint()
            else -> containerRole
        },
        border = when {
            ivory -> BorderStroke(IvoryTideDimens.Hairline, ivoryRim)
            tideLamp -> BorderStroke(TideLampDimens.OutlineWidth, tideLampRim)
            candyWheel -> BorderStroke(CandyWheelDimens.WindowFrameWidth, candyWheelBody.frame)
            ember -> BorderStroke(EmberRibbonDimens.Hairline, emberRim)
            tuft -> BorderStroke(
                TuftTallyDimens.Outline,
                if (tuftDarkCanvas) TuftTallyNightColors.Edge else TuftTallyColors.Ink,
            )
            stompbox -> BorderStroke(StompboxDimens.Border, StompboxColors.Ink)
            else -> null
        },
        contentColor = when {
            mono -> MonoColors.On
            // §15 去白：HUD 正文色 = onSurface（未启用强调色随机档，
            // HudTheme wrapper 派生），暖白 token 退役。
            hudActive -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurface
        },
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}
