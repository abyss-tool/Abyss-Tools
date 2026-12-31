package com.abyss.tools.appearance

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.AbyssEdgeTint
import com.abyss.tools.core.common.AbyssIndicatorStyle
import com.abyss.tools.core.common.RenderSafeMode
import com.abyss.tools.core.common.appearance.AppearanceBackgroundSpec
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceCandyWheelBody
import com.abyss.tools.core.common.appearance.AppearanceCyberpunkAccent
import com.abyss.tools.core.common.appearance.AppearanceEdgeTint
import com.abyss.tools.core.common.appearance.AppearanceFontFamilyId
import com.abyss.tools.core.common.appearance.AppearanceGlassSpec
import com.abyss.tools.core.common.appearance.AppearanceHudMotion
import com.abyss.tools.core.common.appearance.AppearanceHudSpec
import com.abyss.tools.core.common.appearance.AppearanceIdentitySpec
import com.abyss.tools.core.common.appearance.AppearanceIndicatorStyle
import com.abyss.tools.core.common.appearance.AppearanceSnapshot
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import com.abyss.tools.core.common.appearance.AppearanceTypeSpec
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import com.abyss.tools.core.designsystem.theme.candywheel.CandyWheelBody
import com.abyss.tools.core.designsystem.theme.hud.HudJetBrainsMono
import com.abyss.tools.core.designsystem.theme.hud.HudMotion
import com.abyss.tools.core.designsystem.theme.hud.HudNoRoundShapes
import com.abyss.tools.core.designsystem.theme.hud.HudRajdhani
import com.abyss.tools.core.designsystem.theme.hud.hudColorScheme
import com.abyss.tools.core.designsystem.theme.hud.hudTypography
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonDisplayFont
import com.abyss.tools.core.designsystem.theme.emberribbon.EmberRibbonTextFont
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelDisplayFont
import com.abyss.tools.core.designsystem.theme.posylaurel.PosyLaurelTextFont
import com.abyss.tools.core.designsystem.theme.resolveAbyssColorScheme
import com.abyss.tools.core.designsystem.theme.resolveAbyssShapes
import com.abyss.tools.core.designsystem.theme.resolveAbyssTypography
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDisplayFont
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampDisplayFont
import com.abyss.tools.core.designsystem.theme.tidelamp.TideLampTextFont
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDisplayFont
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyTextFont
import com.abyss.tools.core.common.wallpaper.WallpaperSourceChoice
import com.abyss.tools.feature.settings.SettingsRepository
import java.io.File

/**
 * N-APR-001 / ADR-022 D-1 · 外观快照工厂（宿主侧唯一签发点）。
 *
 * 把「设置仓储的原始偏好」解析成**已生效**的外观快照：色板 / 字阶 / 形状
 * 全部经 [resolveAbyssColorScheme] 等共享解析器（与 AbyssTheme 装配同一
 * 裁决，D-5 杜绝「宿主一套、快照另一套」）；赛博档按装配点真实形态叠加
 * HUD 派生（hudColorScheme / hudTypography / HudNoRoundShapes —— 用户
 * 实际看到的就是这三件）。
 *
 * 纪律（H5）：本工厂不二次裁决 ThemeFlags —— themeId 由契约的确定性投影
 * 派生；动态取色仅在九档全关 + Android 12+ 时生效（与 AbyssTheme 的
 * effectiveDynamic 链语义等价）。
 */
object AppearanceSnapshotFactory {

