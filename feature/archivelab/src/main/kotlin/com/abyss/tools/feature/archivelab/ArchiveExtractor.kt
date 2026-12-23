package com.abyss.tools.feature.archivelab

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** 解压进度快照（按条目与字节两个维度上报）。 */
internal data class ExtractProgress(
    /** 正在处理的条目序号，从 1 起。 */
    val currentEntry: Int,
    val totalEntries: Int,
    val currentName: String,
    /** 本次解压累计写出的字节数。 */
    val bytesDone: Long,
)

/** 解压完成摘要（页面据此渲染结果卡与分享入口）。 */
internal data class ExtractSummary(
    val files: List<ExtractedFile>,
    val directoryCount: Int,
    val skippedLinks: Int,
    val skippedSpecial: Int,
    val totalBytes: Long,
)

/** 一个已写出的文件：相对解压目录的路径 + 实际字节数。 */
internal data class ExtractedFile(
    val relativePath: String,
    val size: Long,
)

/**
 * 解出目标目录内的真实文件路径，并断言它仍在目录内。
 *
 * 安全闸已经拒绝过 `..` / 绝对路径 / 反斜杠；这里用规范化真实路径再判一次，
 * 是独立于名字规则的第二道防线（调用方传入任何相对路径都安全）。
 */
internal fun resolveOutputFile(targetDir: File, relativePath: String): File {
    val root = targetDir.canonicalFile
    val candidate = File(root, relativePath).canonicalFile
    val rootPrefix = root.path + File.separator
    if (!candidate.path.startsWith(rootPrefix)) {
        throw ArchiveLabException(
            ArchiveLabException.Code.PATH_UNSAFE,
            "条目「$relativePath」的写出路径落在解压目录之外，已停止解压",
        )
    }
    return candidate
}

/**
 * 解压编排（纯 JVM）：按 [ArchiveEntryGuard] 的判定结果逐条目写出。
 *
 * 契约：
 *  - 判定未通过、缺密码 → 直接抛异常，一个字节都不写；
 *  - 第二遍遍历读到的条目必须与清单逐条一致（名字与形态），对不上即坏档；
 *  - 真正写出的每个字节过 [ExtractBudget]，越界即停；
 *  - 任何失败（含取消）都清理解压目录里的半成品，绝不留部分结果。
 */
internal object ArchiveExtractor {
    private const val PROGRESS_STEP_BYTES: Long = 256L * 1024

    /**
     * @param targetDir 本次解压的专属目录（必须是新建的空目录，失败时整个清空）
     * @param fallbackName gzip 单文件在头部没带原文件名时使用的输出名
     * @param isCancelled 每读一块数据查询一次，返回 true 即取消
     * @param onProgress 进度回调（在工作线程上调用，已按条目与 256 KiB 节流）
     * @param budget 运行期字节账本；默认取规格上限，单测可注入更小的上限验证兜底
     */
    fun extract(
        source: File,
        format: ArchiveFormat,
        password: CharArray?,
        targetDir: File,
        verdict: ArchiveEntryGuard.GuardVerdict,
        fallbackName: String,
        isCancelled: () -> Boolean = { false },
        onProgress: (ExtractProgress) -> Unit = {},
        budget: ExtractBudget = ExtractBudget(),
    ): ExtractSummary {
        verdict.rejection?.let { reason ->
            throw ArchiveLabException(reason.code, reason.message)
        }
        if (verdict.requiresPassword && password == null) {
            throw ArchiveLabException(
                ArchiveLabException.Code.NEED_PASSWORD,
                "该压缩包已加密，请先输入密码",
            )
        }
        return try {
            extractInner(
                source,
                format,
                password,
                targetDir,
                verdict,
                fallbackName,
                isCancelled,
                onProgress,
                budget,
            )
        } catch (error: Throwable) {
            throw cleanup(targetDir, error)
        }
    }

    private fun extractInner(
        source: File,
        format: ArchiveFormat,
        password: CharArray?,
        targetDir: File,
        verdict: ArchiveEntryGuard.GuardVerdict,
        fallbackName: String,
        isCancelled: () -> Boolean,
        onProgress: (ExtractProgress) -> Unit,
        budget: ExtractBudget,
    ): ExtractSummary {
        if (!targetDir.isDirectory && !targetDir.mkdirs()) {
            throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法创建解压目录",
                IOException(targetDir.absolutePath),
            )
        }
        val files = ArrayList<ExtractedFile>()
        var plannedIndex = 0
        var directoryCount = 0
        val total = verdict.planned.size

