package com.abyss.tools.feature.filemgr

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 页面级导航（快速环境 / 回收站是文件管理器的子功能页，不单独登记工具）。 */
internal enum class FmPage(val label: String) {
    BROWSER("文件"),
    QUICK_ENV("快速环境"),
    TRASH("回收站"),
}

/** 操作结果横幅载体（ok=false 时用 WARN 色）。 */
internal data class Notice(val ok: Boolean, val text: String)

/** 存储用量卡数据（rootDf 为 shell 读到的 Root 卷只读展示，null = 不展示该行）。 */
internal data class StorageCards(
    val shared: SharedStorageStats?,
    val rootDf: FileMgrCommands.DfRow?,
)

/** 待确认 / 待输入的对话框载体。 */
internal sealed interface PendingDialog {
    data class NewFolder(val pane: Int) : PendingDialog
    data class Rename(val pane: Int, val row: FsRow) : PendingDialog
    data class Delete(val pane: Int, val row: FsRow) : PendingDialog
    data class MoveCopy(val fromPane: Int, val row: FsRow, val move: Boolean) : PendingDialog
    data class Properties(val pane: Int, val row: FsRow) : PendingDialog
}

/** 单栏状态：独立位置栈 + 独立 UiState（FR-002 双栏互不串栈）。 */
internal class PaneState(initial: FsLocation) {
    var location by mutableStateOf(initial)
    val back = ArrayList<FsLocation>()
    val forward = ArrayList<FsLocation>()
    var rows by mutableStateOf<UiState<List<FsRow>>>(UiState.Loading)
    var busy by mutableStateOf(false)

    /** 搜索态：query 非空即展开结果面板。 */
    var searchQuery by mutableStateOf("")
    var searchHits by mutableStateOf<UiState<List<FsSearchHit>>?>(null)

    /** 文件动作面板当前行（null = 收起）。 */
    var actionRow by mutableStateOf<FsRow?>(null)
}

/** 回收站一行（meta / payload 缺失 = 损坏条目，照列交人工处置）。 */
internal data class TrashRow(
    val entryDir: File,
    val meta: FileMgrTrash.TrashMeta?,
    val payload: File?,
) {
    val isBroken: Boolean get() = meta == null || payload == null
    val displayName: String get() = meta?.displayName ?: entryDir.name
    val sizeLabel: String get() = meta?.let { FsBytes.format(it.sizeBytes) } ?: "—"
}

internal class FileMgrState(initialSaf: FsLocation.Saf?, shellAvailable: Boolean) {

    var page by mutableStateOf(FmPage.BROWSER)

    /** SAF 授权树（null = 未授权，页面给授权引导）。 */
    var safTree by mutableStateOf(initialSaf)

    /** shell 通道可用性（FR-001 降级语义：不可用 → SAF-only 明示）。 */
    var shellAvailable by mutableStateOf(shellAvailable)

    var localRoots by mutableStateOf<List<Pair<String, FsLocation.Local>>>(emptyList())

    /** 双栏（窄屏只显示 activePane；宽屏并排）。 */
    val panes: List<PaneState>
    var activePane by mutableIntStateOf(0)

    var storage by mutableStateOf<UiState<StorageCards>?>(null)

    var notice by mutableStateOf<Notice?>(null)

    var dialog by mutableStateOf<PendingDialog?>(null)

    /** 快速环境页状态。 */
    var quickEnv by mutableStateOf<UiState<QuickEnvStats>>(UiState.Loading)
    var quickEnvBusy by mutableStateOf(false)

    /** 回收站页状态。 */
    var trash by mutableStateOf<UiState<List<TrashRow>>>(UiState.Loading)
    var trashBusy by mutableStateOf(false)

    init {
        // 起始栏：有 SAF 授权 → 共享存储；否则 shell /sdcard（未授权 shell 时页面明示降级）。
        val start: FsLocation = initialSaf ?: FsLocation.Shell("/sdcard")
        panes = listOf(PaneState(start), PaneState(start))
    }

    fun active(): PaneState = panes[activePane]

    /** 「另一栏」＝非活动栏（窄屏切活动栏，宽屏并排时为对侧）。 */
    fun other(): PaneState = panes[1 - activePane]