    /**
     * 解析当前生效外观（主线程或 Binder 线程皆可 —— 只读快照，无写面）。
     *
     * @param hudMotion HUD 动效档（装配链同一来源：HudThemeController.effectiveMotion）
     */
    fun build(context: Context, settings: SettingsRepository, hudMotion: HudMotion): AppearanceSnapshot {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val themeId = AppearanceContract.themeIdOf(
            mono = settings.monoTheme,
            cyberpunk = settings.cyberpunkTheme,
            stompbox = settings.stompboxTheme,
            tuft = settings.tuftTheme,
            posy = settings.posyTheme,
            ember = settings.emberTheme,
            ivory = settings.ivoryTheme,
            tideLamp = settings.tideLampTheme,
            candyWheel = settings.candyWheelTheme,
        )
        val dynamicColorEffective = settings.dynamicColor &&
            themeId == AppearanceThemeId.BASE &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val dynamicScheme = if (dynamicColorEffective) {
            if (isDark) {
                androidx.compose.material3.dynamicDarkColorScheme(context)
            } else {
                androidx.compose.material3.dynamicLightColorScheme(context)
            }
        } else {
            null
        }

        // 装配点真实形态：赛博档的可见色板 = HUD 派生（HudTheme wrapper 在
        // AbyssTheme 内侧整档替换），字阶 = hudTypography(基线)，形状 = 切角阶梯。
        val hudActive = themeId == AppearanceThemeId.CYBERPUNK
        val baseScheme = resolveAbyssColorScheme(
            themeId = themeId,
            isDark = isDark,
            dynamicScheme = dynamicScheme,
            candyWheelBody = settings.candyWheelBody,
            // #467：可玩选项与装配点同源（非默认选项不再触发自检漂移）
            options = settings.themeOptions.snapshot,
        )
        val effectiveScheme = if (hudActive) hudColorScheme(settings.cyberpunkAccent) else baseScheme
        val effectiveTypography = if (hudActive) {
            hudTypography(resolveAbyssTypography(themeId))
        } else {
            resolveAbyssTypography(themeId)
        }
        val effectiveShapes = if (hudActive) HudNoRoundShapes else resolveAbyssShapes(themeId)

        return AppearanceSnapshot(
            schema = AppearanceContract.SCHEMA,
            revision = "",
            issuedAtEpochMs = System.currentTimeMillis(),
            hostVersionCode = AppInfo.VERSION_CODE,
            hostPackage = AppearanceContract.HOST_PACKAGE,
            themeId = themeId,
            darkTheme = isDark,
            dynamicColorEffective = dynamicColorEffective,
            colors = serializeColors(effectiveScheme),
            typography = serializeTypography(effectiveTypography),
            shapes = serializeShapes(effectiveShapes),
            shapeCut = hudActive,
            glass = serializeGlass(context, settings, themeId, isDark, dynamicColorEffective),
            indicatorStyle = when (settings.navIndicatorStyle) {
                AbyssIndicatorStyle.FROSTED -> AppearanceIndicatorStyle.FROSTED
                AbyssIndicatorStyle.CLEAR -> AppearanceIndicatorStyle.CLEAR
            },
            cyberpunkAccent = when (settings.cyberpunkAccent) {
                CyberpunkAccent.EYE_RED -> AppearanceCyberpunkAccent.EYE_RED
                CyberpunkAccent.NEON_CYAN -> AppearanceCyberpunkAccent.NEON_CYAN
                CyberpunkAccent.FLUX_YELLOW -> AppearanceCyberpunkAccent.FLUX_YELLOW
            },
            candyWheelBody = when (settings.candyWheelBody) {
                CandyWheelBody.CYAN -> AppearanceCandyWheelBody.CYAN
                CandyWheelBody.MAGENTA -> AppearanceCandyWheelBody.MAGENTA
                CandyWheelBody.GRAPE -> AppearanceCandyWheelBody.GRAPE
                CandyWheelBody.LIME -> AppearanceCandyWheelBody.LIME
                CandyWheelBody.GUNMETAL -> AppearanceCandyWheelBody.GUNMETAL
            },
            hud = AppearanceHudSpec(
                enabled = hudActive,
                motion = when (hudMotion) {
                    HudMotion.FULL -> AppearanceHudMotion.FULL
                    HudMotion.REDUCED_MOTION -> AppearanceHudMotion.REDUCED
                    HudMotion.STATIC -> AppearanceHudMotion.STATIC
                    HudMotion.HIGH_CONTRAST -> AppearanceHudMotion.HIGH_CONTRAST
                    HudMotion.FUSION -> AppearanceHudMotion.FUSION
                },
            ),
            background = AppearanceBackgroundSpec(
                enabled = settings.bgEnabled,
                grayscale = settings.bgGrayscale,
                scrim = settings.bgScrim.toDouble(),
                sourceChoice = settings.wallpaperSourceChoice.storage,
                bridgeEnabled = settings.bridgeEnabled,
            ),
            identity = AppearanceIdentitySpec(
                launcherIcon = settings.launcherIcon.storageValue,
                hostLabel = context.applicationInfo.loadLabel(context.packageManager).toString(),
            ),
            applicability = AppearanceContract.APPLICABILITY,
        )
    }

    // ── 序列化（36 色彩角色 / 15 字阶角色 / 8 形状阶梯，逐角色读真实值）──

