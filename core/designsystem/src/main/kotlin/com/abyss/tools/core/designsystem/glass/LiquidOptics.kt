package com.abyss.tools.core.designsystem.glass

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/*
 * LG-NAV-002 · 液态玻璃光学 —— 算法计算（负责人要求「要算的地方就用算法计算」）。
 *
 * 物理模型（冕牌玻璃 / BK7 近似，数值与参考页「液态玻璃靠折射而非模糊」一致）：
 *  - 折射率 Cauchy：n(λ) = A + B/λ²（A = 1.5046，B = 4200 nm²）→ 黄光 n ≈ 1.5167；
 *  - 色散 = 蓝光与红光偏折角之差 / 黄光偏折角（45° 入射 ≈ 1.5%，真材料很小 → UI 按倍数放大）；
 *  - 外形容 = 圆帽剖面：弦 = 可视高度、矢高 = 中心厚度 − 边缘厚度，
 *    曲率半径 ρ = (c²/4 + s²) / 2s，表面倾角 sinθ = x/ρ（x = 距中心距离）；
 *  - 边缘折射环带 = 出射横向位移达到「可见阈值」处到边缘的距离（二分求根）；
 *  - 出射位移 d = T·tan(θ − θ')（真实值 ≈1dp，UI 尺度按感知放大系数放大）；
 *  - 薄膜不透明度 Beer–Lambert：1 − e^(−α·T)（清玻璃近乎无色，主流口径）；
 *  - 高光 = 菲涅尔非偏振反射率 R(θ) × 感知增益（rim 处 R ≈ 4%，直读不可见）。
 *
 * 取值范围由 LiquidOpticsTest 钉死；观感仍需真机 GPU（QA 通道）。
 */

/** LG-NAV-002 容器外观档（主流 = 悬浮控制条）。 */
enum class LiquidContainerStyle { FLOATING, DOCK, ISLAND }

/** LG-NAV-002 液滴外观档（主流 = 清透透镜）。 */
enum class LiquidDropStyle { LENS, BEAD, HALO }

/** 玻璃板剖面：弦 = 可视高度，矢高 = 中心厚度 − 边缘厚度。 */
internal data class GlassSlab(
    val chordDp: Double,
    val centreThicknessDp: Double,
    val edgeThicknessDp: Double,
) {
    val sagDp: Double get() = (centreThicknessDp - edgeThicknessDp).coerceAtLeast(0.0)
    val radiusDp: Double get() = LiquidOptics.curvatureRadiusDp(chordDp, sagDp)

    /** 边缘处（x = 弦/2）的表面倾角（度）。 */
    val rimIncidenceDeg: Double get() = LiquidOptics.surfaceAngleDeg(chordDp / 2.0, radiusDp)

    /** Haze depth（0..1）：矢高 / 半弦。 */
    val depth: Float get() = (sagDp / (chordDp / 2.0)).coerceIn(0.0, 1.0).toFloat()

    /** 可见折射环带宽度（出射位移 ≥ [visibleShiftDp] 的区域，自边缘向内）。 */
    fun edgeBandDp(visibleShiftDp: Double): Double = LiquidOptics.edgeBandDp(this, visibleShiftDp)

    /** 出射位移 × 感知放大。 */
    fun displacementDp(): Double = LiquidOptics.exitShiftDp(centreThicknessDp, rimIncidenceDeg) * LiquidOptics.DISPLACEMENT_EXAGGERATION

    /** Beer–Lambert 薄膜不透明度。 */
    fun tintOpacity(): Double = LiquidOptics.beerLambertOpacity(centreThicknessDp)

    /** 法线透射率 ×（1 − 磨砂占比）：模糊半径越大，折射越被漫射冲淡。 */
    fun refractionStrength(blurDp: Double, bandDp: Double): Float {
        val diffuse = if (bandDp <= 0.0) 1.0 else (blurDp / bandDp).coerceIn(0.0, 1.0)
        return (LiquidOptics.TRANSMITTANCE_NORMAL * (1.0 - diffuse)).toFloat().coerceIn(0f, 1f)
    }

    /** 色散强度（真材料比值 × 放大系数）。 */
    fun chroma(exaggeration: Double): Float =
        (LiquidOptics.dispersionRatio(rimIncidenceDeg) * exaggeration).toFloat().coerceIn(0f, 1f)

    /** 镜面高光 = rim 倾角处菲涅尔反射率 × 感知增益。 */
    fun specular(gain: Double): Float = (LiquidOptics.fresnelReflectance(rimIncidenceDeg) * gain).toFloat().coerceIn(0f, 1f)
}

