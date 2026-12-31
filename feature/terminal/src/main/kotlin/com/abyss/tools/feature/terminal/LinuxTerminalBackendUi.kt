package com.abyss.tools.feature.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import com.abyss.tools.core.designsystem.component.StatusChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.linuxruntime.LinuxShell
import com.abyss.tools.core.linuxruntime.LinuxTerminalBackend
import com.abyss.tools.core.linuxruntime.LinuxUnavailableException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/** 当前生效的终端后端：Linux 环境的交互式 shell，或原有的内置单命令 Shell。 */
internal enum class TerminalBackend { LINUX, LOCAL }

/**
 * PTY 字节流 → 终端网格的驱动。
 *
 * 读线程把主端描述符的原始字节按 UTF-8 **增量解码**（多字节字符跨读取边界时留到下一次拼接，
 * 此前按 4KB 切片直接解码会出现乱码）后喂给 [emulator]（完整的 VT100 / xterm 子集：光标、擦除、
 * 滚动区、备用屏幕、256 色、括号粘贴、应用方向键），界面层只消费网格快照。
 *
 * 此前把字节流按 `\n` / `\r` 切成「行」追加到列表：bash 的 `\r\n`、进度条用 `\r` 原地刷新、
 * 光标序列全被拆碎，vim / htop / less 这类全屏程序根本无法使用。
 *
 * 线程纪律：[emulator] 的写入（读线程）与快照（界面线程）都在 `synchronized(emulator)` 内进行；
 * 每批新输出让 [revision] +1，界面据此决定重绘。
 */
internal class LinuxPtyDriver(
    val shell: LinuxShell,
    initialCols: Int,
    initialRows: Int,
    scope: CoroutineScope,
    private val onEof: (String) -> Unit,
) {
    val emulator = TerminalEmulator(initialCols, initialRows)

    /** 网格内容代数（Compose 快照状态）：变化即触发重绘。 */
    val revision = mutableLongStateOf(0L)

    private val input = FileInputStream(shell.fd.fileDescriptor)
    private val output = FileOutputStream(shell.fd.fileDescriptor)
    private val utf8 = Utf8Chunker()

    init {
        scope.launch(Dispatchers.IO) {
            try {
                val buffer = ByteArray(READ_CHUNK_BYTES)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    val text = utf8.push(buffer, count)
                    if (text.isNotEmpty()) append(text)
                }
            } catch (_: IOException) {
                // 描述符已关闭：属于正常退出路径
            } finally {
                runCatching { shell.close() }
                onEof("Linux 会话已结束")
            }
        }
    }

    private fun append(text: String) {
        synchronized(emulator) { emulator.feed(text) }
        revision.longValue += 1L
    }

    fun send(text: String): Boolean = write(text.toByteArray(Charsets.UTF_8))

    /** 写入一段按键序列（方向键 / Ctrl 组合 / 功能键等）：原样发送，不经软键盘输入的清理。 */
    fun sendKey(sequence: String): Boolean = send(sequence)

    /** 软键盘输入：去掉会让 PTY 误判为控制序列的 ESC 后发送。 */
    fun sendInput(text: String): Boolean = send(TerminalInput.sanitized(text))

    /** 粘贴：换行统一成回车；shell 开启括号粘贴模式时整段包裹，避免编辑器把粘贴内容当击键执行。 */
    fun paste(text: String): Boolean {
        val clean = text.trimEnd('\n')
        if (clean.isEmpty()) return true
        val wrapped = synchronized(emulator) { TerminalInput.paste(emulator, clean) }
        return send(wrapped)
    }

    fun sendControl(code: Int): Boolean = write(byteArrayOf(code.toByte()))

    fun resize(cols: Int, rows: Int): Boolean {
        synchronized(emulator) { emulator.resize(cols, rows) }
        revision.longValue += 1L
        return shell.resize(cols, rows)
    }

    private fun write(bytes: ByteArray): Boolean = runCatching {
        output.write(bytes)
        output.flush()
        true
    }.getOrDefault(false)

    fun close() {
        runCatching { output.close() }
        shell.close()
    }

    companion object {
        const val READ_CHUNK_BYTES = 4096
    }
}

/**
 * UTF-8 分块解码：PTY 读线程按 4KB 切片读取，多字节字符可能被切断；
 * 末尾不完整的字节序列留到下一次拼接后再解码（与 abyss-plugin-linux 面板同款实现）。
 */
