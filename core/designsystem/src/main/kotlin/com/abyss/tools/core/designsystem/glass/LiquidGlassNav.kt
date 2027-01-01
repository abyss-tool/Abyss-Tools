package com.abyss.tools.core.designsystem.glass

/*
 * LG-NAV-001 · 液态玻璃导航栏实验版 —— 设计令牌 / 材质样式 / 采样链接。
 *
 * 从零设计的第二套底栏材质，与既有 [AbyssGlassBottomBar]（vendored backdrop
 * 透镜链）并行共存、互不触碰：旧栏连同其冻结裁决与钉死测试原样保留，
 * 本栏经设置「液态玻璃导航栏（实验版）」整栏切换后才被组合（默认关闭）。
 *
 * 材质底座 = Haze 2.3.0 `haze-glass`（`Modifier.hazeGlass`）：折射 / 高光 /
 * 菲涅尔 / 色散 / 连续圆角由库渲染；无 RuntimeShader 的平台由库自动降级
 * （保留模糊、近似光照），本层不写任何能力分支 —— 只声明外观。
 *
 * 设计（单一事实源 = [LiquidGlassTokens]，取值范围由 LiquidGlassNavTokensTest 钉死）：
 *  - 双层玻璃：外壳（磨砂厚玻璃：深模糊 + 浅边缘折射）之上再压一枚
 *    「液滴」透镜（清透玻璃：近乎不模糊 + 强边缘折射 + 主题色薄膜）——
 *    选中槽位把背后内容看得更清楚，未选中处被磨砂柔化，层级靠「清晰度差」
 *    而不是靠描边或实底表达；
 *  - 光从左上来（[LiquidGlassTokens.LightBiasX/Y]）：外壳左上高光、右下暗边；
 *    液滴一圈亮边 + 底部暗边，做出「厚玻璃浮在磨砂玻璃上」的浮雕；
 *  - 挤压拉伸：液滴被拖动拉长时按面积守恒变薄（[resolveLiquidLensSquash]），
 *    按下时横向鼓、纵向压（[LiquidGlassTokens.LensPressScaleX/Y]）并亮起追光；
 *  - 动效一律走 MaterialTheme.motionScheme + rememberReducedMotion 直切
 *    （与全 App 同纪律）；液滴位置沿用已实证的 [AbyssLiquidMotion]
 *    前缘 / 尾缘双弹簧与画布同步器 —— 交互模型复用，材质与结构从零。
 */

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.glass.ContinuousRoundedCornerShape
import dev.chrisbanes.haze.glass.GlassOptics
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.RefractionProfile

/** LG-NAV-001 设计令牌：几何 / 光学 / 光照的单一事实源。 */
internal object LiquidGlassTokens {
    // ── 几何 ──────────────────────────────────────────────────────
    /** 栏盒高度：沿用既有内容净空 token（页面底部留白口径不变）。 */
    val BoxHeight: Dp = AbyssBottomBarHeight
    /** 外壳玻璃高度（盒内垂直居中，上下各留投影余量）。 */
    val ShellHeight: Dp = 64.dp
    /** 液滴透镜高度（包住图标 + 标签字形块）。 */
    val LensHeight: Dp = 48.dp
    /** 栏内水平内距与槽间距：与旧栏同值，保证 1 槽 = 1 页的画布同步基准一致。 */
    val BarHorizontalPadding: Dp = 12.dp
    val SlotSpacing: Dp = 4.dp
    val IconSize: Dp = 24.dp

    // ── 外壳光学（磨砂厚玻璃）────────────────────────────────────────
    const val ShellBlurDp = 18f
    const val ShellDepth = 0.8f
    const val ShellRefractionStrength = 0.5f
    const val ShellRefractionEdgeDp = 14f
    const val ShellRefractionDisplacementDp = 24f
    /** 无模糊能力平台的回退底色不透明度。 */
    const val ShellFallbackAlpha = 0.92f
    /** 浅色 / 深色档外壳薄膜不透明度（可读性：文字与图标恒在上面）。 */
    const val ShellTintAlphaLight = 0.30f
    const val ShellTintAlphaDark = 0.26f

    // ── 液滴光学（清透玻璃）────────────────────────────────────────
    const val LensBlurDp = 2f
    const val LensDepth = 0.6f
    const val LensRefractionStrength = 0.9f
    const val LensRefractionDisplacementDp = 40f
    const val LensRefractionEdgeDp = 24f
    const val LensRefractionDetail = 0.6f
    /** 液滴的主题色薄膜（primary @ alpha）。 */
    const val LensTintAlpha = 0.16f
    const val LensFallbackAlpha = 0.84f

