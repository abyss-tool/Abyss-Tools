package com.abyss.tools.core.designsystem.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FR-MATERIAL-001/002 材质参数契约（纯 JVM 锚点，零 GPU / 零设备）。
 *
 * 钉死的是「press 接进材质、不再叠发光贴纸」与「代理档禁止 lens」两条
 * 工程约束；渲染观感归真机回归，Apple 未公开任何可照抄的折射常数。
 */
class GlassMaterialParamsTest {

    @Test
    fun `lens gain is continuous and monotonic in press and proximity`() {
        var prev = lensPressGain(0f, 0f)
        assertEquals(1f, prev, 0.001f)
        for (p in listOf(0.1f, 0.25f, 0.5f, 0.75f, 1f)) {
            val cur = lensPressGain(p, 0f)
            assertTrue("press 增大时 lens 边缘位移必须单调增", cur > prev)
            prev = cur
        }
        assertTrue(lensPressGain(0.5f, 1f) > lensPressGain(0.5f, 0f))
        assertEquals(lensPressGain(2f, 2f), lensPressGain(1f, 1f), 0.001f)
    }

    @Test
    fun `highlight gain is capped to avoid overexposure`() {
        assertEquals(1f, highlightPressGain(0f, 0f), 0.001f)
        assertEquals(1.55f, highlightPressGain(1f, 1f), 0.001f)
        assertTrue(highlightPressGain(0.5f, 0f) < highlightPressGain(1f, 0f))
    }

    @Test
    fun `light angle follows press continuously`() {
        assertEquals(GLASS_LIGHT_ANGLE_DEG, highlightAngle(0f, 0f), 0.001f)
        assertTrue(highlightAngle(0.5f, 0f) > GLASS_LIGHT_ANGLE_DEG)
        assertTrue(highlightAngle(0.5f, 1f) > highlightAngle(0.5f, 0f))
    }

    @Test
    fun `long press evolves shape corner within bounds`() {
        assertEquals(50, dropletCornerPercent(0f, 0.25f))
        val evolved = dropletCornerPercent(1f, 0.25f)
        assertTrue("长按必须演化 shape 本身（圆角变小）", evolved < 50)
        assertTrue(evolved >= 34)
        assertEquals(50, dropletCornerPercent(1f, 0f))
    }

    @Test
    fun `semantic proxy forbids lens but keeps blur tier`() {
        assertTrue(lensAllowed(GlassSampleFidelity.LIVE))
        assertFalse("纯色代理层折射只会放大黑边 —— 代理档必须跳过 lens", lensAllowed(GlassSampleFidelity.SEMANTIC_PROXY))
    }

    @Test
    fun `touch proximity is bounded and respects strength`() {
        assertEquals(0f, touchProximityOf(2f, 4, 0f), 0.001f)
        assertEquals(0f, touchProximityOf(2f, 0, 1f), 0.001f)
        val peak = touchProximityOf(2f, 4, 1f)
        assertEquals(1f, peak, 0.001f)
        val away = touchProximityOf(2.65f, 4, 1f)
        assertTrue(away < peak)
        assertEquals(touchProximityOf(1.8f, 4, 1f), touchProximityOf(2.2f, 4, 1f), 0.001f)
    }
}
