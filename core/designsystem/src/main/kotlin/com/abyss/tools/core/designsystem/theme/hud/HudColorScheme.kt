package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.abyss.tools.core.designsystem.component.rememberReducedMotion
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent

/**
 * N-UI-008 M5.1 · 深渊 HUD 作用域色板（全局覆盖修复）→ §26 三色制批次。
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
 * ## §26 三色制（用户指令「优化赛博朋克界面颜色，每个颜色主题只允许
 * ## 保留三个颜色，一个主色调，一个副色调，再加一个白色过度」）
 *
 *  - **每主题恰三色**：主色调（结构线 / 描边 / 强调 / 告警）+ 副色调
 *    （状态 / 选中 / 进度）+ 白色过渡（全部正文 role 与线族间过渡）——
 *    [HudLineFamily] 构造器仅三参，第四色在结构上无处安放；
 *  - **暗阶全部派生**：容器底 / 描边 / 反线 = 三色经近黑主底预混
 *    （[HudLineFamily] premix，lerp 线性插值），零手写暗阶 hex；
 *  - **§15 随机字色整体退役**：正文回归白色（§15 字色随机裁决随本
 *    批次退役删除，回潮守卫见第 19 步门禁 [S3c]）；§15 去白裁决反转；
 *  - **告警归主色调**：tertiary = 主色调（主题级琥珀第四色退役；语义级
 *    ChipTone.WARN 的 HudTokens.Amber 不属主题色，保持不变）；
 *  - **骨架冻结共享**：近黑底 / 面板阶梯 / error 恒红 —— 三档强调色
 *    共用（与 FEAT-046 §12.1 合并批次「骨架冻结共享」裁决同构）；
 *  - **线族随强调色换装**：[hudColorScheme] 按当前 [CyberpunkAccent]
 *    （义眼红 / 霓虹青 / 荧光黄）分发三色线族 —— 主结构线（primary
 *    家族）= 主色调本体；状态 / 选中（secondary 家族）= 副色调；
 *  - 对比度矩阵由 `HudAccentSchemeTest` + 第 19 步门禁
 *    （`check_hud_accent_gate.py`）双锚钉死：主 / 副色调 on Bg 5.04 /
 *    12.84 / 16.34:1（§16 红艳口径；§30 基座压暗后 5.16 / 13.14 /
 *    16.73:1）；白色 on Bg / Surface / 派生容器
 *    全部 ≥4.5:1（信息层红线）。
 *
 * ## §27 观感校准批次（2026-12-19 用户指令「黑色太多了，红色太暗了，
 * ## 之前背景好像有方格，加回去」）
 *
 *  - **暗阶减黑提色**：premix 四比例整体上调（Container 0.14 → 0.22 /
 *    Outline 0.52 → 0.62 / OutlineVariant 0.20 → 0.28 / Inverse
 *    0.39 → 0.48）—— 容器红味更足、结构描边更亮，近黑面积显著收缩；
 *  - **面板阶梯提亮**：surfaceContainer 阶梯 / surfaceVariant /
 *    surfaceBright / errorContainer 整体抬一档（旧 Lowest #07070B 比
 *    Bg 更黑），卡片与背景拉开层次；中性近黑骨架冻结共享口径不变；
 *  - **方格栅格回归**：见 [HudChrome.GridLineAlpha]（6% → 20%）——
 *    栅格绘制从未退役，只是近黑底上不可见，本批提浓到肉眼可感；
 *  - 主 / 副色调与白色过渡三色本体零改动（§26 冻结表不动）；
 *    对比度矩阵实测全部 ≥4.5:1（白色 on 新派生容器 ≥11:1）。
 *
 * ## §28 视频贴近重构（2026-12-21 用户指令「让其更加贴近这段视频，允许
 * ## 完全重构结构，UI，风格，主题，文字」）
 *
 *  - **面板阶梯随强调色派生**：§27 的手写红族阶梯 hex（三档共用一套暗红）
 *    退役，`surfaceVariant` / `surfaceContainer*` / `surfaceBright` 全部
 *    改经 [HudLineFamily.premix] 派生 —— 霓虹青档面板暗青、荧光黄档暗
 *    橄榄（参考视频「换区域即整屏换色」）；上限
 *    [HudLineFamily.PanelFillFraction] 钉 0.11（TextDim on 阶梯任意面
 *    三档 ≥4.59:1）；
 *  - **面板底入换装动画集**：`animateHudScheme` 同批渐变派生阶梯，
 *    面板底色与结构线同步 420ms 换装；
 *  - 冻结面（Bg / Surface / 三色线族表 / premix 四比例）逐值零改动。
 *
 * ## §30 高对比霓虹重构（2026-12-24 用户指令「高对比、硬朗几何、
 * ## 霓虹实色、扫描线/故障切角」—— 赛博主题视觉全面重构批次）
 *
 *  - **暗阶预混比例整体上调**（骨架 [HudTokens] §30 压暗 + TextDim
 *    9.61:1 提供的对比度余量兑现为「霓虹实色」面板观感）：premix 七
 *    比例一次性重定标 —— Container 0.22→0.28 / Outline 0.62→0.72 /
 *    OutlineVariant 0.28→0.36 / Inverse 0.48→0.56 / PanelFill
 *    0.11→**0.18** / Container 阶梯 0.09→0.12、0.06→0.08、0.03→0.05；
 *  - **PanelFill 上限依据换锚**：§28 钉 0.11 的约束是「TextDim（旧
 *    5.73:1）on 黄档面板 ≥4.5」；§30 起 TextDim 9.61:1，同一红线在
 *    0.18 下三档全绿（黄档最亮暗阶 6.38:1，青档 6.87:1，红档 8.45:1）；
 *  - **SurfaceBright 维持 0.22 不动**：其「仅承载白色正文」纪律
 *    （§28）不受本批影响 —— TextDim 亮度翻倍后若再抬本面，黄档
 *    TextDim on Bright 即破线，故为全族唯一冻结比例；
 *  - 全部仍经 [HudLineFamily.premix] 派生（§26 零手写暗阶 hex 红线
 *    不变）；`animateHudScheme` 动画集与派生链零改动。
 */
