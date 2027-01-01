package com.abyss.tools.feature.terminal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.abyss.tools.core.designsystem.theme.hud.HudThemeContract
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 真·终端网格视图（N-TERM-001 PTY 模式）：把 [LinuxPtyDriver.emulator] 的网格按「同一样式的
 * 连续格子」合并成文本段逐行绘制（Canvas + TextMeasurer，等宽字体），行列数由实际宽高与
 * 字体度量决定并同步给 PTY —— 此前「Linux 模式」只是把 PTY 输出按行追加到列表里，
 * 全屏程序（vim / htop / less）无法使用。
 *
 * 输入：透明文本框承接软键盘（回车 / 退格 / 粘贴照常，Ctrl / Alt 锁存经附加按键栏），
 * 实体键盘经 [HardwareKeys] 映射；点击画面弹出键盘并回到最新输出，上下拖动查看回滚，
 * 长按复制本行，双指缩放切换字号档位。
 *
 * 取色：默认前景 / 背景跟随 Material 主题；ANSI 16 色沿用控制台同一张色板（HUD 开启态走
 * HUD 令牌表），256 色 / 真彩按分量取色（无硬编码色值）。
 */
@Composable
internal fun TerminalGridView(
    driver: LinuxPtyDriver,
    fontSize: TextUnit,
    onZoom: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = remember(fontSize) { TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize) }
    val textMeasurer = rememberTextMeasurer()
    val metrics = remember(style) { textMeasurer.measure("M", style) }
    val cell = IntSize(metrics.size.width.coerceAtLeast(1), metrics.size.height.coerceAtLeast(1))
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val hud = LocalHudTheme.current
    val hudText = if (hud != null) MaterialTheme.colorScheme.onSurface else Color.Unspecified
    val colors = remember(onSurface, surface, hud, hudText) { TerminalColors(onSurface, surface, hud, hudText) }
    var scrollOffset by remember { mutableStateOf(0) }
    var field by remember { mutableStateOf(TextFieldValue(" ")) }
    var ctrlLatched by remember { mutableStateOf(false) }
    var altLatched by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var pendingBackspaces by remember { mutableIntStateOf(0) }
    var backspaceJob by remember { mutableStateOf<Job?>(null) }

    fun focusTerminal() {
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    /** 组词开始：取消可能误发的退格（部分输入法开始组词时会先删掉光标前一个字符做探测）。 */
    fun cancelBackspaces() {
        backspaceJob?.cancel()
        backspaceJob = null
        pendingBackspaces = 0
    }

    /** 退格延迟发送：中文输入法开始组词时会先删掉哨兵空格探测，期间出现组词即取消，避免误发退格。 */
    fun scheduleBackspace() {
        // 连按 / 长按退格会连续把文本框删空：逐次计数，延迟后按次数一并补发。
        // 此前每次新事件都取消上一次，按住退格删一个词只会删掉一个字符。
        pendingBackspaces++
        backspaceJob?.cancel()
        backspaceJob = scope.launch {
            delay(BACKSPACE_DEBOUNCE_MS)
            val count = pendingBackspaces
            pendingBackspaces = 0
            repeat(count) { driver.sendKey(TerminalInput.BACKSPACE) }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val cols = (constraints.maxWidth / cell.width).coerceAtLeast(MIN_COLS)
        val rows = (constraints.maxHeight / cell.height).coerceAtLeast(MIN_ROWS)
        LaunchedEffect(cols, rows) { driver.resize(cols, rows) }

        val emulator = driver.emulator
        // 绘制块记住稳定引用：只有网格内容（revision）或滚动偏移变化时才重绘。
        val drawBlock: DrawScope.() -> Unit = remember(cell, cols, rows, style, colors, emulator, driver) {
            {
                driver.revision.longValue // 快照读取：变化即触发重绘
                val snapshot = synchronized(emulator) {
                    val history = emulator.scrollbackLines()
                    val limit = history.size
                    if (scrollOffset > limit) scrollOffset = limit
                    TerminalSnapshot(history, emulator.screenLines(), emulator.visibleCursor())
                }
                drawRect(colors.surface)
                val total = snapshot.history.size + snapshot.screen.size
                val first = (total - rows - scrollOffset).coerceAtLeast(0)
                var visibleRow = 0
                for (index in first until total) {
                    if (visibleRow >= rows) break
                    val line = if (index < snapshot.history.size) {
                        snapshot.history[index]
                    } else {
                        snapshot.screen[index - snapshot.history.size]
                    }
                    drawTerminalLine(line, visibleRow, cols, cell.width, cell.height, textMeasurer, style, colors)
                    visibleRow++
                }
                val cursor = snapshot.cursor
                if (cursor != null && scrollOffset == 0) {
                    val top = (snapshot.history.size - first + cursor.first) * cell.height
                    drawRect(
                        color = colors.onSurface.copy(alpha = 0.45f),
                        topLeft = Offset(cursor.second * cell.width.toFloat(), top.toFloat()),
                        size = Size(cell.width.toFloat(), cell.height.toFloat()),
                    )
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) { drawBlock() }

        fun lineTextAt(visibleRow: Int): String {
            val line = synchronized(emulator) {
                val history = emulator.scrollbackLines()
                val screen = emulator.screenLines()
                val total = history.size + screen.size
                val first = (total - rows - scrollOffset).coerceAtLeast(0)
                val index = first + visibleRow
                when {
                    index < 0 -> null
                    index < history.size -> history.getOrNull(index)
                    index < total -> screen.getOrNull(index - history.size)
                    else -> null
                }
            } ?: return ""
            return line.plainText()
        }

        BasicTextField(
            value = field,
            onValueChange = { next ->
                if (next.composition != null) {
                    // 正在组词（中文 / 拼音）：先不发，等上屏；并取消可能误发的退格。
                    cancelBackspaces()
                    field = next
                    return@BasicTextField
                }
                val text = next.text
                when {
                    text.isEmpty() -> scheduleBackspace()
                    text.length > 1 -> {
                        val inserted = text.substring(1)
                        when {
                            ctrlLatched -> {
                                // Ctrl + 数字 / 空白 / 非 ASCII 没有 Ctrl 形态：按普通字符处理，不崩溃。
                                inserted.firstOrNull()?.let { first ->
                                    val sequence = TerminalInput.ctrl(first)
                                    if (sequence != null) driver.sendKey(sequence) else driver.sendInput(first.toString())
                                }
                                ctrlLatched = false
                            }
                            altLatched -> {
                                // Alt + 字母按 xterm 惯例发小写（Shift 同时按下才发大写）
                                inserted.firstOrNull()?.let { first ->
                                    val letter = if (first.isLetter()) (if (first.isUpperCase()) first else first.lowercaseChar()) else first
                                    driver.sendKey("${TerminalInput.ESC}$letter")
                                }
                                altLatched = false
                            }
                            inserted.isNotEmpty() -> if (inserted.length > 1 && inserted.contains('\n')) driver.paste(inserted) else driver.sendInput(inserted.replace("\n", "\r"))
                        }
                    }
                }
                field = TextFieldValue(" ")
            },
            textStyle = style.copy(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(
                // 终端输入：关闭自动纠错与大写锁定，否则输入法会「纠正」命令与路径
                autoCorrect = false,
                capitalization = KeyboardCapitalization.None,
                keyboardType = KeyboardType.Text,
                // 多行文本框不指定动作键：软键盘给出回车键并写入换行，终端按回车处理
                imeAction = ImeAction.None,
            ),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            scrollOffset = 0
                            // 启动动画播放中：点一下只跳过动画、不弹键盘，再点一下才进入输入
                            if (driver.splashPlaying) driver.skipSplash() else focusTerminal()
                        },
                        onLongPress = { offset ->
                            val row = (offset.y / cell.height).toInt().coerceIn(0, rows - 1)
                            val text = lineTextAt(row)
                            if (text.isNotBlank()) clipboard.setText(AnnotatedString(text))
                        },
                    )
                }
                .pointerInput(cell.height) {
                    var zoomAccumulator = 1f
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f) {
                            zoomAccumulator *= zoom
                            if (zoomAccumulator > ZOOM_STEP) {
                                onZoom(1)
                                zoomAccumulator = 1f
                            } else if (zoomAccumulator < 1f / ZOOM_STEP) {
                                onZoom(-1)
                                zoomAccumulator = 1f
                            }
                        } else if (pan.y != 0f) {
                            val maxScroll = driver.emulator.scrollbackSize()
                            scrollOffset = (scrollOffset - (pan.y / cell.height).roundToInt()).coerceIn(0, maxScroll)
                        }
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val applicationCursor = synchronized(driver.emulator) { driver.emulator.applicationCursorKeys }
                    val sequence = HardwareKeys.sequenceFor(
                        key = event.key,
                        ctrl = event.isCtrlPressed,
                        alt = event.isAltPressed,
                        shift = event.isShiftPressed,
                        applicationCursorKeys = applicationCursor,
                    ) ?: return@onPreviewKeyEvent false
                    driver.sendKey(sequence)
                    true
                }
                .focusRequester(focusRequester),
        )
    }

    TerminalExtraKeysRow(
        ctrlLatched = ctrlLatched,
        altLatched = altLatched,
        onCtrlToggle = {
            ctrlLatched = !ctrlLatched
            if (ctrlLatched) altLatched = false
        },
        onAltToggle = {
            altLatched = !altLatched
            if (altLatched) ctrlLatched = false
        },
        onKey = { key -> driver.sendKey(key) },
        onPaste = { text -> driver.paste(text) },
        clipboardText = { clipboard.getText()?.text.orEmpty() },
        onSplash = { driver.playSplash() },
        onCopyScreen = {
            val text = synchronized(driver.emulator) {
                driver.emulator.screenLines().joinToString("\n") { it.plainText().trimEnd() }
            }
            if (text.isNotBlank()) clipboard.setText(AnnotatedString(text))
        },
    )
}

