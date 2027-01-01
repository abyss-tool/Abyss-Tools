package com.abyss.tools.feature.filemgr

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * 批量编排（C2-2，FileMgrController 的扩展函数）：逐项执行 → 契约 [BatchReport] 汇总
 * → `state.pushNotice` 展示「成功 N 项，失败 M 项」。单项失败不中断整批（取消除外）。
 *
 * 诚实边界：
 *  - 覆盖写入先删旧条目再写新（SAF deleteSaf / Local deleteRecursively / shell 走
 *    VerifiedAction remove），shell 目标旧文件先暂存为回滚载荷，旧文件超过 64 MiB
 *    或旧条目是目录时拒绝覆盖（无法备份就不裸删）；
 *  - shell 来源的目录打包不支持（递归读取未实现，明示）；
 *  - 打包 / 哈希 / 解压的来源上限 64 MiB（[FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES]）。
 */

/** 批量操作的通用横幅：进行中 → 结果通知（inline 以便块内调用挂起函数）。 */
private inline fun <T> FileMgrController.withBatchBusy(label: String, block: () -> T): T {
    state.batchBusy = label
    try {
        return block()
    } finally {
        state.batchBusy = null
    }
}

/** 把逐项结果汇总成通知（跳过项单列，不计入成功 / 失败）。 */
internal fun FileMgrController.pushBatchNotice(what: String, report: BatchReport, skipped: Int = 0) {
    val text = buildString {
        append(what)
        append("：")
        append(report.summary())
        if (skipped > 0) append("，跳过 $skipped 项")
    }
    state.pushNotice(report.failedCount == 0, text)
}

