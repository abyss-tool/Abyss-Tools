package com.abyss.tools.feature.imagelab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `ExifSummary` / `ExifTags` 契约单测（纯 JVM）。
 *
 * 夹具为内嵌的标签表（键取 `ExifTags` 常量，值形态与平台
 * `ExifInterface.getAttribute` 的返回一致：度分秒为 "分子/分母" 有理数串）。
 * 规格 `N-IMG-001` §6：五行摘要、度分秒换算、缺失 / 损坏值的三态口径、
 * 保留写回过滤。
 */
class ExifSummaryTest {

    private fun locationTags(
        latitude: String = "31/1, 13/1, 4567/100",
        latitudeRef: String = "N",
        longitude: String = "121/1, 28/1, 2532/100",
        longitudeRef: String = "E",
    ): Map<String, String> = mapOf(
        ExifTags.GPS_LATITUDE to latitude,
        ExifTags.GPS_LATITUDE_REF to latitudeRef,
        ExifTags.GPS_LONGITUDE to longitude,
        ExifTags.GPS_LONGITUDE_REF to longitudeRef,
    )

    // ── 五行摘要 ───────────────────────────────────────────────────────

    @Test
    fun `完整标签生成五行摘要`() {
        val tags = locationTags() + mapOf(
            ExifTags.DATETIME_ORIGINAL to "2026:12:24 08:30:15",
            ExifTags.ORIENTATION to "6",
            ExifTags.MAKE to "Xiaomi",
            ExifTags.MODEL to "23127PN0CC",
        )
        val lines = ExifSummary.summarize(tags, rawWidth = 4000, rawHeight = 3000, orientationCode = 6)
        assertEquals(5, lines.size)
        assertEquals(listOf("尺寸", "拍摄时间", "方向", "位置", "相机"), lines.map { it.label })
        assertEquals("3000 × 4000", lines[0].value)
        assertEquals("2026-12-24 08:30:15", lines[1].value)
        assertEquals("旋转 90°", lines[2].value)
        assertEquals("31.2294° N, 121.4737° E", lines[3].value)
        assertEquals("Xiaomi 23127PN0CC", lines[4].value)
    }

    @Test
    fun `空标签全部记为未记录`() {
        val lines = ExifSummary.summarize(emptyMap(), rawWidth = 100, rawHeight = 50, orientationCode = 1)
        assertEquals("100 × 50", lines[0].value)
        assertEquals("正常", lines[2].value)
        assertEquals(ExifSummary.NOT_RECORDED, lines[1].value)
        assertEquals(ExifSummary.NOT_RECORDED, lines[3].value)
        assertEquals(ExifSummary.NOT_RECORDED, lines[4].value)
    }

    @Test
    fun `旋转方向下尺寸宽高互换`() {
        val tags = mapOf(ExifTags.ORIENTATION to "8")
        val lines = ExifSummary.summarize(tags, rawWidth = 4000, rawHeight = 3000, orientationCode = 8)
        assertEquals("3000 × 4000", lines[0].value)
        assertEquals("旋转 270°", lines[2].value)
        val upright = ExifSummary.summarize(tags, rawWidth = 4000, rawHeight = 3000, orientationCode = 3)
        assertEquals("旋转 180° 不换宽高", "4000 × 3000", upright[0].value)
    }

    @Test
    fun `方向文案覆盖八种方向`() {
        val expected = listOf(
            "正常", "水平翻转", "旋转 180°", "垂直翻转",
            "转置（翻转并旋转 90°）", "旋转 90°", "反向转置（翻转并旋转 270°）", "旋转 270°",
        )
        ExifOrientation.entries.forEachIndexed { index, orientation ->
            assertEquals(expected[index], ExifSummary.describeOrientation(orientation))
        }
    }

    // ── 时间 ───────────────────────────────────────────────────────────

    @Test
    fun `拍摄时间优先原始时间缺失时退回修改时间`() {
        val both = mapOf(ExifTags.DATETIME to "2020:01:01 00:00:00", ExifTags.DATETIME_ORIGINAL to "2026:12:24 08:30:15")
        assertEquals("2026-12-24 08:30:15", ExifSummary.dateTime(both))
        val onlyModified = mapOf(ExifTags.DATETIME to "2020:01:01 00:00:00")
        assertEquals("2020-01-01 00:00:00", ExifSummary.dateTime(onlyModified))
        assertEquals(ExifSummary.NOT_RECORDED, ExifSummary.dateTime(emptyMap()))
    }

    @Test
    fun `拍摄时间异常值不猜`() {
        assertEquals(ExifSummary.UNPARSEABLE, ExifSummary.formatDateTime("昨天中午"))
        assertEquals("月份越界", ExifSummary.UNPARSEABLE, ExifSummary.formatDateTime("2026:13:01 00:00:00"))
        assertEquals("小时越界", ExifSummary.UNPARSEABLE, ExifSummary.formatDateTime("2026:12:01 24:00:00"))
        assertEquals("全零占位视为未记录", ExifSummary.NOT_RECORDED, ExifSummary.formatDateTime("0000:00:00 00:00:00"))
        assertEquals(ExifSummary.NOT_RECORDED, ExifSummary.formatDateTime("   "))
    }

    // ── 位置 ───────────────────────────────────────────────────────────

