package com.abyss.tools.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * RemoteViews 仿真色板（N-UI-002 FR-004 / §4.1 颜色注记）。
 *
 * 信号伪装预览条等「像素级仿真系统状态栏」的场景，其底色模拟的是
 * **系统** 状态栏明暗两档的真实底色（RemoteViews 绘制管线，不随
 * 主题 colorScheme 漂移），语义上不适用 role —— 按 M3E 改版 D-1
 * 「静态语义色集中在调色板定义层成对定义」的同款裁决收口：
 *  - 色值字面量的家 = 本文件（core:designsystem 调色板层，
 *    ui_token_lint T1 扫描面的唯一豁免处，业务页零 hex）；
 *  - 消费方（feature 页）一律 `RemoteViewSimPalette.*` 取值。
 *
 * 深浅两档成对定义（与 AbyssDarkColors / AbyssLightColors 同构），
 * Mono 档语义：仿真条模拟的是系统状态栏而非应用主题 —— 三档下均
 * 保持系统真实观感（ARC-012 对 RemoteViews 渲染内核的口径不变）。
 */
object RemoteViewSimPalette {
    /** 状态栏仿真 · 深色底（像素级仿真，不随主题漂移）。 */
    val StatusBarDarkBg: Color = Color(0xFF101014)

    /** 状态栏仿真 · 浅色底。 */
    val StatusBarLightBg: Color = Color(0xFFF2F2F5)

    /** 仿真条描边（装饰层半透明灰，≈8% alpha —— 不承载信息）。 */
    val SimStripStroke: Color = Color(0x14888888)

    // ── FEAT-046 · 夜之城 HUD 皮肤投影（RemoteViews 固定色值，M4 批次消费）──
    // RemoteViews 不支持 Compose，皮肤投影 = 固定色值位图/布局；数值与
    // [NightCityColors] 冻结表同源（漂移由第 19 步门禁的冻结校验兜住，
    // 本处为 RemoteViews 渲染内核的常量投影面）。

    /** 夜之城投影 · 近黑主底（= NightCityColors.Bg）。 */
    val NightCityBg: Color = Color(0xFF080405)

    /** 夜之城投影 · 面板底（= NightCityColors.Surface）。 */
    val NightCityPanel: Color = Color(0xFF14090C)

    /** 夜之城投影 · 主描边红（= NightCityColors.Line）。 */
    val NightCityLine: Color = Color(0xFFC8363C)

    /** 夜之城投影 · 焦点青（= NightCityColors.AccentCyan；面积 ≤3% 纪律同样适用）。 */
    val NightCityCyan: Color = Color(0xFF25A6B4)

    /** 夜之城投影 · 暖白正文（= NightCityColors.TextPrimary）。 */
    val NightCityText: Color = Color(0xFFF0DAD8)
}
