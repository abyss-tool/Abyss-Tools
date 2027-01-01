package com.abyss.tools.feature.filemgr

import com.abyss.tools.core.common.UiState
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 存储分析（C2-4，FileMgrController 的扩展函数）：以扫描时活动栏位置为源。
 *  - 大文件 Top 50：shell 用契约 largeFiles + statBatch + parseSizePaths；Local 本地遍历；
 *    SAF 明示「暂不支持」（DocumentsContract 无法高效递归枚举，不冒充）；
 *  - 当前目录占用 Top 30：shell 用契约 dirSizes + parseDirSizes；Local 本地遍历。
 * 结果走 UiState 三态；[AnalyzerRow.path] 一律归一为绝对路径，点击跳到其父目录。
 */
internal fun FileMgrController.scanLargeFiles(paneIndex: Int, minBytes: Long) {
    val loc = state.panes[paneIndex].location
    state.largeFileMinBytes = minBytes
    state.analyzerSourceLabel = locationLabel(loc)
    state.largeFiles = UiState.Loading
    launch {
        state.largeFiles = when (loc) {
            is FsLocation.Saf -> UiState.Error(
                "SAF 共享存储通道暂不支持大文件扫描，请切换到 shell 或本应用目录栏",
                retryable = false,
            )
            is FsLocation.Local -> withContext(Dispatchers.IO) {
                runCatching { localLargeFiles(File(loc.dir), minBytes) }
            }.toUiState()
            is FsLocation.Shell ->
                if (!state.shellAvailable) {
                    UiState.Error("Shizuku shell 未授权，无法扫描 shell 全域", retryable = false)
                } else {
                    shellLargeFiles(loc.path, minBytes).toUiState()
                }
        }
    }
}

internal fun FileMgrController.scanDirSizes(paneIndex: Int) {
    val loc = state.panes[paneIndex].location
    state.analyzerSourceLabel = locationLabel(loc)
    state.dirSizes = UiState.Loading
    launch {
        state.dirSizes = when (loc) {
            is FsLocation.Saf -> UiState.Error(
                "SAF 共享存储通道暂不支持目录占用统计，请切换到 shell 或本应用目录栏",
                retryable = false,
            )
            is FsLocation.Local -> withContext(Dispatchers.IO) {
                runCatching { localDirSizes(File(loc.dir)) }
            }.toUiState()
            is FsLocation.Shell ->
                if (!state.shellAvailable) {
                    UiState.Error("Shizuku shell 未授权，无法统计 shell 目录占用", retryable = false)
                } else {
                    shellDirSizes(loc).toUiState()
                }
        }
    }
}

/** 点击分析条目 → 活动栏跳到其父目录（路径不在该栏通道可达范围内时明示）。 */
internal fun FileMgrController.openAnalyzerRow(row: AnalyzerRow) {
    val pane = state.activePane
    val parent = FmTypes.parentDir(row.path)
    val target: FsLocation? = when (val loc = pane.location) {
        is FsLocation.Shell -> FsLocation.Shell(parent)
        is FsLocation.Local -> {
            val root = state.localRoots.firstOrNull { parent == it.second.rootPath || parent.startsWith(it.second.rootPath + "/") }
            when {
                root != null -> FsLocation.Local(root.second.rootLabel, root.second.rootPath, parent)
                parent.startsWith(loc.rootPath) -> loc.copy(dir = parent)
                else -> null
            }
        }
        is FsLocation.Saf -> null
    }
    if (target == null) {
        state.pushNotice(false, "该路径不在当前栏可达范围内：$parent")
        return
    }
    state.page = FmPage.BROWSER
    navigate(state.activePane, target)
}

// ── shell 通道（契约命令）────────────────────────────────────────────

