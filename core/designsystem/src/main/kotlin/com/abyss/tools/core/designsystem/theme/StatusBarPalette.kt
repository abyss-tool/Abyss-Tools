package com.abyss.tools.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * 状态栏覆盖层语义色板（N-SBAR-001）。收敛面与 [PresetSwatches] 同款裁决：
 * 覆盖层 / 小组件属画布级渲染（在宿主题之外），语义色在调色板层成对定义，
 * 业务页与覆盖层绘制零 hex（ui_token_lint T1 扫描面的唯一豁免处）。
 *
 * 色值刻意避开蓝紫系（工程视觉纪律）；低电量 / 充电强调复用悬浮球预设同值。
 */
object StatusBarPalette {

    /** 浅底墨色（浅色状态栏上的文字 / 图形）。 */
    val InkDark: Color = Color(0xFF1B1C20)

    /** 深底纸白（深色状态栏上的文字 / 图形）。 */
    val PaperLight: Color = Color(0xFFF4F5F7)

    /** 低电量强调（≤ 阈值时填充色，色彩之外同时缩短填充比例 —— 色彩不单独表意）。 */
    val LowBattery: Color = PresetSwatches.IslandCrimson

    /** 充电强调（闪电与充电态描边）。 */
    val Charging: Color = PresetSwatches.IslandAbyssTeal

    /** 遮罩底色 · 深色档（color.mode = DARK 时遮住系统图标用）。 */
    val MaskDark: Color = Color(0xFF101216)

    /** 遮罩底色 · 浅色档（color.mode = LIGHT）。 */
    val MaskLight: Color = Color(0xFFFFFFFF)

    /** 图形描边（与文字同明度、降低不透明度，避免描边抢主体）。 */
    val OutlineAlpha: Float = 0.55f
}
