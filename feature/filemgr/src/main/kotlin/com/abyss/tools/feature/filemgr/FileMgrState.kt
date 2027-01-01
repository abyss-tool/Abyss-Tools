package com.abyss.tools.feature.filemgr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.ShellGateway
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** 页面级导航（快速环境 / 回收站 / 存储分析是文件管理器的子功能页，不单独登记工具）。 */
internal enum class FmPage(val label: String) {
    BROWSER("文件"),
    QUICK_ENV("快速环境"),
    TRASH("回收站"),
    ANALYZER("分析"),
}

/** 解压目标（C2-3）。 */
internal enum class ExtractTarget(val label: String) {
    CURRENT_DIR("当前目录"),
    OTHER_PANE("另一栏"),
    NEW_FOLDER("新建同名文件夹"),
}

/** 操作结果横幅载体（ok=false 时用 WARN 色）。 */
internal data class Notice(val ok: Boolean, val text: String)

/** 自定义书签色点（0..4 → 语气色；实际取色在 Composable 侧按 ChipTone 派生，零硬编码色值）。 */
internal object BookmarkPalette {
    val TONES: List<ChipTone> = listOf(ChipTone.INFO, ChipTone.OK, ChipTone.MAX, ChipTone.ERROR, ChipTone.ULTRA)
    val SIZE: Int get() = TONES.size
}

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

    // ── C2 新增 ──────────────────────────────────────────────────────
    /** 批量删除确认（入回收站，逐项执行）。 */
    data class BatchDelete(val pane: Int, val rows: List<FsRow>) : PendingDialog
    /** 批量跨栏复制 / 移动确认（同名冲突时再弹 [Conflict]）。 */
    data class BatchMoveCopy(val fromPane: Int, val rows: List<FsRow>, val move: Boolean) : PendingDialog
    /** 同名冲突裁决（控制器挂起等待 [FileMgrController.answerConflict]）。 */
    data class Conflict(val name: String) : PendingDialog
    /** 解压目标选择（加密包在此填写密码）。 */
    data class Extract(val pane: Int, val row: FsRow) : PendingDialog
    /** 修改权限（仅 shell 通道）。 */
    data class Chmod(val pane: Int, val row: FsRow) : PendingDialog
    /** 哈希结果面板（多文件时每行一条）。 */
    data class HashResult(val title: String, val algoLabel: String, val lines: List<String>) : PendingDialog
    /** 收藏当前目录 → 选色。 */
    data class BookmarkColor(val loc: FsLocation) : PendingDialog
    /** 选择模式「更多」动作面板。 */
    data class SelectionMore(val pane: Int) : PendingDialog
    /** 压缩目标选择（当前目录 / 另一栏；SAF 目标由对话框内 CreateDocument 选择器承接）。 */
    data class ZipTarget(val pane: Int, val rows: List<FsRow>) : PendingDialog
    /** 哈希算法选择。 */
    data class HashAlgo(val pane: Int, val rows: List<FsRow>) : PendingDialog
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

    /** 选择集（按 [FsRow.ref]；非空即选择模式，C2-2）。 */
    var selected by mutableStateOf<Set<String>>(emptySet())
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

    /** 视图选项（C2-1，持久化）与「排序与显示」弹层开关。 */
    var viewOptions by mutableStateOf(ViewOptions.DEFAULT)
    var showViewOptions by mutableStateOf(false)

    /** 自定义书签（C2-6，与内置书签分列展示）。 */
    var bookmarks by mutableStateOf<List<FileMgrIo.Bookmark>>(emptyList())

    /** 批量操作进行中的横幅文案（null = 空闲）。 */
    var batchBusy by mutableStateOf<String?>(null)

    /** 存储分析页（C2-4）：以扫描时活动栏位置为源；null = 尚未扫描。 */
    var analyzerSourceLabel by mutableStateOf("")
    var largeFiles by mutableStateOf<UiState<List<AnalyzerRow>>?>(null)
    var largeFileMinBytes by mutableStateOf(FmAnalyzer.DEFAULT_MIN_BYTES)
    var dirSizes by mutableStateOf<UiState<List<AnalyzerRow>>?>(null)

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
 *
 * 拆分纪律（C2）：批量 / 压缩 / 解压 / 分析的编排体量较大，以控制器扩展函数落在
 * FileMgrBatch.kt / FileMgrExtract.kt / FileMgrAnalyzer.kt；因此依赖与通用工具
 * 保持模块内可见（类本身 internal，对外仍不可达）。
 */
