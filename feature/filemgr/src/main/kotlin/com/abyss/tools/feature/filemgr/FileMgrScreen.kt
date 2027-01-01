package com.abyss.tools.feature.filemgr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.designsystem.component.AbyssIcons
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ActionPhase
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.ActionSink
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus

/**
 * 文件管理器（N-FM-001 · 双通道文件中枢）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - SAF 通道零权限浏览共享存储；shell 通道浏览 uid 2000 可见全域，写入只在
 *    白名单前缀（/storage/emulated/0、/sdcard、/data/local/tmp），红线前缀
 *    （/proc、/sys、/system 等）一律拒绝；
 *  - 删除先入回收站（7 天自动清理）；shell 目录删除暂不提供（明示，不藏）；
 *  - 预览 / 分享经暂存或 SAF uri 直达，上限 64MiB，超出如实拒绝；
 *  - C2：列表 / 网格视图、排序与隐藏文件（持久化）、多选批量操作、解压、
 *    存储分析、属性增强（复制路径 / 打开方式 / 改权限）、自定义书签。
 */
@Composable
fun FileMgrScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
    onOpenPreview: (android.net.Uri, String) -> Unit,
    onShare: (android.content.Intent) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shellAuthorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true

    val state = remember { FileMgrState(FileMgrIo.safLocation(context), shellAuthorized) }
    val runner = remember { ActionRunner(sink = fmActionSink) }
    val controller = remember {
        FileMgrController(context, gateway, state, scope, runner, onOpenPreview, onShare)
    }

    // shell 可用性随授权态联动（降级 / 恢复都如实反映到页面）。
    LaunchedEffect(shellAuthorized) {
        val wasAvailable = state.shellAvailable
        state.shellAvailable = shellAuthorized
        if (wasAvailable != shellAuthorized) {
            controller.refreshStorage()
            controller.refresh(state.activePane)
        }
    }
    LaunchedEffect(Unit) {
        state.localRoots = FileMgrIo.localBookmarks(context)
        FileMgrIo.prunePreviewStage(context)
        controller.loadViewOptions()
        controller.loadBookmarks()
        controller.refreshStorage()
        controller.refresh(state.activePane)
    }

    var pendingGrant by remember { mutableStateOf<android.net.Uri?>(null) }
    val grantLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: android.net.Uri? -> pendingGrant = uri }
    LaunchedEffect(pendingGrant) {
        val uri = pendingGrant ?: return@LaunchedEffect
        pendingGrant = null
        val adopted = FileMgrIo.adoptTree(context, uri)
        if (adopted != null) {
            state.safTree = adopted
            state.pushNotice(true, "共享存储授权成功")
            state.panes.forEachIndexed { index, _ -> controller.refresh(index) }
        } else {
            state.pushNotice(false, "授权未生效，请重试")
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        FileMgrHeader(title = "文件管理器", onBack = onBack)
        // 操作结果横幅挂根列：三个子页（浏览 / 快速环境 / 回收站）的通知同屏可见。
        NoticeArea(state)
        BatchBusyBanner(state)
        when (state.page) {
            FmPage.BROWSER -> BrowserPage(state, controller, grantLauncher)
            FmPage.QUICK_ENV -> QuickEnvPage(state, controller)
            FmPage.TRASH -> TrashPage(state, controller)
            FmPage.ANALYZER -> AnalyzerPage(state, controller)
        }
    }

    if (state.showViewOptions) {
        ViewOptionsSheet(state, controller)
    }

    // ── 对话框（状态驱动，逐一落位）────────────────────────────────
    when (val dialog = state.dialog) {
        is PendingDialog.NewFolder -> NewFolderDialog(state, controller, dialog)
        is PendingDialog.Rename -> RenameDialog(state, controller, dialog)
        is PendingDialog.Delete -> DeleteDialog(state, controller, dialog)
        is PendingDialog.MoveCopy -> MoveCopyDialog(state, controller, dialog)
        is PendingDialog.Properties -> PropertiesDialog(state, controller, dialog)
        is PendingDialog.BatchDelete -> BatchDeleteDialog(state, controller, dialog)
        is PendingDialog.BatchMoveCopy -> BatchMoveCopyDialog(state, controller, dialog)
        is PendingDialog.Conflict -> ConflictDialog(controller, dialog)
        is PendingDialog.Extract -> ExtractDialog(state, controller, dialog)
        is PendingDialog.Chmod -> ChmodDialog(state, controller, dialog)
        is PendingDialog.HashResult -> HashResultDialog(state, controller, dialog)
        is PendingDialog.HashAlgo -> HashAlgoDialog(state, controller, dialog)
        is PendingDialog.BookmarkColor -> BookmarkColorDialog(state, controller, dialog)
        is PendingDialog.SelectionMore -> SelectionMoreSheet(state, controller, dialog)
        is PendingDialog.ZipTarget -> ZipTargetDialog(state, controller, dialog)
        null -> Unit
    }
}

