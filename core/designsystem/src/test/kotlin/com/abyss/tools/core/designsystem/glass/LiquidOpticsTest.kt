package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow

/**
 * LG-NAV-002 液态玻璃光学 —— 算法契约单测（纯 JVM）。
 *
 * 诚实边界：光学参数的**观感**需真机 GPU（QA 通道）；本测试钉死：
 *  1. 物理量级（冕牌玻璃折射率 / 色散占比 / 菲涅尔）落在教科书区间；
 *  2. 圆帽几何（曲率半径 / 边缘倾角 / 可见折射环带）单调且自洽；
 *  3. Beer–Lambert 薄膜与出射位移的物理性质；
 *  4. 外观规格：数值域、档位序（水珠折射 > 透镜 > 光晕 = 0）、调优钳位与宿主边距。
 */
class LiquidOpticsTest {

    private val near = 1e-3

    @Test
    fun `cauchy index matches crown glass`() {
        assertEquals(1.5167, LiquidOptics.indexOfRefraction(LiquidOptics.LAMBDA_YELLOW_NM), 1e-4)
        assertTrue(LiquidOptics.indexOfRefraction(LiquidOptics.LAMBDA_BLUE_NM) > LiquidOptics.indexOfRefraction(LiquidOptics.LAMBDA_YELLOW_NM))
        assertTrue(LiquidOptics.indexOfRefraction(LiquidOptics.LAMBDA_YELLOW_NM) > LiquidOptics.indexOfRefraction(LiquidOptics.LAMBDA_RED_NM))
    }

    @Test
    fun `dispersion ratio is small for real material`() {
        val ratio = LiquidOptics.dispersionRatio(45.0)
        assertEquals(0.015, ratio, 0.003)
        assertEquals(0.0, LiquidOptics.dispersionRatio(0.0), 1e-9)
    }

    @Test
    fun `fresnel reflectance anchors and monotonicity`() {
        assertEquals(0.0423, LiquidOptics.fresnelReflectance(0.0), 2e-3)
        assertTrue(LiquidOptics.fresnelReflectance(89.9) > 0.85)
        var previous = -1.0
        var deg = 0.0
        while (deg < 90.0) {
            val r = LiquidOptics.fresnelReflectance(deg)
            assertTrue("R must grow toward grazing at $deg", r + 1e-9 >= previous)
            previous = r
            deg += 5.0
        }
        assertEquals(0.9577, LiquidOptics.TRANSMITTANCE_NORMAL, 2e-3)
    }

    @Test
    fun `cap curvature geometry`() {
        assertEquals(88.3333, LiquidOptics.curvatureRadiusDp(64.0, 6.0), near)
        assertEquals(Double.POSITIVE_INFINITY, LiquidOptics.curvatureRadiusDp(64.0, 0.0), 0.0)
        assertEquals(21.23, LiquidOptics.surfaceAngleDeg(32.0, 88.3333), 0.05)
        val slab = GlassSlab(64.0, 8.0, 2.0)
        assertEquals(6.0, slab.sagDp, near)
        assertEquals(88.3333, slab.radiusDp, near)
        assertEquals(0.1875, slab.depth.toDouble(), 1e-3)
    }