internal object LiquidOptics {

    const val CAUCHY_A = 1.5046
    const val CAUCHY_B_NM2 = 4200.0
    const val LAMBDA_BLUE_NM = 430.0
    const val LAMBDA_YELLOW_NM = 589.3
    const val LAMBDA_RED_NM = 650.0

    /** 清玻璃线吸收系数（dp⁻¹）。 */
    const val ABSORPTION_PER_DP = 0.015

    /** 深色档薄膜增益（深色壁纸上需更多薄膜分隔前景）。 */
    const val DARK_TINT_GAIN = 1.3f

    /** 出射位移的感知放大系数（真实位移 ≈1dp 在 UI 尺度不可见）。 */
    const val DISPLACEMENT_EXAGGERATION = 18.0

    /** 色散放大系数（真材料 ≈1.5%）：容器克制、透镜可见、水珠最强。 */
    const val CONTAINER_CHROMA_EXAGGERATION = 2.0
    const val LENS_CHROMA_EXAGGERATION = 4.0
    const val BEAD_CHROMA_EXAGGERATION = 6.0

    /** 镜面高光感知增益（rim 菲涅尔反射率 ≈4% 直读不可见）。 */
    const val SPECULAR_GAIN_LIGHT = 12.0
    const val SPECULAR_GAIN_DARK = 9.0

    /** 亮边增益：掠射（80°）菲涅尔 ≈0.39，主流口径「一圈极细亮边」。 */
    const val RIM_GAIN_LIGHT = 1.3
    const val RIM_GAIN_DARK = 1.0
    const val RIM_GRAZING_DEG = 80.0

    /** 可见折射环带阈值：出射位移低于此值视为未偏折。 */
    const val CONTAINER_VISIBLE_SHIFT_DP = 0.5
    const val LENS_VISIBLE_SHIFT_DP = 0.25

    /** 亮边宽度（主流口径「1px 镜面高光」→ 1dp 细线）。 */
    val RimWidth: Dp = 1.dp

    /** 折射率 n(λ)。 */
    fun indexOfRefraction(lambdaNm: Double): Double = CAUCHY_A + CAUCHY_B_NM2 / (lambdaNm * lambdaNm)

    /** 折射后与法线的夹角（度）。 */
    fun refractedAngleDeg(incidenceDeg: Double, lambdaNm: Double): Double {
        val sinIn = (sin(Math.toRadians(incidenceDeg)) / indexOfRefraction(lambdaNm)).coerceIn(0.0, 1.0)
        return Math.toDegrees(asin(sinIn))
    }

    /** 偏折角 = 入射角 − 折射角。 */
    fun bendAngleDeg(incidenceDeg: Double, lambdaNm: Double): Double =
        incidenceDeg - refractedAngleDeg(incidenceDeg, lambdaNm)

    /** 色散占比：(蓝 − 红) 偏折差 / 黄光偏折。 */
    fun dispersionRatio(incidenceDeg: Double): Double {
        val yellow = bendAngleDeg(incidenceDeg, LAMBDA_YELLOW_NM)
        if (yellow <= 0.0) return 0.0
        return (bendAngleDeg(incidenceDeg, LAMBDA_BLUE_NM) - bendAngleDeg(incidenceDeg, LAMBDA_RED_NM)) / yellow
    }

    /** 菲涅尔非偏振反射率（空气 → 玻璃，黄光）。 */
    fun fresnelReflectance(incidenceDeg: Double): Double {
        val n = indexOfRefraction(LAMBDA_YELLOW_NM)
        val ci = cos(Math.toRadians(incidenceDeg))
        val ct = cos(Math.toRadians(refractedAngleDeg(incidenceDeg, LAMBDA_YELLOW_NM)))
        val rs = ((ci - n * ct) / (ci + n * ct)).pow(2)
        val rp = ((n * ci - ct) / (n * ci + ct)).pow(2)
        return ((rs + rp) / 2.0).coerceIn(0.0, 1.0)
    }

