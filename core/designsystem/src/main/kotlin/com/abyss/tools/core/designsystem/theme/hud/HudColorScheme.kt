package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent

/**
 * N-UI-008 M5.1 · 深渊 HUD 作用域色板（全局覆盖修复）→ 合并批次强化。
 *
 * 背景：M5 之前只给 `AbyssCard` / `Components` / `Glass` 等九处锚点接了
 * HUD 分支，但一级 / 二级 / 三级页面里大量 `Surface` / `Scaffold` /
 * `ListItem` 仍直接消费 `MaterialTheme.colorScheme`，于是「底栏红黑、页面
 * 仍是默认蓝黑」—— 用户反馈的「一级界面 / 二级页面 / 三级页面无法适配」
 * 根因。
 *
 * 修复：`HudTheme` 在 HUD 作用域内以本色板派生一层新的 `MaterialTheme`，
 * 让所有 M3 组件（含未逐个改造的页面）自动获得红黑战术色。隔离纪律不变：
 *  - 仅 `enabled && !mono` 时派生（合并批次：赛博档即本主题，mono 档整档
 *    优先，HUD 不接管 —— 渲染共存裁决延续，档位值零读写）；
 *  - 派生的是新 `ColorScheme` 实例，**不回写** AbyssTheme 的原实例、不写
 *    任何既有 pref / Local；
 *  - 关闭态 `LocalHudTheme = null` 且不包 `MaterialTheme`，默认路径逐字
 *    不变（AC-1）。
 *
 * ## 合并批次（赛博朋克2077 = 深渊HUD主线）· 强调色线族
 *
 * 用户指令「合并赛博朋克2077和深渊HUD为赛博朋克2077，以深渊HUD为主，
 * 将强调色切换改为随机界面随机触发」的色板落点：
 *  - **骨架冻结共享**：近黑底 / 面板阶梯 / 暖白正文 / error 恒红 —— 三档
 *    强调色共用（与 FEAT-046 §12.1 合并批次「骨架冻结共享」裁决同构）；
 *  - **线族随强调色换装**：[hudColorScheme] 按当前 [CyberpunkAccent]
 *    （义眼红 / 霓虹青 / 荧光黄）分发线族 role —— 主结构线（primary 家族）
 *    = 强调色本体；状态 / 选中（secondary 家族）随档位互换；告警（tertiary
 *    家族）恒琥珀（四通道表意红线不随强调色漂移）；
 *  - 对比度矩阵由 `HudAccentSchemeTest` + 第 19 步门禁（
 *    `check_hud_accent_gate.py`）双锚钉死：线族图形档 ≥3:1、信息层 ≥4.5:1
 *    （实测值见规格表 —— 青线 12.84 / 黄线 16.34 / 红线 5.33 on 近黑底）。
 */
fun hudColorScheme(accent: CyberpunkAccent = CyberpunkAccent.EYE_RED): ColorScheme =
    hudScheme(family = hudLineFamilyOf(accent))

/**
 * 合并批次 · HUD 线族令牌（纯数据，冻结表见 [HudAccentLineFamilies]）。
 *
 * 语义分工（HUD 战术语汇，§4.1）：
 *  - [line]：主结构线（描边 / 粗横带 / 辉光 / 角标）—— = colorScheme
 *    `primary`，随强调色整档换装；
 *  - [status]：状态 / 选中 / 进度 —— = colorScheme `secondary`；
 *  - [warn]：告警 —— = colorScheme `tertiary`，恒琥珀；
 *  - 容器族为对应色的近黑预混底（`*Container`），装饰 outline 族禁承载
 *    信息（与 HudTokens 同口径）。
 */
data class HudLineFamily(
    val line: Color,
    val onLineContainer: Color,
    val lineContainer: Color,
    val status: Color,
    val statusContainer: Color,
    val onStatusContainer: Color,
    val warn: Color,
    val warnContainer: Color,
    val outline: Color,
    val outlineVariant: Color,
    val inverseLine: Color,
)

/** 三档线族冻结表（改值必须同批改 HudAccentSchemeTest 与第 19 步门禁）。 */
object HudAccentLineFamilies {
    /** 义眼红档（默认）：线 #FF2B3D on Bg 5.33:1；状态青 12.84:1；告警琥珀 8.36:1。 */
    val EYE_RED = HudLineFamily(
        line = HudTokens.Red,
        onLineContainer = HudTokens.Text,
        lineContainer = Color(0xFF2A0F14),
        status = HudTokens.Cyan,
        statusContainer = Color(0xFF0E2A30),
        onStatusContainer = HudTokens.Cyan,
        warn = HudTokens.Amber,
        warnContainer = Color(0xFF2A1A00),
        outline = Color(0xFF8A2E38),
        outlineVariant = Color(0xFF3A1218),
        inverseLine = HudTokens.Red,
    )

    /** 霓虹青档：线 #00E5FF on Bg 12.84:1；状态红 5.33:1；红 on 红容器 4.81:1。 */
    val NEON_CYAN = HudLineFamily(
        line = HudTokens.Cyan,
        onLineContainer = HudTokens.Cyan,
        lineContainer = Color(0xFF0E2A30),
        status = HudTokens.Red,
        statusContainer = Color(0xFF2A0F14),
        onStatusContainer = HudTokens.Red,
        warn = HudTokens.Amber,
        warnContainer = Color(0xFF2A1A00),
        outline = Color(0xFF1E6E7A),
        outlineVariant = Color(0xFF10333A),
        inverseLine = Color(0xFF00606B),
    )

