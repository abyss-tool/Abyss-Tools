package com.abyss.tools.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FR-TOUCH-001 触碰边缘高光 —— 纯函数锚点（JVM 单测，零 GPU / 零设备）。
 *
 * 钉死的是「图标零位移」反馈契约：高光只在触碰范围 [TOUCH_RIM_RANGE]
 * 内亮起、停靠态最强、左右两侧对称、方向跟随行进方向；渲染结果归真机回归。
 */
class AbyssTouchRimTest {

    @Test
    fun `intensity peaks when indicator docks on item`() {
        assertEquals(1f, touchRimIntensity(2f, 2), 0.001f)
        assertEquals(1f, touchRimIntensity(0f, 0), 0.001f)
    }

    @Test
    fun `intensity decays linearly and symmetrically`() {
        val right = touchRimIntensity(2.2f, 2)
        val left = touchRimIntensity(1.8f, 2)
        assertEquals(right, left, 0.001f)
        assertTrue("触碰范围内必须仍有可见高光", right > 0f && right < 1f)
    }

    @Test
    fun `intensity vanishes outside contact range`() {
        assertEquals(0f, touchRimIntensity(2f + TOUCH_RIM_RANGE, 2), 0.001f)
        assertEquals(0f, touchRimIntensity(2f - TOUCH_RIM_RANGE - 0.1f, 2), 0.001f)
        assertTrue("负距离（脏值）也不得反向发亮", touchRimIntensity(-3f, 0) >= 0f)
    }

    @Test
    fun `touch side follows approach direction`() {
        // 液滴在图标左侧靠近 → 图标在右 → 高光靠右缘
        assertTrue(touchRimCenterFraction(1.8f, 2) > 0f)
        // 液滴已越过图标 → 图标在左 → 高光靠左缘
        assertTrue(touchRimCenterFraction(2.2f, 2) < 0f)
        // 停靠态 → 中心柔和底光，不画侧弧
        assertEquals(0f, touchRimCenterFraction(2f, 2), 0.001f)
    }

    @Test
    fun `center fraction stays inside capsule`() {
        for (v in floatArrayOf(-1f, 0f, 0.7f, 1.3f, 2.9f, 5f)) {
            val f = touchRimCenterFraction(v, 2)
            assertTrue("高光中心不得溢出胶囊", f >= -0.45f && f <= 0.45f)
        }
    }
}
