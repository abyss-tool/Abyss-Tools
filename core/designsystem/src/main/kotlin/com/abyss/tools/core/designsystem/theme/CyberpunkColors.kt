package com.abyss.tools.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * ═══════════════════════════════════════════════════════════════════
 *  霓虹夜城（Cyberpunk）主题档 token 层（ARC-014，v0.12.x）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 设计裁决（ARC-014 第 3 / 4 章）：
 *  - 这不是换配色，是加主题档：三色语义分工对齐赛博朋克 2077 官方
 *    体系 —— 荧光黄承担主操作（16.29:1 AAA on 夜之城黑）、冷青承担
 *    系统状态与聚焦（13.98:1）、品红严格保留给高危警报（5.74:1），
 *    三种高饱和色绝不平分面积；
 *  - 70-20-10 面积纪律：约七成近黑基底 + 两成中性分层 + 一成以内
 *    霓虹强调 —— 霓虹只上描边 / 文字 / 小体量元素，容器一律近黑实底；
 *  - 官方荒坂红 `#E8232E` 实测 4.42:1 不达信息层 4.5:1 红线，错误态
 *    统一采用提亮档 [ErrorText] `#FF5A63`（6.47:1），原色降级为装饰
 *    描边 —— 复刻 Mono 档对 `#555555` 的同类裁决：品牌正确性让位于
 *    可读性实测（ARC-012 §3.3 纪律沿用）；
 *  - [Outline] `#2E2E44` 实测 1.38:1，**禁止承载信息** —— 只画描边 /
 *    轨道 / 装饰。
 *
 * 全部 token 定义在 core:designsystem（token 定义层，`ui_token_lint`
 * 豁免面），业务页继续走 colorScheme 语义 role，零硬编码（ARC-006
 * FR-002 纪律不变）。本文件只放色值；主题装配（cyberpunk 参数短路
 * dynamicColor、注入 Cyber 玻璃色板）见 [Theme.kt]。
 */
object CyberpunkColors {
    /** 页面背景（cp.bg · 官方夜之城黑）。 */
    val Bg = Color(0xFF0A0A14)

    /** 卡片背景（cp.surface）。 */
    val Surface = Color(0xFF14141F)

    /** 次级面板（§5 surfaceVariant 同值，明度只用于分层）。 */
    val SurfaceVariant = Color(0xFF1C1C2A)

    /** 主操作色 · 荧光黄（16.29:1 AAA on Bg；单屏唯一实心强调块）。 */
    val Primary = Color(0xFFFCEE0A)

    /** 系统状态色 · 网络青（13.98:1 AAA on Bg）。 */
    val Secondary = Color(0xFF00F0FF)

    /** 高危警报色 · 全息品红（5.74:1 AA on Bg，严格保留给高危语义）。 */
    val Tertiary = Color(0xFFFF2E9C)

    /** 错误文字 · 荒坂红提亮档（6.47:1 AA on Bg；原色 #E8232E 仅装饰）。 */
    val ErrorText = Color(0xFFFF5A63)

    /** 主文字（17.98:1 AAA on Bg）。 */
    val On = Color(0xFFF2F5F7)

    /** 次要文字（5.92:1 AA on Surface）。 */
    val OnVariant = Color(0xFF8A93A6)

    /** 描边 / 轨道（1.38:1 —— 仅装饰层！）。 */
    val Outline = Color(0xFF2E2E44)

    /** 进度轨道 / 分割线 / outlineVariant（装饰层）。 */
    val Track = Color(0xFF22222F)

    /** 按压态 / Ripple。 */
    val Pressed = Color(0xFF1A1A28)

    /** 骨架屏基色。 */
    val Skeleton = Color(0xFF1C1C2A)

    /** 底部导航未选中（4.98:1 AA on Surface 实底）。 */
    val NavUnselected = Color(0xFF7C8698)

    /** 对话框遮罩（黑 @ 60%，对齐 Mono 档）。 */
    val Scrim = Color(0x99000000)
}

/**
 * 赛博档 M3 色板（ARC-014 §5）：业务组件消费的任意 role（primaryContainer /
 * errorContainer / tertiary …）在赛博档下自动获得霓虹语义，业务页零改动。
 *
 * 关键映射裁决：
 *  - primary = 荧光黄 / onPrimary = 夜之城黑：Hero 主按钮黄底黑字
 *    （单屏唯一实心强调块，沿用 Mono 档 D-3 主操作唯一裁决）；
 *  - secondary = 冷青 / tertiary = 品红：系统状态与高危语义严格分工，
 *    错误态独立用提亮红（§4 错误不再复用品红）；
 *  - `*Container` 家族 = 对应霓虹 @ 12% 预混合到 #14141F 的等价实底
 *    （§4.2「1px 霓虹描边 + 低透明度同色填充」的不透明预合成形态，
 *    例：#FCEE0A 12% over #14141F → #302E1C），`on*Container` = 对应
 *    霓虹亮色（4.75:1 ~ 11.33:1，全部 AA+）—— 容器近黑、霓虹上文字，
 *    70-20-10 面积纪律由 role 映射结构性保证；
 *  - surfaceContainer 阶梯：Lowest=Bg → Low=#101019 → Container=Surface →
 *    High=SurfaceVariant → Highest=Track，明度只用于分层，不用于表意
 *    （Mono 档 D-3 裁决沿用）。
 */
internal val AbyssCyberpunkColors = darkColorScheme(
    primary = CyberpunkColors.Primary,
    onPrimary = CyberpunkColors.Bg,
    primaryContainer = Color(0xFF302E1C),
    onPrimaryContainer = CyberpunkColors.Primary,
    inversePrimary = Color(0xFF6B6200),
    secondary = CyberpunkColors.Secondary,
    onSecondary = CyberpunkColors.Bg,
    secondaryContainer = Color(0xFF122E3A),
    onSecondaryContainer = CyberpunkColors.Secondary,
    tertiary = CyberpunkColors.Tertiary,
    onTertiary = CyberpunkColors.Bg,
    tertiaryContainer = Color(0xFF30172E),
    onTertiaryContainer = CyberpunkColors.Tertiary,
    background = CyberpunkColors.Bg,
    onBackground = CyberpunkColors.On,
    surface = CyberpunkColors.Surface,
    onSurface = CyberpunkColors.On,
    surfaceVariant = CyberpunkColors.SurfaceVariant,
    onSurfaceVariant = CyberpunkColors.OnVariant,
    surfaceTint = CyberpunkColors.Primary,
    inverseSurface = CyberpunkColors.On,
    inverseOnSurface = CyberpunkColors.Bg,
    error = CyberpunkColors.ErrorText,
    onError = CyberpunkColors.Bg,
    errorContainer = Color(0xFF301C1D),
    onErrorContainer = CyberpunkColors.ErrorText,
    outline = CyberpunkColors.Outline,
    outlineVariant = CyberpunkColors.Track,
    scrim = CyberpunkColors.Scrim,
    surfaceContainerLowest = CyberpunkColors.Bg,
    surfaceContainerLow = Color(0xFF101019),
    surfaceContainer = CyberpunkColors.Surface,
    surfaceContainerHigh = CyberpunkColors.SurfaceVariant,
    surfaceContainerHighest = CyberpunkColors.Track,
)
