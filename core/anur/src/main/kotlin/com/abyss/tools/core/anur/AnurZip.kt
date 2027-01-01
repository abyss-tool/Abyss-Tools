package com.abyss.tools.core.anur

import java.util.zip.CRC32
import java.util.zip.Inflater

/**
 * 包内错误（DC-022）。每条都是人话，UI 直接展示；异常消息保留技术细节。
 */
enum class AnurPackageError(val label: String) {
    EMPTY("空文件"),
    NOT_ANUR("不是 ANUR-1 模块包"),
    TOO_LARGE("包超过 8 MiB"),
    TOO_MANY_ENTRIES("包内文件过多"),
    BAD_PATH("包内有不安全的路径"),
    DUPLICATE_ENTRY("包内有重名文件"),
    UNSUPPORTED_ENTRY("包内有不允许的条目类型"),
    UNEXPECTED_ENTRY("包内有白名单之外的文件"),
    ENTRY_TOO_LARGE("包内文件过大"),
    ZIP_BOMB("压缩比异常，疑似解压炸弹"),
    CORRUPT_ENTRY("包内文件损坏"),
    BAD_MANIFEST("manifest.json 不合法"),
    BAD_HASH_LIST("hashes.sha256 缺失或格式错误"),
    HASH_MISMATCH("文件哈希与 hashes.sha256 不符"),
    BAD_SIGNATURE("作者签名缺失或无效"),
}

open class AnurPackageException(val error: AnurPackageError, message: String) : Exception(message)

/**
 * 路径规则（包内文件名）。合法返回 null，否则返回人话原因。
 *
 * 规范只有一条：文件名就是相对包根的路径。绝对路径、反斜杠、盘符、`..`、空段、
 * 控制字符、隐藏文件（点开头）一律拒绝 —— Android 的 libcore 解压曾因 `..` 写到
 * 目标目录之外出过事故（Zip Path Traversal），这里在解压之前就把路堵死。
 */
object AnurPaths {
    private val SEGMENT = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")

    fun check(name: String): String? {
        if (name.isEmpty()) return "空路径"
        if (name.length > AnurSpec.MAX_PATH_LENGTH) return "路径超过 ${AnurSpec.MAX_PATH_LENGTH} 字符"
        if (name.startsWith('/')) return "必须是相对包根的路径"
        if ('\\' in name) return "路径分隔符只能是正斜杠"
        if (':' in name) return "路径不能含盘符或冒号"
        if (name.any { it.isISOControl() || it == '\uFFFD' || it.isWhitespace() }) return "路径含控制字符、空白或替换字符"
        if (name.endsWith("/")) return "不允许目录条目"
        if ("//" in name) return "路径含空段"
        val segments = name.split('/')
        segments.forEach { seg ->
            if (!SEGMENT.matches(seg)) return "段「$seg」不合法（字母或数字开头，只含字母 / 数字 / _ . -，不超过 64 字符）"
        }
        return null
    }

    fun extensionOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return if (ext.isEmpty()) "" else ".$ext"
    }
}

/**
 * 极简 ZIP 读取：自己解析中央目录（`java.util.zip.ZipInputStream` 拿不到外部属性，
 * 也就查不出符号链接；`ZipFile` 又要求落盘成文件）。模块包 ≤ 8 MiB，整包读进内存
 * 逐条解析最简单也最可控。
 *
 * 拒绝的 ZIP 特性（模块包用不到，且都是历史上的攻击面）：ZIP64、分卷、加密、
 * 增强压缩（enhanced deflation）、中央目录加密、尾部多余数据、目录条目、符号链接。
 */
internal object AnurZip {

    private const val EOCD_SIG = 0x06054b50L
    private const val CEN_SIG = 0x02014b50L
    private const val LOC_SIG = 0x04034b50L
    private const val EOCD_LEN = 22
    private const val CEN_LEN = 46
    private const val LOC_LEN = 30

    /** flags 允许位：bit1-2（deflate 选项）、bit3（数据描述符）、bit11（UTF-8 名）。 */
    private const val FLAGS_ALLOWED = 0x080E
    private const val FLAG_DATA_DESCRIPTOR = 1 shl 3

