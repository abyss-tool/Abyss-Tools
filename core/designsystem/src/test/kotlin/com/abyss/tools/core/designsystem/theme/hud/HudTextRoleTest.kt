package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * N-UI-009 §4.3 · HudTextRole 补充角色快照（不注册进 M3 Typography）。
 *
 *  - Hero：首页 / 空态唯一主视觉（Rajdhani Bold 36–40sp 档取中值）；
 *  - Data / DataHero：等宽 + tnum 读数（逐位对齐）；
 *  - Micro：9sp 纯装饰微码（HudMono.Micro 同源，不承载语义）；
 *  - Code：等宽终端 / 包名 / 校验和。
 */
class HudTextRoleTest {

    @Test
    fun `Hero 主视觉 Rajdhani Bold 38_42sp`() {
        assertEquals(HudRajdhani, HudTextRole.Hero.fontFamily)
        assertEquals(FontWeight.Bold, HudTextRole.Hero.fontWeight)
        assertEquals(38.sp, HudTextRole.Hero.fontSize)
        assertEquals(42.sp, HudTextRole.Hero.lineHeight)
        assertEquals(0.3.sp, HudTextRole.Hero.letterSpacing)
    }

    @Test
    fun `Data 与 DataHero 等宽读数 tnum 逐位对齐`() {
        assertEquals(FontFamily.Monospace, HudTextRole.Data.fontFamily)
        assertEquals(14.sp, HudTextRole.Data.fontSize)
        assertEquals(18.sp, HudTextRole.Data.lineHeight)
        assertEquals("tnum", HudTextRole.Data.fontFeatureSettings)

        assertEquals(FontFamily.Monospace, HudTextRole.DataHero.fontFamily)
        assertEquals(FontWeight.Bold, HudTextRole.DataHero.fontWeight)
        assertEquals(30.sp, HudTextRole.DataHero.fontSize)
        assertEquals(34.sp, HudTextRole.DataHero.lineHeight)
        assertEquals("tnum", HudTextRole.DataHero.fontFeatureSettings)
    }

    @Test
    fun `Micro 九sp 仅装饰不承载语义`() {
        // §8.1 无障碍红线：9sp 只做装饰微码，语义标签不低于 11–12sp
        //（语义标签走 HudMono.Label = 11sp / HudMono.Readout = 14sp）。
        assertEquals(HudMono.Micro, HudTextRole.Micro.fontSize)
        assertEquals(9.sp, HudTextRole.Micro.fontSize)
        assertEquals(12.sp, HudTextRole.Micro.lineHeight)
        assertEquals(11.sp, HudMono.Label)
        assertEquals(14.sp, HudMono.Readout)
    }

    @Test
    fun `Code 终端等宽 13sp tnum`() {
        assertEquals(FontFamily.Monospace, HudTextRole.Code.fontFamily)
        assertEquals(13.sp, HudTextRole.Code.fontSize)
        assertEquals("tnum", HudTextRole.Code.fontFeatureSettings)
    }
}
