package com.abyss.tools.feature.filemgr

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.abyss.tools.core.shell.ShellGateway
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android 侧文件 IO 收口（N-FM-001，纪律对齐 ArchiveLabIo：纯 JVM 内核只认
 * 路径与流，Uri / ContentResolver / FileProvider 全部收敛在此，页面只做状态编排）。
 *
 * 安全与诚实边界（页面文案同步声明）：
 *  - SAF 通道零权限：只浏览用户授权的目录树；SAF 写操作用平台 API 自带的
 *    布尔断言 + findFile 读回，绝不「调用成功就当成功」；
 *  - shell 通道写入全部经 [FileMgrVerifiedActions]（apply → 读回断言 → 回滚）；
 *  - shell 二进制搬运 = `dd | base64` 分块（MIME 解码容忍换行），预览暂存上限
 *    [PREVIEW_STAGE_LIMIT_BYTES]，回收站载荷上限 [TRASH_SHELL_LIMIT_BYTES]
 *    —— 超限如实拒绝并给理由，不静默截断；
 *  - 暂存 / 预览缓存用完即清（页面打开时清上一轮，无后台常驻）。
 */
internal object FileMgrIo {

    private const val AUTHORITY = "com.abyss.tools.fileprovider"
    private const val PREFS = "abyss_filemgr"
    private const val KEY_SAF_TREE = "saf_tree"

    /** 预览暂存上限（与 PreviewOptions 默认预算同口径）。 */
    const val PREVIEW_STAGE_LIMIT_BYTES: Long = 64L * 1024 * 1024

    /** shell 来源入回收站的载荷上限（超限给「不入回收站」的显式选择）。 */
    const val TRASH_SHELL_LIMIT_BYTES: Long = 256L * 1024 * 1024

    private const val IO_BUFFER_BYTES = 64 * 1024

