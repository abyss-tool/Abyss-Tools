package com.abyss.tools.feature.imagelab

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ── 基础几何类型（纯 JVM）────────────────────────────────────────────────────

/** 像素尺寸（宽 × 高，单位 px）。非正尺寸在构造处即拒绝（fail-closed）。 */
data class PixelSize(val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0) { "尺寸必须为正：${width}×${height}" }
    }

    val longEdge: Int get() = max(width, height)
    val pixels: Long get() = width.toLong() * height.toLong()
}

/** 像素矩形（右 / 下边界为开区间，单位 px）。 */
data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val size: PixelSize get() = PixelSize(width, height)

    /** 是否覆盖整幅 [size]（整幅裁剪等价于不裁剪，调用方据此跳过拷贝）。 */
    fun covers(size: PixelSize): Boolean =
        left == 0 && top == 0 && right == size.width && bottom == size.height
}

/** 归一化裁剪框（正立显示坐标，四边取值 0~1）。 */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    companion object {
        /** 整幅图。 */
        val FULL: CropRect = CropRect(0f, 0f, 1f, 1f)
    }
}

/**
 * EXIF 方向码（Orientation 标签 1~8）。值与 `android.media.ExifInterface` 的
 * `ORIENTATION_*` 常量同义；本枚举让方向数学留在纯 JVM 层可单测。
 */
enum class ExifOrientation(val code: Int, val swapsAxes: Boolean) {
    NORMAL(1, false),
    FLIP_HORIZONTAL(2, false),
    ROTATE_180(3, false),
    FLIP_VERTICAL(4, false),
    TRANSPOSE(5, true),
    ROTATE_90(6, true),
    TRANSVERSE(7, true),
    ROTATE_270(8, true),
    ;

    companion object {
        /**
         * 未登记的方向码（0 / 越界）按正常处理 —— 不猜旋转量，像素原样保留：
         * 猜错的旋转会把整张图放倒，而原样保留最坏只是方向沿用文件自身。
         */
        fun fromCode(code: Int): ExifOrientation = entries.firstOrNull { it.code == code } ?: NORMAL
    }
}

/**
 * 方向变换数学（纯 JVM）：EXIF 方向把「原始像素坐标」与「正立显示坐标」分成
 * 两套，裁剪框定义在正立坐标，而解码得到的位图是原始坐标。
 *
 * 坐标约定：连续坐标（边界可取到宽 / 高），原点在左上；[toRawPoint] 与
 * [toUprightPoint] 互为逆映射（单测逐方向验证）。
 */
object Orientations {

    /** 位图转正后的显示尺寸：5~8 需要交换宽高。 */
    fun uprightSize(raw: PixelSize, orientation: ExifOrientation): PixelSize =
        if (orientation.swapsAxes) PixelSize(raw.height, raw.width) else raw

    /** 正立坐标点 → 原始像素坐标。 */
    fun toRawPoint(u: Float, v: Float, raw: PixelSize, orientation: ExifOrientation): Pair<Float, Float> {
        val w = raw.width.toFloat()
        val h = raw.height.toFloat()
        return when (orientation) {
            ExifOrientation.NORMAL -> u to v
            ExifOrientation.FLIP_HORIZONTAL -> (w - u) to v
            ExifOrientation.ROTATE_180 -> (w - u) to (h - v)
            ExifOrientation.FLIP_VERTICAL -> u to (h - v)
            ExifOrientation.TRANSPOSE -> v to u
            ExifOrientation.ROTATE_90 -> v to (h - u)
            ExifOrientation.TRANSVERSE -> (w - v) to (h - u)
            ExifOrientation.ROTATE_270 -> (w - v) to u
        }
    }