    /** 法线透射率 = 1 − ((n−1)/(n+1))²。 */
    val TRANSMITTANCE_NORMAL: Double = 1.0 - fresnelReflectance(0.0)

    /** 圆帽曲率半径 ρ = (c²/4 + s²) / 2s（矢高 ≤ 0 = 平板，无穷大）。 */
    fun curvatureRadiusDp(chordDp: Double, sagDp: Double): Double {
        if (sagDp <= 0.0) return Double.POSITIVE_INFINITY
        return (chordDp * chordDp / 4.0 + sagDp * sagDp) / (2.0 * sagDp)
    }

    /** 距中心 x 处的表面倾角（度）：sinθ = x/ρ。 */
    fun surfaceAngleDeg(distanceFromCentreDp: Double, radiusDp: Double): Double =
        Math.toDegrees(asin((distanceFromCentreDp / radiusDp).coerceIn(0.0, 1.0)))

    /** 出射面横向位移（薄透镜近似）d = T·tan(θ − θ')。 */
    fun exitShiftDp(thicknessDp: Double, incidenceDeg: Double): Double =
        thicknessDp * tan(Math.toRadians(bendAngleDeg(incidenceDeg, LAMBDA_YELLOW_NM)))

    /** Beer–Lambert：1 − e^(−α·T)。 */
    fun beerLambertOpacity(thicknessDp: Double): Double = (1.0 - exp(-ABSORPTION_PER_DP * thicknessDp)).coerceIn(0.0, 1.0)

    /**
     * 可见折射环带（自边缘向内）：二分求「出射位移 = [visibleShiftDp]」的 x，
     * 环带 = 半弦 − x；边缘处位移都不足阈值则整片视为平坦（0）。
     */
    fun edgeBandDp(slab: GlassSlab, visibleShiftDp: Double): Double {
        val half = slab.chordDp / 2.0
        if (visibleShiftDp <= 0.0) return half
        if (exitShiftDp(slab.centreThicknessDp, slab.rimIncidenceDeg) < visibleShiftDp) return 0.0
        var lo = 0.0
        var hi = half
        repeat(40) {
            val mid = (lo + hi) / 2.0
            val angle = surfaceAngleDeg(mid, slab.radiusDp)
            if (exitShiftDp(slab.centreThicknessDp, angle) < visibleShiftDp) lo = mid else hi = mid
        }
        return (half - hi).coerceAtLeast(0.0)
    }
}

// ── 容器 / 液滴外观规格 ───────────────────────────────────────────────────

/** 胶囊（液滴与悬浮容器共用）。 */
internal val LiquidCapsuleShape = ContinuousRoundedCornerShape(
    CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50),
)

/** 容器材质规格（全部由 [GlassSlab] 推导，另加档位增减）。 */
internal data class LiquidContainerSpec(
    val style: LiquidContainerStyle,
    val height: Dp,
    val shape: ContinuousRoundedCornerShape,
    val blurDp: Double,
    val tintGain: Float,
    val refractionStrength: Float,
    val displacementDp: Dp,
    val edgeBandDp: Dp,
    val depth: Float,
    val chroma: Float,
    val rimIntensityLight: Float,
    val rimIntensityDark: Float,
    val specularLight: Float,
    val specularDark: Float,
    val tintOpacity: Float,
    /** 宿主外边距：悬浮胶囊留边、贴底坞贴边、紧凑岛两侧收窄。 */
    val horizontalInset: Dp,
    val bottomInset: Dp,
    /** 贴底坞底对齐，其余垂直居中。 */
    val alignBottom: Boolean,
    val shadowElevationDp: Dp,
)

/**
 * 容器外观裁决：模糊 = 清晰度滑杆（0 = 最磨砂 12dp，1 = 全清）；边缘高光倍率由设置给。
 * [clarity] 0..1（默认 2/3 → 悬浮胶囊 4dp，主流「清、薄」）；[rimGain] 0..2。
 */
