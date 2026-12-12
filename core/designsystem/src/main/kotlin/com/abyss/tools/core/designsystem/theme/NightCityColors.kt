package com.abyss.tools.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * ═══════════════════════════════════════════════════════════════════
 *  夜之城 HUD 主题 token 层（FEAT-046，v0.12.29 M1 → v0.12.33 合并批次）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 设计裁决（FEAT-046 §3，三张参考图屏幕区域取像素统计后的冻结取值）：
 *  - v0.12.33 合并批次：霓虹夜城与夜之城 HUD 皮肤合并 —— 本色板升格为
 *    赛博朋克2077档（[ARC-014]）唯一主题色板，强调色三选（义眼红 /
 *    霓虹青 / 荧光黄）换线族、近黑骨架冻结共享（见 [NightCityCyan] /
 *    [NightCityYellow]）；mono / cyberpunk 互斥裁决、Rajdhani / 切角
 *    阶梯全部零改动零降级；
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
 * 断言，漂移即 CI 红；主题装配见 [Theme.kt]（强调色分发仅嵌套在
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
 * FEAT-046 合并批次（v0.12.33 · 用户指令「霓虹夜城与夜之城HUD合并、保留
 * 强调色选项」）· 霓虹青线族：近黑结构骨架（Bg / Surface 阶梯 / 正文暖白）
 * 冻结共享，**线族**随强调色换装 —— 青态 = 主描边青 `#25A6B4`（6.98:1
 * on Bg，图形档）+ 高亮亮青 `#35E0FF`（12.87:1）+ 暗青结构线 `#1F5A64`
 * （2.63:1，仅装饰禁承载信息）+ 焦点琥珀 `#D8A03A`（8.75:1，secondary）
 * + 告警红 `#FF4A4F`（6.16:1，tertiary）。容器 = 对应强调色 @12% 预混
 * Surface 的等价实底（与义眼红档同构裁决）。
 */
internal object NightCityCyan {
    /** 主描边青（= role primary；图形 ≥3:1 档）。 */
    val Line = Color(0xFF25A6B4)

    /** 高亮亮青（= onPrimaryContainer；12.87:1 on Bg）。 */
    val LineBright = Color(0xFF35E0FF)

    /** 结构暗青线（= role outline；2.63:1 —— 仅装饰层，禁止承载信息）。 */
    val LineDim = Color(0xFF1F5A64)

    /** 焦点琥珀（= role secondary；8.75:1 on Bg / 8.39:1 on Surface）。 */
    val Focus = Color(0xFFD8A03A)

    /** 告警红（= role tertiary；6.16:1 on Bg）。 */
    val Warn = Color(0xFFFF4A4F)

    /** 青 @12% 预混 Surface 实底（on = LineBright 10.86:1）。 */
    val PrimaryContainer = Color(0xFF161C20)

    /** 琥珀 @12% 预混实底（on = Focus 7.08:1）。 */
    val SecondaryContainer = Color(0xFF2C1B12)

    /** 红 @12% 预混实底（on = Warn 5.22:1）。 */
    val TertiaryContainer = Color(0xFF301114)

    /** inversePrimary（青态暗青反相）。 */
    val InversePrimary = Color(0xFF11333B)
}

/**
 * FEAT-046 合并批次 · 荧光黄线族：黄态 = 主描边琥珀 `#D8A03A`（8.75:1
 * on Bg）+ 高亮荧光黄 `#FCEE0A`（16.87:1）+ 暗黄结构线 `#6B5218`
 * （2.76:1，仅装饰）+ 焦点青 `#25A6B4`（6.98:1，secondary —— 参考图
 * 「少量青焦点」语汇保留）+ 告警红 `#FF4A4F`（6.16:1，tertiary）。
 */
internal object NightCityYellow {
    /** 主描边琥珀（= role primary；图形 ≥3:1 档）。 */
    val Line = Color(0xFFD8A03A)

    /** 高亮荧光黄（= onPrimaryContainer；16.87:1 on Bg）。 */
    val LineBright = Color(0xFFFCEE0A)

    /** 结构暗黄线（= role outline；2.76:1 —— 仅装饰层，禁止承载信息）。 */
    val LineDim = Color(0xFF6B5218)

    /** 焦点青（= role secondary；6.98:1 on Bg / 6.70:1 on Surface）。 */
    val Focus = Color(0xFF25A6B4)

    /** 告警红（= role tertiary；6.16:1 on Bg）。 */
    val Warn = Color(0xFFFF4A4F)

    /** 琥珀 @12% 预混 Surface 实底（on = LineBright 13.65:1）。 */
    val PrimaryContainer = Color(0xFF2C1B12)

    /** 青 @12% 预混实底（on = Focus 5.89:1）。 */
    val SecondaryContainer = Color(0xFF161C20)

    /** 红 @12% 预混实底（on = Warn 5.22:1）。 */
    val TertiaryContainer = Color(0xFF301114)

    /** inversePrimary（黄态暗黄反相）。 */
    val InversePrimary = Color(0xFF43310D)
}

