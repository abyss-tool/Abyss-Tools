package com.abyss.tools.feature.statusbar

import android.content.Context
import android.os.Build
import android.view.Surface
import android.view.View
import android.view.WindowManager
import com.abyss.tools.core.statusbar.BarGeometry
import com.abyss.tools.core.statusbar.PlatformFacts
import com.abyss.tools.core.statusbar.RectPx
import com.abyss.tools.core.statusbar.StatusBarContract
import com.abyss.tools.core.statusbar.StatusBarGeometry

/**
 * N-SBAR-002 · 几何探测（Android 侧只做「读平台事实」，裁决在纯 JVM 的
 * [com.abyss.tools.core.statusbar.OverlapResolver]）。
 *
 * 读什么：状态栏高度（`status_bar_height`）、窗口 / 显示宽度、密度、旋转、RTL、
 * `DisplayCutout` 包围矩形。采不到的项一律按「未知」传 null，**不猜尺寸**。
 *
 * 不读屏、不读通知内容、不申请新权限；不使用 `MediaProjection` / 无障碍服务
 * （`N-ACC-001` V4、`SEC-009` 数据最小化）。
 */
internal object StatusBarGeometryProbe {

    private const val FALLBACK_STATUS_BAR_DP = 24f

    /** 状态栏高度：优先平台 `status_bar_height`，取不到按 24 dp（与覆盖层窗口参数同源）。 */
    fun statusBarHeightPx(context: Context): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) {
            context.resources.getDimensionPixelSize(id)
        } else {
            (FALLBACK_STATUS_BAR_DP * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        }
    }

    /**
     * 显示宽度（px）：API 30+ 取最大窗口边界；之前取资源显示度量。
     */
    fun displayWidthPx(context: Context): Int {
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.maximumWindowMetrics.bounds.width()
        } else {
            context.resources.displayMetrics.widthPixels
        }
    }

    fun isRtl(context: Context): Boolean =
        context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

    /**
     * `DisplayCutout` 包围矩形（display 坐标）；API < 28 或读取失败返回 null（未知），
     * 无挖孔返回空表（已知没有）—— 二者语义不同，不可混用。
     */
    fun cutoutRects(context: Context): List<RectPx>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            @Suppress("DEPRECATION")
            val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
            val cutout = display.cutout ?: return emptyList()
            listOf(cutout.boundingRectTop, cutout.boundingRectBottom, cutout.boundingRectLeft, cutout.boundingRectRight)
                .filter { !it.isEmpty }
                .map { RectPx(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
        }.getOrNull()
    }

    fun rotation(context: Context): Int = runCatching {
        @Suppress("DEPRECATION")
        (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
    }.getOrDefault(Surface.ROTATION_0)

    /**
     * 采集平台事实（纯数据）：宽 = 显示宽度，高 = 平台状态栏高度 —— 与覆盖层窗口参数、
     * 功能页校准标尺同一口径。不取覆盖层 View 的实测尺寸：校准在引擎关闭时进行，
     * 两处必须算出同一个指纹，否则用户刚做的校准一挂窗就失效。
     */
    fun facts(context: Context): PlatformFacts {
        val metrics = context.resources.displayMetrics
        val statusBar = statusBarHeightPx(context)
        return PlatformFacts(
            widthPx = displayWidthPx(context).toFloat(),
            heightPx = statusBar.toFloat(),
            statusBarHeightPx = statusBar,
            density = metrics.density,
            rtl = isRtl(context),
            rotation = rotation(context),
            cutout = cutoutRects(context),
        )
    }

    /**
     * 探测并合成几何快照。契约里的校准区一并交给内核比对指纹（不符即作废）。
     * 任何一步抛错 → L3 未知（不猜尺寸），原因进附注。
     */
    fun probe(context: Context, contract: StatusBarContract): StatusBarGeometry {
        val density = runCatching { context.resources.displayMetrics.density }.getOrDefault(0f)
        return try {
            val facts = facts(context)
            BarGeometry.compose(facts, contract.overlap.calibratedZones, contract.tokens.cutout.sidePaddingDp, System.currentTimeMillis())
        } catch (t: Throwable) {
            BarGeometry.unknown(0f, 0f, density, isRtl(context), "状态栏几何探测失败：${t.javaClass.simpleName}", System.currentTimeMillis())
        }
    }
}
