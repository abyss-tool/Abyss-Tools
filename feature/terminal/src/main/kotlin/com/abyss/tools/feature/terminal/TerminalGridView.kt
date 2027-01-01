package com.abyss.tools.feature.terminal

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.viewinterop.AndroidView
import com.abyss.tools.core.designsystem.theme.hud.LocalHudTheme

/**
 * Linux 会话的终端画面：原生自绘的 [TerminalView]（绘制、软键盘输入、滚动、缩放都在视图内完成）
 * 加下方一排附加按键。终端输出不再触发 Compose 重组 —— 视图经驱动的变更回调自行重绘。
 * HUD 主题开启时，ANSI 16 色与默认前景 / 背景沿用 HUD 令牌表，与内置控制台同一套取色。
 */
@Composable
internal fun TerminalGridView(
    driver: LinuxPtyDriver,
    fontSize: TextUnit,
    onZoom: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hud = LocalHudTheme.current
    val themeText = if (hud != null) MaterialTheme.colorScheme.onSurface else Color.Unspecified
    // 终端固定为深色底（HUD 主题沿用其文字色）：ANSI 亮色在浅底上没法读，启动动画也按深底设计
    val foreground = (if (hud != null) themeText else Color(TERMINAL_FOREGROUND_INT)).toArgb()
    val background = TERMINAL_BACKGROUND_INT
    val basicColors = remember(hud, themeText) {
        if (hud == null) null else IntArray(16) { index -> AnsiHudColorTable.color(index, hud.tokens, themeText).toArgb() }
    }
    val view = remember { TerminalView(context) }
    var ctrlLatched by remember { mutableStateOf(false) }
    var altLatched by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    DisposableEffect(view) {
        view.onLatchesChanged = { ctrl, alt ->
            ctrlLatched = ctrl
            altLatched = alt
        }
        onDispose {
            view.onLatchesChanged = null
            view.unbind()
        }
    }
    AndroidView(
        factory = { view },
        modifier = modifier.fillMaxSize(),
        update = { bound ->
            driver.context = context
            driver.onZoom = onZoom
            driver.onNotice = { text -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
            bound.setBasicColors(basicColors)
            bound.bind(driver, foreground, background, fontSize.value)
        },
    )

    TerminalExtraKeysRow(
        ctrlLatched = ctrlLatched,
        altLatched = altLatched,
        onCtrlToggle = { view.toggleCtrlLatch() },
        onAltToggle = { view.toggleAltLatch() },
        onKey = { key -> driver.sendKey(key) },
        onPaste = { text -> driver.paste(text) },
        clipboardText = { clipboard.getText()?.text.orEmpty() },
        onSplash = { driver.playSplash() },
        onCopyScreen = {
            val text = synchronized(driver.emulator) {
                driver.emulator.screenLines().joinToString("\n") { it.plainText() }
            }
            if (text.isNotBlank()) clipboard.setText(AnnotatedString(text))
        },
    )
}

/** 终端配色：深渊蓝黑底 + 柔白前景（不跟随浅色主题）。 */
internal const val TERMINAL_FOREGROUND_INT: Int = 0xFFE6EDF3.toInt()
internal const val TERMINAL_BACKGROUND_INT: Int = 0xFF0B0F19.toInt()

/** 一行的可读文本（跳过宽字符的续格；行尾空白裁掉）。 */
internal fun TerminalEmulator.Line.plainText(): String {
    val builder = StringBuilder()
    for (code in codes) {
        if (code != TerminalEmulator.WIDE_CONTINUATION && code != TerminalEmulator.SPACE) builder.appendCodePoint(code)
        else if (code == TerminalEmulator.SPACE) builder.append(' ')
    }
    return builder.toString().trimEnd()
}

/** 附加按键栏：ESC / Tab / Ctrl / Alt 锁存 / 方向 / 翻页 / Ctrl-C / Ctrl-D / 粘贴 / 动画 / 复制屏。 */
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
