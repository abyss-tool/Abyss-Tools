package com.abyss.tools.core.designsystem.component

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** 输出小窗里一次执行的结论。 */
enum class ExecConsoleStatus { RUNNING, SUCCESS, FAILED, CHANNEL_ERROR }

/**
 * 通道层失败的原因归类。与执行通道的归类一一对应，设计系统不反向依赖通道模块；
 * 小窗据此给出「启动 Shizuku / 去授权」等修复动作。
 */
enum class ExecConsoleIssue { NOT_RUNNING, NOT_AUTHORIZED, UNAVAILABLE, OTHER }

/** 小窗的容量上限：任何输出都不会把它撑成无界内存。 */
object ExecConsoleLimits {
    const val MAX_ENTRIES: Int = 20
    const val MAX_LINES_PER_ENTRY: Int = 400
    const val MAX_CHARS_PER_ENTRY: Int = 48_000
}

/** 一行流水输出（[stderr] 为 true 时按错误色显示）。 */
class ExecConsoleLine(val text: String, val stderr: Boolean)

/**
 * 一条命令的最近一次执行。同一命令反复执行只更新这一条并累加 [runCount] ——
 * 周期性探测不会把小窗刷成流水账。
 */
class ExecConsoleEntry(val command: String) {
    val lines = mutableStateListOf<ExecConsoleLine>()

    var status by mutableStateOf(ExecConsoleStatus.RUNNING)
        private set

    var exitCode by mutableStateOf<Int?>(null)
        private set

    /** 给人看的失败原因（成功为 null）。 */
    var reason by mutableStateOf<String?>(null)
        private set

    var issue by mutableStateOf<ExecConsoleIssue?>(null)
        private set

    var runCount by mutableIntStateOf(1)
        private set

    var elapsedMs by mutableLongStateOf(0)
        private set

    /** 输出过长，被执行通道的单流上限截断。 */
    var truncated by mutableStateOf(false)
        private set

    /** 行数或字符数超过小窗上限，之后的行没有保留。 */
    var linesDropped by mutableStateOf(false)
        private set

    var atEpochMs by mutableLongStateOf(0)
        private set

    private var chars = 0

    /** 当前这一次执行的编号（同一命令重跑时更新；迟到的旧结果据此丢弃）。 */
    internal var activeRunId: Long = 0
        private set

    /** 最近一行标准输出（最小化胶囊上的一眼结论）。 */
    val lastLine: String? get() = lines.lastOrNull { !it.stderr }?.text

    /** 胶囊上的一行结论。 */
    val headline: String
        get() = when (status) {
            ExecConsoleStatus.RUNNING -> lastLine ?: "执行中"
            ExecConsoleStatus.SUCCESS -> lastLine ?: "执行成功"
            ExecConsoleStatus.FAILED, ExecConsoleStatus.CHANNEL_ERROR -> reason ?: "执行失败"
        }

    /** 结论指纹（状态 + 原因）：用来判断这次失败是不是「新情况」。 */
    private fun outcomeKey(): String = "${status.name}|${reason}"

    /**
     * 上一次结束时的结论指纹。重跑开始时不清（[reason] 等会被清空），
     * 否则每次重跑都会把同一个失败当成新情况、反复弹出小窗。
     */
    internal var lastOutcome: String? = null
        private set

    internal fun restart(runId: Long, at: Long, again: Boolean) {
        activeRunId = runId
        lines.clear()
        chars = 0
        status = ExecConsoleStatus.RUNNING
        exitCode = null
        reason = null
        issue = null
        truncated = false
        linesDropped = false
        elapsedMs = 0
        atEpochMs = at
        if (again) runCount += 1
    }

    internal fun addLine(text: String, stderr: Boolean) {
        if (lines.size >= ExecConsoleLimits.MAX_LINES_PER_ENTRY ||
            chars >= ExecConsoleLimits.MAX_CHARS_PER_ENTRY
        ) {
            linesDropped = true
            return
        }
        chars += text.length
        lines.add(ExecConsoleLine(text, stderr))
    }