    private val CHILD_PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    private val CHILD_PROJECTION_FALLBACK = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )

    // ── SAF 通道 ────────────────────────────────────────────────────

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 当前 SAF 树位置（有授权 + 持久权限仍在才算数；读不到不猜）。 */
    fun safLocation(context: Context): FsLocation.Saf? {
        val raw = prefs(context).getString(KEY_SAF_TREE, null) ?: return null
        val treeUri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        val held = context.contentResolver.persistedUriPermissions
            .any { it.uri == treeUri && it.isReadPermission }
        if (!held) return null
        return runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            FsLocation.Saf(
                treeUri = raw,
                rootDocId = rootDocId,
                segments = emptyList(),
                docId = rootDocId,
                docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId).toString(),
            )
        }.getOrNull()
    }

    /** 接受用户授权的树（持久化 + 记偏好；失败如实返回 null）。 */
    fun adoptTree(context: Context, treeUri: Uri): FsLocation.Saf? {
        return runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            prefs(context).edit().putString(KEY_SAF_TREE, treeUri.toString()).apply()
            safLocation(context)
        }.getOrNull()
    }

    /** 解析 SAF 位置到当前目录的 document uri（docUri 提示缺失时沿段名从树根走）。 */
    fun resolveSafDocUri(context: Context, loc: FsLocation.Saf): Result<String> = runCatching {
        loc.docUri?.let { return@runCatching it }
        val treeUri = Uri.parse(loc.treeUri)
        var docId: String = loc.rootDocId
        for (segment in loc.segments) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val child = queryChildren(context, childrenUri)
                .firstOrNull { it.second.name == segment }
                ?: throw IOException("目录不存在或已改名：$segment")
            if (!child.second.isDir) throw IOException("路径中有同名文件占位：$segment")
            docId = child.first
        }
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
    }

    /** SAF 列目录（每行 ref = documentId；元数据列缺失如实 null）。 */
    fun listSaf(context: Context, loc: FsLocation.Saf): Result<List<FsRow>> = runCatching {
        val docUri = resolveSafDocUri(context, loc).getOrThrow()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            Uri.parse(loc.treeUri),
            DocumentsContract.getDocumentId(Uri.parse(docUri)),
        )
        queryChildren(context, childrenUri).map { (docId, node) ->
            FsRow(
                name = node.name,
                isDir = node.isDir,
                executable = false,
                sizeBytes = node.size.takeIf { it >= 0 },
                modeOctal = null,
                modifiedMs = node.modifiedMs,
                kind = ChannelKind.SAF,
                ref = docId,
            )
        }
    }

    /** 按 documentId 构造可操作 uri（行点击 / 删除 / 重命名 / 预览 / 分享用）。 */
    fun safDocUri(loc: FsLocation.Saf, docId: String): String =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(loc.treeUri), docId).toString()

    /** SAF 目录下按名找子项（新建 / 恢复的占用检查；读不到 → null 交由调用方明示）。 */
    fun findSafChild(context: Context, parentDocUri: String, name: String): Result<FsRow?> = runCatching {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            Uri.parse(parentDocUri),
            childDocIdOf(parentDocUri),
        )
        queryChildren(context, childrenUri)
            .firstOrNull { it.second.name == name }
            ?.let { (docId, node) ->
                FsRow(node.name, node.isDir, false, node.size.takeIf { s -> s >= 0 }, null, node.modifiedMs, ChannelKind.SAF, docId)
            }
    }

    /** SAF 新建目录（平台 API 返回 uri 才算成功，再 findFile 读回断言）。 */
    fun createSafDir(context: Context, parentDocUri: String, name: String): Result<String> = runCatching {
        val created = DocumentsContract.createDocument(
            context.contentResolver,
            Uri.parse(parentDocUri),
            DocumentsContract.Document.MIME_TYPE_DIR,
            name,
        ) ?: throw IOException("系统拒绝了新建目录")
        findSafChild(context, parentDocUri, name).getOrThrow()
            ?: throw IOException("新建后未读回该目录，按失败处理")
        created.toString()
    }

    /** SAF 重命名（返回新 document uri；读不到改名结果按失败处理）。 */
    fun renameSaf(context: Context, docUri: String, newName: String): Result<String> = runCatching {
        val renamed = DocumentsContract.renameDocument(context.contentResolver, Uri.parse(docUri), newName)
            ?: throw IOException("系统拒绝了重命名")
        renamed.toString()
    }

    /** SAF 删除（布尔断言；用于回收站拷贝完成后的原件移除）。 */
    fun deleteSaf(context: Context, docUri: String): Result<Unit> = runCatching {
        if (!DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(docUri))) {
            throw IOException("系统拒绝了删除")
        }
    }

    /** SAF 流读取（回收站拷贝 / 预览直达共用）。 */
    fun openSafInput(context: Context, docUri: String): java.io.InputStream =
        context.contentResolver.openInputStream(Uri.parse(docUri))
            ?: throw IOException("无法读取所选文件")

    // ── LOCAL 通道（本应用目录，java.io 直达）────────────────────────

    fun localBookmarks(context: Context): List<Pair<String, FsLocation.Local>> {
        val files = context.filesDir
        val cache = context.cacheDir
        val external = context.getExternalFilesDir(null)
        val result = ArrayList<Pair<String, FsLocation.Local>>(3)
        result += "应用数据" to FsLocation.Local("应用数据", files.absolutePath, files.absolutePath)
        result += "应用缓存" to FsLocation.Local("应用缓存", cache.absolutePath, cache.absolutePath)
        if (external != null) {
            result += "外部专属目录" to FsLocation.Local("外部专属目录", external.absolutePath, external.absolutePath)
        }
        return result
    }

    fun listLocal(loc: FsLocation.Local): Result<List<FsRow>> = runCatching {
        val dir = File(loc.dir)
        if (!dir.isDirectory) throw IOException("目录不存在或已消失：${loc.dir}")
        val rows = ArrayList<FsRow>()
        for (child in dir.listFiles().orEmpty()) {
            val isDir = child.isDirectory
            rows += FsRow(
                name = child.name,
                isDir = isDir,
                executable = !isDir && child.canExecute(),
                sizeBytes = if (isDir) null else child.length(),
                modeOctal = null,
                modifiedMs = child.lastModified(),
                kind = ChannelKind.LOCAL,
                ref = child.absolutePath,
            )
        }
        rows.sortedWith(compareByDescending<FsRow> { it.isDir }.thenBy { it.name })
    }

    // ── SHELL 通道（只读枚举 + 元数据增强）────────────────────────────

    /** shell 列目录：`ls -F` 出名字与类型，`stat` 批量补元数据（失败 → 有名无元数据，如实降级）。 */
    suspend fun listShell(gateway: ShellGateway, path: String): Result<List<FsRow>> {
        val lsResult = gateway.exec(FileMgrCommands.listDir(path)).getOrNull()
            ?: return Result.failure(IllegalStateException("shell 通道不可用"))
        if (!lsResult.isSuccess) {
            val reason = lsResult.stderr.takeIf { it.isNotBlank() }?.trim() ?: "系统拒绝读取该目录"
            return Result.failure(IllegalStateException(reason))
        }
        val entries = FileMgrCommands.parseLs(lsResult.stdout)
        val rows = entries.map { ls ->
            FsRow(
                name = ls.name,
                isDir = ls.isDir,
                executable = ls.isExecutable,
                sizeBytes = null,
                modeOctal = null,
                modifiedMs = null,
                kind = ChannelKind.SHELL,
                ref = joinShellPath(path, ls.name),
            )
        }
        // 元数据增强：符号链接按链接本身语义 stat（跟随目标会让删除语义失真）。
        val statable = entries.filter { !it.isSymlink }
        if (statable.isEmpty()) return Result.success(rows)
        val stats = ArrayList<FileMgrCommands.StatFields>(statable.size)
        for (batch in statable.chunked(FileMgrCommands.STAT_BATCH_LIMIT)) {
            val paths = batch.map { ls -> joinShellPath(path, ls.name) }
            val out = gateway.exec(FileMgrCommands.statBatch(paths)).getOrNull()
                ?: return Result.success(rows)
            if (!out.isSuccess) return Result.success(rows)
            val parsed = FileMgrCommands.parseStatBatch(out.stdout, paths.size).getOrNull()
                ?: return Result.success(rows)
            stats += parsed
        }
        val statsByName = HashMap<String, FileMgrCommands.StatFields>()
        statable.zip(stats).forEach { (ls, fields) -> statsByName[ls.name] = fields }
        return Result.success(
            rows.map { row ->
                val fields = statsByName[row.name] ?: return@map row
                row.copy(
                    isDir = row.isDir || fields.isDirectory,
                    sizeBytes = fields.sizeBytes,
                    modeOctal = fields.modeOctal,
                    modifiedMs = fields.modifiedAtSec * 1000L,
                )
            },
        )
    }

    /** shell 递归搜索。 */
    suspend fun searchShell(gateway: ShellGateway, root: String, query: String): Result<List<FsSearchHit>> {
        val out = gateway.exec(FileMgrCommands.findNames(root, query)).getOrNull()
            ?: return Result.failure(IllegalStateException("shell 通道不可用"))
        if (!out.isSuccess) {
            return Result.failure(IllegalStateException(out.stderr.takeIf { it.isNotBlank() }?.trim() ?: "搜索命令失败"))
        }
        return Result.success(
            FileMgrCommands.parseFindPaths(out.stdout).map { hitPath ->
                FsSearchHit(path = hitPath, name = hitPath.substringAfterLast('/'), isDir = !hitPath.endsWith("/"))
            },
        )
    }

    /**
     * shell → 应用分块拷贝（dd|base64；MIME 解码容忍换行）。
     * 空间不足 / 超上限 / 中途失败 → 抛错并清理半成品，绝不静默截断。
     */
    suspend fun shellToAppFile(
        gateway: ShellGateway,
        path: String,
        dest: File,
        limitBytes: Long,
    ) {
        val declared = shellFileSize(gateway, path)
            ?: throw IOException("读不到该文件的字节数，无法拷贝（不猜大小）")
        if (declared > limitBytes) {
            throw IOException("文件 ${FsBytes.format(declared)} 超过上限 ${FsBytes.format(limitBytes)}，已拒绝")
        }
        val usable = dest.parentFile?.usableSpace ?: 0L
        if (usable in 1 until declared) {
            throw IOException("可用空间 ${FsBytes.format(usable)} 不足以容纳 ${FsBytes.format(declared)}")
        }
        if (dest.exists() && !dest.delete()) throw IOException("暂存文件无法清空：${dest.name}")
        val chunkBytes = FileMgrCommands.SHELL_IO_CHUNK_BYTES
        val decoder = Base64.getMimeDecoder()
        val totalChunks = ((declared + chunkBytes - 1) / chunkBytes).toInt()
        if (totalChunks > FileMgrCommands.SHELL_IO_MAX_CHUNKS) {
            throw IOException("分块数超上限，已拒绝")
        }
        java.io.RandomAccessFile(dest, "rw").use { sink ->
            sink.setLength(0)
            var written = 0L
            for (index in 0 until totalChunks) {
                val out = gateway.exec(FileMgrCommands.readChunk(path, index)).getOrNull()
                    ?: throw IOException("shell 通道中断，拷贝中止")
                if (!out.isSuccess) throw IOException("读取分块失败（第 ${index + 1} 块），拷贝中止")
                val piece = decoder.decode(out.stdout.replace("\n", "").replace("\r", ""))
                sink.write(piece)
                written += piece.size
            }
            if (written != declared) {
                throw IOException("拷贝字节数不符（期望 $declared，实得 $written），已丢弃半成品")
            }
        }
        if (dest.length() != declared) throw IOException("落盘字节数与读回不符，已拒绝")
    }

    /** shell 文件字节数（读不到 = null，绝不猜）。 */
    private suspend fun shellFileSize(gateway: ShellGateway, path: String): Long? {
        val out = gateway.exec(FileMgrCommands.fileSize(path)).getOrNull() ?: return null
        if (!out.isSuccess) return null
        return out.stdout.trim().toLongOrNull()
    }

    /** Root 卷占用（df -P；shell 不可用返回 null，页面不展示该行）。 */
    suspend fun shellDf(gateway: ShellGateway, path: String): FileMgrCommands.DfRow? {
        val out = gateway.exec(FileMgrCommands.diskFree(path)).getOrNull() ?: return null
        if (!out.isSuccess) return null
        return FileMgrCommands.parseDf(out.stdout).firstOrNull()
    }

    /** shell 路径存在性（网关异常 = false → 调用方按「无法确认」拒绝，绝不猜）。 */
    suspend fun shellExists(gateway: ShellGateway, path: String): Boolean =
        gateway.exec(FileMgrCommands.exists(path)).getOrNull()?.isSuccess == true

    /**
     * SAF 目录树整树拷入本地目录（回收站载荷用）：
     * 节点数封顶 [SAF_TREE_NODE_CAP]、写前按可用空间兜底；任一子项失败即抛错
     * （调用方整条作废，绝不留半棵树）。
     */
    fun copySafTree(context: Context, loc: FsLocation.Saf, dirDocId: String, target: File) {
        if (!target.exists() && !target.mkdirs()) throw IOException("无法在回收站创建目录载荷")
        val treeUri = Uri.parse(loc.treeUri)
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<String, File>>() // documentId → 本地目标目录
        queue.addLast(dirDocId to target)
        visited += dirDocId
        var nodes = 0
        while (queue.isNotEmpty()) {
            val (docId, dir) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            for ((childId, node) in queryChildren(context, childrenUri)) {
                if (!visited.add(childId)) continue
                if (++nodes > SAF_TREE_NODE_CAP) throw IOException("目录条目过多，超出回收站能力，已中止")
                if (node.isDir) {
                    val subDir = File(dir, node.name)
                    if (!subDir.exists() && !subDir.mkdirs()) throw IOException("无法在回收站创建目录载荷")
                    queue.addLast(childId to subDir)
                } else {
                    val usable = dir.usableSpace
                    if (usable in 1..node.size) throw IOException("存储空间不足以容纳目录载荷，已中止")
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    val input = context.contentResolver.openInputStream(childUri)
                        ?: throw IOException("无法读取：${node.name}")
                    java.io.FileOutputStream(File(dir, node.name)).use { output ->
                        input.use { it.copyTo(output) }
                    }
                }
            }
        }
    }

    private const val SAF_TREE_NODE_CAP = 2000

    // ── 快速环境（N-QENV-001）────────────────────────────────────────

    /** 快速环境根：cacheDir 工作区（系统可随时清理 —— 页面常驻明示）。 */
    fun quickEnvRoot(context: Context): File = File(context.cacheDir, "quickenv")

    /** 清点占用：总字节 / 文件数 / 占用 TopN（节点与深度封顶，防巨型目录卡死）。 */
    fun scanQuickEnv(root: File, topN: Int = 20): QuickEnvStats {
        if (!root.isDirectory) {
            root.mkdirs()
            return QuickEnvStats(totalBytes = 0, fileCount = 0, top = emptyList())
        }
        val sizes = ArrayList<Pair<File, Long>>(256)
        var total = 0L
        var count = 0
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        var nodes = 0
        while (stack.isNotEmpty() && nodes < QUICK_ENV_NODE_CAP) {
            val dir = stack.removeFirst()
            nodes++
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (nodes++ > QUICK_ENV_NODE_CAP) break
                if (child.isDirectory) {
                    stack.addLast(child)
                } else {
                    val size = child.length()
                    total += size
                    count++
                    sizes += child to size
                }
            }
        }
        return QuickEnvStats(
            totalBytes = total,
            fileCount = count,
            top = sizes.sortedByDescending { it.second }.take(topN)
                .map { QuickEnvItem(name = it.first.name, sizeBytes = it.second) },
        )
    }

    /** 一键清理（只清空子项，保留根目录本身；返回首个失败原因）。 */
    fun cleanQuickEnv(root: File): Throwable? {
        if (!root.isDirectory) return null
        root.listFiles()?.forEach { child ->
            runCatching {
                if (!child.deleteRecursively() && child.exists()) {
                    throw IOException("无法清理：${child.name}")
                }
            }.onFailure { return it }
        }
        return null
    }

    private const val QUICK_ENV_NODE_CAP = 5000

    // ── 存储读数（FR-007 存储用量卡）─────────────────────────────────

    /** 共享卷读数（StatFs 常规口径；读不到返回 null，页面不冒充）。 */
    fun sharedStorageStats(context: Context): SharedStorageStats? = runCatching {
        val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
        SharedStorageStats(
            totalBytes = stat.totalBytes,
            availBytes = stat.availableBytes,
        )
    }.getOrNull()

    // ── 预览暂存与分享（N-FPV-010 URI 授权纪律）───────────────────────

    /** 预览 / 分享暂存目录（cacheDir/filemgr/preview/，FileProvider 已登记）。 */
    fun previewStageDir(context: Context): File =
        File(context.cacheDir, "filemgr/preview").apply { mkdirs() }

    /** 清上一轮暂存（页面打开时；返回首个失败原因，失败如实上横幅）。 */
    fun prunePreviewStage(context: Context): Throwable? = runCatching {
        val dir = previewStageDir(context)
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }.exceptionOrNull()

    /** 为分享 / 预览生成 content uri（SAF 直接用文档 uri；local / shell 先暂存）。 */
    fun stagedContentUri(context: Context, staged: File): Uri =
        FileProvider.getUriForFile(context, AUTHORITY, staged)

    /** 对外分享（chooser；FLAG_GRANT 逐 uri 授权，N-FPV-010 同款）。 */
    fun shareIntent(context: Context, uri: Uri, displayName: String): Intent {
        val mime = guessMime(displayName)
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "filemgr", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun guessMime(name: String): String =
        java.net.URLConnection.guessContentTypeFromName(name) ?: "application/octet-stream"

    // ── 引擎追加：统一读入口 / 打包来源收集 / 自定义书签 ─────────────

    private const val KEY_BOOKMARKS = "bookmarks"

    /** 自定义书签色点索引范围（与页面色板 5 色对齐，越界读写时收敛）。 */
    private val BOOKMARK_COLORS = 0..4

    /** 目录树展开（打包来源收集）的节点上限：巨型目录防卡死，超出如实报错。 */
    private const val COLLECT_NODE_CAP = 5000

    /** shell 暂存文件名的唯一序号（同名行并发打开互不覆盖）。 */
    private val stageSequence = AtomicLong(0)

    /** 统一读入口的句柄：stream 用完必须 [close]（同时删掉 shell 暂存件）。 */
    class Opened(val stream: InputStream, val staged: File?) : Closeable {
        override fun close() {
            try {
                stream.close()
            } finally {
                staged?.delete()
            }
        }
    }

    /**
     * 按位置通道打开一个文件行的只读流（哈希 / 解压 / 打包的统一来源入口）。
     *  - SAF：[openSafInput]；Local：FileInputStream（超过 [maxBytes] 抛 IOException）；
     *    Shell：[shellToAppFile] 暂存到 [previewStageDir] 后再 FileInputStream
     *    （暂存件随 [Opened.close] 删除；暂存上限即 [maxBytes]，超限在暂存阶段如实拒绝）；
     *  - 三个通道的流都套了读上限：超过 [maxBytes] 抛 IOException，绝不静默截断；
     *  - shell 分块暂存是阻塞式的（契约要求非挂起签名，内部 runBlocking），
     *    调用方须在 Dispatchers.IO 上调用，不要在主线程调用。
     */
    fun openInput(context: Context, gateway: ShellGateway, loc: FsLocation, row: FsRow, maxBytes: Long): Result<Opened> = runCatching {
        require(maxBytes >= 0L) { "读取上限不能为负：$maxBytes" }
        if (row.isDir) throw IOException("只能读取文件，目录请先用 collectSafFiles / collectLocalFiles 展开：${row.name}")
        val known = row.sizeBytes
        if (known != null && known > maxBytes) {
            throw IOException("文件 ${FsBytes.format(known)} 超过上限 ${FsBytes.format(maxBytes)}，已拒绝")
        }
        val limitMessage = "文件超出读取上限 ${FsBytes.format(maxBytes)}，已拒绝"
        when (loc) {
            is FsLocation.Saf -> {
                requireChannel(row, ChannelKind.SAF)
                Opened(LimitedInputStream(openSafInput(context, safDocUri(loc, row.ref)), maxBytes, limitMessage), null)
            }
            is FsLocation.Local -> {
                requireChannel(row, ChannelKind.LOCAL)
                val source = File(row.ref)
                if (!source.isFile) throw IOException("文件不存在或不是普通文件：${row.name}")
                if (source.length() > maxBytes) throw IOException(limitMessage)
                Opened(LimitedInputStream(FileInputStream(source), maxBytes, limitMessage), null)
            }
            is FsLocation.Shell -> {
                requireChannel(row, ChannelKind.SHELL)
                val staged = File(previewStageDir(context), "${stageSequence.incrementAndGet()}-${stageName(row.name)}")
                try {
                    runBlocking { shellToAppFile(gateway, row.ref, staged, maxBytes) }
                } catch (error: Throwable) {
                    // shellToAppFile 中途失败会留下半截暂存件，这里不把它留给下一轮清理。
                    staged.delete()
                    throw error
                }
                Opened(LimitedInputStream(FileInputStream(staged), maxBytes, limitMessage), staged)
            }
        }
    }

    /** 行与位置的通道必须一致（防止把别的栏的行拿去按本栏通道读）。 */
    private fun requireChannel(row: FsRow, channel: ChannelKind) {
        if (row.kind != channel) throw IOException("行与位置通道不一致：${row.name}（${row.kind.label} ≠ ${channel.label}）")
    }

    /** 暂存文件名：去掉路径分隔符与控制字符，并按 UTF-8 字节数封顶（文件系统上限 255 字节）。 */
    private fun stageName(name: String): String {
        val cleaned = entryComponent(name)
        var end = cleaned.length
        while (end > 0 && cleaned.substring(0, end).toByteArray(Charsets.UTF_8).size > 200) end--
        return cleaned.substring(0, end).ifEmpty { "file" }
    }

    /** 包内路径分量：路径分隔符与控制字符换成下划线（压缩包条目名只认 `/` 分层）。 */
    private fun entryComponent(name: String): String =
        buildString(name.length) {
            for (ch in name) append(if (ch == '/' || ch == '\\' || ch.isISOControl()) '_' else ch)
        }.ifEmpty { "_" }

    /**
     * SAF 目录树展开成打包来源（广度优先，按 documentId 防环）：文件行 → 只有它自己；
     * 目录行 → 树内全部文件。entryPath 以 [row.name] 开头、用 `/` 分层，第二项为 docId。
     * 节点数超过 [COLLECT_NODE_CAP] 如实失败，不返回半截清单。
     */
    fun collectSafFiles(context: Context, loc: FsLocation.Saf, row: FsRow): Result<List<Pair<String, String>>> = runCatching {
        requireChannel(row, ChannelKind.SAF)
        if (!row.isDir) return@runCatching listOf(entryComponent(row.name) to row.ref)
        val treeUri = Uri.parse(loc.treeUri)
        val result = ArrayList<Pair<String, String>>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<String, String>>()
        queue.addLast(row.ref to entryComponent(row.name))
        visited += row.ref
        var nodes = 0
        while (queue.isNotEmpty()) {
            val (docId, prefix) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            for ((childId, node) in queryChildren(context, childrenUri)) {
                if (!visited.add(childId)) continue
                if (++nodes > COLLECT_NODE_CAP) throw IOException("目录条目过多（超过 $COLLECT_NODE_CAP），已中止收集")
                val entryPath = "$prefix/${entryComponent(node.name)}"
                if (node.isDir) queue.addLast(childId to entryPath) else result += entryPath to childId
            }
        }
        result
    }

    /**
     * 本应用目录展开成打包来源：文件行 → 只有它自己；目录行 → 子树内全部文件。
     * entryPath 以 [row.name] 开头、用 `/` 分层，第二项为绝对路径。读不到的目录如实抛错。
     */
    fun collectLocalFiles(row: FsRow): List<Pair<String, String>> {
        requireChannel(row, ChannelKind.LOCAL)
        val source = File(row.ref)
        if (!source.exists()) throw IOException("条目不存在：${row.name}")
        if (!source.isDirectory) return listOf(entryComponent(row.name) to source.absolutePath)
        val result = ArrayList<Pair<String, String>>()
        val queue = ArrayDeque<Pair<File, String>>()
        queue.addLast(source to entryComponent(row.name))
        var nodes = 0
        while (queue.isNotEmpty()) {
            val (dir, prefix) = queue.removeFirst()
            val children = dir.listFiles() ?: throw IOException("无法读取目录：${dir.name}")
            for (child in children) {
                if (++nodes > COLLECT_NODE_CAP) throw IOException("目录条目过多（超过 $COLLECT_NODE_CAP），已中止收集")
                val entryPath = "$prefix/${entryComponent(child.name)}"
                if (child.isDirectory) queue.addLast(child to entryPath) else result += entryPath to child.absolutePath
            }
        }
        return result
    }

    // ── 自定义书签（SharedPreferences abyss_filemgr / bookmarks，org.json 序列化）────

    /**
     * 自定义书签：[ref] 按通道序列化位置（shell = 绝对路径；local = 目录绝对路径；
     * SAF = `{"tree":…,"segments":[…]}` JSON），构造与还原用 [bookmarkRef] / [bookmarkLocation]。
     */
    data class Bookmark(val label: String, val channel: ChannelKind, val ref: String, val color: Int)

    /** 位置 → 书签 ref（见 [Bookmark]）。 */
    fun bookmarkRef(loc: FsLocation): String = when (loc) {
        is FsLocation.Shell -> loc.path
        is FsLocation.Local -> loc.dir
        is FsLocation.Saf -> JSONObject()
            .put("tree", loc.treeUri)
            .put("segments", JSONArray(loc.segments))
            .toString()
    }

    /** 书签 → 位置；ref 坏 / 不是该通道的合法形态 → null（不猜）。 */
    fun bookmarkLocation(context: Context, bookmark: Bookmark): FsLocation? = when (bookmark.channel) {
        ChannelKind.SHELL -> bookmark.ref.takeIf { FileMgrCommands.isShellPath(it) }?.let { FsLocation.Shell(it) }
        ChannelKind.LOCAL -> bookmark.ref.takeIf { it.startsWith("/") }?.let { dir ->
            val root = localBookmarks(context).firstOrNull { (_, local) ->
                dir == local.rootPath || dir.startsWith(local.rootPath.trimEnd('/') + "/")
            }
            FsLocation.Local(
                rootLabel = root?.first ?: "本应用目录",
                rootPath = root?.second?.rootPath ?: dir,
                dir = dir,
            )
        }
        // SAF ref 是 JSON：解析失败按「书签损坏」返回 null，交页面明示。
        ChannelKind.SAF -> runCatching {
            val item = JSONObject(bookmark.ref)
            val treeUri = item.getString("tree")
            val segments = item.getJSONArray("segments")
            val tree = Uri.parse(treeUri)
            val docId = DocumentsContract.getTreeDocumentId(tree)
            FsLocation.Saf(
                treeUri = treeUri,
                rootDocId = docId,
                segments = (0 until segments.length()).map { segments.getString(it) },
                docId = docId,
                docUri = DocumentsContract.buildDocumentUriUsingTree(tree, docId).toString(),
            )
        }.getOrNull()
    }

    /** 读全部自定义书签；整表 JSON 损坏 → 空表（fail-closed，不猜不修）。 */
    fun readBookmarks(context: Context): List<Bookmark> {
        val raw = prefs(context).getString(KEY_BOOKMARKS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val label = item.optString("label", "").trim()
                val ref = item.optString("ref", "")
                val channel = ChannelKind.entries.firstOrNull { it.name == item.optString("channel", "") }
                if (label.isEmpty() || ref.isEmpty() || channel == null) return@mapNotNull null
                Bookmark(
                    label = label,
                    channel = channel,
                    ref = ref,
                    color = item.optInt("color", 0).coerceIn(BOOKMARK_COLORS),
                )
            }
        }.getOrElse {
            // 显式决策：书签表整体损坏时没有任何一条能被信任，返回空表比猜着修更诚实
            // （页面会显示「暂无书签」，用户重新收藏即可；原始串仍留在磁盘上可人工排查）。
            emptyList()
        }
    }

    /** 写回全部自定义书签（整表覆盖）。 */
    fun writeBookmarks(context: Context, list: List<Bookmark>) {
        val array = JSONArray()
        list.forEach { bookmark ->
            array.put(
                JSONObject()
                    .put("label", bookmark.label)
                    .put("channel", bookmark.channel.name)
                    .put("ref", bookmark.ref)
                    .put("color", bookmark.color.coerceIn(BOOKMARK_COLORS)),
            )
        }
        prefs(context).edit().putString(KEY_BOOKMARKS, array.toString()).apply()
    }

    // ── 内部 ────────────────────────────────────────────────────────

    private class DocNode(
        val name: String,
        val isDir: Boolean,
        val size: Long,
        val modifiedMs: Long?,
    )

    /** children 查询（SIZE / LAST_MODIFIED 列缺失时退三列，大小与时间如实 null）。 */
    private fun queryChildren(context: Context, childrenUri: Uri): List<Pair<String, DocNode>> {
        val full = runCatching { queryNodes(context, childrenUri, CHILD_PROJECTION, rich = true) }
        return full.getOrElse { error ->
            if (error !is IllegalArgumentException && error !is IllegalStateException) throw error
            queryNodes(context, childrenUri, CHILD_PROJECTION_FALLBACK, rich = false)
        }
    }

    private fun queryNodes(context: Context, childrenUri: Uri, projection: Array<String>, rich: Boolean): List<Pair<String, DocNode>> {
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("无法读取该目录的内容")
        return cursor.use { c ->
            val nodes = ArrayList<Pair<String, DocNode>>()
            while (c.moveToNext()) {
                val idIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                if (idIndex < 0 || mimeIndex < 0) continue
                val mime = c.getString(mimeIndex)
                val sizeIndex = if (rich) c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE) else -1
                val mtimeIndex = if (rich) c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED) else -1
                nodes += c.getString(idIndex) to DocNode(
                    name = if (nameIndex >= 0) c.getString(nameIndex) ?: "file" else "file",
                    isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    size = if (sizeIndex >= 0 && !c.isNull(sizeIndex)) c.getLong(sizeIndex) else -1L,
                    modifiedMs = if (mtimeIndex >= 0 && !c.isNull(mtimeIndex)) c.getLong(mtimeIndex) else null,
                )
            }
            nodes
        }
    }

    /** 从 childrenUri / documentUri 推 documentId（tree uri 形态固定：…/tree/<treeId>/document/<docId>）。 */
    private fun childDocIdOf(parentDocUri: String): String =
        DocumentsContract.getDocumentId(Uri.parse(parentDocUri))

    fun joinShellPath(dir: String, name: String): String =
        dir.trimEnd('/') + "/" + name

    /** 读上限流：累计读出超过 [maxBytes] 即抛 [IOException]（[message]），不截断不静默。 */
    private class LimitedInputStream(private val source: InputStream, private val maxBytes: Long, private val message: String) : InputStream() {
        private var served = 0L

        private fun account(read: Int): Int {
            if (read > 0 && read.toLong() > maxBytes - served) throw IOException(message)
            served += read
            return read
        }

        override fun read(): Int {
            val value = source.read()
            if (value >= 0) account(1)
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int = account(source.read(b, off, len))

        override fun available(): Int = source.available()

        override fun close() = source.close()
    }
}

/** 快速环境清点结果（占用 TopN 供页面直接渲染）。 */
internal data class QuickEnvStats(
    val totalBytes: Long,
    val fileCount: Int,
    val top: List<QuickEnvItem>,
)

internal data class QuickEnvItem(val name: String, val sizeBytes: Long)

/** 共享卷读数（used 由 total - avail 派生展示，不做四舍五入承诺）。 */
internal data class SharedStorageStats(val totalBytes: Long, val availBytes: Long) {
    val usedBytes: Long get() = totalBytes - availBytes
}