private const val MIN_COLS = 4
private const val MIN_ROWS = 2

/** 双指缩放累计超过该比例才切一档字号（避免抖动）。 */
private const val ZOOM_STEP = 1.12f

/** 退格防抖：给中文输入法的组词探测留出取消窗口。 */
private const val BACKSPACE_DEBOUNCE_MS = 120L

/** 一行的可读文本（跳过宽字符的续格；行尾空白裁掉）。 */
internal fun TerminalEmulator.Line.plainText(): String {
    val builder = StringBuilder()
    for (code in codes) {
        when (code) {
            TerminalEmulator.WIDE_CONTINUATION -> Unit
            TerminalEmulator.SPACE -> builder.append(' ')
            else -> builder.appendCodePoint(code)
        }
    }
    return builder.toString().trimEnd()
}

/** 终端配色：默认前景 / 背景跟随 Material 主题；ANSI 16 色沿用控制台色板（HUD 态走令牌表）。 */
private class TerminalColors(
    val onSurface: Color,
    val surface: Color,
    private val hud: HudThemeContract?,
    private val hudText: Color,
) {
    fun raw(value: Int): Color? = when {
        value == TerminalEmulator.DEFAULT_FG || value == TerminalEmulator.DEFAULT_BG -> null
        value and TerminalEmulator.TRUE_COLOR_FLAG != 0 -> rgb(value and 0xFFFFFF)
        hud != null && value in 0..15 -> AnsiHudColorTable.color(value, hud.tokens, hudText)
        else -> rgb(TerminalEmulator.paletteColor(value))
    }

    private fun rgb(packed: Int): Color = Color(
        red = ((packed shr 16) and 0xFF) / 255f,
        green = ((packed shr 8) and 0xFF) / 255f,
        blue = (packed and 0xFF) / 255f,
    )
}

