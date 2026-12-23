package com.abyss.tools.feature.archivelab

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Date
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream

/** 可创建的压缩包格式。 */
internal enum class CreateFormat(val label: String, val extension: String, val mime: String) {
    ZIP("zip", "zip", "application/zip"),
    TAR_GZ("tar.gz", "tar.gz", "application/gzip"),
    ;

    /** 只有 zip 支持密码（AES-256）；tar.gz 没有加密能力，如实关闭密码入口。 */
    val supportsPassword: Boolean
        get() = this == ZIP
}

/** 待打包的一个文件：包内条目名 + 声明大小（-1 未知）+ 打开方式。 */
internal class CreateSource(
    val entryName: String,
    val size: Long,
    val lastModified: Long,
    val open: () -> InputStream,
)

/** 创建进度快照。 */
internal data class CreateProgress(
    val fileIndex: Int,
    val fileCount: Int,
    val currentName: String,
    /** 已读入的源字节累计。 */
    val bytesDone: Long,
)

/**
 * 压缩编排（纯 JVM）：把一组流写成 zip（zip4j，可选 AES-256 密码）或 tar.gz
 * （commons-compress，流式直写）。
 *
 * 契约：
 *  - 包内条目名过 [ArchiveEntryGuard.checkName]，不安全即整单拒绝；
 *  - 条目数上限与解压侧一致（自己创建的包必须能被自己解压）；
 *  - tar.gz 必须提前知道每个文件的大小，读入字节数与声明不符即失败；
 *  - 取消或失败时由调用方删除半成品（zip 临时文件 / SAF 目标文档）。
 */
internal object ArchiveCreator {
    private const val PROGRESS_STEP_BYTES: Long = 256L * 1024

    /** 把可能重名的条目名去重：后者加 ` (2)`、` (3)` 后缀（放在扩展名之前）。 */
    fun uniqueNames(rawNames: List<String>): List<String> {
        val used = HashSet<String>()
        return rawNames.map { raw ->
            var candidate = raw
            var serial = 2
            while (!used.add(candidate)) {
                candidate = insertSerial(raw, serial)
                serial++
            }
            candidate
        }
    }

