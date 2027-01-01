package com.abyss.tools.feature.island

/**
 * 悬浮球吸边几何（纯 Kotlin，JVM 可测）。
 *
 * 坐标口径与 WindowManager.LayoutParams（Gravity.TOP|START）一致：
 * [x] / [y] 是球左上角在 overlay 坐标系里的位置。
 *
 * 贴边半隐藏（edgeHide）：吸边时球滑出屏幕一半 —— 左侧 `x = -ballPx / 2`、
 * 右侧 `x = screenWidth - ballPx / 2`，只留半球在屏内提示位置；触摸
 * （ACTION_DOWN）时用 [SnapResult.revealed] 立刻恢复完整位置。
 */
internal data class SnapResult(
    val x: Int,
    val y: Int,
    /** true = 球已滑出一半（Service 同步把窗口 alpha 降到半透明）。 */
    val hidden: Boolean,
) {
    /** 半隐藏态的完整位置（同侧贴边、不隐藏）；非隐藏态原样返回。 */
    fun revealed(ballPx: Int, screenWidth: Int): SnapResult =
        if (!hidden) {
            this
        } else {
            copy(x = if (x < 0) 0 else (screenWidth - ballPx).coerceAtLeast(0), hidden = false)
        }
}

internal object EdgeSnap {

    /**
     * 把松手位置解析为吸边结果：
     *  - 球心在左半屏 → 贴左缘，否则贴右缘（按 [edgeHide] 决定是否滑出一半）；
     *  - 纵坐标夹在屏内（0 .. screenHeight - ballPx），球贴底 / 越界时不丢球；
     *  - 退化输入（屏宽 / 球径 ≤ 0）一律夹到 0，不产负坐标。
     */
    fun resolve(
        x: Int,
        y: Int,
        ballPx: Int,
        screenWidth: Int,
        screenHeight: Int,
        edgeHide: Boolean,
    ): SnapResult {
        val safeBall = ballPx.coerceAtLeast(0)
        val half = safeBall / 2
        val leftEdge = (x + half) * 2 < screenWidth
        val snappedX = when {
            leftEdge && edgeHide -> -half
            leftEdge -> 0
            edgeHide -> (screenWidth - half).coerceAtLeast(0)
            else -> (screenWidth - safeBall).coerceAtLeast(0)
        }
        val snappedY = y.coerceIn(0, (screenHeight - safeBall).coerceAtLeast(0))
        return SnapResult(x = snappedX, y = snappedY, hidden = edgeHide)
    }
}
