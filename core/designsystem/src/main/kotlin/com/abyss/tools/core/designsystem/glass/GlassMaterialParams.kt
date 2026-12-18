package com.abyss.tools.core.designsystem.glass

/**
 * 液态玻璃材质参数模型（FR-MATERIAL-001）—— 纯 JVM 契约，可单测。
 *
 * 依据调研结论：Apple 只公开材质行为（实时折射 / 高光响应几何与光源 /
 * 阴影感知背后内容 / 视觉与运动一体），从未公开折射率、spring 阻尼或
 * 模糊 sigma 常数。因此这里的全部系数是「Abyss 工程起始值」，供设置页
 * 与真机调参，不宣称还原 iOS 数值。
 *
 * 设计约束（把"发光贴纸"改回材质）：
 *  - press / touch 只调制 lens 边缘位移、specular 角与强度、tint 浓度；
 *  - blur 半径不随动画变化（一次录制、一次模糊，避免每帧重建 RenderEffect）；
 *  - 长按演化 shape 本身（圆角），不再用 graphicsLayer 横向拉伸 Box；
 *  - 采样源不可得时进 SEMANTIC_PROXY，只保留 tint + 描边 + 方向高光。
 */

/** 采样源保真档：LIVE = 有真实可录制内容；SEMANTIC_PROXY = 只有语义色代理层。 */
enum class GlassSampleFidelity { LIVE, SEMANTIC_PROXY }

/** press → lens 边缘折射增益（1f 基准；触碰接近时叠加局部增强）。 */
internal fun lensPressGain(press: Float, touchProximity: Float): Float =
    1f + press.coerceIn(0f, 1f) * 0.55f + touchProximity.coerceIn(0f, 1f) * 0.20f

/** press / 触碰 → specular 高光增益（连续无跳变；上限 1.55 防过曝）。 */
internal fun highlightPressGain(press: Float, touchProximity: Float): Float =
    (1f + press.coerceIn(0f, 1f) * 0.35f + touchProximity.coerceIn(0f, 1f) * 0.20f)
        .coerceAtMost(1.55f)

/** 受光角随按压与触碰连续偏移（度）；与 GLASS_LIGHT_ANGLE_DEG 同源。 */
internal fun highlightAngle(press: Float, touchProximity: Float): Float =
    GLASS_LIGHT_ANGLE_DEG + press.coerceIn(0f, 1f) * 18f + touchProximity.coerceIn(0f, 1f) * 6f

/** 长按 → 液滴圆角百分比（50 = 胶囊；长按向更圆润的厚液滴演化）。 */
internal fun dropletCornerPercent(held: Float, amplitude: Float): Int {
    val evolve = held.coerceIn(0f, 1f) * amplitude.coerceIn(0f, 0.25f) * 100f
    return (50f - evolve * 0.72f).toInt().coerceIn(34, 50)
}

/** 采样档是否允许真实 lens 折射（代理层只有纯色，折射只会放大黑边）。 */
internal fun lensAllowed(fidelity: GlassSampleFidelity): Boolean =
    fidelity == GlassSampleFidelity.LIVE
