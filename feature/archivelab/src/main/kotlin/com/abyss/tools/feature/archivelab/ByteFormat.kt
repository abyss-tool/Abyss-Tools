package com.abyss.tools.feature.archivelab

import java.util.Locale

/** 字节人话化（纯 JVM）：页面与拒绝原因共用同一口径，避免两处四舍五入不一致。 */
object ByteFormat {
    private const val UNIT = 1024.0
    private val UNITS = arrayOf("KB", "MB", "GB", "TB")

    /** 人类可读的体积；负数表示「大小未知」。 */
    fun format(bytes: Long): String {
        if (bytes < 0) return "大小未知"
        if (bytes < UNIT) return "$bytes B"
        var value = bytes / UNIT
        var unit = 0
        while (value >= UNIT && unit < UNITS.size - 1) {
            value /= UNIT
            unit++
        }
        return if (value >= 100) {
            String.format(Locale.US, "%.0f %s", value, UNITS[unit])
        } else {
            String.format(Locale.US, "%.1f %s", value, UNITS[unit])
        }
    }

    /** 以 KiB 为入参的体积（解码字典上限等常量以 KiB 表达）。 */
    fun kilobytes(kilobytes: Int): String = format(kilobytes.toLong() * 1024L)

    /** 压缩比人话化：`12.3×` / `1234×`。 */
    fun ratio(ratio: Double): String =
        if (ratio >= 100) {
            String.format(Locale.US, "%.0f×", ratio)
        } else {
            String.format(Locale.US, "%.1f×", ratio)
        }
}
