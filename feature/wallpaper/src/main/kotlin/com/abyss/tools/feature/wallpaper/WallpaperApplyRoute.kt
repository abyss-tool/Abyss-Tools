package com.abyss.tools.feature.wallpaper

/**
 * N-WP-001 · 「设为动态壁纸」三级兼容链决策（纯 JVM，零 android 依赖，可单测）。
 *
 * 根因（R-02）：原实现只依赖 `ACTION_CHANGE_LIVE_WALLPAPER` →
 * `ACTION_LIVE_WALLPAPER_CHOOSER` 两级 Intent，且只捕获
 * `ActivityNotFoundException`。现代 OEM ROM（HyperOS / ColorOS / OriginOS
 * 等）普遍两者皆无处理器 —— 降级链双双落空后用户只剩一条错误反馈，
 * 无从设起。
 *
 * 修复（对齐 Muzei —— Google 官方动态壁纸应用 `muzei/muzei`
 * `IntroFragment` 的权威实践，并补一级兜底）按 [wallpaperApplyChain]
 * 顺序逐级尝试，任何一级成功即止：
 *  - L1 · [CONFIRM_PAGE]：`ACTION_CHANGE_LIVE_WALLPAPER` + 组件 extra
 *    直达 AOSP Settings 的「设置此动态壁纸」确认页（与 Muzei 首选
 *    完全一致）；
 *  - L2 · [LIVE_CHOOSER]：`ACTION_LIVE_WALLPAPER_CHOOSER` 动态壁纸
 *    选择器（与 Muzei 降级一致）；
 *  - L3 · [SYSTEM_SETTINGS]：`android.settings.WALLPAPER_SETTINGS`
 *    系统壁纸设置页 —— 各 ROM 均有处理器，作为最终兜底（用户在列表
 *    中手动选择深渊动态壁纸；配合 R-01 的 exported 修复，列表里能看
 *    到）。比 Muzei 的 toast 终态更推进一步。
 *
 * 注：`WallpaperManager.setWallpaperComponent` 是 @SystemApi（需
 * signature 级 `SET_WALLPAPER_COMPONENT` 权限，公开 SDK 无此方法，
 * Muzei 亦不用反射碰它）—— 第三方无直设路径，Intent 链是官方唯一
 * 通道。
 */
enum class WallpaperApplyRoute {
    /** AOSP 系统确认页（带组件 extra 直达）。 */
    CONFIRM_PAGE,

    /** 动态壁纸选择器。 */
    LIVE_CHOOSER,

    /** 系统壁纸设置页（最终兜底，action 字符串直发）。 */
    SYSTEM_SETTINGS,
}

/** 降级链（顺序即尝试顺序；全版本一致 —— 与 API 档位无关）。 */
fun wallpaperApplyChain(): List<WallpaperApplyRoute> = listOf(
    WallpaperApplyRoute.CONFIRM_PAGE,
    WallpaperApplyRoute.LIVE_CHOOSER,
    WallpaperApplyRoute.SYSTEM_SETTINGS,
)

/**
 * `Settings.ACTION_WALLPAPER_SETTINGS` 的 action 值。该常量已从公开
 * SDK 移除，但 action 字符串本身仍被各 ROM 的系统设置处理 —— 直发
 * 字面量是兼容全版本的稳妥形态。
 */
const val ACTION_WALLPAPER_SETTINGS = "android.settings.WALLPAPER_SETTINGS"