fun hudColorScheme(accent: CyberpunkAccent): ColorScheme =
    hudScheme(hudLineFamilyOf(accent))

/**
 * §26 三色制 · HUD 线族令牌（纯数据 + 派生暗阶，冻结表见
 * [HudAccentLineFamilies]）。
 *
 * 语义分工（HUD 战术语汇，§4.1 + §26 三色制）：
 *  - [primary] 主色调：结构线（描边 / 粗横带 / 辉光 / 角标）+ 告警
 *    （tertiary 同源）—— = colorScheme `primary`，随强调色整档换装；
 *  - [secondary] 副色调：状态 / 选中 / 进度 —— = colorScheme `secondary`；
 *  - [white] 白色过渡：全部正文 role（`on*` 文字族）与主副线色间的
 *    过渡承载 —— 三档共用同一纯白；
 *  - 容器 / 描边 / 反线为对应色的近黑预混暗阶（premix 派生），装饰
 *    outline 族禁承载信息（与 HudTokens 同口径）。
 */
data class HudLineFamily(
    /** 主色调：结构线 / 描边 / 强调 / 告警（= `primary` + `tertiary`）。 */
    val primary: Color,

    /** 副色调：状态 / 选中 / 进度（= `secondary`）。 */
    val secondary: Color,

    /** 白色过渡：全部正文 role 与线族间过渡（= `on*` 文字族）。 */
    val white: Color,
) {
    /** 主色调近黑预混底（= `primaryContainer` / `tertiaryContainer`）。 */
    val primaryContainer: Color
        get() = premix(primary, ContainerFraction)

    /** 副色调近黑预混底（= `secondaryContainer`）。 */
    val secondaryContainer: Color
        get() = premix(secondary, ContainerFraction)

    /** 描边（主色调中调预混，装饰档禁承载信息）。 */
    val outline: Color
        get() = premix(primary, OutlineFraction)

    /** 描边变体（主色调低调预混，装饰档禁承载信息）。 */
    val outlineVariant: Color
        get() = premix(primary, OutlineVariantFraction)

    /** 反线（主色调反色档，= `inversePrimary`）。 */
    val inverseLine: Color
        get() = premix(primary, InverseFraction)

    /**
     * §28 面板底（HUD 卡面 / 行卡 / 状态卡填充）：主色调近黑预混 —— 三档
     * 强调色的面板各自带色（义眼红暗酒红 / 霓虹青暗青 / 荧光黄暗橄榄），
     * 与参考视频「红档暗红面板 ⇄ 青档暗青面板」同构；比例取上限
     * [PanelFillFraction]（§30 后 0.18：TextDim on 面板底三档全绿
     * 8.45 / 6.87 / 6.38:1，见 HudThemeTest）。
     */
    val panelFill: Color
        get() = premix(primary, PanelFillFraction)

    /** 暗阶统一派生：近黑主底上的线性预混（§26 三色制：零手写暗阶 hex）。 */
    internal fun premix(color: Color, fraction: Float): Color =
        lerp(HudTokens.Bg, color, fraction)

    companion object {
        /** 容器预混比例（近黑主底上的主 / 副色调浓度；§27 观感校准：
         *  0.14 → 0.22 —— 用户反馈「黑色太多了」；**§30 霓虹实色**：
         *  0.22 → 0.28 —— 容器实色化，白色 on 三档容器
         *  15.54 / 10.80 / 9.52:1 全绿）。 */
        const val ContainerFraction = 0.28f

        /** 描边预混比例（主色调中调；§27：0.52 → 0.62；**§30 实色**：
         *  0.62 → 0.72 —— 结构描边整体再提亮一档，装饰档零承载纪律
         *  不变）。 */
        const val OutlineFraction = 0.72f

        /** 描边变体预混比例（主色调低调；§27：0.20 → 0.28；§30：
         *  0.28 → 0.36 同批提色）。 */
        const val OutlineVariantFraction = 0.36f

        /** 反线预混比例（主色调反色档；§27：0.39 → 0.48；§30：
         *  0.48 → 0.56 同批提色）。 */
        const val InverseFraction = 0.56f

        // ── §28 面板阶梯（随强调色派生，取代 §27 的手写红族阶梯 hex）──
        // §28 上限 0.11 的依据是「TextDim（旧 5.73:1）on 黄档面板 ≥4.5」；
        // §30 高对比重构：TextDim 9.61:1（+68%），同一红线下上限重定标
        // 0.18 —— 黄档最亮暗阶 TextDim 6.38:1，余量翻倍后仍全绿。

        /** 面板底 / `surfaceVariant` / 阶梯高档预混比例（§30：0.11 →
         *  0.18 —— 面板实色化，TextDim on 三档面板 8.45 / 6.87 /
         *  6.38:1 全绿 ≥4.5 信息层红线）。 */
        const val PanelFillFraction = 0.18f

        /** `surfaceBright` 预混比例（仅承载白色正文的高亮面 —— 次要文字
         *  TextDim 不得落在本面；**§30 唯一冻结比例**：TextDim 亮度翻倍
         *  后若再抬本面，黄档 TextDim on Bright 即破线）。 */
        const val SurfaceBrightFraction = 0.22f

        /** `surfaceContainerLowest` 预混比例（§30：0.03 → 0.05）。 */
        const val SurfaceLowestFraction = 0.05f

        /** `surfaceContainerLow` 预混比例（§30：0.06 → 0.08）。 */
        const val SurfaceLowFraction = 0.08f

        /** `surfaceContainer` 预混比例（§30：0.09 → 0.12）。 */
        const val SurfaceContainerFraction = 0.12f
    }
}

