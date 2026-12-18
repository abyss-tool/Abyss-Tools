package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * N-UI-008 §3.1 · 深渊 HUD 冻结色板（`hud.*` 独立命名空间）。
 *
 * 仅在 [LocalHudTheme] 作用域内生效 —— 本对象不消费 Material You 取色
 * 结果（动态取色开关保持用户原值，关闭 HUD 后动态取色立即按原值生效，
 * 无需恢复逻辑，§2.2）。
 *
 * 可读性硬规则（§3.1 → §15 修订 → §16 红艳修订 → §26 三色制修订，
 * WCAG 实测值见 [HudThemeTest]）：
 *  - **正文色 = [White] 白色过渡**（§26 三色制：用户指令「每个颜色
 *   主题只允许保留三个颜色，一个主色调，一个副色调，再加一个白色
 *   过度」—— §15「不允许出现白色」的去白裁决随本批次整体退役，
 *   暖白正文由纯白 token 回归承载，经 hudColorScheme `on*` 文字族
 *   下发；三强调色 swatch 仍为信息层线色，on Bg 5.04 / 12.84 /
 *   16.34:1，全部 ≥4.5:1）；
 *  - [Red] **禁止**作为正文文字色叠在红底上 —— 仅用于描边 / 图标 / 强调
 *   （on Bg 5.04:1，图形档）；
 *  - [Cyan] on [Bg] 12.84:1、[Amber] on [Bg] 8.36:1（信息层 ≥4.5:1）；
 *  - [RedDim] on [Bg] 4.06:1 —— **仅装饰**（与既有暗红结构线同口径，
 *    禁承载信息；§16 提纯提亮后仍处装饰档 <4.5:1）。
 *
 * §16 红艳修订（用户指令「让红色部分更加鲜艳，现在有点糊」）：
 *  - [Red] #FF2B3D → #FF0A3C（去绿相泥感，纯霓虹红）；
 *  - [RedDim] #B31E2C → #E01238；
 *  - [Stroke] 描边 alpha 55% → 95%（暗底上 55% 混色发糊的根因）。
 *
 * 门禁对齐：tools/hud_decoration_lint.py 冻结本表与 HudDecoration.kt
 * 装饰串（三源同值纪律，与 FEAT-046 冻结色板门禁同构）。
 */
object HudTokens {
    /** `hud.bg` #0A0A0F —— 应用内全屏底（HUD 作用域内）。 */
    val Bg = Color(0xFF0A0A0F)

    /** `hud.surface` #14070B —— 卡片 / 玻璃底（HUD 作用域内）。 */
    val Surface = Color(0xFF14070B)

    /** `hud.red` #FF0A3C —— 主强调、描边、警示（§16 纯霓虹红，图形档 5.04:1）。 */
    val Red = Color(0xFFFF0A3C)

    /** `hud.redDim` #E01238 —— 次级红（仅装饰，禁承载信息；§16 提纯提亮 4.06:1）。 */
    val RedDim = Color(0xFFE01238)

    /** `hud.cyan` #00E5FF —— 进度 / 选中态 / 数据读数（12.84:1）。 */
    val Cyan = Color(0xFF00E5FF)

    /**
     * `hud.green` #2BFF9B —— 成功 / 已开启语义（14.9:1 on Bg）。
     *
     * 仅由 `ChipTone.OK` 消费，不参与「义眼红 / 霓虹青 / 荧光黄」强调色
     * 轮换；避免 HUD 红族线色把成功态误读成警告/危险。
     */
    val Green = Color(0xFF2BFF9B)

    /** `hud.amber` #FF8A00 —— 警示三角（8.36:1）。 */
    val Amber = Color(0xFFFF8A00)

    /** `hud.magenta` #FF2D95 —— 危险 / 错误语义（仅 ChipTone.ERROR 消费）。 */
    val Magenta = Color(0xFFFF2D95)

    /** `hud.violet` #B99CFF —— 超高档语义（仅 ChipTone.ULTRA 消费）。 */
    val Violet = Color(0xFFB99CFF)

    /**
     * `hud.white` #FFFFFF —— §26 三色制「白色过渡」：HUD 作用域全部
     * 正文 role（onBackground / onSurface / on*Container 文字族）与
     * 主副线色间的过渡承载。每主题第三色（主色调 + 副色调 + 白色），
     * 三档共用同一纯白（§15 随机字色裁决随本批次退役删除）。
     */
    val White = Color(0xFFFFFFFF)

    /**
     * `hud.text` 暖白正文 —— §15 曾随去白裁决退役，§26 三色制起由
     * 本表 [White] 纯白承接（每主题第三色 = 白色过渡）。
     */

    /** `hud.textDim` #9A8589 —— 次要信息（5.73:1；骨架中性灰，不属主题色）。 */
    val TextDim = Color(0xFF9A8589)

    /** `hud.gridLine` —— 背景栅格（hud.red @ 20%；§27 方格回归：6% 近黑
     *  底不可见 → 提浓可感，与 HudChrome.GridLineAlpha 同口径）。 */
    val GridLine = Red.copy(alpha = 0.20f)

    /** `hud.scanLine` —— 扫描线（hud.red @ 4%）。 */
    val ScanLine = Red.copy(alpha = 0.04f)

    /** `hud.stroke` —— 切角描边（hud.red @ 95%；§16 红艳：55% → 95%，
     *  暗底混色发糊根因修正 —— 仅冻结红族描边，强调色线族 chrome 仍走
     *  [HudChrome.StrokeAlpha] 55% 口径）。 */
    val Stroke = Red.copy(alpha = 0.95f)
}

/**
 * N-UI-008 §3.3 · HUD 等宽三层字阶（冻结档位值）。
 *
 * **不注册进 `Typography`**（§3.3：十五级 M3 字阶一个不动）—— 档位值由
 * [hudMonoStyle] 以 M3 `labelSmall` 为基座组装（等宽字族 + 档位字号），
 * 消费面在 HUD 作用域内取用；micro 档先行落库（M0），label / readout 随
 * M2 组件批次补全（规格 §3.3 原文）。冻结口径与 HudThemeTest 三档断言
 * 同源（改档位值必须同批改测试）。
 */
object HudMono {

    /** micro 9sp —— 装饰微码层（§2.3 治理：不进 strings.xml / 不参与朗读）。 */
    val Micro = 9.sp

    /** label 11sp —— HUD 标签 / 状态行（M2 批次）。 */
    val Label = 11.sp

    /** readout 14sp —— HUD 数据读数（M2 批次）。 */
    val Readout = 14.sp
}
