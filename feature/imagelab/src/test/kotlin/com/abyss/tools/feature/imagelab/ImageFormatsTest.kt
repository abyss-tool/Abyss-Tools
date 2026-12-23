package com.abyss.tools.feature.imagelab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `ImageFormat` / `ImageBytes` 契约单测（纯 JVM）。规格 `N-IMG-001` §6：
 * 格式表四问（文案 / MIME / 后缀 / 是否支持质量）、质量钳位、字节人话化、
 * 导出体积估算口径。
 */
class ImageFormatsTest {

    @Test
    fun `格式表_MIME与扩展名`() {
        assertEquals("image/jpeg", ImageFormat.JPEG.mimeType)
        assertEquals("jpg", ImageFormat.JPEG.extension)
        assertEquals("image/png", ImageFormat.PNG.mimeType)
        assertEquals("png", ImageFormat.PNG.extension)
        assertEquals("image/webp", ImageFormat.WEBP_LOSSY.mimeType)
        assertEquals("image/webp", ImageFormat.WEBP_LOSSLESS.mimeType)
        assertEquals("webp", ImageFormat.WEBP_LOSSLESS.extension)
        assertEquals(4, ImageFormat.entries.size)
    }

    @Test
    fun `仅有损格式支持质量`() {
        assertTrue(ImageFormat.JPEG.supportsQuality)
        assertTrue(ImageFormat.WEBP_LOSSY.supportsQuality)
        assertFalse("PNG 无损，质量滑杆不生效", ImageFormat.PNG.supportsQuality)
        assertFalse("WebP 无损，质量滑杆不生效", ImageFormat.WEBP_LOSSLESS.supportsQuality)
    }

    @Test
    fun `质量钳位`() {
        assertEquals(1, ImageFormat.clampQuality(0))
        assertEquals(1, ImageFormat.clampQuality(-20))
        assertEquals(55, ImageFormat.clampQuality(55))
        assertEquals(100, ImageFormat.clampQuality(101))
        assertEquals(90, ImageFormat.DEFAULT_QUALITY)
    }

    @Test
    fun `字节人话化`() {
        assertEquals("0 B", ImageBytes.humanize(0))
        assertEquals("0 B", ImageBytes.humanize(-1024))
        assertEquals("1 B", ImageBytes.humanize(1))
        assertEquals("1023 B", ImageBytes.humanize(1023))
        assertEquals("1 KB", ImageBytes.humanize(1024))
        assertEquals("1.5 KB", ImageBytes.humanize(1536))
        assertEquals("20 KB", ImageBytes.humanize(20L * 1024))
        assertEquals("5 MB", ImageBytes.humanize(5L * 1024 * 1024))
        assertEquals("1.2 MB", ImageBytes.humanize(1_300_000L))
        assertEquals("1.1 MB", ImageBytes.humanize(1_200_000L))
        assertEquals("2 GB", ImageBytes.humanize(2L * 1024 * 1024 * 1024))
        assertEquals("1024 GB", ImageBytes.humanize(1L * 1024 * 1024 * 1024 * 1024))
    }

    @Test
    fun `同尺寸估算直接取编码值`() {
        val estimate = ImageBytes.estimateExportBytes(
            measuredBytes = 850_000L,
            measuredPixels = 1920L * 1080L,
            targetPixels = 1920L * 1080L,
        )
        assertEquals(850_000L, estimate.bytes)
        assertEquals(ImageBytes.EstimateKind.SAME_SIZE, estimate.kind)
    }

    @Test
    fun `跨尺寸估算按像素比例外推`() {
        val estimate = ImageBytes.estimateExportBytes(
            measuredBytes = 100_000L,
            measuredPixels = 1000L * 500L,
            targetPixels = 4000L * 2000L,
        )
        assertEquals("像素数 16 倍 → 体积 16 倍", 1_600_000L, estimate.bytes)
        assertEquals(ImageBytes.EstimateKind.EXTRAPOLATED, estimate.kind)
    }

    @Test
    fun `估算缺少事实时不给数字`() {
        val estimate = ImageBytes.estimateExportBytes(measuredBytes = 1000L, measuredPixels = 0L, targetPixels = 100L)
        assertEquals(0L, estimate.bytes)
        assertEquals(ImageBytes.EstimateKind.EXTRAPOLATED, estimate.kind)
    }

    @Test
    fun `体积变化百分比`() {
        assertEquals(-75, ImageBytes.changePercent(4000L, 1000L))
        assertEquals(25, ImageBytes.changePercent(800L, 1000L))
        assertEquals(0, ImageBytes.changePercent(1000L, 1000L))
        assertNull("除数为零无从比较", ImageBytes.changePercent(0L, 1000L))
    }

    @Test
    fun `估算口径文案可用`() {
        assertTrue(ImageBytes.EstimateKind.SAME_SIZE.label.isNotBlank())
        assertTrue(ImageBytes.EstimateKind.EXTRAPOLATED.label.isNotBlank())
    }
}
