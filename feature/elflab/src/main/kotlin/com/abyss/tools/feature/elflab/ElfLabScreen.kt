package com.abyss.tools.feature.elflab

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.abyss.tools.core.designsystem.component.AbyssCard
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.designsystem.component.EmptyState
import com.abyss.tools.core.designsystem.component.ErrorState
import com.abyss.tools.core.designsystem.component.InfoRow
import com.abyss.tools.core.designsystem.component.LoadingState
import com.abyss.tools.core.designsystem.component.SectionHeader
import com.abyss.tools.core.designsystem.component.StatusChip
import com.abyss.tools.core.designsystem.component.hudHeaderDivider
import com.abyss.tools.core.designsystem.theme.hud.HudSegmentedButton
import com.abyss.tools.core.designsystem.theme.hud.hudBackMirrored
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ELF 静态检查器页（N-ELF-001 · 四页签：概览 / 头表 / 符号 / 重定位）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 只做静态检查（ELF 头 / 节区 / 程序头 / 依赖 / 符号 / 重定位 / 交叉引用），
 *    不反汇编、不动态 trace、不脱壳；
 *  - 全程只读随机访问，不落盘暂存；RELR / ANDROID_REL(A) / SHF_COMPRESSED
 *    如实标注不解析；
 *  - 启发式字面地址扫描明确标「启发式，非反汇编」。
 */
