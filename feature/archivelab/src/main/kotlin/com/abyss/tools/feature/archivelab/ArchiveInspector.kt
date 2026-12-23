package com.abyss.tools.feature.archivelab

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/** 条目清单（解压前预检的输入）：格式 + 整档体积 + 逐条目声明信息。 */
internal data class ArchiveListing(
    val format: ArchiveFormat,
    val archiveSize: Long,
    val entries: List<ArchiveEntryInfo>,
)

/**
 * 顺序条目源：清单读取与解压共用同一套遍历逻辑，保证两个阶段看到的条目一致。
 * 调用方必须按顺序 [next]，读完一个条目的数据再取下一个（tar / 7z / gzip 是顺序流）。
 */
internal interface EntrySource : Closeable {
    /** 下一条目；没有更多时返回 null。 */
    fun next(): SourceEntry?
}

/**
 * 单条目及其数据流。
 *
 * 数据流按需打开（[open]）：被安全闸跳过的链接条目从不打开，zip 的逐条目流
 * 也就不会泄漏。[owned] 为 true（zip：每条目独立流）时用完必须关闭；
 * 为 false（tar / 7z / gzip：条目数据就是整个归档流的当前位置）时绝不能关闭，
 * 否则会连带关掉整个压缩包。
 */
internal class SourceEntry(
    val info: ArchiveEntryInfo,
    private val opener: () -> InputStream,
    val owned: Boolean,
) {
    fun open(): InputStream = opener()
}

/** 读写共用的 IO 缓冲区（64 KiB：大文件内存平稳，小文件不至于浪费）。 */
internal const val IO_BUFFER_BYTES: Int = 64 * 1024

/** 把三方库在遍历过程中抛出的任意异常统一翻译成 [ArchiveLabException]。 */
private inline fun <T> guarded(action: String, block: () -> T): T =
    try {
        block()
    } catch (error: Throwable) {
        throw ArchiveLabException.translate(error, action)
    }

/** 按格式打开条目源；[fallbackName] 仅 gzip 单文件用（头部没带原文件名时使用）。 */
internal fun openEntrySource(
    file: File,
    format: ArchiveFormat,
    password: CharArray?,
    fallbackName: String,
): EntrySource = when (format) {
    ArchiveFormat.ZIP -> ZipEntrySource(file, password)
    ArchiveFormat.SEVEN_Z -> SevenZEntrySource(file)
    ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_XZ -> TarEntrySource(file, format)
    ArchiveFormat.GZIP -> GzipEntrySource(file, fallbackName)
}

/**
 * 读清单：只遍历条目头，不把任何数据写到磁盘。
 *
 * tar / 7z / gzip 是顺序流，读清单必须把每个条目的数据解出来才能走到下一个头；
 * 这段解出来的数据同样过 [budget] 记账（不落盘也要解，解压炸弹在清单阶段就会
 * 被总量上限拦住，不会白解几十 GB 才发现超限）。zip 的逐条目流按需打开，
 * 读清单时只读中央目录，不解任何数据。
 */
internal object ArchiveInspector {
    fun list(
        file: File,
        format: ArchiveFormat,
        password: CharArray? = null,
        fallbackName: String = "archive",
        budget: ExtractBudget = ExtractBudget(),
    ): ArchiveListing {
        val entries = ArrayList<ArchiveEntryInfo>()
        try {
            openEntrySource(file, format, password, fallbackName).use { source ->
                while (true) {
                    val entry = source.next() ?: break
                    if (!entry.owned) {
                        budget.startEntry(entry.info.name)
                        drain(entry.open(), budget)
                    }
                    entries += entry.info
                }
            }
        } catch (error: Throwable) {
            // 读数据阶段的异常（如加密 7z 的 PasswordRequiredException）不经过条目源的
            // 守卫，在这里统一翻译成人话。
            if (format == ArchiveFormat.SEVEN_Z) {
                throw ArchiveLabException.translateSevenZ(error, "读取 7z 条目清单")
            }
            throw ArchiveLabException.translate(error, "读取条目清单")
        }
        return ArchiveListing(format = format, archiveSize = file.length(), entries = entries)
    }

    private fun drain(stream: InputStream, budget: ExtractBudget) {
        val buffer = ByteArray(IO_BUFFER_BYTES)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            budget.charge(read)
        }
    }
}

private class ZipEntrySource(file: File, password: CharArray?) : EntrySource {
    private val zip: ZipFile = ZipFile(file, password)
    private val headers: List<FileHeader> = try {
        if (zip.isSplitArchive) {
            throw ArchiveLabException(
                ArchiveLabException.Code.UNSUPPORTED_ARCHIVE,
                "分卷 zip 不受支持，请先在电脑上合并成一个压缩包",
            )
        }
        zip.fileHeaders
    } catch (error: Throwable) {
        zip.close()
        throw ArchiveLabException.translate(error, "读取 zip 条目目录")
    }
    private var index = 0

    override fun next(): SourceEntry? {
        val header = headers.getOrNull(index++) ?: return null
        return guarded("读取 zip 条目") {
            SourceEntry(
                info = ArchiveEntryInfo(
                    name = header.fileName,
                    size = header.uncompressedSize,
                    compressedSize = header.compressedSize,
                    kind = when {
                        header.isDirectory -> EntryKind.DIRECTORY
                        isUnixSymlink(header) -> EntryKind.SYMBOLIC_LINK
                        else -> EntryKind.REGULAR
                    },
                    encrypted = header.isEncrypted,
                ),
                opener = { zip.getInputStream(header) },
                owned = true,
            )
        }
    }