internal fun resolveContainerSpec(
    style: LiquidContainerStyle,
    clarity: Float = DEFAULT_CLARITY,
    rimGain: Float = 1f,
    tintGain: Float = 1f,
): LiquidContainerSpec {
    val c = if (clarity.isFinite()) clarity.coerceIn(0f, 1f) else DEFAULT_CLARITY
    val rim = if (rimGain.isFinite()) rimGain.coerceIn(0f, 2f) else 1f
    // 染色强度：档位基准增益 × 调校倍率（Beer–Lambert 薄膜不透明度不变，只改材质层用多少）。
    val tint = if (tintGain.isFinite()) tintGain.coerceIn(0.25f, 2f) else 1f
    val slab: GlassSlab
    val height: Dp
    val shape: ContinuousRoundedCornerShape
    val blurScale: Double
    val tintGain: Float
    val insetH: Dp
    val insetBottom: Dp
    val alignBottom: Boolean
    val elevation: Dp
    when (style) {
        LiquidContainerStyle.FLOATING -> {
            slab = GlassSlab(64.0, 8.0, 2.0)
            height = 64.dp
            shape = LiquidCapsuleShape
            blurScale = 1.0
            tintGain = 1f
            insetH = 16.dp
            insetBottom = 10.dp
            alignBottom = false
            elevation = 8.dp
        }
        LiquidContainerStyle.DOCK -> {
            slab = GlassSlab(68.0, 8.0, 2.0)
            height = 68.dp
            shape = ContinuousRoundedCornerShape(CornerSize(28.dp), CornerSize(28.dp), CornerSize(0.dp), CornerSize(0.dp))
            blurScale = 2.0
            tintGain = 1.3f
            insetH = 0.dp
            insetBottom = 0.dp
            alignBottom = true
            elevation = 12.dp
        }
        LiquidContainerStyle.ISLAND -> {
            slab = GlassSlab(60.0, 8.0, 2.0)
            height = 60.dp
            shape = ContinuousRoundedCornerShape(CornerSize(20.dp), CornerSize(20.dp), CornerSize(20.dp), CornerSize(20.dp))
            blurScale = 1.0
            tintGain = 1.15f
            insetH = 48.dp
            insetBottom = 10.dp
            alignBottom = false
            elevation = 8.dp
        }
    }
    // 清晰度：最大磨砂 12dp × 档位倍率 ×（1 − clarity）；clarity = 1 → 全清。
    val blur = MAX_BLUR_DP * blurScale * (1.0 - c.toDouble())
    val band = slab.edgeBandDp(LiquidOptics.CONTAINER_VISIBLE_SHIFT_DP)
    val rimLight = (LiquidOptics.fresnelReflectance(LiquidOptics.RIM_GRAZING_DEG) * LiquidOptics.RIM_GAIN_LIGHT * rim).toFloat()
    val rimDark = (LiquidOptics.fresnelReflectance(LiquidOptics.RIM_GRAZING_DEG) * LiquidOptics.RIM_GAIN_DARK * rim).toFloat()
    return LiquidContainerSpec(
        style = style,
        height = height,
        shape = shape,
        blurDp = blur,
        tintGain = tintGain * tint,
        refractionStrength = slab.refractionStrength(blur, band),
        displacementDp = slab.displacementDp().toFloat().dp,
        edgeBandDp = band.toFloat().dp,
        depth = slab.depth,
        chroma = slab.chroma(LiquidOptics.CONTAINER_CHROMA_EXAGGERATION),
        rimIntensityLight = rimLight.coerceIn(0f, 1f),
        rimIntensityDark = rimDark.coerceIn(0f, 1f),
        specularLight = slab.specular(LiquidOptics.SPECULAR_GAIN_LIGHT),
        specularDark = slab.specular(LiquidOptics.SPECULAR_GAIN_DARK),
        tintOpacity = slab.tintOpacity().toFloat(),
        horizontalInset = insetH,
        bottomInset = insetBottom,
        alignBottom = alignBottom,
        shadowElevationDp = elevation,
    )
}