private class TerminalSnapshot(
    val history: List<TerminalEmulator.Line>,
    val screen: List<TerminalEmulator.Line>,
    val cursor: Pair<Int, Int>?,
)

private fun DrawScope.drawTerminalLine(
    line: TerminalEmulator.Line,
    row: Int,
    cols: Int,
    cellWidth: Int,
    cellHeight: Int,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    colors: TerminalColors,
) {
    val codes = line.codes
    val fg = line.fg
    val bg = line.bg
    val attrs = line.attrs
    var col = 0
    while (col < cols && col < codes.size) {
        if (codes[col] == TerminalEmulator.WIDE_CONTINUATION) {
            col++
            continue
        }
        val runFg = fg[col]
        val runBg = bg[col]
        val runAttrs = attrs[col]
        var end = col + 1
        while (end < cols && end < codes.size && fg[end] == runFg && bg[end] == runBg && attrs[end] == runAttrs) end++
        val inverse = runAttrs and TerminalEmulator.ATTR_INVERSE != 0
        val foreground = colors.raw(if (inverse) runBg else runFg) ?: if (inverse) colors.surface else colors.onSurface
        val background = colors.raw(if (inverse) runFg else runBg) ?: if (inverse) colors.onSurface else colors.surface
        val topLeft = Offset(col * cellWidth.toFloat(), row * cellHeight.toFloat())
        if (background != colors.surface) {
            drawRect(color = background, topLeft = topLeft, size = Size(((end - col) * cellWidth).toFloat(), cellHeight.toFloat()))
        }
        val builder = AnnotatedString.Builder()
        builder.pushStyle(
            SpanStyle(
                color = if (runAttrs and TerminalEmulator.ATTR_DIM != 0) foreground.copy(alpha = 0.6f) else foreground,
                fontWeight = if (runAttrs and TerminalEmulator.ATTR_BOLD != 0) FontWeight.Bold else null,
                fontStyle = if (runAttrs and TerminalEmulator.ATTR_ITALIC != 0) FontStyle.Italic else null,
                textDecoration = if (runAttrs and TerminalEmulator.ATTR_UNDERLINE != 0) TextDecoration.Underline else null,
            ),
        )
        for (index in col until end) {
            val code = codes[index]
            if (code != TerminalEmulator.WIDE_CONTINUATION && code != TerminalEmulator.SPACE) builder.append(String(Character.toChars(code)))
        }
        builder.pop()
        val text = builder.toAnnotatedString()
        if (text.text.isNotEmpty()) drawText(textMeasurer, text, topLeft, style)
        col = end
    }
}

