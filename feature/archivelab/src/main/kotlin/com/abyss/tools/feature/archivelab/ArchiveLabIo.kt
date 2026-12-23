package com.abyss.tools.feature.archivelab

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLConnection

/** 待打包的源文件（来自 SAF 文件多选或目录树遍历）。 */
internal data class PickedSource(
    val uri: Uri,
    val entryName: String,
    /** 声明大小；-1 表示文档提供方没有给出。 */
    val size: Long,
)

/** 一次解压在页面侧的完整上下文：暂存的原包 + 清单 + 安全闸判定。 */
internal data class LoadedArchive(
    val source: File,
    val displayName: String,
    val stagedBytes: Long,
    val format: ArchiveFormat,
    val listing: ArchiveListing,
    val verdict: ArchiveEntryGuard.GuardVerdict,
)

/** 选档结果：判定通过的压缩包 + 非致命的清理告警（上横幅，不吞）。 */
internal data class ArchiveLoadResult(
    val archive: LoadedArchive,
    val pruneWarning: String?,
)

/** 解压成功结果：摘要 + 本次解压目录（分享入口用）。 */
internal data class ExtractOutcome(
    val summary: ExtractSummary,
    val batchDir: File,
)

/** 创建成功结果：成品的 SAF 显示名（拿不到时为 null，页面显示回退文案，不编造）。 */
internal data class CreateOutcome(
    val name: String?,
    val bytes: Long,
    val fileCount: Int,
    val warning: String?,
)

/**
 * Android 侧文件 IO（SAF 暂存 / 目录树遍历 / FileProvider 分享 / 半成品清理）。
 *
 * 纯 JVM 内核只认 [File] 与流；Android 的 Uri、ContentResolver、FileProvider 全部
 * 收敛在本对象，页面只做状态编排。
 */
internal object ArchiveLabIo {
    private const val AUTHORITY = "com.abyss.tools.fileprovider"
    private const val WORKSPACE = "archivelab"
    private const val PROGRESS_STEP_BYTES: Long = 256L * 1024