    private fun serializeColors(scheme: ColorScheme): Map<String, String> = linkedMapOf(
        "primary" to scheme.primary.hex(),
        "onPrimary" to scheme.onPrimary.hex(),
        "primaryContainer" to scheme.primaryContainer.hex(),
        "onPrimaryContainer" to scheme.onPrimaryContainer.hex(),
        "inversePrimary" to scheme.inversePrimary.hex(),
        "secondary" to scheme.secondary.hex(),
        "onSecondary" to scheme.onSecondary.hex(),
        "secondaryContainer" to scheme.secondaryContainer.hex(),
        "onSecondaryContainer" to scheme.onSecondaryContainer.hex(),
        "tertiary" to scheme.tertiary.hex(),
        "onTertiary" to scheme.onTertiary.hex(),
        "tertiaryContainer" to scheme.tertiaryContainer.hex(),
        "onTertiaryContainer" to scheme.onTertiaryContainer.hex(),
        "background" to scheme.background.hex(),
        "onBackground" to scheme.onBackground.hex(),
        "surface" to scheme.surface.hex(),
        "onSurface" to scheme.onSurface.hex(),
        "surfaceVariant" to scheme.surfaceVariant.hex(),
        "onSurfaceVariant" to scheme.onSurfaceVariant.hex(),
        "surfaceTint" to scheme.surfaceTint.hex(),
        "inverseSurface" to scheme.inverseSurface.hex(),
        "inverseOnSurface" to scheme.inverseOnSurface.hex(),
        "error" to scheme.error.hex(),
        "onError" to scheme.onError.hex(),
        "errorContainer" to scheme.errorContainer.hex(),
        "onErrorContainer" to scheme.onErrorContainer.hex(),
        "outline" to scheme.outline.hex(),
        "outlineVariant" to scheme.outlineVariant.hex(),
        "scrim" to scheme.scrim.hex(),
        "surfaceDim" to scheme.surfaceDim.hex(),
        "surfaceBright" to scheme.surfaceBright.hex(),
        "surfaceContainerLowest" to scheme.surfaceContainerLowest.hex(),
        "surfaceContainerLow" to scheme.surfaceContainerLow.hex(),
        "surfaceContainer" to scheme.surfaceContainer.hex(),
        "surfaceContainerHigh" to scheme.surfaceContainerHigh.hex(),
        "surfaceContainerHighest" to scheme.surfaceContainerHighest.hex(),
    )

    private fun serializeTypography(typography: Typography): Map<String, AppearanceTypeSpec> {
        fun spec(style: TextStyle) = AppearanceTypeSpec(
            fontSizeSp = style.fontSize.spValue,
            lineHeightSp = style.lineHeight.takeIf { it != TextUnit.Unspecified }?.spValue,
            fontWeight = style.fontWeight?.weight,
            letterSpacingSp = style.letterSpacing.takeIf { it != TextUnit.Unspecified }?.spValue,
            fontFamilyId = familyIdOf(style.fontFamily),
        )
        return linkedMapOf(
            "displayLarge" to spec(typography.displayLarge),
            "displayMedium" to spec(typography.displayMedium),
            "displaySmall" to spec(typography.displaySmall),
            "headlineLarge" to spec(typography.headlineLarge),
            "headlineMedium" to spec(typography.headlineMedium),
            "headlineSmall" to spec(typography.headlineSmall),
            "titleLarge" to spec(typography.titleLarge),
            "titleMedium" to spec(typography.titleMedium),
            "titleSmall" to spec(typography.titleSmall),
            "bodyLarge" to spec(typography.bodyLarge),
            "bodyMedium" to spec(typography.bodyMedium),
            "bodySmall" to spec(typography.bodySmall),
            "labelLarge" to spec(typography.labelLarge),
            "labelMedium" to spec(typography.labelMedium),
            "labelSmall" to spec(typography.labelSmall),
        )
    }

    /**
     * 字族识别：与主题包公开字族常量做同一性比对（同一 top-level 实例，
     * 无第二数据链）；未知字族回落 DEFAULT（重建侧系统缺省，观感兜底）。
     */
    private fun familyIdOf(family: FontFamily?): AppearanceFontFamilyId = when (family) {
        null, FontFamily.Default -> AppearanceFontFamilyId.DEFAULT
        FontFamily.SansSerif -> AppearanceFontFamilyId.SANS_SERIF
        FontFamily.Serif -> AppearanceFontFamilyId.SERIF
        FontFamily.Monospace -> AppearanceFontFamilyId.MONOSPACE
        HudRajdhani -> AppearanceFontFamilyId.RAJDHANI
        HudJetBrainsMono -> AppearanceFontFamilyId.JETBRAINS_MONO
        StompboxDisplayFont -> AppearanceFontFamilyId.ARCHIVO_BLACK
        PosyLaurelDisplayFont, PosyLaurelTextFont,
        TuftTallyDisplayFont, TuftTallyTextFont,
        EmberRibbonDisplayFont, EmberRibbonTextFont,
        TideLampDisplayFont, TideLampTextFont,
        -> AppearanceFontFamilyId.BALOO2
        else -> AppearanceFontFamilyId.DEFAULT
    }