    /** 原始像素坐标点 → 正立坐标点（[toRawPoint] 的逆映射）。 */
    fun toUprightPoint(x: Float, y: Float, raw: PixelSize, orientation: ExifOrientation): Pair<Float, Float> {
        val w = raw.width.toFloat()
        val h = raw.height.toFloat()
        return when (orientation) {
            ExifOrientation.NORMAL -> x to y
            ExifOrientation.FLIP_HORIZONTAL -> (w - x) to y
            ExifOrientation.ROTATE_180 -> (w - x) to (h - y)
            ExifOrientation.FLIP_VERTICAL -> x to (h - y)
            ExifOrientation.TRANSPOSE -> y to x
            ExifOrientation.ROTATE_90 -> (h - y) to x
            ExifOrientation.TRANSVERSE -> (h - y) to (w - x)
            ExifOrientation.ROTATE_270 -> y to (w - x)
        }
    }

    /**
     * 正立像素矩形 → 原始像素坐标包围盒（四角映射后取外接矩形）。
     * 八种方向都是轴对齐的翻折 / 旋转，矩形的像仍是矩形，外接盒即精确结果；
     * floor / ceil 只吸收浮点噪声（整像素输入下是恒等）。
     */
    fun toRawRect(upright: PixelRect, raw: PixelSize, orientation: ExifOrientation): PixelRect {
        val corners = listOf(
            upright.left.toFloat() to upright.top.toFloat(),
            upright.right.toFloat() to upright.top.toFloat(),
            upright.left.toFloat() to upright.bottom.toFloat(),
            upright.right.toFloat() to upright.bottom.toFloat(),
        ).map { (u, v) -> toRawPoint(u, v, raw, orientation) }
        val xs = corners.map { it.first }
        val ys = corners.map { it.second }
        return PixelRect(
            left = floor(xs.min()).toInt(),
            top = floor(ys.min()).toInt(),
            right = ceil(xs.max()).toInt(),
            bottom = ceil(ys.max()).toInt(),
        )
    }
}

// ── 处理参数模型（纯 JVM）────────────────────────────────────────────────────

/** 长边像素档位。[ORIGINAL] 表示不缩放（按裁剪区域的原分辨率输出）。 */
enum class LongEdgeTier(val longEdge: Int, val label: String) {
    EDGE_720(720, "720"),
    EDGE_1080(1080, "1080"),
    EDGE_1920(1920, "1920"),
    ORIGINAL(Int.MAX_VALUE, "原图"),
    ;
}

/** 缩放方式：长边档位或百分比。 */
sealed interface ScaleMode {
    data class Tier(val tier: LongEdgeTier) : ScaleMode

    data class Percent(val percent: Int) : ScaleMode

    companion object {
        /** 默认不缩放。 */
        val ORIGINAL: ScaleMode = Tier(LongEdgeTier.ORIGINAL)

        /** 百分比构造入口：越界值收进 1~100。 */
        fun percent(rawPercent: Int): ScaleMode = Percent(rawPercent.coerceIn(1, 100))
    }
}

/**
 * 裁剪预设。[NONE] 不裁剪；[FREE] 自由比例；其余为锁定比例 —— 竖图上自动
 * 取转置比例（4:3 → 3:4），避免竖图被裁成一条横带。
 */
enum class CropPreset(val label: String, val ratioWidth: Int, val ratioHeight: Int) {
    NONE("不裁剪", 0, 0),
    FREE("自由", 0, 0),
    SQUARE("1:1", 1, 1),
    RATIO_4_3("4:3", 4, 3),
    RATIO_16_9("16:9", 16, 9),
    ;

    /** true = 宽高比锁定（拖动角柄时保持比例）。 */
    val isRatioLocked: Boolean get() = ratioWidth > 0
}

/** 一次裁剪：预设 + 当前归一化裁剪框。 */
data class CropSpec(val preset: CropPreset, val rect: CropRect)

/** 整条处理管线的参数（页面状态的单一事实源）。 */
data class ImagePlan(
    val scale: ScaleMode = ScaleMode.ORIGINAL,
    val format: ImageFormat = ImageFormat.JPEG,
    val quality: Int = ImageFormat.DEFAULT_QUALITY,
    /** null = 不裁剪。 */
    val crop: CropSpec? = null,
    /** true = 导出文件不含任何元数据（重编码后不再写回）。 */
    val stripExif: Boolean = true,
)

