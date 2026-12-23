package com.abyss.tools.feature.archivelab

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/**
 * 魔数嗅探（纯 JVM）：只认文件头字节，不认扩展名。
 *
 * | 格式 | 魔数 |
 * | --- | --- |
 * | zip | `50 4B 03 04`（空包 `50 4B 05 06`，跨段 `50 4B 07 08`） |
 * | 7z | `37 7A BC AF 27 1C` |
 * | gzip | `1F 8B`，再解出首个 512 字节块：偏移 257 处是 `ustar` 即 tar.gz，否则是 gzip 单文件 |
 * | xz | `FD 37 7A 58 5A 00`，同法判定 tar.xz；裸 xz 单文件不支持 |
 * | tar | 偏移 257 处是 `ustar`（POSIX `ustar\0` 与 GNU `ustar  ` 同判） |
 *
 * 认不出一律 [SniffResult.Unrecognized] 带人话原因（fail-closed，绝不按扩展名猜）；
 * RAR 与 zstd 的魔数单独识别，只为把「为什么不支持」说清楚。
 */
object ArchiveFormatSniffer {

    /** 调用方至少读入文件开头这么多字节再送入嗅探（gzip / xz 包裹的 tar 需要先解出头块）。 */
    const val HEAD_BYTES: Int = 64 * 1024

    /** tar 头块内 magic 字段的起始偏移（POSIX / GNU tar 同位）。 */
    const val TAR_MAGIC_OFFSET: Int = 257

    private val ZIP_LOCAL = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
    private val ZIP_EMPTY = byteArrayOf(0x50, 0x4B, 0x05, 0x06)
    private val ZIP_SPANNED = byteArrayOf(0x50, 0x4B, 0x07, 0x08)
    private val SEVEN_Z = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)
    private val GZIP = byteArrayOf(0x1F, 0x8B.toByte())
    private val XZ = byteArrayOf(0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00)
    private val RAR = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07)
    private val ZSTD = byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte())
    private val TAR_MAGIC = "ustar".toByteArray(Charsets.ISO_8859_1)

    /** 嗅探阶段解出头块所需的最少字节数：magic 起点加上 `ustar` 本身。 */
    private val TAR_PROBE_BYTES: Int = TAR_MAGIC_OFFSET + TAR_MAGIC.size

    sealed interface SniffResult {
        data class Recognized(val format: ArchiveFormat) : SniffResult

        /** [reason] 直接上屏的人话原因（含 RAR / zstd 这类「认得但不支持」的说明）。 */
        data class Unrecognized(val reason: String) : SniffResult
    }

    /** 对文件开头（至少 [HEAD_BYTES] 字节，文件更短则全量）做魔数判定。 */
    fun sniff(head: ByteArray): SniffResult {
        if (head.size < SEVEN_Z.size) {
            return SniffResult.Unrecognized("文件太小，不像是压缩包")
        }
        return when {
            head.startsWith(ZIP_LOCAL) || head.startsWith(ZIP_EMPTY) || head.startsWith(ZIP_SPANNED) ->
                SniffResult.Recognized(ArchiveFormat.ZIP)

            head.startsWith(SEVEN_Z) -> SniffResult.Recognized(ArchiveFormat.SEVEN_Z)

            head.startsWith(RAR) ->
                SniffResult.Unrecognized("RAR 压缩包不受支持（解压库许可不兼容），请先转成 zip 或 7z")

            head.startsWith(ZSTD) ->
                SniffResult.Unrecognized("zstd 压缩包不受支持（依赖体积与原生库），请先转成 zip 或 tar.gz")

            head.startsWith(GZIP) -> sniffWrapped(
                singleFileFormat = ArchiveFormat.GZIP,
                tarFormat = ArchiveFormat.TAR_GZ,
                open = { stream ->
                    GzipCompressorInputStream.builder()
                        .setInputStream(stream)
                        .setDecompressConcatenated(true)
                        .get()
                },
                head = head,
            )

            head.startsWith(XZ) -> sniffWrapped(
                singleFileFormat = null,
                tarFormat = ArchiveFormat.TAR_XZ,
                open = { stream ->
                    XZCompressorInputStream.builder()
                        .setInputStream(stream)
                        .setDecompressConcatenated(false)
                        .setMemoryLimitKiB(ArchiveEntryGuard.decoderMemoryLimitKiB())
                        .get()
                },
                head = head,
            )

            hasTarMagic(head) -> SniffResult.Recognized(ArchiveFormat.TAR)

            else -> SniffResult.Unrecognized(
                "认不出这个文件头，支持的格式：zip / 7z / tar / tar.gz / tar.xz / gzip 单文件",
            )
        }
    }

    /**
     * gzip / xz 外壳的二选一判定：解出首个 tar 头块看 magic。
     *
     * @param singleFileFormat 外壳内的内容不是 tar 时的回退格式；null 表示裸外壳不支持
     * @param tarFormat 内容是 tar 时对应的格式
     */
    private fun sniffWrapped(
        head: ByteArray,
        singleFileFormat: ArchiveFormat?,
        tarFormat: ArchiveFormat,
        open: (InputStream) -> InputStream,
    ): SniffResult {
        val block = try {
            peekBlock(head, open)
        } catch (error: IOException) {
            val translated = ArchiveLabException.translate(error, "读取文件头")
            return if (translated.code == ArchiveLabException.Code.MEMORY_LIMIT) {
                SniffResult.Unrecognized(translated.message)
            } else {
                SniffResult.Unrecognized("文件头不完整或已损坏，无法判断压缩格式")
            }
        }
        return when {
            block != null && hasTarMagic(block) -> SniffResult.Recognized(tarFormat)
            singleFileFormat != null -> SniffResult.Recognized(singleFileFormat)
            block == null -> SniffResult.Unrecognized("文件头不完整，无法判断是否为 tar.xz，已拒绝解析")
            else -> SniffResult.Unrecognized("这是 xz 压缩的单一文件，本工具只支持 tar.xz")
        }
    }

    /** 从外壳流里解出首个 tar 头块；解不出完整块返回 null，外壳损坏抛 IOException。 */
    private fun peekBlock(head: ByteArray, open: (InputStream) -> InputStream): ByteArray? {
        ByteArrayInputStream(head).use { bytes ->
            open(bytes).use { inner ->
                val block = ByteArray(TAR_PROBE_BYTES)
                var filled = 0
                while (filled < block.size) {
                    val read = inner.read(block, filled, block.size - filled)
                    if (read < 0) break
                    filled += read
                }
                return if (filled == block.size) block else null
            }
        }
    }

    /** 偏移 257 处是否为 `ustar`（POSIX `ustar\0` 与 GNU `ustar  ` 共有的前五个字节）。 */
    private fun hasTarMagic(bytes: ByteArray): Boolean {
        if (bytes.size < TAR_PROBE_BYTES) return false
        for (i in TAR_MAGIC.indices) {
            if (bytes[TAR_MAGIC_OFFSET + i] != TAR_MAGIC[i]) return false
        }
        return true
    }

    private fun ByteArray.startsWith(signature: ByteArray): Boolean {
        if (size < signature.size) return false
        for (i in signature.indices) {
            if (this[i] != signature[i]) return false
        }
        return true
    }
}