internal class Utf8Chunker {
    private var pending = ByteArray(0)

    fun push(chunk: ByteArray, count: Int): String {
        val buffer = ByteArray(pending.size + count)
        pending.copyInto(buffer)
        chunk.copyInto(buffer, pending.size, 0, count)
        val hold = incompleteTail(buffer)
        val text = String(buffer, 0, buffer.size - hold, Charsets.UTF_8)
        pending = if (hold > 0) buffer.copyOfRange(buffer.size - hold, buffer.size) else ByteArray(0)
        return text
    }

    /** 返回末尾不完整 UTF-8 序列的字节数（0 = 完整）。 */
    private fun incompleteTail(buffer: ByteArray): Int {
        var index = buffer.size - 1
        var continuations = 0
        while (index >= 0 && buffer[index].toInt() and 0xC0 == 0x80) {
            continuations++
            index--
            if (continuations >= 3) return 0
        }
        if (index < 0) return if (continuations == 0) 0 else continuations
        val lead = buffer[index].toInt() and 0xFF
        val expected = when {
            lead and 0xE0 == 0xC0 -> 1
            lead and 0xF0 == 0xE0 -> 2
            lead and 0xF8 == 0xF0 -> 3
            else -> 0
        }
        return if (expected > continuations) continuations + 1 else 0
    }
}

/**
 * 终端的 Linux 后端控制器：打开一条 PTY 会话，失败时如实报告原因并回退内置 Shell。
 * 会话结束（EOF）后允许再次尝试连接。
 */
internal class LinuxTerminalController(private val backend: LinuxTerminalBackend?) {

    @Volatile private var driver: LinuxPtyDriver? = null
    @Volatile private var opening = false

    /** 最近一次打开失败的原因（人话）；打开成功或重试时清空。 */
    @Volatile var lastError: String? = null
        private set

    suspend fun ensure(
        scope: CoroutineScope,
        cols: Int,
        rows: Int,
        onState: (TerminalBackend, String, String) -> Unit,
    ) {
        if (backend == null || driver != null || opening) return
        opening = true
        try {
            onState(TerminalBackend.LINUX, "正在连接 Linux 环境", backend.status.value.hostType)
            backend.openShell(cols, rows).fold(
                onSuccess = { shell ->
                    val opened = LinuxPtyDriver(shell, cols, rows, scope) { reason ->
                        driver = null
                        onState(TerminalBackend.LOCAL, reason, backend.status.value.hostType)
                    }
                    driver = opened
                    lastError = null
                    onState(TerminalBackend.LINUX, "已连接 Linux 会话", backend.status.value.hostType)
                },
                onFailure = { error ->
                    val reason = (error as? LinuxUnavailableException)?.reason
                        ?: (error.message ?: "Linux 环境不可用")
                    lastError = reason
                    onState(TerminalBackend.LOCAL, reason, backend.status.value.hostType)
                },
            )
        } finally {
            opening = false
        }
    }

    /** 当前会话的网格驱动（无会话时为 null）。 */
    fun current(): LinuxPtyDriver? = driver

    /** 向当前 Linux 会话写入一行输入（带回车）；无会话时返回 false，由调用方走本地通道。 */
    fun send(text: String): Boolean = driver?.send(text) ?: false

    /** 窗口尺寸变化：转发到 resizePty（TIOCSWINSZ → SIGWINCH）并同步网格，无会话时静默。 */
    fun resize(cols: Int, rows: Int) {
        driver?.resize(cols, rows)
    }

    fun close() {
        driver?.close()
        driver = null
    }
}

/** 一行式后端状态：连接中 / 已连接 / 回退内置 Shell（原因）+ 退出会话。 */
@Composable
internal fun LinuxBackendBanner(
    backend: TerminalBackend,
    reason: String,
    hostType: String,
    onRetry: (() -> Unit)?,
    onExit: (() -> Unit)?,
) {
    val (text, tone) = when (backend) {
        TerminalBackend.LINUX -> "Linux · $hostType" to ChipTone.OK
        TerminalBackend.LOCAL -> "内置 Shell · $reason" to ChipTone.WARN
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusChip(text = text, tone = tone, modifier = Modifier.weight(1f))
        if (backend == TerminalBackend.LINUX && onExit != null) {
            TextButton(onClick = onExit) { Text("退出会话") }
        }
        if (backend == TerminalBackend.LOCAL && onRetry != null) {
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}
