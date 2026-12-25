package com.abyss.tools.feature.picklab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 取色内核契约测试（N-COLP-001，纯 JVM）。 */
class PickColorTest {

    @Test
    fun `HEX 与 RGB 与 INT 三态文本`() {
        val white = 0xFFFFFFFF.toInt()
        assertEquals("#FFFFFF", PickColor.hex(white))
        assertEquals("255,255,255", PickColor.rgb(white))
        assertEquals("16777215", PickColor.intText(white))

        val dark = 0xFF123456.toInt()
        assertEquals("#123456", PickColor.hex(dark))
        assertEquals("18,52,86", PickColor.rgb(dark))
        assertEquals("1193046", PickColor.intText(dark))
    }

    @Test
    fun `亮度分类`() {
        assertTrue(PickColor.isLight(0xFFFFFFFF.toInt()))
        assertFalse(PickColor.isLight(0xFF000000.toInt()))
        assertTrue(PickColor.isLight(0xFFFFEEDD.toInt()))
        assertFalse(PickColor.isLight(0xFF101010.toInt()))
    }

    @Test
    fun `历史入栈相邻去重与上限`() {
        var history = emptyList<Int>()
        history = PickColor.pushHistory(history, 1)
        history = PickColor.pushHistory(history, 1) // 相邻同色合并
        assertEquals(listOf(1), history)
        history = PickColor.pushHistory(history, 2)
        assertEquals(listOf(2, 1), history)
        for (i in 3..30) {
            history = PickColor.pushHistory(history, i)
        }
        assertEquals(PickColor.HISTORY_LIMIT, history.size)
        assertEquals(30, history.first()) // 最新在队首
    }

    @Test
    fun `采样预算`() {
        assertEquals(1, PickColor.sampleSizeFor(1000, 500, 2048))
        assertEquals(1, PickColor.sampleSizeFor(2048, 2048, 2048))
        assertEquals(2, PickColor.sampleSizeFor(4096, 4096, 2048))
        assertEquals(4, PickColor.sampleSizeFor(9000, 4000, 2048))
        assertEquals(1, PickColor.sampleSizeFor(0, 0, 2048))
    }

    @Test
    fun `显示坐标到位图坐标换算与越界拒绝`() {
        // 100×50 位图在 200×200 Box：scale=min(2,4)=2 → 绘制 200×100，offset=(0,50)
        val pixel = PickColor.toPixel(200f, 200f, 100, 50, 100f, 100f)
        assertEquals(50 to 25, pixel)
        assertNull(PickColor.toPixel(200f, 200f, 100, 50, 10f, 10f)) // 边距外
        assertNull(PickColor.toPixel(200f, 200f, 100, 50, 199f, 199f)) // 图外
        assertNull(PickColor.toPixel(0f, 200f, 100, 50, 10f, 10f)) // 零尺寸 Box
    }
}
