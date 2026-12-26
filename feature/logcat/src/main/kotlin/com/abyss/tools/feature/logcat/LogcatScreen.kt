package com.abyss.tools.feature.logcat

// Logcat 查看器（N-LOG-001）—— dump 窗口 + 级别 / 关键字过滤 + 缓冲区切换
// + 自动跟随（3 秒轮询）+ FileProvider 导出分享。与 NetAuditScreen 同构
// （dump 型只读工具：UiState 三态 + Shizuku 诚实降级 + 截断横幅）。
import android.content.ClipData
import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudModalBottomSheet
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 导出分享走统一 FileProvider（authority 与 app 清单登记一致）。 */
private const val FILE_PROVIDER_AUTHORITY = "com.abyss.tools.fileprovider"

/** 自动跟随轮询间隔（3 秒一窗，见规格 N-LOG-001 §3 FR-007）。 */
private const val FOLLOW_INTERVAL_MS = 3_000L

/** 采集时间显示（主线程组合期专用，SimpleDateFormat 非线程安全不跨线程共享）。 */
private fun formatCollectedAt(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(millis))

/** 级别过滤档（chip 单选）：min 为 null 即「全部」，原始行只在全部档可见。 */
private enum class LevelFilter(val label: String, val min: LogcatParser.Level?) {
    ALL("全部", null),
    DEBUG("≥调试", LogcatParser.Level.DEBUG),
    INFO("≥信息", LogcatParser.Level.INFO),
    WARN("≥警告", LogcatParser.Level.WARN),
    ERROR("≥错误", LogcatParser.Level.ERROR),
}

/**
 * Logcat 查看器页 —— shell uid 读 `logcat`（Shizuku 免 Root）。
 *
 * 能力与诚实边界（页面文案同步声明，不藏在代码里）：
 *  - 数据源 = `logcat -d -v time -b <buffer> -t 2000`（最近 2000 行的 dump
 *    窗口，只读）；「自动跟随」是 3 秒轮询重拉窗口，不是常驻流 —— ShellGateway
 *    无长驻进程通道（见 [LogcatQuery]），语义如实标注；
 *  - 输出超单流上限（1MB）被通道 StreamGuards 截断时，如实横幅提示窗口
 *    不完整，绝不假装完整；
 *  - 识别不了的行（分隔线 / OEM 漂移形态）原样保留，只在「全部」级别档
 *    可见；导出分享逐字节还原原始行（[LogcatParser.LogcatLine.raw]）。
 *
 * 数据纪律：UiState 三态（Loading / Error 可重试 / Data）；解析在纯 Kotlin
 * 的 [LogcatParser]（可单测）；命令由固定枚举拼接（[LogcatQuery]），零用户
 * 输入面。
 */
