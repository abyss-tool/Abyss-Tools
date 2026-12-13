package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** N-UI-008 §15：HUD 等宽字阶的 JVM 快照锚点。 */
class HudTypographyTest {

    @Test
    fun `HUD 标题与标签等宽 正文保持 M3 常规字面`() {
        val base = Typography()
        val hud = hudTypography(base)
        assertEquals(FontFamily.Monospace, hud.displayLarge.fontFamily)
        assertEquals(FontFamily.Monospace, hud.titleLarge.fontFamily)
        assertEquals(FontFamily.Monospace, hud.labelSmall.fontFamily)
        // 正文不改字体，避免长段落中文阅读退化。
        assertEquals(base.bodyLarge, hud.bodyLarge)
        assertEquals(base.bodyMedium, hud.bodyMedium)
        assertEquals(base.bodySmall, hud.bodySmall)
        assertNotEquals(base.titleLarge, hud.titleLarge)
    }
}