/** 三档三色冻结表（改值必须同批改 HudAccentSchemeTest 与第 19 步门禁）。 */
object HudAccentLineFamilies {
    /** 义眼红档：主 #FF0A3C on Bg 5.16:1；副青 13.14:1；白 on Bg ≈20:1（§30 口径）。 */
    val EYE_RED = HudLineFamily(
        primary = HudTokens.Red,
        secondary = HudTokens.Cyan,
        white = HudTokens.White,
    )

    /** 霓虹青档：主 #00E5FF on Bg 13.14:1；副红（§16 红艳 #FF0A3C）5.16:1（§30 口径）。 */
    val NEON_CYAN = HudLineFamily(
        primary = HudTokens.Cyan,
        secondary = HudTokens.Red,
        white = HudTokens.White,
    )

    /** 荧光黄档：主 #FCEE0A on Bg 16.73:1；副青 13.14:1（§30 口径）。 */
    val FLUX_YELLOW = HudLineFamily(
        primary = Color(0xFFFCEE0A),
        secondary = HudTokens.Cyan,
        white = HudTokens.White,
    )
}

/** 线族分发入口（fail-closed：未知强调色经 [CyberpunkAccent.parse] 已收敛）。 */
fun hudLineFamilyOf(accent: CyberpunkAccent): HudLineFamily = when (accent) {
    CyberpunkAccent.EYE_RED -> HudAccentLineFamilies.EYE_RED
    CyberpunkAccent.NEON_CYAN -> HudAccentLineFamilies.NEON_CYAN
    CyberpunkAccent.FLUX_YELLOW -> HudAccentLineFamilies.FLUX_YELLOW
}

