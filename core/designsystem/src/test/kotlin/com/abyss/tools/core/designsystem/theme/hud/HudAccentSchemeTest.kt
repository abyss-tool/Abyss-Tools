package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §26 三色制 · HUD 强调色线族契约测试 —— 替代已退役的 NightCityAccentTest
 * （夜之城线族随整档替换路线删除）与 §15 随机字色批次断言。
 *
 * 三重锚点（与第 19 步门禁 check_hud_accent_gate.py 双保险）：
 *  1. [CyberpunkAccent.parse] fail-closed：未知 / 空 / 大小写漂移 / null
 *     一律回落义眼红（绝不猜测、绝不静默降级成第三态）；
 *  2. [HudAccentLineFamilies] 三档三色冻结（主色调 / 副色调 / 白色过渡）
 *     与规格表逐值相等 + 暗阶（容器 / 描边 / 反线）premix 派生一致
 *     （漂移 = 契约失守）；
 *  3. WCAG 对比度红线：主 / 副色调 on Bg / Surface ≥4.5:1；白色过渡
 *     on Bg / Surface / 派生容器 ≥4.5:1。
 */
class HudAccentSchemeTest {

    // ── 1. fail-closed 解析 ──────────────────────────────────────────

    @Test
    fun parse_null_回落默认档() {
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse(null))
    }

    @Test
    fun parse_空串_回落默认档() {
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse(""))
    }

    @Test
    fun parse_未知值_回落默认档() {
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse("garbage"))
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse("video_neon"))
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse("ncity"))
    }

    @Test
    fun parse_大小写漂移_回落默认档() {
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse("EYE_RED"))
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse("Neon_Cyan"))
    }

    @Test
    fun parse_合法值_精确解析() {
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.parse("eye_red"))
        assertEquals(CyberpunkAccent.NEON_CYAN, CyberpunkAccent.parse("neon_cyan"))
        assertEquals(CyberpunkAccent.FLUX_YELLOW, CyberpunkAccent.parse("flux_yellow"))
    }

    @Test
    fun 强调色枚举_恰好三档_展示态属性齐全() {
        assertEquals(3, CyberpunkAccent.entries.size)
        CyberpunkAccent.entries.forEach {
            assertTrue("label 不得为空：$it", it.label.isNotBlank())
            assertTrue("labelEn 不得为空：$it", it.labelEn.isNotBlank())
        }
    }

    // ── 2. 三色冻结表（§26：每档恰 primary / secondary / white 三 token）──

    @Test
    fun 线族三色表_义眼红档_主副白与规格表一致() {
        val f = HudAccentLineFamilies.EYE_RED
        assertEquals(HudTokens.Red, f.primary)
        assertEquals(HudTokens.Cyan, f.secondary)
        assertEquals(HudTokens.White, f.white)
    }

    @Test
    fun 线族三色表_霓虹青档_主副白与规格表一致() {
        val f = HudAccentLineFamilies.NEON_CYAN
        assertEquals(HudTokens.Cyan, f.primary)
        assertEquals(HudTokens.Red, f.secondary)
        assertEquals(HudTokens.White, f.white)
    }

    @Test
    fun 线族三色表_荧光黄档_主副白与规格表一致() {
        val f = HudAccentLineFamilies.FLUX_YELLOW
        assertEquals(Color(0xFFFCEE0A), f.primary)
        assertEquals(HudTokens.Cyan, f.secondary)
        assertEquals(HudTokens.White, f.white)
    }

    @Test
    fun 线族暗阶_全部由三色premix派生_零手写hex() {
        // §26 三色制：容器 / 描边 / 反线 = lerp(Bg, 三色, 比例) 派生 ——
        // 与 HudLineFamily.premix 同源公式镜像（改比例须两处同批）。
        fun premix(c: Color, fraction: Float) = lerp(HudTokens.Bg, c, fraction)
        CyberpunkAccent.entries.forEach { accent ->
            val f = hudLineFamilyOf(accent)
            assertEquals("$accent primaryContainer", premix(f.primary, HudLineFamily.ContainerFraction), f.primaryContainer)
            assertEquals("$accent secondaryContainer", premix(f.secondary, HudLineFamily.ContainerFraction), f.secondaryContainer)
            assertEquals("$accent outline", premix(f.primary, HudLineFamily.OutlineFraction), f.outline)
            assertEquals("$accent outlineVariant", premix(f.primary, HudLineFamily.OutlineVariantFraction), f.outlineVariant)
            assertEquals("$accent inverseLine", premix(f.primary, HudLineFamily.InverseFraction), f.inverseLine)
        }
    }

    @Test
    fun 线族分发_按强调色映射() {
        assertEquals(HudAccentLineFamilies.EYE_RED, hudLineFamilyOf(CyberpunkAccent.EYE_RED))
        assertEquals(HudAccentLineFamilies.NEON_CYAN, hudLineFamilyOf(CyberpunkAccent.NEON_CYAN))
        assertEquals(HudAccentLineFamilies.FLUX_YELLOW, hudLineFamilyOf(CyberpunkAccent.FLUX_YELLOW))
    }

    // ── 3. 作用域色板 role 分发（hudColorScheme，§26 起单入参三色制）──

    @Test
    fun hudColorScheme_义眼红档_三色role映射() {
        val scheme = hudColorScheme(CyberpunkAccent.EYE_RED)
        // 主色调 → primary 家族 + 告警（tertiary）
        assertEquals(HudTokens.Red, scheme.primary)
        assertEquals(HudTokens.Red, scheme.tertiary)
        assertEquals(HudTokens.Bg, scheme.onPrimary)
        assertEquals(HudAccentLineFamilies.EYE_RED.primaryContainer, scheme.primaryContainer)
        assertEquals(HudAccentLineFamilies.EYE_RED.primaryContainer, scheme.tertiaryContainer)
        assertEquals(HudAccentLineFamilies.EYE_RED.inverseLine, scheme.inversePrimary)
        // 副色调 → secondary 家族
        assertEquals(HudTokens.Cyan, scheme.secondary)
        assertEquals(HudTokens.Bg, scheme.onSecondary)
        assertEquals(HudAccentLineFamilies.EYE_RED.secondaryContainer, scheme.secondaryContainer)
        // 白色过渡 → 全部正文 role
        assertEquals(HudTokens.White, scheme.onSurface)
        assertEquals(HudTokens.White, scheme.onBackground)
        assertEquals(HudTokens.White, scheme.onPrimaryContainer)
        assertEquals(HudTokens.White, scheme.onSecondaryContainer)
        assertEquals(HudTokens.White, scheme.onTertiaryContainer)
        assertEquals(HudTokens.White, scheme.onError)
        assertEquals(HudTokens.White, scheme.onErrorContainer)
        assertEquals(HudTokens.White, scheme.inverseOnSurface)
        // 骨架冻结共享
        assertEquals(HudTokens.Bg, scheme.background)
        assertEquals(HudTokens.Surface, scheme.surface)
        assertEquals(HudTokens.TextDim, scheme.onSurfaceVariant)
        assertEquals(HudTokens.Red, scheme.error)
        // Snackbar / Tooltip：深底浮层 + 白色正文。
        assertEquals(HudTokens.Surface, scheme.inverseSurface)
    }

    @Test
    fun hudColorScheme_三档正文恒白() {
        // §26 三色制：白色过渡为线族内常量 —— 任何档位正文都不得复现
        // §15 随机字色（暖白 #F2E9EA 与随机强调色档零复现）。
        CyberpunkAccent.entries.forEach { accent ->
            val scheme = hudColorScheme(accent)
            assertEquals(HudTokens.White, scheme.onSurface)
            assertEquals(HudTokens.White, scheme.onBackground)
            assertEquals(Color(0xFFFFFFFF), scheme.onSurface)
        }
    }

    @Test
    fun hudColorScheme_霓虹青档_线族换装() {
        val scheme = hudColorScheme(CyberpunkAccent.NEON_CYAN)
        assertEquals(HudTokens.Cyan, scheme.primary)
        assertEquals(HudTokens.Red, scheme.secondary)
        // 骨架零漂移（冻结共享）
        assertEquals(HudTokens.Bg, scheme.background)
        assertEquals(HudTokens.Surface, scheme.surface)
    }

    @Test
    fun hudColorScheme_荧光黄档_线族换装() {
        val scheme = hudColorScheme(CyberpunkAccent.FLUX_YELLOW)
        assertEquals(Color(0xFFFCEE0A), scheme.primary)
        assertEquals(HudTokens.Cyan, scheme.secondary)
        assertEquals(HudTokens.Bg, scheme.background)
        assertEquals(HudTokens.White, scheme.onSurface)
    }

    // ── 4. WCAG 对比度红线（信息层 ≥4.5:1）──────────────────────────

    @Test
    fun 线族对比度_三档全绿() {
        val bg = HudTokens.Bg
        CyberpunkAccent.entries.forEach { accent ->
            val f = hudLineFamilyOf(accent)
            assertTrue(
                "$accent 主色调 on Bg 信息层 ≥4.5:1，实测 ${contrast(f.primary, bg)}",
                contrast(f.primary, bg) >= 4.5,
            )
            assertTrue(
                "$accent 主色调 on Surface 信息层 ≥4.5:1，实测 ${contrast(f.primary, HudTokens.Surface)}",
                contrast(f.primary, HudTokens.Surface) >= 4.5,
            )
            assertTrue(
                "$accent 副色调 on Bg 信息层 ≥4.5:1，实测 ${contrast(f.secondary, bg)}",
                contrast(f.secondary, bg) >= 4.5,
            )
            assertTrue(
                "$accent 白色过渡 on Bg ≥4.5:1，实测 ${contrast(f.white, bg)}",
                contrast(f.white, bg) >= 4.5,
            )
            assertTrue(
                "$accent 白色过渡 on 主色调容器 ≥4.5:1，实测 ${contrast(f.white, f.primaryContainer)}",
                contrast(f.white, f.primaryContainer) >= 4.5,
            )
            assertTrue(
                "$accent 白色过渡 on 副色调容器 ≥4.5:1，实测 ${contrast(f.white, f.secondaryContainer)}",
                contrast(f.white, f.secondaryContainer) >= 4.5,
            )
        }
    }

    // ── 工具：WCAG 相对亮度对比度（与 HudThemeTest 同口径）────────────

    private fun luminance(c: Color): Double {
        fun ch(v: Float): Double {
            val s = v.toDouble() / 255.0
            return if (s <= 0.04045) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(c.red * 255f) + 0.7152 * ch(c.green * 255f) + 0.0722 * ch(c.blue * 255f)
    }

    private fun contrast(fg: Color, bg: Color): Double {
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        val hi = maxOf(l1, l2)
        val lo = minOf(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }
}
