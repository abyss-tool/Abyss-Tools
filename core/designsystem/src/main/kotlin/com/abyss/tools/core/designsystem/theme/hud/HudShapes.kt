package com.abyss.tools.core.designsystem.theme.hud

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * N-UI-008 §3.2 · 深渊 HUD 形状令牌（独立令牌表，**不注册进** M3
 * `MaterialTheme.shapes` —— 既有 M3 圆角阶梯一个值都不改）。
 *
 * 分工规则（§3.2 裁决，刻意混用而非没做完）：
 *  - **切角**（本表）：仪表 / 控制 / 卡片 / 底栏 —— HUD 结构语汇；
 *  - **M3 圆角**（既有阶梯）：输入 / 表单 / 弹窗（ModalBottomSheet /
 *    SegmentedButton / TimePicker）—— 组件契约零改动。
 *  - 六边形仅用于少量高频控件，不铺满全屏（M2 组件批次消费）。
 */
object HudShapes {
    /** `cutSmall` 6dp —— 小控件 / 芯片级切角。 */
    val CutSmall: Dp = 6.dp

    /** `cutMedium` 12dp —— 卡面 / 底栏切角。 */
    val CutMedium: Dp = 12.dp

    /** `cutLarge` 20dp —— hero 面板切角。 */
    val CutLarge: Dp = 20.dp

    /** 小控件切角形状工厂（flat-top 45° 切角族）。 */
    fun cutSmallShape(): CutCornerShape = CutCornerShape(CutSmall)

    /** 卡面 / 底栏切角形状工厂。 */
    fun cutMediumShape(): CutCornerShape = CutCornerShape(CutMedium)

    /** hero 面板切角形状工厂。 */
    fun cutLargeShape(): CutCornerShape = CutCornerShape(CutLarge)

    /**
     * 六边形顶点（纯函数，JVM 单测锚点；`HudGlassBottomBar` 等绘制层
     * 自行把顶点喂给 `Path`，本层不持有 android.graphics 依赖）。
     *
     * @param center 六边形外接圆心
     * @param radius 外接圆半径（顶点距圆心距离）
     * @param startAngleDeg 首顶点角度（0° = 正右，逆时针）
     */
    fun hexagonVertices(
        center: Offset,
        radius: Float,
        startAngleDeg: Float = 0f,
    ): List<Offset> = (0 until 6).map { i ->
        val angle = Math.toRadians((startAngleDeg + i * 60f).toDouble())
        Offset(
            x = center.x + radius * cos(angle).toFloat(),
            y = center.y + radius * sin(angle).toFloat(),
        )
    }
}
