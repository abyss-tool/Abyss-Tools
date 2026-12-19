package com.abyss.tools.feature.anur

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模块图标的解码前检查（纯 JVM，不碰 BitmapFactory）：图标来自不可信的包，
 * 尺寸必须先从 IHDR 读出来，再决定拒收还是降采样。
 */
class AnurIconTest {

    /** 签名 + IHDR（宽高）+ IEND 尾的最小 PNG 骨架。 */
    private fun png(width: Int, height: Int): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        write(byteArrayOf(0, 0, 0, 13))
        write("IHDR".toByteArray())
        write(ByteBuffer.allocate(4).putInt(width).array())
        write(ByteBuffer.allocate(4).putInt(height).array())
        write(ByteArray(9))
        write(byteArrayOf(0x49, 0x45, 0x4E, 0x44.toByte(), 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()))
    }.toByteArray()

    @Test
    fun `从 IHDR 读出宽高`() {
        assertEquals(96 to 96, pngDimensions(png(96, 96)))
        assertEquals(65535 to 1, pngDimensions(png(65535, 1)))
        assertTrue(looksLikePng(png(8, 8)))
    }

    @Test
    fun `不是 PNG、放不下 IHDR 或宽高非正的一律不认`() {
        assertNull(pngDimensions("<svg/>".toByteArray()))
        assertNull("签名对但短到放不下 IHDR", pngDimensions(png(4, 4).copyOf(20)))
        assertNull(pngDimensions(ByteArray(0)))
        assertFalse(looksLikePng("<svg/>".toByteArray()))
        assertNull("签名之后不是 IHDR 也读不出可信尺寸" , pngDimensions(png(4, 4).also { it[15] = 'X'.code.toByte() }))
    }

    @Test
    fun `降采样只取 2 的幂，采样后边长不超过目标`() {
        assertEquals(1, iconSampleSize(96, 96, targetEdge = 128))
        assertEquals(1, iconSampleSize(128, 128, targetEdge = 128))
        assertEquals(2, iconSampleSize(129, 128, targetEdge = 128))
        assertEquals(2, iconSampleSize(100, 256, targetEdge = 128))
        assertEquals(4, iconSampleSize(100, 300, targetEdge = 128))
        assertEquals(8, iconSampleSize(1024, 768, targetEdge = 128))
        assertEquals(32, iconSampleSize(4096, 4096, targetEdge = 128))
        assertEquals(1, iconSampleSize(96, 96, targetEdge = ICON_EDGE))
    }
}