private suspend fun FileMgrController.shellLargeFiles(path: String, minBytes: Long): Result<List<AnalyzerRow>> =
    runCatching {
        val found = gateway.exec(FileMgrCommands.largeFiles(path, minBytes, FmAnalyzer.LARGE_LIMIT)).getOrNull()
            ?: throw IOException("shell 通道不可用")
        if (!found.isSuccess) {
            throw IOException(found.stderr.takeIf { it.isNotBlank() }?.trim() ?: "大文件扫描命令失败")
        }
        val paths = FileMgrCommands.parseFindPaths(found.stdout).take(FmAnalyzer.LARGE_LIMIT)
        if (paths.isEmpty()) return@runCatching emptyList()
        val sizes = ArrayList<FileMgrCommands.FileSizeRow>()
        for (batch in paths.chunked(FileMgrCommands.STAT_BATCH_LIMIT)) {
            val out = gateway.exec(FileMgrCommands.statBatch(batch)).getOrNull() ?: throw IOException("shell 通道中断")
            if (!out.isSuccess) throw IOException("读取文件大小失败")
            sizes += FileMgrCommands.parseSizePaths(out.stdout, batch).getOrThrow()
        }
        sizes.sortedByDescending { it.sizeBytes }.map { AnalyzerRow(FmTypes.lastSegment(it.path), it.path, it.sizeBytes, isDir = false) }
    }

private suspend fun FileMgrController.shellDirSizes(loc: FsLocation.Shell): Result<List<AnalyzerRow>> = runCatching {
    val out = gateway.exec(FileMgrCommands.dirSizes(loc.path, FmAnalyzer.DIR_LIMIT)).getOrNull()
        ?: throw IOException("shell 通道不可用")
    if (!out.isSuccess) throw IOException(out.stderr.takeIf { it.isNotBlank() }?.trim() ?: "目录占用统计命令失败")
    FileMgrCommands.parseDirSizes(out.stdout).map { row ->
        // du 在 cd 之后输出相对路径 → 归一为绝对路径
        val absolute = if (row.path.startsWith("/")) row.path else FileMgrIo.joinShellPath(loc.path, row.path)
        AnalyzerRow(FmTypes.lastSegment(absolute), absolute, row.sizeKb * 1024L, isDir = true)
    }
}

// ── Local 通道（本地遍历，节点封顶）──────────────────────────────────

private fun localLargeFiles(root: File, minBytes: Long): List<AnalyzerRow> {
    val hits = ArrayList<AnalyzerRow>()
    val counter = NodeCounter()
    walkFiles(root, counter) { file ->
        val size = file.length()
        if (size >= minBytes) hits += AnalyzerRow(file.name, file.absolutePath, size, isDir = false)
    }
    return hits.sortedByDescending { it.sizeBytes }.take(FmAnalyzer.LARGE_LIMIT)
}

/** 当前目录各子项的递归占用（撞节点上限整次中止 —— 部分结果会冒充完整统计，不展示）。 */
private fun localDirSizes(root: File): List<AnalyzerRow> {
    if (!root.isDirectory) throw IOException("目录不存在或已消失：${root.absolutePath}")
    val counter = NodeCounter()
    val rows = root.listFiles()?.map { child ->
        var bytes = 0L
        walkFiles(child, counter) { bytes += it.length() }
        AnalyzerRow(child.name, child.absolutePath, bytes, isDir = child.isDirectory)
    }.orEmpty()
    return rows.sortedByDescending { it.sizeBytes }.take(FmAnalyzer.DIR_LIMIT)
}

/** 节点计数器（跨多个子树共享预算）。 */
private class NodeCounter {
    private var visited = 0

    fun tick() {
        if (++visited > FmAnalyzer.LOCAL_NODE_CAP) {
            throw IOException("目录条目过多（超过 ${FmAnalyzer.LOCAL_NODE_CAP} 个节点），已中止扫描")
        }
    }
}

/** 文件遍历（每个目录节点过一次预算；超限抛 IOException 中止）。 */
private inline fun walkFiles(root: File, counter: NodeCounter, onFile: (File) -> Unit) {
    val queue = ArrayDeque<File>()
    if (root.isDirectory) queue.addLast(root) else if (root.isFile) onFile(root)
    while (queue.isNotEmpty()) {
        counter.tick()
        val dir = queue.removeFirst()
        val children = dir.listFiles() ?: continue
        for (child in children) {
            if (child.isDirectory) queue.addLast(child) else onFile(child)
        }
    }
}
