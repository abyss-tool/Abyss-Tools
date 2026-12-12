package com.abyss.tools.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * ═══════════════════════════════════════════════════════════════════
 *  夜之城 HUD 皮肤 token 层（FEAT-046，v0.12.29 M1）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 设计裁决（FEAT-046 §3，三张参考图屏幕区域取像素统计后的冻结取值）：
 *  - 这不是换主题档，是 [ARC-014] 赛博档**内**的皮肤档（[CyberpunkSkin.NCITY_HUD]）
 *    —— mono / cyberpunk 互斥裁决、三强调色子档、Rajdhani / 切角阶梯
 *    全部零改动零降级；VIDEO_NEON（默认）= 与 v0.12.27 基线零差异；
 *  - 语汇 = 近黑底 + **暗红结构线为主** + 亮红描边 + 极少量青焦点 +
 *    切角 / 编号分区 / 警告标签（「像单色界面」的数学定义）；
 *  - 面积纪律（FEAT-046 §5 D1 硬验收项）：近黑背景 ≥45%；
 *    [AccentCyan] 全屏 ≤3%；[LineBright] ≤1%；其余由 Bg / Surface /
 *    LineDim / Line 承担；
 *  - **正文对比度红线**：正文恒 [TextPrimary]（on Bg 实测 15.27:1 AAA），
 *    暗红只用于非文本结构线；[LineDim] 1.83:1 / [TextGhost] 类装饰色
 *    **禁止承载信息**（与 [CyberpunkColors.Outline] 同款纪律）。
 *
 * 全部 token 定义在 core:designsystem（token 定义层，`ui_token_lint`
 * 豁免面），业务页继续走 colorScheme 语义 role，零硬编码（ARC-006
 * FR-002 纪律不变）。**本文件只放色值**：冻结色板由
 * `tools/check_nightcity_similarity.py`（local_gate 第 19 步）逐 hex
 * 断言，漂移即 CI 红；主题装配见 [Theme.kt]（皮肤分发仅嵌套在
 * cyberpunk 分支内，关闭态零漂移）。
 */
object NightCityColors {
    /** 近黑主底（不可被壁染；背景占比 ≥45% 硬验收项）。 */
    val Bg = Color(0xFF080405)

    /** 面板底（= role surface）。 */
    val Surface = Color(0xFF14090C)

    /** 次级面板 / 列表按压（= role surfaceVariant）。 */
    val SurfaceAlt = Color(0xFF1E0C10)

    /** 结构暗红线（分隔 / 边框 / 条码；1.83:1 —— 仅装饰层，禁止承载信息）。 */
    val LineDim = Color(0xFF6E1F24)

    /** 主描边 / 标题 / 图标（= role primary；3.93:1 on Bg —— 图形与大字 ≥3:1 档）。 */
    val Line = Color(0xFFC8363C)

    /** 1px 高亮 / DANGER 点 / 焦点环（6.16:1 on Bg；全屏面积 ≤1%）。 */
    val LineBright = Color(0xFFFF4A4F)

    /** 选中态 / 进度 / 焦点青（= role secondary；6.98:1 on Bg；全屏面积 ≤3%）。 */
    val AccentCyan = Color(0xFF25A6B4)

    /** 青色弱化（容器预混基色）。 */
    val AccentCyanDim = Color(0xFF2D7B86)

    /** 暖白正文（15.27:1 AAA on Bg；14.64:1 on Surface —— 正文恒用此色）。 */
    val TextPrimary = Color(0xFFF0DAD8)

    /** 次要文字 / 微码（4.81:1 on SurfaceAlt，AA）。 */
    val TextSecondary = Color(0xFFA87373)

    /** 装饰乱码（不进无障碍树、不承载语义、不可交互）。 */
    val TextGhost = Color(0xFF5A3033)

    /** 告警琥珀（8.75:1 on Bg；仅 ZONE : DANGER 三角与告警条）。 */
    val WarnAmber = Color(0xFFD8A03A)
}

/**
 * FEAT-046 §3 · 夜之城 HUD 皮肤 role 映射（仅 [CyberpunkSkin.NCITY_HUD] 消费）。
 *
 * 关键映射裁决（同 [cyberpunkColorSchemeOf] 结构，语义不变）：
 *  - primary = [NightCityColors.Line]（主操作红描边 / 图标 / 开关），
 *    onPrimary = Bg —— Hero 实心按钮为红底近黑字（3.93:1，图形与大字
 *    AA ≥3:1 红线内；**正文不落此组合**，正文恒 [NightCityColors.TextPrimary]，
 *    FEAT-046 §3 无障碍红线）；
 *  - `*Container` 家族 = 对应强调色 @12% 预混 Surface 的等价实底（「1px
 *    描边 + 低透明度同色填充」的不透明预合成形态），`on*Container` =
 *    对应亮色（primaryContainer 上 [NightCityColors.LineBright] 5.42:1 /
 *    secondaryContainer 上 [NightCityColors.AccentCyan] 5.89:1 /
 *    tertiaryContainer 上 [NightCityColors.WarnAmber] 7.08:1 —— 全部
 *    AA+，容器近黑、亮色上文字）；
 *  - error = [NightCityColors.LineBright]（6.16:1 on Bg，沿用 ARC-014
 *    「官方红 4.42:1 不达信息层 4.5:1 红线 → 提亮档」裁决同源）；
 *  - outline = [NightCityColors.LineDim]（1.83:1 —— 仅结构线装饰层，
 *    **禁止承载信息**）；outlineVariant = 近黑 Track（1.09:1，同纪律）；
 *  - surfaceContainer 阶梯：Lowest=Bg → Low=#0E070A → Container=Surface →
 *    High=SurfaceAlt → Highest=Track，明度只用于分层，不用于表意。
 */
internal fun nightCityColorScheme(): ColorScheme = darkColorScheme(
    primary = NightCityColors.Line,
    onPrimary = NightCityColors.Bg,
    primaryContainer = Color(0xFF2A0E12),
    onPrimaryContainer = NightCityColors.LineBright,
    inversePrimary = Color(0xFF4A1215),
    secondary = NightCityColors.AccentCyan,
    onSecondary = NightCityColors.Bg,
    secondaryContainer = Color(0xFF161C20),
    onSecondaryContainer = NightCityColors.AccentCyan,
    tertiary = NightCityColors.WarnAmber,
    onTertiary = NightCityColors.Bg,
    tertiaryContainer = Color(0xFF2C1B12),
    onTertiaryContainer = NightCityColors.WarnAmber,
    background = NightCityColors.Bg,
    onBackground = NightCityColors.TextPrimary,
    surface = NightCityColors.Surface,
    onSurface = NightCityColors.TextPrimary,
    surfaceVariant = NightCityColors.SurfaceAlt,
    onSurfaceVariant = NightCityColors.TextSecondary,
    surfaceTint = NightCityColors.Line,
    inverseSurface = NightCityColors.TextPrimary,
    inverseOnSurface = NightCityColors.Bg,
    error = NightCityColors.LineBright,
    onError = NightCityColors.Bg,
    errorContainer = Color(0xFF2A0E12),
    onErrorContainer = NightCityColors.LineBright,
    outline = NightCityColors.LineDim,
    outlineVariant = Color(0xFF2A0F11),
    scrim = Color(0x99000000),
    surfaceContainerLowest = NightCityColors.Bg,
    surfaceContainerLow = Color(0xFF0E070A),
    surfaceContainer = NightCityColors.Surface,
    surfaceContainerHigh = NightCityColors.SurfaceAlt,
    surfaceContainerHighest = Color(0xFF2A0F11),
)
