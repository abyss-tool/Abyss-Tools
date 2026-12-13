package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.graphics.Color
import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合并批次（赛博朋克2077 = 深渊HUD主线）· HUD 强调色线族契约测试
 * —— 替代已退役的 NightCityAccentTest（夜之城线族随整档替换路线删除）。
 *
 * 三重锚点（与第 19 步门禁 check_hud_accent_gate.py 双保险）：
 *  1. [CyberpunkAccent.parse] fail-closed：未知 / 空 / 大小写漂移 / null
 *     一律回落义眼红（绝不猜测、绝不静默降级成第三态）；
 *  2. [HudAccentLineFamilies] 三线族冻结 hex：义眼红 / 霓虹青 / 荧光黄
 *     与规格表逐值相等（漂移 = 契约失守）；
 *  3. WCAG 对比度红线：线族图形档 ≥3:1、信息层（on*Container 家族）≥4.5:1、
 *     状态 / 告警色 on 近黑底 ≥4.5:1。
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

    // ── 2. 线族冻结 hex（合并批次规格表）──────────────────────────────

    @Test
    fun 线族冻结表_义眼红档_与规格表逐值一致() {
        val f = HudAccentLineFamilies.EYE_RED
        assertEquals(HudTokens.Red, f.line)
        // §15：onLineContainer 退役 —— 容器正文色改由随机字色入参承载。
        assertEquals(Color(0xFF2A0F14), f.lineContainer)
        assertEquals(HudTokens.Cyan, f.status)
        assertEquals(Color(0xFF0E2A30), f.statusContainer)
        assertEquals(HudTokens.Cyan, f.onStatusContainer)
        assertEquals(HudTokens.Amber, f.warn)
        assertEquals(Color(0xFF2A1A00), f.warnContainer)
        assertEquals(Color(0xFF8A2E38), f.outline)
        assertEquals(Color(0xFF3A1218), f.outlineVariant)
        assertEquals(HudTokens.Red, f.inverseLine)
    }

    @Test
    fun 线族冻结表_霓虹青档_与规格表逐值一致() {
        val f = HudAccentLineFamilies.NEON_CYAN
        assertEquals(HudTokens.Cyan, f.line)
        assertEquals(Color(0xFF0E2A30), f.lineContainer)
        assertEquals(HudTokens.Red, f.status)
        assertEquals(Color(0xFF2A0F14), f.statusContainer)
        assertEquals(HudTokens.Red, f.onStatusContainer)
        assertEquals(HudTokens.Amber, f.warn)
        assertEquals(Color(0xFF2A1A00), f.warnContainer)
        assertEquals(Color(0xFF1E6E7A), f.outline)
        assertEquals(Color(0xFF10333A), f.outlineVariant)
        assertEquals(Color(0xFF00606B), f.inverseLine)
    }

    @Test
    fun 线族冻结表_荧光黄档_与规格表逐值一致() {
        val f = HudAccentLineFamilies.FLUX_YELLOW
        assertEquals(Color(0xFFFCEE0A), f.line)
        assertEquals(Color(0xFF2A2408), f.lineContainer)
        assertEquals(HudTokens.Cyan, f.status)
        assertEquals(Color(0xFF0E2A30), f.statusContainer)
        assertEquals(HudTokens.Cyan, f.onStatusContainer)
        assertEquals(HudTokens.Amber, f.warn)
        assertEquals(Color(0xFF2A1A00), f.warnContainer)
        assertEquals(Color(0xFF6E5E10), f.outline)
        assertEquals(Color(0xFF2E260A), f.outlineVariant)
        assertEquals(Color(0xFF6B6200), f.inverseLine)
    }

    @Test
    fun 线族分发_按强调色映射() {
        assertEquals(HudAccentLineFamilies.EYE_RED, hudLineFamilyOf(CyberpunkAccent.EYE_RED))
        assertEquals(HudAccentLineFamilies.NEON_CYAN, hudLineFamilyOf(CyberpunkAccent.NEON_CYAN))
        assertEquals(HudAccentLineFamilies.FLUX_YELLOW, hudLineFamilyOf(CyberpunkAccent.FLUX_YELLOW))
    }

    // ── 3. 作用域色板 role 分发（hudColorScheme，§15 起双入参）──────

    @Test
    fun hudColorScheme_义眼红档_role映射与随机字色() {
        val scheme = hudColorScheme(CyberpunkAccent.EYE_RED, CyberpunkAccent.NEON_CYAN)
        assertEquals(HudTokens.Red, scheme.primary)
        assertEquals(HudTokens.Bg, scheme.onPrimary)
        assertEquals(HudTokens.Cyan, scheme.secondary)
        assertEquals(HudTokens.Amber, scheme.tertiary)
        // 骨架冻结共享
        assertEquals(HudTokens.Bg, scheme.background)
        assertEquals(HudTokens.Surface, scheme.surface)
        assertEquals(HudTokens.TextDim, scheme.onSurfaceVariant)
        // §15 随机字色：正文族 role 逐一 = 字色档 swatch（白字退役）
        assertEquals(CyberpunkAccent.NEON_CYAN.swatch, scheme.onSurface)
        assertEquals(CyberpunkAccent.NEON_CYAN.swatch, scheme.onBackground)
        assertEquals(CyberpunkAccent.NEON_CYAN.swatch, scheme.onError)
        assertEquals(CyberpunkAccent.NEON_CYAN.swatch, scheme.onErrorContainer)
        assertEquals(CyberpunkAccent.NEON_CYAN.swatch, scheme.onPrimaryContainer)
        // Snackbar / Tooltip：深底浮层 + 随机强调字色，不再闪亮底。
        assertEquals(HudTokens.Surface, scheme.inverseSurface)
        assertEquals(CyberpunkAccent.NEON_CYAN.swatch, scheme.inverseOnSurface)
        assertTrue(contrast(scheme.inverseOnSurface, scheme.inverseSurface) >= 4.5)
    }

    @Test
    fun hudColorScheme_字色档与当前档全部组合_正文永不白且永不为当前线色() {
        CyberpunkAccent.entries.forEach { accent ->
            CyberpunkAccent.entries.filter { it != accent }.forEach { textAccent ->
                val scheme = hudColorScheme(accent, textAccent)
                assertEquals(textAccent.swatch, scheme.onSurface)
                // 永不白：暖白 #F2E9EA 已退役，任何组合不得复现
                org.junit.Assert.assertNotEquals(Color(0xFFF2E9EA), scheme.onSurface)
                // 永不为当前线色：字色恒为未启用档
                org.junit.Assert.assertNotEquals(scheme.primary, scheme.onSurface)
            }
        }
    }

    @Test
    fun hudColorScheme_霓虹青档_线族换装() {
        val scheme = hudColorScheme(CyberpunkAccent.NEON_CYAN, CyberpunkAccent.FLUX_YELLOW)
        assertEquals(HudTokens.Cyan, scheme.primary)
        assertEquals(HudTokens.Red, scheme.secondary)
        // 骨架零漂移（冻结共享）
        assertEquals(HudTokens.Bg, scheme.background)
        assertEquals(HudTokens.Surface, scheme.surface)
    }

    @Test
    fun hudColorScheme_荧光黄档_线族换装() {
        val scheme = hudColorScheme(CyberpunkAccent.FLUX_YELLOW, CyberpunkAccent.EYE_RED)
        assertEquals(Color(0xFFFCEE0A), scheme.primary)
        assertEquals(HudTokens.Cyan, scheme.secondary)
        assertEquals(HudTokens.Bg, scheme.background)
        assertEquals(CyberpunkAccent.EYE_RED.swatch, scheme.onSurface)
    }

    // ── 4. WCAG 对比度红线（信息层 ≥4.5:1 / 图形档 ≥3:1）────────────

    @Test
    fun 线族对比度_三档全绿() {
        val bg = HudTokens.Bg
        CyberpunkAccent.entries.forEach { accent ->
            val f = hudLineFamilyOf(accent)
            assertTrue(
                "$accent 主线 on Bg 信息层 ≥4.5:1（§15：线色兼任字色候选），实测 ${contrast(f.line, bg)}",
                contrast(f.line, bg) >= 4.5,
            )
            assertTrue(
                "$accent 主线 on Surface 信息层 ≥4.5:1（字色候选），实测 ${contrast(f.line, HudTokens.Surface)}",
                contrast(f.line, HudTokens.Surface) >= 4.5,
            )
            assertTrue(
                "$accent 状态色 on Bg 信息层 ≥4.5:1，实测 ${contrast(f.status, bg)}",
                contrast(f.status, bg) >= 4.5,
            )
            assertTrue(
                "$accent 告警色 on Bg 信息层 ≥4.5:1，实测 ${contrast(f.warn, bg)}",
                contrast(f.warn, bg) >= 4.5,
            )
            assertTrue(
                "$accent onStatusContainer on statusContainer ≥4.5:1，实测 ${contrast(f.onStatusContainer, f.statusContainer)}",
                contrast(f.onStatusContainer, f.statusContainer) >= 4.5,
            )
        }
        // 告警容器三档共用
        val amber = HudTokens.Amber
        assertTrue(contrast(amber, HudAccentLineFamilies.EYE_RED.warnContainer) >= 4.5)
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