/**
 * 骨架冻结共享（近黑底 / 面板阶梯 / error 恒红）+ §26 三色线族换装。
 *
 * 正文族 role（onBackground / onSurface / onPrimaryContainer /
 * onSecondaryContainer / onTertiaryContainer / onError / onErrorContainer /
 * inverseOnSurface）= [HudLineFamily.white] 白色过渡（§26 三色制：白色
 * 回归为每主题第三色，§15 随机字色退役）；`inverseSurface` 固定深面板，
 * Snackbar / Tooltip 不再闪亮底。次级信息 TextDim 与语义状态色
 * （ChipTone 的 Green / Amber / Magenta / Violet）保持独立 —— 语义色
 * 不属主题三色射程。
 */
private fun hudScheme(family: HudLineFamily): ColorScheme = darkColorScheme(
    primary = family.primary,
    onPrimary = HudTokens.Bg,
    primaryContainer = family.primaryContainer,
    onPrimaryContainer = family.white,
    inversePrimary = family.inverseLine,
    secondary = family.secondary,
    onSecondary = HudTokens.Bg,
    secondaryContainer = family.secondaryContainer,
    onSecondaryContainer = family.white,
    // §26 三色制：告警归主色调（主题级琥珀第四色退役）。
    tertiary = family.primary,
    onTertiary = HudTokens.Bg,
    tertiaryContainer = family.primaryContainer,
    onTertiaryContainer = family.white,
    error = HudTokens.Red,
    onError = family.white,
    errorContainer = Color(0xFF46101C),
    onErrorContainer = family.white,
    background = HudTokens.Bg,
    onBackground = family.white,
    surface = HudTokens.Surface,
    onSurface = family.white,
    // §27 观感校准：面板阶梯整体提亮一档（用户反馈「黑色太多了」——
    // 旧阶梯 surfaceContainerLowest #07070B 甚至比 Bg #0A0A0F 更黑，
    // 卡片与背景糊成一片；提亮后 M3 卡面 / 菜单 / 对话框逐级可辨，
    // 中性近黑骨架口径不变，三档强调色继续冻结共享）。
    // §28 面板阶梯随强调色派生（lerp(Bg, 主色调, 比例)）：青档 / 黄档的
    // M3 卡面 / 菜单 / 文本框不再是 §27 的手写红族 hex（三档共用一套暗红
    // 阶梯），而是各自的近黑预混色 —— 与参考视频「换区域即整屏换色」
    // 同构；全部 ≤ PanelFillFraction（TextDim on 阶梯任意面 ≥4.5:1）。
    // §30 霓虹实色：阶梯整体上调（0.05 / 0.08 / 0.12 / 0.18）—— M3 卡面
    // 实色化（TextDim on 任意面三档 ≥6.38:1），基座压暗（Bg #06060B）
    // 与卡面提浓互为对照，层次只升不降。
    surfaceVariant = family.panelFill,
    onSurfaceVariant = HudTokens.TextDim,
    surfaceTint = family.primary,
    // Snackbar / Tooltip 的深底浮层：正文 = 白色过渡。
    inverseSurface = HudTokens.Surface,
    inverseOnSurface = family.white,
    outline = family.outline,
    outlineVariant = family.outlineVariant,
    scrim = Color.Black,
    surfaceBright = family.premix(family.primary, HudLineFamily.SurfaceBrightFraction),
    surfaceDim = HudTokens.Bg,
    surfaceContainerLowest = family.premix(family.primary, HudLineFamily.SurfaceLowestFraction),
    surfaceContainerLow = family.premix(family.primary, HudLineFamily.SurfaceLowFraction),
    surfaceContainer = family.premix(family.primary, HudLineFamily.SurfaceContainerFraction),
    surfaceContainerHigh = family.panelFill,
    surfaceContainerHighest = family.panelFill,
)

