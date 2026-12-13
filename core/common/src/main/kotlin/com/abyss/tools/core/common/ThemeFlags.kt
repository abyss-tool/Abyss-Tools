package com.abyss.tools.core.common

/**
 * ARC-014 D-1 · ARC-015 D-1 · ARC-016 D-1 主题档互斥裁决（纯函数，写入侧单点）。
 *
 * 裁决语义（「后开者胜」）：
 *  - 开启一档 → 其余档强制关闭（无论原先是否开启）；
 *  - 关闭一档 → 其余档保持不动（关闭不产生连带效应）；
 *  - 全局仅五个合法态：`(false, false, false, false)`（默认 M3E 玻璃）/
 *    `(true, false, false, false)`（Mono）/ `(false, true, false, false)`（赛博）/
 *    `(false, false, true, false)`（演出海报 Stompbox）/
 *    `(false, false, false, true)`（毛线计数 Tuft Tally）；任意两档
 *    同开为非法组合，经任意一次写入后必然消失。
 *
 * 设置仓储的 `monoTheme` / `cyberpunkTheme` / `stompboxTheme` /
 * `tuftTheme` 四个 setter 都必须经由本裁决落值（单一事实源，fail-closed：
 * 非法组合在单测矩阵中被拒绝）。读取侧不再二次裁决 —— 主题装配 `when {}` 分支
 * 顺序（mono 优先）构成防御性兜底：即使持久化层被外部写入坏值，界面
 * 也收敛到确定性档位。
 *
 * 放置 core:common（纯 JVM，可单测）：与 [PagingShellMode] /
 * [RenderSafeMode] 同为「模式档位判定内核」先例。
 */
data class ThemeFlags(
    val mono: Boolean,
    val cyberpunk: Boolean,
    /** ARC-015 D-1：演出海报（Stompbox Gig）档 —— 第三主题档，缺省关。 */
    val stompbox: Boolean = false,

    /** ARC-016 D-1：毛线计数（Tuft Tally）档 —— 第四主题档，缺省关。 */
    val tuft: Boolean = false,
) {
    /** 合法态判定：任意两档同开非法 —— 供单测矩阵与防御性断言消费。 */
    val isLegal: Boolean
        get() = listOf(mono, cyberpunk, stompbox, tuft).count { it } <= 1
}

/** 写入侧裁决：切换单色档（后开者胜 —— 开单色即关赛博 / 海报 / 毛线计数）。 */
fun ThemeFlags.withMono(enabled: Boolean): ThemeFlags =
    if (enabled) copy(mono = true, cyberpunk = false, stompbox = false, tuft = false) else copy(mono = false)

/** 写入侧裁决：切换赛博档（后开者胜 —— 开赛博即关单色 / 海报 / 毛线计数）。 */
fun ThemeFlags.withCyberpunk(enabled: Boolean): ThemeFlags =
    if (enabled) copy(cyberpunk = true, mono = false, stompbox = false, tuft = false) else copy(cyberpunk = false)

/** 写入侧裁决：切换演出海报档（ARC-015 D-1 —— 开海报即关单色 / 赛博 / 毛线计数）。 */
fun ThemeFlags.withStompbox(enabled: Boolean): ThemeFlags =
    if (enabled) copy(stompbox = true, mono = false, cyberpunk = false, tuft = false) else copy(stompbox = false)

/** 写入侧裁决：切换毛线计数档（ARC-016 D-1 —— 后开者胜，开档即关其余三档）。 */
fun ThemeFlags.withTuft(enabled: Boolean): ThemeFlags =
    if (enabled) copy(tuft = true, mono = false, cyberpunk = false, stompbox = false) else copy(tuft = false)
