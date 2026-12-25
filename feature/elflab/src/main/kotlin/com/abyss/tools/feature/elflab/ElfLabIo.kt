package com.abyss.tools.feature.elflab

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import java.io.FileInputStream
import java.io.IOException

/**
 * ELF 检查器的 Android 侧 IO 收口（N-ELF-001，零权限零网络零 shell）。
 *
 * 只读随机访问：SAF / FileProvider 的 content uri 经 [ParcelFileDescriptor] 打开，
 * 用 `Os.lseek` 定位 + 流读（JDK 的 RandomAccessFile 不接受 FileDescriptor 构造，
 * 这是 Android 侧 SAF 随机读的标准做法）。解析全程按偏移读 —— **不整文件入
 * 内存、不落盘暂存**（64 MiB 以上大文件与小区文件同一套路径）。
 */
internal object ElfLabIo {

    /** 一次打开的会话句柄（用完必须 close；页面离开即关）。 */
    class ElfSession internal constructor(
        private val descriptor: ParcelFileDescriptor,
        private val stream: FileInputStream,
        val displayName: String,
        val sizeBytes: Long,
    ) : ElfReader, AutoCloseable {
        override val length: Long get() = sizeBytes

        override fun readAt(offset: Long, size: Int): ByteArray {
            if (offset < 0 || offset >= sizeBytes) return ByteArray(0)
            synchronized(stream) {
                Os.lseek(descriptor.fileDescriptor, offset, OsConstants.SEEK_SET)
                val want = minOf(size.toLong(), sizeBytes - offset).toInt()
                val buffer = ByteArray(want)
                var read = 0
                while (read < want) {
                    val n = stream.read(buffer, read, want - read)
                    if (n < 0) break
                    read += n
                }
                return if (read == want) buffer else buffer.copyOf(read)
            }
        }

        override fun close() {
            runCatching { stream.close() }
            runCatching { descriptor.close() }
        }
    }

    /** 打开 SAF / content uri（读失败如实抛，页面转 Error 态）。 */
    fun open(context: Context, uri: Uri): ElfSession {
        val resolver = context.contentResolver
        val size = querySize(resolver, uri)
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: throw IOException("无法只读打开该文件（提供方拒绝）")
        try {
            val stream = FileInputStream(descriptor.fileDescriptor)
            // 声明大小缺位时用 lseek(SEEK_END→SEEK_CUR) 实测（content provider 可信度兜底）。
            val measured = size ?: run {
                val end = Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_END)
                Os.lseek(descriptor.fileDescriptor, 0, OsConstants.SEEK_SET)
                end
            }
            if (measured < 0) throw IOException("读不到文件大小（提供方异常）")
            return ElfSession(
                descriptor = descriptor,
                stream = stream,
                displayName = queryName(resolver, uri) ?: "elf",
                sizeBytes = measured,
            )
        } catch (error: Throwable) {
            runCatching { descriptor.close() }
            throw error
        }
    }

    private fun queryName(resolver: android.content.ContentResolver, uri: Uri): String? =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }

    private fun querySize(resolver: android.content.ContentResolver, uri: Uri): Long? =
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else null
        }

    /** 结构报告文本（导出用；超大文件只列前 N 项并如实标注）。 */
    fun buildReport(file: ElfParser.ElfFile): String = buildString {
        appendLine("ELF 静态检查报告（深渊工具 N-ELF-001 · 只做静态检查）")
        appendLine()
        appendLine("class: ${if (file.is64) "ELF64" else "ELF32"}")
        appendLine("字节序: ${if (file.littleEndian) "小端" else "大端"}")
        appendLine("ABI: ${file.osabi}")
        appendLine("机器: ${file.machineName} (${file.machineCode})")
        appendLine("类型: ${file.typeName}")
        appendLine("入口: 0x${file.entry.toString(16)}")
        appendLine("节区数: ${file.sections.size} · 程序头数: ${file.programs.size}")
        if (file.truncated) appendLine("警告: 文件截断，仅解析到截断点前的完整结构")
        if (file.invalidSectionNames) appendLine("警告: 节名表越界，部分节名显示 <invalid>")
        file.soname?.let { appendLine("SONAME: $it") }
        if (file.needed.isNotEmpty()) {
            appendLine("依赖 (DT_NEEDED):")
            file.needed.forEach { appendLine("  $it") }
        }
        file.androidIdent?.let { appendLine("Android ident: $it") }
        if (file.unsupportedRelocations.isNotEmpty()) {
            appendLine("不支持解析的重定位节（如实标注）: ${file.unsupportedRelocations.joinToString("、")}")
        }
        appendLine()
        appendLine("== 节区 ==")
        file.sections.forEach {
            appendLine(
                "[%2d] %-24s %-12s off=0x%-8x size=%-8d flags=0x%x".format(
                    it.index, it.name, it.typeName, it.offset, it.size, it.flags,
                ),
            )
        }
        appendLine()
        appendLine("== 程序头 ==")
        file.programs.forEach {
            appendLine(
                "%-12s off=0x%-8x vaddr=0x%-10x filesz=%-8d memsz=%d".format(
                    it.typeName, it.offset, it.vaddr, it.filesz, it.memsz,
                ),
            )
        }
        appendLine()
        appendLine("== 符号（前 500 项）==")
        file.symbols.take(500).forEach {
            appendLine("%-10s %-8s %-24s val=0x%-10x size=%-6d 节=%s".format(it.bind, it.type, it.name, it.value, it.size, it.sectionName))
        }
        if (file.symbols.size > 500) appendLine("… 共 ${file.symbols.size} 项（导出截断）")
        appendLine()
        appendLine("== 重定位（前 500 项）==")
        file.relocations.take(500).forEach {
            appendLine(
                "[%s] off=0x%-8x %-22s sym=%s%s".format(
                    it.sectionName, it.offset, it.typeName, it.symbolName ?: "#${it.symbolIndex}",
                    it.addend?.let { a -> " addend=$a" } ?: "",
                ),
            )
        }
        if (file.relocations.size > 500) appendLine("… 共 ${file.relocations.size} 项（导出截断）")
    }.trimEnd() + "\n"
}
