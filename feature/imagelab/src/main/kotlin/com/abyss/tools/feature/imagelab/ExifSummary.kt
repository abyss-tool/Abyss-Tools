package com.abyss.tools.feature.imagelab

import java.util.Locale
import kotlin.math.abs

/**
 * EXIF 标签名（纯 JVM）。值即 EXIF 标准标签名，与 `android.media.ExifInterface`
 * 的 `TAG_*` 常量同值 —— 内核据此读 Map，Android 层用同一组名字向平台取值，
 * 两侧不各记一套字符串（单测钉死字面量，防手写漂移）。
 */
object ExifTags {
    const val ORIENTATION: String = "Orientation"

    // ── 时间 ──────────────────────────────────────────────────────────
    const val DATETIME: String = "DateTime"
    const val DATETIME_ORIGINAL: String = "DateTimeOriginal"
    const val DATETIME_DIGITIZED: String = "DateTimeDigitized"
    const val SUBSEC_TIME: String = "SubSecTime"
    const val SUBSEC_TIME_ORIGINAL: String = "SubSecTimeOriginal"
    const val SUBSEC_TIME_DIGITIZED: String = "SubSecTimeDigitized"

    // ── 设备与软件 ────────────────────────────────────────────────────
    const val MAKE: String = "Make"
    const val MODEL: String = "Model"
    const val SOFTWARE: String = "Software"
    const val ARTIST: String = "Artist"
    const val COPYRIGHT: String = "Copyright"
    const val IMAGE_DESCRIPTION: String = "ImageDescription"
    const val USER_COMMENT: String = "UserComment"

    // ── 曝光 ──────────────────────────────────────────────────────────
    // ISO 只有平台真实提供常量的 ISOSpeedRatings：标签表与平台取值同源，
    // 平台不认识的标签名读不到也写不进，登记进去只会制造「未记录」假象。
    const val ISO_SPEED_RATINGS: String = "ISOSpeedRatings"
    const val EXPOSURE_TIME: String = "ExposureTime"
    const val F_NUMBER: String = "FNumber"
    const val EXPOSURE_PROGRAM: String = "ExposureProgram"
    const val EXPOSURE_BIAS_VALUE: String = "ExposureBiasValue"
    const val METERING_MODE: String = "MeteringMode"
    const val FLASH: String = "Flash"
    const val FOCAL_LENGTH: String = "FocalLength"
    const val WHITE_BALANCE: String = "WhiteBalance"
    const val SCENE_CAPTURE_TYPE: String = "SceneCaptureType"

    // ── 位置 ──────────────────────────────────────────────────────────
    const val GPS_LATITUDE: String = "GPSLatitude"
    const val GPS_LATITUDE_REF: String = "GPSLatitudeRef"
    const val GPS_LONGITUDE: String = "GPSLongitude"
    const val GPS_LONGITUDE_REF: String = "GPSLongitudeRef"
    const val GPS_ALTITUDE: String = "GPSAltitude"
    const val GPS_ALTITUDE_REF: String = "GPSAltitudeRef"
    const val GPS_TIMESTAMP: String = "GPSTimeStamp"
    const val GPS_DATESTAMP: String = "GPSDateStamp"
    const val GPS_PROCESSING_METHOD: String = "GPSProcessingMethod"

    // ── 随重编码失效的几何 / 缩略图标签 ────────────────────────────────
    const val IMAGE_WIDTH: String = "ImageWidth"
    const val IMAGE_LENGTH: String = "ImageLength"
    const val PIXEL_X_DIMENSION: String = "PixelXDimension"
    const val PIXEL_Y_DIMENSION: String = "PixelYDimension"
    const val JPEG_INTERCHANGE_FORMAT: String = "JPEGInterchangeFormat"
    const val JPEG_INTERCHANGE_FORMAT_LENGTH: String = "JPEGInterchangeFormatLength"
    const val THUMBNAIL_IMAGE_WIDTH: String = "ThumbnailImageWidth"
    const val THUMBNAIL_IMAGE_LENGTH: String = "ThumbnailImageLength"