    const val METHOD_STORED = 0
    const val METHOD_DEFLATED = 8

    /** Unix 文件类型位（external attributes 高 16 位 >> 12）：0o10 = 常规文件，0o12 = 符号链接。 */
    private const val UNIX_REGULAR = 8
    private const val UNIX_SYMLINK = 10

    class CentralEntry(
        val name: String,
        val method: Int,
        val flags: Int,
        val crc: Long,
        val compSize: Long,
        val size: Long,
        val localOffset: Long,
        val unixType: Int,
    ) {
        val isSymlink: Boolean get() = unixType == UNIX_SYMLINK
        val isRegularFile: Boolean get() = unixType == 0 || unixType == UNIX_REGULAR
    }

    class BadZip(message: String) : AnurPackageException(AnurPackageError.NOT_ANUR, message)

    private fun u16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or
            ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or
            ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun decodeName(b: ByteArray, off: Int, len: Int): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(b, off, len)).toString()
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw BadZip("条目名不是合法 UTF-8")
    }

    /** 读中央目录：返回按归档顺序排列的条目（即「谁是第一个条目」的唯一依据）与归档注释。 */
    fun readCentralDirectory(bytes: ByteArray): Pair<List<CentralEntry>, String> {
        if (bytes.size < EOCD_LEN) throw BadZip("文件过短，不是 ZIP")
        var eocd = -1
        var i = bytes.size - EOCD_LEN
        val floor = maxOf(0, bytes.size - EOCD_LEN - 0xFFFF)
        while (i >= floor) {
            if (u32(bytes, i) == EOCD_SIG) {
                eocd = i
                break
            }
            i--
        }
        if (eocd < 0) throw BadZip("找不到 ZIP 中央目录结束记录")
        val diskNumber = u16(bytes, eocd + 4)
        val cdDisk = u16(bytes, eocd + 6)
        val entriesOnDisk = u16(bytes, eocd + 8)
        val entriesTotal = u16(bytes, eocd + 10)
        val cdSize = u32(bytes, eocd + 12)
        val cdOffset = u32(bytes, eocd + 16)
        val commentLen = u16(bytes, eocd + 20)

        if (eocd + EOCD_LEN + commentLen != bytes.size) throw BadZip("ZIP 末尾有多余数据")
        if (diskNumber != 0 || cdDisk != 0 || entriesOnDisk != entriesTotal) throw BadZip("不支持分卷 ZIP")
        if (entriesTotal == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) throw BadZip("不支持 ZIP64")
        if (cdOffset < 0 || cdOffset + cdSize != eocd.toLong()) throw BadZip("中央目录位置与结束记录不一致")
        if (entriesTotal == 0) throw BadZip("ZIP 内没有任何条目")

        val comment = decodeName(bytes, eocd + EOCD_LEN, commentLen)
        val entries = ArrayList<CentralEntry>(entriesTotal)
        var pos = cdOffset.toInt()
        repeat(entriesTotal) {
            if (pos + CEN_LEN > eocd) throw BadZip("中央目录条目越界")
            if (u32(bytes, pos) != CEN_SIG) throw BadZip("中央目录条目签名错误")
            val flags = u16(bytes, pos + 8)
            val method = u16(bytes, pos + 10)
            val crc = u32(bytes, pos + 16)
            val compSize = u32(bytes, pos + 20)
            val size = u32(bytes, pos + 24)
            val nameLen = u16(bytes, pos + 28)
            val extraLen = u16(bytes, pos + 30)
            val entryCommentLen = u16(bytes, pos + 32)
            val diskStart = u16(bytes, pos + 34)
            val extAttrs = u32(bytes, pos + 38)
            val localOffset = u32(bytes, pos + 42)
            if (flags and FLAGS_ALLOWED.inv() != 0) {
                throw BadZip("不支持的 ZIP 标志位 0x${flags.toString(16)}（加密 / 增强压缩 / 中央目录加密）")
            }
            if (method != METHOD_STORED && method != METHOD_DEFLATED) throw BadZip("不支持的压缩方法 $method")
            if (diskStart != 0) throw BadZip("不支持分卷 ZIP")
            // 高 16 位是 Unix mode，其中 >> 12 是文件类型；DOS（host=0）归档该位为 0。
            val unixType = ((extAttrs ushr 16) ushr 12).toInt() and 0xF
            val name = decodeName(bytes, pos + CEN_LEN, nameLen)
            entries += CentralEntry(
                name = name,
                method = method,
                flags = flags,
                crc = crc,
                compSize = compSize,
                size = size,
                localOffset = localOffset,
                unixType = unixType,
            )
            pos += CEN_LEN + nameLen + extraLen + entryCommentLen
        }
        return entries to comment
    }

    /** 取出一条目的原始字节（按中央目录声明的长度有界解压，CRC / 长度不符即抛错）。 */
    fun extract(bytes: ByteArray, e: CentralEntry, maxBytes: Long): ByteArray {
        if (e.size > maxBytes) {
            throw AnurPackageException(AnurPackageError.ENTRY_TOO_LARGE, "${e.name} 解压后 ${e.size} 字节，超过上限 $maxBytes")
        }
        val off = e.localOffset
        if (off + LOC_LEN > bytes.size || u32(bytes, off.toInt()) != LOC_SIG) {
            throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name} 的本地文件头缺失")
        }
        val localFlags = u16(bytes, off.toInt() + 6)
        val localMethod = u16(bytes, off.toInt() + 8)
        val localCompSize = u32(bytes, off.toInt() + 18)
        val localSize = u32(bytes, off.toInt() + 22)
        val nameLen = u16(bytes, off.toInt() + 26)
        val extraLen = u16(bytes, off.toInt() + 28)
        val dataStart = (off + LOC_LEN + nameLen + extraLen).toInt()
        if (dataStart + e.compSize > bytes.size) throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name} 的数据越界")
        val localName = decodeName(bytes, off.toInt() + LOC_LEN, nameLen)
        if (localName != e.name || localMethod != e.method ||
            (localFlags and FLAG_DATA_DESCRIPTOR.inv()) != (e.flags and FLAG_DATA_DESCRIPTOR.inv())
        ) {
            throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name} 的本地头与中央目录不一致")
        }
        // 没有数据描述符时，本地头必须已经给出完整长度；声称不一致说明归档被改过。
        if (e.flags and FLAG_DATA_DESCRIPTOR == 0 && (localCompSize != e.compSize || localSize != e.size)) {
            throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name} 的本地头长度与中央目录不一致")
        }

        val out: ByteArray
        if (e.method == METHOD_STORED) {
            if (e.compSize != e.size) {
                throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：STORED 条目压缩前后长度不等")
            }
            out = bytes.copyOfRange(dataStart, dataStart + e.compSize.toInt())
        } else {
            // 至少 1 字节的缓冲：零长度条目也要把流读到结尾，才能确认它真的是空的
            val buffer = ByteArray(maxOf(1L, e.size).toInt())
            // ZIP 里的 deflate 是裸流（没有 zlib 头和校验尾），nowrap 必须为 true，否则一解就报格式错误
            val inflater = Inflater(true)
            try {
                inflater.setInput(bytes, dataStart, e.compSize.toInt())
                var written = 0
                var stalled = 0
                while (!inflater.finished()) {
                    val n = inflater.inflate(buffer, written, buffer.size - written)
                    written += n
                    if (n > 0) {
                        stalled = 0
                        continue
                    }
                    if (inflater.finished()) break
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：压缩流不完整")
                    }
                    if (written >= buffer.size) {
                        throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：解压后超过声明长度")
                    }
                    // 没写出数据却既不缺输入也不结束：只可能是对端声明长度偏大
                    if (++stalled > 2) {
                        throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：压缩流无法推进")
                    }
                }
                if (written.toLong() != e.size) {
                    throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：解压长度 $written 与声明 ${e.size} 不符")
                }
                out = if (written == buffer.size) buffer else buffer.copyOf(written)
            } catch (e1: java.util.zip.DataFormatException) {
                throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：压缩数据格式错误")
            } finally {
                inflater.end()
            }
        }
        val crc = CRC32()
        crc.update(out)
        if (crc.value != e.crc) throw AnurPackageException(AnurPackageError.CORRUPT_ENTRY, "${e.name}：CRC 不符")
        return out
    }
}