@Composable
fun LogcatScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var logs by remember { mutableStateOf<UiState<LogcatParser.ParseResult>>(UiState.Loading) }
    var truncated by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var collectedAt by remember { mutableStateOf<Long?>(null) }
    var query by remember { mutableStateOf("") }
    var levelFilter by remember { mutableStateOf(LevelFilter.ALL) }
    var buffer by remember { mutableStateOf(LogcatQuery.Buffer.MAIN) }
    var follow by remember { mutableStateOf(false) }
    var exportError by remember { mutableStateOf<String?>(null) }
    var showFilter by remember { mutableStateOf(false) }

    /**
     * 唯一采集动作：dump → 行级解析 → UiState.Data。首次进入即 Loading；
     * 轮询 / 手动刷新期间保留旧窗口（真实数据，不是假数据），double-tap 由
     * [refreshing] 门禁挡住。truncated 由通道如实上报，页面如实横幅。
     */
    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            gateway.exec(LogcatQuery.dump(buffer)).fold(
                onSuccess = { result ->
                    truncated = result.truncated
                    collectedAt = System.currentTimeMillis()
                    logs = UiState.Data(LogcatParser.parse(result.stdout))
                },
                onFailure = { e ->
                    truncated = false
                    logs = UiState.Error(e.message ?: "读取失败")
                },
            )
            refreshing = false
        }
    }

    // 进入页面即采集（初始加载）。
    LaunchedEffect(Unit) { refresh() }

    // 切换缓冲区即重新采集（首次组合由 collectedAt 哨兵挡住，避免双拉）。
    LaunchedEffect(buffer) {
        if (collectedAt != null) refresh()
    }

    // 自动跟随：仅在已授权时轮询（未授权轮询只会刷错误横幅，不打扰）。
    val authorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true
    LaunchedEffect(follow, authorized, buffer) {
        while (follow && authorized) {
            delay(FOLLOW_INTERVAL_MS)
            refresh()
        }
    }

    /** 导出分享：过滤后窗口写 cacheDir/logcat/，ACTION_SEND 走统一 FileProvider。 */
    fun export(lines: List<LogcatParser.LogcatLine>) {
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.cacheDir, "logcat").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    val file = File(dir, "abyss-logcat-${buffer.arg}-$stamp.txt")
                    file.writeText(lines.joinToString("\n") { it.raw }, Charsets.UTF_8)
                    file
                }
            }
            outcome.fold(
                onSuccess = { file ->
                    val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newUri(context.contentResolver, "logcat", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "分享日志窗口"))
                    exportError = null
                },
                onFailure = { e ->
                    exportError = e.message ?: "写入缓存失败"
                },
            )
        }
    }

    // 跟随态新窗口到达即滚到底部（手动翻阅时用户自己关跟随）。
    val windowSize = (logs as? UiState.Data)?.value?.lines?.size ?: 0
    LaunchedEffect(windowSize) {
        if (follow && windowSize > 0) listState.animateScrollToItem(windowSize - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LogcatHeader(title = "Logcat 查看器", onBack = onBack)

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
        ) {
            // ── 1. Shizuku 门禁（inline WARN chip + 人话指引）────────
            item(key = "shizuku-gate") {
                ShizukuInlineWarn(shizukuStatus = shizukuStatus)
            }

            when (val state = logs) {
                UiState.Loading -> item(key = "loading") {
                    LoadingState(message = "正在读取 logcat 窗口…")
                }

                is UiState.Error -> item(key = "error") {
                    ErrorState(
                        message = "读取日志失败：${state.message}",
                        onRetry = { refresh() },
                    )
                }

                is UiState.Data -> {
                    val snap = state.value
                    val filter = LogcatFilter(minLevel = levelFilter.min, keyword = query)
                    val visible = snap.lines.filter { filter.matches(it) }

                    // ── 2. 窗口总览：行数 / 采集时间 / 刷新 / 导出 ────
                    item(key = "summary") {
                        SummaryCard(
                            buffer = buffer,
                            collectedAt = collectedAt,
                            refreshing = refreshing,
                            follow = follow,
                            onToggleFollow = { follow = !follow },
                            onRefresh = { refresh() },
                            onExport = { export(visible) },
                            exportEnabled = visible.isNotEmpty(),
                        )
                    }

                    // ── 3. 截断横幅（通道如实上报，页面如实提示）───────
                    if (truncated) {
                        item(key = "truncated") { TruncatedBanner() }
                    }

                    // ── 4. 导出失败横幅（不静默吞错，SHL-009 V2）──────
                    exportError?.let { message ->
                        item(key = "export-error") { ExportErrorBanner(message = message) }
                    }

                    // ── 5. 过滤摘要行（v3 收纳，缓冲区 / 级别进弹层）────
                    item(key = "filter-config") {
                        FilterConfigRow(
                            buffer = buffer,
                            level = levelFilter,
                            hitCount = visible.size,
                            onOpen = { showFilter = true },
                        )
                    }

                    // ── 7. 关键字过滤（标签或消息，大小写不敏感）────────
                    item(key = "search") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("按标签或内容过滤") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                )
                            },
                            singleLine = true,
                        )
                    }

                    // ── 8. 日志窗口（LazyColumn 复用，行内四要素）───────
                    if (visible.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(
                                title = "该窗口无匹配日志",
                                message = "缓冲区可能为空，或级别与关键字过滤过严",
                            )
                        }
                    } else {
                        items(visible) { line ->
                            LogLineRow(line = line)
                        }
                    }

                    // ── 9. 覆盖率行（诚实信号：解析吃到了几行）─────────
                    item(key = "coverage") {
                        Column {
                            HorizontalDivider()
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = "已解析 ${snap.parsedCount} 行（原始 ${snap.lines.size} 行）" +
                                    " · 窗口最近 ${LogcatQuery.TAIL_LINES} 行",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    // v3 收纳：缓冲区 / 级别两排横滚 chips 收进弹层（分段单选），数据流零改动
    if (showFilter) {
        FilterSheet(
            buffer = buffer,
            onBufferChange = { buffer = it },
            level = levelFilter,
            onLevelChange = { levelFilter = it },
            onDismiss = { showFilter = false },
        )
    }
}

// ── 页头（navhub DetailHeader 的模块内拷贝 —— 那边 internal 跨模块不可见，
//    appmgr / netaudit 同款处理）────────────────────────────────────────────

@Composable
private fun LogcatHeader(title: String, onBack: () -> Unit) {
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

/**
 * Shizuku 门禁（inline WARN chip + 人话指引）：本页签名不含授权回调 ——
 * 授权动作统一收敛在仪表盘 / 系统控制中心，这里只做诚实指引；已授权则
 * 什么都不渲染（不打扰）。
 */
@Composable
private fun ShizukuInlineWarn(shizukuStatus: ShizukuStatus) {
    val running = shizukuStatus as? ShizukuStatus.Running
    if (running?.authorized == true) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(16.dp),
    ) {
        StatusChip(
            text = if (running == null) "Shizuku 未运行" else "Shizuku 未授权",
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(6.dp))
        // keep-text: 授权引导（未授权态的指路一句话）
        Text(
            text = "授权入口在仪表盘 / 系统控制中心，授权后回本页点刷新",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 窗口总览卡：缓冲区 / 采集时间 / 刷新（转小菊花）+ 自动跟随 + 导出分享。 */
@Composable
private fun SummaryCard(
    buffer: LogcatQuery.Buffer,
    collectedAt: Long?,
    refreshing: Boolean,
    follow: Boolean,
    onToggleFollow: () -> Unit,
    onRefresh: () -> Unit,
    onExport: () -> Unit,
    exportEnabled: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "日志窗口（${buffer.label}）",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    // N-UI-002 FR-003：标题显式取色（onSurface）
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "采集时间：" + (collectedAt?.let { formatCollectedAt(it) } ?: "尚未采集"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // N-LOG-001 FR-007：跟随 = 3 秒轮询窗口，文案如实标注语义。
            FilterChip(
                selected = follow,
                onClick = onToggleFollow,
                label = { Text("自动跟随") },
            )
            Spacer(Modifier.size(4.dp))
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                    )
                }
            }
            IconButton(onClick = onExport, enabled = exportEnabled) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "导出分享",
                )
            }
        }
    }
}

