package com.abyss.tools.core.designsystem.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.theme.AbyssDarkColors
import com.abyss.tools.core.designsystem.theme.AbyssLightColors
import com.abyss.tools.core.designsystem.theme.base.AccentColorMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LG-NAV-002 液态玻璃导航栏实验版 —— 令牌 / 渲染档 / 链接入口纯函数契约（纯 JVM）。
 * 光学取值契约见 LiquidOpticsTest，动效见 LiquidDropMotionTest，组合与语义见 LiquidGlassBarTest。
 */
class LiquidGlassNavTest {

    private val surface = Color(0xFF112233)

    @Test
    fun `bottom bar owner order keeps liquid nav last`() {
        // Mono 与七档主题专属底栏都在实验栏之前接管；全不在场时实验栏才接管默认玻璃底栏。
        val clear = isBottomBarOwnedBeforeLiquidNav(false, false, false, false, false, false, false, false)
        assertFalse(clear)
        val flags = listOf("mono", "stompbox", "tuft", "posy", "ember", "ivory", "tideLamp", "candyWheel")
        flags.forEachIndexed { index, _ ->
            val args = BooleanArray(flags.size).also { it[index] = true }
            assertTrue(
                "owner #${flags[index]} must preempt",
                isBottomBarOwnedBeforeLiquidNav(args[0], args[1], args[2], args[3], args[4], args[5], args[6], args[7]),
            )
        }
    }

    @Test
    fun `render mode follows the glass master switch`() {
        assertEquals(LiquidNavRenderMode.GLASS, resolveLiquidNavRenderMode(glassEnabled = true))
        assertEquals(LiquidNavRenderMode.SOLID, resolveLiquidNavRenderMode(glassEnabled = false))
    }

    @Test
    fun `refraction availability matches the RuntimeShader floor`() {
        assertFalse(resolveLiquidRefractionAvailable(30))
        assertFalse(resolveLiquidRefractionAvailable(32))
        assertTrue(resolveLiquidRefractionAvailable(33))
        assertTrue(resolveLiquidRefractionAvailable(36))
    }

    @Test
    fun `solid fallbacks keep theme colours with token alpha`() {
        // sRGB Color.copy(alpha) 把 alpha 量化到 8 位：容差取一个量化步长。
        val alphaQuant = 1f / 255f + 1e-6f
        val shell = resolveLiquidSolidSurface(surface)
        assertEquals(LiquidGlassTokens.ShellFallbackAlpha, shell.alpha, alphaQuant)
        assertEquals(surface.red, shell.red, 1e-4f)
        val secondaryContainer = Color(0xFFABCDEF)
        val lens = resolveLiquidSolidLens(secondaryContainer)
        assertEquals(LiquidGlassTokens.SolidLensAlpha, lens.alpha, alphaQuant)
        assertEquals(secondaryContainer.blue, lens.blue, 1e-4f)
    }

    @Test
    fun `solid droplet keeps the selected glyph readable in both BASE schemes`() {
        // 实底档选中字形 = primary；液滴 = secondaryContainer @0.9 叠在实底面 @0.92 上（页面底色再垫一层）。
        for (scheme in listOf(AbyssLightColors, AbyssDarkColors)) {
            val backdrop = resolveLiquidSolidSurface(scheme.surface).compositeOver(scheme.background)
            val lens = resolveLiquidSolidLens(scheme.secondaryContainer).compositeOver(backdrop)
            val ratio = AccentColorMath.contrastRatio(lens.toArgb().toLong(), scheme.primary.toArgb().toLong())
            assertTrue("contrast=$ratio", ratio >= 4.5)
        }
    }

    @Test
    fun `geometry keeps the content clearance token`() {
        assertEquals(AbyssBottomBarHeight, LiquidGlassTokens.BoxHeight)
        // 液滴包得住字形块：图标 + 间距 + 标签行，且低于各容器高度。
        assertTrue(resolveDropSpec(LiquidDropStyle.BEAD).height > LiquidGlassTokens.IconSize + 16.dp)
        assertTrue(resolveDropSpec(LiquidDropStyle.BEAD).height < resolveContainerSpec(LiquidContainerStyle.ISLAND).height)
    }