    // ── 光照 ──────────────────────────────────────────────────────
    /** 虚拟光源在材质内的位置（BiasAlignment）。 */
    const val LightBiasX = -0.7f
    const val LightBiasY = -0.9f
    const val ShellSpecularLight = 0.5f
    const val ShellSpecularDark = 0.38f
    const val LensSpecular = 0.6f
    const val ShellChroma = 0.03f
    const val LensChroma = 0.08f
    /** 外壳亮边带：强度 / 宽度 / 两侧强度系数。 */
    const val ShellRimLight = 0.6f
    const val ShellRimDark = 0.32f
    const val ShellRimSides = 0.35f
    val ShellRimWidth: Dp = 1.dp
    val LensRimWidth: Dp = 1.2.dp
    const val LensRimSides = 0.6f
    /** 描边（画在形状外沿，alpha 即强度）。 */
    const val ShellOutlineAlphaLight = 0.55f
    const val ShellOutlineAlphaDark = 0.14f
    const val ShellOutlineTopBottom = 0.7f
    const val LensOutlineAlphaLight = 0.5f
    const val LensOutlineAlphaDark = 0.22f
    val OutlineWidth: Dp = 0.8.dp

    // ── 交互 ──────────────────────────────────────────────────────
    /** 液滴最大拉伸量下的高度变薄比例（面积守恒的挤压拉伸）。 */
    const val LensSquash = 0.08f
    const val LensPressScaleX = 1.06f
    const val LensPressScaleY = 0.96f
    /** 按下时的追光强度与折射增益。 */
    const val LensPressLight = 0.8f
    const val LensPressRefraction = 1.3f
    /** 槽位按下时字形块的缩放。 */
    const val GlyphPressScale = 0.9f
}

/** 渲染档：玻璃材质 / 实底（渲染安全模式或玻璃总闸关闭时）。 */
internal enum class LiquidNavRenderMode { GLASS, SOLID }

/**
 * 渲染档裁决：玻璃总闸（启动期安全模式快照）关闭即实底 —— Haze 是独立引擎，
 * 但总闸是用户的逃生口，实验栏同受其约束；其余能力降级交给 Haze 自身。
 */
internal fun resolveLiquidNavRenderMode(glassEnabled: Boolean): LiquidNavRenderMode =
    if (glassEnabled) LiquidNavRenderMode.GLASS else LiquidNavRenderMode.SOLID

/** 能力口径（设置页如实告知用）：折射需 RuntimeShader（Android 13 起）。 */
internal fun resolveLiquidRefractionAvailable(sdkInt: Int): Boolean = sdkInt >= 33

/** 液滴高度缩放：归一化拉伸量 0..1 → 1 − [LiquidGlassTokens.LensSquash]·拉伸量。 */
internal fun resolveLiquidLensSquash(stretchNorm: Float): Float =
    1f - LiquidGlassTokens.LensSquash * stretchNorm.coerceIn(0f, 1f)

/**
 * 外壳薄膜色：主题 surface（随动态取色）× 明暗档不透明度。
 * sRGB 主题色经 Color.copy 会把 alpha 量化到 8 位（0.30 → 77/255），令牌值是设计值而非像素值。
 */
internal fun resolveLiquidShellTint(surface: Color, dark: Boolean): Color =
    surface.copy(alpha = if (dark) LiquidGlassTokens.ShellTintAlphaDark else LiquidGlassTokens.ShellTintAlphaLight)

/** 液滴薄膜色：主题 primary × [LiquidGlassTokens.LensTintAlpha]。 */
internal fun resolveLiquidLensTint(primary: Color): Color =
    primary.copy(alpha = LiquidGlassTokens.LensTintAlpha)

/** 实底档外壳色。 */
internal fun resolveLiquidSolidSurface(surface: Color): Color =
    surface.copy(alpha = LiquidGlassTokens.ShellFallbackAlpha)

private val CapsuleShape = ContinuousRoundedCornerShape(
    CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50),
)

/**
 * 外壳材质（磨砂厚玻璃）：Regular 基底 + 本栏光学与光照取值。
 * [dark] 取 App 主题明暗而非系统 uiMode —— 应用内深浅档可能独立于系统。
 */
internal fun liquidShellStyle(dark: Boolean, tintColor: Color, fallbackColor: Color): GlassStyle =
    GlassStyle.regular.then {
        shape(CapsuleShape)
        optics {
            copy(
                blurRadius = OpticalSizeValue.Fixed(LiquidGlassTokens.ShellBlurDp.dp),
                depth = OpticalSizeValue.Fixed(LiquidGlassTokens.ShellDepth),
                refractionStrength = LiquidGlassTokens.ShellRefractionStrength,
                refractionDisplacement = LiquidGlassTokens.ShellRefractionDisplacementDp.dp,
                refractionProfile = RefractionProfile.Edge(LiquidGlassTokens.ShellRefractionEdgeDp.dp),
                refractionDetailIntensity = 0f,
            )
        }
        tint(tintColor)
        fallbackColor(fallbackColor)
        lightPosition(BiasAlignment(LiquidGlassTokens.LightBiasX, LiquidGlassTokens.LightBiasY))
        specularIntensity(if (dark) LiquidGlassTokens.ShellSpecularDark else LiquidGlassTokens.ShellSpecularLight)
        rimHighlight(
            if (dark) LiquidGlassTokens.ShellRimDark else LiquidGlassTokens.ShellRimLight,
            LiquidGlassTokens.ShellRimWidth,
            LiquidGlassTokens.ShellRimSides,
        )
        edgeOutline(
            Color.White.copy(
                alpha = if (dark) LiquidGlassTokens.ShellOutlineAlphaDark else LiquidGlassTokens.ShellOutlineAlphaLight,
            ),
            LiquidGlassTokens.OutlineWidth,
            topAndBottomStrength = LiquidGlassTokens.ShellOutlineTopBottom,
        )
        chromaticAberrationStrength(LiquidGlassTokens.ShellChroma)
    }

