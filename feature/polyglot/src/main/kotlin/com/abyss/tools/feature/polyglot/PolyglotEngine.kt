package com.abyss.tools.feature.polyglot

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.abs

// ── 小端整数读写 ───────────────────────────────────────────────────────────

internal fun u16(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

internal fun u32(bytes: ByteArray, offset: Int): Long =
    (bytes[offset].toLong() and 0xFFL) or
        ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
        ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
        ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

internal fun putU32(bytes: ByteArray, offset: Int, value: Long) {
    repeat(4) { index ->
        bytes[offset + index] = ((value ushr (8 * index)) and 0xFFL).toByte()
    }
}

internal const val SIG_EOCD = 0x06054b50L
internal const val SIG_CDH = 0x02014b50L
internal const val SIG_LFH = 0x04034b50L
internal const val SIG_ZIP64_LOCATOR = 0x07064b50L

// ── 宿主轨校验 ─────────────────────────────────────────────────────────────

/**
 * 宿主前置条件与产物宿主区段校验（Spec 4.1 / C7）。
 *
 * 关键前提：产物尾部追加了 ZIP，末尾是 EOCD —— 结束标记不在文件末尾。
 * 因此校验永远只看 [0, hostLen) 区段：头部窗口 + 以 hostLen 结尾的尾部窗口。
 */
object HostRules {
    private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val JPEG_MAGIC = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
    private val GIF87 = "GIF87a".toByteArray(Charsets.US_ASCII)
    private val GIF89 = "GIF89a".toByteArray(Charsets.US_ASCII)
    private val IEND = byteArrayOf(0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44)
    private val PDF_HEAD = "%PDF".toByteArray(Charsets.US_ASCII)
    private val PDF_TAIL = "%%EOF".toByteArray(Charsets.US_ASCII)
    private val RIFF = "RIFF".toByteArray(Charsets.US_ASCII)
    private val WEBP = "WEBP".toByteArray(Charsets.US_ASCII)
    private val WAVE = "WAVE".toByteArray(Charsets.US_ASCII)

    private const val HEAD_WINDOW = 1024L
    private const val TAIL_WINDOW = 4096L

    /** 拼接前校验宿主源文件：源文件末尾即宿主末尾。 */
    fun validateSource(format: HostFormat, file: File) {
        RandomAccessFile(file, "r").use { raf ->
            validateRegion(format, raf, file.length())
        }
    }

    /** 生成后校验产物中的宿主区段 [0, hostLen)，绝不读产物末尾。 */
    fun validateRegion(format: HostFormat, raf: RandomAccessFile, hostLen: Long) {
        if (hostLen <= 0) throw PolyglotException("宿主文件为空")
        val headLength = minOf(hostLen, HEAD_WINDOW).toInt()
        val tailLength = minOf(hostLen, TAIL_WINDOW).toInt()
        val head = ByteArray(headLength)
        raf.seek(0)
        raf.readFully(head)
        val tail = ByteArray(tailLength)
        raf.seek(hostLen - tailLength)
        raf.readFully(tail)
        validate(format, head, tail, hostLen)
    }

    fun validate(format: HostFormat, head: ByteArray, tail: ByteArray, hostLen: Long) {
        when (format) {
            HostFormat.PNG -> {
                requireStartsWith(head, PNG_MAGIC, "PNG 魔数缺失")
                requireIend(tail)
            }

            HostFormat.JPEG -> {
                requireStartsWith(head, JPEG_MAGIC, "JPEG 魔数缺失")
                requireEoi(tail)
            }

            HostFormat.GIF -> {
                if (!startsWith(head, GIF87) && !startsWith(head, GIF89)) {
                    throw PolyglotException("GIF 魔数缺失")
                }
                if (tail.isEmpty() || tail.last() != 0x3B.toByte()) {
                    throw PolyglotException("GIF trailer 缺失")
                }
            }

            HostFormat.PDF -> {
                if (indexOf(head, PDF_HEAD) < 0) throw PolyglotException("PDF 头缺失")
                if (indexOf(tail, PDF_TAIL) < 0) throw PolyglotException("PDF 结束标记缺失")
            }

            HostFormat.BMP -> {
                if (head.size < 6 || head[0] != 'B'.code.toByte() || head[1] != 'M'.code.toByte()) {
                    throw PolyglotException("BMP 魔数缺失")
                }
                val declared = u32(head, 2)
                if (declared != 0L && declared != hostLen) {
                    throw PolyglotException("BMP size 字段不自洽")
                }
            }

            HostFormat.WEBP -> requireRiff(head, WEBP, hostLen, "WebP")
            HostFormat.WAV -> requireRiff(head, WAVE, hostLen, "WAV")
            HostFormat.EXE -> throw PolyglotException("首版不支持 EXE 类宿主")
        }
    }

    private fun requireRiff(head: ByteArray, form: ByteArray, hostLen: Long, label: String) {
        if (!startsWith(head, RIFF)) throw PolyglotException("$label RIFF 头缺失")
        if (!startsWithAt(head, 8, form)) throw PolyglotException("$label 格式标识缺失")
        val declared = u32(head, 4)
        // C6 硬约束：ckSize 界定 RIFF 容器边界，必须等于宿主长度 - 8，禁止回写
        if (declared != hostLen - 8) throw PolyglotException("$label ckSize 不自洽")
    }

    private fun requireStartsWith(bytes: ByteArray, magic: ByteArray, message: String) {
        if (!startsWith(bytes, magic)) throw PolyglotException(message)
    }

    private fun requireIend(tail: ByteArray) {
        if (tail.size < 12) throw PolyglotException("PNG 宿主区段缺少 IEND")
        if (!startsWithAt(tail, tail.size - 12, IEND)) {
            throw PolyglotException("PNG 宿主区段缺少 IEND")
        }
    }

    private fun requireEoi(tail: ByteArray) {
        for (index in tail.size - 2 downTo 0) {
            if (tail[index] == 0xFF.toByte() && tail[index + 1] == 0xD9.toByte()) return
        }
        throw PolyglotException("JPEG 宿主区段缺少 EOI")
    }

    private fun startsWith(bytes: ByteArray, magic: ByteArray): Boolean =
        startsWithAt(bytes, 0, magic)

    private fun startsWithAt(bytes: ByteArray, offset: Int, magic: ByteArray): Boolean {
        if (offset < 0 || bytes.size - offset < magic.size) return false
        return magic.indices.all { bytes[offset + it] == magic[it] }
    }

    private fun indexOf(bytes: ByteArray, pattern: ByteArray): Int {
        if (pattern.isEmpty() || bytes.size < pattern.size) return -1
        for (start in 0..bytes.size - pattern.size) {
            var matched = true
            for (offset in pattern.indices) {
                if (bytes[start + offset] != pattern[offset]) {
                    matched = false
                    break
                }
            }
            if (matched) return start
        }
        return -1
    }
}

// ── ZIP 结构解析 ───────────────────────────────────────────────────────────

data class ZipEntryInfo(
    val name: String,
    val localHeaderOffset: Long,
)

data class ZipCentralDirectory(
    val eocdOffset: Long,
    val cdOffset: Long,
    val cdSize: Long,
    val totalEntries: Int,
    val commentLength: Int,
    val entries: List<ZipEntryInfo>,
)

/**
 * 尾部倒扫 EOCD → 回溯中央目录（Spec 1.2 / 3.3 步骤 0-2）。
 *
 * C8 硬策略：首版不支持 ZIP64 / 超大产物 —— 发现 0xFFFFFFFF 占位字段、
 * ZIP64 locator 或超限文件即抛异常，不做任何半成品修正。
 */
object ZipStructure {
    const val MAX_EOCD_SEARCH = 22 + 65535
    const val MAX_FILE_LEN = 0xFFFFFFFFL - (1L shl 20)

    fun parse(raf: RandomAccessFile): ZipCentralDirectory {
        val length = raf.length()
        if (length > MAX_FILE_LEN) throw PolyglotException("首版暂不支持超大压缩包")
        if (length < 22) throw PolyglotException("压缩包过小，未找到 EOCD")

        val windowLength = minOf(length, MAX_EOCD_SEARCH.toLong()).toInt()
        val windowStart = length - windowLength
        val window = ByteArray(windowLength)
        raf.seek(windowStart)
        raf.readFully(window)

        // 倒扫 EOCD：1 字节步进，不能用长步长跳过可能的签名
        var eocd = window.size - 22
        while (eocd >= 0 && u32(window, eocd) != SIG_EOCD) eocd--
        if (eocd < 0) throw PolyglotException("未找到 EOCD")

        val commentLength = u16(window, eocd + 20)
        if (window.size - (eocd + 22) != commentLength) {
            throw PolyglotException("EOCD 注释长度不自洽")
        }

        // 步骤 0：ZIP64 / 超大产物硬拒绝（不做 extra 穿透修正）
        if (u32(window, eocd + 12) == 0xFFFFFFFFL || u32(window, eocd + 16) == 0xFFFFFFFFL) {
            throw PolyglotException("首版暂不支持超大压缩包")
        }
        if (eocd >= 20 && u32(window, eocd - 20) == SIG_ZIP64_LOCATOR) {
            throw PolyglotException("首版暂不支持超大压缩包")
        }
        val totalEntries = u16(window, eocd + 10)
        if (totalEntries == 0xFFFF) throw PolyglotException("首版暂不支持超大压缩包")

        val cdSize = u32(window, eocd + 12)
        val cdOffset = u32(window, eocd + 16)
        val eocdOffset = windowStart + eocd
        val actualCd = eocdOffset - cdSize
        if (actualCd < 0) throw PolyglotException("中央目录偏移异常")
        if (cdOffset > actualCd) throw PolyglotException("中央目录偏移异常")

        val entries = ArrayList<ZipEntryInfo>(totalEntries)
        var cursor = actualCd
        repeat(totalEntries) {
            raf.seek(cursor)
            val header = ByteArray(46)
            raf.readFully(header)
            if (u32(header, 0) != SIG_CDH) throw PolyglotException("中央目录项签名异常")
            val nameLength = u16(header, 28)
            val extraLength = u16(header, 30)
            val entryCommentLength = u16(header, 32)
            val localHeaderOffset = u32(header, 42)
            if (localHeaderOffset == 0xFFFFFFFFL) throw PolyglotException("首版暂不支持超大压缩包")

            val nameBytes = ByteArray(nameLength)
            raf.readFully(nameBytes)
            skipFully(raf, extraLength + entryCommentLength)
            entries += ZipEntryInfo(String(nameBytes, Charsets.UTF_8), localHeaderOffset)
            cursor += 46 + nameLength + extraLength + entryCommentLength
        }
        if (cursor != eocdOffset) throw PolyglotException("中央目录长度不自洽")

        return ZipCentralDirectory(
            eocdOffset = eocdOffset,
            cdOffset = cdOffset,
            cdSize = cdSize,
            totalEntries = totalEntries,
            commentLength = commentLength,
            entries = entries,
        )
    }

    private fun skipFully(raf: RandomAccessFile, count: Int) {
        var remaining = count
        while (remaining > 0) {
            val skipped = raf.skipBytes(remaining)
            if (skipped <= 0) throw PolyglotException("压缩包意外截断")
            remaining -= skipped
        }
    }
}

/** 附加容器的最小结构要求（JAR 需 manifest，APK 需 manifest + dex）。 */
object AttachmentRules {
    fun validate(format: AttachmentFormat, directory: ZipCentralDirectory) {
        val names = directory.entries.map { it.name }.toSet()
        val problem = format.problem(names)
        if (problem != null) throw PolyglotException(problem)
    }
}

// ── ZIP 偏移修正 ───────────────────────────────────────────────────────────

data class ZipPatchResult(
    val prefix: Long,
    val entryCount: Int,
)

/**
 * 字节级偏移修正（Spec 3.3）：前导数据使 ZIP 内部绝对偏移整体后移，
 * 解析器容错不是承诺 —— 这里直接把产物字节改对。
 *
 * hostLen 仅用于交叉校验，实际修正量以 prefix = actualCd - recordedCdOffset 为准。
 */
object ZipOffsetPatcher {
    private const val PREFIX_TOLERANCE = 1024L * 1024L

    fun patch(raf: RandomAccessFile, hostLen: Long, directory: ZipCentralDirectory): ZipPatchResult {
        val prefix = (directory.eocdOffset - directory.cdSize) - directory.cdOffset
        if (prefix < 0) throw PolyglotException("前缀偏移异常")
        if (abs(prefix - hostLen) > PREFIX_TOLERANCE) {
            throw PolyglotException("前缀与宿主长度不符")
        }

        var cursor = directory.cdOffset + prefix
        repeat(directory.totalEntries) {
            raf.seek(cursor)
            val header = ByteArray(46)
            raf.readFully(header)
            if (u32(header, 0) != SIG_CDH) throw PolyglotException("中央目录项签名异常")
            val nameLength = u16(header, 28)
            val extraLength = u16(header, 30)
            val entryCommentLength = u16(header, 32)
            val localHeaderOffset = u32(header, 42)
            if (localHeaderOffset == 0xFFFFFFFFL) throw PolyglotException("首版暂不支持超大压缩包")

            raf.seek(cursor + 42)
            writeU32(raf, localHeaderOffset + prefix)
            cursor += 46 + nameLength + extraLength + entryCommentLength
        }

        raf.seek(directory.eocdOffset + 16)
        writeU32(raf, directory.cdOffset + prefix)

        // 步骤 5：逐个跳验本地文件头，任一不符即判失败
        directory.entries.forEach { entry ->
            raf.seek(entry.localHeaderOffset + prefix)
            val signature = ByteArray(4)
            raf.readFully(signature)
            if (u32(signature, 0) != SIG_LFH) {
                throw PolyglotException("本地文件头校验失败")
            }
        }
        return ZipPatchResult(prefix = prefix, entryCount = directory.totalEntries)
    }

    private fun writeU32(raf: RandomAccessFile, value: Long) {
        val buffer = ByteArray(4)
        putU32(buffer, 0, value)
        raf.write(buffer)
    }
}

// ── 双轨有效性检测 ─────────────────────────────────────────────────────────

data class PolyglotDetection(
    val hostTrack: String,
    val zipTrack: String,
    val entryCount: Int,
    val prefix: Long,
)

/** Spec 第 4 节：宿主轨与 ZIP 轨各自独立给结论，禁止只读文件头判定。 */
object PolyglotDetector {
    fun detect(raf: RandomAccessFile, format: HostFormat, hostLen: Long): PolyglotDetection {
        HostRules.validateRegion(format, raf, hostLen)
        val directory = ZipStructure.parse(raf)
        if (hostLen > directory.cdOffset) {
            throw PolyglotException("宿主区段与 ZIP 中央目录重叠")
        }
        directory.entries.forEach { entry ->
            raf.seek(entry.localHeaderOffset)
            val signature = ByteArray(4)
            raf.readFully(signature)
            if (u32(signature, 0) != SIG_LFH) {
                throw PolyglotException("本地文件头校验失败")
            }
        }
        if (directory.entries.size != directory.totalEntries) {
            throw PolyglotException("条目数不自洽")
        }
        return PolyglotDetection(
            hostTrack = hostTrack(format),
            zipTrack = "压缩包目录检测通过 · 按 ZipFile 可打开（共 ${directory.totalEntries} 个条目）",
            entryCount = directory.totalEntries,
            prefix = directory.cdOffset - hostLen,
        )
    }

    private fun hostTrack(format: HostFormat): String = when (format) {
        HostFormat.PNG -> "图片头检测通过 · 宿主区段 IEND 完整 · 按 PNG 解析器可打开"
        HostFormat.JPEG -> "图片头检测通过 · 宿主区段 EOI 完整 · 按 JPEG 解析器可打开"
        HostFormat.GIF -> "图片头检测通过 · 宿主区段 trailer 完整 · 按 GIF 解析器可打开"
        HostFormat.PDF -> "文档头检测通过 · 宿主区段 %%EOF 完整 · 按 PDF 解析器可打开"
        HostFormat.BMP -> "图片头检测通过 · size 字段自洽 · 按 BMP 解析器可打开"
        HostFormat.WEBP -> "RIFF 头检测通过 · ckSize 未回写 · 按 WebP 解析器可打开"
        HostFormat.WAV -> "RIFF 头检测通过 · ckSize 未回写 · 按 WAV 解析器可打开"
        HostFormat.EXE -> throw PolyglotException("首版不支持 EXE 类宿主")
    }
}

// ── 生成管线门面 ───────────────────────────────────────────────────────────

/** 拼接 / 修正 / 检测三步分离，供 UI 状态机逐段展示。 */
object PolyglotEngine {
    private const val BUFFER_SIZE = 64 * 1024

    /** 拼接前校验：宿主结构 + 附加容器结构 + 总大小（C8 提前拒绝）。 */
    fun validateInputs(
        hostFormat: HostFormat,
        hostFile: File,
        attachmentFormat: AttachmentFormat,
        attachmentFile: File,
    ) {
        HostRules.validateSource(hostFormat, hostFile)
        if (hostFile.length() + attachmentFile.length() > ZipStructure.MAX_FILE_LEN) {
            throw PolyglotException("首版暂不支持超大压缩包")
        }
        RandomAccessFile(attachmentFile, "r").use { raf ->
            AttachmentRules.validate(attachmentFormat, ZipStructure.parse(raf))
        }
    }

    /** 3.2 流式拼接：锚点在前，固定 64 KiB 缓冲，禁止整文件读入内存。返回 hostLen。 */
    fun concatenate(hostFile: File, attachmentFile: File, output: File): Long {
        var hostLength = 0L
        FileOutputStream(output).use { sink ->
            val buffer = ByteArray(BUFFER_SIZE)
            FileInputStream(hostFile).use { source ->
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                    hostLength += read
                }
            }
            FileInputStream(attachmentFile).use { source ->
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                }
            }
        }
        return hostLength
    }

    /** 3.3 偏移修正（可靠模式默认步骤，非可选项）。 */
    fun patchOffsets(file: File, hostLen: Long): ZipPatchResult =
        RandomAccessFile(file, "rw").use { raf ->
            ZipOffsetPatcher.patch(raf, hostLen, ZipStructure.parse(raf))
        }

    /** 第 4 节双轨检测。 */
    fun detect(file: File, hostFormat: HostFormat, hostLen: Long): PolyglotDetection =
        RandomAccessFile(file, "r").use { raf ->
            PolyglotDetector.detect(raf, hostFormat, hostLen)
        }
}
