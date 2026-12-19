package com.abyss.tools.core.designsystem.theme.candywheel

import androidx.compose.ui.text.font.FontFamily

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-021 §3 · 字族落位（Pixel Mono / SF Pro / SF Mono → 系统族）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡字表三位字族：Pixel Mono（headline / window-title /
 * window-figure）、SF Pro（正文 / 标签 / 全大写小字）、SF Mono（行
 * 索引）。Android 化裁决（spec §3 登记）：
 *
 *  - **Pixel Mono → [CandyWheelPixelFont] = FontFamily.Monospace**：
 *    无授权位图字族，先取系统等宽（Droid Sans Mono / Cutive Mono
 *    族）近似「pixel-bitmap monospace」气质 —— 零新字体资产、零 APK
 *    体积增量；真·像素位图字族（VT323 / Press Start 2P，均 OFL）
 *    为待补素材（spec §7 还原风险登记，补入后仅改本文件一行）；
 *  - **SF Pro → FontFamily.Default**：Roboto / MiSans 系统缺省，
 *    卡内同尺寸纪律（13/12/11/10/7pt）逐字保留；
 *  - **SF Mono → FontFamily.Monospace**：行索引 01–12 等宽（与像素
 *    位共用 [CandyWheelPixelFont] 常量 —— 同为等宽语义）；
 *  - **CJK 回退**：卡内「Chinese: PingFang SC Semibold for labels
 *    and window text at the same sizes; Latin headlines keep the
 *    pixel face」→ CJK 经系统回退链渲染（等宽族内 CJK 自动回退
 *    系统黑体），拉丁标题保持等宽像素位。
 */
val CandyWheelBodyFont: FontFamily = FontFamily.Default
