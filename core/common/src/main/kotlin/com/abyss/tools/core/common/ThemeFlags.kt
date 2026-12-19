package com.abyss.tools.core.common

/**
 * ARC-014 D-1 · ARC-015 D-1 · ARC-016 D-1 · ARC-017 D-1 · ARC-018 D-1 ·
 * ARC-019 D-1 · ARC-020 D-1 · ARC-021 D-1 主题档互斥裁决（纯函数，写入侧单点）。
 *
 * 裁决语义（「后开者胜」）：
 *  - 开启一档 → 其余档强制关闭（无论原先是否开启）；
 *  - 关闭一档 → 其余档保持不动（关闭不产生连带效应）；
 *  - 全局仅十个合法态：`(false × 9)`（默认 M3E 玻璃）+ 九个单开态
 *    （Mono / 赛博 / 演出海报 Stompbox / 毛线计数 Tuft Tally / 花环月桂
 *    Posy Laurel / 余烬缎带 Ember Ribbon / 象牙潮汐 Ivory Tide / 潮灯
 *    Tide Lamp / 糖果转盘 Candy Wheel）；任意两档同开为非法组合，经
 *    任意一次写入后必然消失。
 *
 * 设置仓储的 `monoTheme` / `cyberpunkTheme` / `stompboxTheme` /
 * `tuftTheme` / `posyTheme` / `emberTheme` / `ivoryTheme` / `tideLampTheme`
 * / `candyWheelTheme` 九个 setter 都必须经由本裁决落值（单一事实源，
 * fail-closed：非法组合在单测矩阵中被拒绝）。读取侧不再二次裁决 ——
 * 主题装配 `when {}` 分支顺序（mono 优先）构成防御性兜底：即使
 * 持久化层被外部写入坏值，界面也收敛到确定性档位。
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

    /** ARC-017 D-1：花环月桂（Posy Laurel）档 —— 第五主题档，缺省关。 */
    val posy: Boolean = false,

    /** ARC-018 D-1：余烬缎带（Ember Ribbon）档 —— 第六主题档，缺省关。 */
    val ember: Boolean = false,

    /** ARC-019 D-1：象牙潮汐（Ivory Tide）档 —— 第七主题档，缺省关。 */
    val ivory: Boolean = false,

    /** ARC-020 D-1：潮灯（Tide Lamp）档 —— 第八主题档，缺省关。 */
    val tideLamp: Boolean = false,

    /** ARC-021 D-1：糖果转盘（Candy Wheel）档 —— 第九主题档，缺省关。 */
    val candyWheel: Boolean = false,
) {
    /** 合法态判定：任意两档同开非法 —— 供单测矩阵与防御性断言消费。 */
    val isLegal: Boolean
        get() = listOf(mono, cyberpunk, stompbox, tuft, posy, ember, ivory, tideLamp, candyWheel).count { it } <= 1
}

/** 写入侧裁决：切换单色档（后开者胜 —— 开单色即关赛博 / 海报 / 毛线计数 / 花环月桂 / 余烬缎带 / 象牙潮汐 / 潮灯 / 糖果转盘）。 */
fun ThemeFlags.withMono(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(mono = true, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = false)
    } else {
        copy(mono = false)
    }

/** 写入侧裁决：切换赛博档（后开者胜 —— 开赛博即关单色 / 海报 / 毛线计数 / 花环月桂 / 余烬缎带 / 象牙潮汐 / 潮灯 / 糖果转盘）。 */
fun ThemeFlags.withCyberpunk(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(cyberpunk = true, mono = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = false)
    } else {
        copy(cyberpunk = false)
    }

/** 写入侧裁决：切换演出海报档（ARC-015 D-1 —— 开海报即关其余八档）。 */
fun ThemeFlags.withStompbox(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(stompbox = true, mono = false, cyberpunk = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = false)
    } else {
        copy(stompbox = false)
    }

/** 写入侧裁决：切换毛线计数档（ARC-016 D-1 —— 后开者胜，开档即关其余八档）。 */
fun ThemeFlags.withTuft(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(tuft = true, mono = false, cyberpunk = false, stompbox = false, posy = false, ember = false, ivory = false, tideLamp = false, candyWheel = false)
    } else {
        copy(tuft = false)
    }

/** 写入侧裁决：切换花环月桂档（ARC-017 D-1 —— 后开者胜，开档即关其余八档）。 */
fun ThemeFlags.withPosy(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(posy = true, mono = false, cyberpunk = false, stompbox = false, tuft = false, ember = false, ivory = false, tideLamp = false, candyWheel = false)
    } else {
        copy(posy = false)
    }

/** 写入侧裁决：切换余烬缎带档（ARC-018 D-1 —— 后开者胜，开档即关其余八档）。 */
fun ThemeFlags.withEmber(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(ember = true, mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ivory = false, tideLamp = false, candyWheel = false)
    } else {
        copy(ember = false)
    }

/** 写入侧裁决：切换象牙潮汐档（ARC-019 D-1 —— 后开者胜，开档即关其余八档）。 */
fun ThemeFlags.withIvory(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(ivory = true, mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, tideLamp = false, candyWheel = false)
    } else {
        copy(ivory = false)
    }

/** 写入侧裁决：切换潮灯档（ARC-020 D-1 —— 后开者胜，开档即关其余八档）。 */
fun ThemeFlags.withTideLamp(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(tideLamp = true, mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, candyWheel = false)
    } else {
        copy(tideLamp = false)
    }

/** 写入侧裁决：切换糖果转盘档（ARC-021 D-1 —— 后开者胜，开档即关其余八档）。 */
fun ThemeFlags.withCandyWheel(enabled: Boolean): ThemeFlags =
    if (enabled) {
        copy(candyWheel = true, mono = false, cyberpunk = false, stompbox = false, tuft = false, posy = false, ember = false, ivory = false, tideLamp = false)
    } else {
        copy(candyWheel = false)
    }
