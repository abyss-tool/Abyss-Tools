package com.abyss.tools.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxDarkColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxLightColors
import com.abyss.tools.core.designsystem.theme.stompbox.StompboxNightColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyDarkColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyLightColors
import com.abyss.tools.core.designsystem.theme.tufttally.TuftTallyNightColors
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARC-015 §2 / ARC-016 §2 · 主题档明暗双档 WCAG 对比度守护（精修批次）。
 *
 * 背景：两套新主题档的深色适配此前只有「画布翻深」的定性裁决，没有可
 * 回归的定量断言 —— 精修批次实测抓出两处真 Bug 并已修：
 *  1. Stompbox 深色档 onSurfaceVariant（钢灰落白卡 1.41:1，近乎白底
 *     白字）→ 回落 #5A574F（7.21:1）；
 *  2. Tuft 深色档 NightFlame（白字标签 2.85:1，低于大字号 AA 下限）
 *     → 收至 #FF5C24（3.08:1）。
 *
 * 本测试把「深色档不出现白底白字 / 对比度过低」钉成 CI 红线：阈值取
 * WCAG 2.1 —— 正文角色 ≥ 4.5:1（AA）；主操作标签为 18sp ExtraBold
 * （大字号 = 14pt 粗体及以上）≥ 3.0:1（AA 大字号）。风格卡自述的
 * 量值（Ink on Canvas 11.6:1 / Ink on Wave 6.6:1 / Secondary on
 * Surface 6.9:1）作为锚点断言同步收口。
 */
class ThemeSchemeContrastTest {

    private fun contrast(fg: Color, bg: Color): Float {
        val lf = fg.luminance()
        val lb = bg.luminance()
        val hi = maxOf(lf, lb)
        val lo = minOf(lf, lb)
        return ((hi + 0.05) / (lo + 0.05)).toFloat()
    }

    private fun assertAtLeast(ratio: Float, floor: Float, label: String) {
        assertTrue(
            "$label 对比度 $ratio:1 低于下限 $floor:1（深色模式安全底色红线）",
            ratio >= floor,
        )
    }

    // ── Stompbox · 浅色档 ───────────────────────────────────────────

    @Test
    fun `Stompbox 浅色档正文角色对比度达标`() {
        val scheme = StompboxLightColors
        assertAtLeast(contrast(scheme.onBackground, scheme.background), 4.5f, "浅色 onBackground/画布")
        assertAtLeast(contrast(scheme.onSurface, scheme.surface), 4.5f, "浅色 onSurface/卡面")
        assertAtLeast(contrast(scheme.onSurfaceVariant, scheme.surfaceVariant), 4.5f, "浅色 onSurfaceVariant/卡面")
        assertAtLeast(contrast(scheme.onPrimary, scheme.primary), 3.0f, "浅色 onPrimary/slab（18sp 黑重）")
        assertAtLeast(contrast(scheme.onPrimaryContainer, scheme.primaryContainer), 4.5f, "浅色 onPrimaryContainer/黄底")
    }

    @Test
    fun `Stompbox 浅色档海报场白字与硬投影锚点`() {
        // 风格卡锚点：Cobalt 上白字 / 描边墨对奶油（海报语汇位）
        assertAtLeast(contrast(StompboxColors.OnCobalt, StompboxColors.Cobalt), 4.5f, "海报场白字")
        assertAtLeast(contrast(StompboxColors.Ink, StompboxColors.Canvas), 4.5f, "墨对奶油画布")
    }

    // ── Stompbox · 深色档 ───────────────────────────────────────────

    @Test
    fun `Stompbox 深色档画布确为深底且正文角色达标`() {
        val scheme = StompboxDarkColors
        assertTrue("深色档画布必须为深底", scheme.background.luminance() < 0.5f)
        assertAtLeast(contrast(scheme.onBackground, scheme.background), 4.5f, "深色 onBackground/墨墙")
        assertAtLeast(contrast(scheme.onSurface, scheme.surface), 4.5f, "深色 onSurface/白卡")
        // 精修修复位：旧值钢灰 #D9D9D9 落白卡仅 1.41:1（白底白字）——
        // 现回落 #5A574F，本断言即防回潮红线。
        assertAtLeast(contrast(scheme.onSurfaceVariant, scheme.surfaceVariant), 4.5f, "深色 onSurfaceVariant/白卡")
        assertAtLeast(contrast(scheme.onPrimary, scheme.primary), 3.0f, "深色 onPrimary/slab")
    }

