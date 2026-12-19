package com.abyss.tools.core.designsystem.theme.tidelamp

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

/**
 * ARC-020 §2 · 潮灯色 → M3 角色 映射（明暗双档 —— 均为风格卡原生
 * 给定，零派生）。
 *
 * 通道纪律与前七档同构：主题装配在
 * [com.abyss.tools.core.designsystem.theme.AbyssTheme] 的 `when {}`
 * 分支整档替换 colorScheme —— 业务页 / 既有 M3 组件读 colorScheme
 * role 即自动换潮灯观感，零散改。
 *
 * 角色映射要点（风格卡 §2 的 role 化）：
 *  - `primary = 青蓝 / onPrimary = 白`：青蓝 = 品牌实心（进度填充 /
 *    选中行反转 / 完成圆片 / 至多一块 hero），白字仅 ≥16sp semibold
 *    以上（§2 对比纪律 3.8:1）；
 *  - `primaryContainer = 井位 / on = 墨`：图标片与轨道的软底
 *   （Well 是「icon tiles, ring and bar tracks」的 role 化）；
 *  - `secondary* = 正文描述色对`：Text #14748B 副通道（描述 / 眉题）；
 *  - `tertiary* = 黄油暖音对`：Butter #F4DC7A 第三通道（唯一暖音 ——
 *    主操作板钮 / 今日标记；on 用墨保可读〔5.6:1〕，永不黄油字于
 *    奶油面）；
 *  - `error* = 青蓝深`：风格卡 §7「Don't introduce a second accent
 *    hue — the palette is teal plus butter」—— 错误语汇由青蓝深档
 *    正位承担（无红无橙，on 用白/深墨保可读）；
 *  - 容器族：奶油阶梯（`lowest = 纯白 / highest = SurfaceDeepest`），
 *    卡面靠 1.2dp 海玻璃描边分离（描边而非投影，风格卡 §1 本体）；
 *  - `outline = 海玻璃描边 / outlineVariant = Track`：1.2dp 描边与
 *    轨道专用；
 *  - `background = CanvasMid`：渐变画布的中停色作 M3 单值底（真实
 *    三停渐变由 tideLampCanvas 修饰符叠加，AbyssRoot / PagingShellRoot
 *    底色位消费）。
 */

/**
 * 浅色档（设计档 —— 风格卡 light 原值全表：Ink on Surface 7.4:1 /
 * Ink on Butter 5.6:1 / 白 on Primary 3.8:1〔≥16sp semibold 限定〕；
 * Text on Surface 5.7:1 / Secondary on Surface 4.1:1）。
 */
internal val TideLampLightColors: ColorScheme = lightColorScheme(
    primary = TideLampColors.Primary,
    onPrimary = TideLampColors.OnPrimary,
    primaryContainer = TideLampColors.Well,
    onPrimaryContainer = TideLampColors.Ink,
    secondary = TideLampColors.Text,
    onSecondary = TideLampColors.OnPrimary,
    secondaryContainer = TideLampColors.Well,
    onSecondaryContainer = TideLampColors.Ink,
    tertiary = TideLampColors.Butter,
    onTertiary = TideLampColors.Ink,
    tertiaryContainer = TideLampColors.SurfaceWarm,
    onTertiaryContainer = TideLampColors.Ink,
    error = TideLampColors.PrimaryDeep,
    onError = TideLampColors.OnPrimary,
    errorContainer = TideLampColors.Well,
    onErrorContainer = TideLampColors.Ink,
    background = TideLampColors.CanvasMid,
    onBackground = TideLampColors.Ink,
    surface = TideLampColors.Surface,
    onSurface = TideLampColors.Ink,
    surfaceContainerLowest = TideLampColors.SurfaceHighest,
    surfaceContainerLow = TideLampColors.SurfaceLow,
    surfaceContainer = TideLampColors.Surface,
    surfaceContainerHigh = TideLampColors.SurfaceHigh,
    surfaceContainerHighest = TideLampColors.SurfaceDeepest,
    surfaceVariant = TideLampColors.SurfaceWarm,
    onSurfaceVariant = TideLampColors.Text,
    outline = TideLampColors.Outline,
    outlineVariant = TideLampColors.Track,
    inverseSurface = TideLampColors.Ink,
    inverseOnSurface = TideLampColors.CanvasBottom,
    inversePrimary = TideLampColors.Butter,
)

/**
 * 深色档（风格卡 dark 原生给定 —— 深水夜潮：画布三停转深青、卡面
 * 深青、字色反转泡沫白；黄油跨档恒定；青蓝提亮保对比）。
 */
internal val TideLampDarkColors: ColorScheme = darkColorScheme(
    primary = TideLampNightColors.Primary,
    onPrimary = TideLampNightColors.OnPrimary,
    primaryContainer = TideLampNightColors.Well,
    onPrimaryContainer = TideLampNightColors.Ink,
    secondary = TideLampNightColors.Text,
    onSecondary = TideLampNightColors.OnPrimary,
    secondaryContainer = TideLampNightColors.Well,
    onSecondaryContainer = TideLampNightColors.Ink,
    tertiary = TideLampNightColors.Butter,
    onTertiary = TideLampNightColors.OnPrimary,
    tertiaryContainer = TideLampNightColors.SurfaceWarm,
    onTertiaryContainer = TideLampNightColors.Ink,
    error = TideLampNightColors.PrimaryDeep,
    onError = TideLampNightColors.OnPrimary,
    errorContainer = TideLampNightColors.Well,
    onErrorContainer = TideLampNightColors.Ink,
    background = TideLampNightColors.CanvasMid,
    onBackground = TideLampNightColors.Ink,
    surface = TideLampNightColors.Surface,
    onSurface = TideLampNightColors.Ink,
    surfaceContainerLowest = TideLampNightColors.SurfaceHighest,
    surfaceContainerLow = TideLampNightColors.SurfaceLow,
    surfaceContainer = TideLampNightColors.Surface,
    surfaceContainerHigh = TideLampNightColors.SurfaceHigh,
    surfaceContainerHighest = TideLampNightColors.SurfaceDeepest,
    surfaceVariant = TideLampNightColors.SurfaceWarm,
    onSurfaceVariant = TideLampNightColors.Text,
    outline = TideLampNightColors.Outline,
    outlineVariant = TideLampNightColors.Track,
    inverseSurface = TideLampNightColors.Ink,
    inverseOnSurface = TideLampNightColors.CanvasBottom,
    inversePrimary = TideLampNightColors.Butter,
)
