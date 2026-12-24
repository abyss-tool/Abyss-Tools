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
 * 可读性硬规则（§3.1 → §15 修订 → §16 红艳修订 → §26 三色制修订 →
 * **§30 高对比霓虹重构**，WCAG 实测值见 [HudThemeTest]）：
 *  - **正文色 = [White] 白色过渡**（§26 三色制：用户指令「每个颜色
 *   主题只允许保留三个颜色，一个主色调，一个副色调，再加一个白色
 *   过度」—— 暖白正文由纯白 token 回归承载，经 hudColorScheme `on*`
 *   文字族下发；三强调色 swatch 仍为信息层线色，on Bg 5.16 / 13.14 /
 *   16.73:1，全部 ≥4.5:1）；
 *  - [Red] **禁止**作为正文文字色叠在红底上 —— 仅用于描边 / 图标 / 强调
 *   （on Bg 5.16:1，图形档）；
 *  - [Cyan] on [Bg] 13.14:1、[Amber] on [Bg] 8.56:1（信息层 ≥4.5:1）；
 *  - [RedDim] on [Bg] 4.15:1 —— **仅装饰**（与既有暗红结构线同口径，
 *    禁承载信息；装饰档 <4.5:1）。
 *
 * §16 红艳修订（用户指令「让红色部分更加鲜艳，现在有点糊」）：
 *  - [Red] #FF2B3D → #FF0A3C（去绿相泥感，纯霓虹红）；
 *  - [RedDim] #B31E2C → #E01238；
 *  - [Stroke] 描边 alpha 55% → 95%（暗底上 55% 混色发糊的根因）。
 *
 * §30 高对比霓虹重构（2026-12-24 用户指令「高对比、硬朗几何、霓虹实色、
 * 扫描线/故障切角」—— 赛博主题视觉全面重构批次）：
 *  - **骨架再压暗**：[Bg] #0A0A0F → #06060B、[Surface] #14070B →
 *    #0C080E —— 近黑基底整体下沉一档；[Surface] 由暖红相（R 0x14 主导）
 *    换**中性冷黑**（三档强调色共用骨架，暖红面在霓虹青 / 荧光黄档下
 *    色相失谐的根因修正），且比旧面更暗：Red on Surface 5.03 → 5.07:1、
 *    White on Surface 16.1 → 19.87:1；
 *  - **次要信息高对比**：[TextDim] #9A8589（暖灰，5.73:1 on Bg）→
 *    #A9B4C0（冷中性灰）—— on Bg **9.61:1**（+68%）、on Surface
 *    9.44:1；§28「TextDim on 面板底 ≥4.5」成为面板预混比例
 *    （[HudLineFamily]）整体上调的结构性余量；
 *  - **霓虹实色**：[Stroke] 描边 95% → **100% 实色**（零 alpha 雾感）；
 *    [ScanLine] 扫描线 4% → **7%**（旧值近黑底上不可感，CRT 纹理回归
 *    可见档）—— 配套 [HudChrome] / [HudBackdropChrome] 同批提浓，
 *    详见各文件 §30 注记。
 *
 * 门禁对齐：tools/hud_decoration_lint.py 冻结本表与 HudDecoration.kt
 * 装饰串（三源同值纪律，与 FEAT-046 冻结色板门禁同构）；
 * tools/check_hud_accent_gate.py [S1] 镜像本表 hex、[S2] 镜像对比度
 * 红线（§30 起 TextDim on Bg / Surface 红线由 4.5 收紧至 **7.0** ——
 * 高对比次要信息层一经落库即钉死，回降即红）。
 */
object HudTokens {
    /** `hud.bg` #06060B —— 应用内全屏底（HUD 作用域内）。§30：#0A0A0F 再压暗，
     *  Red on Bg 5.04 → 5.16:1、Cyan 12.84 → 13.14:1、White ≈20:1。 */
    val Bg = Color(0xFF06060B)