    /** 页面整表读取的标签（摘要与保留写回共用一张表）。 */
    val ALL: List<String> = listOf(
        ORIENTATION,
        DATETIME, DATETIME_ORIGINAL, DATETIME_DIGITIZED,
        SUBSEC_TIME, SUBSEC_TIME_ORIGINAL, SUBSEC_TIME_DIGITIZED,
        MAKE, MODEL, SOFTWARE, ARTIST, COPYRIGHT, IMAGE_DESCRIPTION, USER_COMMENT,
        ISO_SPEED_RATINGS, EXPOSURE_TIME, F_NUMBER, EXPOSURE_PROGRAM,
        EXPOSURE_BIAS_VALUE, METERING_MODE, FLASH, FOCAL_LENGTH, WHITE_BALANCE,
        SCENE_CAPTURE_TYPE,
        GPS_LATITUDE, GPS_LATITUDE_REF, GPS_LONGITUDE, GPS_LONGITUDE_REF,
        GPS_ALTITUDE, GPS_ALTITUDE_REF, GPS_TIMESTAMP, GPS_DATESTAMP,
        GPS_PROCESSING_METHOD,
        IMAGE_WIDTH, IMAGE_LENGTH, PIXEL_X_DIMENSION, PIXEL_Y_DIMENSION,
        JPEG_INTERCHANGE_FORMAT, JPEG_INTERCHANGE_FORMAT_LENGTH,
        THUMBNAIL_IMAGE_WIDTH, THUMBNAIL_IMAGE_LENGTH,
    )

    /**
     * 永不写回的标签：方向已烘焙进像素（再写一次会二次旋转），像素尺寸与
     * 内嵌缩略图的偏移随重编码全部失效。
     */
    val NEVER_PRESERVE: Set<String> = setOf(
        ORIENTATION,
        IMAGE_WIDTH, IMAGE_LENGTH, PIXEL_X_DIMENSION, PIXEL_Y_DIMENSION,
        JPEG_INTERCHANGE_FORMAT, JPEG_INTERCHANGE_FORMAT_LENGTH,
        THUMBNAIL_IMAGE_WIDTH, THUMBNAIL_IMAGE_LENGTH,
    )
}

/**
 * EXIF 摘要内核（纯函数）：输入标签表 → 摘要行列表（规格 `N-IMG-001`
 * §3 FR-005）。只做「有则如实呈现、无则记为未记录、有但解析不了则记为
 * 无法解析」三件事，绝不替缺失或损坏的值编造内容。
 */
object ExifSummary {

    /** 摘要行：标签 + 取值。 */
    data class Line(val label: String, val value: String)

    const val NOT_RECORDED: String = "未记录"
    const val UNPARSEABLE: String = "无法解析"

    /** 部分相机用全零表示「未设置」的拍摄时间。 */
    private const val UNSET_DATETIME: String = "0000:00:00 00:00:00"

    private val EXIF_DATETIME = Regex("""^(\d{4}):(\d{2}):(\d{2}) (\d{2}):(\d{2}):(\d{2})$""")

    /**
     * 生成五行摘要：尺寸 / 拍摄时间 / 方向 / 位置 / 相机。
     * [rawWidth] / [rawHeight] 为解码边界读到的原始像素尺寸（比 EXIF 自报的
     * 宽高可靠），按 [orientationCode] 换算成用户看到的正立尺寸。
     */
    fun summarize(
        tags: Map<String, String>,
        rawWidth: Int,
        rawHeight: Int,
        orientationCode: Int,
    ): List<Line> {
        val orientation = ExifOrientation.fromCode(orientationCode)
        val upright = Orientations.uprightSize(PixelSize(rawWidth, rawHeight), orientation)
        return listOf(
            Line(label = "尺寸", value = "${upright.width} × ${upright.height}"),
            Line(label = "拍摄时间", value = dateTime(tags)),
            Line(label = "方向", value = describeOrientation(orientation)),
            Line(label = "位置", value = formatLocation(tags)),
            Line(label = "相机", value = cameraName(tags)),
        )
    }

    /** 拍摄时间：优先 DateTimeOriginal，缺失时退回文件修改时间 DateTime。 */
    fun dateTime(tags: Map<String, String>): String {
        val original = tags[ExifTags.DATETIME_ORIGINAL]
        if (original != null) return formatDateTime(original)
        val fallback = tags[ExifTags.DATETIME] ?: return NOT_RECORDED
        return formatDateTime(fallback)
    }

