package com.abyss.tools.core.common

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * N-ANIM-003 · 换页动效样式存储契约单测（fail-closed 纪律）。
 */
class PageTransitionStyleTest {

    @Test
    fun `storage 值域稳定且互异`() {
        val values = PageTransitionStyle.entries.map { it.storage }
        assertEquals(values.size, values.toSet().size, "storage 值必须互异")
        assertEquals(
            listOf("classic", "outer_box", "inner_box", "cross_flip", "wave", "glass"),
            values,
        )
    }

    @Test
    fun `fromStorage 往返一致`() {
        PageTransitionStyle.entries.forEach { style ->
            assertEquals(style, PageTransitionStyle.fromStorage(style.storage))
        }
    }

    @Test
    fun `fromStorage 非法值回落经典平滑`() {
        assertEquals(PageTransitionStyle.CLASSIC_SMOOTH, PageTransitionStyle.fromStorage(null))
        assertEquals(PageTransitionStyle.CLASSIC_SMOOTH, PageTransitionStyle.fromStorage(""))
        assertEquals(PageTransitionStyle.CLASSIC_SMOOTH, PageTransitionStyle.fromStorage("CLASSIC_SMOOTH"))
        assertEquals(PageTransitionStyle.CLASSIC_SMOOTH, PageTransitionStyle.fromStorage("cube"))
        assertEquals(PageTransitionStyle.CLASSIC_SMOOTH, PageTransitionStyle.fromStorage("outer-box"))
    }
}
