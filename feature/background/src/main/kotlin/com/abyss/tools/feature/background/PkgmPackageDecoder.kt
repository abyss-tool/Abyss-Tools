package com.abyss.tools.feature.background

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.abyss.tools.core.common.background.BackgroundErrorCode
import com.abyss.tools.core.common.background.PkgmContract

/**
 * N-BG-006 §3.2 · PKGM 真实容器 Android 解码器（只读浏览，零落盘）。
 *
 *  - [open]：SAF URI → AssetFileDescriptor 探读头部 [PkgmContract.HEAD_PROBE_BYTES]
 *    字节 → 契约解码（fail-closed）；不复制文件、不整包进内存；
 *  - [readEntry]：条目级随机访问 —— 按 `dataRegionStart + dataOffset` 定位
 *    只读 `dataSize` 字节（短读 / 长读校验，不吞错）；
 *  - [readText] / [decodeImage]：浏览三平面的内容供给。
 *
 * 与 [MpkgExtractor]（N-BG-005 ZIP 解包链）互不触碰：本类不写私有目录、
 * 不登记 DC-014 清单、不执行任何条目内容。
 */
class PkgmPackageDecoder {

    /** 已打开的浏览会话（manifest + 源 URI + 文件大小；零派生状态）。 */
    data class OpenedPackage(
        val manifest: PkgmContract.PkgmManifest,
        val source: Uri,
        val fileSize: Long,
    )

    /**
     * 打开容器（FR-006）：头部探读 + 契约解码。
     * 每次调用独立打开描述符 —— 浏览器关闭即无痕（零落盘 FR-008）。
     */
    fun open(context: Context, uri: Uri): Result<OpenedPackage> = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            val fileSize = afd.length
            if (fileSize <= 0) {
                throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED))
            }
            val probeLen = minOf(PkgmContract.HEAD_PROBE_BYTES.toLong(), fileSize).toInt()
            val head = ByteArray(probeLen)
            afd.createInputStream()?.use { input ->
                var read = 0
                while (read < probeLen) {
                    val n = input.read(head, read, probeLen - read)
                    if (n < 0) break
                    read += n
                }
                if (read < probeLen) {
                    throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED))
                }
            } ?: throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED))
            val manifest = PkgmContract.decode(head, fileSize)
                .getOrElse { failure ->
                    throw IllegalStateException(
                        SafBackgroundAssetGateway.errorText(
                            (failure as? com.abyss.tools.core.common.background.ContractException)
                                ?.code ?: BackgroundErrorCode.E_BG_MPKG_INVALID,
                        ),
                    )
                }
            OpenedPackage(manifest, uri, fileSize)
        } ?: throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED))
    }

    /**
     * 条目级随机访问（FR-006）：定位 `dataRegionStart + dataOffset`，
     * 只读 `dataSize` 字节；短读 / 流断即失败（fail-closed）。
     */
    fun readEntry(context: Context, opened: OpenedPackage, entry: PkgmContract.PkgmEntry): Result<ByteArray> =
        runCatching {
            context.contentResolver.openInputStream(opened.source)?.use { input ->
                val absolute = opened.manifest.dataRegionStart + entry.dataOffset
                var skipped = 0L
                while (skipped < absolute) {
                    val n = input.skip(absolute - skipped)
                    if (n <= 0) {
                        // skip 返回 0（EOF / 协议不支持）：退化单字节推进探测
                        if (input.read() < 0) {
                            throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED))
                        }
                        skipped += 1
                    } else {
                        skipped += n
                    }
                }
                val out = ByteArray(entry.dataSize.toInt())
                var read = 0
                while (read < out.size) {
                    val n = input.read(out, read, out.size - read)
                    if (n < 0) {
                        throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_DECODE_FAILED))
                    }
                    read += n
                }
                out
            } ?: throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_URI_REVOKED))
        }

    /** 文本条目（JSON / SHADER / TEXT）UTF-8 读取。 */
    fun readText(context: Context, opened: OpenedPackage, entry: PkgmContract.PkgmEntry): Result<String> =
        readEntry(context, opened, entry).mapCatching { it.toString(Charsets.UTF_8) }

    /** 图片条目解码（FR-007；GIF 首帧由 BitmapFactory 自带语义给出）。 */
    fun decodeImage(context: Context, opened: OpenedPackage, entry: PkgmContract.PkgmEntry): Result<Bitmap> =
        readEntry(context, opened, entry).mapCatching { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException(errorText(BackgroundErrorCode.E_BG_DECODE_FAILED))
        }

    // ── 错误映射（复用 DC-014 §5 文案）────────────────────────────

    private fun errorText(code: BackgroundErrorCode): String =
        SafBackgroundAssetGateway.errorText(code)
}