@Composable
fun ElfLabScreen(
    onBack: () -> Unit,
    /** 文件管理器 / 外部入口移交的初始 uri（消费一次即清，null = 走选档入口）。 */
    initial: Pair<android.net.Uri, String>? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    /** 一次打开的会话（会话持有 RandomAccessFile，离开页面必须关闭）。 */
    var open by remember { mutableStateOf<UiState<OpenedElf>?>(null) }
    var pendingUri by remember { mutableStateOf<android.net.Uri?>(initial?.first) }
    var tab by remember { mutableStateOf(ElfTab.OVERVIEW) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> pendingUri = uri }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            val opened = (open as? UiState.Data)?.value ?: return@rememberLauncherForActivityResult
            scope.launch {
                val report = withContext(Dispatchers.IO) { ElfLabIo.buildReport(opened.file) }
                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { sink ->
                            sink.write(report.toByteArray(Charsets.UTF_8))
                        } ?: throw java.io.IOException("目标位置不可写")
                    }
                }
                open = UiState.Data(opened.copy(notice = outcome.exceptionOrNull()?.let { "报告导出失败：${it.message}" }))
            }
        }
    }

    LaunchedEffect(pendingUri) {
        val uri = pendingUri ?: return@LaunchedEffect
        pendingUri = null
        (open as? UiState.Data)?.value?.session?.close()
        open = UiState.Loading
        withContext(Dispatchers.IO) {
            open = runCatching {
                val session = ElfLabIo.open(context, uri)
                val file = ElfParser.parse(session).getOrThrow()
                OpenedElf(session = session, file = file, name = session.displayName)
            }.fold(
                onSuccess = { UiState.Data(it) },
                onFailure = { UiState.Error(it.message ?: "打开失败") },
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ElfLabHeader(onBack)
        when (val state = open) {
            null -> Box(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "ELF 静态检查器",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = "选择 .so / .o 或无后缀的 ELF 文件，只读解析不落盘",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(14.dp))
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Text("选择文件", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在解析 ELF 结构") }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    ErrorState(message = state.message, onRetry = { picker.launch(arrayOf("*/*")) })
                    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                        Text("重新选择文件", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            is UiState.Data -> {
                val opened = state.value
                opened.notice?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TabRow(
                    current = tab,
                    onPick = { tab = it },
                    onExport = { exportPicker.launch("elf-report-${opened.name}.txt") },
                )
                when (tab) {
                    ElfTab.OVERVIEW -> OverviewTab(opened)
                    ElfTab.HEADERS -> HeadersTab(opened)
                    ElfTab.SYMBOLS -> SymbolsTab(opened)
                    ElfTab.RELOCS -> RelocsTab(opened)
                }
            }
        }
    }
}

/** 打开的会话与解析结果。 */
private data class OpenedElf(
    val session: ElfLabIo.ElfSession,
    val file: ElfParser.ElfFile,
    val name: String,
    val notice: String? = null,
)

private enum class ElfTab(val label: String) {
    OVERVIEW("概览"),
    HEADERS("头表"),
    SYMBOLS("符号"),
    RELOCS("重定位"),
}

@Composable
private fun ElfLabHeader(onBack: () -> Unit) {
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        }
        Text(
            text = "ELF 检查器",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (backOnEnd) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "返回")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabRow(current: ElfTab, onPick: (ElfTab) -> Unit, onExport: () -> Unit) {
    var exportTarget by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
            ElfTab.entries.forEachIndexed { index, entry ->
                HudSegmentedButton(
                    selected = current == entry,
                    onClick = { onPick(entry) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ElfTab.entries.size),
                ) {
                    Text(entry.label)
                }
            }
        }
        IconButton(onClick = { exportTarget = true }) {
            Icon(Icons.Filled.Share, contentDescription = "导出", tint = MaterialTheme.colorScheme.onSurface)
        }
    }
    if (exportTarget) {
        AlertDialog(
            onDismissRequest = { exportTarget = false },
            title = { Text("导出结构报告", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "概览 / 头表 / 符号（前 500 项）/ 重定位（前 500 项）导出为文本",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    exportTarget = false
                    onExport()
                }) { Text("导出") }
            },
            dismissButton = { TextButton(onClick = { exportTarget = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun OverviewTab(opened: OpenedElf) {
    val file = opened.file
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Text(
                text = opened.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (file.truncated || file.invalidSectionNames ||
            file.unsupportedRelocations.isNotEmpty() || file.compressedSections.isNotEmpty()
        ) {
            item(key = "parse-boundary") { ParseBoundaryCard(file) }
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(14.dp),
            ) {
                InfoRow(label = "class", value = if (file.is64) "ELF64" else "ELF32")
                InfoRow(label = "字节序", value = if (file.littleEndian) "小端" else "大端")
                InfoRow(label = "ABI", value = file.osabi)
                InfoRow(label = "机器", value = "${file.machineName} (${file.machineCode})")
                InfoRow(label = "类型", value = file.typeName)
                InfoRow(label = "入口地址", value = "0x${file.entry.toString(16)}")
                InfoRow(label = "节区 / 程序头", value = "${file.sections.size} / ${file.programs.size}")
                file.soname?.let { InfoRow(label = "SONAME", value = it) }
                file.androidIdent?.let { InfoRow(label = "Android ident", value = it) }
            }
        }
        if (file.needed.isNotEmpty()) {
            item { SectionHeader(title = "动态依赖 DT_NEEDED") }
            items(file.needed) { dep ->
                Text(
                    text = dep,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/**
 * 解析边界卡（v3 流程化）：原「chips 行 + 两条条件碎片文本」合并为一张卡，
 * 截断 / 越界 / 未解析重定位 / 压缩节四项全空时不渲染。
 */
@Composable
private fun ParseBoundaryCard(file: ElfParser.ElfFile) {
    AbyssCard {
        Text(
            text = "解析边界",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (file.truncated) StatusChip(text = "文件截断", tone = ChipTone.WARN)
            if (file.invalidSectionNames) StatusChip(text = "节名越界", tone = ChipTone.WARN)
            if (file.unsupportedRelocations.isNotEmpty()) StatusChip(text = "RELR 未解析", tone = ChipTone.NEUTRAL)
            if (file.compressedSections.isNotEmpty()) StatusChip(text = "含压缩节", tone = ChipTone.NEUTRAL)
        }
        if (file.unsupportedRelocations.isNotEmpty()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = "不支持解析的重定位节（如实标注）：${file.unsupportedRelocations.joinToString("、")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (file.compressedSections.isNotEmpty()) {
            Spacer(Modifier.size(6.dp))
            Text(
                text = "SHF_COMPRESSED 节未解压（如实标注）：${file.compressedSections.joinToString("、")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HeadersTab(opened: OpenedElf) {
    val file = opened.file
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item { SectionHeader(title = "节区头表") }
        items(file.sections, key = { "sec-${it.index}" }) { s ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "[%d] %s".format(s.index, s.name),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "%s · off=0x%x · size=%d · flags=0x%x".format(s.typeName, s.offset, s.size, s.flags),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item { SectionHeader(title = "程序头表") }
        itemsIndexed(file.programs) { _, p ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = p.typeName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "off=0x%x · vaddr=0x%x · filesz=%d · memsz=%d".format(p.offset, p.vaddr, p.filesz, p.memsz),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SymbolsTab(opened: OpenedElf) {
    var query by remember { mutableStateOf("") }
    var onlyFunctions by remember { mutableStateOf(false) }
    var xref by remember { mutableStateOf<ElfXref.Xref?>(null) }
    val file = opened.file
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text(
                        text = "按符号名过滤",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            )
            Spacer(Modifier.size(8.dp))
            FilterChip(
                selected = onlyFunctions,
                onClick = { onlyFunctions = !onlyFunctions },
                label = {
                    Text(
                        text = "仅函数",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
        }
        val filtered = remember(query, onlyFunctions, file) {
            file.symbols.asSequence()
                .filter { !onlyFunctions || it.isFunction }
                .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                .take(1000)
                .toList()
        }
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize()) { EmptyState(title = "无匹配符号", message = "调整过滤词或函数开关") }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filtered, key = { "${it.table}-${it.index}-${it.name}" }) { sym ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .clickable(enabled = sym.name.isNotEmpty()) {
                                xref = ElfXref.find(file, sym, opened.session)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = sym.name.ifEmpty { "<unnamed #${sym.index}>" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "%s · %s · %s · val=0x%x · size=%d".format(
                                sym.table, sym.bind, sym.type, sym.value, sym.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    xref?.let { found ->
        AlertDialog(
            onDismissRequest = { xref = null },
            title = {
                Text(
                    text = "xref: ${found.symbol.name.ifEmpty { "<unnamed>" }}",
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column {
                    InfoRow(label = "定义节", value = found.definitionSection)
                    InfoRow(label = "值 / 大小", value = "0x${found.symbol.value.toString(16)} / ${found.symbol.size}")
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = "重定位引用（${found.relocRefs.size}）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    found.relocRefs.take(50).forEach { ref ->
                        Text(
                            text = "[%s] 0x%x · %s".format(ref.sectionName, ref.offset, ref.typeName),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (found.heuristicHits.isNotEmpty()) {
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "字面地址命中（启发式，非反汇编${if (found.heuristicTruncated) " · 已截断" else ""}）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        found.heuristicHits.take(50).forEach { offset ->
                            Text(
                                text = "0x${offset.toString(16)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { xref = null }) { Text("关闭") } },
        )
    }
}

@Composable
private fun RelocsTab(opened: OpenedElf) {
    var query by remember { mutableStateOf("") }
    val file = opened.file
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            singleLine = true,
            placeholder = {
                Text(
                    text = "按符号 / 节名 / 类型过滤",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
        )
        val filtered = remember(query, file) {
            file.relocations.asSequence()
                .filter {
                    query.isBlank() ||
                        (it.symbolName?.contains(query, ignoreCase = true) == true) ||
                        it.sectionName.contains(query, ignoreCase = true) ||
                        it.typeName.contains(query, ignoreCase = true)
                }
                .take(1000)
                .toList()
        }
        if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize()) { EmptyState(title = "无匹配重定位", message = "调整过滤词") }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filtered, key = { "${it.sectionName}-${it.offset}-${it.typeCode}-${it.symbolIndex}" }) { reloc ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = reloc.symbolName ?: "#${reloc.symbolIndex}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "[%s] 0x%x · %s%s".format(
                                reloc.sectionName, reloc.offset, reloc.typeName,
                                reloc.addend?.let { " · addend=$it" } ?: "",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