    /** 形状阶梯序列化：单位密度下读回角半径 dp 值（CornerSize.toPx 直读）。 */
    private fun serializeShapes(shapes: Shapes): Map<String, Double> {
        val density = object : Density {
            override val density: Float = 1f
            override val fontScale: Float = 1f
        }
        fun dpOf(shape: androidx.compose.ui.graphics.Shape): Double {
            val corner = shape as? CornerBasedShape
                // 理由注释（sensitive_api）：形状族理论上可出现非角基类，读不到
                // 角半径时诚实落 0（平角），不抛异常阻塞快照签发。
                ?: return 0.0
            return corner.topStart.toPx(Size.Zero, density).toDouble()
        }
        return linkedMapOf(
            "extraSmall" to dpOf(shapes.extraSmall),
            "small" to dpOf(shapes.small),
            "medium" to dpOf(shapes.medium),
            "large" to dpOf(shapes.large),
            "extraLarge" to dpOf(shapes.extraLarge),
            "largeIncreased" to dpOf(shapes.largeIncreased),
            "extraLargeIncreased" to dpOf(shapes.extraLargeIncreased),
            "extraExtraLarge" to dpOf(shapes.extraExtraLarge),
        )
    }

    private fun serializeGlass(
        context: Context,
        settings: SettingsRepository,
        themeId: AppearanceThemeId,
        isDark: Boolean,
        dynamicColorEffective: Boolean,
    ): AppearanceGlassSpec {
        // lensEnabled 与装配链同源：RenderSafeMode 会话判定（FROSTED/NO_LENS
        // 即停透镜）—— currentDecision 是纯读文件函数，无副作用。
        val glassMode = RenderSafeMode.currentDecision(
            File(context.filesDir, RenderSafeMode.FILE_NAME),
        ).glassMode
        return AppearanceGlassSpec(
            intensity = settings.glassIntensity.toDouble(),
            chromatic = settings.glassChromatic,
            edgeGlow = settings.glassEdgeGlow.toDouble(),
            edgeLightEnabled = settings.glassEdgeLightEnabled,
            tintOpacity = settings.glassTintOpacity.toDouble(),
            blurScale = settings.glassBlurScale.toDouble(),
            lensScale = settings.glassLensScale.toDouble(),
            dropletMagnify = settings.glassDropletMagnify,
            edgeTint = when (settings.glassEdgeTint) {
                AbyssEdgeTint.COLD -> AppearanceEdgeTint.COLD
                AbyssEdgeTint.WARM -> AppearanceEdgeTint.WARM
                AbyssEdgeTint.AURORA -> AppearanceEdgeTint.AURORA
            },
            liquidBounce = settings.glassLiquidBounce,
            zeroDisplacement = settings.glassZeroDisplacement,
            touchRim = settings.glassTouchRim.toDouble(),
            pressDeform = settings.glassPressDeform.toDouble(),
            reboundDamping = settings.glassReboundDamping.toDouble(),
            samplingLive = (settings.bgEnabled || settings.bridgeEnabled) &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            lensEnabled = glassMode == RenderSafeMode.GlassMode.FULL,
            snapshotScale = settings.glassSnapshotScale,
            inAppScrimLight = settings.inAppScrimLight.toDouble(),
            paletteId = glassPaletteId(themeId, isDark, dynamicColorEffective),
        )
    }

    /** 玻璃色板 id 派生（与 AbyssTheme glassPalette when 分支同构）。 */
    private fun glassPaletteId(themeId: AppearanceThemeId, isDark: Boolean, dynamic: Boolean): String = when {
        themeId == AppearanceThemeId.MONO -> "MONO"
        themeId == AppearanceThemeId.STOMPBOX -> "STOMPBOX"
        themeId == AppearanceThemeId.TUFT -> "TUFT"
        themeId == AppearanceThemeId.POSY -> "POSY"
        themeId == AppearanceThemeId.EMBER -> "EMBER"
        themeId == AppearanceThemeId.IVORY -> "IVORY"
        themeId == AppearanceThemeId.TIDELAMP -> "TIDELAMP"
        themeId == AppearanceThemeId.CANDYWHEEL -> "CANDYWHEEL"
        dynamic -> "DYNAMIC"
        else -> if (isDark) "BASE_DARK" else "BASE_LIGHT"
    }

    private fun Color.hex(): String = "%08X".format(toArgb())

    /** TextUnit → sp 数值（em / unspecified 形态理论不出现，诚实取原值交校验器裁决）。 */
    private val TextUnit.spValue: Double
        get() = if (type == TextUnitType.Sp) value.toDouble() else value.toDouble()
}