/** 液滴材质 + 动效规格。 */
internal data class LiquidDropSpec(
    val style: LiquidDropStyle,
    val height: Dp,
    val blurDp: Double,
    /** 主题色薄膜不透明度。 */
    val tintAlpha: Float,
    val refractionStrength: Float,
    val displacementDp: Dp,
    val edgeBandDp: Dp,
    val depth: Float,
    val chroma: Float,
    val rimIntensity: Float,
    val specular: Float,
    /** 图标透镜：放大 / 折射强度 / 色散。 */
    val iconMagnification: Float,
    val iconLensRefraction: Float,
    val iconLensChroma: Float,
    /** 动效：尾缘频率 = 前缘频率 / 比值（越大越「液」）。 */
    val tailFrequencyRatio: Float,
    val pressScaleX: Float,
    val pressScaleY: Float,
    val pressLight: Float,
    val pressRefraction: Float,
    /** 触碰冲量倍率（0 = 不压扁，1 = 基准，2 = 最明显）。 */
    val impactGain: Float = 1f,
)

/** 默认清晰度（主流「清、薄」：悬浮胶囊 ≈4dp 微模糊）；公开默认值见 [LiquidNavDefaults]。 */
internal const val DEFAULT_CLARITY = 2f / 3f
internal const val MAX_BLUR_DP = 12.0

/**
 * 液滴外观裁决：[lensStrength] 0..1 = 图标透镜强度（默认 0.6）；[fluidity] 0..1 =
 * 液感（0 = 紧致，1 = 最液态；映射到尾缘频率比值）。尾缘弹簧频率由档位基准 × 液感修正。
 */
