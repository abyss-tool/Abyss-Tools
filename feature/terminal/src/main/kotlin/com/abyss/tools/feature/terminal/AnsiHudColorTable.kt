package com.abyss.tools.feature.terminal

import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.designsystem.theme.hud.HudTokens

/**
 * N-UI-008 §2.5 · 终端页 ANSI 16 色 HUD 映射（M1 首发页）。
 *
 * 深渊 HUD 作用域内，VT 色板序号 0-15（ANSI 基本色 + 亮色族）映射到
 * `hud.*` 冻结令牌；16-255（6×6×6 立方 / 灰阶）回落 [VtPalette] 原值 ——
 * [VtKernel] 状态机与单元格矩阵零改动（AC-8：N-TERM-001 全部单测原样
 * 全绿，映射只发生在 UI 取色层）。
 *
 * 语义保真映射（红 = 错误 / 绿 = 成功 / 黄 = 告警 的 CLI 惯例不丢档）：
 *
 * | ANSI | 名 | hud 令牌 |
 * |---|---|---|
 * | 0 / 8 | 黑 / 亮黑 | Bg / TextDim |
 * | 1 / 9 | 红 / 亮红 | Red / Red |
 * | 2 / 10 | 绿 / 亮绿 | Cyan / Cyan（成功语义 → 数据青） |
 * | 3 / 11 | 黄 / 亮黄 | Amber / Amber |
 * | 4 / 12 | 蓝 / 亮蓝 | TextDim / TextDim（信息语义 → 次级信息） |
 * | 5 / 13 | 品红 / 亮品红 | RedDim / RedDim |
 * | 6 / 14 | 青 / 亮青 | Cyan / Cyan |
 * | 7 / 15 | 白 / 亮白 | 字色入参（§15：未启用强调色随机档，白退役） |
 *
 * hud 三色战术色板（红 / 青 / 琥珀）与 CLI 语义档位（错误 / 成功 / 告警）
 * 一一对应；HUD 关闭时本表不被调用（TerminalScreen 走原 vtColor 路径，
 * 默认路径与基线逐字节一致，AC-1）。
 */
object AnsiHudColorTable {

    /**
     * 基本色 + 亮色族（0-15）→ hud 令牌；其余序号回落 [VtPalette] 原值。
     *
     * §15 去白：白色槽位（7 / 15）改经 [text] 入参下发 —— 调用方
     *（TerminalScreen，HUD 作用域）注入 colorScheme.onSurface
     *（未启用强调色随机档）；本表保持纯函数（零 Compose 依赖）。
     */
    fun color(paletteIndex: Int, tokens: HudTokens, text: Color): Color = when (paletteIndex) {
        0 -> tokens.Bg
        1, 9 -> tokens.Red
        2, 10, 6, 14 -> tokens.Cyan
        3, 11 -> tokens.Amber
        4, 12, 8 -> tokens.TextDim
        5, 13 -> tokens.RedDim
        7, 15 -> text
        else -> VtPalette.rgb(paletteIndex).let { rgb -> Color(rgb[0], rgb[1], rgb[2]) }
    }
}
