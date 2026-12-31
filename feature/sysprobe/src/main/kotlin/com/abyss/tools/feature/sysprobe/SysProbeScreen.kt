package com.abyss.tools.feature.sysprobe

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 进程监视器页（N-PMON-001 · dump 快照语义）。
 *
 * 能力与诚实边界（页面文案同步声明）：
 *  - 一次性查看（手动刷新 / 可选「跟随」档前台 2 秒节流），页面离开即停，
 *    不驻留服务不后台轮询；
 *  - ps / dumpsys 输出按表头解析，坏行跳过计数如实上报；
 *  - 强停只对包名形态的应用进程提供，命令成功且 pidof 读回**不存在**才报成功；
 *    强停不可逆，页面向用户如实陈述（没有「撤销」假象）。
 */
@Composable
fun SysProbeScreen(
    shizukuStatus: ShizukuStatus,
    gateway: ShellGateway,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shellAuthorized = (shizukuStatus as? ShizukuStatus.Running)?.authorized == true

    var snapshot by remember { mutableStateOf<UiState<SysProbeCommands.PsSnapshot>?>(null) }
    var meminfo by remember { mutableStateOf<SysProbeCommands.ProcMeminfo?>(null) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SysProbeCommands.Filter.ALL) }
    var follow by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<DetailState?>(null) }
    var stopConfirm by remember { mutableStateOf<SysProbeCommands.PsRow?>(null) }

    fun refresh() {
        if (refreshing || !shellAuthorized) return
        refreshing = true
        scope.launch {
            try {
                val ps = gateway.exec(SysProbeCommands.processList())
                val mem = gateway.exec(SysProbeCommands.procMeminfo())
                val psResult = ps.getOrNull()
                val memResult = mem.getOrNull()
                if (psResult == null || !psResult.isSuccess) {
                    snapshot = UiState.Error(
                        psResult?.stderr?.takeIf { it.isNotBlank() }?.trim() ?: "shell 通道不可用",
                    )
                } else {
                    snapshot = UiState.Data(SysProbeCommands.parseProcesses(psResult.stdout))
                    meminfo = memResult?.takeIf { it.isSuccess }?.let { SysProbeCommands.parseProcMeminfo(it.stdout) }
                }
            } finally {
                refreshing = false
            }
        }
    }

    LaunchedEffect(shellAuthorized) {
        if (shellAuthorized && snapshot == null) refresh()
        else if (!shellAuthorized) snapshot = null
    }

    // 「跟随」档：仅前台可见时 2 秒节流（离开页面 LaunchedEffect 即取消）。
    LaunchedEffect(follow, shellAuthorized) {
        while (follow && shellAuthorized) {
            delay(2000)
            refresh()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SysProbeHeader(onBack)
        if (!shellAuthorized) {
            ShellWarn()
            return@Column
        }
        meminfo?.let { info ->
            MeminfoCard(info)
        }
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
                        text = "按进程名或 PID 过滤",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            )
            Spacer(Modifier.size(8.dp))
            FilterChip(
                selected = follow,
                onClick = { follow = !follow },
                label = {
                    Text(
                        text = "跟随",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                },
            )
            IconButton(onClick = { refresh() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新")
            }
        }
        // GH #395：单选过滤档收敛为 M3 SegmentedButton
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
        ) {
            SysProbeCommands.Filter.entries.forEachIndexed { index, entry ->
                HudSegmentedButton(
                    selected = filter == entry,
                    onClick = { filter = entry },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = SysProbeCommands.Filter.entries.size,
                    ),
                    label = {
                        Text(
                            text = entry.label,
                            style = if (filter == entry) {
                                MaterialTheme.typography.labelLargeEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                        )
                    },
                )
            }
        }
        when (val state = snapshot) {
            null -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在读取进程列表") }
            is UiState.Loading -> Box(Modifier.fillMaxSize()) { LoadingState(message = "正在读取进程列表") }
            is UiState.Error -> Box(Modifier.fillMaxSize()) {
                ErrorState(message = "读取失败：${state.message}", onRetry = { refresh() })
            }
            is UiState.Data -> {
                val snap = state.value
                val rows = remember(snap, filter, query) { SysProbeCommands.filter(snap.rows, filter, query) }
                if (rows.isEmpty()) {
                    Box(Modifier.fillMaxSize()) { EmptyState(title = "无匹配进程", message = "调整过滤词或档位") }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, bottom = 120.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        item(key = "stats") {
                            Text(
                                text = "共 ${snap.rows.size} 个进程 · 应用 ${snap.rows.count { it.looksLikeApp }} · 内核 ${snap.rows.count { it.isKernel }}" +
                                    if (snap.skippedLines > 0) " · 跳过坏行 ${snap.skippedLines}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(rows, key = { "${it.pid}-${it.name}" }) { row ->
                            PsRowItem(row = row, onClick = {
                                detail = DetailState(row = row, mem = UiState.Loading)
                                scope.launch {
                                    detail = runCatching { loadDetail(gateway, row) }
                                        .getOrElse { DetailState(row = row, mem = UiState.Error(it.message ?: "读取失败")) }
                                }
                            })
                        }
                    }
                }
            }
        }
    }

    detail?.let { state ->
        DetailSheet(
            state = state,
            onClose = { detail = null },
            onForceStop = { stopConfirm = state.row },
        )
    }
    stopConfirm?.let { row ->
        AlertDialog(
            onDismissRequest = { stopConfirm = null },
            title = { Text("确认强停", color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Text(
                    text = "将结束 ${row.name} 的全部进程，操作不可逆",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    stopConfirm = null
                    scope.launch {
                        val notice = runCatching { forceStopVerified(gateway, row) }
                            .getOrElse { it.message ?: "强停失败" }
                        // 强停回执就地挂详情面板（进程已退出，meminfo 不再可读）。
                        detail = DetailState(row = row, mem = UiState.Error("进程详情不再可读"), notice = notice)
                        refresh()
                    }
                }) { Text("强停") }
            },
            dismissButton = { TextButton(onClick = { stopConfirm = null }) { Text("取消") } },
        )
    }
}

