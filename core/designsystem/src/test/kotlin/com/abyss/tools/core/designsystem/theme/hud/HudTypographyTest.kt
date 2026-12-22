package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * N-UI-009 §4.2 · HUD 字阶映射的 JVM 快照锚点（Rajdhani 修订版）。
 *
 *  - display / headline / title / label → Rajdhani（窄体机械字面，中文字形
 *    系统回退）；字距按 §4.2 表逐位冻结；
 *  - body → 保持 M3 基座原样（系统字体、不额外加字距 —— 避免长中文段落
 *    的机械字宽与松排影响阅读）；
 *  - Rajdhani 不承诺 tnum：需要逐位对齐的数值一律走等宽（HudTextRole /
 *    HudMono），Rajdhani 只用于展示性数字 / 短数字（§4.1）。
 */
class HudTypographyTest {

    @Test
    fun `HUD 标题与标签走 Rajdhani 正文保持系统字面`() {
        val base = Typography()
        val hud = hudTypography(base)
        assertEquals(HudRajdhani, hud.displayLarge.fontFamily)
        assertEquals(HudRajdhani, hud.displayMedium.fontFamily)
        assertEquals(HudRajdhani, hud.displaySmall.fontFamily)
        assertEquals(HudRajdhani, hud.headlineLarge.fontFamily)
        assertEquals(HudRajdhani, hud.headlineSmall.fontFamily)
        assertEquals(HudRajdhani, hud.titleLarge.fontFamily)
        assertEquals(HudRajdhani, hud.titleMedium.fontFamily)
        assertEquals(HudRajdhani, hud.titleSmall.fontFamily)
        assertEquals(HudRajdhani, hud.labelLarge.fontFamily)
        assertEquals(HudRajdhani, hud.labelMedium.fontFamily)
        assertEquals(HudRajdhani, hud.labelSmall.fontFamily)
        // 正文不改字体、不加字距（系统 fallback 行高稳定，中文不松排）。
        assertEquals(base.bodyLarge, hud.bodyLarge)
        assertEquals(base.bodyMedium, hud.bodyMedium)
        assertEquals(base.bodySmall, hud.bodySmall)
        assertNotEquals(base.titleLarge, hud.titleLarge)
    }

    @Test
    fun `字重与字距按规格表逐位冻结`() {
        val hud = hudTypography(Typography())
        // display 三档 Bold + 0.20 / 0.20 / 0.25sp。
        assertEquals(FontWeight.Bold, hud.displayLarge.fontWeight)
        assertEquals(FontWeight.Bold, hud.displayMedium.fontWeight)
        assertEquals(FontWeight.Bold, hud.displaySmall.fontWeight)
        assertEquals(0.20.sp, hud.displayLarge.letterSpacing)
        assertEquals(0.20.sp, hud.displayMedium.letterSpacing)
        assertEquals(0.25.sp, hud.displaySmall.letterSpacing)
        // headline 三档 SemiBold + 0.20 / 0.25 / 0.30sp。
        assertEquals(FontWeight.SemiBold, hud.headlineLarge.fontWeight)
        assertEquals(0.20.sp, hud.headlineLarge.letterSpacing)
        assertEquals(0.25.sp, hud.headlineMedium.letterSpacing)
        assertEquals(0.30.sp, hud.headlineSmall.letterSpacing)
        // title 三档 SemiBold + 0.25 / 0.35 / 0.45sp。
        assertEquals(FontWeight.SemiBold, hud.titleLarge.fontWeight)
        assertEquals(0.25.sp, hud.titleLarge.letterSpacing)
        assertEquals(0.35.sp, hud.titleMedium.letterSpacing)
        assertEquals(0.45.sp, hud.titleSmall.letterSpacing)
        // label 三档 SemiBold + 0.70 / 0.90 / 1.10sp（英文微标签档）。
        assertEquals(FontWeight.SemiBold, hud.labelLarge.fontWeight)
        assertEquals(0.70.sp, hud.labelLarge.letterSpacing)
        assertEquals(0.90.sp, hud.labelMedium.letterSpacing)
        assertEquals(1.10.sp, hud.labelSmall.letterSpacing)
    }

    @Test
    fun `Rajdhani 档不承诺 tnum 数据读数一律等宽`() {
        val hud = hudTypography(Typography())
        // §4.1：Rajdhani 不承诺 tnum —— 等宽/tnum 只经 HudTextRole 消费。
        assertNull(hud.displayLarge.fontFeatureSettings)
        assertNull(hud.titleLarge.fontFeatureSettings)
        assertNull(hud.labelSmall.fontFeatureSettings)
        // 数据读数角色：HUD 等宽字族 + tnum（逐位对齐；§4.3 修订：
        // 等宽层换装 HudJetBrainsMono，系统 Monospace 退出 HUD 作用域）。
        assertEquals(HudJetBrainsMono, HudTextRole.Data.fontFamily)
        assertEquals(HudJetBrainsMono, HudTextRole.DataHero.fontFamily)
        assertEquals(HudJetBrainsMono, HudTextRole.Code.fontFamily)
        assertEquals("tnum", HudTextRole.Data.fontFeatureSettings)
        assertEquals("tnum", HudTextRole.DataHero.fontFeatureSettings)
        assertEquals("tnum", HudTextRole.Code.fontFeatureSettings)
    }

    @Test
    fun `Rajdhani 字族三字重挂接拉丁子集资产`() {
        // 三字重齐全（Regular / SemiBold / Bold）；资产授权与体积预算见
        // docs/THIRD_PARTY_NOTICES.md（OFL 1.1，三字重合计 ≤200KB）。
        val weights = (HudRajdhani as FontListFontFamily).fonts.map { it.weight }
        assertEquals(3, weights.size)
        assertEquals(
            listOf(FontWeight.Normal, FontWeight.SemiBold, FontWeight.Bold),
            weights,
        )
        assertEquals(HudRajdhani, hudTypography(Typography()).titleLarge.fontFamily)
    }

    @Test
    fun `HUD 等宽字族四字重挂接拉丁子集资产`() {
        // §4.3 修订：JetBrains Mono 静态四字重（Regular / Medium /
        // SemiBold / Bold）；资产授权与体积预算见
        // docs/THIRD_PARTY_NOTICES.md（OFL 1.1，四字重 ≈122KB）。补齐
        // Medium / SemiBold 消除最近字重回落：hudMonoStyle 基座 labelSmall
        // 在 HUD 开启态为 SemiBold(600)、默认态为 Medium(500)，此前分别
        // 回落渲染 Bold(700) / Regular(400)；四档 cmap 一致（206 字形）。
        val weights = (HudJetBrainsMono as FontListFontFamily).fonts.map { it.weight }
        assertEquals(4, weights.size)
        assertEquals(
            listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold),
            weights,
        )
        // 等宽层接线：数据读数 / 终端角色同族（hudMonoStyle 为 @Composable
        // 组装器，字族接线由渲染探针与消费面代码评审覆盖）。
        assertEquals(HudJetBrainsMono, HudTextRole.Data.fontFamily)
        assertEquals(HudJetBrainsMono, HudTextRole.Code.fontFamily)
    }
}