/** 附加按键栏：ESC / Tab / Ctrl / Alt 锁存 / 方向 / 翻页 / Ctrl-C / Ctrl-D / 粘贴 / 复制屏。 */
@Composable
private fun TerminalExtraKeysRow(
    ctrlLatched: Boolean,
    altLatched: Boolean,
    onCtrlToggle: () -> Unit,
    onAltToggle: () -> Unit,
    onKey: (String) -> Unit,
    onPaste: (String) -> Unit,
    clipboardText: () -> String,
    onSplash: () -> Unit,
    onCopyScreen: () -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExtraKey("ESC", TerminalInput.ESC, onKey)
        ExtraKey("TAB", TerminalInput.TAB, onKey)
        TextButton(onClick = onCtrlToggle) {
            Text(
                text = if (ctrlLatched) "CTRL ●" else "CTRL",
                color = if (ctrlLatched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onAltToggle) {
            Text(
                text = if (altLatched) "ALT ●" else "ALT",
                color = if (altLatched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ExtraKey("←", TerminalInput.arrowKey('D'), onKey)
        ExtraKey("↑", TerminalInput.arrowKey('A'), onKey)
        ExtraKey("↓", TerminalInput.arrowKey('B'), onKey)
        ExtraKey("→", TerminalInput.arrowKey('C'), onKey)
        ExtraKey("PGUP", TerminalInput.PAGE_UP, onKey)
        ExtraKey("PGDN", TerminalInput.PAGE_DOWN, onKey)
        ExtraKey("^C", TerminalInput.ctrl('C') ?: TerminalInput.ESC, onKey)
        ExtraKey("^D", TerminalInput.ctrl('D') ?: TerminalInput.ESC, onKey)
        TextButton(onClick = { onPaste(clipboardText()) }) { Text("粘贴") }
        TextButton(onClick = onSplash) { Text("动画") }
        TextButton(onClick = onCopyScreen) { Text("复制屏") }
    }
}

@Composable
private fun ExtraKey(label: String, sequence: String, onKey: (String) -> Unit) {
    TextButton(onClick = { onKey(sequence) }) { Text(label) }
}