/** 详情页状态（notice = 强停三态回执，就地展示）。 */
private data class DetailState(
    val row: SysProbeCommands.PsRow,
    val mem: UiState<SysProbeCommands.MemDetail>,
    val notice: String? = null,
)

/**
 * 强停 + 读回断言（不可逆动作，对齐 `N-CLN-001` 断言范式 —— 无回滚语义，
 * 页面不假装能撤销）。三态人话：拒绝 / 已验证成功 / 已下发未验证。
 */
private suspend fun forceStopVerified(gateway: ShellGateway, row: SysProbeCommands.PsRow): String {
    val applied = gateway.exec(SysProbeCommands.forceStop(row.name)).getOrNull()?.isSuccess == true
    val readBack = gateway.exec(SysProbeCommands.pidOf(row.name)).getOrNull()
    val verified = applied && readBack != null && !readBack.isSuccess
    return when {
        !applied -> "强停被系统拒绝（命令未成功）"
        verified -> "已强停（pidof 读回无存活）"
        else -> "已下发但读回仍有进程，请刷新确认"
    }
}

private suspend fun loadDetail(gateway: ShellGateway, row: SysProbeCommands.PsRow): DetailState {
    val result = gateway.exec(SysProbeCommands.meminfoOf(row.pid)).getOrNull()
    return if (result != null && result.isSuccess) {
        DetailState(row = row, mem = UiState.Data(SysProbeCommands.parseMemDetail(result.stdout)))
    } else {
        DetailState(row = row, mem = UiState.Error("读取失败（进程可能已退出或 dumpsys 拒绝）"))
    }
}

@Composable
private fun SysProbeHeader(onBack: () -> Unit) {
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
            text = "进程监视器",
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
private fun ShellWarn() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .clip(MaterialTheme.shapes.large)
            .background(ChipTone.WARN.container.copy(alpha = 0.45f))
            .padding(14.dp),
    ) {
        StatusChip(text = "Shizuku shell 未授权", tone = ChipTone.WARN)
        Spacer(Modifier.size(6.dp))
        Text(
            text = "进程列表经 shell uid 读取，授权入口在仪表盘「归墟引擎」卡",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MeminfoCard(info: SysProbeCommands.ProcMeminfo) {
    val total = info.totalKb
    val available = info.availableKb
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(14.dp),
    ) {
        Text(
            text = "内存总览 /proc/meminfo",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(6.dp))
        InfoRow(
            label = "总量",
            value = total?.let { ProbeBytes.format(it) } ?: "未读到",
        )
        InfoRow(
            label = "可用",
            value = available?.let { ProbeBytes.format(it) } ?: "未读到",
        )
        if (total != null && available != null) {
            InfoRow(label = "已用（估算）", value = ProbeBytes.format((total - available).coerceAtLeast(0)))
        }
    }
}

@Composable
private fun PsRowItem(row: SysProbeCommands.PsRow, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "pid ${row.pid} · ppid ${row.ppid}" +
                    (row.user?.let { " · $it" } ?: row.uid?.let { " · uid $it" } ?: "") +
                    (row.rssKb?.let { " · RSS ${ProbeBytes.format(it)}" } ?: "") +
                    (row.state?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.isKernel) StatusChip(text = "内核", tone = ChipTone.NEUTRAL)
        else if (row.looksLikeApp) StatusChip(text = "应用", tone = ChipTone.INFO)
    }
}

@Composable
private fun DetailSheet(
    state: DetailState,
    onClose: () -> Unit,
    onForceStop: () -> Unit,
) {
    val row = state.row
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                text = row.name,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                state.notice?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.size(8.dp))
                }
                InfoRow(label = "PID / PPID", value = "${row.pid} / ${row.ppid}")
                row.user?.let { InfoRow(label = "USER", value = it) }
                row.uid?.let { InfoRow(label = "UID", value = it.toString()) }
                row.rssKb?.let { InfoRow(label = "RSS", value = ProbeBytes.format(it)) }
                row.wchan?.let { InfoRow(label = "WCHAN", value = it) }
                row.state?.let { InfoRow(label = "STATE", value = it) }
                Spacer(Modifier.size(8.dp))
                when (val mem = state.mem) {
                    is UiState.Loading -> LoadingState(message = "正在读取 meminfo")
                    is UiState.Error -> Text(
                        text = mem.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    is UiState.Data -> {
                        Text(
                            text = "dumpsys meminfo 分项（Pss）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        mem.value.nativeHeapPss?.let { InfoRow(label = "Native Heap", value = "${it} KB") }
                        mem.value.dalvikHeapPss?.let { InfoRow(label = "Dalvik Heap", value = "${it} KB") }
                        mem.value.totalPss?.let { InfoRow(label = "TOTAL PSS", value = "${it} KB") }
                        mem.value.views?.let { InfoRow(label = "Views", value = it.toString()) }
                        mem.value.activities?.let { InfoRow(label = "Activities", value = it.toString()) }
                    }
                }
            }
        },
        confirmButton = {
            if (row.looksLikeApp) {
                TextButton(onClick = onForceStop) {
                    Text("强停", color = MaterialTheme.colorScheme.primary)
                }
            } else {
                Text(text = "")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("关闭") } },
    )
}