/** 截断横幅：chip 文案即通道上报的事实，附一行后果说明（不假装完整）。 */
@Composable
private fun TruncatedBanner() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(
            text = "输出超 1MB 被截断（窗口不完整）",
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = "单流上限 1MB（通道 StreamGuards）：截断点之后的日志行未进入本窗口，" +
                "可切换缓冲区或稍后重试（数字按上限口径解读）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 导出失败横幅：IO 失败如实上屏（SHL-009 V2 禁静默吞错），可重试即再点导出。 */
@Composable
private fun ExportErrorBanner(message: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        StatusChip(
            text = "导出失败",
            tone = ChipTone.WARN,
        )
        Spacer(Modifier.size(4.dp))
        Text(
            text = "写缓存目录失败：$message",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 过滤摘要行：当前 缓冲区 / 级别 / 命中行数 一句话 + 展开箭头（点击进弹层）。 */
@Composable
private fun FilterConfigRow(
    buffer: LogcatQuery.Buffer,
    level: LevelFilter,
    hitCount: Int,
    onOpen: () -> Unit,
) {
    val summary = "${buffer.label} · ${level.label} · 命中 $hitCount 行"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable { onOpen() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "过滤",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "打开过滤设置",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 过滤弹层（v3 收纳）：缓冲区 / 级别两组分段单选（HudSegmentedButton）。
 * 切缓冲区仍走页面级 LaunchedEffect(buffer) 重拉窗口 —— 数据流零改动。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    buffer: LogcatQuery.Buffer,
    onBufferChange: (LogcatQuery.Buffer) -> Unit,
    level: LevelFilter,
    onLevelChange: (LevelFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    HudModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "过滤",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                // N-UI-002 FR-003：标题显式取色（onSurface）
                color = MaterialTheme.colorScheme.onSurface,
            )
            SectionHeader(title = "缓冲区")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                LogcatQuery.Buffer.entries.forEachIndexed { index, candidate ->
                    HudSegmentedButton(
                        selected = buffer == candidate,
                        onClick = { onBufferChange(candidate) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = LogcatQuery.Buffer.entries.size,
                        ),
                    ) {
                        Text(candidate.label)
                    }
                }
            }
            SectionHeader(title = "级别")
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                LevelFilter.entries.forEachIndexed { index, candidate ->
                    HudSegmentedButton(
                        selected = level == candidate,
                        onClick = { onLevelChange(candidate) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = LevelFilter.entries.size,
                        ),
                    ) {
                        Text(candidate.label)
                    }
                }
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("完成")
            }
        }
    }
}

/**
 * 日志级别取色：E/F = error、W = tertiary、I = primary、V/D 与原始行 =
 * onSurfaceVariant —— 全部走主题 role（ARC-006 / M3E：业务页零硬编码色彩）。
 */
@Composable
private fun levelColor(level: LogcatParser.Level?): Color = when (level) {
    LogcatParser.Level.ERROR, LogcatParser.Level.FATAL -> MaterialTheme.colorScheme.error
    LogcatParser.Level.WARN -> MaterialTheme.colorScheme.tertiary
    LogcatParser.Level.INFO -> MaterialTheme.colorScheme.primary
    LogcatParser.Level.VERBOSE, LogcatParser.Level.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
    null -> MaterialTheme.colorScheme.onSurfaceVariant
}

/**
 * 单行日志：级别字母（色阶随级别）+ 头行（时间 · 标签(pid)）+ 消息正文。
 * 未识别行（四字段全空）只渲染消息正文（即原始文本），不虚构头行。
 */
@Composable
private fun LogLineRow(line: LogcatParser.LogcatLine) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = line.level?.let { it.letter.toString() } ?: "·",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = levelColor(line.level),
            modifier = Modifier.width(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            if (line.timestamp != null || line.tag != null) {
                Text(
                    text = listOfNotNull(
                        line.timestamp,
                        line.tag,
                        line.pid?.let { pid -> "($pid)" },
                    ).joinToString(separator = " "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (line.message.isNotEmpty()) {
                Text(
                    text = line.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
