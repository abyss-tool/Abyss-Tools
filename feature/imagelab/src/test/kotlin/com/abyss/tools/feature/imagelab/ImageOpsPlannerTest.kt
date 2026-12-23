package com.abyss.tools.feature.imagelab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `ImageOpsPlanner` / `Orientations` / `CropGeometry` 契约单测（纯 JVM）。
 *
 * 夹具全部内嵌在本文件（尺寸表 / 裁剪框 / 期望值），不依赖外部资源文件。
 * 规格 `N-IMG-001` §6：降采样分母、目标尺寸换算、档位钳位、方向映射、
 * 裁剪手势几何逐条钉死。
 */
class ImageOpsPlannerTest {

    // ── 降采样分母 ─────────────────────────────────────────────────────

    @Test
    fun `预览降采样_长边不超过上限且为2的幂`() {
        assertEquals(2, ImageOpsPlanner.previewSampleSize(4000))
        assertEquals(4, ImageOpsPlanner.previewSampleSize(5000))
        assertEquals(4, ImageOpsPlanner.previewSampleSize(8192))
        assertEquals(2, ImageOpsPlanner.previewSampleSize(2049))
        assertEquals("恰好等于上限不降采样", 1, ImageOpsPlanner.previewSampleSize(2048))
        assertEquals("小图不降采样", 1, ImageOpsPlanner.previewSampleSize(100))
    }

    @Test
    fun `预览降采样_非法输入返回1`() {
        assertEquals(1, ImageOpsPlanner.previewSampleSize(0))
        assertEquals(1, ImageOpsPlanner.previewSampleSize(-5))
        assertEquals(1, ImageOpsPlanner.previewSampleSize(4000, 0))
    }

    @Test
    fun `导出降采样_解码长边不低于目标`() {
        assertEquals(2, ImageOpsPlanner.exportSampleSize(4000, 1920))
        assertEquals(2, ImageOpsPlanner.exportSampleSize(4000, 1080))
        assertEquals(4, ImageOpsPlanner.exportSampleSize(4000, 720))
        assertEquals("小图不降采样", 1, ImageOpsPlanner.exportSampleSize(800, 1920))
        assertEquals(1, ImageOpsPlanner.exportSampleSize(4000, 0))
    }

    @Test
    fun `导出降采样_分母恒为2的幂且解码后仍不小于目标`() {
        val cropLongEdges = listOf(1000, 2500, 4000, 6000, 8192, 12000)
        val targets = listOf(720, 1080, 1920)
        for (crop in cropLongEdges) {
            for (target in targets) {
                val sample = ImageOpsPlanner.exportSampleSize(crop, target)
                assertTrue("分母应为 2 的幂：$sample", Integer.highestOneBit(sample) == sample)
                if (crop < target) {
                    // 裁剪区域本身小于目标：目标尺寸会被钳位到裁剪区域，不降采样也不放大。
                    assertEquals("小图不降采样：$crop → $target", 1, sample)
                } else {
                    assertTrue("解码后长边 $crop / $sample 不应低于 $target", crop / sample >= target)
                }
            }
        }
    }

    // ── 目标尺寸换算 ───────────────────────────────────────────────────

    private val landscape = PixelSize(4000, 3000)
    private val portrait = PixelSize(3000, 4000)