/**
 * 合并批次 · HUD 线族换装过渡动画（420ms，与 FEAT-046 M4 的换装时长口径
 * 同源 —— [HudChrome.AccentSwapDurationMs] token 化）→ §26 三色制收窄。
 *
 * 强调色随机翻转（[com.abyss.tools.core.designsystem.theme.CyberpunkAccentRandomizer]
 * 随机界面随机触发）或设置页展示态更新时，线族 role（primary / secondary /
 * tertiary 家族 / 容器 / outline / surfaceTint）逐一
 * [animateColorAsState] 平滑渐变 —— 整树「色块底座 / 粗线族」同步过渡；
 * 全部结构线 chrome（栅格 / 粗横带 / 辉光 / 角标）消费
 * `colorScheme.primary`，随之同步渐变。
 *
 * 工程红线（与 M4 换装纪律同源）：
 *  - **只动画线族 role 与派生面板阶梯**：骨架（Bg / Surface / error 恒红）
 *    冻结共享；§26 起正文 role（on* 家族）恒白（三档同值）—— 直通目标值，
 *    不入动画集，结构性保证不漂移骨架与正文；§28 起随强调色派生的
 *    surfaceVariant / surfaceContainer* / surfaceBright 同入动画集；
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
    val inversePrimary by animateColorAsState(target.inversePrimary, spec)
    val secondary by animateColorAsState(target.secondary, spec)
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec)
    val tertiary by animateColorAsState(target.tertiary, spec)
    val tertiaryContainer by animateColorAsState(target.tertiaryContainer, spec)
    val surfaceTint by animateColorAsState(target.surfaceTint, spec)
    val outline by animateColorAsState(target.outline, spec)
    val outlineVariant by animateColorAsState(target.outlineVariant, spec)
    // §28：随强调色派生的面板阶梯同入动画集 —— 面板底色与结构线同步
    // 420ms 换装，不出现「线已换色、面未跟」的中间帧。
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec)
    val surfaceBright by animateColorAsState(target.surfaceBright, spec)
    val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec)
    val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec)
    val surfaceContainer by animateColorAsState(target.surfaceContainer, spec)
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec)
    val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec)
    return target.copy(
        primary = primary,
        primaryContainer = primaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        secondaryContainer = secondaryContainer,
        tertiary = tertiary,
        tertiaryContainer = tertiaryContainer,
        surfaceTint = surfaceTint,
        outline = outline,
        outlineVariant = outlineVariant,
        surfaceVariant = surfaceVariant,
        surfaceBright = surfaceBright,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
    )
}

/**
 * §28 · HUD 面板底色（组合期取值）：`lerp(Bg, colorScheme.primary,
 * PanelFillFraction)`。读的是**动画后**的 `primary` —— 随机换装时面板底
 * 与结构线同步渐变（零第二数据链）；关闭态（LocalHudTheme = null）回落
 * `HudTokens.Surface` 冻结面，调用面恒在 HUD 分支内。
 */
@Composable
fun hudPanelTint(): Color {
    if (LocalHudTheme.current == null) return HudTokens.Surface
    return lerp(HudTokens.Bg, MaterialTheme.colorScheme.primary, HudLineFamily.PanelFillFraction)
}