    @Test
    fun `style ids resolve fail closed to the mainstream defaults`() {
        assertEquals(LiquidContainerStyle.FLOATING, resolveLiquidContainerStyle(null))
        assertEquals(LiquidContainerStyle.FLOATING, resolveLiquidContainerStyle("nope"))
        assertEquals(LiquidContainerStyle.DOCK, resolveLiquidContainerStyle("DOCK"))
        assertEquals(LiquidDropStyle.LENS, resolveLiquidDropStyle(null))
        assertEquals(LiquidDropStyle.BEAD, resolveLiquidDropStyle("BEAD"))
        assertEquals(LiquidDropStyle.LENS, resolveLiquidDropStyle(""))
        // 主流默认档与默认调优值单一事实源。
        assertEquals(LiquidContainerStyle.FLOATING, LiquidNavDefaults.CONTAINER)
        assertEquals(LiquidDropStyle.LENS, LiquidNavDefaults.DROP)
        assertEquals(LiquidNavDefaults.CLARITY, LiquidNavTuning.Default.clarity, 0f)
        assertEquals(LiquidNavDefaults.ICON_LENS_STRENGTH, LiquidNavTuning.Default.iconLensStrength, 0f)
        assertEquals(LiquidNavDefaults.FLUIDITY, LiquidNavTuning.Default.fluidity, 0f)
        assertEquals(LiquidNavDefaults.RIM_GAIN, LiquidNavTuning.Default.rimGain, 0f)
        assertTrue(LiquidNavDefaults.ICON_LENS)
        // 默认调优 = 默认规格（零漂移）。
        assertEquals(resolveContainerSpec(LiquidContainerStyle.FLOATING).blurDp, resolveContainerSpec(LiquidContainerStyle.FLOATING, LiquidNavTuning.Default.clarity, LiquidNavTuning.Default.rimGain).blurDp, 0.0)
    }


    @Test
    fun `slider mappings centre on the style base`() {
        // LG-NAV-003：滑杆 0..1，默认居中 = 档位基准；NaN 回默认。
        assertEquals(1f, resolveLiquidTintGain(0.5f), 1e-6f)
        assertEquals(0f, resolveLiquidTintGain(0f), 1e-6f)
        assertEquals(2f, resolveLiquidTintGain(1f), 1e-6f)
        assertEquals(1f, resolveLiquidTintGain(Float.NaN), 1e-6f)
        assertEquals(1f, resolveLiquidDropScale(0.5f), 1e-6f)
        assertEquals(0.85f, resolveLiquidDropScale(0f), 1e-6f)
        assertEquals(1.15f, resolveLiquidDropScale(1f), 1e-6f)
        assertEquals(1f, resolveLiquidDropScale(Float.NaN), 1e-6f)
        assertEquals(0f, resolveLiquidMagnifyGain(LiquidNavDefaults.MAGNIFY), 1e-6f)
        assertEquals(0.25f, resolveLiquidMagnifyGain(1f), 1e-6f)
        assertEquals(0f, resolveLiquidMagnifyGain(Float.NaN), 1e-6f)
        assertEquals(1f, resolveLiquidImpactGain(LiquidNavDefaults.IMPACT), 1e-6f)
        assertEquals(0f, resolveLiquidImpactGain(0f), 1e-6f)
        assertEquals(2f, resolveLiquidImpactGain(1f), 1e-6f)
        assertEquals(1f, resolveLiquidImpactGain(Float.NaN), 1e-6f)
        assertEquals(LiquidNavDefaults.TINT, LiquidNavTuning.Default.tint, 0f)
        assertEquals(LiquidNavDefaults.DROP_SIZE, LiquidNavTuning.Default.dropSize, 0f)
        assertEquals(LiquidNavDefaults.MAGNIFY, LiquidNavTuning.Default.magnify, 0f)
        assertEquals(LiquidNavDefaults.IMPACT, LiquidNavTuning.Default.impact, 0f)
    }

    @Test
    fun `label mode resolves fail closed`() {
        assertEquals(LiquidNavLabelMode.ICON_LABEL, resolveLiquidNavLabelMode(null))
        assertEquals(LiquidNavLabelMode.ICON, resolveLiquidNavLabelMode("ICON"))
        assertEquals(LiquidNavDefaults.LABELS, resolveLiquidNavLabelMode("unknown"))
        assertEquals(2, LiquidNavLabelMode.entries.size)
    }
}
