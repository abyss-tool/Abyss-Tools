package com.abyss.tools.feature.imagelab

/**
 * 导出格式表（纯 JVM，零 Android 依赖）—— 规格 `N-IMG-001` §3 FR-003。
 *
 * 一张表同时回答四个问题：页面 chip 文案（[label]）、分享 Intent 的 MIME
 * （[mimeType]）、导出文件后缀（[extension]）、质量滑杆是否生效
 * （[supportsQuality]）。有损编码（JPEG / WebP 有损）才有质量参数；PNG 与
 * WebP 无损是数学无损，质量滑杆对它们没有任何意义 —— 页面据此隐藏滑杆，
 * 而不是留一个拨了没反应的控件。
 */
enum class ImageFormat(
    val label: String,
    val mimeType: String,
    val extension: String,
    /** true = 有损编码，质量参数生效；false = 无损编码，质量参数被忽略。 */
    val supportsQuality: Boolean,
) {
    JPEG("JPEG", "image/jpeg", "jpg", true),
    PNG("PNG", "image/png", "png", false),
    WEBP_LOSSY("WebP 有损", "image/webp", "webp", true),
    WEBP_LOSSLESS("WebP 无损", "image/webp", "webp", false),
    ;

    companion object {
        const val MIN_QUALITY: Int = 1
        const val MAX_QUALITY: Int = 100

        /** 默认质量：90 在体积与观感之间的常用折中。 */
        const val DEFAULT_QUALITY: Int = 90

        /** 质量钳位到 [MIN_QUALITY, MAX_QUALITY]（越界输入收进边界，不抛）。 */
        fun clampQuality(raw: Int): Int = raw.coerceIn(MIN_QUALITY, MAX_QUALITY)
    }
}

/**
 * 字节人话化与导出体积估算口径（纯 JVM）。
 *
 * 估算策略（规格 §4 契约 4）：体积无法凭空算出，只能真实编码一次。页面在
 * 预览结果位图上按当前格式 + 质量编码到计数流得到 [measuredBytes]：
 *  - 预览结果与导出目标同尺寸 → 该值即同尺寸编码值；
 *  - 尺寸不同（原图 / 1920 档而预览已降采样）→ 按像素数比例线性外推。
 * 外推是近似值，页面必须标注口径，真实体积以导出文件为准。
 */
object ImageBytes {

    /** 估算口径：同尺寸 = 预览与导出目标像素尺寸一致；外推 = 按像素比例折算。 */
    enum class EstimateKind(val label: String) {
        /** 预览结果与导出目标同尺寸，编码值可近似视为导出体积。 */
        SAME_SIZE("同尺寸编码值"),

        /** 预览已降采样，按像素数比例外推，误差随分辨率差增大。 */
        EXTRAPOLATED("按像素比例估算"),
        ;
    }

    /** 导出体积估算结果。 */
    data class SizeEstimate(val bytes: Long, val kind: EstimateKind)

    private const val UNIT_FACTOR: Double = 1024.0
    private val UNITS = arrayOf("B", "KB", "MB", "GB")

    /**
     * 字节人话化（1024 进制）：小于 1 KB 显示整数字节；其余保留一位小数，
     * 整数值省略小数位（"2 MB" 而不是 "2.0 MB"）。非正数一律 "0 B"。
     */
    fun humanize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        var value = bytes.toDouble()
        var unit = 0
        while (value >= UNIT_FACTOR && unit < UNITS.lastIndex) {
            value /= UNIT_FACTOR
            unit++
        }
        if (unit == 0) return "$bytes B"
        val text = if (value >= 100.0 || value == value.toLong().toDouble()) {
            value.toLong().toString()
        } else {
            // Locale.US：小数点恒为 "."，不随系统语言漂移成逗号。
            String.format(java.util.Locale.US, "%.1f", value)
        }
        return "$text ${UNITS[unit]}"
    }

    /**
     * 导出体积估算：按像素数比例把预览编码值折算到导出目标尺寸。
     * 任一输入非正时返回 0（没有可依据的事实就不给数字）。
     */
    fun estimateExportBytes(
        measuredBytes: Long,
        measuredPixels: Long,
        targetPixels: Long,
    ): SizeEstimate {
        if (measuredPixels <= 0L || targetPixels <= 0L) {
            return SizeEstimate(bytes = 0L, kind = EstimateKind.EXTRAPOLATED)
        }
        if (measuredPixels == targetPixels) {
            return SizeEstimate(bytes = measuredBytes, kind = EstimateKind.SAME_SIZE)
        }
        val scaled = measuredBytes.toDouble() * targetPixels.toDouble() / measuredPixels.toDouble()
        return SizeEstimate(bytes = scaled.toLong().coerceAtLeast(0L), kind = EstimateKind.EXTRAPOLATED)
    }

    /**
     * 体积变化百分比（导出相对原图）：负值 = 变小。原图体积为 0 时返回
     * null（除数为零无从比较，页面显示"持平"以外的任何数字都是编造）。
     */
    fun changePercent(before: Long, after: Long): Int? {
        if (before <= 0L) return null
        return Math.round((after - before).toDouble() / before.toDouble() * 100.0).toInt()
    }
}
