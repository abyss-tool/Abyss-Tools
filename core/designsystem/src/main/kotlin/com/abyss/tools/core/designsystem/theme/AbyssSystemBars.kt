package com.abyss.tools.core.designsystem.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * 按当前实际背景亮度同步系统栏图标明暗。只改图标外观，不改系统栏颜色。
 *
 * 需求背景：应用支持固定的深/浅色主题，HUD 又会在 AbyssTheme 内侧派生
 * 一层近黑色板；若系统处于浅色模式，`enableEdgeToEdge` 的默认 auto 策略
 * 可能保留深色状态栏图标，叠加 HUD 黑底后不可见。
 *
 * fail-open：非 Activity / 预览 / 系统控制器不可用时直接跳过，不能成为
 * 新的崩溃源。
 */
@Composable
internal fun AbyssSystemBarIcons(background: Color, darkIconsOverride: Boolean? = null) {
    val view = LocalView.current
    if (view.isInEditMode) return
    // true = 深色图标（适用于浅背景）；false = 浅色图标（适用于深背景）。
    // LG-WP-001：显式覆盖优先（透传态随壁纸明暗）；null = 按背景亮度自动。
    val darkIcons = darkIconsOverride ?: (background.luminance() >= 0.5f)
    SideEffect {
        runCatching {
            val activity = view.context.findActivity()
            if (activity != null) {
                WindowCompat.getInsetsController(activity.window, view).apply {
                    isAppearanceLightStatusBars = darkIcons
                    isAppearanceLightNavigationBars = darkIcons
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
