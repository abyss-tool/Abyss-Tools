package com.abyss.tools.feature.filemgr

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.CompressionMethod
import org.apache.commons.compress.MemoryLimitException
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/** 本引擎能解压的压缩包格式（[label] 为 UI 文案）。 */
internal enum class ArchiveKind(val label: String) {
    ZIP("zip"),
    TAR("tar"),
    TAR_GZ("tar.gz"),
    TAR_BZ2("tar.bz2"),
    TAR_XZ("tar.xz"),
    SEVEN_Z("7z"),
}

/**
 * 压缩包解压 / 打包（N-FM-001 引擎层，纯 JVM —— 可单测；库用法对齐 archivelab）。
 *
 * 诚实边界：
 *  - 解压侧只认 [ArchiveKind] 六种格式；7z 仅支持**未加密**档案（commons-compress
 *    不解密 7z），加密 zip 支持 ZipCrypto 与 AES 读取（zip4j 能力），解密失败如实报错；
 *  - 条目名先过 [isSafeEntryName]：不安全条目（`..` 段 / 绝对路径 / 反斜杠 /
 *    控制字符 / 盘符）一律跳过并记录到 [ExtractReport.skippedUnsafe]，绝不写出；
 *    tar / zip 里的符号链接、硬链接、设备条目无法在目标通道如实重建，同样跳过并记录；
 *  - 解压总字节受 [budgetBytes] 约束，边写边累计，超过即抛 [IOException] 并删除
 *    本次已写出的半成品（解压目录本身由调用方清理，异常消息里写明）；
 *  - shell 通道的压缩包要先经 `shellToAppFile` 暂存到应用侧才能读，暂存上限由
 *    调用方传入（沿用 `FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES`），超限在暂存阶段就
 *    如实拒绝；打包来源同上限；
 *  - 打包只产出未加密 zip（契约未定义密码参数），目录层级由条目名里的 `/` 表达。
 */
internal object FileMgrArchive {

    private const val IO_BUFFER_BYTES = 64 * 1024

    /** 解压字典内存上限封顶（KiB，防「声明超大字典」的内存放大）。 */
    private const val DECODER_MEMORY_LIMIT_KIB = 256 * 1024

    private const val DECODER_MEMORY_FLOOR_KIB = 1024

    /** 控制字符（C0 / C1 / DEL）。 */
    private val CONTROL_CHARS = Regex("\\p{Cc}")

    /** Windows 盘符形态（`C:` / `c:`）。 */
    private val DRIVE_LETTER = Regex("^[A-Za-z]:")

    /** 本对象自己抛出的人话异常（翻译时原样透传，不二次包装）。 */
    private class EngineIOException(message: String, cause: Throwable? = null) : IOException(message, cause)

    /** 解压摘要：写出的条目数（文件 + 目录）/ 文件总字节 / 被跳过的不安全条目名。 */
    data class ExtractReport(val entries: Int, val bytes: Long, val skippedUnsafe: List<String>)

    /** 待打包的一个文件：包内条目名 + 声明大小（-1 = 未知）+ 打开方式。 */
    data class ZipSource(val entryName: String, val sizeBytes: Long, val open: () -> InputStream)

