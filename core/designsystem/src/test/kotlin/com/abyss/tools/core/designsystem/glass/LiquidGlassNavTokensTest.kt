package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LG-NAV-001 液态玻璃导航栏实验版 —— 设计令牌 / 纯函数契约单测（纯 JVM）。
 *
 * 诚实边界：折射 / 高光的**渲染观感**需真机 GPU（QA 通道）；本测试钉死：
 *  1. 渲染档裁决（玻璃总闸 = 用户的逃生口）；
 *  2. 液滴变薄的面积守恒曲线与钳位；
 *  3. 薄膜取色（随主题色 × 明暗档不透明度，不另造第二套色温）；
 *  4. 折射能力口径（RuntimeShader = Android 13 起）；
 *  5. 两枚材质样式可构建且按压缩放在 Haze 允许域内；
 *  6. 几何层级：盒高沿用内容净空 token，外壳 < 盒高，液滴 < 外壳。
 */
class LiquidGlassNavTokensTest {

    private val surface = Color(0xFF112233)
    private val primary = Color(0xFF334455)

    @Test
    fun `render mode follows the glass master switch`() {
        assertEquals(LiquidNavRenderMode.GLASS, resolveLiquidNavRenderMode(glassEnabled = true))
        assertEquals(LiquidNavRenderMode.SOLID, resolveLiquidNavRenderMode(glassEnabled = false))
    }

    @Test
    fun `lens squash conserves area and clamps out of range stretch`() {
        assertEquals(1f, resolveLiquidLensSquash(0f), 1e-6f)
        assertEquals(1f - LiquidGlassTokens.LensSquash, resolveLiquidLensSquash(1f), 1e-6f)
        // 越界实夹：负拉伸 / 超量拉伸不得越出曲线两端
        assertEquals(1f, resolveLiquidLensSquash(-0.5f), 1e-6f)
        assertEquals(1f - LiquidGlassTokens.LensSquash, resolveLiquidLensSquash(3f), 1e-6f)
        // 单调递减（越拉伸越薄）
        var prev = 1f
        var s = 0f
        while (s <= 1f) {
            val v = resolveLiquidLensSquash(s)
            assertTrue("squash must be monotonic at $s", v <= prev)
            prev = v
            s += 0.1f
        }
    }

    @Test
    fun `tints derive from theme colours`() {
        // sRGB Color.copy(alpha) 把 alpha 量化到 8 位（0.30f → 77/255 ≈ 0.302）：
        // alpha 断言容差取一个量化步长；rgb 不受影响（不另造第二套色温）。
        val alphaQuant = 1f / 255f + 1e-6f
        val light = resolveLiquidShellTint(surface, dark = false)
        val dark = resolveLiquidShellTint(surface, dark = true)
        assertEquals(LiquidGlassTokens.ShellTintAlphaLight, light.alpha, alphaQuant)
        assertEquals(LiquidGlassTokens.ShellTintAlphaDark, dark.alpha, alphaQuant)
        assertEquals(surface.red, light.red, 1e-4f)
        assertEquals(surface.green, light.green, 1e-4f)
        assertEquals(surface.blue, light.blue, 1e-4f)
        val lens = resolveLiquidLensTint(primary)
        assertEquals(LiquidGlassTokens.LensTintAlpha, lens.alpha, alphaQuant)
        assertEquals(primary.red, lens.red, 1e-4f)
        assertEquals(LiquidGlassTokens.ShellFallbackAlpha, resolveLiquidSolidSurface(surface).alpha, alphaQuant)
    }

    @Test
    fun `refraction availability matches the RuntimeShader floor`() {
        assertFalse(resolveLiquidRefractionAvailable(30))
        assertFalse(resolveLiquidRefractionAvailable(32))
        assertTrue(resolveLiquidRefractionAvailable(33))
        assertTrue(resolveLiquidRefractionAvailable(36))
    }

    @Test
    fun `styles build and press scales stay in the allowed domain`() {
        val shell = liquidShellStyle(dark = false, tintColor = surface, fallbackColor = Color.Gray)
        assertTrue(shell !== liquidShellStyle(dark = true, tintColor = surface, fallbackColor = Color.Gray))
        val lens = liquidLensStyle(
            dark = true,
            tintColor = primary,
            fallbackColor = Color.Gray,
            pressTo = snap(),
            pressFrom = snap(),
        )
        assertTrue(lens !== shell)
        // Haze 交互缩放允许域：0 < scale <= 1.2
        assertTrue(LiquidGlassTokens.LensPressScaleX > 0f && LiquidGlassTokens.LensPressScaleX <= 1.2f)
        assertTrue(LiquidGlassTokens.LensPressScaleY > 0f && LiquidGlassTokens.LensPressScaleY <= 1.2f)
        assertTrue(LiquidGlassTokens.GlyphPressScale in 0f..1f)
        assertTrue(LiquidGlassTokens.LensPressLight in 0f..1f)
        assertTrue(LiquidGlassTokens.LensPressRefraction in 0f..2f)
    }

    @Test
    fun `geometry keeps the content clearance token and nests`() {
        assertEquals(AbyssBottomBarHeight, LiquidGlassTokens.BoxHeight)
        assertTrue(LiquidGlassTokens.ShellHeight < LiquidGlassTokens.BoxHeight)
        assertTrue(LiquidGlassTokens.LensHeight < LiquidGlassTokens.ShellHeight)
        // 液滴包得住字形块：图标 + 间距 + 标签行
        assertTrue(LiquidGlassTokens.LensHeight > LiquidGlassTokens.IconSize + 16.dp)
    }
}