    fun pushNotice(ok: Boolean, text: String) {
        notice = Notice(ok, text)
    }
}

/**
 * 文件管理器编排（手动 DI 的小控制器，对齐 NetPolicyController）：
 * 三通道读写全走 [FileMgrIo] / [FileMgrVerifiedActions]，页面只消费状态。
 *
 * 删除纪律（N-RECV-001）：先拷载荷入回收站 → 写 meta → 再删原件；任一步失败
 * 整条回收站条目作废并保留原件 —— 绝不出现「两边都没有」。
 */
internal class FileMgrController(
    private val context: Context,
    private val gateway: ShellGateway,
    private val state: FileMgrState,
    private val scope: CoroutineScope,
    private val runner: ActionRunner,
    private val onOpenPreview: (Uri, String) -> Unit,
    private val onShare: (Intent) -> Unit,
) {

    private val trashRoot: File get() = FileMgrTrash.root(context.filesDir)

    // ── 协程与通用工具 ─────────────────────────────────────────────

    fun launch(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                state.pushNotice(false, t.message ?: "操作失败")
            }
        }
    }

    private fun requireApplied(effect: EffectState<*>, what: String) {
        when (effect) {
            is EffectState.Applied -> Unit
            is EffectState.Reverted -> throw IOException("$what 未生效（已自动回滚）：${effect.reason}")
            is EffectState.Blocked -> throw IOException("$what 被拒绝：${effect.error.humanMessage}")
            is EffectState.ProfileOnly -> throw IOException("当前档位不允许该操作")
        }
    }

    // ── 导航 ────────────────────────────────────────────────────────

    fun navigate(paneIndex: Int, target: FsLocation) {
        val pane = state.panes[paneIndex]
        if (pane.busy) return
        if (target == pane.location) {
            refresh(paneIndex)
            return
        }
        pane.back.add(pane.location)
        pane.forward.clear()
        pane.location = target
        pane.searchQuery = ""
        pane.searchHits = null
        refresh(paneIndex)
    }

    fun back(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        val previous = pane.back.removeLastOrNull() ?: return
        pane.forward.add(pane.location)
        pane.location = previous
        refresh(paneIndex)
    }

    fun forward(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        val next = pane.forward.removeLastOrNull() ?: return
        pane.back.add(pane.location)
        pane.location = next
        refresh(paneIndex)
    }

    fun up(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        when (val loc = pane.location) {
            is FsLocation.Shell -> if (!loc.isRoot()) navigate(paneIndex, FsLocation.Shell(parentOf(loc.path)))
            is FsLocation.Saf -> if (!loc.isRoot()) navigate(paneIndex, loc.copy(segments = loc.segments.dropLast(1), docId = null, docUri = null))
            is FsLocation.Local -> if (!loc.isRoot()) navigate(paneIndex, FsLocation.Local(loc.rootLabel, loc.rootPath, parentOf(loc.dir)))
        }
    }

    private fun parentOf(path: String): String {
        val trimmed = path.trimEnd('/')
        val parent = trimmed.substringBeforeLast('/', missingDelimiterValue = "")
        return parent.ifEmpty { "/" }
    }

    fun refresh(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        val target = pane.location
        launch {
            pane.busy = true
            try {
                pane.rows = when (target) {
                    is FsLocation.Saf -> withContext(Dispatchers.IO) { FileMgrIo.listSaf(context, target) }.toUiState()
                    is FsLocation.Local -> withContext(Dispatchers.IO) { FileMgrIo.listLocal(target) }.toUiState()
                    is FsLocation.Shell ->
                        if (!state.shellAvailable) {
                            UiState.Error("Shizuku shell 未授权，本栏暂不可浏览 shell 全域")
                        } else {
                            FileMgrIo.listShell(gateway, target.path).toUiState()
                        }
                }
            } finally {
                pane.busy = false
            }
        }
    }

    fun refreshStorage() {
        launch {
            val shared = withContext(Dispatchers.IO) { FileMgrIo.sharedStorageStats(context) }
            val df = if (state.shellAvailable) FileMgrIo.shellDf(gateway, "/data") else null
            state.storage = UiState.Data(StorageCards(shared = shared, rootDf = df))
        }
    }

    // ── 行点击（目录进入 / 文件预览）────────────────────────────────

    fun openRow(paneIndex: Int, row: FsRow) {
        val pane = state.panes[paneIndex]
        if (row.isDir) {
            when (val loc = pane.location) {
                is FsLocation.Saf -> navigate(
                    paneIndex,
                    loc.copy(
                        segments = loc.segments + row.name,
                        docId = row.ref,
                        docUri = FileMgrIo.safDocUri(loc, row.ref),
                    ),
                )
                is FsLocation.Shell -> navigate(paneIndex, FsLocation.Shell(row.ref))
                is FsLocation.Local -> navigate(paneIndex, FsLocation.Local(loc.rootLabel, loc.rootPath, row.ref))
            }
        } else {
            launch { previewRow(paneIndex, row) }
        }
    }

    private suspend fun previewRow(paneIndex: Int, row: FsRow) {
        when (val loc = state.panes[paneIndex].location) {
            is FsLocation.Saf -> onOpenPreview(Uri.parse(FileMgrIo.safDocUri(loc, row.ref)), row.name)
            is FsLocation.Local -> {
                val staged = withContext(Dispatchers.IO) {
                    val source = File(row.ref)
                    if (source.length() > FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES) {
                        throw IOException("文件 ${FsBytes.format(source.length())} 超出预览暂存上限，已拒绝")
                    }
                    val target = File(FileMgrIo.previewStageDir(context), row.name)
                    source.copyTo(target, overwrite = true)
                    target
                }
                onOpenPreview(FileMgrIo.stagedContentUri(context, staged), row.name)
            }
            is FsLocation.Shell -> {
                val staged = withContext(Dispatchers.IO) {
                    val target = File(FileMgrIo.previewStageDir(context), row.name)
                    FileMgrIo.shellToAppFile(gateway, row.ref, target, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                    target
                }
                onOpenPreview(FileMgrIo.stagedContentUri(context, staged), row.name)
            }
        }
    }

    fun shareRow(paneIndex: Int, row: FsRow) {
        launch {
            val uri = when (val loc = state.panes[paneIndex].location) {
                is FsLocation.Saf -> Uri.parse(FileMgrIo.safDocUri(loc, row.ref))
                is FsLocation.Local -> withContext(Dispatchers.IO) {
                    val source = File(row.ref)
                    if (source.length() > FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES) {
                        throw IOException("文件 ${FsBytes.format(source.length())} 超出分享暂存上限，已拒绝")
                    }
                    val target = File(FileMgrIo.previewStageDir(context), row.name)
                    source.copyTo(target, overwrite = true)
                    FileMgrIo.stagedContentUri(context, target)
                }
                is FsLocation.Shell -> withContext(Dispatchers.IO) {
                    val target = File(FileMgrIo.previewStageDir(context), row.name)
                    FileMgrIo.shellToAppFile(gateway, row.ref, target, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                    FileMgrIo.stagedContentUri(context, target)
                }
            }
            withContext(Dispatchers.Main) { onShare(FileMgrIo.shareIntent(context, uri, row.name)) }
        }
    }

    // ── 新建 / 重命名 ───────────────────────────────────────────────

    fun createFolder(paneIndex: Int, name: String) {
        if (!FileMgrCommands.isLegalEntryName(name)) {
            state.pushNotice(false, "名称不合法（不能为空，不能包含 / 或控制字符）")
            return
        }
        val pane = state.panes[paneIndex]
        launch {
            when (val loc = pane.location) {
                is FsLocation.Saf -> withContext(Dispatchers.IO) {
                    val parent = FileMgrIo.resolveSafDocUri(context, loc).getOrThrow()
                    FileMgrIo.createSafDir(context, parent, name).getOrThrow()
                }
                is FsLocation.Shell -> {
                    if (!state.shellAvailable) throw IOException("shell 未授权")
                    val target = FileMgrIo.joinShellPath(loc.path, name)
                    requireApplied(runner.run(FileMgrVerifiedActions.mkdir(gateway, target)), "新建目录")
                }
                is FsLocation.Local -> withContext(Dispatchers.IO) {
                    val dir = File(loc.dir, name)
                    if (!dir.mkdirs() || !dir.isDirectory) throw IOException("系统拒绝了新建目录")
                }
            }
            state.pushNotice(true, "已新建（读回验证通过）：$name")
            refresh(paneIndex)
        }
    }

    fun renameRow(paneIndex: Int, row: FsRow, newName: String) {
        if (!FileMgrCommands.isLegalEntryName(newName)) {
            state.pushNotice(false, "名称不合法（不能为空，不能包含 / 或控制字符）")
            return
        }
        val pane = state.panes[paneIndex]
        launch {
            when (val loc = pane.location) {
                is FsLocation.Saf -> withContext(Dispatchers.IO) {
                    FileMgrIo.renameSaf(context, FileMgrIo.safDocUri(loc, row.ref), newName).getOrThrow()
                }
                is FsLocation.Shell -> {
                    if (!state.shellAvailable) throw IOException("shell 未授权")
                    val to = FileMgrIo.joinShellPath(parentOf(row.ref), newName)
                    requireApplied(runner.run(FileMgrVerifiedActions.move(gateway, row.ref, to)), "重命名")
                }
                is FsLocation.Local -> withContext(Dispatchers.IO) {
                    val target = File(File(row.ref).parentFile ?: File(loc.dir), newName)
                    if (!File(row.ref).renameTo(target)) throw IOException("系统拒绝了重命名")
                    if (!target.exists()) throw IOException("重命名后未读回该条目，按失败处理")
                }
            }
            state.pushNotice(true, "已重命名（读回验证通过）：$newName")
            refresh(paneIndex)
        }
    }

    // ── 删除 → 回收站（N-RECV-001）─────────────────────────────────

    fun deleteRow(paneIndex: Int, row: FsRow) {
        val pane = state.panes[paneIndex]
        launch {
            val loc = pane.location
            if (loc is FsLocation.Shell && row.isDir) {
                throw IOException("shell 通道暂不提供目录删除（目录载荷回收未实现，明示不做）")
            }
            val entryDir = FileMgrTrash.newEntryDir(trashRoot, System.currentTimeMillis())
            try {
                val payload = File(entryDir, FileMgrTrash.PAYLOAD_NAME)
                val parentRef: String = when (loc) {
                    is FsLocation.Saf -> withContext(Dispatchers.IO) { FileMgrIo.resolveSafDocUri(context, loc).getOrThrow() }
                    is FsLocation.Shell -> parentOf(row.ref)
                    is FsLocation.Local -> File(row.ref).parentFile?.absolutePath ?: loc.dir
                }
                // ① 载荷先行（流式 / 分块，失败即中止，原件不动）。
                when (loc) {
                    is FsLocation.Saf -> withContext(Dispatchers.IO) {
                        if (row.isDir) {
                            FileMgrIo.copySafTree(context, loc, row.ref, payload)
                        } else {
                            FileMgrIo.openSafInput(context, FileMgrIo.safDocUri(loc, row.ref)).use { input ->
                                java.io.FileOutputStream(payload).use { input.copyTo(it) }
                            }
                        }
                    }
                    is FsLocation.Local -> withContext(Dispatchers.IO) { copyLocalTree(File(row.ref), payload) }
                    is FsLocation.Shell -> FileMgrIo.shellToAppFile(gateway, row.ref, payload, FileMgrIo.TRASH_SHELL_LIMIT_BYTES)
                }
                // ② meta 落盘（写失败 → 条目作废，原件不动）。
                FileMgrTrash.writeMeta(
                    entryDir,
                    FileMgrTrash.TrashMeta(
                        id = entryDir.name,
                        originKind = loc.channel.name,
                        originParent = parentRef,
                        displayName = row.name,
                        sizeBytes = if (payload.isFile) payload.length() else FileMgrTrash.dirSize(payload),
                        deletedAtMs = System.currentTimeMillis(),
                    ),
                )
                // ③ 删除原件（SAF / LOCAL 平台断言；SHELL 走 VerifiedAction，回滚 = 载荷写回）。
                when (loc) {
                    is FsLocation.Saf -> withContext(Dispatchers.IO) {
                        FileMgrIo.deleteSaf(context, FileMgrIo.safDocUri(loc, row.ref)).getOrThrow()
                    }
                    is FsLocation.Local -> withContext(Dispatchers.IO) {
                        if (!File(row.ref).deleteRecursively()) throw IOException("原件删除失败，回收站条目已作废并保留原件")
                    }
                    is FsLocation.Shell -> requireApplied(
                        runner.run(FileMgrVerifiedActions.remove(gateway, row.ref, payload, payload.length())),
                        "删除",
                    )
                }
                state.pushNotice(true, "已移入回收站：${row.name}")
                refresh(paneIndex)
            } catch (t: Throwable) {
                entryDir.deleteRecursively()
                throw t
            }
        }
    }

    /** local 目录 / 文件 → 回收站载荷（递归复制；空间不足由 IOException 如实抛出）。 */
    private fun copyLocalTree(source: File, target: File) {
        if (source.isFile) {
            source.copyTo(target, overwrite = true)
            return
        }
        if (!target.mkdirs()) throw IOException("无法在回收站创建目录载荷")
        source.listFiles()?.forEach { child ->
            copyLocalTree(child, File(target, child.name))
        }
    }

    // ── 跨栏复制 / 移动（FR-004：跨通道显式确认，不做透明搬运）──────

    fun moveCopyToOtherPane(fromPane: Int, row: FsRow, move: Boolean) {
        launch {
            doMoveCopy(fromPane, row, state.panes[1 - fromPane].location, move)
            state.pushNotice(true, if (move) "已移动（读回验证通过）" else "已复制（读回验证通过）")
            refresh(fromPane)
            refresh(1 - fromPane)
        }
    }

    private suspend fun doMoveCopy(fromPane: Int, row: FsRow, to: FsLocation, move: Boolean) {
        val from = state.panes[fromPane].location
        // shell → shell：同通道直运（mv / cp -r，目录也支持），不过暂存。
        if (from is FsLocation.Shell && to is FsLocation.Shell) {
            if (!state.shellAvailable) throw IOException("shell 未授权")
            val targetPath = FileMgrIo.joinShellPath(to.path, row.name)
            check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
            if (FileMgrIo.shellExists(gateway, targetPath)) throw IOException("目标已存在同名条目（不覆盖）")
            val action = if (move) {
                FileMgrVerifiedActions.move(gateway, row.ref, targetPath)
            } else {
                FileMgrVerifiedActions.copyTree(gateway, row.ref, targetPath)
            }
            requireApplied(runner.run(action), if (move) "移动" else "复制")
            return
        }
        var stagedSource: File? = null
        try {
            when (to) {
                is FsLocation.Saf -> withContext(Dispatchers.IO) {
                    val parentDocUri = FileMgrIo.resolveSafDocUri(context, to).getOrThrow()
                    val occupied = FileMgrIo.findSafChild(context, parentDocUri, row.name).getOrNull() != null
                    if (occupied) throw IOException("目标已存在同名条目（不覆盖）")
                    val targetUri = android.provider.DocumentsContract.createDocument(
                        context.contentResolver,
                        Uri.parse(parentDocUri),
                        FileMgrIo.guessMime(row.name),
                        row.name,
                    )?.toString() ?: throw IOException("目标位置创建文件被拒绝")
                    val output = context.contentResolver.openOutputStream(Uri.parse(targetUri))
                        ?: throw IOException("目标位置不可写")
                    output.use { sink -> stagedSource = pump(from, row, sink) }
                }
                is FsLocation.Local -> withContext(Dispatchers.IO) {
                    val target = File(to.dir, row.name)
                    if (target.exists()) throw IOException("目标已存在同名条目（不覆盖）")
                    java.io.FileOutputStream(target).use { sink -> stagedSource = pump(from, row, sink) }
                    if (!target.isFile) throw IOException("目标读回失败，按失败处理")
                }
                is FsLocation.Shell -> {
                    if (!state.shellAvailable) throw IOException("shell 未授权")
                    if (row.isDir) throw IOException("跨通道写入 shell 目标暂只支持文件（目录明示不做）")
                    val targetPath = FileMgrIo.joinShellPath(to.path, row.name)
                    check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
                    if (FileMgrIo.shellExists(gateway, targetPath)) throw IOException("目标已存在同名条目（不覆盖）")
                    val staged = File(FileMgrIo.previewStageDir(context), row.name)
                    withContext(Dispatchers.IO) {
                        java.io.FileOutputStream(staged).use { sink -> stagedSource = pump(from, row, sink) }
                    }
                    requireApplied(runner.run(FileMgrVerifiedActions.writeFile(gateway, staged, targetPath)), "写入目标")
                }
            }
            // 移动语义 = 拷贝已验证通过后删原件（shell 来源的回滚载荷 = 暂存文件）。
            if (move) {
                when (from) {
                    is FsLocation.Saf -> withContext(Dispatchers.IO) {
                        FileMgrIo.deleteSaf(context, FileMgrIo.safDocUri(from, row.ref)).getOrThrow()
                    }
                    is FsLocation.Local -> withContext(Dispatchers.IO) {
                        if (!File(row.ref).deleteRecursively()) throw IOException("原件删除失败（复制已完成，可手动删除）")
                    }
                    is FsLocation.Shell -> {
                        val payload = stagedSource ?: throw IOException("暂存缺失，无法安全删除原件")
                        requireApplied(
                            runner.run(FileMgrVerifiedActions.remove(gateway, row.ref, payload, payload.length())),
                            "原件删除",
                        )
                    }
                }
            }
        } finally {
            stagedSource?.delete()
        }
    }

    /** 从来源通道把文件流泵到目标输出流；shell 来源会先分块暂存（返回暂存文件供回滚）。 */
    private suspend fun pump(from: FsLocation, row: FsRow, sink: java.io.OutputStream): File? = when (from) {
        is FsLocation.Saf -> {
            FileMgrIo.openSafInput(context, FileMgrIo.safDocUri(from, row.ref)).use { it.copyTo(sink) }
            null
        }
        is FsLocation.Local -> {
            java.io.FileInputStream(File(row.ref)).use { it.copyTo(sink) }
            null
        }
        is FsLocation.Shell -> {
            val staged = File(FileMgrIo.previewStageDir(context), row.name)
            FileMgrIo.shellToAppFile(gateway, row.ref, staged, FileMgrIo.TRASH_SHELL_LIMIT_BYTES)
            java.io.FileInputStream(staged).use { it.copyTo(sink) }
            staged
        }
    }

    // ── 搜索（FR-009：限 500 条）────────────────────────────────────

    fun runSearch(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        val query = pane.searchQuery.trim()
        if (query.isEmpty()) return
        launch {
            when (val loc = pane.location) {
                is FsLocation.Shell -> {
                    if (!state.shellAvailable) return@launch
                    pane.searchHits = FileMgrIo.searchShell(gateway, loc.path, query).toUiState()
                }
                is FsLocation.Local -> pane.searchHits = withContext(Dispatchers.IO) {
                    runCatching { searchLocalTree(loc, query) }.toUiState()
                }
                is FsLocation.Saf -> pane.searchHits = UiState.Error("SAF 通道的递归搜索暂未提供（不冒充，等待后续批次）")
            }
        }
    }

    private fun searchLocalTree(loc: FsLocation.Local, query: String): List<FsSearchHit> {
        val hits = ArrayList<FsSearchHit>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<File>()
        File(loc.dir).takeIf { it.isDirectory }?.let { queue.addLast(it) }
        while (queue.isNotEmpty() && hits.size < FileMgrCommands.FIND_RESULT_CAP) {
            val dir = queue.removeFirst()
            if (!visited.add(dir.absolutePath)) continue
            if (visited.size > 5000) break
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name.contains(query, ignoreCase = true)) {
                    hits += FsSearchHit(child.absolutePath, child.name, child.isDirectory)
                    if (hits.size >= FileMgrCommands.FIND_RESULT_CAP) break
                }
                if (child.isDirectory) queue.addLast(child)
            }
        }
        return hits
    }

    /** 搜索结果点击 → 跳到命中项所在父目录（进入后清结果面板）。 */
    fun openSearchHit(paneIndex: Int, hit: FsSearchHit) {
        val pane = state.panes[paneIndex]
        when (pane.location) {
            is FsLocation.Shell -> navigate(paneIndex, FsLocation.Shell(parentOf(hit.path)))
            is FsLocation.Local -> {
                val loc = pane.location as FsLocation.Local
                navigate(paneIndex, FsLocation.Local(loc.rootLabel, loc.rootPath, parentOf(hit.path)))
            }
            else -> Unit
        }
        pane.searchHits = null
    }

    // ── 快速环境（N-QENV-001）──────────────────────────────────────

    fun refreshQuickEnv() {
        launch {
            state.quickEnv = withContext(Dispatchers.IO) {
                runCatching { FileMgrIo.scanQuickEnv(FileMgrIo.quickEnvRoot(context)) }.toUiState()
            }
        }
    }

    fun cleanQuickEnv() {
        if (state.quickEnvBusy) return
        launch {
            state.quickEnvBusy = true
            try {
                val failure = withContext(Dispatchers.IO) {
                    FileMgrIo.cleanQuickEnv(FileMgrIo.quickEnvRoot(context))
                }
                if (failure != null) {
                    state.pushNotice(false, "清理未完成：${failure.message}")
                } else {
                    state.pushNotice(true, "快速环境已清空")
                }
            } finally {
                state.quickEnvBusy = false
            }
            refreshQuickEnv()
        }
    }

    // ── 回收站（N-RECV-001）────────────────────────────────────────

    fun refreshTrash() {
        launch {
            // 打开回收站先跑 7 天清扫（无后台常驻，与 dump 语义同款）。
            withContext(Dispatchers.IO) { FileMgrTrash.sweep(trashRoot, System.currentTimeMillis()) }
            state.trash = withContext(Dispatchers.IO) {
                runCatching { FileMgrTrash.scan(trashRoot).map { TrashRow(it.dir, it.meta, it.payload) } }.toUiState()
            }
        }
    }

    fun restoreTrash(row: TrashRow) {
        if (state.trashBusy) return
        launch {
            state.trashBusy = true
            try {
                val meta = row.meta ?: throw IOException("条目元数据损坏，无法自动恢复")
                val payload = row.payload ?: throw IOException("条目载荷缺失，无法自动恢复")
                when (meta.originKind) {
                    ChannelKind.LOCAL.name -> withContext(Dispatchers.IO) {
                        val parent = File(meta.originParent)
                        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("原父目录无法重建，条目保留")
                        val target = File(parent, meta.displayName)
                        if (target.exists()) throw IOException("目标已被占用，条目保留在回收站")
                        if (payload.isDirectory) copyDir(payload, target) else payload.copyTo(target)
                    }
                    ChannelKind.SAF.name -> withContext(Dispatchers.IO) {
                        val occupied = FileMgrIo.findSafChild(context, meta.originParent, meta.displayName).getOrNull() != null
                        val plan = FileMgrTrash.planRestore(meta, occupied, targetWritable = true)
                        check(plan is FileMgrTrash.RestorePlan.Ready) { restoreDenyReason(plan) }
                        if (payload.isDirectory) {
                            restoreSafTree(payload, Uri.parse(meta.originParent), meta.displayName)
                        } else {
                            val created = android.provider.DocumentsContract.createDocument(
                                context.contentResolver,
                                Uri.parse(meta.originParent),
                                FileMgrIo.guessMime(meta.displayName),
                                meta.displayName,
                            )?.toString() ?: throw IOException("目标位置创建失败，条目保留")
                            val output = context.contentResolver.openOutputStream(Uri.parse(created))
                                ?: throw IOException("目标位置不可写，条目保留")
                            output.use { sink -> java.io.FileInputStream(payload).use { it.copyTo(sink) } }
                        }
                    }
                    ChannelKind.SHELL.name -> {
                        if (!state.shellAvailable) throw IOException("shell 未授权，无法恢复该条目（已保留）")
                        val parent = meta.originParent.trimEnd('/')
                        val targetPath = FileMgrIo.joinShellPath(parent, meta.displayName)
                        val writable = WriteGuard.decide(parent) is WriteGuard.Decision.Allowed
                        val occupied = FileMgrIo.shellExists(gateway, targetPath)
                        val plan = FileMgrTrash.planRestore(meta, occupied, writable)
                        check(plan is FileMgrTrash.RestorePlan.Ready) { restoreDenyReason(plan) }
                        requireApplied(runner.run(FileMgrVerifiedActions.writeFile(gateway, payload, targetPath)), "恢复")
                    }
                    else -> throw IOException("未知来源通道：${meta.originKind}（条目保留）")
                }
                if (!row.entryDir.deleteRecursively() && row.entryDir.exists()) {
                    throw IOException("恢复成功但回收站条目清除失败，请手动彻底删除")
                }
                state.pushNotice(true, "已恢复：${meta.displayName}")
            } finally {
                state.trashBusy = false
            }
            refreshTrash()
        }
    }

    private fun copyDir(source: File, target: File) {
        if (source.isFile) {
            source.copyTo(target)
            return
        }
        if (!target.mkdirs()) throw IOException("无法重建目录：${target.name}")
        source.listFiles()?.forEach { child -> copyDir(child, File(target, child.name)) }
    }

    /** SAF 目录载荷整树恢复：逐层 createDocument 重建目录并流式写回文件。 */
    private suspend fun restoreSafTree(payloadDir: File, parentUri: Uri, name: String) {
        val dirUri = withContext(Dispatchers.IO) {
            android.provider.DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                android.provider.DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            ) ?: throw IOException("目标位置创建目录失败，条目保留")
        }
        payloadDir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                restoreSafTree(child, dirUri, child.name)
            } else {
                withContext(Dispatchers.IO) {
                    val created = android.provider.DocumentsContract.createDocument(
                        context.contentResolver,
                        dirUri,
                        FileMgrIo.guessMime(child.name),
                        child.name,
                    )?.toString() ?: throw IOException("目标位置创建文件失败，条目保留")
                    val output = context.contentResolver.openOutputStream(Uri.parse(created))
                        ?: throw IOException("目标位置不可写，条目保留")
                    output.use { sink -> java.io.FileInputStream(child).use { it.copyTo(sink) } }
                }
            }
        }
    }

    private fun restoreDenyReason(plan: FileMgrTrash.RestorePlan): String = when (plan) {
        FileMgrTrash.RestorePlan.Occupied -> "目标已被同名条目占用"
        is FileMgrTrash.RestorePlan.NotWritable -> plan.reason
        FileMgrTrash.RestorePlan.Broken -> "条目损坏"
        FileMgrTrash.RestorePlan.Ready -> ""
    }

    fun purgeTrash(row: TrashRow) {
        if (state.trashBusy) return
        launch {
            state.trashBusy = true
            try {
                withContext(Dispatchers.IO) {
                    if (!row.entryDir.deleteRecursively() && row.entryDir.exists()) throw IOException("无法清除该条目")
                }
                state.pushNotice(true, "已彻底删除：${row.displayName}")
            } finally {
                state.trashBusy = false
            }
            refreshTrash()
        }
    }

    fun emptyTrash() {
        if (state.trashBusy) return
        launch {
            state.trashBusy = true
            try {
                val entries = withContext(Dispatchers.IO) { FileMgrTrash.scan(trashRoot) }
                var failed = 0
                withContext(Dispatchers.IO) {
                    entries.forEach { entry ->
                        if (!entry.dir.deleteRecursively() && entry.dir.exists()) failed++
                    }
                }
                if (failed > 0) {
                    state.pushNotice(false, "有 $failed 个条目未能清除")
                } else {
                    state.pushNotice(true, "回收站已清空")
                }
            } finally {
                state.trashBusy = false
            }
            refreshTrash()
        }
    }
}

private fun <T> Result<T>.toUiState(): UiState<T> = fold(
    onSuccess = { UiState.Data(it) },
    onFailure = { UiState.Error(it.message ?: it.javaClass.simpleName) },
)