    @Test
    fun `度分秒转十进制`() {
        assertEquals(31.0 + 13.0 / 60 + 45.67 / 3600, ExifSummary.dmsToDecimal("31/1, 13/1, 4567/100")!!, 1.0e-9)
        assertEquals(0.5, ExifSummary.dmsToDecimal("0/1, 30/1, 0/1")!!, 1.0e-9)
        assertEquals("整数形态（无分母）同样可解析", 12.0, ExifSummary.dmsToDecimal("12, 0, 0")!!, 1.0e-9)
    }

    @Test
    fun `度分秒坏输入返回空`() {
        assertNull("份数不足", ExifSummary.dmsToDecimal("31/1, 13/1"))
        assertNull("分母为零", ExifSummary.dmsToDecimal("31/0, 13/1, 1/1"))
        assertNull("非数字", ExifSummary.dmsToDecimal("abc, 13/1, 1/1"))
        assertNull("分钟越界", ExifSummary.dmsToDecimal("31/1, 60/1, 1/1"))
        assertNull("空串", ExifSummary.dmsToDecimal(""))
    }

    @Test
    fun `南纬西经为负值`() {
        val value = ExifSummary.formatLocation(locationTags(latitudeRef = "S", longitudeRef = "W"))
        assertEquals("31.2294° S, 121.4737° W", value)
    }

    @Test
    fun `坐标缺失与残缺的口径不同`() {
        assertEquals(ExifSummary.NOT_RECORDED, ExifSummary.formatLocation(emptyMap()))
        assertEquals(
            "只有纬度算残缺，不给半截坐标",
            ExifSummary.UNPARSEABLE,
            ExifSummary.formatLocation(mapOf(ExifTags.GPS_LATITUDE to "31/1, 13/1, 4567/100")),
        )
        assertEquals(
            "有值但解析不了",
            ExifSummary.UNPARSEABLE,
            ExifSummary.formatLocation(locationTags(latitude = "bad", longitude = "bad")),
        )
    }

    // ── 相机 ───────────────────────────────────────────────────────────

    @Test
    fun `相机名去除重复厂商前缀`() {
        assertEquals("型号已含厂商前缀时不重复拼接厂商", "Xiaomi 23127PN0CC", ExifSummary.cameraName(mapOf(ExifTags.MAKE to "Xiaomi", ExifTags.MODEL to "Xiaomi 23127PN0CC")))
        assertEquals("Apple iPhone 15", ExifSummary.cameraName(mapOf(ExifTags.MAKE to "Apple", ExifTags.MODEL to "iPhone 15")))
        assertEquals("Nikon", ExifSummary.cameraName(mapOf(ExifTags.MAKE to "Nikon")))
        assertEquals("D850", ExifSummary.cameraName(mapOf(ExifTags.MODEL to "D850")))
        assertEquals(ExifSummary.NOT_RECORDED, ExifSummary.cameraName(emptyMap()))
    }

    @Test
    fun `相机名去掉NUL填充与空白`() {
        assertEquals("Xiaomi 14", ExifSummary.cameraName(mapOf(ExifTags.MAKE to "Xiaomi\u0000", ExifTags.MODEL to " 14 ")))
    }

    // ── 保留写回过滤 ───────────────────────────────────────────────────

    @Test
    fun `保留写回过滤_方向与缩略图永不写回`() {
        val kept = ExifSummary.preservable(
            mapOf(
                ExifTags.ORIENTATION to "6",
                ExifTags.IMAGE_WIDTH to "4000",
                ExifTags.IMAGE_LENGTH to "3000",
                ExifTags.PIXEL_X_DIMENSION to "4000",
                ExifTags.JPEG_INTERCHANGE_FORMAT to "200",
                ExifTags.JPEG_INTERCHANGE_FORMAT_LENGTH to "5000",
                ExifTags.THUMBNAIL_IMAGE_WIDTH to "160",
                ExifTags.THUMBNAIL_IMAGE_LENGTH to "120",
                ExifTags.DATETIME_ORIGINAL to "2026:12:24 08:30:15",
                ExifTags.MODEL to "23127PN0CC",
                ExifTags.GPS_LATITUDE to "31/1, 13/1, 4567/100",
            ),
        )
        assertEquals(setOf(ExifTags.DATETIME_ORIGINAL, ExifTags.MODEL, ExifTags.GPS_LATITUDE), kept.keys)
        ExifTags.NEVER_PRESERVE.forEach { tag -> assertFalse("$tag 不应写回", tag in kept) }
    }

    @Test
    fun `整表标签无重复且永不写回集合是其子集`() {
        assertEquals(ExifTags.ALL.size, ExifTags.ALL.toSet().size)
        assertTrue(ExifTags.ALL.containsAll(ExifTags.NEVER_PRESERVE))
    }

    @Test
    fun `标签名与EXIF标准字面量一致`() {
        assertEquals("Orientation", ExifTags.ORIENTATION)
        assertEquals("DateTimeOriginal", ExifTags.DATETIME_ORIGINAL)
        assertEquals("GPSLatitude", ExifTags.GPS_LATITUDE)
        assertEquals("GPSLatitudeRef", ExifTags.GPS_LATITUDE_REF)
        assertEquals("GPSLongitude", ExifTags.GPS_LONGITUDE)
        assertEquals("GPSLongitudeRef", ExifTags.GPS_LONGITUDE_REF)
        assertEquals("Make", ExifTags.MAKE)
        assertEquals("Model", ExifTags.MODEL)
        assertEquals("ISOSpeedRatings", ExifTags.ISO_SPEED_RATINGS)
    }
}