// ── 编排内核 ─────────────────────────────────────────────────────────────────

/**
 * 图像处理编排（纯 JVM）：降采样分母、目标尺寸换算、档位钳位、裁剪框换算。
 * 位图对象不进本对象 —— 这里只做整数 / 浮点数学，Android 层照着算出的
 * 矩形与尺寸去调平台 API（规格 `N-IMG-001` §4）。
 */
object ImageOpsPlanner {

    /**
     * 预览解码长边上限。ARGB_8888 下 2048² 约 16MB，是预览清晰度与内存的
     * 折中；预览永远不放大，所以它同时约束了裁剪编辑器的最大分辨率。
     */
    const val PREVIEW_LONG_EDGE: Int = 2048

    /** 原图档位的内存提示阈值：超过该像素数时页面提示可能内存不足。 */
    const val LARGE_IMAGE_PIXELS: Long = 16_000_000L

    /** 裁剪框最小边（原图像素）：拖动角柄不可能拖出零尺寸裁剪。 */
    const val MIN_CROP_EDGE_PX: Int = 16

    /** 自由裁剪的初始内缩比例（四边各留一成）。 */
    const val FREE_CROP_INSET: Float = 0.1f

    private const val MAX_SAMPLE: Int = 1 shl 29

    /** 像素取整的浮点容差（万分之一像素）。 */
    private const val PIXEL_EPS: Double = 1.0e-4

    /**
     * 预览降采样分母：使解码长边不超过 [maxLongEdge] 的最小 2 的幂。
     * 图片本身不超上限时返回 1（预览不放大）；非法输入返回 1 交给调用方
     * 的尺寸校验去拒绝。
     */
    fun previewSampleSize(sourceLongEdge: Int, maxLongEdge: Int = PREVIEW_LONG_EDGE): Int {
        if (sourceLongEdge <= 0 || maxLongEdge <= 0) return 1
        var sample = 1
        while (sample <= MAX_SAMPLE && ceilDiv(sourceLongEdge, sample) > maxLongEdge) {
            sample *= 2
        }
        return sample
    }

    /**
     * 导出降采样分母：使解码后的裁剪区域长边**不低于**目标长边的最大 2 的幂。
     * 与预览相反取向上界 —— 导出只允许「解码后缩小到目标」，不允许放大
     * （放大只会凭空插值），同时把解码内存压到目标的约四倍面积以内。
     */
    fun exportSampleSize(cropLongEdge: Int, targetLongEdge: Int): Int {
        if (cropLongEdge <= 0 || targetLongEdge <= 0) return 1
        var sample = 1
        while (sample <= MAX_SAMPLE && cropLongEdge / (sample * 2) >= targetLongEdge) {
            sample *= 2
        }
        return sample
    }

    /** 输出目标尺寸：先取裁剪后的基底尺寸，再按缩放方式换算（永不放大）。 */
    fun targetSize(source: PixelSize, crop: CropSpec?, mode: ScaleMode): PixelSize {
        val base = cropBaseSize(source, crop)
        return when (mode) {
            is ScaleMode.Tier -> when {
                mode.tier == LongEdgeTier.ORIGINAL -> base
                // 小图不放大：源图比档位还小时保持原尺寸。
                base.longEdge <= mode.tier.longEdge -> base
                else -> fitLongEdge(base, mode.tier.longEdge)
            }
            is ScaleMode.Percent -> scaleBy(base, mode.percent.coerceIn(1, 100) / 100.0)
        }
    }

    /** 裁剪后的基底尺寸（未缩放）。不裁剪时即原图正立尺寸。 */
    fun cropBaseSize(source: PixelSize, crop: CropSpec?): PixelSize =
        if (crop == null || crop.preset == CropPreset.NONE) {
            source
        } else {
            cropRectPixels(crop.rect, source).size
        }

