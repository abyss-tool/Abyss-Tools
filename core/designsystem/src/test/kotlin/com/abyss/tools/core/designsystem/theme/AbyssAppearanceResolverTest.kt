package com.abyss.tools.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.sp
import com.abyss.tools.core.common.appearance.AppearanceContract
import com.abyss.tools.core.common.appearance.AppearanceThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * N-APR-001 · BASE 冻结色板与解析器下沉的零漂移守卫（DC-026 FR-004）。
 *
 * Theme.kt 的 AbyssDarkColors / AbyssLightColors 自 core:common 冻结表构造
 * 后，「构造处 ↔ 冻结表 ↔ 三个插件镜像」三方一致性由本测试 + 门禁 A4 双保险：
 *  - 本测试把**原始主题的每一个显式角色**钉死在 v0.12.156 基线字面量上 ——
 *    Theme.kt 或冻结表任一侧被改坏即红；
 *  - 解析器（resolveAbyss*）与 AbyssTheme 装配同源，此处钉 10 态投影与
 *    M3 缺省角色（surfaceTint = primary）的语义不变。
 */
class AbyssAppearanceResolverTest {

    @Test
    fun baseDarkSchemePinsEveryExplicitRole() {
        val scheme = resolveAbyssColorScheme(AppearanceThemeId.BASE, isDark = true, dynamicScheme = null)
        assertEquals(Color(0xFF7EC8FF), scheme.primary)
        assertEquals(Color(0xFF00293D), scheme.onPrimary)
        assertEquals(Color(0xFF0E425F), scheme.primaryContainer)
        assertEquals(Color(0xFFCBE5FF), scheme.onPrimaryContainer)
        assertEquals(Color(0xFF4FD8EB), scheme.secondary)
        assertEquals(Color(0xFF00323A), scheme.onSecondary)
        assertEquals(Color(0xFF0F454F), scheme.secondaryContainer)
        assertEquals(Color(0xFFB4EBF7), scheme.onSecondaryContainer)
        assertEquals(Color(0xFFB9A6FF), scheme.tertiary)
        assertEquals(Color(0xFF221040), scheme.onTertiary)
        assertEquals(Color(0xFF392968), scheme.tertiaryContainer)
        assertEquals(Color(0xFFDCC7FF), scheme.onTertiaryContainer)
        assertEquals(Color(0xFFFFB4AB), scheme.error)
        assertEquals(Color(0xFF690005), scheme.onError)
        assertEquals(Color(0xFF93000A), scheme.errorContainer)
        assertEquals(Color(0xFFFFDAD6), scheme.onErrorContainer)
        assertEquals(Color(0xFF0A0E13), scheme.background)
        assertEquals(Color(0xFFDCE3EA), scheme.onBackground)
        assertEquals(Color(0xFF0F141B), scheme.surface)
        assertEquals(Color(0xFFDCE3EA), scheme.onSurface)
        assertEquals(Color(0xFF090D12), scheme.surfaceContainerLowest)
        assertEquals(Color(0xFF12171E), scheme.surfaceContainerLow)
        assertEquals(Color(0xFF161C24), scheme.surfaceContainer)
        assertEquals(Color(0xFF1C242E), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFF27303C), scheme.surfaceContainerHighest)
        assertEquals(Color(0xFF1A222D), scheme.surfaceVariant)
        assertEquals(Color(0xFFB3C0CF), scheme.onSurfaceVariant)
        assertEquals(Color(0xFF5A6B7D), scheme.outline)
        assertEquals(Color(0xFF2C3743), scheme.outlineVariant)
        assertEquals(Color(0xFFDCE3EA), scheme.inverseSurface)
        assertEquals(Color(0xFF12161C), scheme.inverseOnSurface)
        assertEquals(Color(0xFF1E5F86), scheme.inversePrimary)
    }

    @Test
    fun baseLightSchemePinsEveryExplicitRole() {
        val scheme = resolveAbyssColorScheme(AppearanceThemeId.BASE, isDark = false, dynamicScheme = null)
        assertEquals(Color(0xFF1E5F86), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFFCBE5FF), scheme.primaryContainer)
        assertEquals(Color(0xFF001E2E), scheme.onPrimaryContainer)
        assertEquals(Color(0xFF0F6B7A), scheme.secondary)
        assertEquals(Color(0xFFFFFFFF), scheme.onSecondary)
        assertEquals(Color(0xFFB4EBF7), scheme.secondaryContainer)
        assertEquals(Color(0xFF002027), scheme.onSecondaryContainer)
        assertEquals(Color(0xFF5A43A5), scheme.tertiary)
        assertEquals(Color(0xFFFFFFFF), scheme.onTertiary)
        assertEquals(Color(0xFFDCC7FF), scheme.tertiaryContainer)
        assertEquals(Color(0xFF17005E), scheme.onTertiaryContainer)
        assertEquals(Color(0xFF93000A), scheme.error)
        assertEquals(Color(0xFFFFFFFF), scheme.onError)
        assertEquals(Color(0xFFFFDAD6), scheme.errorContainer)
        assertEquals(Color(0xFF410002), scheme.onErrorContainer)
        assertEquals(Color(0xFFF7FAFE), scheme.background)
        assertEquals(Color(0xFF101418), scheme.onBackground)
        assertEquals(Color(0xFFFDFCFF), scheme.surface)
        assertEquals(Color(0xFF101418), scheme.onSurface)
        assertEquals(Color(0xFFFFFFFF), scheme.surfaceContainerLowest)
        assertEquals(Color(0xFFF0F5FA), scheme.surfaceContainerLow)
        assertEquals(Color(0xFFEAF0F6), scheme.surfaceContainer)
        assertEquals(Color(0xFFE4EBF2), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFFDEE6EE), scheme.surfaceContainerHighest)
        assertEquals(Color(0xFFDEE8F1), scheme.surfaceVariant)
        assertEquals(Color(0xFF41484F), scheme.onSurfaceVariant)
        assertEquals(Color(0xFF717881), scheme.outline)
        assertEquals(Color(0xFFC1C7CF), scheme.outlineVariant)
    }

    @Test
    fun baseSchemeM3DefaultsPreserved() {
        // 未显式给值的角色走 material3 基线缺省：surfaceTint = primary、
        // scrim 不透明黑 —— 快照序列化读全 36 角色时这些缺省必须稳定。
        val dark = resolveAbyssColorScheme(AppearanceThemeId.BASE, isDark = true, dynamicScheme = null)
        assertEquals(dark.primary, dark.surfaceTint)
        val light = resolveAbyssColorScheme(AppearanceThemeId.BASE, isDark = false, dynamicScheme = null)
        assertEquals(light.primary, light.surfaceTint)
    }

    @Test
    fun frozenTablesMatchResolverOutput() {
        // 冻结表 ↔ 解析器输出逐角色等值（构造链端到端）。
        for (isDark in listOf(true, false)) {
            val scheme = resolveAbyssColorScheme(AppearanceThemeId.BASE, isDark = isDark, dynamicScheme = null)
            val table = if (isDark) AppearanceContract.BASE_DARK_ARGB else AppearanceContract.BASE_LIGHT_ARGB
            for ((role, argb) in table) {
                val actual = when (role) {
                    "primary" -> scheme.primary.toArgbLong()
                    "background" -> scheme.background.toArgbLong()
                    "surface" -> scheme.surface.toArgbLong()
                    "outline" -> scheme.outline.toArgbLong()
                    else -> continue // 代表性抽检：全量钉死由上两个用例的字面量断言承担。
                }
                assertEquals("角色 $role 与冻结表不一致（isDark=$isDark）", argb, actual)
            }
        }
    }

    @Test
    fun themeProjectionTenLegalStates() {
        // 10 合法态投影（ThemeFlags.isLegal 口径）。
        assertEquals(AppearanceThemeId.BASE, AppearanceContract.themeIdOf(false, false, false, false, false, false, false, false, false))
        assertEquals(AppearanceThemeId.MONO, AppearanceContract.themeIdOf(true, false, false, false, false, false, false, false, false))
        assertEquals(AppearanceThemeId.CYBERPUNK, AppearanceContract.themeIdOf(false, true, false, false, false, false, false, false, false))
        assertEquals(AppearanceThemeId.STOMPBOX, AppearanceContract.themeIdOf(false, false, true, false, false, false, false, false, false))
        assertEquals(AppearanceThemeId.TUFT, AppearanceContract.themeIdOf(false, false, false, true, false, false, false, false, false))
        assertEquals(AppearanceThemeId.POSY, AppearanceContract.themeIdOf(false, false, false, false, true, false, false, false, false))
        assertEquals(AppearanceThemeId.EMBER, AppearanceContract.themeIdOf(false, false, false, false, false, true, false, false, false))
        assertEquals(AppearanceThemeId.IVORY, AppearanceContract.themeIdOf(false, false, false, false, false, false, true, false, false))
        assertEquals(AppearanceThemeId.TIDELAMP, AppearanceContract.themeIdOf(false, false, false, false, false, false, false, true, false))
        assertEquals(AppearanceThemeId.CANDYWHEEL, AppearanceContract.themeIdOf(false, false, false, false, false, false, false, false, true))
    }

    @Test
    fun themeProjectionIllegalCombosDeterministic() {
        // 持久化层坏值（多档同开）确定性兜底：投影优先级与装配 when 分支
        // 顺序同构（mono 最高、cyberpunk 无色板分支排最后）。
        assertEquals(AppearanceThemeId.MONO, AppearanceContract.themeIdOf(true, true, false, false, false, false, false, false, false))
        assertEquals(AppearanceThemeId.STOMPBOX, AppearanceContract.themeIdOf(false, true, true, false, false, false, false, false, false))
        assertEquals(AppearanceThemeId.CANDYWHEEL, AppearanceContract.themeIdOf(false, true, false, false, false, false, false, false, true))
        assertEquals(AppearanceThemeId.CYBERPUNK, AppearanceContract.themeIdOf(false, true, false, false, false, false, false, false, false))
    }

    @Test
    fun resolverSwapsWholeSchemePerTheme() {
        val base = resolveAbyssColorScheme(AppearanceThemeId.BASE, isDark = true, dynamicScheme = null)
        val stompbox = resolveAbyssColorScheme(AppearanceThemeId.STOMPBOX, isDark = true, dynamicScheme = null)
        assertNotEquals(base.background, stompbox.background)
        // 动态取色方案透传（工厂预算后传入，解析器不二次裁决）。
        val dynamic = darkColorScheme(primary = Color(0xFF123456))
        assertSame(dynamic, resolveAbyssColorScheme(AppearanceThemeId.BASE, true, dynamic))
    }

    @Test
    fun typographyAndShapesResolvePerTheme() {
        val baseType = resolveAbyssTypography(AppearanceThemeId.BASE)
        assertEquals(57.sp, baseType.displayLarge.fontSize)
        assertEquals(16.sp, baseType.bodyLarge.fontSize)
        val candyType = resolveAbyssTypography(AppearanceThemeId.CANDYWHEEL)
        assertNotEquals(baseType.displayLarge, candyType.displayLarge)
        assertNotSame(resolveAbyssShapes(AppearanceThemeId.BASE), resolveAbyssShapes(AppearanceThemeId.IVORY))
    }

    /** Color → ARGB Long（与冻结表同形态）。 */
    private fun Color.toArgbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL
}
