package com.abyss.tools.feature.imagelab

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Android 侧图片 IO（Bitmap / BitmapFactory / ExifInterface / FileProvider 全落
 * 在这里，页面层零位图细节）。
 *
 * 内存纪律（规格 `N-IMG-001` §8）：
 *  - 预览解码：先读边界再按 [ImageOpsPlanner.previewSampleSize] 降采样，预览
 *    位图长边不超过 2048（约 16MB）；
 *  - 导出解码：按目标档位取「解码后不放大」的最大 2 的幂分母；原图档位按
 *    原分辨率解码，超大图可能内存不足 —— 捕获 OutOfMemoryError 转人话错误，
 *    页面提示降低档位，绝不崩溃；
 *  - 管线中间位图用完即回收，峰值不超过「解码位图 + 一张同尺寸变换结果」；
 *  - 导出先裁剪后转正：旋转 90° / 270° 的照片只对裁剪区域做旋转拷贝。
 *
 * 方向纪律：BitmapFactory 不应用 EXIF 方向，解码结果是原始像素坐标；页面
 * 显示与裁剪框使用正立坐标。预览在转正后的位图上裁剪，导出在原始坐标上
 * 裁剪再转正 —— 两条路径共用同一个归一化裁剪框与同一套方向数学
 * （[Orientations]），结果一致。
 */
object ImageLabIo {

    /** 导出分享走统一 FileProvider（authority 与 app 清单登记一致）。 */
    private const val FILE_PROVIDER_AUTHORITY: String = "com.abyss.tools.fileprovider"
    private const val SOURCE_DIR: String = "imagelab/source"
    private const val SHARE_DIR: String = "imagelab/share"

    /** 选图后的源文件副本与探测信息。副本只在页面存活期间保留。 */
    class Source(val file: File, val info: SourceInfo)

    data class SourceInfo(
        val displayName: String,
        val byteSize: Long,
        val rawSize: PixelSize,
        val orientation: ExifOrientation,
        val exif: Map<String, String>,
    ) {
        /** 用户看到的正立尺寸。 */
        val uprightSize: PixelSize get() = Orientations.uprightSize(rawSize, orientation)
    }

    data class ExportResult(
        val file: File,
        val format: ImageFormat,
        val size: PixelSize,
        val byteSize: Long,
        val metadata: MetadataOutcome,
    )

    /** 导出文件的元数据处置结果（如实上报，不假装保留成功）。 */
    sealed interface MetadataOutcome {
        /** 已去除：导出文件不含任何元数据，[removed] 为原图携带的项数。 */
        data class Stripped(val removed: Int) : MetadataOutcome

        /** 已保留：写回后读回确认 [count] 项。 */
        data class Preserved(val count: Int) : MetadataOutcome

        /** 源图没有可保留的元数据。 */
        data object NothingToPreserve : MetadataOutcome

        /** 写回失败：导出文件不含元数据，[reason] 为原因。 */
        data class PreserveFailed(val reason: String) : MetadataOutcome
    }

    /** 无法解码的图片（损坏或格式不支持）。 */
    class BadImageException(message: String) : IOException(message)

    /** WebP 无损编码器自 Android 11 起提供。 */
    val supportsLosslessWebp: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    // ── 选图与探测 ─────────────────────────────────────────────────────

    /**
     * 导入源图：复制到缓存目录（后续边界读取 / EXIF / 解码都走本地文件，
     * 不反复穿透 ContentProvider），再探测尺寸与 EXIF。
     * 非图片或损坏文件以 [BadImageException] 拒绝，临时文件一并清理。
     */
    fun importSource(context: Context, uri: Uri): Result<Source> = runCatching {
        val resolver = context.contentResolver
        val directory = File(context.cacheDir, SOURCE_DIR)
        if (!directory.exists() && !directory.mkdirs()) throw IOException("无法创建图片缓存目录")
        val file = File(directory, "src-${System.nanoTime()}")
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("无法打开所选图片")
            input.use { stream -> FileOutputStream(file).use { stream.copyTo(it) } }
            Source(file = file, info = probe(file, displayName(resolver, uri)))
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
    }