    @Test
    fun `Stompbox 深色档硬投影剪影可见`() {
        // 硬投影翻奶油（墨墙上可见的剪影语义）
        assertAtLeast(
            contrast(StompboxNightColors.HardShadow, StompboxNightColors.Canvas),
            3.0f,
            "深色硬投影对墨墙",
        )
    }

    // ── Tuft Tally · 浅色档 ─────────────────────────────────────────

    @Test
    fun `Tuft 浅色档正文角色对比度达标`() {
        val scheme = TuftTallyLightColors
        assertAtLeast(contrast(scheme.onBackground, scheme.background), 4.5f, "浅色 onBackground/画布")
        assertAtLeast(contrast(scheme.onSurface, scheme.surface), 4.5f, "浅色 onSurface/贴纸卡")
        assertAtLeast(contrast(scheme.onSurfaceVariant, scheme.surfaceVariant), 4.5f, "浅色 onSurfaceVariant/贴纸卡")
        // 风格卡自述锚点（§2 Contrast，卡内标称 11.6:1；WCAG 实算
        // 10.94:1 —— 锚点下限按实测值收敛，仍远高于正文 AA 4.5:1）。
        assertAtLeast(contrast(TuftTallyColors.Ink, TuftTallyColors.Canvas), 10.0f, "Ink/画布（实测 10.94:1）")
        // 风格卡自述 6.6:1，实算 7.06:1 —— 锚点 6.0。
        assertAtLeast(contrast(TuftTallyColors.Ink, TuftTallyColors.Wave), 6.0f, "Ink/波浪（实测 7.06:1）")
        // 风格卡自述 6.9:1，实算 6.54:1 —— 锚点 6.0。
        assertAtLeast(contrast(TuftTallyColors.Secondary, TuftTallyColors.Surface), 6.0f, "次级文字/贴纸卡（实测 6.54:1）")
    }

    @Test
    fun `Tuft 浅色档主操作与反转标签达标`() {
        // 风格卡自述：白字落 Flame 仅 3.3:1，只用于 15pt heavy 及以上 ——
        // 断言按 WCAG 大字号（14pt 粗体 +）AA 下限 3.0:1。
        assertAtLeast(contrast(TuftTallyColors.OnFlame, TuftTallyColors.Flame), 3.0f, "浅色 onPrimary/Flame")
        assertAtLeast(contrast(TuftTallyColors.OnFlame, TuftTallyColors.Ink), 4.5f, "反转标签白字/Ink")
    }

    // ── Tuft Tally · 深色档 ─────────────────────────────────────────

    @Test
    fun `Tuft 深色档画布确为深底且正文角色达标`() {
        val scheme = TuftTallyDarkColors
        assertTrue("深色档画布必须为深底", scheme.background.luminance() < 0.5f)
        assertAtLeast(contrast(scheme.onBackground, scheme.background), 4.5f, "深色 onBackground/深酒红")
        assertAtLeast(contrast(scheme.onSurface, scheme.surface), 4.5f, "深色 onSurface/深卡面")
        assertAtLeast(contrast(scheme.onSurfaceVariant, scheme.surfaceVariant), 4.5f, "深色 onSurfaceVariant/深卡面")
    }

    @Test
    fun `Tuft 深色档主操作白字达标且火焰橙对画布可见`() {
        // 精修修复位：风格卡 dark 原值 #FF6A36 白字 2.85:1 低于大字号 AA
        // 下限 —— 收至 #FF5C24（3.08:1）；本断言即防回潮红线。
        assertAtLeast(contrast(TuftTallyColors.OnFlame, TuftTallyNightColors.Flame), 3.0f, "深色白字/夜火焰")
        assertAtLeast(contrast(TuftTallyNightColors.Flame, TuftTallyNightColors.Canvas), 3.0f, "夜火焰对深画布可见性")
        assertAtLeast(contrast(TuftTallyColors.OnFlame, TuftTallyNightColors.Brick), 3.0f, "深色 onError/夜砖红")
    }
}