internal fun resolveDropSpec(
    style: LiquidDropStyle,
    lensStrength: Float = DEFAULT_ICON_LENS_STRENGTH,
    fluidity: Float = DEFAULT_FLUIDITY,
    sizeScale: Float = 1f,
    magnifyGain: Float = 0f,
    impactGain: Float = 1f,
): LiquidDropSpec {
    val lens = if (lensStrength.isFinite()) lensStrength.coerceIn(0f, 1f) else DEFAULT_ICON_LENS_STRENGTH
    val fluid = if (fluidity.isFinite()) fluidity.coerceIn(0f, 1f) else DEFAULT_FLUIDITY
    // LG-NAV-003：尺寸等比缩放（几何相似 → 折射角不变，环带 / 位移随尺度）/ 图标放大加成 / 触碰冲量倍率。
    val scale = if (sizeScale.isFinite()) sizeScale.coerceIn(0.8f, 1.2f) else 1f
    val magnify = if (magnifyGain.isFinite()) magnifyGain.coerceIn(0f, 0.25f) else 0f
    val impact = if (impactGain.isFinite()) impactGain.coerceIn(0f, 2f) else 1f
    val slab: GlassSlab
    val height: Dp
    val blur: Double
    val tintAlpha: Float
    val chromaScale: Double
    val magnification: Float
    val tailRatio: Float
    val pressScaleX: Float
    val pressScaleY: Float
    when (style) {
        LiquidDropStyle.LENS -> {
            slab = GlassSlab(48.0, 6.0, 1.5)
            height = 48.dp
            blur = 0.5
            tintAlpha = 0.10f
            chromaScale = LiquidOptics.LENS_CHROMA_EXAGGERATION
            magnification = 1.10f
            tailRatio = 2.0f
            pressScaleX = 1.06f
            pressScaleY = 0.96f
        }
        LiquidDropStyle.BEAD -> {
            slab = GlassSlab(50.0, 9.0, 1.5)
            height = 50.dp
            blur = 2.0
            tintAlpha = 0.22f
            chromaScale = LiquidOptics.BEAD_CHROMA_EXAGGERATION
            magnification = 1.16f
            tailRatio = 2.6f
            pressScaleX = 1.08f
            pressScaleY = 0.94f
        }
        LiquidDropStyle.HALO -> {
            slab = GlassSlab(48.0, 4.0, 1.0)
            height = 48.dp
            blur = 8.0
            tintAlpha = 0.26f
            chromaScale = 0.0
            magnification = 1.04f
            tailRatio = 1.4f
            pressScaleX = 1.05f
            pressScaleY = 0.97f
        }
    }
    val scaled = slab.copy(
        chordDp = slab.chordDp * scale.toDouble(),
        centreThicknessDp = slab.centreThicknessDp * scale.toDouble(),
        edgeThicknessDp = slab.edgeThicknessDp * scale.toDouble(),
    )
    val slabHeight = height * scale
    // 几何相似：可见位移阈值随尺度等比，否则环带会超线性变宽（阈值固定时 ×1.2 的液滴环带变 ×1.225），
    // 折射强度按（1 − 模糊 / 环带）折减也不再不变；阈值同比 → 整颗液滴是基准光学的等比副本。
    val band = scaled.edgeBandDp(LiquidOptics.LENS_VISIBLE_SHIFT_DP * scale.toDouble())
    val halo = style == LiquidDropStyle.HALO
    // 液感：0 = 基准比值 × 0.6（紧致）→ 1 = × 1.6（最液态）；默认 1.0 恒等。
    val tail = (tailRatio * (0.6f + fluid)).coerceIn(0.5f, 4f)
    return LiquidDropSpec(
        style = style,
        height = slabHeight,
        // 模糊随尺度等比：环带同比 → 折射强度按（1 − 模糊 / 环带）折减，强度不随尺寸变。
        blurDp = blur * scale.toDouble(),
        tintAlpha = tintAlpha,
        // 光晕档不做折射（纯柔光薄膜）；折射强度按（1 − 模糊占比）折减。
        refractionStrength = if (halo) 0f else scaled.refractionStrength(blur * scale.toDouble(), band),
        displacementDp = if (halo) 0.dp else scaled.displacementDp().toFloat().dp,
        edgeBandDp = band.toFloat().dp,
        depth = scaled.depth,
        chroma = if (halo) 0f else scaled.chroma(chromaScale),
        rimIntensity = if (halo) 0.3f else scaled.specular(LiquidOptics.SPECULAR_GAIN_LIGHT) + 0.4f,
        specular = if (halo) 0.2f else scaled.specular(LiquidOptics.SPECULAR_GAIN_LIGHT),
        iconMagnification = magnification + magnify,
        iconLensRefraction = 0.75f * lens,
        iconLensChroma = (LiquidOptics.dispersionRatio(scaled.rimIncidenceDeg) * LiquidOptics.LENS_CHROMA_EXAGGERATION * lens).toFloat().coerceIn(0f, 1f),
        tailFrequencyRatio = tail,
        pressScaleX = pressScaleX,
        pressScaleY = pressScaleY,
        pressLight = 0.8f,
        pressRefraction = 1.3f,
        impactGain = impact,
    )
}

internal const val DEFAULT_ICON_LENS_STRENGTH = 0.6f
internal const val DEFAULT_FLUIDITY = 0.4f

// ── Haze 材质样式（Haze 类型不出本包）───────────────────────────────────────

/** 光源方位：左上（参考页「单一光源，左上」）。 */
internal val LiquidLightPosition = BiasAlignment(-0.7f, -0.9f)

/** 容器材质：主流清玻璃 —— 无描边（rim 为光学高光而非画线）、低薄膜、边缘折射环带、极淡色散。 */
internal fun resolveLiquidShellStyle(
    dark: Boolean,
    spec: LiquidContainerSpec,
    surface: Color,
    fallbackColor: Color,
): GlassStyle = GlassStyle.regular.then {
    shape(spec.shape)
    optics {
        copy(
            blurRadius = OpticalSizeValue.Fixed(spec.blurDp.toFloat().dp),
            depth = OpticalSizeValue.Fixed(spec.depth),
            refractionStrength = spec.refractionStrength,
            refractionDisplacement = spec.displacementDp,
            refractionProfile = RefractionProfile.Edge(spec.edgeBandDp),
            refractionDetailIntensity = 0f,
        )
    }
    tint(surface.copy(alpha = (spec.tintOpacity * spec.tintGain * (if (dark) LiquidOptics.DARK_TINT_GAIN else 1f)).coerceIn(0f, 1f)))
    fallbackColor(fallbackColor)
    lightPosition(LiquidLightPosition)
    specularIntensity(if (dark) spec.specularDark else spec.specularLight)
    rimHighlight(
        if (dark) spec.rimIntensityDark else spec.rimIntensityLight,
        LiquidOptics.RimWidth,
        CONTAINER_RIM_SIDES,
    )
    chromaticAberrationStrength(spec.chroma)
}

