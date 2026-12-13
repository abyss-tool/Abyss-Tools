package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.graphics.Color

/**
 * N-UI-009 §5.5 / FR-019 · 主题转场强制集中 token。
 *
 * 所有主题开关幕布的时长 / 颜色 / 条数**只允许**在本对象登记 —— 禁止
 * 散落字面量（`ui_token_lint` 对 designsystem 豁免是 token 定义层的
 * 豁免，不是散写许可）。
 *
 * 时间轴（§5.5）：
 *  - 开启：CoverMs 80 + HoldMs 40 + RevealMs 280 + SettleMs 40 ≈ 440ms；
 *  - 关闭：CoverMs 80 + HoldMs 40 + RevealOffMs 260 + SettleMs 40 ≈ 420ms。
 *
 * 视觉红线（§5.5）：以黑为主，不以全屏红 / 白闪烁制造刺激；故障切片最
 * 多一次事件内 [MaxGlitchSlices] 条、2 帧，确定性模式（禁 `Random`）；
 * 禁止频闪（单次事件 ≤ [MaxFlashCount] 次闪且无循环）；覆盖层颜色为
 * 固定 cyber tokens，不随即将切换的主题跳动；不截屏、不持有全屏
 * Bitmap（§8.2 性能红线）。
 */
object HudTransitionTokens {

    /** 幕布覆盖时长（FULL 档）。 */
    const val CoverMs = 80

    /** 全黑稳定时长（必须跨至少 1 帧；由 SWAPPING 换帧等待承接）。 */
    const val HoldMs = 40

    /** 开启揭示时长。 */
    const val RevealMs = 280

    /** 关闭揭示时长（§附录 A.5：与开启区分，避免 260/280 混用）。 */
    const val RevealOffMs = 260

    /** 总收口（状态行淡出）。 */
    const val SettleMs = 40

    /** SWAPPING 换帧等待（≥1 帧、建议 2 帧：60fps 两帧 ≈ 33ms）。 */
    const val SwapSettleMs = 32

    /** COVERING 回执超时 → fail-open：立即提交目标主题并进入 REVEALING。 */
    const val CoverTimeoutMs = 250

    /** REVEALING 回执超时 → 直接 IDLE（不移除页面、不改导航）。 */
    const val RevealTimeoutMs = 500

    /** 减弱动效 / STATIC / HIGH_CONTRAST 档唯一允许的淡出上限（D-09）。 */
    const val ReducedFadeMs = 120

    /** 近黑幕布底色（不使用纯白闪屏）。 */
    val OverlayBlack = Color(0xFF030406)

    /** 结构扫描线（固定 token，不随主题跳动）。 */
    val ScanRed = HudTokens.Red

    /** 同步 / 数据线。 */
    val ScanCyan = HudTokens.Cyan

    /** 极少量刻度（固定荧光黄，不参与强调色轮换）。 */
    val ScanYellow = Color(0xFFFCEE0A)

    /** 揭示横条（百叶）数量。 */
    const val BlindCount = 12

    /** 单次事件最多故障切片数（不循环）。 */
    const val MaxGlitchSlices = 3

    /** 单次事件最大闪烁次数（禁止频闪）。 */
    const val MaxFlashCount = 2

    /** 百叶揭示的边缘迟滞系数（中心先开、边缘后开）。 */
    const val BlindStagger = 0.6f

    /** 上缘红轨高度。 */
    const val RailHeightDp = 3

    /** 中部同步线高度。 */
    const val SyncLineHeightDp = 2
}
