package com.abyss.tools.core.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/**
 * 背景渲染管线（ARC-013 §5.4 / §5.6 Android 侧薄实现）：
 *
 *  ① 读取：私有缓存文件（首选，`AppearanceImageCache`）→ 内容 URI（兜底，
 *     授权撤销时为 null）；
 *  ② 边界探测 → inSampleSize 降采样（目标宽 = 屏宽 / quality.downscale，
 *     2 的幂；位图内存预算 ≤ 8MB，§5.8）；
 *  ③ 解码（OOM runCatching 兜底）→ EXIF 方向旋转（框架 ExifInterface，
 *     读取失败 fail-open rotation=0）；
 *  ④ getPixels → IntArray → [grayscale]（Mono 档）→ [StackBlurKernel]（纯
 *     Kotlin 两趟滑动窗口）→ 产出 sharp / blurred 两个 ImageBitmap；
 *  ⑤ 任何一步失败 → null（调用方回落纯色背景，ADR-007 fail-closed，
 *     绝不静默当作成功）。
 *
 * 运行期零 GPU pass、零 RenderEffect（ADR-013-B）：模糊是图片一次性
 * 静态预模糊结果缓存，半径变化只在滑杆停止（去抖 120ms）后重算一次。
 */
object AppearancePipeline {

    /** 渲染产物：sharp = 原图层（灰度化后）；blurred = 预模糊层（未启用模糊时 null）。 */
    data class RenderResult(
        val sharp: ImageBitmap,
        val blurred: ImageBitmap?,
    )

    fun render(
        context: Context,
        settings: AppearanceSettings,
        screenW: Int,
        screenH: Int,
    ): RenderResult? {
        val uri = settings.imageUri ?: return null
        val file = resolveSource(context, uri) ?: return null
        // ② 边界探测
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decodeFile(file, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // 未启用磨砂时 sharp 层按**全分辨率**解码（N-WP-004 画质修复：
        // 旧 1/2 降采样在全屏壁纸显示下颗粒感明显；位图内存预算 §5.8
        // 按像素数自然封顶——采样循环已把解码宽压到 ≤ 屏宽）。启用磨砂
        // 时沿用画质档（磨砂美学本就偏软，且预模糊像素数组走 §5.8 预算）。
        val downscale = if (settings.blur.enabled) settings.blur.quality.downscale else 1
        val targetW = (screenW / downscale).coerceAtLeast(64)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW) sample *= 2
        // ③ 解码 + EXIF 旋转（runCatching 兜 OOM）
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = runCatching {
            val raw = decodeFile(file, opts) ?: return null
            val rotation = readRotation(file)
            if (rotation != 0) {
                val m = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                    .also { if (it !== raw) raw.recycle() }
            } else {
                raw
            }
        }.getOrNull() ?: return null
        // ④ 像素处理：灰度（Mono 档强制）→ 静态预模糊
        val w = decoded.width
        val h = decoded.height
        var pixels = IntArray(w * h)
        decoded.getPixels(pixels, 0, w, 0, 0, w, h)
        decoded.recycle()
        if (settings.grayscale) pixels = grayscale(pixels)
        val blurredPixels = if (settings.blur.enabled) {
            try {
                StackBlurKernel.blur(pixels, w, h, settings.blur.radius)
            } catch (e: IllegalArgumentException) {
                // radius 已在读取侧回落合法域，此处为二重防线：拒绝渲染而非崩溃
                null
            }
        } else {
            null
        }
        val sharp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        val blurred = blurredPixels?.let {
            Bitmap.createBitmap(it, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
        return RenderResult(sharp = sharp, blurred = blurred)
    }

    /** 缓存文件优先（渲染不依赖 URI 授权存活）；缓存缺失时从 URI 补拷一次。 */
    private fun resolveSource(context: Context, uri: String): File? {
        AppearanceImageCache.cachedFile(context)?.let { return it }
        if (!uri.startsWith("content://")) return null
        // copyFromUri 自身即 Result（fail-closed），失败回落纯色
        return AppearanceImageCache.copyFromUri(context, android.net.Uri.parse(uri)).getOrNull()
    }

    private fun decodeFile(file: File, opts: BitmapFactory.Options): Bitmap? =
        runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()

    /** EXIF 方向 → 旋转角（读取失败 fail-open 为 0：不旋转也不失败）。 */
    private fun readRotation(file: File): Int = runCatching {
        when (
            ExifInterface(file.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)
}
