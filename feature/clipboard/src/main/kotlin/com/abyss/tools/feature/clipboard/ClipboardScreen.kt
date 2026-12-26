package com.abyss.tools.feature.clipboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudListItem
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ShizukuStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 「已复制」反馈的停留时长。 */
private const val COPIED_FEEDBACK_MS = 2_000L

/**
 * 剪贴板历史页（N-CLP-001）：最新在前的历史列表，点击复制回剪贴板、单条删除、
 * 置顶、关键字过滤、清空（确认框）。
 *
 * 两档捕获如实标注（[ClipboardCapturePolicy] 裁决，页面只显示事实）：
 *  - 前台记录：本页可见时由应用进程自己监听，页面不可见即停，零权限；
 *  - 后台记录：Shizuku 用户服务在 shell uid 下监听，开关持久化、默认关；
 *    Shizuku 未运行 / 未授权 / 启动失败时横幅给出原因并退回前台记录。
 *
 * 诚实边界（页面文案同步声明）：Android 不提供「来源应用」信息，条目不显示
 * 来源；只记录文本，图片与文件不记录；超过单条上限的内容截断并标注。
 */
@Composable
fun ClipboardScreen(
    shizukuStatus: ShizukuStatus,
    hub: ClipboardHub,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val history by hub.history.collectAsState()
    val saveError by hub.saveError.collectAsState()
    val backgroundEnabled by hub.backgroundEnabled.collectAsState()
    val channelState by hub.channelState.collectAsState()
    val rejectedWhileFull by hub.rejectedWhileFull.collectAsState()

    var pageVisible by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var pendingClear by remember { mutableStateOf(false) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var copiedId by remember { mutableStateOf<Long?>(null) }

    // ── 前台捕获：页面 STARTED 期间注册监听，STOPPED 即注销 ──────────
    val capture = remember {
        ClipboardForegroundCapture(
            context = context.applicationContext,
            onClip = { text ->
                scope.launch { hub.record(text, truncated = false) }
            },
            onError = { message -> actionError = message },
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, capture) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    pageVisible = true
                    capture.start()
                }

                Lifecycle.Event.ON_STOP -> {
                    pageVisible = false
                    capture.stop()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            pageVisible = false
            capture.stop()
        }
    }

    // 「已复制」反馈限时消失。
    LaunchedEffect(copiedId) {
        if (copiedId != null) {
            delay(COPIED_FEEDBACK_MS)
            copiedId = null
        }
    }

    val captureStatus = ClipboardCapturePolicy.resolve(
        pageVisible = pageVisible,
        backgroundEnabled = backgroundEnabled,
        channel = channelState,
    )

    fun copyBack(item: ClipboardItem) {
        scope.launch {
            val copied = runCatching { hub.copyBack(item.id) }
                .onFailure { e ->
                    actionError = "复制失败：${e.message ?: e.javaClass.simpleName}"
                }
                .getOrDefault(false)
            if (copied) {
                actionError = null
                copiedId = item.id
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ClipboardHeader(title = "剪贴板历史", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── 1. 当前档位 + 后台记录开关 + 降级原因（v2：状态区收敛为
            //     单卡，降级 / 授权指路并入卡内，不再碎片化三条）─────────
            item(key = "capture-status") {
                CaptureStatusCard(
                    status = captureStatus,
                    backgroundEnabled = backgroundEnabled,
                    degradeReason = captureStatus.degradeReason,
                    showShizukuGuide = backgroundEnabled &&
                        (shizukuStatus as? ShizukuStatus.Running)?.authorized != true,
                    onToggleBackground = { hub.setBackgroundEnabled(it) },
                )
            }

            // ── 2. 操作反馈 / 落盘失败 / 历史写满 三类横幅 ───────────
            actionError?.let { message ->
                item(key = "action-error") {
                    WarnBanner(message = message, onDismiss = { actionError = null })
                }
            }
            saveError?.let { message ->
                item(key = "save-error") {
                    WarnBanner(message = message, onDismiss = null)
                }
            }
            if (rejectedWhileFull > 0) {
                item(key = "rejected") {
                    WarnBanner(
                        message = "历史已满 ${ClipboardHistoryStore.MAX_ITEMS} 条且全部置顶，" +
                            "有 $rejectedWhileFull 条新内容未记录，取消部分置顶或清空后恢复",
                        onDismiss = { hub.dismissRejectedNotice() },
                    )
                }
            }

            // ── 4. 历史三态 ───────────────────────────────────────────
            when (val state = history) {
                UiState.Loading -> item(key = "loading") {
                    LoadingState(message = "正在读取历史…")
                }

                is UiState.Error -> {
                    item(key = "error") {
                        ErrorState(
                            message = "历史文件无法读取：${state.message}",
                            onRetry = { hub.retryLoad() },
                        )
                    }
                    item(key = "error-hint") {
                        Column {
                            Text(
                                text = "原文件已原样保留，没有按猜测读取，清空后可重新开始记录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.size(8.dp))
                            TextButton(onClick = { pendingClear = true }) {
                                Text(
                                    text = "清空并重新开始",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                is UiState.Data -> {
                    val items = state.value
                    val visible = ClipboardHistoryStore.filter(items, query)

                    item(key = "toolbar") {
                        Toolbar(
                            total = items.size,
                            visible = visible.size,
                            onClear = { pendingClear = true },
                            clearEnabled = items.isNotEmpty(),
                        )
                    }

                    item(key = "search") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("按内容过滤") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                )
                            },
                            singleLine = true,
                        )
                    }

                    if (visible.isEmpty()) {
                        item(key = "empty") {
                            if (items.isEmpty()) {
                                EmptyState(
                                    title = "还没有记录",
                                    message = "复制一段文本后会出现在这里，开启前已在剪贴板里的内容不会回填",
                                )
                            } else {
                                EmptyState(
                                    title = "没有匹配的条目",
                                    message = "换个关键字试试",
                                )
                            }
                        }
                    } else {
                        items(visible, key = { it.id }) { item ->
                            ClipboardRow(
                                item = item,
                                copied = copiedId == item.id,
                                nowEpochMs = System.currentTimeMillis(),
                                onCopy = { copyBack(item) },
                                onTogglePin = { scope.launch { hub.togglePin(item.id) } },
                                onDelete = { scope.launch { hub.delete(item.id) } },
                            )
                        }
                    }

                    // ── 5. 诚实边界（常驻，不随列表状态消失）────────────
                    item(key = "boundary") {
                        Column {
                            HorizontalDivider()
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = "只记录文本，图片与文件不记录，超过单条上限的内容会截断并标注",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Android 不提供来源应用信息，条目不显示来源",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    // 清空确认框：清空不可撤销，必须显式确认。
    if (pendingClear) {
        AlertDialog(
            onDismissRequest = { pendingClear = false },
            title = { Text(text = "清空历史", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "全部条目（含置顶）将被删除且无法恢复",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingClear = false
                        scope.launch { hub.clear() }
                    },
                ) { Text("清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClear = false }) {
                    Text("取消", color = MaterialTheme.colorScheme.primary)
                }
            },
        )
    }
}

// ── 页头（navhub DetailHeader 的模块内拷贝 —— 那边 internal 跨模块不可见，
//    appmgr / netaudit 同款处理）────────────────────────────────────────────

@Composable
private fun ClipboardHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .hudHeaderDivider(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // §16 返回键右舷：HUD 开启态返回键镜像至行尾右舷（关闭态左舷逐字保留）。
        val backOnEnd = hudBackMirrored()
        if (!backOnEnd) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            // N-UI-002 FR-003：标题显式取色（onSurface）
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "返回",
                )
            }
        }
    }
}

/** 当前档位卡：档位圆点 + 一句话事实 + 「后台记录」开关 + 降级 / 授权指路（v2 并入卡内）。 */
@Composable
private fun CaptureStatusCard(
    status: CaptureStatus,
    backgroundEnabled: Boolean,
    degradeReason: String?,
    showShizukuGuide: Boolean,
    onToggleBackground: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusChip(
                text = status.headline,
                tone = when (status.tier) {
                    CaptureTier.BACKGROUND -> ChipTone.OK
                    CaptureTier.FOREGROUND -> ChipTone.INFO
                    CaptureTier.OFF -> ChipTone.NEUTRAL
                },
            )
            Spacer(Modifier.size(8.dp))
            Text(
                text = status.headline,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.size(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "后台记录",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "需 Shizuku，应用进程存活期间持续记录，进程被回收即停止",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(8.dp))
            Switch(
                checked = backgroundEnabled,
                onCheckedChange = onToggleBackground,
            )
        }
        // v2：降级原因与授权指路并入卡内（原先是两条独立横幅 / 文案）
        if (degradeReason != null) {
            Spacer(Modifier.size(10.dp))
            Text(
                text = degradeReason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (showShizukuGuide) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = "授权入口在仪表盘 / 系统控制中心，授权后自动重试后台记录",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 提示横幅：状态圆点 + 一句话；可关闭时带关闭按钮。 */
@Composable
private fun WarnBanner(message: String, onDismiss: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusChip(text = "提示", tone = ChipTone.WARN)
        Spacer(Modifier.size(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onDismiss != null) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭提示",
                )
            }
        }
    }
}

/** 列表工具行：条数（可见 / 总数 / 上限）+ 清空入口。 */
@Composable
private fun Toolbar(
    total: Int,
    visible: Int,
    onClear: () -> Unit,
    clearEnabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (visible == total) {
                "$total / ${ClipboardHistoryStore.MAX_ITEMS} 条"
            } else {
                "$visible / $total 条 · 上限 ${ClipboardHistoryStore.MAX_ITEMS} 条"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClear, enabled = clearEnabled) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = "清空历史",
            )
        }
    }
}

/**
 * 历史条目行：点击复制回剪贴板（并把该条提到最前）；尾部为置顶与删除。
 * 置顶状态同时用图标色调与「已置顶」文字表达，不单靠颜色表意。
 */
@OptIn(ExperimentalMaterial3Api::class) // ListItem：material3 实验标记按需 OptIn
@Composable
private fun ClipboardRow(
    item: ClipboardItem,
    copied: Boolean,
    nowEpochMs: Long,
    onCopy: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    val pinned = item.pinnedAt != null
    HudListItem(
        modifier = Modifier.clickable(onClick = onCopy),
        headlineContent = {
            Text(
                text = ClipboardPreview.of(item.text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            val meta = buildString {
                append(ClipboardTime.format(item.updatedAt, nowEpochMs))
                if (pinned) append(" · 已置顶")
                if (item.truncated) append(" · 已截断")
                if (copied) append(" · 已复制")
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row {
                IconButton(onClick = onTogglePin) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = if (pinned) "取消置顶" else "置顶",
                        tint = if (pinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "删除",
                    )
                }
            }
        },
    )
}
