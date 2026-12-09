package com.abyss.tools.feature.wallpaper

import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import com.abyss.tools.core.common.wallpaper.DeviceScreenSpec

/**
 * N-WP-007（第七轮方案 §4.4）· 设备屏幕单一坐标系 —— Compose 侧填充。
 *
 * `LocalConfiguration` 逻辑尺寸 + `WindowInsets` 系统栏实测（px → dp）+
 * 挖孔探测（API < 28 恒 false，rootWindowInsets 组合期可为 null →
 * runCatching 兜底），经 [DeviceScreenSpec.fromBounds] fail-closed 兜底
 * （异常窗口尺寸回落 FALLBACK，预览永不崩溃）。
 *
 * 三面（预览 / 可见 / 采样）在同一个组合树内消费同一实例（FR-001：
 * 同一逻辑坐标系）；旋转 / 折叠 / 分屏时 `LocalConfiguration` 变化
 * 自动重组刷新（remember 键含 configuration）。
 */
@Composable
fun rememberDeviceScreenSpec(): DeviceScreenSpec {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val view = LocalView.current

    return remember(configuration, density, view) {
        // 系统栏实测（px → dp 取整；WindowInsets 未就绪时 getTop 为 0
        // → fromBounds 用默认示意值兜底，不崩溃）。
        val statusBarPx = WindowInsets.statusBars.getTop(density)
        val navBarPx = WindowInsets.navigationBars.getBottom(density)
        val statusBarDp = with(density) { statusBarPx.toDp().value }.toInt().coerceAtLeast(0)
        val navBarDp = with(density) { navBarPx.toDp().value }.toInt().coerceAtLeast(0)
        val hasCutout = if (Build.VERSION.SDK_INT >= 28) {
            // rootWindowInsets 组合期可为 null（未 attach）→ 兜底 false（不冒充）
            runCatching { view.rootWindowInsets?.displayCutout != null }.getOrDefault(false)
        } else {
            false
        }
        DeviceScreenSpec.fromBounds(
            logicalW = configuration.screenWidthDp,
            logicalH = configuration.screenHeightDp,
            statusBarDp = statusBarDp,
            navBarDp = navBarDp,
            hasCutout = hasCutout,
        )
    }
}
