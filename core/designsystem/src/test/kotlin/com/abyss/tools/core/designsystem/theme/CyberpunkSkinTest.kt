package com.abyss.tools.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FEAT-046 · 夜之城 HUD 皮肤内核单测（v0.12.28 M1，T04/T05/T07/T12）。
 *
 * 覆盖四层（与 `tools/check_nightcity_similarity.py` 第 19 步门禁互为
 * 双保险 —— 单测钉 Kotlin 侧，门禁钉 CI 侧）：
 *  1. [CyberpunkSkin.parse] fail-closed：未知 / 空 / 大小写漂移 / null
 *     一律回落 VIDEO_NEON（默认档 = 关闭态零差异，绝不猜测）；
 *  2. 冻结色板逐 hex 断言（FEAT-046 §3 表，漂移即红）；
 *  3. [nightCityColorScheme] role 映射断言（primary=Line / secondary=
 *     AccentCyan / tertiary=WarnAmber / 正文=TextPrimary …）；
 *  4. WCAG 对比度红线：正文与信息层 ≥4.5:1（无障碍 T07 红线，正文恒
 *     TextPrimary —— 暗红只用于非文本结构线）。
 */
class CyberpunkSkinTest {

    // ── 1. fail-closed 解析（T04）──────────────────────────────────────

    @Test
    fun parse_null_回落默认档() {
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse(null))
    }

    @Test
    fun parse_空串_回落默认档() {
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse(""))
    }

    @Test
    fun parse_未知值_回落默认档() {
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse("garbage"))
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse("ncity-hud"))
    }

    @Test
    fun parse_大小写漂移_回落默认档() {
        // 持久化键为小写契约（video_neon / ncity_hud），大写形态视为损坏值
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse("NCITY_HUD"))
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse("Video_Neon"))
    }

    @Test
    fun parse_合法值_精确解析() {
        assertEquals(CyberpunkSkin.VIDEO_NEON, CyberpunkSkin.parse("video_neon"))
        assertEquals(CyberpunkSkin.NCITY_HUD, CyberpunkSkin.parse("ncity_hud"))
    }

    @Test
    fun 皮肤枚举_恰好两档_键值符合持久化契约() {
        assertEquals(2, CyberpunkSkin.entries.size)
        assertEquals("video_neon", CyberpunkSkin.VIDEO_NEON.key)
        assertEquals("ncity_hud", CyberpunkSkin.NCITY_HUD.key)
        CyberpunkSkin.entries.forEach {
            assertTrue("label 不得为空：$it", it.label.isNotBlank())
            assertTrue("labelEn 不得为空：$it", it.labelEn.isNotBlank())
        }
    }

    // ── 2. 冻结色板（FEAT-046 §3 表逐 hex 断言）────────────────────────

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

    // ── 3. role 映射（nightCityColorScheme）────────────────────────────

    @Test
    fun role映射_主描边红_焦点青_告警琥珀() {
        val scheme = nightCityColorScheme()
        assertEquals(NightCityColors.Line, scheme.primary)
        assertEquals(NightCityColors.Bg, scheme.onPrimary)
        assertEquals(NightCityColors.AccentCyan, scheme.secondary)
        assertEquals(NightCityColors.WarnAmber, scheme.tertiary)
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
        val scheme = nightCityColorScheme()
        // LineDim = outline：装饰结构线（禁止承载信息）
        assertEquals(NightCityColors.LineDim, scheme.outline)
        // 错误族 = 提亮红（官方红 4.42:1 不达信息层 4.5:1 红线，ARC-014 同源裁决）
        assertEquals(NightCityColors.LineBright, scheme.error)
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
    fun 对比度_主描边红_图形红线达标() {
        // Line 用于图标 / 描边（非正文）—— WCAG 图形与大字红线 3:1
        assertAtLeast(contrast(NightCityColors.Line, NightCityColors.Bg), 3.0, "Line on Bg（图形）")
        assertAtLeast(contrast(NightCityColors.Bg, NightCityColors.Line), 3.0, "onPrimary（红底近黑字）")
    }

    @Test
    fun 对比度_容器亮色_预混底达标() {
        val scheme = nightCityColorScheme()
        assertAtLeast(
            contrast(scheme.onPrimaryContainer, scheme.primaryContainer),
            4.5,
            "onPrimaryContainer on primaryContainer",
        )
        assertAtLeast(
            contrast(scheme.onSecondaryContainer, scheme.secondaryContainer),
            4.5,
            "onSecondaryContainer on secondaryContainer",
        )
        assertAtLeast(
            contrast(scheme.onTertiaryContainer, scheme.tertiaryContainer),
            4.5,
            "onTertiaryContainer on tertiaryContainer",
        )
    }
}