    internal fun conclude(
        next: ExecConsoleStatus,
        code: Int?,
        why: String?,
        channelIssue: ExecConsoleIssue?,
        elapsed: Long,
        outputTruncated: Boolean,
        dropped: Boolean,
    ) {
        status = next
        exitCode = code
        reason = why
        issue = channelIssue
        elapsedMs = elapsed
        truncated = outputTruncated
        linesDropped = linesDropped || dropped
        lastOutcome = outcomeKey()
    }
}

/**
 * 输出小窗的状态（Compose 快照态）。应用外壳把执行流水的事件喂进来，
 * 两个应用外壳各自只负责把 [ExecConsoleWindow] 摆到屏幕上。
 *
 * 线程：事件来自执行通道的读取线程与主线程，所有写入口串行化。
 */
class ExecConsoleState {
    private val index = LinkedHashMap<String, ExecConsoleEntry>()
    private val runs = HashMap<Long, String>()

    /** 最近执行的命令在前。 */
    val entries = mutableStateListOf<ExecConsoleEntry>()

    var expanded by mutableStateOf(false)
        private set

    /** 用户关闭了小窗：直到下一次新的执行才重新出现。 */
    var dismissed by mutableStateOf(false)
        private set

    var selectedCommand by mutableStateOf<String?>(null)
        private set

    val visible: Boolean get() = entries.isNotEmpty() && !dismissed
    val anyRunning: Boolean get() = entries.any { it.status == ExecConsoleStatus.RUNNING }

    /** 当前查看的命令（没有选中或已被挤出列表时取最近一条）。 */
    val selected: ExecConsoleEntry?
        get() = selectedCommand?.let { command -> entries.firstOrNull { it.command == command } }
            ?: entries.firstOrNull()

    /** 选择要查看的命令。 */
    fun select(command: String) {
        selectedCommand = command
    }

    @Synchronized
    fun onStarted(runId: Long, command: String, atEpochMs: Long) {
        runs[runId] = command
        val previous = index.remove(command)
        if (previous != null) entries.remove(previous)
        val entry = previous ?: ExecConsoleEntry(command)
        entry.restart(runId, atEpochMs, again = previous != null)
        index[command] = entry
        entries.add(0, entry)
        while (entries.size > ExecConsoleLimits.MAX_ENTRIES) {
            val evicted = entries.removeAt(entries.lastIndex)
            index.remove(evicted.command)
            if (selectedCommand == evicted.command) selectedCommand = null
        }
        dismissed = false
        if (selectedCommand == null) selectedCommand = command
    }

    @Synchronized
    fun onLine(runId: Long, stderr: Boolean, text: String) {
        val entry = index[runs[runId] ?: return] ?: return
        if (entry.activeRunId != runId || entry.status != ExecConsoleStatus.RUNNING) return
        entry.addLine(text, stderr)
    }

    @Synchronized
    fun onFinished(
        runId: Long,
        exitCode: Int?,
        reason: String?,
        issue: ExecConsoleIssue?,
        truncated: Boolean,
        linesDropped: Boolean,
        elapsedMs: Long,
    ) {
        val command = runs.remove(runId) ?: return
        val entry = index[command] ?: return
        // 同一命令又被执行了一次：迟到的旧结果不覆盖新一轮
        if (entry.activeRunId != runId) return
        val before = entry.lastOutcome
        val next = when {
            issue != null -> ExecConsoleStatus.CHANNEL_ERROR
            reason != null -> ExecConsoleStatus.FAILED
            else -> ExecConsoleStatus.SUCCESS
        }
        entry.conclude(
            next = next,
            code = if (next == ExecConsoleStatus.CHANNEL_ERROR) null else exitCode,
            why = reason,
            channelIssue = issue,
            elapsed = elapsedMs,
            outputTruncated = truncated,
            dropped = linesDropped,
        )
        val isNewFailure = next != ExecConsoleStatus.SUCCESS && entry.lastOutcome != before
        if (!isNewFailure) return
        // 失败自动展开并定位到这一条；同一条命令以同样的原因反复失败不反复打扰
        selectedCommand = command
        expanded = true
    }