    /** 释放源图缓存副本。 */
    fun release(source: Source) {
        source.file.delete()
    }

    /** 清理过期缓存（源图副本与导出文件），异常进程留下的残留不会无限堆积。 */
    fun pruneCache(context: Context, maxAgeMs: Long = CACHE_MAX_AGE_MS) {
        listOf(SOURCE_DIR, SHARE_DIR).forEach { name ->
            val now = System.currentTimeMillis()
            File(context.cacheDir, name).listFiles()?.forEach { file ->
                if (now - file.lastModified() > maxAgeMs) file.delete()
            }
        }
    }

    /** 预览源位图（原始像素方向）：按长边上限降采样解码。 */
    fun decodePreview(source: Source): Bitmap = decodeFile(
        source.file,
        ImageOpsPlanner.previewSampleSize(source.info.rawSize.longEdge),
    ) ?: throw BadImageException("图片解码失败，文件可能已损坏或格式不受支持")

    // ── 像素管线 ───────────────────────────────────────────────────────

    /**
     * 把位图转正。返回 null 表示无需变换（方向正常或位图已转正）。
     */
    fun orient(raw: Bitmap, orientation: ExifOrientation): Bitmap? {
        if (orientation == ExifOrientation.NORMAL) return null
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, orientationMatrix(orientation), true)
    }

    /**
     * 预览渲染：输入为已转正的预览源位图，按 [plan] 裁剪并缩到不超过导出
     * 目标尺寸（预览永不放大）。返回的位图可能是输入本身（未裁剪且无需缩放），
     * 调用方不得回收入参。
     */
    fun renderPreview(uprightSource: Bitmap, plan: ImagePlan, target: PixelSize): Bitmap {
        val sourceSize = PixelSize(uprightSource.width, uprightSource.height)
        val spec = plan.crop
        val rect = if (spec == null || spec.preset == CropPreset.NONE) {
            null
        } else {
            ImageOpsPlanner.cropRectPixels(spec.rect, sourceSize)
        }
        val cropped = if (rect == null || rect.covers(sourceSize)) uprightSource else Bitmap.createBitmap(
            uprightSource,
            rect.left,
            rect.top,
            rect.width,
            rect.height,
        )
        val scaled = scaleTo(cropped, target, allowUpscale = false)
        if (scaled == null) return cropped
        if (cropped !== uprightSource) cropped.recycle()
        return scaled
    }

    /** 按当前格式与质量把位图编码到计数流，返回编码字节数（体积估算依据）。 */
    fun measureEncodedBytes(bitmap: Bitmap, format: ImageFormat, quality: Int): Long {
        val counter = CountingOutputStream()
        if (!bitmap.compress(compressFormat(format), ImageFormat.clampQuality(quality), counter)) {
            throw IOException("图片编码失败：${format.label}")
        }
        return counter.count
    }

    /**
     * 导出：解码 → 裁剪 → 转正 → 缩放到精确目标尺寸 → 编码写文件 → 按开关
     * 去除或写回元数据。失败时返回 Result.failure（含 OutOfMemoryError 的
     * 人话），不留半成品文件。
     */
    fun export(context: Context, source: Source, plan: ImagePlan): Result<ExportResult> = runCatching {
        val info = source.info
        val target = ImageOpsPlanner.targetSize(info.uprightSize, plan.crop, plan.scale)
        val decoded = decodeFile(source.file, exportSample(plan, info, target))
            ?: throw BadImageException("图片解码失败，文件可能已损坏或格式不受支持")
        var cropped: Bitmap = decoded
        var oriented: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            cropped = cropDecoded(decoded, plan.crop, info.orientation) ?: decoded
            oriented = orient(cropped, info.orientation)
            val staged = oriented ?: cropped
            scaled = scaleTo(staged, target, allowUpscale = true)
            val output = scaled ?: staged
            val file = writeEncoded(context, output, plan)
            val metadata = if (plan.stripExif) {
                MetadataOutcome.Stripped(removed = info.exif.size)
            } else {
                preserveExif(file, info.exif)
            }
            ExportResult(
                file = file,
                format = plan.format,
                size = PixelSize(output.width, output.height),
                byteSize = file.length(),
                metadata = metadata,
            )
        } finally {
            scaled?.recycle()
            oriented?.recycle()
            if (cropped !== decoded) cropped.recycle()
            decoded.recycle()
        }
    }

    /** ACTION_SEND 分享导出文件（MIME + EXTRA_STREAM + ClipData + 读权限授权）。 */
    fun share(context: Context, result: ExportResult): Result<Unit> = runCatching {
        val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, result.file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = result.format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "imagelab", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "分享图片"))
    }

    /** 失败原因转人话（内存不足 / 坏图 / 权限被拒分别给出下一步）。 */
    fun describeFailure(failure: Throwable): String = when (failure) {
        is OutOfMemoryError -> "内存不足，图片过大，请降低缩放档位（如 1920）后重试"
        is BadImageException -> failure.message ?: "无法解码该图片"
        is SecurityException -> "系统拒绝读取所选图片，请重新选择"
        is UnsupportedOperationException -> failure.message ?: "当前系统不支持该操作"
        else -> failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName
    }

    // ── 内部 ───────────────────────────────────────────────────────────

    private const val CACHE_MAX_AGE_MS: Long = 60L * 60L * 1000L

    private fun probe(file: File, displayName: String): SourceInfo {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw BadImageException("无法识别图片尺寸，文件可能已损坏或格式不受支持")
        }
        val tags = FileInputStream(file).use { readExif(it) }
        val orientation = ExifOrientation.fromCode(tags[ExifTags.ORIENTATION]?.trim()?.toIntOrNull() ?: ExifOrientation.NORMAL.code)
        return SourceInfo(
            displayName = displayName,
            byteSize = file.length(),
            rawSize = PixelSize(bounds.outWidth, bounds.outHeight),
            orientation = orientation,
            exif = tags,
        )
    }

    /** 整表读取：只登记平台给出非空值的标签（计数即真实携带的元数据项数）。 */
    private fun readExif(stream: InputStream): Map<String, String> {
        val exif = ExifInterface(stream)
        val tags = LinkedHashMap<String, String>()
        ExifTags.ALL.forEach { tag -> exif.getAttribute(tag)?.let { tags[tag] = it } }
        return tags
    }

    private fun displayName(resolver: android.content.ContentResolver, uri: Uri): String {
        // 显示名只用于页面展示：读取失败退回 URI 末段，不影响任何处理结果。
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (failure: RuntimeException) {
            null
        }
        return name?.trim()?.takeIf { it.isNotEmpty() } ?: uri.lastPathSegment ?: "图片"
    }

    private fun decodeFile(file: File, sample: Int): Bitmap? = BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        },
    )

    /** 原图档位按原分辨率解码；其余档位取「解码后不放大」的最大 2 的幂分母。 */
    private fun exportSample(plan: ImagePlan, info: SourceInfo, target: PixelSize): Int {
        val tier = (plan.scale as? ScaleMode.Tier)?.tier
        if (tier == LongEdgeTier.ORIGINAL) return 1
        val cropLongEdge = ImageOpsPlanner.cropBaseSize(info.uprightSize, plan.crop).longEdge
        return ImageOpsPlanner.exportSampleSize(cropLongEdge, target.longEdge)
    }

    /** 在解码位图（原始像素坐标）上裁剪：正立裁剪框经方向映射换算到原始坐标。 */
    private fun cropDecoded(decoded: Bitmap, crop: CropSpec?, orientation: ExifOrientation): Bitmap? {
        if (crop == null || crop.preset == CropPreset.NONE) return null
        val decodedSize = PixelSize(decoded.width, decoded.height)
        val uprightRect = ImageOpsPlanner.cropRectPixels(crop.rect, Orientations.uprightSize(decodedSize, orientation))
        val rawRect = Orientations.toRawRect(uprightRect, decodedSize, orientation)
        if (rawRect.covers(decodedSize)) return null
        return Bitmap.createBitmap(decoded, rawRect.left, rawRect.top, rawRect.width, rawRect.height)
    }

    private fun scaleTo(source: Bitmap, target: PixelSize, allowUpscale: Boolean): Bitmap? {
        if (source.width == target.width && source.height == target.height) return null
        if (!allowUpscale && (source.width <= target.width || source.height <= target.height)) return null
        return Bitmap.createScaledBitmap(source, target.width, target.height, true)
    }

    private fun orientationMatrix(orientation: ExifOrientation): Matrix = Matrix().apply {
        when (orientation) {
            ExifOrientation.NORMAL -> Unit
            ExifOrientation.FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifOrientation.ROTATE_180 -> setRotate(180f)
            ExifOrientation.FLIP_VERTICAL -> setScale(1f, -1f)
            ExifOrientation.TRANSPOSE -> {
                setRotate(90f)
                postScale(-1f, 1f)
            }
            ExifOrientation.ROTATE_90 -> setRotate(90f)
            ExifOrientation.TRANSVERSE -> {
                setRotate(-90f)
                postScale(-1f, 1f)
            }
            ExifOrientation.ROTATE_270 -> setRotate(-90f)
        }
    }

    // WEBP 在 API 30 起改名 WEBP_LOSSY，旧名在全部版本上都表示有损编码，是
    // 唯一能同时覆盖 API 26~29 的有损 WebP 入口（新名在旧系统上不存在）。
    @Suppress("DEPRECATION")
    private fun compressFormat(format: ImageFormat): Bitmap.CompressFormat = when (format) {
        ImageFormat.JPEG -> Bitmap.CompressFormat.JPEG
        ImageFormat.PNG -> Bitmap.CompressFormat.PNG
        ImageFormat.WEBP_LOSSY -> Bitmap.CompressFormat.WEBP
        ImageFormat.WEBP_LOSSLESS ->
            if (supportsLosslessWebp) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else {
                throw UnsupportedOperationException("WebP 无损编码需要 Android 11 及以上系统")
            }
    }

    private fun writeEncoded(context: Context, bitmap: Bitmap, plan: ImagePlan): File {
        val directory = File(context.cacheDir, SHARE_DIR)
        if (!directory.exists() && !directory.mkdirs()) throw IOException("无法创建导出缓存目录")
        pruneCache(context)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val suffix = (System.nanoTime() and 0xFFFF).toString(16)
        val file = File(directory, "abyss-image-$stamp-$suffix.${plan.format.extension}")
        try {
            FileOutputStream(file).use { stream ->
                if (!bitmap.compress(compressFormat(plan.format), ImageFormat.clampQuality(plan.quality), stream)) {
                    throw IOException("图片编码失败：${plan.format.label}")
                }
            }
        } catch (failure: Throwable) {
            file.delete()
            throw failure
        }
        return file
    }

    /**
     * 把原图元数据写回导出文件，并读回确认。写回后再打开文件逐项比对，
     * 一项都读不回来即判失败 —— 系统不支持该格式写元数据时不假装保留成功。
     */
    private fun preserveExif(file: File, tags: Map<String, String>): MetadataOutcome {
        val keep = ExifSummary.preservable(tags)
        if (keep.isEmpty()) return MetadataOutcome.NothingToPreserve
        return try {
            val writer = ExifInterface(file.absolutePath)
            keep.forEach { (tag, value) -> writer.setAttribute(tag, value) }
            writer.saveAttributes()
            val readBack = ExifInterface(file.absolutePath)
            val confirmed = keep.count { (tag, value) -> readBack.getAttribute(tag) == value }
            if (confirmed == 0) {
                MetadataOutcome.PreserveFailed(reason = "系统未写入任何元数据")
            } else {
                MetadataOutcome.Preserved(count = confirmed)
            }
        } catch (failure: Exception) {
            MetadataOutcome.PreserveFailed(reason = failure.message ?: failure.javaClass.simpleName)
        }
    }

    /** 只计字节不落盘的输出流（体积估算用）。 */
    private class CountingOutputStream : OutputStream() {
        var count: Long = 0L

        override fun write(oneByte: Int) {
            count += 1L
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            count += length.toLong()
        }
    }
}
