package com.abyss.tools.core.designsystem.theme.base

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.designsystem.theme.AbyssDarkColors
import com.abyss.tools.core.designsystem.theme.AbyssLightColors
import com.abyss.tools.core.designsystem.theme.ThemeOptionValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * LG-ACC-001 · 初始主题强调色单测（纯 JVM）：
 *  1. 经典 = BASE 原样（默认档零回归，含未知 / 空 id 的 fail-closed 回落）；
 *  2. 每个种子色的明暗两档 on 色对比度 ≥ 4.5（WCAG AA）；
 *  3. 只动 primary 色族，其余角色与 BASE 逐项相等；
 *  4. 明暗档同色相（种子色相），深色档 primary 更亮（对齐 BASE 的明度量级）。
 */
class BaseAccentSchemeTest {

    private val basePrimary = AppearanceContract.BASE_LIGHT_ARGB.getValue("primary")

    private val seeds = BaseAccentScheme.SEEDS.filter { it.id != BaseAccentScheme.CLASSIC }

    private fun argbOf(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

    @Test
    fun `classic keeps the frozen BASE palette`() {
        for (isDark in listOf(false, true)) {
            val base = if (isDark) AbyssDarkColors else AbyssLightColors
            assertSame(base, BaseAccentScheme.resolve(ThemeOptionValues(), isDark, base, basePrimary))
            assertSame(base, BaseAccentScheme.resolve(ThemeOptionValues(mapOf(BaseAccentScheme.OPTION_KEY to "unknown")), isDark, base, basePrimary))
        }
        val option = BaseAccentScheme.option(basePrimary)
        assertEquals(BaseAccentScheme.OPTION_KEY, option.key)
        assertEquals("classic", option.defaultChoiceId)
        assertEquals("classic", option.choice(ThemeOptionValues()).id)
        assertEquals("经典", option.choices.first().label)
        assertEquals(Color(basePrimary), option.choices.first().swatch)
        // 候选项 id 唯一。
        assertEquals(option.choices.size, option.choices.map { it.id }.toSet().size)
    }

    @Test
    fun `every seed keeps on-colour contrast at WCAG AA`() {
        for (seed in seeds) {
            for (isDark in listOf(false, true)) {
                val family = BaseAccentScheme.accentFamily(seed.argb, isDark)
                val onPrimary = AccentColorMath.contrastRatio(family.primary, family.onPrimary)
                val onContainer = AccentColorMath.contrastRatio(family.primaryContainer, family.onPrimaryContainer)
                assertTrue("${seed.id} dark=$isDark onPrimary=$onPrimary", onPrimary >= 4.5)
                assertTrue("${seed.id} dark=$isDark onPrimaryContainer=$onContainer", onContainer >= 4.5)
                // on 色只取白 / 墨 / 深色档容器近白（不产生第三种前景色）。
                assertTrue(family.onPrimary == 0xFFFFFFFFL || family.onPrimary == 0xFF101418L)
                assertTrue(
                    family.onPrimaryContainer == 0xFF101418L ||
                        family.onPrimaryContainer == 0xFFFFFFFFL ||
                        family.onPrimaryContainer == 0xFFFBFDFFL,
                )
            }
        }
    }

    @Test
    fun `accent touches only the primary family`() {
        for (seed in seeds) {
            for (isDark in listOf(false, true)) {
                val base = if (isDark) AbyssDarkColors else AbyssLightColors
                val family = BaseAccentScheme.accentFamily(seed.argb, isDark)
                val scheme = BaseAccentScheme.apply(family, base)
                // primary 色族 + 高层级表面着色源随之走（不留旧 BASE 蓝的 elevation 色）。
                assertEquals(Color(family.primary), scheme.primary)
                assertEquals(Color(family.primary), scheme.surfaceTint)
                assertEquals(base.background, scheme.background)
                assertEquals(base.onBackground, scheme.onBackground)
                assertEquals(base.surface, scheme.surface)
                assertEquals(base.onSurface, scheme.onSurface)
                assertEquals(base.surfaceVariant, scheme.surfaceVariant)
                assertEquals(base.onSurfaceVariant, scheme.onSurfaceVariant)
                assertEquals(base.secondary, scheme.secondary)
                assertEquals(base.onSecondary, scheme.onSecondary)
                assertEquals(base.tertiary, scheme.tertiary)
                assertEquals(base.onTertiary, scheme.onTertiary)
                assertEquals(base.error, scheme.error)
                assertEquals(base.onError, scheme.onError)
                assertEquals(base.outline, scheme.outline)
                assertNotSame(base, scheme)
            }
        }
    }

    @Test
    fun `light and dark share the seed hue and match BASE lightness`() {
        val lightBaseL = AccentColorMath.argbToOklch(AppearanceContract.BASE_LIGHT_ARGB.getValue("primary")).l
        val darkBaseL = AccentColorMath.argbToOklch(AppearanceContract.BASE_DARK_ARGB.getValue("primary")).l
        for (seed in seeds) {
            val seedHue = AccentColorMath.argbToOklch(seed.argb).h
            val light = BaseAccentScheme.accentFamily(seed.argb, isDark = false)
            val dark = BaseAccentScheme.accentFamily(seed.argb, isDark = true)
            val lightHue = AccentColorMath.argbToOklch(light.primary).h
            val darkHue = AccentColorMath.argbToOklch(dark.primary).h
            assertTrue("${seed.id} light hue $lightHue vs $seedHue", abs(lightHue - seedHue) < 2.0)
            assertTrue("${seed.id} dark hue $darkHue vs $seedHue", abs(darkHue - seedHue) < 2.0)
            // 明度档与 BASE 同量级（浅色 ±0.08、深色 ±0.05），深色档恒比浅色档亮。
            assertTrue(abs(AccentColorMath.argbToOklch(light.primary).l - lightBaseL) < 0.08)
            assertTrue(abs(AccentColorMath.argbToOklch(dark.primary).l - darkBaseL) < 0.05)
            assertTrue(AccentColorMath.argbToOklch(dark.primary).l > AccentColorMath.argbToOklch(light.primary).l)
            // 浅色档白字 / 深色档墨字（M3 惯例，BASE 同款）。
            assertEquals(0xFFFFFFFFL, light.onPrimary)
            assertEquals(0xFF101418L, dark.onPrimary)
            // 容器：浅色档近白底墨字、深色档深底近白字。
            assertEquals(0xFF101418L, light.onPrimaryContainer)
            assertEquals(0xFFFBFDFFL, dark.onPrimaryContainer)
            // 种子之间不撞色。
        }
        val lightPrimaries = seeds.map { argbOf(Color(BaseAccentScheme.accentFamily(it.argb, false).primary)) }
        assertEquals(seeds.size, lightPrimaries.toSet().size)
        assertTrue(lightPrimaries.none { it == AppearanceContract.BASE_LIGHT_ARGB.getValue("primary") })
        assertNotEquals(BaseAccentScheme.accentFamily(seeds[0].argb, false), BaseAccentScheme.accentFamily(seeds[0].argb, true))
    }
}