    /** 荧光黄档：线 #FCEE0A on Bg 16.34:1；黄 on 黄容器 12.83:1；状态青 12.84:1。 */
    val FLUX_YELLOW = HudLineFamily(
        line = Color(0xFFFCEE0A),
        onLineContainer = Color(0xFFFCEE0A),
        lineContainer = Color(0xFF2A2408),
        status = HudTokens.Cyan,
        statusContainer = Color(0xFF0E2A30),
        onStatusContainer = HudTokens.Cyan,
        warn = HudTokens.Amber,
        warnContainer = Color(0xFF2A1A00),
        outline = Color(0xFF6E5E10),
        outlineVariant = Color(0xFF2E260A),
        inverseLine = Color(0xFF6B6200),
    )
}

/** 线族分发入口（fail-closed：未知强调色经 [CyberpunkAccent.parse] 已收敛）。 */
fun hudLineFamilyOf(accent: CyberpunkAccent): HudLineFamily = when (accent) {
    CyberpunkAccent.EYE_RED -> HudAccentLineFamilies.EYE_RED
    CyberpunkAccent.NEON_CYAN -> HudAccentLineFamilies.NEON_CYAN
    CyberpunkAccent.FLUX_YELLOW -> HudAccentLineFamilies.FLUX_YELLOW
}

/** 骨架冻结共享（近黑底 / 面板阶梯 / 暖白正文 / error 恒红）+ 线族换装。 */
private fun hudScheme(family: HudLineFamily): ColorScheme = darkColorScheme(
    primary = family.line,
    onPrimary = HudTokens.Bg,
    primaryContainer = family.lineContainer,
    onPrimaryContainer = family.onLineContainer,
    inversePrimary = family.inverseLine,
    secondary = family.status,
    onSecondary = HudTokens.Bg,
    secondaryContainer = family.statusContainer,
    onSecondaryContainer = family.onStatusContainer,
    tertiary = family.warn,
    onTertiary = HudTokens.Bg,
    tertiaryContainer = family.warnContainer,
    onTertiaryContainer = family.warn,
    error = HudTokens.Red,
    onError = HudTokens.Text,
    errorContainer = Color(0xFF3A0A10),
    onErrorContainer = HudTokens.Text,
    background = HudTokens.Bg,
    onBackground = HudTokens.Text,
    surface = HudTokens.Surface,
    onSurface = HudTokens.Text,
    surfaceVariant = Color(0xFF1E0A10),
    onSurfaceVariant = HudTokens.TextDim,
    surfaceTint = family.line,
    inverseSurface = HudTokens.Text,
    inverseOnSurface = HudTokens.Bg,
    outline = family.outline,
    outlineVariant = family.outlineVariant,
    scrim = Color.Black,
    surfaceBright = Color(0xFF2A0F14),
    surfaceDim = HudTokens.Bg,
    surfaceContainerLowest = Color(0xFF07070B),
    surfaceContainerLow = Color(0xFF100609),
    surfaceContainer = HudTokens.Surface,
    surfaceContainerHigh = Color(0xFF1C0A10),
    surfaceContainerHighest = Color(0xFF241016),
)

/**
 * 合并批次 · HUD 线族换装过渡动画（420ms，与 FEAT-046 M4 的换装时长口径
 * 同源 —— [HudChrome.AccentSwapDurationMs] token 化）。
 *
 * 强调色随机翻转（[com.abyss.tools.core.designsystem.theme.CyberpunkAccentRandomizer]
 * 随机界面随机触发）或设置页展示态更新时，线族 role（primary / container
 * 家族 / secondary / tertiary / outline / surfaceTint）逐一
 * [animateColorAsState] 平滑渐变 —— 整树「色块底座 / 粗线族 / 强调文字」
 * 同步过渡；全部结构线 chrome（栅格 / 粗横带 / 辉光 / 角标）消费
 * `colorScheme.primary`，随之同步渐变。
 *
 * 工程红线（与 M4 换装纪律同源）：
 *  - **只动画线族 role**：骨架（Bg / Surface 阶梯 / 暖白正文 / error 恒红）
 *    冻结共享，目标值相同则动画零帧直通 —— 结构性保证不漂移骨架；
 *  - **减弱动效降级直切**：`rememberReducedMotion` 命中即原样返回目标
 *    色板（fail-open —— 动效检测自身绝不能成为新故障源）；
 *  - **仅 HUD 作用域消费**：[HudTheme] wrapper 单点接线，关闭态零漂移。
 */
@Composable
internal fun animateHudScheme(target: ColorScheme): ColorScheme {
    if (rememberReducedMotion()) return target
    val spec = tween<Color>(durationMillis = HudChrome.AccentSwapDurationMs)
    val primary by animateColorAsState(target.primary, spec)
    val primaryContainer by animateColorAsState(target.primaryContainer, spec)
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec)
    val inversePrimary by animateColorAsState(target.inversePrimary, spec)
    val secondary by animateColorAsState(target.secondary, spec)
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec)
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec)
    val tertiary by animateColorAsState(target.tertiary, spec)
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec)
    val onTertiaryContainer by animateColorAsState(target.onTertiaryContainer, spec)
    val surfaceTint by animateColorAsState(target.surfaceTint, spec)
    val outline by animateColorAsState(target.outline, spec)
    val outlineVariant by animateColorAsState(target.outlineVariant, spec)
    return target.copy(
        primary = primary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        surfaceTint = surfaceTint,
        outline = outline,
        outlineVariant = outlineVariant,
    )
}