    @Test
    fun `档位缩放_横图按长边等比缩小`() {
        assertEquals(PixelSize(720, 540), ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Tier(LongEdgeTier.EDGE_720)))
        assertEquals(PixelSize(1080, 810), ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Tier(LongEdgeTier.EDGE_1080)))
        assertEquals(PixelSize(1920, 1440), ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Tier(LongEdgeTier.EDGE_1920)))
    }

    @Test
    fun `档位缩放_竖图长边是高度`() {
        assertEquals(PixelSize(810, 1080), ImageOpsPlanner.targetSize(portrait, null, ScaleMode.Tier(LongEdgeTier.EDGE_1080)))
    }

    @Test
    fun `档位缩放_小图不放大`() {
        val small = PixelSize(500, 400)
        assertEquals(small, ImageOpsPlanner.targetSize(small, null, ScaleMode.Tier(LongEdgeTier.EDGE_1920)))
    }

    @Test
    fun `原图档位保持源尺寸`() {
        assertEquals(landscape, ImageOpsPlanner.targetSize(landscape, null, ScaleMode.ORIGINAL))
        assertEquals(landscape, ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Tier(LongEdgeTier.ORIGINAL)))
    }

    @Test
    fun `百分比缩放与档位钳位`() {
        assertEquals(PixelSize(2000, 1500), ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Percent(50)))
        assertEquals("0 收进 1%", PixelSize(40, 30), ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Percent(0)))
        assertEquals("150 收进 100%", landscape, ImageOpsPlanner.targetSize(landscape, null, ScaleMode.Percent(150)))
        assertEquals(100, (ScaleMode.percent(999) as ScaleMode.Percent).percent)
        assertEquals(1, (ScaleMode.percent(-3) as ScaleMode.Percent).percent)
    }

    @Test
    fun `极小图百分比输出最小1像素`() {
        assertEquals(PixelSize(1, 1), ImageOpsPlanner.targetSize(PixelSize(10, 10), null, ScaleMode.Percent(1)))
    }

    @Test
    fun `裁剪后目标尺寸按裁剪区域计算`() {
        val crop = CropSpec(CropPreset.SQUARE, ImageOpsPlanner.defaultCropRect(landscape, CropPreset.SQUARE))
        assertEquals(PixelSize(720, 720), ImageOpsPlanner.targetSize(landscape, crop, ScaleMode.Tier(LongEdgeTier.EDGE_720)))
        assertEquals(PixelSize(3000, 3000), ImageOpsPlanner.targetSize(landscape, crop, ScaleMode.ORIGINAL))
        assertEquals("不裁剪预设等同未裁剪", landscape, ImageOpsPlanner.targetSize(landscape, CropSpec(CropPreset.NONE, CropRect.FULL), ScaleMode.ORIGINAL))
    }

    // ── 裁剪预设与像素换算 ─────────────────────────────────────────────

    @Test
    fun `比例预设取最大居中矩形_横图16比9`() {
        val rect = ImageOpsPlanner.defaultCropRect(landscape, CropPreset.RATIO_16_9)
        assertRect(CropRect(0f, 0.125f, 1f, 0.875f), rect)
        val pixels = ImageOpsPlanner.cropRectPixels(rect, landscape)
        assertEquals(PixelRect(0, 375, 4000, 2625), pixels)
    }

    @Test
    fun `比例预设_竖图自动取转置比例`() {
        val fortyThree = ImageOpsPlanner.defaultCropRect(portrait, CropPreset.RATIO_4_3)
        assertRect(CropRect(0f, 0f, 1f, 1f), fortyThree)
        val sixteenNine = ImageOpsPlanner.defaultCropRect(portrait, CropPreset.RATIO_16_9)
        assertRect(CropRect(0.125f, 0f, 0.875f, 1f), sixteenNine)
    }

    @Test
    fun `自由预设默认居中九成`() {
        assertRect(CropRect(0.1f, 0.1f, 0.9f, 0.9f), ImageOpsPlanner.defaultCropRect(landscape, CropPreset.FREE))
        assertNull(ImageOpsPlanner.presetAspect(CropPreset.FREE, landscape))
        assertNull(ImageOpsPlanner.presetAspect(CropPreset.NONE, landscape))
    }

    @Test
    fun `归一化裁剪框转像素_取整并钳位在边界内`() {
        assertEquals(
            PixelRect(400, 600, 3600, 2400),
            ImageOpsPlanner.cropRectPixels(CropRect(0.1f, 0.2f, 0.9f, 0.8f), landscape),
        )
        assertEquals(
            "越界输入收进整幅",
            PixelRect(0, 0, 4000, 3000),
            ImageOpsPlanner.cropRectPixels(CropRect(-0.2f, 0f, 1.5f, 1f), landscape),
        )
        assertEquals(
            "零面积至少保留 1 像素",
            PixelRect(2000, 1500, 2001, 1501),
            ImageOpsPlanner.cropRectPixels(CropRect(0.5f, 0.5f, 0.5f, 0.5f), landscape),
        )
    }

    @Test
    fun `整幅裁剪框覆盖整图`() {
        val full = ImageOpsPlanner.cropRectPixels(CropRect.FULL, landscape)
        assertTrue(full.covers(landscape))
        assertFalse(ImageOpsPlanner.cropRectPixels(CropRect(0f, 0f, 1f, 0.5f), landscape).covers(landscape))
    }

    @Test
    fun `大图判定阈值按像素数`() {
        assertFalse(ImageOpsPlanner.isLargeForOriginal(PixelSize(4000, 3000)))
        assertTrue(ImageOpsPlanner.isLargeForOriginal(PixelSize(6000, 4000)))
    }

    // ── 方向映射 ───────────────────────────────────────────────────────

    private val raw = PixelSize(400, 300)

    @Test
    fun `方向转正尺寸_5到8交换宽高`() {
        assertEquals(raw, Orientations.uprightSize(raw, ExifOrientation.NORMAL))
        assertEquals(raw, Orientations.uprightSize(raw, ExifOrientation.ROTATE_180))
        assertEquals(PixelSize(300, 400), Orientations.uprightSize(raw, ExifOrientation.ROTATE_90))
        assertEquals(PixelSize(300, 400), Orientations.uprightSize(raw, ExifOrientation.TRANSPOSE))
    }

    @Test
    fun `未登记方向码按正常处理`() {
        assertEquals(ExifOrientation.NORMAL, ExifOrientation.fromCode(0))
        assertEquals(ExifOrientation.NORMAL, ExifOrientation.fromCode(99))
        assertEquals(ExifOrientation.ROTATE_90, ExifOrientation.fromCode(6))
    }

    @Test
    fun `正立矩形映射到原始坐标_旋转90度`() {
        val upright = Orientations.uprightSize(raw, ExifOrientation.ROTATE_90)
        assertEquals(PixelRect(0, 0, 400, 300), Orientations.toRawRect(PixelRect(0, 0, 300, 400), raw, ExifOrientation.ROTATE_90))
        assertEquals("正立左半幅对应原始底部横带", PixelRect(0, 150, 400, 300), Orientations.toRawRect(PixelRect(0, 0, 150, 400), raw, ExifOrientation.ROTATE_90))
        assertEquals("整幅矩形映射后仍是整幅", PixelRect(0, 0, 400, 300), Orientations.toRawRect(PixelRect(0, 0, 300, 400), raw, ExifOrientation.ROTATE_90))
    }

    @Test
    fun `正立矩形映射到原始坐标_转置`() {
        assertEquals(
            "正立左侧竖条对应原始顶部横条",
            PixelRect(0, 0, 400, 100),
            Orientations.toRawRect(PixelRect(0, 0, 100, 400), raw, ExifOrientation.TRANSPOSE),
        )
    }

    @Test
    fun `正立矩形映射到原始坐标_旋转270度`() {
        assertEquals(
            "正立左上四分之一对应原始右上四分之一",
            PixelRect(200, 0, 400, 150),
            Orientations.toRawRect(PixelRect(0, 0, 150, 200), raw, ExifOrientation.ROTATE_270),
        )
    }

    @Test
    fun `正立矩形映射到原始坐标_水平翻转`() {
        assertEquals(
            PixelRect(100, 50, 300, 200),
            Orientations.toRawRect(PixelRect(100, 50, 300, 200), raw, ExifOrientation.FLIP_HORIZONTAL),
        )
        assertEquals(
            PixelRect(0, 50, 100, 200),
            Orientations.toRawRect(PixelRect(300, 50, 400, 200), raw, ExifOrientation.FLIP_HORIZONTAL),
        )
    }

    @Test
    fun `正立与原始坐标互为逆映射_全部8种方向`() {
        val samples = listOf(0f to 0f, 123.5f to 67.25f, 400f to 300f, 17.75f to 299.5f)
        ExifOrientation.entries.forEach { orientation ->
            samples.forEach { (x, y) ->
                val (u, v) = Orientations.toUprightPoint(x, y, raw, orientation)
                val (backX, backY) = Orientations.toRawPoint(u, v, raw, orientation)
                assertEquals("往返 x 不一致：$orientation", x, backX, 0.001f)
                assertEquals("往返 y 不一致：$orientation", y, backY, 0.001f)
            }
        }
    }

    @Test
    fun `原始坐标裁剪框与Android转正变换逐像素一致`() {
        ExifOrientation.entries.forEach { orientation ->
            val uprightWidth = if (orientation.swapsAxes) raw.height else raw.width
            val uprightHeight = if (orientation.swapsAxes) raw.width else raw.height
            // 正立坐标下的若干裁剪框（像素半开区间），覆盖整幅 / 四个半幅 / 居中块
            val crops = listOf(
                PixelRect(0, 0, uprightWidth, uprightHeight),
                PixelRect(0, 0, uprightWidth / 2, uprightHeight),
                PixelRect(uprightWidth / 2, 0, uprightWidth, uprightHeight),
                PixelRect(0, 0, uprightWidth, uprightHeight / 2),
                PixelRect(0, uprightHeight / 2, uprightWidth, uprightHeight),
                PixelRect(uprightWidth / 4, uprightHeight / 4, uprightWidth * 3 / 4, uprightHeight * 3 / 4),
            )
            // 正向描述：按「先旋转再翻转」的配方求出每个原始像素在正立图中的位置
            // 每个元素：(原始像素在正立图中的位置, 原始像素位置)
            val forward = ArrayList<Pair<Pair<Int, Int>, Pair<Int, Int>>>(raw.width * raw.height)
            for (y in 0 until raw.height) {
                for (x in 0 until raw.width) {
                    forward.add(forwardByOrientationRecipe(x, y, raw, orientation) to (x to y))
                }
            }
            crops.forEach { crop ->
                var minX = Int.MAX_VALUE
                var minY = Int.MAX_VALUE
                var maxX = Int.MIN_VALUE
                var maxY = Int.MIN_VALUE
                forward.forEach { (mapped, original) ->
                    val (u, v) = mapped
                    if (u in crop.left until crop.right && v in crop.top until crop.bottom) {
                        minX = minOf(minX, original.first)
                        minY = minOf(minY, original.second)
                        maxX = maxOf(maxX, original.first)
                        maxY = maxOf(maxY, original.second)
                    }
                }
                val expected = PixelRect(minX, minY, maxX + 1, maxY + 1)
                assertEquals(
                    "方向 $orientation 裁剪 $crop 的原始坐标框不一致",
                    expected,
                    Orientations.toRawRect(crop, raw, orientation),
                )
            }
        }
    }

    /**
     * Android 侧转正所用变换配方的正向像素描述（与 [Orientations] 的逆向
     * 公式分开推导）：ROTATE_90 = 顺时针 90°，TRANSPOSE = 顺时针 90° 后水平
     * 翻转，TRANSVERSE = 逆时针 90° 后水平翻转，其余为单次翻转或旋转。
     */
    private fun forwardByOrientationRecipe(x: Int, y: Int, size: PixelSize, orientation: ExifOrientation): Pair<Int, Int> {
        val w = size.width
        val h = size.height
        fun rotate90(x: Int, y: Int): Pair<Int, Int> = (h - 1 - y) to x
        fun rotate270(x: Int, y: Int): Pair<Int, Int> = y to (w - 1 - x)
        fun flipHorizontal(x: Int, width: Int): Int = width - 1 - x
        return when (orientation) {
            ExifOrientation.NORMAL -> x to y
            ExifOrientation.FLIP_HORIZONTAL -> flipHorizontal(x, w) to y
            ExifOrientation.ROTATE_180 -> flipHorizontal(x, w) to (h - 1 - y)
            ExifOrientation.FLIP_VERTICAL -> x to (h - 1 - y)
            ExifOrientation.TRANSPOSE -> {
                val (rx, ry) = rotate90(x, y)
                flipHorizontal(rx, h) to ry
            }
            ExifOrientation.ROTATE_90 -> rotate90(x, y)
            ExifOrientation.TRANSVERSE -> {
                val (rx, ry) = rotate270(x, y)
                flipHorizontal(rx, h) to ry
            }
            ExifOrientation.ROTATE_270 -> rotate270(x, y)
        }
    }

    // ── 裁剪手势几何 ───────────────────────────────────────────────────

    private val squareSource = PixelSize(4000, 4000)
    private val unitSource = PixelSize(1000, 1000)

    @Test
    fun `命中测试_角柄优先其次框内最后框外`() {
        val rect = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        assertEquals(CropGeometry.Handle.BOTTOM_RIGHT, CropGeometry.hitTest(rect, 0.8f, 0.8f, 0.05f, 0.05f))
        assertEquals(CropGeometry.Handle.TOP_LEFT, CropGeometry.hitTest(rect, 0.21f, 0.19f, 0.05f, 0.05f))
        assertEquals(CropGeometry.Handle.MOVE, CropGeometry.hitTest(rect, 0.5f, 0.5f, 0.05f, 0.05f))
        assertNull(CropGeometry.hitTest(rect, 0.05f, 0.5f, 0.05f, 0.05f))
    }

    @Test
    fun `拖动移动_钳位不越界`() {
        val rect = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        assertRect(
            CropRect(0.4f, 0.2f, 1f, 0.8f),
            CropGeometry.drag(rect, CropGeometry.Handle.MOVE, 0.5f, 0f, null, unitSource),
        )
        assertRect(
            CropRect(0f, 0.2f, 0.6f, 0.8f),
            CropGeometry.drag(rect, CropGeometry.Handle.MOVE, -1f, 0f, null, unitSource),
        )
    }

    @Test
    fun `锁定比例缩放_宽高比不变`() {
        val rect = CropRect(0.25f, 0.25f, 0.75f, 0.75f)
        assertRect(
            CropRect(0.25f, 0.25f, 0.85f, 0.85f),
            CropGeometry.drag(rect, CropGeometry.Handle.BOTTOM_RIGHT, 0.1f, 0.1f, 1.0, squareSource),
        )
        assertRect(
            "只横向拖动也保持正方形",
            CropRect(0.25f, 0.25f, 0.85f, 0.85f),
            CropGeometry.drag(rect, CropGeometry.Handle.BOTTOM_RIGHT, 0.1f, 0f, 1.0, squareSource),
        )
    }

    @Test
    fun `锁定比例缩放_出界时等比收缩到边界`() {
        val rect = CropRect(0.25f, 0.25f, 0.75f, 0.75f)
        val grown = CropGeometry.drag(rect, CropGeometry.Handle.BOTTOM_RIGHT, 1f, 1f, 1.0, squareSource)
        assertRect(CropRect(0.25f, 0.25f, 1f, 1f), grown)
    }

    @Test
    fun `锁定比例缩放_不小于最小边`() {
        val rect = CropRect(0.25f, 0.25f, 0.75f, 0.75f)
        val shrunk = CropGeometry.drag(rect, CropGeometry.Handle.BOTTOM_RIGHT, -0.5f, -0.5f, 1.0, squareSource)
        assertEquals(16f, shrunk.width * squareSource.width, 0.01f)
        assertEquals(16f, shrunk.height * squareSource.height, 0.01f)
    }

    @Test
    fun `自由缩放_两轴独立钳位`() {
        val rect = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        assertRect(
            CropRect(0f, 0.15f, 0.8f, 0.8f),
            CropGeometry.drag(rect, CropGeometry.Handle.TOP_LEFT, -1f, -0.05f, null, unitSource),
        )
    }

    @Test
    fun `自由缩放_不越过锚点且保持最小边`() {
        val rect = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        val tiny = CropGeometry.drag(rect, CropGeometry.Handle.TOP_LEFT, 0.7f, 0.7f, null, unitSource)
        assertEquals(16f, tiny.width * unitSource.width, 0.01f)
        assertEquals(16f, tiny.height * unitSource.height, 0.01f)
    }

    @Test
    fun `非法位移与坏框就地修正不抛异常`() {
        val rect = CropRect(0.2f, 0.2f, 0.8f, 0.8f)
        assertEquals(rect, CropGeometry.drag(rect, CropGeometry.Handle.MOVE, Float.NaN, 0f, null, unitSource))
        assertEquals(rect, CropGeometry.drag(rect, CropGeometry.Handle.MOVE, Float.POSITIVE_INFINITY, 0f, null, unitSource))
        assertEquals(CropRect.FULL, CropGeometry.sanitize(CropRect(0.8f, 0.8f, 0.2f, 0.2f), 0.1f, 0.1f))
        assertEquals(CropRect.FULL, CropGeometry.sanitize(CropRect(Float.NaN, 0f, 1f, 1f), 0.1f, 0.1f))
    }

    @Test
    fun `最小边在极小图上收成整幅`() {
        val tinySource = PixelSize(8, 8)
        val shrunk = CropGeometry.drag(
            CropRect(0.2f, 0.2f, 0.8f, 0.8f),
            CropGeometry.Handle.BOTTOM_RIGHT,
            -0.5f,
            -0.5f,
            1.0,
            tinySource,
        )
        assertEquals(8f, shrunk.width * tinySource.width, 0.01f)
    }

    private fun assertRect(message: String, expected: CropRect, actual: CropRect) {
        assertEquals("$message left", expected.left, actual.left, 0.001f)
        assertEquals("$message top", expected.top, actual.top, 0.001f)
        assertEquals("$message right", expected.right, actual.right, 0.001f)
        assertEquals("$message bottom", expected.bottom, actual.bottom, 0.001f)
    }

    private fun assertRect(expected: CropRect, actual: CropRect) {
        assertEquals("left", expected.left, actual.left, 0.001f)
        assertEquals("top", expected.top, actual.top, 0.001f)
        assertEquals("right", expected.right, actual.right, 0.001f)
        assertEquals("bottom", expected.bottom, actual.bottom, 0.001f)
    }
}