    @Synchronized
    fun clear() {
        index.clear()
        runs.clear()
        entries.clear()
        selectedCommand = null
        expanded = false
        dismissed = false
    }

    @Synchronized
    fun expand() {
        if (entries.isEmpty()) return
        expanded = true
        if (selectedCommand == null) selectedCommand = entries.first().command
    }

    @Synchronized
    fun minimize() {
        expanded = false
    }

    @Synchronized
    fun dismiss() {
        expanded = false
        dismissed = true
    }
}

/** 结论 → 色调。 */
internal fun execConsoleTone(status: ExecConsoleStatus): ChipTone = when (status) {
    ExecConsoleStatus.RUNNING -> ChipTone.INFO
    ExecConsoleStatus.SUCCESS -> ChipTone.OK
    ExecConsoleStatus.FAILED -> ChipTone.WARN
    ExecConsoleStatus.CHANNEL_ERROR -> ChipTone.ERROR
}

internal fun execConsoleLabel(status: ExecConsoleStatus): String = when (status) {
    ExecConsoleStatus.RUNNING -> "执行中"
    ExecConsoleStatus.SUCCESS -> "成功"
    ExecConsoleStatus.FAILED -> "失败"
    ExecConsoleStatus.CHANNEL_ERROR -> "通道未就绪"
}

internal fun execConsoleMeta(entry: ExecConsoleEntry): String {
    val parts = mutableListOf<String>()
    parts += if (entry.status == ExecConsoleStatus.RUNNING) "执行中" else "耗时 ${entry.elapsedMs}ms"
    entry.exitCode?.let { parts += "退出码 $it" }
    if (entry.runCount > 1) parts += "第 ${entry.runCount} 次"
    if (entry.truncated) parts += "输出过长已截断"
    if (entry.linesDropped) parts += "仅保留前 ${entry.lines.size} 行"
    return parts.joinToString(" · ")
}

/**
 * 执行输出小窗（Material 3）：应用内的一块可最小化面板，实时显示经 Shizuku 执行的
 * 每一条命令及其逐行输出。
 *
 * 形态：
 *  - 最小化：屏幕底部的一枚胶囊，显示最近一条执行的结论，点击展开；
 *  - 展开：命令切换条 + 输出区；执行失败时自动展开，写明原因并给出修复动作
 *    （启动 Shizuku / 去授权 / 归墟引擎）。
 *
 * 位置由宿主决定（[modifier]），本组件只负责自身内容；全部取色来自主题。
 */
@Composable
fun ExecConsoleWindow(
    state: ExecConsoleState,
    modifier: Modifier = Modifier,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenNexus: (() -> Unit)? = null,
) {
    if (!state.visible) return
    val selected = state.selected ?: return

    val reduced = rememberReducedMotion()
    val enter = if (reduced) {
        EnterTransition.None
    } else {
        fadeIn(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
            expandVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>())
    }
    val exit = if (reduced) {
        ExitTransition.None
    } else {
        fadeOut(MaterialTheme.motionScheme.fastEffectsSpec<Float>()) +
            shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec<IntSize>())
    }

    AnimatedVisibility(
        visible = state.expanded,
        enter = enter,
        exit = exit,
        modifier = modifier,
    ) {
        ExecConsolePanel(
            state = state,
            selected = selected,
            onRequestPermission = onRequestPermission,
            onOpenShizuku = onOpenShizuku,
            onOpenNexus = onOpenNexus,
        )
    }
    AnimatedVisibility(
        visible = !state.expanded,
        enter = enter,
        exit = exit,
        modifier = modifier,
    ) {
        ExecConsolePill(state = state, entry = selected)
    }
}