/** 逐项执行并汇总；[onItem] 抛出即该项失败（取消异常原样传播）。 */
private suspend fun FileMgrController.runBatch(rows: List<FsRow>, onItem: suspend (FsRow) -> Unit): BatchReport {
    val results = ArrayList<BatchItemResult>(rows.size)
    for (row in rows) {
        results += try {
            onItem(row)
            BatchItemResult(row.name, ok = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            BatchItemResult(row.name, ok = false, reason = t.message ?: t.javaClass.simpleName)
        }
    }
    return BatchReport(results)
}

// ── 批量跨栏复制 / 移动 ──────────────────────────────────────────────

/**
 * 批量跨栏复制 / 移动（C2-2）：目标已存在同名时经 [ConflictResolver] 裁决
 * （覆盖 / 跳过 / 重命名 / 取消 + 应用到全部）。用户取消 = 立即停止并汇报已完成部分。
 */
internal fun FileMgrController.batchMoveCopyToOtherPane(fromPane: Int, rows: List<FsRow>, move: Boolean) {
    if (rows.isEmpty()) return
    launch {
        val from = state.panes[fromPane].location
        val to = state.panes[1 - fromPane].location
        // 两栏指向同一目录时「覆盖」会先删掉源文件本身 —— 整批拒绝，不进入冲突裁决
        if (to == from) throw IOException("另一栏与当前栏是同一目录，已拒绝（避免覆盖源文件）")
        val results = ArrayList<BatchItemResult>(rows.size)
        var skipped = 0
        var sticky: ConflictChoice? = null
        var names = targetNames(to)
        withBatchBusy(if (move) "正在移动 ${rows.size} 项" else "正在复制 ${rows.size} 项") {
            for (row in rows) {
                var targetName = row.name
                var overwrite = false
                if (row.name in names) {
                    val resolver = ConflictResolver(first = sticky, applyToAll = sticky != null)
                    val choice = try {
                        resolver.resolve(row.name) { conflicting ->
                            val (picked, applyAll) = promptConflict(conflicting)
                            if (applyAll) sticky = picked
                            picked
                        }
                    } catch (cancelled: CancellationException) {
                        // 契约的 CANCEL 以返回值传播，这里只兜底真取消：协程上下文仍活着即用户取消
                        if (!coroutineContext.isActive) throw cancelled
                        ConflictChoice.CANCEL
                    }
                    when (choice) {
                        ConflictChoice.CANCEL -> {
                            state.panes[fromPane].selected = emptySet()
                            pushBatchNotice(if (move) "移动已取消" else "复制已取消", BatchReport(results), skipped)
                            refresh(fromPane)
                            refresh(1 - fromPane)
                            return@launch
                        }
                        ConflictChoice.SKIP -> {
                            skipped++
                            continue
                        }
                        ConflictChoice.RENAME -> targetName = FileMgrCommands.conflictRename(names, row.name)
                        ConflictChoice.OVERWRITE -> {
                            removeTargetEntry(to, row.name)
                            overwrite = true
                        }
                    }
                }
                results += try {
                    doMoveCopy(fromPane, row, to, move, targetName, overwrite)
                    names = names - row.name + targetName
                    BatchItemResult(row.name, ok = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (t: Throwable) {
                    BatchItemResult(row.name, ok = false, reason = t.message ?: t.javaClass.simpleName)
                }
            }
        }
        state.panes[fromPane].selected = emptySet()
        pushBatchNotice(if (move) "移动（读回验证）" else "复制（读回验证）", BatchReport(results), skipped)
        refresh(fromPane)
        refresh(1 - fromPane)
    }
}

/** 目标目录里已有的条目名（读不到 → 空集：冲突检查退化为「不发现同名」，写入侧仍有平台级兜底）。 */
private suspend fun FileMgrController.targetNames(to: FsLocation): Set<String> = when (to) {
    is FsLocation.Saf -> withContext(Dispatchers.IO) {
        // 读不到目标目录时返回空集而非抛错：后续写入仍会走 SAF 平台创建，不会误判成功
        FileMgrIo.listSaf(context, to).getOrNull()?.mapTo(HashSet()) { it.name } ?: emptySet()
    }
    is FsLocation.Local -> withContext(Dispatchers.IO) {
        File(to.dir).list()?.toHashSet() ?: emptySet()
    }
    is FsLocation.Shell -> {
        val out = gateway.exec(FileMgrCommands.listDir(to.path)).getOrNull()
        if (out == null || !out.isSuccess) emptySet() else FileMgrCommands.parseLs(out.stdout).mapTo(HashSet()) { it.name }
    }
}

/**
 * 覆盖前删除目标旧条目（读回验证）：SAF 先删旧建新；Local 先删再写；shell 走
 * VerifiedAction remove（旧文件暂存为回滚载荷）。
 */
private suspend fun FileMgrController.removeTargetEntry(to: FsLocation, name: String) {
    when (to) {
        is FsLocation.Saf -> withContext(Dispatchers.IO) {
            val parentDocUri = FileMgrIo.resolveSafDocUri(context, to).getOrThrow()
            val existing = FileMgrIo.findSafChild(context, parentDocUri, name).getOrThrow()
                ?: throw IOException("目标条目已消失，无法覆盖：$name")
            FileMgrIo.deleteSaf(context, FileMgrIo.safDocUri(to, existing.ref)).getOrThrow()
        }
        is FsLocation.Local -> withContext(Dispatchers.IO) {
            val target = File(to.dir, name)
            if (target.exists() && !target.deleteRecursively()) throw IOException("无法清除目标旧条目：$name")
            if (target.exists()) throw IOException("目标旧条目删除后仍存在，拒绝覆盖：$name")
        }
        is FsLocation.Shell -> {
            if (!state.shellAvailable) throw IOException("shell 未授权")
            val targetPath = FileMgrIo.joinShellPath(to.path, name)
            check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝覆盖" }
            if (shellPathIsDirectory(targetPath) == true) {
                throw IOException("shell 目录覆盖暂不支持（无法备份旧目录做回滚，明示不做）：$name")
            }
            val payload = File(FileMgrIo.previewStageDir(context), "overwrite-$name")
            try {
                withContext(Dispatchers.IO) {
                    FileMgrIo.shellToAppFile(gateway, targetPath, payload, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                }
                requireApplied(
                    runner.run(FileMgrVerifiedActions.remove(gateway, targetPath, payload, payload.length())),
                    "覆盖删除旧条目",
                )
            } finally {
                payload.delete()
            }
        }
    }
}

/** shell 路径是否目录（stat 读不到 → null，交由后续步骤按文件处理并如实失败）。 */
private suspend fun FileMgrController.shellPathIsDirectory(path: String): Boolean? {
    val out = gateway.exec(FileMgrCommands.statBatch(listOf(path))).getOrNull() ?: return null
    if (!out.isSuccess) return null
    return FileMgrCommands.parseStatBatch(out.stdout, 1).getOrNull()?.firstOrNull()?.isDirectory
}

// ── 批量删除（入回收站）──────────────────────────────────────────────

internal fun FileMgrController.batchDelete(paneIndex: Int, rows: List<FsRow>) {
    if (rows.isEmpty()) return
    launch {
        val report = withBatchBusy("正在删除 ${rows.size} 项") {
            runBatch(rows) { deleteRowNow(paneIndex, it) }
        }
        state.panes[paneIndex].selected = emptySet()
        pushBatchNotice("删除到回收站", report)
        refresh(paneIndex)
    }
}

// ── 多件分享 ─────────────────────────────────────────────────────────

/** 暂存到 previewStageDir 独立子目录 → 多个 content uri → ACTION_SEND_MULTIPLE。 */
internal fun FileMgrController.batchShare(paneIndex: Int, rows: List<FsRow>) {
    if (rows.isEmpty()) return
    launch {
        val loc = state.panes[paneIndex].location
        val stagingDir = File(FileMgrIo.previewStageDir(context), "share-${System.nanoTime()}")
        val uris = withBatchBusy("正在准备分享 ${rows.size} 项") {
            val list = ArrayList<Uri>(rows.size)
            for (row in rows) {
                list += stagedShareUri(loc, row, stagingDir)
            }
            list
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = FmTypes.commonMime(rows.map { it.name }, FileMgrIo::guessMime)
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            val clip = ClipData.newUri(context.contentResolver, "filemgr", uris[0])
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) { onShare(intent) }
    }
}

// ── 压缩为 ZIP ───────────────────────────────────────────────────────

/**
 * 把所选条目打成 zip 写到 [out]（C2-2）。SAF 目标须经 [safOutUri]（系统「保存到」
 * 选择器返回的文档 uri）写入；Local 直接落文件；shell 走 VerifiedAction writeFile。
 * 来源总字节数超过 64 MiB 时中止并删除半成品。
 */
internal fun FileMgrController.createZipFromRows(
    paneIndex: Int,
    rows: List<FsRow>,
    out: FsLocation,
    zipName: String,
    safOutUri: Uri? = null,
) {
    if (rows.isEmpty()) return
    launch {
        val source = state.panes[paneIndex].location
        val work = File(FileMgrIo.previewStageDir(context), "zip-${System.nanoTime()}")
        try {
            withBatchBusy("正在压缩 ${rows.size} 项") {
                if (!work.isDirectory && !work.mkdirs()) throw IOException("无法创建压缩工作目录")
                val budget = Budget(FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                val sources = collectZipSources(source, rows, budget)
                val zipFile = File(work, "out.zip")
                withContext(Dispatchers.IO) { FileMgrArchive.createZip(sources, zipFile) }.getOrThrow()
                writeZipOutput(zipFile, out, zipName, safOutUri)
            }
            state.pushNotice(true, "已创建压缩包（读回验证通过）：$zipName")
            refresh(1 - paneIndex)
            if (out == state.panes[paneIndex].location) refresh(paneIndex)
        } finally {
            work.deleteRecursively()
        }
    }
}

/** 打包字节的共享预算（所有条目流累计计数，超限抛 IOException 中止）。 */
private class Budget(private val limitBytes: Long) {
    private var consumed = 0L

    fun wrap(input: InputStream): InputStream = object : FilterInputStream(input) {
        override fun read(): Int {
            val byte = super.read()
            if (byte >= 0) consume(1)
            return byte
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = super.read(b, off, len)
            if (read > 0) consume(read.toLong())
            return read
        }
    }

    private fun consume(bytes: Long) {
        consumed += bytes
        if (consumed > limitBytes) {
            throw IOException("来源总大小超过 64 MiB 上限，已拒绝打包")
        }
    }
}

/** 收集 zip 条目（entryName 以所选条目名开头，目录层级由 "/" 表达）。 */
private suspend fun FileMgrController.collectZipSources(
    loc: FsLocation,
    rows: List<FsRow>,
    budget: Budget,
): List<FileMgrArchive.ZipSource> {
    val sources = ArrayList<FileMgrArchive.ZipSource>()
    for (row in rows) {
        // SAF 走 ContentResolver 查询、Local 遍历目录树，都在 IO 线程执行
        val entries: List<Pair<String, String>> = when (loc) {
            is FsLocation.Saf -> withContext(Dispatchers.IO) {
                FileMgrIo.collectSafFiles(context, loc, row).getOrThrow()
            }
            is FsLocation.Local -> withContext(Dispatchers.IO) { FileMgrIo.collectLocalFiles(row) }
            is FsLocation.Shell -> {
                if (row.isDir) {
                    throw IOException("shell 来源的目录打包暂不支持（目录递归读取未实现，明示不做）：${row.name}")
                }
                listOf(row.name to row.ref)
            }
        }
        for ((entryPath, ref) in entries) {
            val entryName = FmTypes.zipEntryName(row.name, row.ref, entryPath)
            val sizeBytes = when (loc) {
                is FsLocation.Local -> withContext(Dispatchers.IO) { File(ref).length() }
                else -> if (ref == row.ref) row.sizeBytes ?: 0L else 0L
            }
            sources += FileMgrArchive.ZipSource(entryName, sizeBytes) {
                budget.wrap(openEntryStream(loc, row, ref))
            }
        }
    }
    return sources
}

/** 单条目的输入流（在 IO 线程上调用；shell 来源经契约 openInput 暂存，条目只能是所选文件本身）。 */
private fun FileMgrController.openEntryStream(loc: FsLocation, row: FsRow, ref: String): InputStream = when (loc) {
    is FsLocation.Saf -> FileMgrIo.openSafInput(context, FileMgrIo.safDocUri(loc, ref))
    is FsLocation.Local -> File(ref).inputStream()
    is FsLocation.Shell -> FileMgrIo.openInput(
        context,
        gateway,
        loc,
        row,
        FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES,
    ).getOrThrow().stream
}

/** 产物落盘：Local 直接写；SAF 写选择器返回的文档；shell 走 VerifiedAction。 */
private suspend fun FileMgrController.writeZipOutput(zipFile: File, out: FsLocation, zipName: String, safOutUri: Uri?) {
    when (out) {
        is FsLocation.Local -> withContext(Dispatchers.IO) {
            val target = File(out.dir, zipName)
            zipFile.copyTo(target, overwrite = true)
            if (target.length() != zipFile.length()) throw IOException("压缩包落盘字节数不符，按失败处理")
        }
        is FsLocation.Saf -> {
            val uri = safOutUri ?: throw IOException("SAF 目标需要先选择保存位置")
            withContext(Dispatchers.IO) {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: throw IOException("目标位置不可写")
                output.use { sink -> zipFile.inputStream().use { it.copyTo(sink) } }
            }
        }
        is FsLocation.Shell -> {
            if (!state.shellAvailable) throw IOException("shell 未授权")
            val targetPath = FileMgrIo.joinShellPath(out.path, zipName)
            check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
            if (FileMgrIo.shellExists(gateway, targetPath)) throw IOException("目标已存在同名压缩包（不覆盖）：$zipName")
            requireApplied(runner.run(FileMgrVerifiedActions.writeFile(gateway, zipFile, targetPath)), "写入压缩包")
        }
    }
}

// ── 哈希 ─────────────────────────────────────────────────────────────

/**
 * 计算哈希（C2-2）：契约 openInput + FileMgrHash.digest，结果以面板展示并支持复制。
 * 多个文件时逐个计算（统一算法），每行一条。
 */
internal fun FileMgrController.hashRows(paneIndex: Int, rows: List<FsRow>, algo: HashAlgo) {
    if (rows.isEmpty()) return
    launch {
        val loc = state.panes[paneIndex].location
        val lines = withBatchBusy("正在计算 ${algo.label}") {
            rows.map { row ->
                if (row.isDir) throw IOException("目录不计算哈希（请只选文件）：${row.name}")
                val digest = withContext(Dispatchers.IO) {
                    FileMgrIo.openInput(context, gateway, loc, row, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                        .getOrThrow()
                        .use { opened -> FileMgrHash.digest(opened.stream, algo, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES) }
                }
                "${row.name}  $digest"
            }
        }
        state.dialog = PendingDialog.HashResult(
            title = if (rows.size == 1) rows[0].name else "${rows.size} 个文件",
            algoLabel = algo.label,
            lines = lines,
        )
    }
}