/**
 * 液滴材质（清透玻璃）：Clear 基底 + 强边缘折射 + 主题色薄膜 + 按压响应。
 * 按压：横向鼓纵向压、折射增强、亮起追光（[pressTo]/[pressFrom] = motionScheme）。
 */
internal fun liquidLensStyle(
    dark: Boolean,
    tintColor: Color,
    fallbackColor: Color,
    pressTo: FiniteAnimationSpec<Float>,
    pressFrom: FiniteAnimationSpec<Float>,
): GlassStyle = GlassStyle.clear.then {
    shape(CapsuleShape)
    optics {
        copy(
            refractionStrength = LiquidGlassTokens.LensRefractionStrength,
            refractionDisplacement = LiquidGlassTokens.LensRefractionDisplacementDp.dp,
            refractionProfile = RefractionProfile.Edge(LiquidGlassTokens.LensRefractionEdgeDp.dp),
            blurRadius = OpticalSizeValue.Fixed(LiquidGlassTokens.LensBlurDp.dp),
            depth = OpticalSizeValue.Fixed(LiquidGlassTokens.LensDepth),
            refractionDetailIntensity = LiquidGlassTokens.LensRefractionDetail,
        )
    }
    tint(tintColor)
    fallbackColor(fallbackColor)
    specularIntensity(LiquidGlassTokens.LensSpecular)
    rimHighlight(1f, LiquidGlassTokens.LensRimWidth, LiquidGlassTokens.LensRimSides)
    edgeOutline(
        Color.White.copy(
            alpha = if (dark) LiquidGlassTokens.LensOutlineAlphaDark else LiquidGlassTokens.LensOutlineAlphaLight,
        ),
        LiquidGlassTokens.OutlineWidth,
    )
    edgeShadow(Color.Black.copy(alpha = 0.1f))
    chromaticAberrationStrength(LiquidGlassTokens.LensChroma)
    pressed {
        animate(toSpec = pressTo, fromSpec = pressFrom) {
            lightingIntensity(LiquidGlassTokens.LensPressLight)
            refractionMultiplier(LiquidGlassTokens.LensPressRefraction)
            scale(LiquidGlassTokens.LensPressScaleX, LiquidGlassTokens.LensPressScaleY)
        }
    }
}

/**
 * 实验栏与采样源的链接（Haze 类型不出本模块）：[input] 交给栏的 hazeGlass，
 * [source] 挂在内容根 Box 上（= 折射源）。[glassEnabled] 为玻璃总闸快照。
 */
@Stable
class LiquidGlassNavLink internal constructor(
    /** 玻璃材质的采样输入（Haze 类型，仅本模块消费）。 */
    internal val input: HazeInput,
    /** 内容根 Box 的采样源修饰符（宿主挂载；玻璃总闸关闭时为空修饰符）。 */
    val source: Modifier,
    /** 玻璃总闸快照：false = 实底档。 */
    val glassEnabled: Boolean,
)

/** 非空 = 实验栏接管默认玻璃档底栏（主题变体底栏不受影响）。 */
val LocalLiquidGlassNav: ProvidableCompositionLocal<LiquidGlassNavLink?> =
    compositionLocalOf { null }

/**
 * 采样源侧入口：[enabled] = 设置开关。关闭返回 null —— 不建 HazeState、
 * 不挂采样节点、零成本；开启时 Haze 源只在有消费方时才录制图层。
 */
@Composable
fun rememberLiquidGlassNavLink(enabled: Boolean, glassEnabled: Boolean): LiquidGlassNavLink? {
    if (!enabled) return null
    val state = rememberHazeState()
    return remember(state, glassEnabled) {
        // 玻璃总闸关闭 = 实底档：不挂采样节点（无消费方即无录制）。
        val source = if (glassEnabled) Modifier.hazeSource(state) else Modifier
        LiquidGlassNavLink(
            input = HazeInput.Sources(state),
            source = source,
            glassEnabled = glassEnabled,
        )
    }
}
