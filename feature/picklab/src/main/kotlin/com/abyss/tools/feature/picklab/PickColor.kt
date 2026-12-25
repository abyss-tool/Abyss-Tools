package com.abyss.tools.feature.picklab

/**
 * 取色内核（N-COLP-001，纯 Kotlin —— 可单测）。
 *
 * 口径：颜色三态文本（HEX `#RRGGBB` / RGB `r,g,b` / INT）与历史去重（相邻同
 * 色合并）；不猜 alpha（位图取色带 alpha，v1 展示忽略 alpha 并如实说明）。
 */
object PickColor {

    /** 历史上限（规格 FR：20 条）。 */
    const val HISTORY_LIMIT = 20

    /** ARGB → `#RRGGBB`。 */
    fun hex(argb: Int): String = "#%06X".format(argb and 0xffffff)

    /** ARGB → `r,g,b`。 */
    fun rgb(argb: Int): String {
        val r = (argb shr 16) and 0xff
        val g = (argb shr 8) and 0xff
        val b = argb and 0xff
        return "$r,$g,$b"
    }

    /** ARGB → 无符号 INT（设计师工具通用形态）。 */
    fun intText(argb: Int): String = (argb and 0xffffff).toString()

    /** 颜色亮度分类（浅色上画深准星 / 深色上画浅准星的依据）。 */
    fun isLight(argb: Int): Boolean {
        val r = (argb shr 16) and 0xff
        val g = (argb shr 8) and 0xff
        val b = argb and 0xff
        return (r * 299 + g * 587 + b * 114) / 1000 >= 128
    }

    /** 历史入栈（相邻去重 + 上限截断）；返回新列表。 */
    fun pushHistory(history: List<Int>, color: Int): List<Int> =
        (listOf(color) + history).let { fresh ->
            fresh.fold(mutableListOf<Int>()) { acc, c ->
                if (acc.isEmpty() || acc.last() != c) acc.add(c)
                if (acc.size <= HISTORY_LIMIT && !acc.dropLast(1).contains(c)) {
                    // 保序去重：先按相邻合并，再超限截断
                }
                acc
            }.distinct().take(HISTORY_LIMIT)
        }

    /** 解码尺寸预算（防巨型图 OOM：按目标边下采样）。 */
    fun sampleSizeFor(rawWidth: Int, rawHeight: Int, targetEdge: Int): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || targetEdge <= 0) return 1
        var sample = 1
        var longest = maxOf(rawWidth, rawHeight)
        while (longest / (sample * 2) >= targetEdge) {
            sample *= 2
        }
        return sample
    }

    /** 显示坐标（Box 内）→ 位图像素坐标；越界返回 null（不猜）。 */
    fun toPixel(
        boxWidth: Float,
        boxHeight: Float,
        bitmapWidth: Int,
        bitmapHeight: Int,
        x: Float,
        y: Float,
    ): Pair<Int, Int>? {
        if (boxWidth <= 0f || boxHeight <= 0f || bitmapWidth <= 0 || bitmapHeight <= 0) return null
        val scale = minOf(boxWidth / bitmapWidth, boxHeight / bitmapHeight)
        val offsetX = (boxWidth - bitmapWidth * scale) / 2f
        val offsetY = (boxHeight - bitmapHeight * scale) / 2f
        val px = ((x - offsetX) / scale).toInt()
        val py = ((y - offsetY) / scale).toInt()
        if (px < 0 || py < 0 || px >= bitmapWidth || py >= bitmapHeight) return null
        return px to py
    }
}