internal class FileMgrController(
    val context: Context,
    val gateway: ShellGateway,
    val state: FileMgrState,
    private val scope: CoroutineScope,
    val runner: ActionRunner,
    private val onOpenPreview: (Uri, String) -> Unit,
    private val onShare: (Intent) -> Unit,
) {

    private val trashRoot: File get() = FileMgrTrash.root(context.filesDir)

    /** 冲突对话框的挂起点（同一时刻至多一个等待中的裁决）。 */
    private var conflictAwaiter: CancellableContinuation<Pair<ConflictChoice, Boolean>>? = null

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

    fun requireApplied(effect: EffectState<*>, what: String) {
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
        // 目录变了，选择集随之作废（ref 已不指向当前目录的条目）。
        pane.selected = emptySet()
        refresh(paneIndex)
    }

    fun back(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        val previous = pane.back.removeLastOrNull() ?: return
        pane.forward.add(pane.location)
        pane.location = previous
        pane.selected = emptySet()
        refresh(paneIndex)
    }

    fun forward(paneIndex: Int) {
        val pane = state.panes[paneIndex]
        val next = pane.forward.removeLastOrNull() ?: return
        pane.back.add(pane.location)
        pane.location = next
        pane.selected = emptySet()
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

    fun parentOf(path: String): String = FmTypes.parentDir(path)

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
                pane.selected = pane.selected.intersect(visibleRefs(pane))
            } finally {
                pane.busy = false
            }
        }
    }

    /** 当前列表里真实存在的 ref（刷新后据此裁剪选择集，已消失的条目不再保持选中）。 */
    private fun visibleRefs(pane: PaneState): Set<String> =
        (pane.rows as? UiState.Data)?.value?.mapTo(HashSet()) { it.ref } ?: emptySet()

    // ── 选择模式（C2-2）────────────────────────────────────────────

    /** 单击：选择模式下切换选中；否则由页面按「打开」处理。 */
    fun toggleSelection(paneIndex: Int, row: FsRow) {
        val pane = state.panes[paneIndex]
        pane.selected = FmSelection.toggle(pane.selected, row.ref)
    }

    /** 长按：进入选择模式并选中该项。 */
    fun startSelection(paneIndex: Int, row: FsRow) {
        val pane = state.panes[paneIndex]
        pane.actionRow = null
        pane.selected = setOf(row.ref)
    }

    fun selectAll(paneIndex: Int, visibleRows: List<FsRow>) {
        val pane = state.panes[paneIndex]
        val all = FmSelection.allRefs(visibleRows)
        pane.selected = if (pane.selected.containsAll(all)) emptySet() else all
    }

    fun clearSelection(paneIndex: Int) {
        state.panes[paneIndex].selected = emptySet()
    }

    /** 选择集对应的行（按当前列表顺序）。 */
    fun selectedRows(paneIndex: Int): List<FsRow> {
        val pane = state.panes[paneIndex]
        val rows = (pane.rows as? UiState.Data)?.value ?: emptyList()
        return FmSelection.rowsFor(pane.selected, rows)
    }

    // ── 视图选项（C2-1）────────────────────────────────────────────

    fun loadViewOptions() {
        val prefs = context.getSharedPreferences(VIEW_PREFS, Context.MODE_PRIVATE)
        state.viewOptions = ViewOptions.fromPrefs { prefs.getString(it, null) }
    }

    fun applyViewOptions(options: ViewOptions) {
        state.viewOptions = options
        val editor = context.getSharedPreferences(VIEW_PREFS, Context.MODE_PRIVATE).edit()
        options.toPrefs().forEach { (key, value) -> editor.putString(key, value) }
        editor.apply()
    }

    // ── 自定义书签（C2-6）──────────────────────────────────────────

    fun loadBookmarks() {
        launch {
            val list = withContext(Dispatchers.IO) { FileMgrIo.readBookmarks(context) }
            state.bookmarks = list
        }
    }

    /** 当前活动栏位置是否已收藏（按通道 + 引用比对）。 */
    fun isBookmarked(loc: FsLocation): Boolean {
        val ref = FmTypes.bookmarkRef(loc)
        return state.bookmarks.any { it.channel == loc.channel && it.ref == ref }
    }

    fun addBookmark(loc: FsLocation, color: Int) {
        if (isBookmarked(loc)) {
            state.pushNotice(false, "该目录已在书签中")
            return
        }
        val bookmark = FileMgrIo.Bookmark(
            label = bookmarkLabel(loc),
            channel = loc.channel,
            ref = FmTypes.bookmarkRef(loc),
            color = color.coerceIn(0, BookmarkPalette.SIZE - 1),
        )
        state.bookmarks = state.bookmarks + bookmark
        launch { withContext(Dispatchers.IO) { FileMgrIo.writeBookmarks(context, state.bookmarks) } }
        state.pushNotice(true, "已收藏：${bookmark.label}（长按书签可删除）")
    }

    fun removeBookmark(bookmark: FileMgrIo.Bookmark) {
        state.bookmarks = state.bookmarks.filterNot { it == bookmark }
        launch { withContext(Dispatchers.IO) { FileMgrIo.writeBookmarks(context, state.bookmarks) } }
        state.pushNotice(true, "已删除书签：${bookmark.label}")
    }

    /** 书签 → 位置值（形态不符明示失效，不猜）。 */
    fun locationOf(bookmark: FileMgrIo.Bookmark): FsLocation? =
        FmTypes.locationFromBookmark(bookmark.channel, bookmark.ref, state.localRoots)

    private fun bookmarkLabel(loc: FsLocation): String = when (loc) {
        is FsLocation.Shell -> if (loc.path == "/") "root" else loc.path
        is FsLocation.Local -> if (loc.dir == loc.rootPath) loc.rootLabel else FmTypes.lastSegment(loc.dir)
        is FsLocation.Saf -> if (loc.isRoot()) "共享存储" else loc.segments.lastOrNull() ?: "共享存储"
    }

    // ── 冲突裁决挂起点（批量跨栏写入时由扩展文件调用）────────────────

    /**
     * 挂起直到用户在 [PendingDialog.Conflict] 中裁决；协程被取消时同步收起对话框，
     * 不留悬空弹层。
     */
    suspend fun promptConflict(name: String): Pair<ConflictChoice, Boolean> =
        suspendCancellableCoroutine { continuation ->
            conflictAwaiter = continuation
            state.dialog = PendingDialog.Conflict(name)
            continuation.invokeOnCancellation {
                if (state.dialog is PendingDialog.Conflict) state.dialog = null
            }
        }

    /** 对话框回调：裁决 + 是否应用到后续全部冲突。 */
    fun answerConflict(choice: ConflictChoice, applyToAll: Boolean) {
        val continuation = conflictAwaiter ?: return
        conflictAwaiter = null
        if (state.dialog is PendingDialog.Conflict) state.dialog = null
        if (continuation.isActive) continuation.resume(choice to applyToAll)
    }

    // ── 剪贴板 / 打开方式 ───────────────────────────────────────────

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            state.pushNotice(false, "系统剪贴板不可用")
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        state.pushNotice(true, "已复制到剪贴板")
    }

    /** 复制所选条目的路径（每行一条）。 */
    fun copyPaths(paneIndex: Int, rows: List<FsRow>) {
        if (rows.isEmpty()) return
        copyToClipboard("abyss-filemgr-paths", rows.joinToString("\n") { displayPath(paneIndex, it) })
    }

    /** SAF 位置下的行以真实文档 uri 作为可复制标识（不编造不存在的文件系统路径）；其余通道 ref 即绝对路径。 */
    fun displayPath(paneIndex: Int, row: FsRow): String {
        val loc = state.panes[paneIndex].location
        return if (loc is FsLocation.Saf) FileMgrIo.safDocUri(loc, row.ref) else row.ref
    }

    /**
     * 打开方式（ACTION_VIEW + chooser）：SAF 直达文档 uri；shell / local 先暂存走
     * FileProvider（上限 64 MiB，超限如实拒绝）。
     */
    fun openWith(paneIndex: Int, row: FsRow) {
        launch {
            if (row.isDir) throw IOException("目录不能用其他应用打开")
            val uri = stagedShareUri(state.panes[paneIndex].location, row)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, FileMgrIo.guessMime(row.name))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                runCatching { context.startActivity(Intent.createChooser(intent, "打开方式")) }
                    .onFailure { state.pushNotice(false, "没有应用能打开此文件：${it.message}") }
            }
        }
    }

    /** 修改权限（仅 shell 通道且 WriteGuard 允许；执行后由 VerifiedAction 读回断言）。 */
    fun chmodRow(paneIndex: Int, row: FsRow, modeOctal: String) {
        val mode = FmTypes.normalizeOctal(modeOctal.trim())
        if (!FmTypes.isOctal(mode)) {
            state.pushNotice(false, "权限须为三位或四位八进制（如 644 / 755）")
            return
        }
        launch {
            val loc = state.panes[paneIndex].location as? FsLocation.Shell
                ?: throw IOException("只有 shell 通道支持修改权限")
            if (!state.shellAvailable) throw IOException("shell 未授权")
            check(WriteGuard.decide(row.ref) is WriteGuard.Decision.Allowed) { "该路径在 shell 只读前缀里，不提供修改权限" }
            requireApplied(runner.run(FileMgrPermActions.chmod(gateway, row.ref, mode)), "修改权限")
            state.pushNotice(true, "权限已修改（读回验证通过）：${row.name} → $mode")
            refresh(paneIndex)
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
            val uri = stagedShareUri(state.panes[paneIndex].location, row)
            withContext(Dispatchers.Main) { onShare(FileMgrIo.shareIntent(context, uri, row.name)) }
        }
    }

    /**
     * 分享 / 打开方式用的 content uri：SAF 直达文档 uri；local 复制到暂存目录；
     * shell 分块暂存。单文件超过 64 MiB 如实拒绝（不静默截断）。
     * [stagingDir] 须位于 previewStageDir 之下（FileProvider 只登记该路径），
     * 多件分享传独立子目录以防同名互相覆盖。
     */
    internal suspend fun stagedShareUri(
        loc: FsLocation,
        row: FsRow,
        stagingDir: File = FileMgrIo.previewStageDir(context),
    ): Uri {
        if (row.isDir) throw IOException("目录暂不支持分享或外部打开（文件明示不做）")
        if (loc !is FsLocation.Saf && !stagingDir.isDirectory && !stagingDir.mkdirs()) {
            throw IOException("无法创建暂存目录")
        }
        return when (loc) {
            is FsLocation.Saf -> Uri.parse(FileMgrIo.safDocUri(loc, row.ref))
            is FsLocation.Local -> withContext(Dispatchers.IO) {
                val source = File(row.ref)
                if (source.length() > FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES) {
                    throw IOException("文件 ${FsBytes.format(source.length())} 超出暂存上限 64 MiB，已拒绝")
                }
                val target = File(stagingDir, row.name)
                source.copyTo(target, overwrite = true)
                FileMgrIo.stagedContentUri(context, target)
            }
            is FsLocation.Shell -> withContext(Dispatchers.IO) {
                val target = File(stagingDir, row.name)
                FileMgrIo.shellToAppFile(gateway, row.ref, target, FileMgrIo.PREVIEW_STAGE_LIMIT_BYTES)
                FileMgrIo.stagedContentUri(context, target)
            }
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
        launch {
            deleteRowNow(paneIndex, row)
            state.pushNotice(true, "已移入回收站：${row.name}")
            refresh(paneIndex)
        }
    }

    /**
     * 单条删除的完整流程（载荷 → meta → 删原件，任一步失败整条作废并保留原件）。
     * 不发通知、不刷新 —— 单条与批量（FileMgrBatch.kt）共用，汇总由调用方负责。
     */
    internal suspend fun deleteRowNow(paneIndex: Int, row: FsRow) {
        val pane = state.panes[paneIndex]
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
        } catch (t: Throwable) {
            entryDir.deleteRecursively()
            throw t
        }
    }

    /** local 目录 / 文件 → 回收站载荷（递归复制；空间不足由 IOException 如实抛出）。 */
    internal fun copyLocalTree(source: File, target: File) {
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
        doMoveCopy(fromPane, row, to, move, targetName = row.name, overwrite = false)
    }

    /**
     * 跨栏写入的一条（批量时逐条调用）。
     * @param targetName 目标侧使用的名字（冲突裁决为「重命名」时已换名）
     * @param overwrite  true = 旧同名条目已由调用方删除（[removeTargetEntry]），跳过占用检查
     */
    internal suspend fun doMoveCopy(
        fromPane: Int,
        row: FsRow,
        to: FsLocation,
        move: Boolean,
        targetName: String,
        overwrite: Boolean,
    ) {
        val from = state.panes[fromPane].location
        // shell → shell：同通道直运（mv / cp -r，目录也支持），不过暂存。
        if (from is FsLocation.Shell && to is FsLocation.Shell) {
            if (!state.shellAvailable) throw IOException("shell 未授权")
            val targetPath = FileMgrIo.joinShellPath(to.path, targetName)
            check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
            if (!overwrite && FileMgrIo.shellExists(gateway, targetPath)) throw IOException("目标已存在同名条目（不覆盖）")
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
                    if (!overwrite) {
                        val occupied = FileMgrIo.findSafChild(context, parentDocUri, targetName).getOrNull() != null
                        if (occupied) throw IOException("目标已存在同名条目（不覆盖）")
                    }
                    val targetUri = android.provider.DocumentsContract.createDocument(
                        context.contentResolver,
                        Uri.parse(parentDocUri),
                        FileMgrIo.guessMime(targetName),
                        targetName,
                    )?.toString() ?: throw IOException("目标位置创建文件被拒绝")
                    val output = context.contentResolver.openOutputStream(Uri.parse(targetUri))
                        ?: throw IOException("目标位置不可写")
                    output.use { sink -> stagedSource = pump(from, row, sink) }
                }
                is FsLocation.Local -> withContext(Dispatchers.IO) {
                    val target = File(to.dir, targetName)
                    if (!overwrite && target.exists()) throw IOException("目标已存在同名条目（不覆盖）")
                    java.io.FileOutputStream(target).use { sink -> stagedSource = pump(from, row, sink) }
                    if (!target.isFile) throw IOException("目标读回失败，按失败处理")
                }
                is FsLocation.Shell -> {
                    if (!state.shellAvailable) throw IOException("shell 未授权")
                    if (row.isDir) throw IOException("跨通道写入 shell 目标暂只支持文件（目录明示不做）")
                    val targetPath = FileMgrIo.joinShellPath(to.path, targetName)
                    check(WriteGuard.decide(targetPath) is WriteGuard.Decision.Allowed) { "目标在 shell 只读前缀里，已拒绝写入" }
                    if (!overwrite && FileMgrIo.shellExists(gateway, targetPath)) throw IOException("目标已存在同名条目（不覆盖）")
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

/** 视图选项持久化文件（与 FileMgrIo 的 saf_tree 同文件不同键，契约约定 abyss_filemgr）。 */
private const val VIEW_PREFS = "abyss_filemgr"

/** 位置的人话标签（对话框「目标：…」与分析页源位置共用）。 */
internal fun locationLabel(loc: FsLocation): String = when (loc) {
    is FsLocation.Saf -> "共享存储" + loc.segments.joinToString("") { "/$it" }
    is FsLocation.Shell -> loc.path
    is FsLocation.Local -> loc.dir
}

internal fun <T> Result<T>.toUiState(): UiState<T> = fold(
    onSuccess = { UiState.Data(it) },
    onFailure = { UiState.Error(it.message ?: it.javaClass.simpleName) },
)