    /**
     * 归一化裁剪框 → 像素矩形：左 / 上向下取整、右 / 下向上取整（宁可多含
     * 一个像素也不丢边缘），并钳位在 [size] 内、至少 1×1 像素。
     * 取整前先扣掉远小于 1 像素的浮点容差：0.8×3000 这类整像素边界不会因
     * 单精度误差（0.8f 略大于 0.8）被多算出一行。
     */
    fun cropRectPixels(rect: CropRect, size: PixelSize): PixelRect {
        val left = floor(rect.left.toDouble() * size.width + PIXEL_EPS).toInt().coerceIn(0, size.width - 1)
        val top = floor(rect.top.toDouble() * size.height + PIXEL_EPS).toInt().coerceIn(0, size.height - 1)
        val right = ceil(rect.right.toDouble() * size.width - PIXEL_EPS).toInt().coerceIn(left + 1, size.width)
        val bottom = ceil(rect.bottom.toDouble() * size.height - PIXEL_EPS).toInt().coerceIn(top + 1, size.height)
        return PixelRect(left, top, right, bottom)
    }

    /**
     * 锁定比例预设的像素宽高比（宽 / 高）。竖图取转置比例；不锁定的预设
     * 返回 null。
     */
    fun presetAspect(preset: CropPreset, source: PixelSize): Double? {
        if (!preset.isRatioLocked) return null
        val base = preset.ratioWidth.toDouble() / preset.ratioHeight.toDouble()
        return if (source.height > source.width) 1.0 / base else base
    }

    /**
     * 预设的初始裁剪框：比例预设取该比例下能放进图片的最大居中矩形；自由
     * 预设取居中九成区域（一进来就能看出这是可调的裁剪框）。
     */
    fun defaultCropRect(source: PixelSize, preset: CropPreset): CropRect {
        val aspect = presetAspect(preset, source)
        if (aspect == null) {
            return CropRect(
                left = FREE_CROP_INSET,
                top = FREE_CROP_INSET,
                right = 1f - FREE_CROP_INSET,
                bottom = 1f - FREE_CROP_INSET,
            )
        }
        val imageAspect = source.width.toDouble() / source.height.toDouble()
        val (width, height) = if (imageAspect > aspect) {
            // 图比预设更宽：左右留边，高度用满。
            source.height.toDouble() * aspect to source.height.toDouble()
        } else {
            // 图比预设更高（含等比）：上下留边，宽度用满。
            source.width.toDouble() to source.width.toDouble() / aspect
        }
        val halfWidth = (width / 2.0 / source.width).toFloat()
        val halfHeight = (height / 2.0 / source.height).toFloat()
        return CropRect(0.5f - halfWidth, 0.5f - halfHeight, 0.5f + halfWidth, 0.5f + halfHeight)
    }

    /** 原图档位下的大图判定（页面据此给出内存提示）。 */
    fun isLargeForOriginal(source: PixelSize): Boolean = source.pixels >= LARGE_IMAGE_PIXELS

    private fun ceilDiv(value: Int, divisor: Int): Int = (value + divisor - 1) / divisor

    private fun fitLongEdge(size: PixelSize, longEdge: Int): PixelSize {
        val scale = longEdge.toDouble() / size.longEdge.toDouble()
        return PixelSize(
            width = (size.width * scale).roundToInt().coerceAtLeast(1),
            height = (size.height * scale).roundToInt().coerceAtLeast(1),
        )
    }

    private fun scaleBy(size: PixelSize, fraction: Double): PixelSize = PixelSize(
        width = (size.width * fraction).roundToInt().coerceAtLeast(1),
        height = (size.height * fraction).roundToInt().coerceAtLeast(1),
    )
}

/**
 * 裁剪框手势几何（纯 JVM）：命中测试、拖动移动、角柄缩放。全部在正立归一化
 * 坐标里运算；像素宽高比与最小尺寸按 [source] 折算，保证拖动结果在任何
 * 分辨率下语义一致。
 */
