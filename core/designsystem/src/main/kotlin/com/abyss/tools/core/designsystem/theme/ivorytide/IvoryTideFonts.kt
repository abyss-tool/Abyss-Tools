package com.abyss.tools.core.designsystem.theme.ivorytide

import androidx.compose.ui.text.font.FontFamily

/**
 * ═══════════════════════════════════════════════════════════════════
 *  ARC-019 §3 · 字族落位（New York → 系统衬线 / SF Pro → 系统无衬线）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 风格卡全排版位写两族：内容位 New York（transitional serif，600 半粗
 * = 你说的话 / 500 = 列表行 / 400 = 应答与旁白）+ 小 UI 位 SF Pro
 * （caption / meta / filter / chart label，≤16pt）。与前六档「无授权
 * 字体→捆绑开源字族」先例不同，本卡两族在 Android 上均有系统等价：
 *
 *  - [IvoryTideVoiceFont] = [FontFamily.Serif]：衬线内容位（prompt /
 *    transcript / summary / thread-title / list-line / aside）。Android
 *    serif 通用字族解析为 Noto Serif（拉丁）+ 各 CJK 衬线回退 —— 与
 *    New York「transitional serif」气质同构（衬线即风格本体，零新字
 *    体资产、零授权负担、零 APK 体积增量）；
 *  - [IvoryTideUiFont] = [FontFamily.SansSerif]：小 UI 位（label /
 *    status-caption / meta / chart-label，恒 ≤16sp —— 风格卡 §3「never
 *    larger than 16pt」）。系统无衬线（Roboto + CJK 回退）即 SF Pro 的
 *    Android 对位。
 *
 * 纪律（风格卡 §3 原则）：
 *  - 「衬线是嗓音，无衬线是舞台手」—— 人或应用*说出*的一切是衬线，
 *    标注界面的一切是小号无衬线；
 *  - 字重分离说话人：你 = 半粗 Ink；应用 = 常规 Reply 灰（无气泡无
 *    名字，字重即身份）；
 *  - 数字位（计时 / 图表值）在消费点叠加等宽数字位（tabular figures）。
 */
val IvoryTideVoiceFont: FontFamily = FontFamily.Serif

/** 小 UI 位字族（caption / meta / filter / chart label，≤16sp）。 */
val IvoryTideUiFont: FontFamily = FontFamily.SansSerif