    /** 按文件名（小写）识别压缩包格式：zip / tar / tar.gz,tgz / tar.bz2,tbz2 / tar.xz,txz / 7z。 */
    fun sniff(fileName: String): ArchiveKind? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".zip") -> ArchiveKind.ZIP
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveKind.TAR_GZ
            lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") -> ArchiveKind.TAR_BZ2
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> ArchiveKind.TAR_XZ
            lower.endsWith(".tar") -> ArchiveKind.TAR
            lower.endsWith(".7z") -> ArchiveKind.SEVEN_Z
            else -> null
        }
    }

    /**
     * 条目名安全闸：拒绝空、含 `..` 段、以 `/` 开头、含 `\\`、含控制字符、
     * Windows 盘符的条目名。`.` 与 `./` 这类指向解压目录自身的条目视为安全
     * （解压时当空操作跳过，不计入不安全清单）。
     */
    fun isSafeEntryName(name: String): Boolean {
        if (name.isEmpty()) return false
        if (name.startsWith('/')) return false
        if (name.indexOf('\\') >= 0) return false
        if (CONTROL_CHARS.containsMatchIn(name)) return false
        val segments = name.split('/')
        if (segments.any { it == ".." || DRIVE_LETTER.containsMatchIn(it) }) return false
        return true
    }

    /** 把条目名规范成解压目录内的相对路径（去空段与 `.` 段、去尾斜杠）；目录自身 → 空串。 */
    private fun relativePathOf(name: String): String =
        name.split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/")

    /**
     * 解压到 [outDir]（已存在的空目录，调用方负责建与删）。
     *
     * 不安全条目跳过并记录；[onEntry] 对每个写出的条目回调其相对路径（工作线程）。
     * 任何失败（含超出 [budgetBytes]）都会删除本次写到 [outDir] 的半成品再抛 [IOException]。
     */
    fun extract(
        archive: File,
        kind: ArchiveKind,
        outDir: File,
        budgetBytes: Long,
        password: CharArray? = null,
        onEntry: (String) -> Unit = {},
    ): ExtractReport {
        require(budgetBytes >= 0L) { "budgetBytes 不能为负：$budgetBytes" }
        if (!archive.isFile) throw EngineIOException("压缩包不存在或无法读取：${archive.name}")
        if (!outDir.isDirectory) throw EngineIOException("解压目标目录不存在：${outDir.absolutePath}")
        var written = 0L
        var entries = 0
        val skipped = ArrayList<String>()
        try {
            openEntries(archive, kind, password).use { source ->
                while (true) {
                    val entry = source.next() ?: break
                    if (!isSafeEntryName(entry.name)) {
                        skipped += entry.name
                        continue
                    }
                    val relative = relativePathOf(entry.name)
                    if (relative.isEmpty()) continue // 目录自身（"./"），空操作。
                    if (entry.kind != EntryKind.FILE && entry.kind != EntryKind.DIRECTORY) {
                        skipped += entry.name
                        continue
                    }
                    val target = resolveInside(outDir, relative)
                    if (entry.kind == EntryKind.DIRECTORY) {
                        ensureDirectory(target, relative)
                        entries++
                        onEntry(relative)
                        continue
                    }
                    ensureDirectory(target.parentFile, relative)
                    written += writeEntry(entry, target, budgetBytes - written, relative)
                    entries++
                    onEntry(relative)
                }
            }
        } catch (error: Throwable) {
            // 半成品不留给调用方猜：先清掉本次写出的内容，再把失败原因翻成人话抛出。
            clearChildren(outDir)
            throw translate(error, kind)
        }
        return ExtractReport(entries = entries, bytes = written, skippedUnsafe = skipped)
    }

    /**
     * 从文件列表创建 zip（目录层级由 [ZipSource.entryName] 中的 `/` 表达）。
     * 进度按条目数回调 [onProgress]（done 从 0 到 total）。
     * 条目名不安全 / 重名、源文件读取中断 → 失败并删除半成品，不产出残缺 zip。
     */
    fun createZip(
        sources: List<ZipSource>,
        out: File,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<Unit> = runCatching {
        if (sources.isEmpty()) throw EngineIOException("没有选择任何文件，未创建压缩包")
        val seen = HashSet<String>()
        val names = sources.map { source ->
            val relative = relativePathOf(source.entryName)
            if (!isSafeEntryName(source.entryName) || relative.isEmpty()) {
                throw EngineIOException("条目名不安全，无法加入压缩包：${source.entryName}")
            }
            if (!seen.add(relative)) throw EngineIOException("压缩包内条目名重复：${source.entryName}")
            relative
        }
        out.parentFile?.let { parent ->
            if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                throw EngineIOException("无法创建输出目录：${parent.absolutePath}")
            }
        }
        if (out.exists() && !out.delete()) throw EngineIOException("无法覆盖已存在的文件：${out.name}")
        try {
            ZipFile(out).use { zip ->
                onProgress(0, sources.size)
                sources.forEachIndexed { index, source ->
                    val parameters = ZipParameters().apply {
                        compressionMethod = CompressionMethod.DEFLATE
                        compressionLevel = CompressionLevel.NORMAL
                        fileNameInZip = names[index]
                        // 流式写入：实际大小在数据描述符里回填，不依赖事先声明。
                        isWriteExtendedLocalFileHeader = true
                    }
                    val counting = CountingInputStream(source.open())
                    counting.use { zip.addStream(it, parameters) }
                    if (source.sizeBytes >= 0L && counting.count != source.sizeBytes) {
                        throw EngineIOException(
                            "源文件「${source.entryName}」在读取过程中体积变化" +
                                "（声明 ${source.sizeBytes}，实得 ${counting.count}），已停止打包",
                        )
                    }
                    onProgress(index + 1, sources.size)
                }
            }
        } catch (error: Throwable) {
            out.delete()
            throw translate(error, ArchiveKind.ZIP)
        }
    }

    // ── 条目源（三种读取器统一成一个顺序遍历）────────────────────────

    private enum class EntryKind { FILE, DIRECTORY, LINK, SPECIAL }

    private class Entry(
        val name: String,
        val kind: EntryKind,
        /** 打开条目数据流；[owned] 为 true 时用完必须关闭，否则绝不能关（顺序流）。 */
        val open: () -> InputStream,
        val owned: Boolean,
    )

    private interface EntrySource : Closeable {
        /** 下一条目；没有更多时返回 null。 */
        fun next(): Entry?
    }

    private fun openEntries(archive: File, kind: ArchiveKind, password: CharArray?): EntrySource = when (kind) {
        ArchiveKind.ZIP -> ZipEntrySource(archive, password)
        ArchiveKind.SEVEN_Z -> SevenZEntrySource(archive)
        ArchiveKind.TAR, ArchiveKind.TAR_GZ, ArchiveKind.TAR_BZ2, ArchiveKind.TAR_XZ -> TarEntrySource.open(archive, kind)
    }

    /** 解码字典内存上限：不超过运行时最大堆的四分之一，且封顶 [DECODER_MEMORY_LIMIT_KIB]。 */
    private fun decoderMemoryLimitKiB(): Int =
        (Runtime.getRuntime().maxMemory() / 4L / 1024L).toInt().coerceIn(DECODER_MEMORY_FLOOR_KIB, DECODER_MEMORY_LIMIT_KIB)

    private class ZipEntrySource(file: File, private val password: CharArray?) : EntrySource {
        private val zip: ZipFile = if (password == null) ZipFile(file) else ZipFile(file, password)
        private val headers: List<FileHeader> = try {
            if (zip.isSplitArchive) {
                throw EngineIOException("分卷 zip 暂不支持，请先在电脑上合并成一个压缩包")
            }
            zip.fileHeaders
        } catch (error: Throwable) {
            zip.close()
            throw translate(error, ArchiveKind.ZIP)
        }
        private var index = 0

        override fun next(): Entry? {
            val header = headers.getOrNull(index++) ?: return null
            val kind = when {
                header.isDirectory -> EntryKind.DIRECTORY
                isUnixSymlink(header) -> EntryKind.LINK
                else -> EntryKind.FILE
            }
            if (kind == EntryKind.FILE && header.isEncrypted && password == null) {
                // 不等 zip4j 在打开流时才报错：先给一句确定的中文原因。
                throw EngineIOException("该 zip 已加密，请输入密码后再解压")
            }
            return Entry(header.fileName, kind, open = { zip.getInputStream(header) }, owned = true)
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
                .setMaxMemoryLimitKiB(decoderMemoryLimitKiB())
                .get()
        } catch (error: Throwable) {
            throw translateSevenZ(error)
        }

        override fun next(): Entry? {
            val entry: SevenZArchiveEntry = try {
                seven.nextEntry ?: return null
            } catch (error: Throwable) {
                throw translateSevenZ(error)
            }
            // commons-compress 的 7z 读取器不解析 Unix 属性位，符号链接条目识别不出来，
            // 会按普通文件写出（内容是链接目标路径的文本），不会真的建出链接。
            val kind = if (entry.isDirectory) EntryKind.DIRECTORY else EntryKind.FILE
            return Entry(entry.name, kind, open = { SevenZEntryStream(seven) }, owned = false)
        }

        override fun close() {
            seven.close()
        }
    }

    /** [SevenZFile] 不是 InputStream：按「当前条目」读数据的薄适配（关闭是空操作，归档流由条目源统一关）。 */
    private class SevenZEntryStream(private val seven: SevenZFile) : InputStream() {
        override fun read(): Int = seven.read()

        override fun read(b: ByteArray, off: Int, len: Int): Int = seven.read(b, off, len)

        override fun close() = Unit
    }

    private class TarEntrySource private constructor(private val tar: TarArchiveInputStream, private val kind: ArchiveKind) : EntrySource {

        override fun next(): Entry? {
            val entry: TarArchiveEntry = try {
                tar.nextEntry ?: return null
            } catch (error: Throwable) {
                throw translate(error, kind)
            }
            val entryKind = when {
                entry.isDirectory -> EntryKind.DIRECTORY
                entry.isSymbolicLink || entry.isLink -> EntryKind.LINK
                entry.isFile -> EntryKind.FILE
                else -> EntryKind.SPECIAL
            }
            return Entry(entry.name, entryKind, open = { tar }, owned = false)
        }

        override fun close() {
            tar.close()
        }

        companion object {
            /** 逐层包上解码器；任一层失败都把已经打开的流关掉再翻译异常。 */
            fun open(file: File, kind: ArchiveKind): TarEntrySource {
                val raw: InputStream = BufferedInputStream(FileInputStream(file), IO_BUFFER_BYTES)
                var decoded: InputStream = raw
                try {
                    decoded = when (kind) {
                        ArchiveKind.TAR -> raw
                        ArchiveKind.TAR_GZ -> GzipCompressorInputStream.builder()
                            .setInputStream(raw)
                            .setDecompressConcatenated(true)
                            .get()

                        ArchiveKind.TAR_BZ2 -> BZip2CompressorInputStream(raw, true)
                        ArchiveKind.TAR_XZ -> XZCompressorInputStream.builder()
                            .setInputStream(raw)
                            .setDecompressConcatenated(false)
                            .setMemoryLimitKiB(decoderMemoryLimitKiB())
                            .get()

                        else -> throw EngineIOException("内部错误：${kind.label} 不是 tar 家族格式")
                    }
                    return TarEntrySource(TarArchiveInputStream(decoded), kind)
                } catch (error: Throwable) {
                    decoded.close()
                    throw translate(error, kind)
                }
            }
        }
    }

    // ── 写出与清理 ──────────────────────────────────────────────────

    /** 第二道防线：规范化真实路径必须仍落在解压目录内（名字规则之外的独立兜底）。 */
    private fun resolveInside(outDir: File, relative: String): File {
        val root = outDir.canonicalFile
        val candidate = File(root, relative).canonicalFile
        if (candidate.path != root.path && !candidate.path.startsWith(root.path + File.separator)) {
            throw EngineIOException("条目「$relative」的写出路径落在解压目录之外，已停止解压")
        }
        return candidate
    }

    private fun ensureDirectory(dir: File?, what: String) {
        if (dir == null) return
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) {
            throw EngineIOException("无法创建目录（$what 的上级目录）")
        }
    }

    /** 写出一个文件条目；超出剩余预算即抛错（越界的那一块不落盘）。 */
    private fun writeEntry(entry: Entry, target: File, remainingBytes: Long, relative: String): Long {
        val input = entry.open()
        try {
            return pumpEntry(input, target, remainingBytes, relative)
        } catch (error: Throwable) {
            target.delete()
            throw error
        } finally {
            // 顺序流（tar / 7z）绝不能关：关掉等于关掉整个压缩包。
            if (entry.owned) input.close()
        }
    }

    private fun pumpEntry(input: InputStream, target: File, remainingBytes: Long, relative: String): Long =
        FileOutputStream(target).use { sink ->
            val buffer = ByteArray(IO_BUFFER_BYTES)
            var count = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                if (read.toLong() > remainingBytes - count) {
                    throw EngineIOException(
                        "解压总量超过预算上限，已停止解压（解压目录内的半成品已清除，目录本身由调用方清理）：$relative",
                    )
                }
                sink.write(buffer, 0, read)
                count += read
            }
            count
        }

    /** 清空目录内的直接子项（目录本身保留，由调用方清理）。 */
    private fun clearChildren(dir: File) {
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** 统计读入的源字节数（源体积与声明比对用）。 */
    private class CountingInputStream(source: InputStream) : java.io.FilterInputStream(source) {
        var count: Long = 0L
            private set

        override fun read(): Int {
            val value = `in`.read()
            if (value >= 0) count++
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = `in`.read(b, off, len)
            if (read > 0) count += read
            return read
        }
    }

    // ── 异常翻译（三方库异常 → 人话 IOException）─────────────────────

    /** 自己抛出的 [EngineIOException] 原样透传；三方库异常按格式翻译。 */
    private fun translate(error: Throwable, kind: ArchiveKind): IOException {
        if (error is EngineIOException) return error
        if (error is OutOfMemoryError) return EngineIOException("解压时内存不足，该压缩包的解压字典过大，已拒绝解析", error)
        if (error is MemoryLimitException || error is org.tukaani.xz.MemoryLimitException) {
            return EngineIOException("压缩包要求的解压字典超过内存上限，已拒绝解析（防字典放大攻击）", error)
        }
        return when (kind) {
            ArchiveKind.SEVEN_Z -> translateSevenZ(error)
            ArchiveKind.ZIP -> translateZip(error)
            else -> EngineIOException("解压 ${kind.label} 失败：${describe(error)}", error)
        }
    }

    /** 7z 专用人话：头部 / 数据读不出来时如实写出「可能已加密」这一常见原因。 */
    private fun translateSevenZ(error: Throwable): IOException = when {
        error is EngineIOException -> error
        error is PasswordRequiredException ->
            EngineIOException("该 7z 已加密，暂不支持加密 7z（请先在电脑上解密后再解压）", error)

        else -> EngineIOException(
            "解压 7z 失败：头部或数据读不出来，常见原因是压缩包已加密（加密 7z 不受支持）或文件已损坏（${describe(error)}）",
            error,
        )
    }

    private fun translateZip(error: Throwable): IOException = when {
        error !is ZipException -> EngineIOException("解压 zip 失败：${describe(error)}", error)
        error.type == ZipException.Type.WRONG_PASSWORD -> EngineIOException("密码错误，请重新输入密码", error)
        error.type == ZipException.Type.CHECKSUM_MISMATCH ->
            EngineIOException("条目校验和不符，压缩包可能已损坏，或密码不正确", error)

        error.type == ZipException.Type.UNSUPPORTED_ENCRYPTION -> EngineIOException("该 zip 使用了不支持的加密方式", error)
        error.type == ZipException.Type.UNKNOWN_COMPRESSION_METHOD -> EngineIOException("该 zip 使用了不支持的压缩算法", error)
        else -> EngineIOException("解压 zip 失败：压缩包结构异常（${describe(error)}）", error)
    }

    private fun describe(error: Throwable): String =
        error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
}
