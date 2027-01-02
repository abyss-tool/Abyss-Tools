package com.abyss.tools.core.designsystem.theme.base

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.designsystem.theme.ThemeOptionChoice
import com.abyss.tools.core.designsystem.theme.ThemeOptionSpec
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues

/**
 * 初始主题强调色（LG-ACC-001）：初始主题的「主题玩法」选项 —— 负责人指令
 * 「原始主题增加多种颜色可改变」。
 *
 * 「经典」为默认档 —— 色板逐字等于 BASE（DC-026 冻结面零触碰，默认不变）；
 * 其余档以种子色经 [AccentColorMath]（OKLCH）派生 primary 色族，其余角色
 * 沿用 BASE。明度档对齐 BASE 的量级（浅色 primary L≈0.50 / 深色 L≈0.80，
 * 容器 0.92 / 0.30），并沿明度轴搜索直到 on 色对比度 ≥ 4.5（WCAG AA）——
 * on 色取向沿用 M3 惯例（浅色档白字 / 深色档墨字），不手调色表。
 */
object BaseAccentScheme {

    const val OPTION_KEY = "base_accent"
    const val CLASSIC = "classic"

    private const val WHITE = 0xFFFFFFFFL
    private const val INK = 0xFF101418L
    private const val DARK_ON_CONTAINER = 0xFFFBFDFFL

    private const val MIN_CONTRAST = 4.5

    /** 浅色档起始明度 / 深色档起始明度（对齐 BASE：0.464 / 0.805 的量级）。 */
    private const val LIGHT_PRIMARY_L = 0.50
    private const val DARK_PRIMARY_L = 0.80
    private const val LIGHT_CONTAINER_L = 0.92
    private const val DARK_CONTAINER_L = 0.30

    /** 明度搜索步长与上限（对比度不达标时沿明度轴靠近 / 远离 on 色）。 */
    private const val L_STEP = 0.02
    private const val L_SEARCH_STEPS = 14

    /** 容器色度 = 种子色度 × 该系数（BASE：0.090 → 0.045，约一半）。 */
    private const val CONTAINER_CHROMA_SCALE = 0.55

    /** 种子色（sRGB ARGB）：色相环等间隔取点，避开 BASE 主色（239°）的近邻重复。 */
    internal val SEEDS: List<Seed> = listOf(
        Seed(CLASSIC, "经典", 0x00000000L),
        Seed("azure", "碧蓝", 0xFF2F80EDL),
        Seed("cyan", "青", 0xFF00A3A3L),
        Seed("emerald", "翠", 0xFF1F9D6BL),
        Seed("amber", "琥珀", 0xFFD97706L),
        Seed("crimson", "绯", 0xFFDC2626L),
        Seed("rose", "玫", 0xFFDB2777L),
        Seed("violet", "堇", 0xFF7C3AEDL),
        Seed("indigo", "靛", 0xFF4F46E5L),
    )

    internal data class Seed(val id: String, val label: String, val argb: Long)

    /** primary 色族（sRGB ARGB，不含 alpha 位以外的信息损失）。 */
    internal data class AccentFamily(
        val primary: Long,
        val onPrimary: Long,
        val primaryContainer: Long,
        val onPrimaryContainer: Long,
        val inversePrimary: Long,
    )

    /**
     * 由种子色派生 primary 色族：色相 / 色度取种子，明度沿 OKLCH L 轴取档；
     * on 色取白 / 墨（浅色档偏白、深色档偏墨），对比度不足时沿明度轴搜索。
     */
    internal fun accentFamily(seedArgb: Long, isDark: Boolean): AccentFamily {
        val seed = AccentColorMath.argbToOklch(seedArgb)
        val hue = seed.h
        val chroma = seed.c
        val preferredOn = if (isDark) INK else WHITE
        val oppositeOn = if (isDark) WHITE else INK

        fun primaryAt(l: Double) = AccentColorMath.oklchToArgb(l, chroma, hue)
        fun containerAt(l: Double) = AccentColorMath.oklchToArgb(l, chroma * CONTAINER_CHROMA_SCALE, hue)

        // 沿明度轴搜索直到首选 on 色达标（浅色档压暗、深色档提亮）；到上限仍未达标时取对比度更高的一侧。
        var primaryL = if (isDark) DARK_PRIMARY_L else LIGHT_PRIMARY_L
        var primary = primaryAt(primaryL)
        var steps = 0
        while (AccentColorMath.contrastRatio(primary, preferredOn) < MIN_CONTRAST && steps < L_SEARCH_STEPS) {
            primaryL = if (isDark) primaryL + L_STEP else primaryL - L_STEP
            primary = primaryAt(primaryL)
            steps++
        }
        val onPrimary = if (AccentColorMath.contrastRatio(primary, preferredOn) >= AccentColorMath.contrastRatio(primary, oppositeOn)) {
            preferredOn
        } else {
            oppositeOn
        }

        var containerL = if (isDark) DARK_CONTAINER_L else LIGHT_CONTAINER_L
        var container = containerAt(containerL)
        steps = 0
        val preferredContainerOn = if (isDark) DARK_ON_CONTAINER else INK
        while (AccentColorMath.contrastRatio(container, preferredContainerOn) < MIN_CONTRAST && steps < L_SEARCH_STEPS) {
            containerL = if (isDark) containerL - L_STEP else containerL + L_STEP
            container = containerAt(containerL)
            steps++
        }
        val onPrimaryContainer = if (AccentColorMath.contrastRatio(container, preferredContainerOn) >= MIN_CONTRAST) {
            preferredContainerOn
        } else {
            if (AccentColorMath.contrastRatio(container, WHITE) >= AccentColorMath.contrastRatio(container, INK)) WHITE else INK
        }

        val inversePrimary = primaryAt(if (isDark) LIGHT_PRIMARY_L else DARK_PRIMARY_L)
        return AccentFamily(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = container,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = inversePrimary,
        )
    }

    /**
     * 以派生色族覆盖 base 的 primary 色族 + surfaceTint（M3 高层级表面
     * surfaceColorAtElevation 的着色源，与 HUD 强调色同口径 HudColorScheme.kt）；
     * 其余角色沿用 base（DC-026 冻结表不变）。
     */
    internal fun apply(family: AccentFamily, base: ColorScheme): ColorScheme = base.copy(
        primary = Color(family.primary),
        onPrimary = Color(family.onPrimary),
        primaryContainer = Color(family.primaryContainer),
        onPrimaryContainer = Color(family.onPrimaryContainer),
        inversePrimary = Color(family.inversePrimary),
        surfaceTint = Color(family.primary),
    )

    /** 选项规格（设置页通用选择条直接消费；默认 = 经典 BASE）。 */
    fun option(basePrimaryArgb: Long): ThemeOptionSpec = ThemeOptionSpec(
        key = OPTION_KEY,
        title = "强调色",
        defaultChoiceId = CLASSIC,
        choices = SEEDS.map { seed ->
            ThemeOptionChoice(
                id = seed.id,
                label = seed.label,
                swatch = Color(if (seed.id == CLASSIC) basePrimaryArgb else seed.argb),
            )
        },
    )

    /** 裁决入口：经典 / 未知 → BASE 原样；其余 → 算法派生。 */
    fun resolve(options: ThemeOptionValues, isDark: Boolean, base: ColorScheme, basePrimaryArgb: Long): ColorScheme {
        val choice = option(basePrimaryArgb).choice(options)
        if (choice.id == CLASSIC) return base
        val seed = SEEDS.firstOrNull { it.id == choice.id } ?: return base
        return apply(accentFamily(seed.argb, isDark), base)
    }
}