    /**
     * `hud.surface` #0C080E —— 卡片 / 玻璃底（HUD 作用域内）。
     *
     * §30：暖红相 #14070B（R 0x14 主导）→ **中性冷黑** —— 三档强调色
     * 共用骨架，暖红面在霓虹青 / 荧光黄档下色相失谐；同时整体更暗：
     * Red on Surface 5.03 → 5.07:1、TextDim 5.72 → 9.44:1、
     * White 16.1 → 19.87:1（信息层全绿）。
     */
    val Surface = Color(0xFF0C080E)

    /** `hud.red` #FF0A3C —— 主强调、描边、警示（§16 纯霓虹红，§30 基座
     *  压暗后 on Bg 5.16:1，图形档）。 */
    val Red = Color(0xFFFF0A3C)

    /** `hud.redDim` #E01238 —— 次级红（仅装饰，禁承载信息；§16 提纯提亮，
     *  §30 基座压暗后 on Bg 4.15:1，仍处装饰档 <4.5:1）。 */
    val RedDim = Color(0xFFE01238)

    /** `hud.cyan` #00E5FF —— 进度 / 选中态 / 数据读数（§30 后 on Bg 13.14:1）。 */
    val Cyan = Color(0xFF00E5FF)

    /**
     * `hud.green` #2BFF9B —— 成功 / 已开启语义（§30 后 on Bg 15.29:1）。
     *
     * 仅由 `ChipTone.OK` 消费，不参与「义眼红 / 霓虹青 / 荧光黄」强调色
     * 轮换；避免 HUD 红族线色把成功态误读成警告/危险。
     */
    val Green = Color(0xFF2BFF9B)

    /** `hud.amber` #FF8A00 —— 警示三角（§30 后 on Bg 8.56:1）。 */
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
     * §30 后 on Bg 20.22:1 / on Surface 19.87:1。
     */
    val White = Color(0xFFFFFFFF)

    /**
     * `hud.text` 暖白正文 —— §15 曾随去白裁决退役，§26 三色制起由
     * 本表 [White] 纯白承接（每主题第三色 = 白色过渡）。
     */

    /**
     * `hud.textDim` #A9B4C0 —— 次要信息（§30 后 on Bg **9.61:1** /
     * on Surface 9.44:1，信息层；冷中性灰，不属主题色）。
     *
     * §30 高对比重构：#9A8589（暖灰 5.73:1）→ #A9B4C0（冷中性）——
     * 次要信息对比度 +68%；暖相灰在青 / 黄档下同样色相失谐，冷中性
     * 与 [Surface] 同口径换相。本 token 是 §28 面板预混比例（§30 起
     * PanelFillFraction 0.11 → 0.18 等）整体上调的对比度余量来源。
     */
    val TextDim = Color(0xFFA9B4C0)

    /** `hud.gridLine` —— 背景栅格（hud.red @ 20%；§27 方格回归：6% 近黑
     *  底不可见 → 提浓可感，与 HudChrome.GridLineAlpha 同口径；§30 基座
     *  压暗后同一 20% 在更黑底上读感更硬，维持不动）。 */
    val GridLine = Red.copy(alpha = 0.20f)

    /** `hud.scanLine` —— 扫描线（hud.red @ **7%**；§30：4% 近黑底不可感 →
     *  CRT 纹理回归可见档，与 HudChrome.ScanLineAlpha 同口径）。 */
    val ScanLine = Red.copy(alpha = 0.07f)

    /** `hud.stroke` —— 切角描边（hud.red @ **100% 实色**；§16 红艳 55% → 95%
     *  后，§30 霓虹实色批次再进一档：零 alpha 雾感，冻结红族描边与
     *  [HudChrome.StrokeAlpha]（强调色线族口径）双双到顶 1.0）。 */
    val Stroke = Red.copy(alpha = 1.00f)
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