// ── 页头（模块内拷贝三件套：statusBarsPadding + hudHeaderDivider + hudBackMirrored）──

@Composable
private fun FileMgrHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
            }
        }
    }
}

// ── 浏览页 ────────────────────────────────────────────────────────

@Composable
private fun BrowserPage(
    state: FileMgrState,
    controller: FileMgrController,
    grantLauncher: androidx.activity.compose.ManagedActivityResultLauncher<android.net.Uri?, android.net.Uri?>,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        PageSwitchRow(state, controller)
        StorageUsageCard(state)
        BookmarksRow(state, controller, grantLauncher)
        if (!state.shellAvailable) {
            ShellUnavailableBanner()
        }
        BrowserPanes(state, controller)
    }
}

@Composable
private fun PageSwitchRow(state: FileMgrState, controller: FileMgrController) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 子页签可横向滚动，右侧动作固定：窄屏四个页签 + 三个按钮不再挤爆一行
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FmPage.entries.forEach { page ->
                TextButton(onClick = { state.page = page }) {
                    Text(
                        text = page.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (state.page == page) FontWeight.Bold else FontWeight.Normal,
                        color = if (state.page == page) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        val active = state.active().location
        val bookmarked = controller.isBookmarked(active)
        IconButton(onClick = {
            if (bookmarked) {
                state.pushNotice(false, "该目录已在书签中（长按书签可删除）")
            } else {
                state.dialog = PendingDialog.BookmarkColor(active)
            }
        }) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = if (bookmarked) "已收藏当前目录" else "收藏当前目录",
                tint = if (bookmarked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        IconButton(onClick = { state.showViewOptions = true }) {
            Icon(
                imageVector = AbyssIcons.icon("tune"),
                contentDescription = "排序与显示",
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        IconButton(onClick = {
            controller.refreshStorage()
            controller.refresh(state.activePane)
        }) {
            Icon(imageVector = Icons.Filled.Refresh, contentDescription = "刷新")
        }
    }
}

/** 批量操作进行中的横幅（解压 / 压缩 / 批量复制删除 / 哈希）。 */
@Composable
private fun BatchBusyBanner(state: FileMgrState) {
    val label = state.batchBusy ?: return
    androidx.compose.runtime.key(label) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp)
                .clip(MaterialTheme.shapes.large)
                .background(ChipTone.INFO.container.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(text = "进行中", tone = ChipTone.INFO)
            Spacer(Modifier.size(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun NoticeArea(state: FileMgrState) {
    state.notice?.let { notice ->
        androidx.compose.runtime.key(notice) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 2.dp),
            ) {
                NoticeBannerInline(notice) { state.notice = null }
            }
        }
    }
}

@Composable
private fun NoticeBannerInline(notice: Notice, onDismiss: () -> Unit) {
    val tone = if (notice.ok) ChipTone.OK else ChipTone.WARN
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(tone.container.copy(alpha = 0.45f))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = notice.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShellUnavailableBanner() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(text = "shell 全域未授权", tone = ChipTone.WARN)
        Spacer(Modifier.size(6.dp))
        Text(
            text = "当前仅 SAF 共享存储通道可用，授权入口在仪表盘权限中心",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StorageUsageCard(state: FileMgrState) {
    when (val storage = state.storage) {
        null -> Unit
        is UiState.Loading -> Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            LoadingState(message = "读取存储读数")
        }
        is UiState.Error -> Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            ErrorState(message = "存储读数失败：${storage.message}")
        }
        is UiState.Data -> {
            val cards = storage.value
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(14.dp),
            ) {
                Text(
                    text = "存储用量",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(8.dp))
                cards.shared?.let { shared ->
                    val ratio = if (shared.totalBytes > 0) {
                        shared.usedBytes.toFloat() / shared.totalBytes.toFloat()
                    } else {
                        0f
                    }
                    Text(
                        text = "共享存储 ${FsBytes.format(shared.usedBytes)} / ${FsBytes.format(shared.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(6.dp))
                    UsageBar(ratio = ratio.coerceIn(0f, 1f))
                }
                cards.rootDf?.let { df ->
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "Root 卷只读：已用 ${FsBytes.format(df.usedKb * 1024)} / 共 ${FsBytes.format(df.totalKb * 1024)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun UsageBar(ratio: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(ratio)
                .height(8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun BookmarksRow(
    state: FileMgrState,
    controller: FileMgrController,
    grantLauncher: androidx.activity.compose.ManagedActivityResultLauncher<android.net.Uri?, android.net.Uri?>,
) {
    var pendingRemove by remember { mutableStateOf<FileMgrIo.Bookmark?>(null) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // SAF 共享存储（未授权 → 点击发起授权）
        BookmarkChip(
            label = if (state.safTree == null) "共享存储（去授权）" else "共享存储",
            selected = state.active().location is FsLocation.Saf,
            tone = if (state.safTree == null) ChipTone.WARN else ChipTone.NEUTRAL,
        ) {
            val tree = state.safTree
            if (tree == null) {
                grantLauncher.launch(null)
            } else {
                controller.navigate(state.activePane, tree)
            }
        }
        ShellBookmarks.all.forEach { bookmark ->
            BookmarkChip(
                label = bookmark.path,
                selected = state.active().location == bookmark,
                tone = if (state.shellAvailable) ChipTone.NEUTRAL else ChipTone.WARN,
            ) {
                controller.navigate(state.activePane, bookmark)
            }
        }
        state.localRoots.forEach { (label, loc) ->
            BookmarkChip(
                label = label,
                selected = state.active().location == loc,
                tone = ChipTone.NEUTRAL,
            ) {
                controller.navigate(state.activePane, loc)
            }
        }
        // 自定义书签（C2-6）：色点标识；长按删除
        state.bookmarks.forEach { bookmark ->
            val target = controller.locationOf(bookmark)
            CustomBookmarkChip(
                label = bookmark.label,
                colorIndex = bookmark.color,
                selected = target != null && state.active().location == target,
                enabled = target != null,
                onClick = {
                    if (target == null) {
                        state.pushNotice(false, "书签已失效（位置无法解析）：${bookmark.label}")
                    } else {
                        controller.navigate(state.activePane, target)
                    }
                },
                onLongClick = { pendingRemove = bookmark },
            )
        }
    }

    pendingRemove?.let { bookmark ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("删除书签", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "将移除书签「${bookmark.label}」（不影响目录本身）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemove = null
                        controller.removeBookmark(bookmark)
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text("取消") }
            },
        )
    }
}

/** 自定义书签芯片：色点 + 标签；长按删除（组合点击）。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CustomBookmarkChip(
    label: String,
    colorIndex: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val tone = BookmarkPalette.TONES[colorIndex.coerceIn(0, BookmarkPalette.SIZE - 1)]
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                },
            )
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(tone.content),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BookmarkChip(
    label: String,
    selected: Boolean,
    tone: ChipTone,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    tone.container.copy(alpha = 0.35f)
                },
            ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun BrowserPanes(state: FileMgrState, controller: FileMgrController) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dual = maxWidth >= 600.dp
        if (dual) {
            Row(modifier = Modifier.fillMaxSize()) {
                PaneColumn(
                    state = state,
                    controller = controller,
                    paneIndex = 0,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(1.dp))
                PaneColumn(
                    state = state,
                    controller = controller,
                    paneIndex = 1,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            PaneColumn(
                state = state,
                controller = controller,
                paneIndex = state.activePane,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 断言事件 → 既有诊断中心（Kind.EFFECT_VERIFY；级别按阶段与成败映射）。 */
private val fmActionSink = ActionSink { event ->
    val level = when {
        event.ok -> DiagnosticsLog.Level.INFO
        event.phase == ActionPhase.ROLLBACK -> DiagnosticsLog.Level.ERROR
        else -> DiagnosticsLog.Level.WARN
    }
    DiagnosticsLog.record(
        DiagnosticsLog.Kind.EFFECT_VERIFY,
        subject = event.actionId,
        message = "[${event.phase}] ${event.detail}",
        level = level,
    )
}