    @Test
    fun `exit shift and visible edge band`() {
        assertEquals(0.0, LiquidOptics.exitShiftDp(8.0, 0.0), 0.0)
        val curved = GlassSlab(64.0, 8.0, 2.0)
        assertTrue(LiquidOptics.exitShiftDp(8.0, curved.rimIncidenceDeg) > 0.8)
        assertTrue(LiquidOptics.exitShiftDp(16.0, curved.rimIncidenceDeg) > LiquidOptics.exitShiftDp(8.0, curved.rimIncidenceDeg))
        // 真实位移 ≈1dp → UI 按感知系数放大到 15..25dp；Haze 侧另按最短边一半封顶。
        val displacement = curved.displacementDp()
        assertTrue("displacement=$displacement", displacement in 15.0..25.0)
        // 可见环带：阈值越高带越窄；平板（矢高 0）无环带。
        val flat = GlassSlab(64.0, 8.0, 8.0)
        assertEquals(0.0, flat.edgeBandDp(LiquidOptics.CONTAINER_VISIBLE_SHIFT_DP), 0.0)
        val bandHalf = curved.edgeBandDp(0.5)
        assertTrue("band=$bandHalf", bandHalf in 10.0..20.0)
        assertTrue(curved.edgeBandDp(1.0) < bandHalf)
        assertTrue(curved.edgeBandDp(0.25) > bandHalf)
        // 水珠液滴申请位移 > 最短边一半（Haze 运行期按一半封顶——L1 如实登记，不是本规格能解的）。
        val bead = resolveDropSpec(LiquidDropStyle.BEAD)
        assertTrue("bead applies ${bead.displacementDp}", bead.displacementDp.value > bead.height.value / 2f)
        val lensDrop = resolveDropSpec(LiquidDropStyle.LENS)
        assertTrue("lens applies ${lensDrop.displacementDp}", lensDrop.displacementDp.value in 10.0..20.0)
        assertTrue(lensDrop.displacementDp.value < lensDrop.height.value / 2f)
        // 环带内（距边缘更远）位移低于阈值：x = 半弦 − 环带 处恰为阈值。
        val atBandEdge = LiquidOptics.surfaceAngleDeg(32.0 - bandHalf, curved.radiusDp)
        assertEquals(0.5, LiquidOptics.exitShiftDp(8.0, atBandEdge), 0.01)
    }

    @Test
    fun `beer lambert film opacity`() {
        assertEquals(0.0, LiquidOptics.beerLambertOpacity(0.0), 0.0)
        assertEquals(0.1131, LiquidOptics.beerLambertOpacity(8.0), 1e-3)
        assertTrue(LiquidOptics.beerLambertOpacity(9.0) > LiquidOptics.beerLambertOpacity(8.0))
        assertTrue(LiquidOptics.beerLambertOpacity(1e6) <= 1.0)
    }

    @Test
    fun `container specs stay in domain across styles`() {
        val specs = LiquidContainerStyle.entries.map { resolveContainerSpec(it) }
        assertEquals(3, specs.size)
        for (spec in specs) {
            assertTrue("${spec.style} strength=${spec.refractionStrength}", spec.refractionStrength in 0f..1f)
            assertTrue("${spec.style} depth", spec.depth in 0f..1f)
            assertTrue("${spec.style} chroma", spec.chroma in 0f..1f)
            assertTrue("${spec.style} rim", spec.rimIntensityLight in 0f..1f && spec.rimIntensityDark in 0f..1f)
            assertTrue("${spec.style} specular", spec.specularLight in 0f..1f && spec.specularDark in 0f..1f)
            assertTrue("${spec.style} tint", spec.tintOpacity in 0f..1f)
            // Haze：Edge 位移按最短边一半封顶 —— 本规格的申请值不越过该上限。
            assertTrue("${spec.style} displacement", spec.displacementDp.value <= spec.height.value / 2f)
            assertTrue("${spec.style} band", spec.edgeBandDp.value > 0f && spec.edgeBandDp.value < spec.height.value / 2f)
            // 清玻璃：深色档薄膜染色只做小幅增益（>1），且加成后仍是低染色（<0.5）。
            assertTrue("${spec.style} dark gain", LiquidOptics.DARK_TINT_GAIN > 1f)
            assertTrue("${spec.style} dark tint", spec.tintOpacity * LiquidOptics.DARK_TINT_GAIN in 0.02f..0.5f)
        }
        // 悬浮胶囊最清（主流「清、薄」），贴底坞稍厚模糊。
        val floating = resolveContainerSpec(LiquidContainerStyle.FLOATING)
        val dock = resolveContainerSpec(LiquidContainerStyle.DOCK)
        val island = resolveContainerSpec(LiquidContainerStyle.ISLAND)
        assertEquals(4.0, floating.blurDp, 1e-4)
        assertEquals(8.0, dock.blurDp, 1e-4)
        assertEquals(4.0, island.blurDp, 1e-4)
        assertTrue(floating.refractionStrength > dock.refractionStrength)
        assertTrue(dock.tintOpacity * dock.tintGain > floating.tintOpacity * floating.tintGain)
        // 宿主边距随容器外观。
        assertEquals(16.dp, floating.horizontalInset)
        assertEquals(10.dp, floating.bottomInset)
        assertFalse(floating.alignBottom)
        assertEquals(0.dp, dock.horizontalInset)
        assertEquals(0.dp, dock.bottomInset)
        assertTrue(dock.alignBottom)
        assertEquals(48.dp, island.horizontalInset)
    }

