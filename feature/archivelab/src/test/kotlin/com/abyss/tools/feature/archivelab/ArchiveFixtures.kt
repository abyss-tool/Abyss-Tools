package com.abyss.tools.feature.archivelab

import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipParameters
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream

/**
 * 测试夹具：在临时目录里用真实的 commons-compress / zip4j 现场生成压缩包
 * （与生产代码同一套库，往返测试才有意义）；魔数嗅探用的文件头直接内嵌在测试里。
 */
internal object ArchiveFixtures {
    const val UNIX_SYMLINK_MODE: Int = 0xA1FF

    fun tempDir(): Path = Files.createTempDirectory("archivelab-test")

    /** 文本内容（含中文，顺带验证 UTF-8 条目名与内容不被破坏）。 */
    fun text(length: Int): ByteArray {
        val seed = "深渊工具压缩档实验室 N-ZIP-001 the quick brown fox\n".toByteArray()
        val out = ByteArray(length)
        var filled = 0
        while (filled < length) {
            val chunk = minOf(seed.size, length - filled)
            System.arraycopy(seed, 0, out, filled, chunk)
            filled += chunk
        }
        return out
    }

    fun zeros(length: Int): ByteArray = ByteArray(length)

    /** zip4j 生成的 zip（可选 AES-256 密码）。 */
    fun zip(
        dir: Path,
        name: String,
        entries: List<Pair<String, ByteArray>>,
        password: CharArray? = null,
    ): File {
        val file = dir.resolve(name).toFile()
        ZipFile(file, password).use { zip ->
            entries.forEach { (entryName, data) ->
                val parameters = ZipParameters().apply {
                    compressionMethod = CompressionMethod.DEFLATE
                    fileNameInZip = entryName
                    isWriteExtendedLocalFileHeader = true
                    if (password != null) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                zip.addStream(data.inputStream(), parameters)
            }
        }
        return file
    }

    /**
     * commons-compress 生成的单条目 zip：条目名原样写入，用来构造 `../evil` 这类
     * 恶意名字，或带 Unix 权限位的符号链接条目。
     */
    fun zipRawEntry(
        dir: Path,
        name: String,
        entryName: String,
        data: ByteArray,
        unixMode: Int = -1,
    ): File {
        val file = dir.resolve(name).toFile()
        ZipArchiveOutputStream(file).use { zip ->
            val entry = ZipArchiveEntry(entryName)
            if (unixMode >= 0) {
                entry.unixMode = unixMode
            }
            zip.putArchiveEntry(entry)
            zip.write(data)
            zip.closeArchiveEntry()
        }
        return file
    }

    /** 不压缩的 tar；[symlink] 为「链接名 to 链接目标」。 */
    fun tar(
        dir: Path,
        name: String,
        entries: List<Pair<String, ByteArray>>,
        symlink: Pair<String, String>? = null,
    ): File = writeTar(dir.resolve(name).toFile(), null, entries, symlink)

    fun tarGz(dir: Path, name: String, entries: List<Pair<String, ByteArray>>): File =
        writeTar(dir.resolve(name).toFile(), "gz", entries, null)

    fun tarXz(dir: Path, name: String, entries: List<Pair<String, ByteArray>>): File =
        writeTar(dir.resolve(name).toFile(), "xz", entries, null)

    private fun writeTar(
        file: File,
        codec: String?,
        entries: List<Pair<String, ByteArray>>,
        symlink: Pair<String, String>?,
    ): File {
        val raw: OutputStream = file.outputStream()
        val sink: OutputStream = when (codec) {
            null -> raw
            "gz" -> GzipCompressorOutputStream(raw)
            "xz" -> XZCompressorOutputStream(raw)
            else -> error("unknown codec $codec")
        }
        TarArchiveOutputStream(sink).use { tar ->
            entries.forEach { (entryName, data) ->
                val entry = TarArchiveEntry(entryName)
                entry.size = data.size.toLong()
                tar.putArchiveEntry(entry)
                tar.write(data)
                tar.closeArchiveEntry()
            }
            if (symlink != null) {
                val link = TarArchiveEntry(symlink.first, TarConstants.LF_SYMLINK)
                link.linkName = symlink.second
                tar.putArchiveEntry(link)
                tar.closeArchiveEntry()
            }
        }
        return file
    }

    fun gzip(dir: Path, name: String, payload: ByteArray, headerName: String? = null): File {
        val file = dir.resolve(name).toFile()
        val parameters = GzipParameters()
        if (headerName != null) {
            parameters.fileName = headerName
        }
        GzipCompressorOutputStream(file.outputStream(), parameters).use { it.write(payload) }
        return file
    }

    fun sevenZ(
        dir: Path,
        name: String,
        entries: List<Pair<String, ByteArray>>,
        password: String? = null,
    ): File {
        val file = dir.resolve(name).toFile()
        val out = if (password != null) {
            SevenZOutputFile(file, password.toCharArray())
        } else {
            SevenZOutputFile(file)
        }
        out.use { archive ->
            entries.forEach { (entryName, data) ->
                val entry = SevenZArchiveEntry()
                entry.name = entryName
                entry.size = data.size.toLong()
                archive.putArchiveEntry(entry)
                archive.write(data)
                archive.closeArchiveEntry()
            }
        }
        return file
    }

    /** 读取文件开头 [ArchiveFormatSniffer.HEAD_BYTES] 字节（文件更短则全量）。 */
    fun head(file: File): ByteArray {
        val buffer = ByteArray(ArchiveFormatSniffer.HEAD_BYTES)
        file.inputStream().use { input ->
            var filled = 0
            while (filled < buffer.size) {
                val read = input.read(buffer, filled, buffer.size - filled)
                if (read < 0) break
                filled += read
            }
            return buffer.copyOf(filled)
        }
    }

    fun read(file: File): ByteArray = file.readBytes()
}
