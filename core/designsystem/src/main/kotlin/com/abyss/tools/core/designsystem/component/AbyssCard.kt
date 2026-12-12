package com.abyss.tools.core.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.abyss.tools.core.designsystem.theme.AbyssSpacing
import com.abyss.tools.core.designsystem.theme.LocalCyberpunkTheme
import com.abyss.tools.core.designsystem.theme.LocalMonoTheme
import com.abyss.tools.core.designsystem.theme.MonoColors
import com.abyss.tools.core.designsystem.theme.hud.HudShapes
import com.abyss.tools.core.designsystem.theme.hud.HudTokens
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import com.abyss.tools.core.designsystem.theme.hud.hudPanelChrome
import com.abyss.tools.core.designsystem.theme.hud.resolvedMotionProfile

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
 *  - 赛博档（ARC-014 M3 D-14 → M4 无框色块批次，由 [LocalCyberpunkTheme]
 *    驱动）：卡面 = **surfaceContainerHighest 实色块底座**（用户指令
 *    v0.12.37「取消所有边框，原边框内用符合整体风格的色块填充」—— M3 的
 *    1dp 强调色描边退役，模块化方格改由色块底座承载，随强调色族整档换
 *    装；调用方传入的近黑 containerRole 与色块底座同亮度带，覆写无视觉
 *    断崖），描边不承载信息，关闭态零差异。
 *
 * 栅格（§4.3）：内边距默认 [AbyssSpacing.Card]（16dp）、圆角默认
 * `shapes.large`（16dp —— optical roundness：外 16 − padding 16/2 ≈
 * 内 8 = `shapes.small`，嵌套层级自然成立）；信息密集组件（诊断表 /
 * 终端输出 / 指令面板）可显式传 `shape = MaterialTheme.shapes.medium`
 * 收紧圆角（≤28dp 裁决不变）。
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
    // ARC-014 M3 D-14 → FEAT-046 M4（v0.12.37 · 无框色块批次）：赛博档卡
    // 面改实色块底座（surfaceContainerHighest，描边退役 —— 用户指令「取消
    // 所有边框，原边框内用符合整体风格的色块填充」；Mono 与默认档保持无
    // 描边现状，零回归）。
    val cyber = LocalCyberpunkTheme.current
    // N-UI-008 M5（全局覆盖）：默认 M3 玻璃档上叠加深渊 HUD 切角卡面 ——
    // 仅在 mono / cyber 均未接管时生效（渲染共存裁决：既有档位优先，
    // 档位值本身零读写）；contentPadding 与调用方 modifier 零改动。
    val hud = LocalHudTheme.current
    val hudActive = hud != null && !mono && !cyber
    val hudShape = HudShapes.cutMediumShape()
    val hudThick = hud?.resolvedMotionProfile()?.strokeThick == true
    Surface(
        modifier = if (hudActive) {
            modifier.hudPanelChrome(shape = hudShape, thick = hudThick)
        } else {
            modifier
        },
        shape = if (hudActive) hudShape else shape,
        color = when {
            mono -> MonoColors.Surface
            cyber -> MaterialTheme.colorScheme.surfaceContainerHighest
            hudActive -> HudTokens.Surface
            else -> containerRole
        },
        contentColor = when {
            mono -> MonoColors.On
            hudActive -> HudTokens.Text
            else -> MaterialTheme.colorScheme.onSurface
        },
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}