/**
 * FEAT-046 §3 · 夜之城 HUD 皮肤 role 映射（义眼红档，合并后赛博档内唯一皮肤）。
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

/**
 * FEAT-046 合并批次 · 夜之城 role 映射按强调色分发（v0.12.33）：
 * - [CyberpunkAccent.EYE_RED] → 义眼红档（即上方冻结映射，与 v0.12.32
 *   缺省视觉零漂移）；
 * - [CyberpunkAccent.NEON_CYAN] → 霓虹青线族（青描边 + 琥珀焦点 +
 *   红告警）；
 * - [CyberpunkAccent.FLUX_YELLOW] → 荧光黄线族（琥珀描边 + 青焦点 +
 *   红告警，参考图「少量青焦点」语汇保留）。
 *
 * 骨架冻结共享（Bg / Surface 阶梯 / 正文暖白 / scrim），只换线族 ——
 * 三族对比度实测全绿（NightCityCyan / NightCityYellow 头注释，门禁
 * [S2] 同步断言）。分发仅嵌套在赛博档分支内，关闭态零漂移不变。
 */
internal fun nightCityColorScheme(accent: CyberpunkAccent): ColorScheme = when (accent) {
    CyberpunkAccent.EYE_RED -> nightCityColorScheme()
    CyberpunkAccent.NEON_CYAN -> nightCityCyanScheme()
    CyberpunkAccent.FLUX_YELLOW -> nightCityYellowScheme()
}

/** 霓虹青档 role 映射（结构骨架与义眼红档共享，error 恒红族）。 */
private fun nightCityCyanScheme(): ColorScheme = darkColorScheme(
    primary = NightCityCyan.Line,
    onPrimary = NightCityColors.Bg,
    primaryContainer = NightCityCyan.PrimaryContainer,
    onPrimaryContainer = NightCityCyan.LineBright,
    inversePrimary = NightCityCyan.InversePrimary,
    secondary = NightCityCyan.Focus,
    onSecondary = NightCityColors.Bg,
    secondaryContainer = NightCityCyan.SecondaryContainer,
    onSecondaryContainer = NightCityCyan.Focus,
    tertiary = NightCityCyan.Warn,
    onTertiary = NightCityColors.Bg,
    tertiaryContainer = NightCityCyan.TertiaryContainer,
    onTertiaryContainer = NightCityCyan.Warn,
    background = NightCityColors.Bg,
    onBackground = NightCityColors.TextPrimary,
    surface = NightCityColors.Surface,
    onSurface = NightCityColors.TextPrimary,
    surfaceVariant = NightCityColors.SurfaceAlt,
    onSurfaceVariant = NightCityColors.TextSecondary,
    surfaceTint = NightCityCyan.Line,
    inverseSurface = NightCityColors.TextPrimary,
    inverseOnSurface = NightCityColors.Bg,
    error = NightCityColors.LineBright,
    onError = NightCityColors.Bg,
    errorContainer = Color(0xFF2A0E12),
    onErrorContainer = NightCityColors.LineBright,
    outline = NightCityCyan.LineDim,
    outlineVariant = Color(0xFF2A0F11),
    scrim = Color(0x99000000),
    surfaceContainerLowest = NightCityColors.Bg,
    surfaceContainerLow = Color(0xFF0E070A),
    surfaceContainer = NightCityColors.Surface,
    surfaceContainerHigh = NightCityColors.SurfaceAlt,
    surfaceContainerHighest = Color(0xFF2A0F11),
)

/** 荧光黄档 role 映射（结构骨架与义眼红档共享，error 恒红族）。 */
private fun nightCityYellowScheme(): ColorScheme = darkColorScheme(
    primary = NightCityYellow.Line,
    onPrimary = NightCityColors.Bg,
    primaryContainer = NightCityYellow.PrimaryContainer,
    onPrimaryContainer = NightCityYellow.LineBright,
    inversePrimary = NightCityYellow.InversePrimary,
    secondary = NightCityYellow.Focus,
    onSecondary = NightCityColors.Bg,
    secondaryContainer = NightCityYellow.SecondaryContainer,
    onSecondaryContainer = NightCityYellow.Focus,
    tertiary = NightCityYellow.Warn,
    onTertiary = NightCityColors.Bg,
    tertiaryContainer = NightCityYellow.TertiaryContainer,
    onTertiaryContainer = NightCityYellow.Warn,
    background = NightCityColors.Bg,
    onBackground = NightCityColors.TextPrimary,
    surface = NightCityColors.Surface,
    onSurface = NightCityColors.TextPrimary,
    surfaceVariant = NightCityColors.SurfaceAlt,
    onSurfaceVariant = NightCityColors.TextSecondary,
    surfaceTint = NightCityYellow.Line,
    inverseSurface = NightCityColors.TextPrimary,
    inverseOnSurface = NightCityColors.Bg,
    error = NightCityColors.LineBright,
    onError = NightCityColors.Bg,
    errorContainer = Color(0xFF2A0E12),
    onErrorContainer = NightCityColors.LineBright,
    outline = NightCityYellow.LineDim,
    outlineVariant = Color(0xFF2A0F11),
    scrim = Color(0x99000000),
    surfaceContainerLowest = NightCityColors.Bg,
    surfaceContainerLow = Color(0xFF0E070A),
    surfaceContainer = NightCityColors.Surface,
    surfaceContainerHigh = NightCityColors.SurfaceAlt,
    surfaceContainerHighest = Color(0xFF2A0F11),
)