    @Test
    fun `container tuning clamps and keeps the mainstream default`() {
        val clear = resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = 1f)
        assertEquals(0.0, clear.blurDp, 1e-6)
        // 全清 = 法线透射率（菲涅尔法线反射 ≈4% 不可消除，故强度上限 ≈0.958 而非 1）。
        assertEquals(LiquidOptics.TRANSMITTANCE_NORMAL.toFloat(), clear.refractionStrength, 1e-5f)
        val frosted = resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = 0f)
        assertEquals(12.0, frosted.blurDp, 1e-6)
        assertTrue(frosted.refractionStrength < clear.refractionStrength)
        // 越界实夹、非有限值回落默认档（默认 = 主流「清、薄」≈4dp）。
        assertEquals(0.0, resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = 7f).blurDp, 0.0)
        assertEquals(12.0, resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = -1f).blurDp, 1e-4)
        assertEquals(4.0, resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = Float.NaN).blurDp, 1e-4)
        assertEquals(4.0, resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = Float.POSITIVE_INFINITY).blurDp, 1e-4)
        assertEquals(4.0, resolveContainerSpec(LiquidContainerStyle.FLOATING, clarity = DEFAULT_CLARITY).blurDp, 1e-4)
        assertEquals(4.0, resolveContainerSpec(LiquidContainerStyle.FLOATING).blurDp, 1e-4)
        // 亮边倍率：线性、0 关、2 封顶、非有限值回默认。
        val rim0 = resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = 0f)
        assertEquals(0f, rim0.rimIntensityLight, 0f)
        assertEquals(0f, rim0.rimIntensityDark, 0f)
        val rim1 = resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = 1f)
        val rimHalf = resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = 0.5f)
        assertEquals(rim1.rimIntensityLight * 0.5f, rimHalf.rimIntensityLight, 1e-6f)
        assertEquals(1f, resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = 2f).rimIntensityLight, 1e-6f)
        assertEquals(1f, resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = 9f).rimIntensityLight, 1e-6f)
        assertEquals(rim1.rimIntensityLight, resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = Float.POSITIVE_INFINITY).rimIntensityLight, 0f)
        assertEquals(rim1.rimIntensityDark, resolveContainerSpec(LiquidContainerStyle.FLOATING, rimGain = Float.NEGATIVE_INFINITY).rimIntensityDark, 0f)
        // 亮边强度在域内且暗档不高于亮档。
        assertTrue(rim1.rimIntensityLight in 0f..1f && rim1.rimIntensityDark in 0f..rim1.rimIntensityLight)
    }

    @Test
    fun `drop specs order refraction and liquid feel`() {
        val lens = resolveDropSpec(LiquidDropStyle.LENS)
        val bead = resolveDropSpec(LiquidDropStyle.BEAD)
        val halo = resolveDropSpec(LiquidDropStyle.HALO)
        assertTrue(lens.refractionStrength in 0f..1f)
        assertTrue(bead.refractionStrength > 0f)
        assertEquals(0f, halo.refractionStrength, 0f)
        assertEquals(0.dp, halo.displacementDp)
        assertEquals(0f, halo.chroma, 0f)
        // 水珠更厚更圆：位移 / 色散 / 薄膜都强于透镜。
        assertTrue(bead.displacementDp > lens.displacementDp)
        assertTrue(bead.chroma > lens.chroma)
        assertTrue(bead.tintAlpha > lens.tintAlpha)
        assertTrue(bead.iconMagnification > lens.iconMagnification)
        // 液感：水珠尾缘最滞后（频率最低），光晕最紧致。
        assertTrue(resolveMotionProfile(bead).tailHz < resolveMotionProfile(lens).tailHz)
        assertTrue(resolveMotionProfile(halo).tailHz > resolveMotionProfile(lens).tailHz)
        for (spec in listOf(lens, bead, halo)) {
            assertTrue(spec.pressScaleX in 0f..1.2f && spec.pressScaleY in 0f..1.2f)
            assertTrue(spec.pressLight in 0f..1f && spec.pressRefraction in 0f..2f)
            assertTrue(spec.rimIntensity in 0f..2f)
        }
    }

    @Test
    fun `drop tuning clamps lens strength and fluidity`() {
        val off = resolveDropSpec(LiquidDropStyle.LENS, lensStrength = 0f)
        assertEquals(0f, off.iconLensRefraction, 0f)
        assertEquals(0f, off.iconLensChroma, 0f)
        val full = resolveDropSpec(LiquidDropStyle.LENS, lensStrength = 1f)
        val mid = resolveDropSpec(LiquidDropStyle.LENS, lensStrength = 0.5f)
        assertEquals(0.75f, full.iconLensRefraction, 1e-6f)
        assertTrue(full.iconLensChroma > mid.iconLensChroma && mid.iconLensChroma > 0f)
        assertEquals(full.iconLensRefraction, resolveDropSpec(LiquidDropStyle.LENS, lensStrength = 3f).iconLensRefraction, 1e-6f)
        assertEquals(resolveDropSpec(LiquidDropStyle.LENS).iconLensRefraction, resolveDropSpec(LiquidDropStyle.LENS, lensStrength = Float.NaN).iconLensRefraction, 1e-6f)
        assertEquals(0.375f, mid.iconLensRefraction, 1e-6f)
        // 液感越高尾缘频率越低（更滞后）；越界钳位。
        val tight = resolveDropSpec(LiquidDropStyle.LENS, fluidity = 0f)
        val loose = resolveDropSpec(LiquidDropStyle.LENS, fluidity = 1f)
        assertTrue(resolveMotionProfile(loose).tailHz < resolveMotionProfile(tight).tailHz)
        assertEquals(resolveMotionProfile(loose).tailHz, resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS, fluidity = 5f)).tailHz, 0f)
        assertEquals(resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS)).tailHz, resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS, fluidity = Float.NEGATIVE_INFINITY)).tailHz, 0f)
    }

    @Test
    fun `haze styles build from specs`() {
        val surface = Color(0xFF112233)
        val primary = Color(0xFF334455)
        val fallback = surface.copy(alpha = LiquidGlassTokens.ShellFallbackAlpha)
        val containers = LiquidContainerStyle.entries.map { style ->
            resolveLiquidShellStyle(dark = false, spec = resolveContainerSpec(style), surface = surface, fallbackColor = fallback)
        }
        assertTrue(containers[0] !== containers[1] && containers[1] !== containers[2] && containers[0] !== containers[2])
        val lensStyle = resolveLiquidDropStyle(
            dark = true,
            spec = resolveDropSpec(LiquidDropStyle.LENS),
            primary = primary,
            fallbackColor = surface.copy(alpha = LiquidGlassTokens.LensFallbackAlpha),
            pressTo = snap(),
            pressFrom = snap(),
        )
        val iconLens = resolveLiquidIconLensStyle(resolveDropSpec(LiquidDropStyle.LENS))
        assertTrue(lensStyle !== iconLens)
        assertTrue(containers.none { it === lensStyle })
    }

    @Test
    fun `spring stiffness derives from frequency`() {
        val profile = resolveMotionProfile(resolveDropSpec(LiquidDropStyle.LENS))
        assertEquals((2.0 * PI * 2.6).pow(2).toFloat(), profile.headStiffness, 1e-2f)
        assertEquals(profile.tailOmega * profile.tailOmega, profile.tailStiffness, 1e-3f)
    }

    @Test
    fun `drop size scales geometry but keeps the optics`() {
        // LG-NAV-003 液滴大小：等比缩放（几何相似）—— 折射角 / 深度 / 折射强度不变，高度 / 环带 / 位移 / 模糊随尺度。
        // 可见位移阈值也随尺度等比：阈值固定时环带会超线性变宽（×1.2 的液滴环带 ×1.225），强度随之漂移。
        val base = resolveDropSpec(LiquidDropStyle.LENS)
        val big = resolveDropSpec(LiquidDropStyle.LENS, sizeScale = 1.2f)
        assertEquals(base.height.value * 1.2f, big.height.value, 1e-4f)
        assertEquals(base.depth, big.depth, 1e-6f)
        assertEquals(base.rimIntensity, big.rimIntensity, 1e-4f)
        assertEquals(base.edgeBandDp.value * 1.2f, big.edgeBandDp.value, 0.01f)
        assertEquals(base.displacementDp.value * 1.2f, big.displacementDp.value, 0.05f)
        assertEquals(base.blurDp * 1.2, big.blurDp, 1e-6)
        assertEquals(base.refractionStrength, big.refractionStrength, 1e-4f)
        assertEquals(base.iconMagnification, big.iconMagnification, 0f)
        // NaN / 越界：回 1 / 夹到 0.8..1.2。
        assertEquals(base.height.value, resolveDropSpec(LiquidDropStyle.LENS, sizeScale = Float.NaN).height.value, 1e-4f)
        assertEquals(base.height.value * 1.2f, resolveDropSpec(LiquidDropStyle.LENS, sizeScale = 5f).height.value, 1e-4f)
        assertEquals(base.height.value * 0.8f, resolveDropSpec(LiquidDropStyle.LENS, sizeScale = -1f).height.value, 1e-4f)
    }

    @Test
    fun `magnify and impact gains stack on the style base`() {
        // 图标放大加成叠加在档位基准之上（上限 +25%）；触碰弹性倍率原样进规格。
        val base = resolveDropSpec(LiquidDropStyle.BEAD)
        assertEquals(base.iconMagnification, resolveDropSpec(LiquidDropStyle.BEAD, magnifyGain = Float.NaN).iconMagnification, 1e-6f)
        assertEquals(base.iconMagnification + 0.25f, resolveDropSpec(LiquidDropStyle.BEAD, magnifyGain = 1f).iconMagnification, 1e-5f)
        assertEquals(base.iconMagnification + 0.25f, resolveDropSpec(LiquidDropStyle.BEAD, magnifyGain = 3f).iconMagnification, 1e-5f)
        assertEquals(1f, base.impactGain, 0f)
        assertEquals(2f, resolveDropSpec(LiquidDropStyle.BEAD, impactGain = 9f).impactGain, 0f)
        assertEquals(0f, resolveDropSpec(LiquidDropStyle.BEAD, impactGain = -1f).impactGain, 0f)
        assertEquals(1f, resolveDropSpec(LiquidDropStyle.BEAD, impactGain = Float.NaN).impactGain, 0f)
    }

    @Test
    fun `tint gain multiplies the style tint`() {
        // 染色强度：档位基准 × 倍率（钳位 0.25..2；NaN → 1）；其余光学量不动。
        val base = resolveContainerSpec(LiquidContainerStyle.FLOATING)
        assertEquals(base.tintGain * 2f, resolveContainerSpec(LiquidContainerStyle.FLOATING, tintGain = 2f).tintGain, 1e-6f)
        assertEquals(base.tintGain * 0.25f, resolveContainerSpec(LiquidContainerStyle.FLOATING, tintGain = 0f).tintGain, 1e-6f)
        assertEquals(base.tintGain, resolveContainerSpec(LiquidContainerStyle.FLOATING, tintGain = Float.NaN).tintGain, 1e-6f)
        val double = resolveContainerSpec(LiquidContainerStyle.FLOATING, tintGain = 2f)
        assertEquals(base.refractionStrength, double.refractionStrength, 0f)
        assertEquals(base.blurDp, double.blurDp, 0.0)
    }
}
