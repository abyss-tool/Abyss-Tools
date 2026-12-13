package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.designsystem.R

/**
 * N-UI-009 §4 · Rajdhani 拉丁子集字族（SIL OFL 1.1，三字重合计 ≤200KB）。
 *
 *  - 只覆盖拉丁与数字；中文 / emoji 由系统 fallback（不新增中文字体资产，
 *    规避 APK 体积与 CJK 字形授权面）；
 *  - 仅用于展示标题 / 标签（display / headline / title / label）；正文
 *    [FontFamily.SansSerif] 基座保持系统字体，数据读数一律 Monospace；
 *  - Rajdhani 不承诺 `tnum` 特性 —— 需要逐位对齐的数值（读数 / 编号 /
 *    校验和）全部走 [HudMono] / [HudTextRole] 的等宽档（§4.1 约束）。
 */
internal val HudRajdhani: FontFamily = FontFamily(
    Font(R.font.rajdhani_regular, weight = FontWeight.Normal),
    Font(R.font.rajdhani_semibold, weight = FontWeight.SemiBold),
    Font(R.font.rajdhani_bold, weight = FontWeight.Bold),
)

/**
 * 赛博朋克 2077 HUD 字阶（N-UI-009 §4.2 修订版）：标题 / 标签走 Rajdhani
 * 窄体机械字面，数据读数走等宽，正文保持系统常规字面。
 *
 * 只改本 HUD 作用域内的 [Typography] 派生（字族 / 字重 / 字距），**不动**
 * M3 十五级的 fontSize / lineHeight（控制全局布局风险），不动 AbyssTheme
 * 的全局 M3 基线。
 *
 *  - `display*` / `headline*` / `title*` / `label*` → Rajdhani（英文窄体
 *    机械字面；中文自动系统回退，字距对回退字形同样生效，中文标题若过松
 *    由消费面下沉英文副标解决）；
 *  - `body*` → 保持 M3 基座原样（系统正文字体，不加字距 —— 避免长中文
 *    段落的机械字宽与松排影响阅读）；
 *  - 等宽 / tnum 只经 [HudTextRole]（Data / DataHero / Code）与既有
 *    [hudMonoStyle] 消费，不再整档等宽化；
 *  - 英文标签大写由调用方预置大写字符串（不依赖 Locale 自动转换）；如必须
 *    转换使用 `Locale.ROOT`（§4.4）。
 */
internal fun hudTypography(base: Typography): Typography = Typography(
    displayLarge = base.displayLarge.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.20.sp,
    ),
    displayMedium = base.displayMedium.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.20.sp,
    ),
    displaySmall = base.displaySmall.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.25.sp,
    ),
    headlineLarge = base.headlineLarge.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.20.sp,
    ),
    headlineMedium = base.headlineMedium.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.25.sp,
    ),
    headlineSmall = base.headlineSmall.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.30.sp,
    ),
    titleLarge = base.titleLarge.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.25.sp,
    ),
    titleMedium = base.titleMedium.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.35.sp,
    ),
    titleSmall = base.titleSmall.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.45.sp,
    ),
    // 正文：系统字体 + M3 原字距（§4.2 规则：body 不使用 Rajdhani、不加
    // 字距，避免中文行距被拉散；长段落可读性优先）。
    bodyLarge = base.bodyLarge,
    bodyMedium = base.bodyMedium,
    bodySmall = base.bodySmall,
    labelLarge = base.labelLarge.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.70.sp,
    ),
    labelMedium = base.labelMedium.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.90.sp,
    ),
    labelSmall = base.labelSmall.copy(
        fontFamily = HudRajdhani,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.10.sp,
    ),
)
