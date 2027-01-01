package com.abyss.tools.feature.filemgr

import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 解压编排（C2-3，FileMgrController 的扩展函数）：
 * 来源经契约 openInput 暂存（上限 64 MiB）→ [FileMgrArchive.extract] 到 previewStageDir
 * 下的临时目录 → 逐文件写入目标通道（Local 直接拷；SAF 逐层 createDocument；shell 用
 * VerifiedAction writeFile，总量上限 64 MiB）→ 清理临时目录。
 *
 * 诚实边界：目标已存在的同名文件跳过并计数（不覆盖）；不安全条目（zip-slip 等）由
 * 引擎跳过，通知中如实写明条目数、字节与被跳过数；加密包由对话框先收密码。
 */
internal fun FileMgrController.extractRow(
    paneIndex: Int,
    row: FsRow,
    target: ExtractTarget,
    password: CharArray?,
) {
    launch {
        val pane = state.panes[paneIndex]
        val kind = FileMgrArchive.sniff(row.name) ?: throw IOException("不是受支持的压缩包：${row.name}")
        val source = pane.location
        val work = File(FileMgrIo.previewStageDir(context), "extract-${System.nanoTime()}")
        state.batchBusy = "正在解压 ${row.name}"
        try {
            if (!work.isDirectory && !work.mkdirs()) throw IOException("无法创建解压工作目录")
            val base = when (target) {
                ExtractTarget.CURRENT_DIR -> source
                ExtractTarget.OTHER_PANE -> state.panes[1 - paneIndex].location
                ExtractTarget.NEW_FOLDER -> ensureSubDir(source, FmTypes.archiveStem(row.name))
            }
            // ① 来源暂存（三个通道统一走契约 openInput；SAF / Local 的流再用本地计数兜底 64 MiB）
            val archiveFile = File(work, "source")
            withContext(Dispatchers.IO) {
                FileMgrIo.openInput(context, gateway, source, row, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                    .getOrThrow()
                    .use { opened -> copyLimited(opened.stream, archiveFile.outputStream(), FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES) }
            }
            // ② 解到临时目录（预算 = 64 MiB，超限由引擎抛 IOException）
            val outDir = File(work, "out")
            if (!outDir.mkdirs()) throw IOException("无法创建解压临时目录")
            val report = try {
                withContext(Dispatchers.IO) {
                    FileMgrArchive.extract(
                        archive = archiveFile,
                        kind = kind,
                        outDir = outDir,
                        budgetBytes = FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES,
                        password = password,
                    )
                }
            } catch (t: IOException) {
                // 未带密码且解压失败：最常见原因是加密包，给人话重试提示而不是裸异常
                if (password == null) throw IOException("${t.message}（若为加密压缩包，请填写密码后重试）", t)
                throw t
            }
            // ③ 逐文件写到目标通道
            val outcome = writeExtractedTree(outDir, base)
            val skippedUnsafe = report.skippedUnsafe.size
            val text = buildString {
                append("已解压 ").append(outcome.written).append(" 项 · ").append(FsBytes.format(report.bytes))
                if (outcome.skippedExisting > 0) append(" · 目标已存在跳过 ").append(outcome.skippedExisting).append(" 项")
                if (skippedUnsafe > 0) append(" · 跳过不安全条目 ").append(skippedUnsafe).append(" 个")
            }
            state.pushNotice(skippedUnsafe == 0, text)
            refresh(paneIndex)
            refresh(1 - paneIndex)
        } finally {
            state.batchBusy = null
            work.deleteRecursively()
        }
    }
}

private class ExtractOutcome(var written: Int = 0, var skippedExisting: Int = 0)

/** 新建同名文件夹（已存在则直接使用；被同名文件占位则如实失败）。 */
private suspend fun FileMgrController.ensureSubDir(loc: FsLocation, name: String): FsLocation = when (loc) {
    is FsLocation.Saf -> {
        val created = withContext(Dispatchers.IO) {
            val parentDocUri = FileMgrIo.resolveSafDocUri(context, loc).getOrThrow()
            val existing = FileMgrIo.findSafChild(context, parentDocUri, name).getOrThrow()
            when {
                existing == null -> FileMgrIo.createSafDir(context, parentDocUri, name).getOrThrow()
                existing.isDir -> FileMgrIo.safDocUri(loc, existing.ref)
                else -> throw IOException("同名文件占位，无法新建文件夹：$name")
            }
        }
        loc.copy(segments = loc.segments + name, docId = null, docUri = created)
    }
    is FsLocation.Local -> withContext(Dispatchers.IO) {
        val dir = File(loc.dir, name)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法新建文件夹：$name")
        FsLocation.Local(loc.rootLabel, loc.rootPath, dir.absolutePath)
    }
    is FsLocation.Shell -> {
        if (!state.shellAvailable) throw IOException("shell 未授权")
        val targetPath = FileMgrIo.joinShellPath(loc.path, name)
        check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
        if (!FileMgrIo.shellExists(gateway, targetPath)) {
            requireApplied(runner.run(FileMgrVerifiedActions.mkdir(gateway, targetPath)), "新建目录")
        }
        FsLocation.Shell(targetPath)
    }
}

/** 临时目录树 → 目标通道（目录层级逐级重建；同名文件跳过）。 */
private suspend fun FileMgrController.writeExtractedTree(outDir: File, base: FsLocation): ExtractOutcome {
    val outcome = ExtractOutcome()
    val files = outDir.walkTopDown().filter { it.isFile }.toList()
    // SAF 目录层级缓存：相对目录（"" = 目标根本身）→ document uri
    val safDirs = HashMap<String, String>()
    for (file in files) {
        val rel = file.relativeTo(outDir).invariantSeparatorsPath
        when (base) {
            is FsLocation.Local -> withContext(Dispatchers.IO) {
                val target = File(base.dir, rel)
                if (target.parentFile?.isDirectory != true && target.parentFile?.mkdirs() != true) {
                    throw IOException("无法创建目录：${target.parent}")
                }
                if (target.exists()) {
                    outcome.skippedExisting++
                } else {
                    file.copyTo(target)
                    if (target.length() != file.length()) throw IOException("写入后字节数不符，按失败处理：$rel")
                    outcome.written++
                }
            }
            is FsLocation.Saf -> withContext(Dispatchers.IO) {
                if (safDirs.isEmpty()) safDirs[""] = FileMgrIo.resolveSafDocUri(context, base).getOrThrow()
                val dirUri = safDirUri(base, safDirs, rel.substringBeforeLast('/', missingDelimiterValue = ""))
                val fileName = rel.substringAfterLast('/')
                if (FileMgrIo.findSafChild(context, dirUri, fileName).getOrNull() != null) {
                    outcome.skippedExisting++
                } else {
                    val created = DocumentsContract.createDocument(
                        context.contentResolver,
                        Uri.parse(dirUri),
                        FileMgrIo.guessMime(fileName),
                        fileName,
                    )?.toString() ?: throw IOException("目标位置创建文件失败：$rel")
                    val output = context.contentResolver.openOutputStream(Uri.parse(created))
                        ?: throw IOException("目标位置不可写：$rel")
                    output.use { sink -> file.inputStream().use { it.copyTo(sink) } }
                    outcome.written++
                }
            }
            is FsLocation.Shell -> {
                if (!state.shellAvailable) throw IOException("shell 未授权")
                val filePath = FileMgrIo.joinShellPath(base.path, rel)
                check(WriteGuard.decide(filePath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
                // 目录逐级建（mkdir 只建一层；已存在则跳过）
                var partial = base.path.trimEnd('/')
                for (segment in rel.substringBeforeLast('/', missingDelimiterValue = "").split('/').filter { it.isNotEmpty() }) {
                    partial = FileMgrIo.joinShellPath(partial, segment)
                    if (!FileMgrIo.shellExists(gateway, partial)) {
                        requireApplied(runner.run(FileMgrVerifiedActions.mkdir(gateway, partial)), "新建目录")
                    }
                }
                if (FileMgrIo.shellExists(gateway, filePath)) {
                    outcome.skippedExisting++
                } else {
                    requireApplied(runner.run(FileMgrVerifiedActions.writeFile(gateway, file, filePath)), "写入解压文件")
                    outcome.written++
                }
            }
        }
    }
    return outcome
}

/** SAF 相对目录 → document uri（沿缓存逐层查找 / 创建）。 */
private fun FileMgrController.safDirUri(
    base: FsLocation.Saf,
    cache: MutableMap<String, String>,
    relDir: String,
): String {
    cache[relDir]?.let { return it }
    val parentRel = relDir.substringBeforeLast('/', missingDelimiterValue = "")
    val parentUri = cache[parentRel] ?: safDirUri(base, cache, parentRel)
    val name = relDir.substringAfterLast('/')
    val existing = FileMgrIo.findSafChild(context, parentUri, name).getOrThrow()
    val uri = when {
        existing == null -> DocumentsContract.createDocument(
            context.contentResolver,
            Uri.parse(parentUri),
            DocumentsContract.Document.MIME_TYPE_DIR,
            name,
        )?.toString() ?: throw IOException("目标位置创建目录失败：$relDir")
        existing.isDir -> FileMgrIo.safDocUri(base, existing.ref)
        else -> throw IOException("同名文件占位，无法创建目录：$relDir")
    }
    cache[relDir] = uri
    return uri
}

/** 带总量上限的流拷贝（超限抛 IOException，不静默截断）。 */
private fun copyLimited(input: InputStream, output: OutputStream, limitBytes: Long) {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        output.write(buffer, 0, read)
        total += read.toLong()
        if (total > limitBytes) throw IOException("来源超过 64 MiB 上限，已拒绝解压")
    }
    output.flush()
}