    override fun close() {
        zip.close()
    }

    /** zip 把 Unix 权限位放在外部属性的高 16 位；符号链接的文件类型位是 0xA000。 */
    private fun isUnixSymlink(header: FileHeader): Boolean {
        val attributes = header.externalFileAttributes
        if (attributes.size < 4) return false
        val mode = (attributes[2].toInt() and 0xFF) or ((attributes[3].toInt() and 0xFF) shl 8)
        return mode and 0xF000 == 0xA000
    }
}

private class SevenZEntrySource(file: File) : EntrySource {
    private val seven: SevenZFile = try {
        SevenZFile.builder()
            .setFile(file)
            .setMaxMemoryLimitKiB(ArchiveEntryGuard.decoderMemoryLimitKiB())
            .get()
    } catch (error: Throwable) {
        throw ArchiveLabException.translateSevenZ(error, "打开 7z")
    }

    override fun next(): SourceEntry? = try {
        val entry = seven.nextEntry ?: return null
        SourceEntry(
            info = ArchiveEntryInfo(
                name = entry.name,
                size = entry.size,
                // SevenZArchiveEntry.getCompressedSize() 是包级私有，读不到：压缩后体积
                // 如实记为未知，7z 不做压缩比判定（总量与单条目上限仍然生效）。
                compressedSize = -1L,
                kind = if (entry.isDirectory) EntryKind.DIRECTORY else EntryKind.REGULAR,
            ),
            // commons-compress 的 7z 读取器不解析 Unix 属性位，符号链接条目无法识别，
            // 会按普通文件写出（内容是链接目标路径的文本），不会真的建出链接。
            opener = { SevenZEntryStream(seven) },
            owned = false,
        )
    } catch (error: Throwable) {
        throw ArchiveLabException.translateSevenZ(error, "读取 7z 条目")
    }

    override fun close() {
        seven.close()
    }
}

private class TarEntrySource(file: File, private val format: ArchiveFormat) : EntrySource {
    private val tar: TarArchiveInputStream = try {
        val raw = BufferedInputStream(FileInputStream(file), IO_BUFFER_BYTES)
        val decoded = when (format) {
            ArchiveFormat.TAR -> raw
            ArchiveFormat.TAR_GZ -> GzipCompressorInputStream.builder()
                .setInputStream(raw)
                .setDecompressConcatenated(true)
                .get()

            ArchiveFormat.TAR_XZ -> XZCompressorInputStream.builder()
                .setInputStream(raw)
                .setDecompressConcatenated(false)
                .setMemoryLimitKiB(ArchiveEntryGuard.decoderMemoryLimitKiB())
                .get()

            else -> throw ArchiveLabException(
                ArchiveLabException.Code.UNSUPPORTED_FORMAT,
                "内部错误：${format.label} 不是 tar 家族格式",
            )
        }
        TarArchiveInputStream(decoded)
    } catch (error: Throwable) {
        throw ArchiveLabException.translate(error, "打开 ${format.label}")
    }

    override fun next(): SourceEntry? = try {
        val entry = tar.nextEntry ?: return null
        val kind = when {
            entry.isDirectory -> EntryKind.DIRECTORY
            entry.isSymbolicLink -> EntryKind.SYMBOLIC_LINK
            entry.isLink -> EntryKind.HARD_LINK
            entry.isFile -> EntryKind.REGULAR
            else -> EntryKind.SPECIAL
        }
        // GNU 稀疏文件的 size 是实占字节数，解压后真实体积在 realSize。
        val size = if (entry.isSparse) entry.realSize else entry.size
        SourceEntry(
            info = ArchiveEntryInfo(
                name = entry.name,
                size = size,
                compressedSize = -1L,
                kind = kind,
            ),
            opener = { tar },
            owned = false,
        )
    } catch (error: Throwable) {
        throw ArchiveLabException.translate(error, "读取 ${format.label} 条目")
    }

    override fun close() {
        tar.close()
    }
}

/**
 * [SevenZFile] 不是 InputStream：按「当前条目」读数据的薄适配。
 * 归档流由条目源统一关闭，这里的 close 是空操作。
 */
private class SevenZEntryStream(private val seven: SevenZFile) : InputStream() {
    override fun read(): Int = seven.read()

    override fun read(b: ByteArray, off: Int, len: Int): Int = seven.read(b, off, len)

    override fun close() = Unit
}

private class GzipEntrySource(file: File, private val fallbackName: String) : EntrySource {
    private val gzip: GzipCompressorInputStream = try {
        GzipCompressorInputStream.builder()
            .setInputStream(BufferedInputStream(FileInputStream(file), IO_BUFFER_BYTES))
            .setDecompressConcatenated(true)
            .get()
    } catch (error: Throwable) {
        throw ArchiveLabException.translate(error, "打开 gzip")
    }
    private var served = false

    override fun next(): SourceEntry? {
        if (served) return null
        served = true
        // gzip 头部的原始文件名是不可信输入（可以是 ../../x），原样交给安全闸判定。
        val headerName = try {
            gzip.metaData?.fileName?.takeIf { it.isNotBlank() }
        } catch (error: Throwable) {
            throw ArchiveLabException.translate(error, "读取 gzip 文件头")
        }
        return SourceEntry(
            info = ArchiveEntryInfo(
                name = headerName ?: fallbackName,
                size = -1L,
                compressedSize = -1L,
                kind = EntryKind.REGULAR,
            ),
            opener = { gzip },
            owned = false,
        )
    }

    override fun close() {
        gzip.close()
    }
}
