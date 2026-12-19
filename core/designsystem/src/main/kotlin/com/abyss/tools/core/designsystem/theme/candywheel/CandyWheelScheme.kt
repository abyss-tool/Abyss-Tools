package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme

/**
 * ARC-021 §2 · 糖果机色 → M3 角色 映射（单模设备脸：明暗同值工厂）。
 *
 * 通道纪律与前八档同构：主题装配在
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 的 `when {}`
 * 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读 colorScheme
 * role 即自动换糖果机观感，零散改。差异点（spec §1 登记）：本档色板
 * 依赖机身子档（五选一）—— 静态 val 升格为
 * [candyWheelColorScheme] 工厂（CyberpunkAccent 换装同构先例），
 * 明暗双档同值（风格卡 §1「single-mode device face … unchanged by
 * system appearance」）。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `background = 机身色`：整屏糖果塑料（画布颗粒 / 倒角 / 螺丝由
 *    candyWheelCanvas 修饰符叠加，AbyssRoot / PagingShellRoot 底色位
 *    消费）；
 *  - `onBackground = on-body`：机身塑料上的白字（青柠档改墨，WCAG）；
 *  - `surface 族 = 近黑显示窗`：卡 / 行 / 窗一律 #16161A 阶梯 —— 窗
 *    是本档唯一的「内容容器」语汇（风格卡 §7 Don't「Never show more
 *    than one display window」→ 卡面统一窗色，靠发丝线分层）；
 *  - `primary = 环色 / onPrimary = 环上字形`：环色 = 窗内 accent 唯一
 *    来源（§2「Window accent = ring tint; never a new hue」—— 选中
 *    行 / 活跃态 / 表格填充全部走环色）；浅环（冰 / 糖粉 / 青柠环）
 *    上用墨字、深环（葡萄环 / 洋红环）上用白字（卡内「glyphs on
 *    light rings」的 on-body-ink 纪律）；
 *  - `primaryContainer = 窗内井（发丝线色）/ on = 窗字`：图标片与
 *    轨道的软底（窗内 wells = #2E2E34）；
 *  - `secondary* = 窗上次字对`：WindowSecondary #A9A9A9（行详情 /
 *    时长 / 未选 tab）；
 *  - `tertiary* = 状态黄对`：黄 #F5D442 唯二用途 = 状态点 + 电池格
 *   （§2「Yellow: status dot and battery cells only」—— on 用墨保
 *    可读）；M3 tertiary 槽位承接状态语义；
 *  - `error* = 破坏性唯一色`：珊瑚 #F04848 仅破坏性操作（§2
 *   「Coral #F04848 only on destructive keys」）；
 *  - `outline = 发丝线 / outlineVariant = 发丝线深档`：窗内分层；
 *  - `inversePrimary = 机身色`：反色位回机身。
 */
internal fun candyWheelColorScheme(body: CandyWheelBody): ColorScheme = darkColorScheme(
    primary = body.tint,
    onPrimary = body.onTint,
    primaryContainer = CandyWheelColors.WindowHairline,
    onPrimaryContainer = CandyWheelColors.WindowText,
    secondary = CandyWheelColors.WindowSecondary,
    onSecondary = CandyWheelColors.Window,
    secondaryContainer = CandyWheelColors.WindowHairline,
    onSecondaryContainer = CandyWheelColors.WindowSecondary,
    tertiary = CandyWheelColors.Accent,
    onTertiary = CandyWheelColors.OnBodyInk,
    tertiaryContainer = CandyWheelColors.WindowHairline,
    onTertiaryContainer = CandyWheelColors.Accent,
    error = CandyWheelColors.Destructive,
    onError = CandyWheelColors.OnBody,
    errorContainer = CandyWheelColors.WindowHairline,
    onErrorContainer = CandyWheelColors.WindowText,
    background = body.color,
    onBackground = body.onBody,
    surface = CandyWheelColors.Window,
    onSurface = CandyWheelColors.WindowText,
    surfaceContainerLowest = CandyWheelColors.WindowDeepest,
    surfaceContainerLow = CandyWheelColors.WindowLow,
    surfaceContainer = CandyWheelColors.Window,
    surfaceContainerHigh = CandyWheelColors.WindowHigh,
    surfaceContainerHighest = CandyWheelColors.WindowHighest,
    surfaceVariant = CandyWheelColors.WindowHairline,
    onSurfaceVariant = CandyWheelColors.WindowSecondary,
    outline = CandyWheelColors.WindowHairline,
    outlineVariant = CandyWheelColors.WindowHairlineDeep,
    inverseSurface = CandyWheelColors.WindowText,
    inverseOnSurface = CandyWheelColors.Window,
    inversePrimary = body.color,
)