        // gzip 单文件在头部没带文件名时，条目名取自调用方的回退名：这里与清单阶段
        // 对齐（优先用判定结果里已确定的名字），避免两遍读到不同的名字。
        val gzipFallback = if (format == ArchiveFormat.GZIP) {
            verdict.planned.singleOrNull()?.name ?: fallbackName
        } else {
            fallbackName
        }
        openEntrySource(source, format, password, gzipFallback).use { entrySource ->
            while (true) {
                val entry = entrySource.next() ?: break
                when (entry.info.kind) {
                    EntryKind.SYMBOLIC_LINK, EntryKind.HARD_LINK, EntryKind.SPECIAL -> continue
                    EntryKind.REGULAR, EntryKind.DIRECTORY -> Unit
                }

                val planned = verdict.planned.getOrNull(plannedIndex++)
                    ?: throw ArchiveLabException(
                        ArchiveLabException.Code.CORRUPT_ARCHIVE,
                        "解压阶段读到的条目比清单多（${entry.info.name}），压缩包结构不一致",
                    )
                if (planned.name != entry.info.name) {
                    throw ArchiveLabException(
                        ArchiveLabException.Code.CORRUPT_ARCHIVE,
                        "解压阶段读到的条目与清单不一致（${entry.info.name}），压缩包结构不一致",
                    )
                }
                if (planned.relativePath.isEmpty()) continue

                val currentEntry = plannedIndex
                onProgress(ExtractProgress(currentEntry, total, planned.relativePath, budget.totalBytes))

                val outputFile = resolveOutputFile(targetDir, planned.relativePath)
                if (planned.isDirectory) {
                    if (!outputFile.isDirectory && !outputFile.mkdirs() && !outputFile.isDirectory) {
                        throw ArchiveLabException(
                            ArchiveLabException.Code.IO_FAILURE,
                            "无法创建目录 ${planned.relativePath}",
                            IOException(outputFile.absolutePath),
                        )
                    }
                    directoryCount++
                    continue
                }

                val parent = outputFile.parentFile
                if (parent != null && !parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                    throw ArchiveLabException(
                        ArchiveLabException.Code.IO_FAILURE,
                        "无法创建目录（${planned.relativePath} 的上级目录）",
                        IOException(parent.absolutePath),
                    )
                }
                budget.startEntry(planned.relativePath)
                val written = writeEntry(entry, outputFile, budget, isCancelled) { bytesDone ->
                    onProgress(ExtractProgress(currentEntry, total, planned.relativePath, bytesDone))
                }
                files += ExtractedFile(relativePath = planned.relativePath, size = written)
            }
        }

        if (plannedIndex != total) {
            throw ArchiveLabException(
                ArchiveLabException.Code.CORRUPT_ARCHIVE,
                "解压阶段只读到 $plannedIndex 个条目，清单有 $total 个，压缩包结构不一致",
            )
        }
        return ExtractSummary(
            files = files,
            directoryCount = directoryCount,
            skippedLinks = verdict.skippedLinks,
            skippedSpecial = verdict.skippedSpecial,
            totalBytes = budget.totalBytes,
        )
    }

    /** 把一个条目的数据写到 [outputFile]；越界 / 取消 / 写盘失败都在这里抛出。 */
    private fun writeEntry(
        entry: SourceEntry,
        outputFile: File,
        budget: ExtractBudget,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
    ): Long {
        // 按需打开：安全闸跳过的链接条目从不走到这里。
        val input = entry.open()
        return try {
            FileOutputStream(outputFile).use { sink ->
                pump(input, BudgetOutputStream(sink, budget), isCancelled, onBytes)
            }
        } finally {
            // 顺序流（tar / 7z / gzip）绝不能关：关掉等于关掉整个压缩包。
            if (entry.owned) {
                input.close()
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
            if (isCancelled()) {
                throw ArchiveLabException(ArchiveLabException.Code.CANCELLED, "已取消解压，半成品已清理")
            }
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

    /** 失败后清空本次解压目录；清理本身失败时把失败事实并入原因上屏（不静默）。 */
    private fun cleanup(targetDir: File, cause: Throwable): Throwable {
        val translated = ArchiveLabException.translate(cause, "解压")
        val removed = targetDir.deleteRecursively()
        if (removed || !targetDir.exists()) return translated
        return ArchiveLabException(
            translated.code,
            translated.message + "，且半成品清理失败（下次进入页面时会重试清理）",
            cause,
        )
    }
}

/** 记账输出流：先记账再写盘，越界的那一批字节不会落盘。 */
private class BudgetOutputStream(
    private val sink: OutputStream,
    private val budget: ExtractBudget,
) : OutputStream() {
    override fun write(b: Int) {
        budget.charge(1)
        sink.write(b)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        budget.charge(len)
        sink.write(b, off, len)
    }

    override fun flush() {
        sink.flush()
    }

    override fun close() {
        sink.close()
    }
}