    /**
     * EXIF 时间（"YYYY:MM:DD HH:MM:SS"）→ "YYYY-MM-DD HH:MM:SS"。
     * 形态不符或数值越界返回 [UNPARSEABLE]；全零占位返回 [NOT_RECORDED]。
     */
    fun formatDateTime(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty() || text == UNSET_DATETIME) return NOT_RECORDED
        val match = EXIF_DATETIME.matchEntire(text) ?: return UNPARSEABLE
        val (month, day, hour, minute, second) = match.groupValues.drop(2).map { it.toInt() }
        val plausible = month in 1..12 && day in 1..31 && hour in 0..23 &&
            minute in 0..59 && second in 0..59
        if (!plausible) return UNPARSEABLE
        val groups = match.groupValues
        return "${groups[1]}-${groups[2]}-${groups[3]} ${groups[4]}:${groups[5]}:${groups[6]}"
    }

    /** 方向文案（八种方向逐一描述，不省略翻转 + 旋转的组合形态）。 */
    fun describeOrientation(orientation: ExifOrientation): String = when (orientation) {
        ExifOrientation.NORMAL -> "正常"
        ExifOrientation.FLIP_HORIZONTAL -> "水平翻转"
        ExifOrientation.ROTATE_180 -> "旋转 180°"
        ExifOrientation.FLIP_VERTICAL -> "垂直翻转"
        ExifOrientation.TRANSPOSE -> "转置（翻转并旋转 90°）"
        ExifOrientation.ROTATE_90 -> "旋转 90°"
        ExifOrientation.TRANSVERSE -> "反向转置（翻转并旋转 270°）"
        ExifOrientation.ROTATE_270 -> "旋转 270°"
    }

    /**
     * 度分秒（"度/1, 分/1, 秒/100"）→ 十进制度。分 / 秒越界、分母为零、
     * 份数不对一律返回 null（不猜）。
     */
    fun dmsToDecimal(dms: String): Double? {
        val parts = dms.trim().split(',').map { it.trim() }
        if (parts.size != 3) return null
        val values = parts.map { part ->
            val fraction = part.split('/').map { it.trim() }
            val number = when (fraction.size) {
                1 -> fraction[0].toDoubleOrNull()
                2 -> {
                    val denominator = fraction[1].toDoubleOrNull()
                    val numerator = fraction[0].toDoubleOrNull()
                    if (denominator == null || numerator == null || denominator == 0.0) {
                        null
                    } else {
                        numerator / denominator
                    }
                }
                else -> null
            }
            if (number == null || number.isNaN() || number.isInfinite()) return null
            number
        }
        val (degrees, minutes, seconds) = values
        if (degrees < 0.0 || minutes < 0.0 || minutes >= 60.0 || seconds < 0.0 || seconds >= 60.0) {
            return null
        }
        return degrees + minutes / 60.0 + seconds / 3600.0
    }

    /**
     * 位置：十进制纬经度 + 方位字母（"31.2304° N, 121.4737° E"）。
     * 两个坐标都没有 → 未记录；只有其一或解析失败 → 无法解析（信息残缺
     * 时宁可不给半截坐标）。南纬 / 西经按方位字母取负。
     */
    fun formatLocation(tags: Map<String, String>): String {
        val latitudeRaw = tags[ExifTags.GPS_LATITUDE]
        val longitudeRaw = tags[ExifTags.GPS_LONGITUDE]
        if (latitudeRaw == null && longitudeRaw == null) return NOT_RECORDED
        val latitude = latitudeRaw?.let { dmsToDecimal(it) }
        val longitude = longitudeRaw?.let { dmsToDecimal(it) }
        if (latitude == null || longitude == null) return UNPARSEABLE
        val signedLatitude = if (tags[ExifTags.GPS_LATITUDE_REF]?.trim().equals("S", ignoreCase = true)) -latitude else latitude
        val signedLongitude = if (tags[ExifTags.GPS_LONGITUDE_REF]?.trim().equals("W", ignoreCase = true)) -longitude else longitude
        return String.format(
            Locale.US,
            "%.4f° %s, %.4f° %s",
            abs(signedLatitude),
            if (signedLatitude >= 0.0) "N" else "S",
            abs(signedLongitude),
            if (signedLongitude >= 0.0) "E" else "W",
        )
    }

    /** 相机：厂商 + 型号；型号已含厂商前缀时只留型号。 */
    fun cameraName(tags: Map<String, String>): String {
        val make = clean(tags[ExifTags.MAKE])
        val model = clean(tags[ExifTags.MODEL])
        if (make.isEmpty() && model.isEmpty()) return NOT_RECORDED
        if (make.isEmpty()) return model
        if (model.isEmpty()) return make
        return if (model.contains(make, ignoreCase = true)) model else "$make $model"
    }

    /** 允许写回导出文件的标签：剔除方向、像素尺寸与缩略图（见 [ExifTags.NEVER_PRESERVE]）。 */
    fun preservable(tags: Map<String, String>): Map<String, String> =
        tags.filterKeys { it !in ExifTags.NEVER_PRESERVE }

    /** 去掉首尾空白与部分相机写入的 NUL 填充。 */
    private fun clean(raw: String?): String = raw.orEmpty().trim().trim('\u0000').trim()
}
