package com.abyss.tools.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FEAT-046 合并批次 · 夜之城 HUD 主题内核单测（v0.12.33）。
 *
 * 霓虹夜城与夜之城 HUD 合并为唯一赛博朋克2077主题（夜之城 HUD 结构
 * 语言）后，本测钉死合并世界的四层（与 `tools/check_nightcity_similarity.py`
 * 第 19 步门禁互为双保险 —— 单测钉 Kotlin 侧，门禁钉 CI 侧）：
 *  1. [CyberpunkAccent.parse] fail-closed：未知 / 空 / 大小写漂移 / null
 *     一律回落 EYE_RED（合并后强调色即整档唯一变体维度，绝不猜测）；
 *  2. 冻结色板逐 hex 断言（FEAT-046 §3 表 + 合并批次青 / 黄线族，
 *     漂移即红）；
 *  3. [nightCityColorScheme] 强调色分发断言：三线族换 primary /
 *     secondary / tertiary，骨架（Bg / Surface / 正文）三态冻结共享；
 *  4. WCAG 对比度红线：正文与信息层 ≥4.5:1（无障碍 T07 红线，正文恒
 *     TextPrimary —— 暗红只用于非文本结构线）。
 */
class NightCityAccentTest {

    // ── 1. fail-closed 解析（合并后强调色即整档变体维度）─────────────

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
    }

    @Test
    fun parse_大小写漂移_回落默认档() {
        // 持久化键为小写契约（eye_red / neon_cyan / flux_yellow），大写形态视为损坏值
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
    fun 强调色枚举_恰好三档_键值符合持久化契约() {
        assertEquals(3, CyberpunkAccent.entries.size)
        CyberpunkAccent.entries.forEach {
            assertTrue("label 不得为空：$it", it.label.isNotBlank())
            assertTrue("labelEn 不得为空：$it", it.labelEn.isNotBlank())
        }
    }

    // ── FEAT-046 M4（v0.12.37 · 单控点击轮换）──────────────────────────

    @Test
    fun next_单控点击轮换_义眼红霓虹青荧光黄循环() {
        // 用户指令「将三个强调色选项整合成一个，由点击触发切换」：设置页
        // 单控件消费 next() —— 持久化键 / parse fail-closed 契约零改动。
        assertEquals(CyberpunkAccent.NEON_CYAN, CyberpunkAccent.EYE_RED.next())
        assertEquals(CyberpunkAccent.FLUX_YELLOW, CyberpunkAccent.NEON_CYAN.next())
        assertEquals(CyberpunkAccent.EYE_RED, CyberpunkAccent.FLUX_YELLOW.next())
    }

    // ── 2. 冻结色板（FEAT-046 §3 表 + 合并批次线族逐 hex 断言）─────────

    @Test
    fun 冻结色板_与规格表逐hex一致() {
        assertEquals(Color(0xFF080405), NightCityColors.Bg)
        assertEquals(Color(0xFF14090C), NightCityColors.Surface)
        assertEquals(Color(0xFF1E0C10), NightCityColors.SurfaceAlt)
        assertEquals(Color(0xFF6E1F24), NightCityColors.LineDim)
        assertEquals(Color(0xFFC8363C), NightCityColors.Line)
        assertEquals(Color(0xFFFF4A4F), NightCityColors.LineBright)
        assertEquals(Color(0xFF25A6B4), NightCityColors.AccentCyan)
        assertEquals(Color(0xFF2D7B86), NightCityColors.AccentCyanDim)
        assertEquals(Color(0xFFF0DAD8), NightCityColors.TextPrimary)
        assertEquals(Color(0xFFA87373), NightCityColors.TextSecondary)
        assertEquals(Color(0xFF5A3033), NightCityColors.TextGhost)
        assertEquals(Color(0xFFD8A03A), NightCityColors.WarnAmber)
    }

    @Test
    fun 合并批次线族_青黄冻结hex一致() {
        // 霓虹青线族（NightCityCyan）
        assertEquals(Color(0xFF25A6B4), NightCityCyan.Line)
        assertEquals(Color(0xFF35E0FF), NightCityCyan.LineBright)
        assertEquals(Color(0xFF1F5A64), NightCityCyan.LineDim)
        assertEquals(Color(0xFFD8A03A), NightCityCyan.Focus)
        assertEquals(Color(0xFFFF4A4F), NightCityCyan.Warn)
        // 荧光黄线族（NightCityYellow）
        assertEquals(Color(0xFFD8A03A), NightCityYellow.Line)
        assertEquals(Color(0xFFFCEE0A), NightCityYellow.LineBright)
        assertEquals(Color(0xFF6B5218), NightCityYellow.LineDim)
        assertEquals(Color(0xFF25A6B4), NightCityYellow.Focus)
        assertEquals(Color(0xFFFF4A4F), NightCityYellow.Warn)
    }

    // ── 3. 强调色分发（nightCityColorScheme(accent)）─────────────────

    @Test
    fun role映射_义眼红_主描边红_焦点青_告警琥珀() {
        val scheme = nightCityColorScheme(CyberpunkAccent.EYE_RED)
        assertEquals(NightCityColors.Line, scheme.primary)
        assertEquals(NightCityColors.Bg, scheme.onPrimary)
        assertEquals(NightCityColors.AccentCyan, scheme.secondary)
        assertEquals(NightCityColors.WarnAmber, scheme.tertiary)
    }

    @Test
    fun role映射_霓虹青_线族换装() {
        val scheme = nightCityColorScheme(CyberpunkAccent.NEON_CYAN)
        assertEquals(NightCityCyan.Line, scheme.primary)
        assertEquals(NightCityCyan.Focus, scheme.secondary)
        assertEquals(NightCityCyan.Warn, scheme.tertiary)
    }

    @Test
    fun role映射_荧光黄_线族换装() {
        val scheme = nightCityColorScheme(CyberpunkAccent.FLUX_YELLOW)
        assertEquals(NightCityYellow.Line, scheme.primary)
        assertEquals(NightCityYellow.Focus, scheme.secondary)
        assertEquals(NightCityYellow.Warn, scheme.tertiary)
    }

    @Test
    fun role映射_骨架三态冻结共享() {
        // 三线族共享同一近黑骨架（合并批次裁决：结构不随强调色换装）
        CyberpunkAccent.entries.forEach { accent ->
            val scheme = nightCityColorScheme(accent)
            assertEquals("背景冻结：$accent", NightCityColors.Bg, scheme.background)
            assertEquals("面板冻结：$accent", NightCityColors.Surface, scheme.surface)
            assertEquals("正文恒暖白：$accent", NightCityColors.TextPrimary, scheme.onSurface)
        }
    }

    @Test
    fun role映射_背景与面板_正文恒暖白() {
        val scheme = nightCityColorScheme()
        assertEquals(NightCityColors.Bg, scheme.background)
        assertEquals(NightCityColors.TextPrimary, scheme.onBackground)
        assertEquals(NightCityColors.Surface, scheme.surface)
        assertEquals(NightCityColors.TextPrimary, scheme.onSurface)
        assertEquals(NightCityColors.SurfaceAlt, scheme.surfaceVariant)
        assertEquals(NightCityColors.TextSecondary, scheme.onSurfaceVariant)
    }

    @Test
    fun role映射_结构线与错误族() {
        // 三线族错误族恒红（告警语义不随强调色换装）
        CyberpunkAccent.entries.forEach { accent ->
            assertEquals("错误恒红族：$accent", NightCityColors.LineBright, nightCityColorScheme(accent).error)
        }
        val scheme = nightCityColorScheme()
        // LineDim = outline：装饰结构线（禁止承载信息）
        assertEquals(NightCityColors.LineDim, scheme.outline)
        assertEquals(NightCityColors.LineBright, scheme.onErrorContainer)
    }

    // ── 4. WCAG 对比度红线（T07：信息层 ≥4.5:1）────────────────────────

    /** WCAG 相对亮度（compose Color 通道 0..1 → 线性化 → 加权）。 */
    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else Math.pow((d + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    /** WCAG 对比度（≥4.5:1 = 正文 AA；≥3:1 = 大字 / 图形）。 */
    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertAtLeast(ratio: Double, floor: Double, what: String) {
        assertTrue(
            "$what 对比度 $ratio 低于红线 $floor（FEAT-046 §3：正文恒 TextPrimary）",
            ratio >= floor,
        )
    }

    @Test
    fun 对比度_正文暖白_全背景达标() {
        assertAtLeast(contrast(NightCityColors.TextPrimary, NightCityColors.Bg), 4.5, "TextPrimary on Bg")
        assertAtLeast(contrast(NightCityColors.TextPrimary, NightCityColors.Surface), 4.5, "TextPrimary on Surface")
        assertAtLeast(contrast(NightCityColors.TextPrimary, NightCityColors.SurfaceAlt), 4.5, "TextPrimary on SurfaceAlt")
    }

    @Test
    fun 对比度_次要文字_次级面板达标() {
        assertAtLeast(contrast(NightCityColors.TextSecondary, NightCityColors.Bg), 4.5, "TextSecondary on Bg")
        assertAtLeast(contrast(NightCityColors.TextSecondary, NightCityColors.Surface), 4.5, "TextSecondary on Surface")
        assertAtLeast(contrast(NightCityColors.TextSecondary, NightCityColors.SurfaceAlt), 4.5, "TextSecondary on SurfaceAlt")
    }

    @Test
    fun 对比度_焦点青_高亮红_告警琥珀_信息层达标() {
        assertAtLeast(contrast(NightCityColors.AccentCyan, NightCityColors.Bg), 4.5, "AccentCyan on Bg")
        assertAtLeast(contrast(NightCityColors.AccentCyan, NightCityColors.Surface), 4.5, "AccentCyan on Surface")
        assertAtLeast(contrast(NightCityColors.LineBright, NightCityColors.Bg), 4.5, "LineBright on Bg")
        assertAtLeast(contrast(NightCityColors.WarnAmber, NightCityColors.Bg), 4.5, "WarnAmber on Bg")
    }

    @Test
    fun 对比度_合并批次线族_信息层达标() {
        assertAtLeast(contrast(NightCityCyan.Line, NightCityColors.Bg), 3.0, "Cyan Line on Bg（图形）")
        assertAtLeast(contrast(NightCityCyan.LineBright, NightCityColors.Bg), 4.5, "Cyan LineBright on Bg")
        assertAtLeast(contrast(NightCityCyan.Focus, NightCityColors.Bg), 4.5, "Cyan Focus on Bg")
        assertAtLeast(contrast(NightCityYellow.Line, NightCityColors.Bg), 3.0, "Yellow Line on Bg（图形）")
        assertAtLeast(contrast(NightCityYellow.LineBright, NightCityColors.Bg), 4.5, "Yellow LineBright on Bg")
        assertAtLeast(contrast(NightCityYellow.Focus, NightCityColors.Bg), 4.5, "Yellow Focus on Bg")
    }

    @Test
    fun 对比度_主描边红_图形红线达标() {
        // Line 用于图标 / 描边（非正文）—— WCAG 图形与大字红线 3:1
        assertAtLeast(contrast(NightCityColors.Line, NightCityColors.Bg), 3.0, "Line on Bg（图形）")
        assertAtLeast(contrast(NightCityColors.Bg, NightCityColors.Line), 3.0, "onPrimary（红底近黑字）")
    }

    @Test
    fun 对比度_容器亮色_预混底达标() {
        // 三线族容器全部 ≥4.5:1（信息层红线，合并批次同构裁决）
        CyberpunkAccent.entries.forEach { accent ->
            val scheme = nightCityColorScheme(accent)
            assertAtLeast(
                contrast(scheme.onPrimaryContainer, scheme.primaryContainer),
                4.5,
                "onPrimaryContainer on primaryContainer（$accent）",
            )
            assertAtLeast(
                contrast(scheme.onSecondaryContainer, scheme.secondaryContainer),
                4.5,
                "onSecondaryContainer on secondaryContainer（$accent）",
            )
            assertAtLeast(
                contrast(scheme.onTertiaryContainer, scheme.tertiaryContainer),
                4.5,
                "onTertiaryContainer on tertiaryContainer（$accent）",
            )
        }
    }
}
