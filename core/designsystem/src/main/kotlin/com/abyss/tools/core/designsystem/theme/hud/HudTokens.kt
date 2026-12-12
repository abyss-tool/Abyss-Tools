package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.graphics.Color

/**
 * N-UI-008 §3.1 · 深渊 HUD 冻结色板（`hud.*` 独立命名空间）。
 *
 * 仅在 [LocalHudTheme] 作用域内生效 —— 本对象不消费 Material You 取色
 * 结果（动态取色开关保持用户原值，关闭 HUD 后动态取色立即按原值生效，
 * 无需恢复逻辑，§2.2）。
 *
 * 可读性硬规则（§3.1，WCAG 实测值见 [HudThemeTest]）：
 *  - 正文一律 [Text] on [Bg]（16.57:1）；[Red] **禁止**作为正文文字色叠
 *    在红底上 —— 仅用于描边 / 图标 / 强调（on Bg 5.33:1，图形档）；
 *  - [Cyan] on [Bg] 12.84:1、[Amber] on [Bg] 8.36:1（信息层 ≥4.5:1）；
 *  - [RedDim] on [Bg] 2.95:1 —— **仅装饰**（与既有暗红结构线同口径，
 *    禁承载信息）。
 *
 * 门禁对齐：tools/hud_decoration_lint.py 冻结本表与 HudDecoration.kt
 * 装饰串（三源同值纪律，与 FEAT-046 冻结色板门禁同构）。
 */
object HudTokens {
    /** `hud.bg` #0A0A0F —— 应用内全屏底（HUD 作用域内）。 */
    val Bg = Color(0xFF0A0A0F)

    /** `hud.surface` #14070B —— 卡片 / 玻璃底（HUD 作用域内）。 */
    val Surface = Color(0xFF14070B)

    /** `hud.red` #FF2B3D —— 主强调、描边、警示（图形档 5.33:1）。 */
    val Red = Color(0xFFFF2B3D)

    /** `hud.redDim` #B31E2C —— 次级红（仅装饰，禁承载信息）。 */
    val RedDim = Color(0xFFB31E2C)

    /** `hud.cyan` #00E5FF —— 进度 / 选中态 / 数据读数（12.84:1）。 */
    val Cyan = Color(0xFF00E5FF)

    /** `hud.amber` #FF8A00 —— 警示三角（8.36:1）。 */
    val Amber = Color(0xFFFF8A00)

    /** `hud.text` #F2E9EA —— 正文（暖近白，非纯白；16.57:1）。 */
    val Text = Color(0xFFF2E9EA)

    /** `hud.textDim` #9A8589 —— 次要信息（5.73:1）。 */
    val TextDim = Color(0xFF9A8589)

    /** `hud.gridLine` —— 背景栅格（hud.red @ 6%）。 */
    val GridLine = Red.copy(alpha = 0.06f)

    /** `hud.scanLine` —— 扫描线（hud.red @ 4%）。 */
    val ScanLine = Red.copy(alpha = 0.04f)

    /** `hud.stroke` —— 切角描边（hud.red @ 55%）。 */
    val Stroke = Red.copy(alpha = 0.55f)
}