object CropGeometry {

    /** 可拖动的柄：整框移动或四个角。 */
    enum class Handle { MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    /**
     * 命中测试：角柄优先（[slopX] / [slopY] 为归一化容差），其次框内移动；
     * 框外返回 null（不响应，避免误拖）。
     */
    fun hitTest(rect: CropRect, x: Float, y: Float, slopX: Float, slopY: Float): Handle? {
        val corners = listOf(
            Handle.TOP_LEFT to (rect.left to rect.top),
            Handle.TOP_RIGHT to (rect.right to rect.top),
            Handle.BOTTOM_LEFT to (rect.left to rect.bottom),
            Handle.BOTTOM_RIGHT to (rect.right to rect.bottom),
        )
        corners.firstOrNull { (_, corner) ->
            abs(corner.first - x) <= slopX && abs(corner.second - y) <= slopY
        }?.let { return it.first }

        return if (x in rect.left..rect.right && y in rect.top..rect.bottom) Handle.MOVE else null
    }

    /**
     * 拖动一步：按命中的柄更新裁剪框。[dx] / [dy] 为归一化位移；[aspect]
     * 为锁定的像素宽高比（null = 自由）；[source] 为原图正立尺寸。
     * 返回值恒为合法裁剪框（在图内且不小于最小尺寸）。
     */
    fun drag(
        rect: CropRect,
        handle: Handle,
        dx: Float,
        dy: Float,
        aspect: Double?,
        source: PixelSize,
        minEdgePx: Int = ImageOpsPlanner.MIN_CROP_EDGE_PX,
    ): CropRect {
        val minW = minNorm(minEdgePx, source.width)
        val minH = minNorm(minEdgePx, source.height)
        // 先把输入收成合法框：后续钳位依赖「框在图内」，坏输入就地修正而不是抛。
        val base = sanitize(rect, minW, minH)
        if (dx.isNaN() || dy.isNaN() || dx.isInfinite() || dy.isInfinite()) return base
        val moved = when (handle) {
            Handle.MOVE -> move(base, dx, dy)
            else -> resize(base, handle, dx, dy, aspect, source, minEdgePx)
        }
        return sanitize(moved, minW, minH)
    }

    /**
     * 钳位为合法裁剪框：四边收进 0~1，并保证不小于最小归一化尺寸。
     * 含 NaN / 无穷的输入无法钳位，退回整幅图（不猜一个位置）。
     */
    fun sanitize(rect: CropRect, minWidth: Float, minHeight: Float): CropRect {
        val minW = minWidth.coerceIn(0f, 1f)
        val minH = minHeight.coerceIn(0f, 1f)
        if (!rect.isFinite() || rect.width <= 0f || rect.height <= 0f) return CropRect.FULL
        val left = rect.left.coerceIn(0f, 1f - minW)
        val top = rect.top.coerceIn(0f, 1f - minH)
        val right = rect.right.coerceIn(left + minW, 1f)
        val bottom = rect.bottom.coerceIn(top + minH, 1f)
        return CropRect(left, top, right, bottom)
    }

    private fun CropRect.isFinite(): Boolean =
        left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()

    /** 像素边长 → 归一化长度（不超过 1，小图上裁剪框最小即整幅）。 */
    private fun minNorm(edgePx: Int, size: Int): Float =
        (edgePx.toFloat() / size.toFloat()).coerceIn(0f, 1f)

    private fun move(rect: CropRect, dx: Float, dy: Float): CropRect {
        val left = (rect.left + dx).coerceIn(0f, 1f - rect.width)
        val top = (rect.top + dy).coerceIn(0f, 1f - rect.height)
        return CropRect(left, top, (left + rect.width).coerceAtMost(1f), (top + rect.height).coerceAtMost(1f))
    }