/** 容器亮边两侧强度系数（上沿为主，侧沿收敛）。 */
private const val CONTAINER_RIM_SIDES = 0.4f

/**
 * 液滴材质：Clear 基底 + 计算光学 + 主题色薄膜 + 按压响应（横向鼓 / 纵向压 / 亮追光 / 折射增强）。
 */
internal fun resolveLiquidDropStyle(
    dark: Boolean,
    spec: LiquidDropSpec,
    primary: Color,
    fallbackColor: Color,
    pressTo: FiniteAnimationSpec<Float>,
    pressFrom: FiniteAnimationSpec<Float>,
): GlassStyle = GlassStyle.clear.then {
    shape(LiquidCapsuleShape)
    optics {
        copy(
            refractionStrength = spec.refractionStrength,
            refractionDisplacement = spec.displacementDp,
            refractionProfile = RefractionProfile.Edge(spec.edgeBandDp),
            blurRadius = OpticalSizeValue.Fixed(spec.blurDp.toFloat().dp),
            depth = OpticalSizeValue.Fixed(spec.depth),
            refractionDetailIntensity = 0f,
        )
    }
    tint(primary.copy(alpha = spec.tintAlpha))
    fallbackColor(fallbackColor)
    lightPosition(LiquidLightPosition)
    specularIntensity(if (dark) spec.specular * 0.75f else spec.specular)
    rimHighlight((if (dark) spec.rimIntensity * 0.75f else spec.rimIntensity).coerceIn(0f, 1f), LiquidOptics.RimWidth, DROP_RIM_SIDES)
    chromaticAberrationStrength(spec.chroma)
    pressed {
        animate(toSpec = pressTo, fromSpec = pressFrom) {
            lightingIntensity(spec.pressLight)
            refractionMultiplier(spec.pressRefraction)
            scale(spec.pressScaleX, spec.pressScaleY)
        }
    }
}

private const val DROP_RIM_SIDES = 0.6f

/**
 * 图标透镜（HazeInput.Content：折射液滴自身的字形副本）—— 无模糊无景深保字形清晰，
 * 边缘环带把图标上沿与标签下沿折弯，顶上叠细亮边 → 「液滴碰到图标有光学变化」。
 */
internal fun resolveLiquidIconLensStyle(spec: LiquidDropSpec): GlassStyle = GlassStyle.clear.then {
    shape(LiquidCapsuleShape)
    optics {
        copy(
            refractionStrength = spec.iconLensRefraction,
            refractionDisplacement = (spec.displacementDp.value * ICON_LENS_DISPLACEMENT_FRACTION).dp,
            refractionProfile = RefractionProfile.Edge((spec.height.value * ICON_LENS_BAND_FRACTION).dp),
            refractionHeightFraction = spec.depth,
            blurRadius = OpticalSizeValue.Fixed(0.dp),
            depth = OpticalSizeValue.Fixed(0f),
            refractionDetailIntensity = 0f,
        )
    }
    tint(Color.Transparent)
    lightPosition(LiquidLightPosition)
    specularIntensity(ICON_LENS_SPECULAR)
    rimHighlight(ICON_LENS_RIM, LiquidOptics.RimWidth, ICON_LENS_RIM_SIDES)
    chromaticAberrationStrength(spec.iconLensChroma)
}

/** 图标透镜：位移占比 / 环带占高度比 / 高光参数（偏折可见但不撕碎字形）。 */
private const val ICON_LENS_DISPLACEMENT_FRACTION = 0.25f
private const val ICON_LENS_BAND_FRACTION = 0.3f
private const val ICON_LENS_SPECULAR = 0.35f
private const val ICON_LENS_RIM = 0.6f
private const val ICON_LENS_RIM_SIDES = 0.4f
