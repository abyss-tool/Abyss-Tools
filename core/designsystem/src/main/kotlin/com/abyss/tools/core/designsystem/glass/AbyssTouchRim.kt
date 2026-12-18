package com.abyss.tools.core.designsystem.glass

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 触碰接近度模型（FR-MATERIAL-001，取代 v1 的「发光贴纸」）—— 纯 JVM 契约。
 *
 * v1 在液滴绘制层叠了一层径向光晕 + 侧边短弧光来表达「滑到 tab 图标」：
 * 光心随手指挥动但玻璃曲率不变、本应保清的中心被发光盖住、且光斑与
 * shape SDF 无因果关系 —— 不是 WWDC25 Session 219 描述的「高光响应几何、
 * 材质与运动一体」。本文件不再产生任何 Draw 节点，只输出 0..1 的接近度，
 * 由 [AbyssGlassSurface] 在 effects / highlight 绘制阶段消费，连续调制
 * lens 边缘折射、specular 角与强度、膜浓度（见 GlassMaterialParams.kt）。
 *
 * 图标零位移保持不变：触碰反馈全部发生在玻璃材质层，③ 图标层恒定可见、
 * 零位移；静止时 State 不写 → draw 不失效 → 零常驻 invalidate。
 */

/** 触碰感应半径（单位：tab 个数）：超出即完全无材质响应。 */
internal const val TOUCH_RIM_RANGE = 0.65f

/** 触碰接近度 0..1（纯函数锚点，供 JVM 单测钉死衰减与对称性）。 */
internal fun touchRimIntensity(visualIndex: Float, itemIndex: Int): Float =
    (1f - abs(visualIndex - itemIndex) / TOUCH_RIM_RANGE).coerceIn(0f, 1f)

/**
 * 高光中心相对胶囊中心的横向偏移比例 [-0.45, 0.45]：
 * 液滴已越过图标（delta > 0）→ 图标在左 → 受光偏左缘；反之偏右缘；
 * 停靠态（delta = 0）→ 中心柔和底光。供材质层推导 specular 角偏移。
 */
internal fun touchRimCenterFraction(visualIndex: Float, itemIndex: Int): Float {
    val delta = visualIndex - itemIndex
    return when {
        delta > 0f -> -0.45f
        delta < 0f -> 0.45f
        else -> 0f
    }
}

/**
 * 当前帧的触碰接近度（绘制阶段调用）：连续索引 → 最近 tab → 距离衰减 →
 * 乘用户强度与边缘光总闸。返回值只作为材质参数，不绘制任何像素。
 */
internal fun touchProximityOf(
    visualIndex: Float,
    itemCount: Int,
    strength: Float,
): Float {
    if (itemCount <= 0 || strength <= 0f) return 0f
    val nearest = visualIndex.roundToInt().coerceIn(0, itemCount - 1)
    return touchRimIntensity(visualIndex, nearest) * strength.coerceIn(0f, 1f)
}