    private val CHILD_PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
    )

    private val CHILD_PROJECTION_NO_SIZE = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )

    private class DocNode(val documentId: String, val name: String, val isDirectory: Boolean, val size: Long)

    // ── 暂存与清理 ─────────────────────────────────────────────────────

    /** 解压结果目录：filesDir/archivelab/extract/<批次>/（FileProvider 已登记该前缀）。 */
    fun newExtractDir(context: Context): File = newBatchDir(File(filesRoot(context), "extract"))

    /** 清掉全部暂存（原包 / 解压结果 / 创建临时文件）；返回第一条失败原因，没有则 null。 */
    fun prune(context: Context): Throwable? {
        var failure: Throwable? = null
        listOf(filesRoot(context), cacheRoot(context)).forEach { root ->
            runCatching {
                if (root.exists() && !root.deleteRecursively() && root.exists()) {
                    throw IOException("无法清理 ${root.absolutePath}")
                }
            }.onFailure { failure = it }
        }
        return failure
    }

    private fun filesRoot(context: Context): File = File(context.filesDir, WORKSPACE)

    private fun cacheRoot(context: Context): File = File(context.cacheDir, WORKSPACE)

    private fun newBatchDir(parent: File): File {
        val stamp = System.currentTimeMillis().toString()
        val suffix = Integer.toHexString((Math.random() * Int.MAX_VALUE).toInt())
        val dir = File(parent, "$stamp-$suffix")
        if (!dir.isDirectory && !dir.mkdirs()) {
            throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法创建工作目录，请检查存储空间",
                IOException(dir.absolutePath),
            )
        }
        return dir
    }

    // ── 解压：选档 → 暂存 → 嗅探 → 清单 → 安全闸 ────────────────────────

    fun load(
        context: Context,
        uri: Uri,
        isCancelled: () -> Boolean,
        onStaged: (done: Long, declaredTotal: Long) -> Unit,
        onStagedDone: () -> Unit = {},
    ): ArchiveLoadResult {
        // 清旧暂存与本轮使用串行，避免「边清边写」把新文件一起删掉。
        val pruneFailure = prune(context)?.let { error -> "清理上一轮暂存文件失败：${describe(error)}" }

        val (displayName, declaredSize) = describe(context, uri)
        val safeName = ArchiveCreator.sanitizeComponent(displayName ?: "archive", fallback = "archive")
        val inbox = newBatchDir(File(filesRoot(context), "inbox"))
        val staged = try {
            stage(context, uri, File(inbox, safeName), declaredSize, isCancelled, onStaged)
        } catch (error: Throwable) {
            inbox.deleteRecursively()
            throw error
        }
        onStagedDone()

        val head = staged.inputStream().use { input ->
            val buffer = ByteArray(ArchiveFormatSniffer.HEAD_BYTES)
            var filled = 0
            while (filled < buffer.size) {
                val read = input.read(buffer, filled, buffer.size - filled)
                if (read < 0) break
                filled += read
            }
            buffer.copyOf(filled)
        }
        val format = when (val sniffed = ArchiveFormatSniffer.sniff(head)) {
            is ArchiveFormatSniffer.SniffResult.Recognized -> sniffed.format
            is ArchiveFormatSniffer.SniffResult.Unrecognized -> throw ArchiveLabException(
                ArchiveLabException.Code.UNSUPPORTED_FORMAT,
                sniffed.reason,
            )
        }

        val listing = ArchiveInspector.list(
            file = staged,
            format = format,
            password = null,
            fallbackName = gzipFallbackName(displayName ?: safeName),
        )
        val verdict = ArchiveEntryGuard.verify(listing.entries)
        return ArchiveLoadResult(
            archive = LoadedArchive(
                source = staged,
                displayName = displayName ?: safeName,
                stagedBytes = staged.length(),
                format = format,
                listing = listing,
                verdict = verdict,
            ),
            pruneWarning = pruneFailure,
        )
    }

    /** 把 SAF 文档流式复制到 [target]（64 KiB 缓冲，绝不整文件入内存）。 */
    private fun stage(
        context: Context,
        uri: Uri,
        target: File,
        declaredSize: Long,
        isCancelled: () -> Boolean,
        onStaged: (done: Long, declaredTotal: Long) -> Unit,
    ): File {
        val usable = target.parentFile?.usableSpace ?: 0L
        if (declaredSize > 0 && usable > 0 && declaredSize > usable) {
            throw ArchiveLabException(
                ArchiveLabException.Code.STORAGE_FULL,
                "存储空间不足：压缩包 ${ByteFormat.format(declaredSize)}，" +
                    "可用 ${ByteFormat.format(usable)}",
            )
        }
        val input = openInput(context, uri)
        try {
            FileOutputStream(target).use { sink ->
                val buffer = ByteArray(IO_BUFFER_BYTES)
                var total = 0L
                var sinceReport = 0L
                while (true) {
                    if (isCancelled()) {
                        throw ArchiveLabException(ArchiveLabException.Code.CANCELLED, "已取消读取压缩包")
                    }
                    val read = input.read(buffer)
                    if (read < 0) break
                    sink.write(buffer, 0, read)
                    total += read
                    sinceReport += read
                    if (sinceReport >= PROGRESS_STEP_BYTES) {
                        onStaged(total, declaredSize)
                        sinceReport = 0L
                    }
                }
                onStaged(total, declaredSize)
            }
        } catch (error: Throwable) {
            target.delete()
            throw ArchiveLabException.translate(error, "读取所选文件", ArchiveLabException.Code.IO_FAILURE)
        } finally {
            input.close()
        }
        return target
    }

    /** gzip 单文件在头部没带原文件名时的输出名：去掉 .gz 后缀，没有后缀则加 .out。 */
    fun gzipFallbackName(displayName: String): String = when {
        displayName.endsWith(".gz", ignoreCase = true) && displayName.length > 3 ->
            displayName.dropLast(3)

        displayName.endsWith(".tgz", ignoreCase = true) && displayName.length > 4 ->
            displayName.dropLast(4) + ".tar"

        else -> "$displayName.out"
    }

    // ── 压缩：选源 → 目录树遍历 → 创建 ──────────────────────────────────

    /**
     * SAF 文件多选的显示名与大小；[takenNames] 为已选条目名，新选文件与之重名时
     * 按内核同一规则加序号（a.txt → a (2).txt），已选条目的名字保持不变。
     */
    fun describeFiles(context: Context, uris: List<Uri>, takenNames: List<String>): List<PickedSource> {
        val described = uris.map { uri ->
            val (name, size) = describe(context, uri)
            PickedSource(
                uri = uri,
                entryName = ArchiveCreator.sanitizeComponent(name ?: "file", fallback = "file"),
                size = size,
            )
        }
        val names = ArchiveCreator.uniqueNames(takenNames + described.map { it.entryName })
        return described.mapIndexed { index, picked ->
            picked.copy(entryName = names[takenNames.size + index])
        }
    }

    /** 遍历 SAF 目录树（广度优先，按文档 id 防环），返回包内相对路径带根目录名的全部文件。 */
    fun walkTree(context: Context, treeUri: Uri): List<PickedSource> {
        val resolver = context.contentResolver
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (error: IllegalArgumentException) {
            throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "所选位置不是有效的文档目录",
                error,
            )
        }
        val rootName = queryDocumentName(resolver, DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId))
        val rootLabel = ArchiveCreator.sanitizeComponent(rootName ?: "folder", fallback = "folder")

        val result = ArrayList<PickedSource>()
        val visited = HashSet<String>()
        // 节点总数上限：空目录树也必须能停下来（文件数上限管不到空目录）。
        val nodeLimit = ArchiveEntryGuard.MAX_ENTRIES * 20
        val queue = ArrayDeque<Pair<Uri, String>>()
        queue.addLast(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId) to rootLabel)
        visited += treeDocId

        while (queue.isNotEmpty()) {
            val (childrenUri, prefix) = queue.removeFirst()
            for (node in queryChildren(resolver, childrenUri)) {
                if (!visited.add(node.documentId)) continue
                if (visited.size > nodeLimit) {
                    throw ArchiveLabException(
                        ArchiveLabException.Code.TOO_MANY_ENTRIES,
                        "目录内文件过多，最多支持 ${ArchiveEntryGuard.MAX_ENTRIES} 个",
                    )
                }
                val label = ArchiveCreator.sanitizeComponent(node.name, fallback = "file")
                val entryName = "$prefix/$label"
                if (node.isDirectory) {
                    queue.addLast(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, node.documentId) to entryName)
                } else {
                    result += PickedSource(
                        uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, node.documentId),
                        entryName = entryName,
                        size = node.size,
                    )
                    if (result.size > ArchiveEntryGuard.MAX_ENTRIES) {
                        throw ArchiveLabException(
                            ArchiveLabException.Code.TOO_MANY_ENTRIES,
                            "文件数超过上限 ${ArchiveEntryGuard.MAX_ENTRIES}，请选择更小的目录",
                        )
                    }
                }
            }
        }
        return result
    }

    private fun queryDocumentName(resolver: android.content.ContentResolver, documentUri: Uri): String? =
        resolver.query(documentUri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }

    /** 列出子文档；提供方不支持 SIZE 列时退回三列查询（大小如实记为未知）。 */
    private fun queryChildren(resolver: android.content.ContentResolver, childrenUri: Uri): List<DocNode> {
        val withSize = runCatching { queryNodes(resolver, childrenUri, CHILD_PROJECTION, hasSize = true) }
        return withSize.getOrElse { error ->
            if (error !is IllegalArgumentException && error !is IllegalStateException) throw error
            queryNodes(resolver, childrenUri, CHILD_PROJECTION_NO_SIZE, hasSize = false)
        }
    }

    private fun queryNodes(
        resolver: android.content.ContentResolver,
        childrenUri: Uri,
        projection: Array<String>,
        hasSize: Boolean,
    ): List<DocNode> {
        val cursor = resolver.query(childrenUri, projection, null, null, null)
            ?: throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法读取所选目录的内容",
            )
        return cursor.use { c ->
            val nodes = ArrayList<DocNode>()
            while (c.moveToNext()) {
                val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (idIndex < 0 || mimeIndex < 0) continue
                val name = if (nameIndex >= 0) c.getString(nameIndex) ?: "file" else "file"
                val mime = c.getString(mimeIndex)
                val sizeIndex = if (hasSize) c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE) else -1
                val size = if (sizeIndex >= 0 && !c.isNull(sizeIndex)) c.getLong(sizeIndex) else -1L
                nodes += DocNode(
                    documentId = c.getString(idIndex),
                    name = name,
                    isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    size = size,
                )
            }
            nodes
        }
    }

    /** 创建压缩包并写入 SAF 目标；失败时删除半成品（zip 临时文件 + 未完成的成品文档）。 */
    fun create(
        context: Context,
        target: Uri,
        sources: List<PickedSource>,
        format: CreateFormat,
        password: CharArray?,
        isCancelled: () -> Boolean,
        onProgress: (CreateProgress) -> Unit,
    ): CreateOutcome {
        val pruneWarning = prune(context)?.let { error -> "清理上一轮临时文件失败：${describe(error)}" }
        val cache = cacheRoot(context)
        if (!cache.isDirectory && !cache.mkdirs()) {
            throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法创建工作目录，请检查存储空间",
                IOException(cache.absolutePath),
            )
        }
        val stageDir = File(cache, "stage")
        try {
            val declaredTotal = sources.sumOf { if (it.size > 0) it.size else 0L }
            val createSources = toCreateSources(context, sources, format, stageDir)
            val bytes = when (format) {
                CreateFormat.ZIP -> {
                    // zip4j 只接受文件目标：先落临时文件再拷进 SAF；写前按源体积保守查一次空间。
                    val usable = cache.usableSpace
                    if (declaredTotal > 0 && usable > 0 && declaredTotal > usable) {
                        throw ArchiveLabException(
                            ArchiveLabException.Code.STORAGE_FULL,
                            "存储空间不足：需要约 ${ByteFormat.format(declaredTotal)}，可用 ${ByteFormat.format(usable)}",
                        )
                    }
                    val temporary = File(cache, "output.zip")
                    try {
                        val length = ArchiveCreator.writeZip(temporary, createSources, password, isCancelled, onProgress)
                        openOutput(context, target).use { sink -> temporary.inputStream().use { it.copyTo(sink) } }
                        length
                    } finally {
                        temporary.delete()
                    }
                }

                CreateFormat.TAR_GZ ->
                    openOutput(context, target).use { sink ->
                        ArchiveCreator.writeTarGz(createSources, sink, isCancelled, onProgress)
                    }
            }
            val name = describe(context, target).first ?: target.lastPathSegment
            return CreateOutcome(name = name, bytes = bytes, fileCount = createSources.size, warning = pruneWarning)
        } catch (error: Throwable) {
            val base = ArchiveLabException.translate(error, "创建压缩包", ArchiveLabException.Code.IO_FAILURE)
            val leftover = deleteDocument(context, target)
            if (leftover != null) {
                throw ArchiveLabException(
                    base.code,
                    base.message + "，且未能删除未完成的成品（${describe(leftover)}）",
                    error,
                )
            }
            throw base
        } finally {
            stageDir.deleteRecursively()
        }
    }

    /** tar.gz 必须事先知道大小：声明大小未知的源先落暂存量出体积；zip 直接流式读取。 */
    private fun toCreateSources(
        context: Context,
        sources: List<PickedSource>,
        format: CreateFormat,
        stageDir: File,
    ): List<CreateSource> = sources.mapIndexed { index, picked ->
        val now = System.currentTimeMillis()
        if (picked.size < 0 && format == CreateFormat.TAR_GZ) {
            val staged = File(stageDir, "source-$index.bin")
            stage(context, picked.uri, staged, declaredSize = -1, isCancelled = { false }, onStaged = { _, _ -> })
            CreateSource(entryName = picked.entryName, size = staged.length(), lastModified = now) {
                FileInputStream(staged)
            }
        } else {
            CreateSource(entryName = picked.entryName, size = picked.size, lastModified = now) {
                openInput(context, picked.uri)
            }
        }
    }

    // ── 分享 ───────────────────────────────────────────────────────────

    /** 分享单个解压出的文件：统一 FileProvider + ACTION_SEND + 读权限授予。 */
    fun share(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, AUTHORITY, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeTypeOf(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "archivelab", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "分享解压出的文件"))
    }

    /** 按扩展名猜 MIME（只影响分享面板的默认打开方式，不影响文件内容）。 */
    private fun mimeTypeOf(name: String): String =
        URLConnection.guessContentTypeFromName(name) ?: "application/octet-stream"

    // ── 通用 ───────────────────────────────────────────────────────────

    private fun openInput(context: Context, uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri)
            ?: throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法读取所选文件",
            )

    private fun openOutput(context: Context, uri: Uri): OutputStream =
        context.contentResolver.openOutputStream(uri, "w")
            ?: throw ArchiveLabException(
                ArchiveLabException.Code.IO_FAILURE,
                "无法写入所选位置",
            )

    /** 删除 SAF 里未写完的成品；返回失败原因，删除成功时为 null。 */
    private fun deleteDocument(context: Context, uri: Uri): Throwable? = runCatching {
        if (DocumentsContract.isDocumentUri(context, uri)) {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
    }.exceptionOrNull()

    /** SAF 显示名与大小；提供方不给或查询出错时如实返回 null / -1（页面显示回退名，不编造）。 */
    private fun describe(context: Context, uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = -1L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        } catch (error: RuntimeException) {
            // 显式决策：显示名与大小只是元数据，个别文档提供方不支持这两列时查询会抛错。
            // 此时如实回退为「未知」（名字用回退名、体积按未知处理并照常按流读取），
            // 页面上可见回退结果；真正的读取失败会在打开输入流时另行上屏。
        }
        return name to size
    }

    private fun describe(error: Throwable): String =
        error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
}