/** 最小化形态：一枚胶囊，一眼看到最近一条执行的结论。 */
@Composable
private fun ExecConsolePill(state: ExecConsoleState, entry: ExecConsoleEntry) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable { state.expand() },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 10.dp, end = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusChip(text = execConsoleLabel(entry.status), tone = execConsoleTone(entry.status))
            if (entry.status == ExecConsoleStatus.RUNNING) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            }
            Text(
                text = entry.headline,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "展开",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** 展开形态：标题栏 + 命令切换条 + 失败原因与修复动作 + 逐行输出。 */
@Composable
private fun ExecConsolePanel(
    state: ExecConsoleState,
    selected: ExecConsoleEntry,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenNexus: (() -> Unit)?,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    // 流水：有新行就滚到底部
    LaunchedEffect(selected.lines.size, selected.status) {
        val last = selected.lines.lastIndex
        if (last >= 0) listState.scrollToItem(last + 1)
    }
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val errorContent = ChipTone.ERROR.content

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "执行输出",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface,
                )
                if (state.anyRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = state::minimize) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "最小化输出小窗",
                        tint = muted,
                    )
                }
                IconButton(onClick = state::dismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭输出小窗",
                        tint = muted,
                    )
                }
            }
            if (state.anyRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }

            if (state.entries.size > 1) {
                LazyRow(
                    modifier = Modifier.padding(top = 4.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(state.entries, key = { it.command }) { entry ->
                        ExecConsoleCommandChip(state = state, entry = entry, active = entry === selected)
                    }
                }
            }

            if (selected.status == ExecConsoleStatus.FAILED ||
                selected.status == ExecConsoleStatus.CHANNEL_ERROR
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "没有成功：${selected.reason ?: "未知原因"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = errorContent,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (selected.issue) {
                            ExecConsoleIssue.NOT_RUNNING -> Button(onClick = onOpenShizuku) {
                                Text(text = "启动 Shizuku")
                            }
                            ExecConsoleIssue.NOT_AUTHORIZED -> Button(onClick = onRequestPermission) {
                                Text(text = "去授权")
                            }
                            ExecConsoleIssue.UNAVAILABLE -> {
                                Button(onClick = onOpenShizuku) {
                                    Text(text = "启动 Shizuku")
                                }
                                if (onOpenNexus != null) {
                                    TextButton(onClick = onOpenNexus) {
                                        Text(text = "归墟引擎")
                                    }
                                }
                            }
                            ExecConsoleIssue.OTHER, null -> Unit
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 264.dp)
                    .padding(horizontal = 16.dp),
            ) {
                item(key = "command") {
                    Text(
                        text = "$ ${selected.command}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = muted,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                if (selected.lines.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = if (selected.status == ExecConsoleStatus.RUNNING) "等待输出…" else "（没有输出）",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = muted,
                        )
                    }
                }
                itemsIndexed(selected.lines) { _, line ->
                    Text(
                        text = line.text.ifEmpty { " " },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = if (line.stderr) errorContent else onSurface,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = execConsoleMeta(selected),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = muted,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { copyEntry(context, selected) }) {
                    Text(text = "复制", color = MaterialTheme.colorScheme.primary)
                }
                TextButton(onClick = state::clear) {
                    Text(text = "清空", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun ExecConsoleCommandChip(state: ExecConsoleState, entry: ExecConsoleEntry, active: Boolean) {
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(
                if (active) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            )
            .clickable { state.select(entry.command) }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StatusChip(text = execConsoleLabel(entry.status), tone = execConsoleTone(entry.status))
        Text(
            text = entry.command,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = if (active) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 168.dp),
        )
    }
}

private fun copyEntry(context: Context, entry: ExecConsoleEntry) {
    val text = buildString {
        append("$ ").append(entry.command).append('\n')
        entry.lines.forEach { line ->
            append(line.text).append('\n')
        }
        entry.reason?.let {
            append("失败原因：").append(it)
        }
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("abyss-exec-console", text))
}