    /**
     * 把来自文件选择器的显示名净化成包内单段名：路径分隔符 / 空字符 / 控制字符
     * 一律换成下划线，空白名退回 [fallback]。净化后的名字仍要过安全闸。
     */
    fun sanitizeComponent(raw: String, fallback: String = "file"): String {
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                append(
                    if (ch == '/' || ch == '\\' || ch == '\u0000' || ch.isISOControl()) '_' else ch,
                )
            }
        }.trim()
        return cleaned.ifEmpty { fallback }
    }

    /** 流式写 tar.gz，返回写出的字节数。 */
    fun writeTarGz(
        sources: List<CreateSource>,
        output: OutputStream,
        isCancelled: () -> Boolean = { false },
        onProgress: (CreateProgress) -> Unit = {},
    ): Long {
        validate(sources, requireKnownSize = true)
        val counting = CountingOutputStream(output)
        try {
            TarArchiveOutputStream(GzipCompressorOutputStream(counting)).use { tar ->
                tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                var cumulative = 0L
                sources.forEachIndexed { index, source ->
                    checkCancelled(isCancelled)
                    val entry = TarArchiveEntry(source.entryName)
                    entry.size = source.size
                    entry.setModTime(Date(source.lastModified))
                    tar.putArchiveEntry(entry)
                    val base = cumulative
                    val read = pump(source.open(), tar, isCancelled) { done ->
                        onProgress(CreateProgress(index + 1, sources.size, source.entryName, base + done))
                    }
                    if (read != source.size) {
                        throw ArchiveLabException(
                            ArchiveLabException.Code.IO_FAILURE,
                            "文件「${source.entryName}」读取中断：声明 ${source.size} 字节，实际读到 $read 字节，" +
                                "已停止创建",
                        )
                    }
                    tar.closeArchiveEntry()
                    cumulative += read
                }
                tar.finish()
            }
        } catch (error: Throwable) {
            throw ArchiveLabException.translate(error, "写出 tar.gz", ArchiveLabException.Code.IO_FAILURE)
        }
        return counting.count
    }

    /**
     * 写 zip 到本地文件（zip4j 只接受文件目标），返回文件字节数。
     * 失败时删除半成品文件再抛出。
     */
    fun writeZip(
        target: File,
        sources: List<CreateSource>,
        password: CharArray?,
        isCancelled: () -> Boolean = { false },
        onProgress: (CreateProgress) -> Unit = {},
    ): Long {
        validate(sources, requireKnownSize = false)
        if (target.exists() && !target.delete()) {
            throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法覆盖已有的临时文件，请重试",
                IOException(target.absolutePath),
            )
        }
        try {
            ZipFile(target, password).use { zip ->
                var cumulative = 0L
                sources.forEachIndexed { index, source ->
                    checkCancelled(isCancelled)
                    val parameters = ZipParameters().apply {
                        compressionMethod = CompressionMethod.DEFLATE
                        compressionLevel = CompressionLevel.NORMAL
                        fileNameInZip = source.entryName
                        // 流式写入：实际大小在数据描述符里回填，不依赖事先声明。
                        isWriteExtendedLocalFileHeader = true
                        if (password != null) {
                            isEncryptFiles = true
                            encryptionMethod = EncryptionMethod.AES
                            aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                        }
                    }
                    val base = cumulative
                    source.open().use { input ->
                        val counting = CountingInputStream(input) { done ->
                            onProgress(CreateProgress(index + 1, sources.size, source.entryName, base + done))
                        }
                        zip.addStream(counting, parameters)
                        // 进度回调是节流的，累计量以计数流的终值为准。
                        cumulative += counting.count
                    }
                }
            }
        } catch (error: Throwable) {
            target.delete()
            throw ArchiveLabException.translate(error, "写出 zip", ArchiveLabException.Code.IO_FAILURE)
        }
        return target.length()
    }

    private fun validate(sources: List<CreateSource>, requireKnownSize: Boolean) {
        if (sources.isEmpty()) {
            throw ArchiveLabException(ArchiveLabException.Code.IO_FAILURE, "没有选择任何文件")
        }
        if (sources.size > ArchiveEntryGuard.MAX_ENTRIES) {
            throw ArchiveLabException(
                ArchiveLabException.Code.TOO_MANY_ENTRIES,
                "文件数 ${sources.size} 超过上限 ${ArchiveEntryGuard.MAX_ENTRIES}，请减少选择的文件",
            )
        }
        val seen = HashSet<String>()
        for (source in sources) {
            val check = ArchiveEntryGuard.checkName(source.entryName, isDirectoryEntry = false)
            if (check !is ArchiveEntryGuard.NameCheck.Safe || check.relativePath.isEmpty()) {
                throw ArchiveLabException(
                    ArchiveLabException.Code.PATH_UNSAFE,
                    "文件名「${source.entryName}」不安全，无法加入压缩包",
                )
            }
            if (!seen.add(check.relativePath)) {
                throw ArchiveLabException(
                    ArchiveLabException.Code.IO_FAILURE,
                    "压缩包内文件名重复：${source.entryName}",
                )
            }
            if (requireKnownSize && source.size < 0) {
                throw ArchiveLabException(
                    ArchiveLabException.Code.IO_FAILURE,
                    "无法确定文件「${source.entryName}」的大小，不能写入 tar.gz，请改用 zip",
                )
            }
        }
    }

    private fun pump(
        input: InputStream,
        sink: OutputStream,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
    ): Long {
        val buffer = ByteArray(IO_BUFFER_BYTES)
        var count = 0L
        var sinceReport = 0L
        while (true) {
            checkCancelled(isCancelled)
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            sink.write(buffer, 0, read)
            count += read
            sinceReport += read
            if (sinceReport >= PROGRESS_STEP_BYTES) {
                onBytes(count)
                sinceReport = 0L
            }
        }
        return count
    }

    private fun checkCancelled(isCancelled: () -> Boolean) {
        if (isCancelled()) {
            throw ArchiveLabException(ArchiveLabException.Code.CANCELLED, "已取消创建，半成品已清理")
        }
    }

    private fun insertSerial(name: String, serial: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) {
            name.substring(0, dot) + " ($serial)" + name.substring(dot)
        } else {
            "$name ($serial)"
        }
    }
}

/** 统计写出的字节数（成品体积）。 */
private class CountingOutputStream(
    private val sink: OutputStream,
) : OutputStream() {
    var count: Long = 0L
        private set

    override fun write(b: Int) {
        sink.write(b)
        count++
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        sink.write(b, off, len)
        count += len
    }

    override fun flush() {
        sink.flush()
    }

    override fun close() {
        sink.close()
    }
}

/** 统计读入的源字节数并按块回调进度。 */
private class CountingInputStream(
    private val source: InputStream,
    private val onBytes: (Long) -> Unit,
) : InputStream() {
    /** 已读入的源字节数（终值，不受进度回调节流影响）。 */
    var count: Long = 0L
        private set

    private var sinceReport: Long = 0L

    override fun read(): Int {
        val value = source.read()
        if (value >= 0) {
            count++
            report(1)
        }
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = source.read(b, off, len)
        if (read > 0) {
            count += read
            report(read.toLong())
        }
        return read
    }

    private fun report(delta: Long) {
        sinceReport += delta
        if (sinceReport >= 256L * 1024) {
            onBytes(count)
            sinceReport = 0L
        }
    }

    override fun close() {
        source.close()
    }
}
