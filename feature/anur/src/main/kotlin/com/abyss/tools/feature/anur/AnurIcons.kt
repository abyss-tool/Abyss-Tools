package com.abyss.tools.feature.anur

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * 模块图标的解码纪律（FEAT-048）。图标是整个 .anur 包里唯一会被宿主解码的图片，
 * 而包是不可信输入：安装时只验了 PNG 魔数与 256 KiB 的体积上限，一张体积很小、
 * 尺寸极大的图照样能把解码器的内存吃光 —— 所以解码前先读 IHDR 里的宽高，
 * 边长超过 [MAX_ICON_EDGE] 的直接拒收，其余按 2 的幂降采样到目标边长以内。
 */
internal const val ICON_EDGE: Int = 128

internal const val MAX_ICON_EDGE: Int = 4096

private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/** 有没有 PNG 签名：清单 ui.icon 指向的文件只有带了签名才会被当成图片解码。 */
internal fun looksLikePng(bytes: ByteArray): Boolean =
    bytes.size >= 12 && bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)

/**
 * PNG 的 IHDR 尺寸：签名 8 字节 + 长度 4 字节 + 「IHDR」4 字节之后是大端的宽与高。
 * 不是 PNG（或短到放不下 IHDR）返回 null。
 */
internal fun pngDimensions(bytes: ByteArray): Pair<Int, Int>? {
    if (bytes.size < 24 || !bytes.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE)) return null
    if (!bytes.copyOfRange(12, 16).contentEquals("IHDR".toByteArray())) return null
    fun bigEndian32(at: Int): Int =
        (bytes[at].toInt() and 0xFF shl 24) or
            (bytes[at + 1].toInt() and 0xFF shl 16) or
            (bytes[at + 2].toInt() and 0xFF shl 8) or
            (bytes[at + 3].toInt() and 0xFF)
    return bigEndian32(16) to bigEndian32(20)
}

/** 让降采样后的边长不超过 [targetEdge] 的最小 2 的幂（BitmapFactory.inSampleSize 只认 2 的幂）。 */
internal fun iconSampleSize(width: Int, height: Int, targetEdge: Int = ICON_EDGE): Int {
    var sample = 1
    while (width / sample > targetEdge || height / sample > targetEdge) sample *= 2
    return sample
}

/** 解码包内图标；尺寸读不出、非正或超过上限的返回 null（界面退回首字占位）。 */
internal fun decodeModuleIcon(bytes: ByteArray, targetEdge: Int = ICON_EDGE): Bitmap? {
    val (width, height) = pngDimensions(bytes) ?: return null
    if (width <= 0 || height <= 0 || width > MAX_ICON_EDGE || height > MAX_ICON_EDGE) return null
    val options = BitmapFactory.Options().apply { inSampleSize = iconSampleSize(width, height, targetEdge) }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}
