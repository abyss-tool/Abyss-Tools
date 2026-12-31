package com.abyss.tools.feature.sqllab

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.common.UiState
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SQLite 查看器页（N-SQLV-001 · 表浏览 / SQL 控制台 / 显式编辑模式）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 打开 = 拷贝到工作副本（SHA-256 指纹登记）后只读浏览 —— 控制台非
 *    SELECT/PRAGMA 一律拒绝（含注释与多语句伪装）；
 *  - 就地编辑是显式高级模式：编辑发生在工作副本，写回前复核源指纹（被目标
 *    应用更新则中止并建议冻结），写回后二次读回校验；
 *  - >128 MiB 摘要模式：控制台关闭、浏览限首 500 行，明示限额；
 *  - shell 来源经文件管理器分块拷贝后移交 = 只读快照（编辑写回不可用，如实
 *    提示导出替换）。
 */
@Composable
fun SqlLabScreen(
    onBack: () -> Unit,
    /** 文件管理器移交的初始 (uri, name)（消费一次即清）。 */
    initial: Pair<android.net.Uri, String>? = null,
) {
    val scope = rememberCoroutineScope()
    var openUi by remember { mutableStateOf<UiState<SqlLabIo.Session>?>(null) }
    var pendingUri by remember { mutableStateOf<Pair<android.net.Uri, String>?>(initial) }
    var tab by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var exportPayload by remember { mutableStateOf<String?>(null) }

    // 表浏览态
    var tables by remember { mutableStateOf<List<SqlLabIo.TableMeta>>(emptyList()) }
    var openTable by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var pageResult by remember { mutableStateOf<UiState<SqlLabIo.PageResult>?>(null) }
    var columnsMeta by remember { mutableStateOf<List<SqlLabIo.ColumnMeta>>(emptyList()) }

    // 控制台态
    var consoleInput by remember { mutableStateOf("") }
    var consoleResult by remember { mutableStateOf<UiState<SqlLabIo.PageResult>?>(null) }

    // 编辑模式态
    var editMode by remember { mutableStateOf(false) }
    var editFirstConfirm by remember { mutableStateOf(false) }
    var editSecondConfirm by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) pendingUri = uri to (uri.lastPathSegment ?: "db.sqlite") }

    val context = androidx.compose.ui.platform.LocalContext.current

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val payload = exportPayload
        if (uri != null && payload != null) {
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { sink ->
                            sink.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: throw IOException("目标位置不可写")
                    }
                }
                notice = outcome.fold(
                    onSuccess = { "CSV 导出完成" },
                    onFailure = { "CSV 导出失败：${it.message}" },
                )
            }
        }
    }

    // 会话打开（拷贝 + 指纹 + 只读句柄）—— 一次消费 pendingUri
    LaunchedEffect(pendingUri) {
        val (uri, name) = pendingUri ?: return@LaunchedEffect
        pendingUri = null
        openUi = UiState.Loading
        val outcome = withContext(Dispatchers.IO) {
            runCatching { SqlLabIo.open(context, uri, name) }
        }
        openUi = outcome.fold(
            onSuccess = { UiState.Data(it) },
            onFailure = { UiState.Error(it.message ?: "打开失败") },
        )
    }

    // 会话生命周期唯一持有者：openUi 变更或页面离开时 close（工作副本清理）。
    val session = (openUi as? UiState.Data)?.value
    DisposableEffect(session) {
        onDispose { session?.close() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SqlLabHeader(onBack)
        notice?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (val state = openUi) {
            null -> Box(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "SQLite 查看器",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "选择 .db / .sqlite 文件，拷贝为工作副本后只读浏览",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(14.dp))
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Text("选择数据库文件", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在拷贝工作副本并打开") }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    ErrorState(message = state.message, onRetry = { picker.launch(arrayOf("*/*")) })
                }
            }
            is UiState.Data -> {
                val s = state.value
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = s.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (s.summaryMode) StatusChip(text = "摘要模式", tone = ChipTone.WARN)
                    if (s.walIncluded) StatusChip(text = "含 WAL", tone = ChipTone.NEUTRAL)
                    if (!s.originWritable) StatusChip(text = "只读快照", tone = ChipTone.NEUTRAL)
                    if (s.dirty) StatusChip(text = "已修改", tone = ChipTone.WARN)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                        listOf("表" to 0, "SQL 控制台" to 1).forEachIndexed { index, (label, value) ->
                            HudSegmentedButton(
                                selected = tab == value,
                                onClick = { tab = value },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                                label = {
                                    Text(
                                        text = label,
                                        style = if (tab == value) {
                                            MaterialTheme.typography.labelLargeEmphasized
                                        } else {
                                            MaterialTheme.typography.labelLarge
                                        },
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (editMode) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { SqlLabIo.writeBack(s) }
                                    notice = "写回完成（源指纹复核与读回校验均通过）"
                                    editMode = false
                                } catch (t: Throwable) {
                                    notice = t.message ?: "写回失败（工作副本已保留）"
                                }
                            }
                        }) { Text("写回原位") }
                        OutlinedButton(onClick = {
                            editFirstConfirm = true
                        }) { Text("退出编辑") }
                    } else if (s.originWritable && !s.summaryMode) {
                        TextButton(onClick = { editFirstConfirm = true }) {
                            Text("就地编辑", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                if (tab == 0) {
                    TablesTab(
                        session = s,
                        tables = tables,
                        openTable = openTable,
                        pageResult = pageResult,
                        columnsMeta = columnsMeta,
                        onLoad = {
                            scope.launch {
                                tables = withContext(Dispatchers.IO) { SqlLabIo.tables(s.read()) }
                            }
                        },
                        onOpenTable = { name ->
                            openTable = name
                            page = 0
                            scope.launch {
                                pageResult = UiState.Loading
                                columnsMeta = withContext(Dispatchers.IO) { SqlLabIo.columnsOf(s.read(), name) }
                                pageResult = withContext(Dispatchers.IO) {
                                    runCatching { SqlLabIo.browsePage(s.read(), name, 0) }.fold(
                                        onSuccess = { UiState.Data(it) },
                                        onFailure = { UiState.Error(it.message ?: "读取失败") },
                                    )
                                }
                            }
                        },
                        pageIndex = page,
                        onTurnPage = { delta ->
                            val target = (page + delta).coerceAtLeast(0)
                            val name = openTable ?: return@TablesTab
                            page = target
                            scope.launch {
                                pageResult = UiState.Loading
                                pageResult = withContext(Dispatchers.IO) {
                                    runCatching { SqlLabIo.browsePage(s.read(), name, target * SqlLabIo.PAGE_SIZE) }
                                        .fold(
                                            onSuccess = { UiState.Data(it) },
                                            onFailure = { UiState.Error(it.message ?: "读取失败") },
                                        )
                                }
                            }
                        },
                        onCloseTable = { openTable = null },
                        onExport = { csv ->
                            exportPayload = csv
                            exportPicker.launch("export.csv")
                        },
                    )
                } else {
                    ConsoleTab(
                        session = s,
                        editMode = editMode,
                        input = consoleInput,
                        onInput = { consoleInput = it },
                        result = consoleResult,
                        onRun = {
                            val sql = consoleInput.trim()
                            if (sql.isEmpty()) return@ConsoleTab
                            if (editMode) {
                                if (!SqlVerdict.isSingleStatement(sql)) {
                                    consoleResult = UiState.Error("多语句被拒绝：一次一条，便于归因")
                                    return@ConsoleTab
                                }
                            } else if (s.summaryMode) {
                                consoleResult = UiState.Error("摘要模式（超 128 MiB）不开放控制台全量扫描")
                                return@ConsoleTab
                            } else if (!SqlVerdict.isReadOnly(sql)) {
                                consoleResult = UiState.Error(
                                    "只读控制台仅接受 SELECT / PRAGMA（检测到 ${SqlVerdict.firstKeyword(sql) ?: "空语句"}）",
                                )
                                return@ConsoleTab
                            }
                            scope.launch {
                                consoleResult = UiState.Loading
                                val started = System.nanoTime()
                                consoleResult = withContext(Dispatchers.IO) {
                                    runCatching {
                                        if (editMode) {
                                            SqlLabIo.executeOnCopy(s.writableCopy(), sql)
                                                ?: SqlLabIo.PageResult(emptyList(), emptyList(), 0, false)
                                        } else {
                                            SqlLabIo.runReadonly(s.read(), sql)
                                        }
                                    }.fold(
                                        onSuccess = { page ->
                                            val ms = (System.nanoTime() - started) / 1_000_000
                                            notice = "执行完成：${page.rowCount} 行 · ${ms}ms" +
                                                if (page.hasMore) " · 已截断到 ${SqlLabIo.PAGE_SIZE} 行" else ""
                                            UiState.Data(page)
                                        },
                                        onFailure = { UiState.Error(it.message ?: "执行失败") },
                                    )
                                }
                            }
                        },
                        onExport = { csv ->
                            exportPayload = csv
                            exportPicker.launch("query.csv")
                        },
                    )
                }
            }
        }
    }

    // ── 就地编辑二段确认 ───────────────────────────────────────────
    if (editFirstConfirm) {
        AlertDialog(
            onDismissRequest = { editFirstConfirm = false },
            title = { Text("就地编辑模式", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "编辑发生在工作副本上，写回前会复核源指纹并二次读回校验",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editFirstConfirm = false
                    if (editMode) {
                        editMode = false
                        notice = "已退出编辑模式（工作副本保留，未写回即丢弃）"
                    } else {
                        editSecondConfirm = true
                    }
                }) { Text("继续") }
            },
            dismissButton = { TextButton(onClick = { editFirstConfirm = false }) { Text("取消") } },
        )
    }
    if (editSecondConfirm) {
        AlertDialog(
            onDismissRequest = { editSecondConfirm = false },
            title = { Text("再次确认", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "目标应用运行中时建议先冻结（应用管理器），否则写回会被指纹校验拒绝",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editSecondConfirm = false
                    editMode = true
                    notice = "编辑模式开启：修改只落在工作副本，写回原位前不生效"
                }) { Text("开启编辑") }
            },
            dismissButton = { TextButton(onClick = { editSecondConfirm = false }) { Text("取消") } },
        )
    }
}

// ── 组件 ──────────────────────────────────────────────────────────

@Composable
private fun SqlLabHeader(onBack: () -> Unit) {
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
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
        }
        Text(
            text = "SQLite 查看器",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回") }
        }
    }
}

@Composable
private fun TablesTab(
    session: SqlLabIo.Session,
    tables: List<SqlLabIo.TableMeta>,
    openTable: String?,
    pageResult: UiState<SqlLabIo.PageResult>?,
    columnsMeta: List<SqlLabIo.ColumnMeta>,
    pageIndex: Int,
    onLoad: () -> Unit,
    onOpenTable: (String) -> Unit,
    onTurnPage: (Int) -> Unit,
    onCloseTable: () -> Unit,
    onExport: (String) -> Unit,
) {
    LaunchedEffect(session) { onLoad() }
    if (openTable == null) {
        if (tables.isEmpty()) {
            Box(Modifier.fillMaxSize()) { EmptyState(title = "无表", message = "该数据库没有可浏览的表") }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(tables, key = { it.name }) { meta ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = meta.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            StatusChip(text = meta.type, tone = ChipTone.INFO)
                        }
                        meta.ddl?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { onOpenTable(meta.name) }) {
                            Text("浏览数据", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = openTable,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCloseTable) { Text("返回表列表", color = MaterialTheme.colorScheme.primary) }
            }
            if (columnsMeta.isNotEmpty()) {
                Text(
                    text = columnsMeta.joinToString(" · ") { c -> c.name + (c.type?.let { " $it" } ?: "") },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when (val result = pageResult) {
                null, is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在读取行") }
                is UiState.Error -> Box(Modifier.fillMaxSize()) { ErrorState(message = result.message) }
                is UiState.Data -> {
                    val page = result.value
                    Text(
                        text = "${page.rowCount} 行${if (page.hasMore) " · 还有更多" else ""}（每页 ${SqlLabIo.PAGE_SIZE} 行）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                    if (page.rows.isEmpty()) {
                        Box(Modifier.fillMaxSize()) { EmptyState(title = "空表", message = "当前页没有数据行") }
                    } else {
                        ResultGrid(columns = page.columns, rows = page.rows)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { onTurnPage(-1) }, enabled = pageIndex > 0) { Text("上一页") }
                        OutlinedButton(onClick = { onTurnPage(1) }, enabled = page.hasMore) { Text("下一页") }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = {
                            val csv = SqlCsv.rows((listOf(page.columns) + page.rows.map { it }))
                            onExport(csv)
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = "导出 CSV")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsoleTab(
    session: SqlLabIo.Session,
    editMode: Boolean,
    input: String,
    onInput: (String) -> Unit,
    result: UiState<SqlLabIo.PageResult>?,
    onRun: () -> Unit,
    onExport: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = input,
            onValueChange = onInput,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            minLines = 2,
            placeholder = {
                Text(
                    text = if (editMode) "编辑模式：任意单条语句（工作副本）" else "SELECT / PRAGMA 语句（只读）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = FontFamily.Monospace,
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onRun) { Text("执行", color = MaterialTheme.colorScheme.primary) }
            if (result is UiState.Data && result.value.rows.isNotEmpty()) {
                TextButton(onClick = {
                    val page = result.value
                    onExport(SqlCsv.rows(listOf(page.columns) + page.rows.map { it }))
                }) { Text("导出 CSV", color = MaterialTheme.colorScheme.primary) }
            }
            if (editMode) {
                StatusChip(text = "编辑 · 工作副本", tone = ChipTone.WARN)
            } else {
                StatusChip(text = "只读", tone = ChipTone.OK)
            }
        }
        when (val state = result) {
            null -> Box(Modifier.fillMaxSize()) {
                EmptyState(title = "未执行", message = "输入语句后点执行")
            }
            is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在执行") }
            is UiState.Error -> Box(Modifier.fillMaxSize()) { ErrorState(message = state.message) }
            is UiState.Data -> {
                val page = state.value
                Text(
                    text = "${page.rowCount} 行${if (page.hasMore) " · 已截断到 ${SqlLabIo.PAGE_SIZE}" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                if (page.rows.isEmpty()) {
                    Box(Modifier.fillMaxSize()) { EmptyState(title = "无结果行", message = "语句执行成功且无返回行") }
                } else {
                    ResultGrid(columns = page.columns, rows = page.rows)
                }
            }
        }
    }
}

/** 简易结果网格：首列冻结太重，M1 用横向滚动 + 逐行卡片（每行一格 = 列名 值对太多时不理想，先紧凑文本行）。 */
@Composable
private fun ResultGrid(columns: List<String>, rows: List<List<String?>>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(key = "header") {
            Text(
                text = columns.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
            )
        }
        items(rows.size) { index ->
            Text(
                text = rows[index].joinToString(" · ") { it ?: "NULL" },
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                maxLines = 1,
            )
        }
    }
}
