package com.abyss.tools.core.wallpaperbridge

/**
 * LG-WP-001 · 透传纱罩（纯 JVM 契约）：T0 透传态下盖在系统壁纸之上的
 * 可读性纱罩 —— 页面内容直接压在任意壁纸上（深色主题 + 亮壁纸、或反之）
 * 时文字与壁纸同色不可读；纱罩把「壁纸与界面之间」的对比度拉回来。
 *
 *  - 强度默认 0 = 壁纸本色直出（N-WP-008「零底色零纱罩」现状零回归）；
 *  - 明暗口径与 [wallpaperScrimIsDark] 同源（判定由调用方传入，本层不重复算）：
 *    壁纸偏暗 → 黑纱；壁纸偏亮 → 白纱（[whiteForLight] 关闭时一律黑纱）；
 *  - 纱罩画在壁纸镜像之上、内容与各玻璃采样面之下 —— 屏幕所见与玻璃
 *    折射是同一画面（渲染纪律见 AbyssRoot 采样源 Box）。
 */
object PassthroughVeilPolicy {
    /** 强度上限：0.6 已足以在最繁忙壁纸上读清正文，更高即盖住壁纸本体。 */
    const val STRENGTH_MAX = 0.6f

    /** 默认强度：0（现状零回归，由用户按需调高）。 */
    const val STRENGTH_DEFAULT = 0f

    /** 「亮壁纸用白纱」默认开（与 T1 语义层的亮壁纸白纱口径同向）。 */
    const val WHITE_FOR_LIGHT_DEFAULT = true
}

/** 一次裁决出的纱罩：[light] = 白纱 / 黑纱，[alpha] = 不透明度（0 = 不画）。 */
data class PassthroughVeil(val light: Boolean, val alpha: Float) {
    val isActive: Boolean get() = alpha > 0f

    companion object {
        val None = PassthroughVeil(light = false, alpha = 0f)
    }
}

/**
 * 纱罩裁决：强度越界实夹；强度 0 → [PassthroughVeil.None]。
 * [wallpaperDark] = 当前壁纸明暗判定（`wallpaperScrimIsDark(theme, darkTheme)`）。
 */
fun resolvePassthroughVeil(
    strength: Float,
    whiteForLight: Boolean,
    wallpaperDark: Boolean,
): PassthroughVeil {
    val alpha = strength.takeIf { it.isFinite() }?.coerceIn(0f, PassthroughVeilPolicy.STRENGTH_MAX) ?: 0f
    if (alpha <= 0f) return PassthroughVeil.None
    return PassthroughVeil(light = whiteForLight && !wallpaperDark, alpha = alpha)
}

/**
 * 系统栏图标裁决（透传态）：壁纸偏暗 → 浅色图标；壁纸偏亮 → 深色图标。
 * 非透传态返回 null = 交给主题底色自动判定（AbyssTheme 既有口径不变）。
 */
fun resolvePassthroughDarkIcons(transparencyLive: Boolean, wallpaperDark: Boolean): Boolean? =
    if (transparencyLive) !wallpaperDark else null
