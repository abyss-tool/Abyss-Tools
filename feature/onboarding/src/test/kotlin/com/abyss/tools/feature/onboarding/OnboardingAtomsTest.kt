package com.abyss.tools.feature.onboarding

import com.abyss.tools.core.designsystem.component.ChipTone
import org.junit.Assert.assertEquals
import org.junit.Test

/** P8-E · 拆分后纯函数行为基线：heroFor 步进 → 图标色板映射（零行为拆分的钉子测试）。 */
class OnboardingAtomsTest {

    @Test
    fun heroFor_步进色板映射_0到6() {
        assertEquals(ChipTone.OK, heroFor(0).tone)
        assertEquals(ChipTone.INFO, heroFor(1).tone)
        assertEquals(ChipTone.WARN, heroFor(2).tone)
        assertEquals(ChipTone.INFO, heroFor(3).tone)
        assertEquals(ChipTone.INFO, heroFor(4).tone)
        assertEquals(ChipTone.ULTRA, heroFor(5).tone)
        assertEquals(ChipTone.INFO, heroFor(6).tone)
    }

    @Test
    fun heroFor_越界步进回落完成态色板() {
        assertEquals(ChipTone.OK, heroFor(7).tone)
        assertEquals(ChipTone.OK, heroFor(Int.MAX_VALUE).tone)
    }

    @Test
    fun heroFor_相邻步图标不重复() {
        val icons = (0..7).map { heroFor(it).icon }
        assertEquals(icons.size, icons.distinct().size)
    }
}