    private fun corner(rect: CropRect, handle: Handle): Pair<Float, Float> = when (handle) {
        Handle.TOP_LEFT -> rect.left to rect.top
        Handle.TOP_RIGHT -> rect.right to rect.top
        Handle.BOTTOM_LEFT -> rect.left to rect.bottom
        Handle.MOVE, Handle.BOTTOM_RIGHT -> rect.right to rect.bottom
    }

    private fun anchor(rect: CropRect, handle: Handle): Pair<Float, Float> = when (handle) {
        Handle.TOP_LEFT -> rect.right to rect.bottom
        Handle.TOP_RIGHT -> rect.left to rect.bottom
        Handle.BOTTOM_LEFT -> rect.right to rect.top
        Handle.MOVE, Handle.BOTTOM_RIGHT -> rect.left to rect.top
    }

    /** 角柄相对锚点的方向（-1 = 向左 / 向上）。 */
    private fun direction(handle: Handle): Pair<Int, Int> = when (handle) {
        Handle.TOP_LEFT -> -1 to -1
        Handle.TOP_RIGHT -> 1 to -1
        Handle.BOTTOM_LEFT -> -1 to 1
        Handle.MOVE, Handle.BOTTOM_RIGHT -> 1 to 1
    }

    private fun resize(
        rect: CropRect,
        handle: Handle,
        dx: Float,
        dy: Float,
        aspect: Double?,
        source: PixelSize,
        minEdgePx: Int,
    ): CropRect {
        val anchorX = anchor(rect, handle).first
        val anchorY = anchor(rect, handle).second
        val (dirX, dirY) = direction(handle)
        val cornerX = corner(rect, handle).first
        val cornerY = corner(rect, handle).second

        if (aspect == null || aspect <= 0.0 || aspect.isNaN()) {
            // 自由：两个轴各自钳位，只保证不越过锚点且不小于最小边。
            val minX = if (dirX > 0) min(1f, anchorX + minNorm(minEdgePx, source.width)) else 0f
            val maxX = if (dirX > 0) 1f else max(0f, anchorX - minNorm(minEdgePx, source.width))
            val minY = if (dirY > 0) min(1f, anchorY + minNorm(minEdgePx, source.height)) else 0f
            val maxY = if (dirY > 0) 1f else max(0f, anchorY - minNorm(minEdgePx, source.height))
            val newX = (cornerX + dx).coerceIn(minX, maxX)
            val newY = (cornerY + dy).coerceIn(minY, maxY)
            return CropRect(min(anchorX, newX), min(anchorY, newY), max(anchorX, newX), max(anchorY, newY))
        }

        // 锁定比例：在像素空间算宽度（横向位移与纵向位移折算后取较大者，
        // 往任一方向拖都能放大），再按锚点到边界的可用空间等比收缩。
        val anchorPxX = anchorX.toDouble() * source.width
        val anchorPxY = anchorY.toDouble() * source.height
        val fromX = abs((cornerX + dx).toDouble() * source.width - anchorPxX)
        val fromY = abs((cornerY + dy).toDouble() * source.height - anchorPxY) * aspect
        val wantedWidth = max(fromX, fromY)
        val availableWidth = if (dirX > 0) source.width - anchorPxX else anchorPxX
        val availableHeight = if (dirY > 0) source.height - anchorPxY else anchorPxY
        val fit = if (wantedWidth <= 0.0) {
            1.0
        } else {
            min(1.0, min(availableWidth / wantedWidth, availableHeight / (wantedWidth / aspect)))
        }
        // 最小宽度同时满足两条边都不小于 minEdgePx。
        val minWidth = minEdgePx.toDouble() * max(1.0, aspect)
        val width = max(wantedWidth * fit, minWidth)
        val height = width / aspect
        val newX = (anchorPxX + dirX * width) / source.width
        val newY = (anchorPxY + dirY * height) / source.height
        return CropRect(
            left = min(anchorX, newX.toFloat()),
            top = min(anchorY, newY.toFloat()),
            right = max(anchorX, newX.toFloat()),
            bottom = max(anchorY, newY.toFloat()),
        )
    }
}
