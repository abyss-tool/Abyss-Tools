package com.abyss.tools.feature.terminal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import com.abyss.tools.core.designsystem.component.StatusChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abyss.tools.core.designsystem.component.ChipTone
import com.abyss.tools.core.linuxruntime.LinuxShell
import com.abyss.tools.core.linuxruntime.LinuxTerminalBackend
import com.abyss.tools.core.linuxruntime.LinuxUnavailableException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * 每批新输出经按帧合并的变更回调通知原生终端视图重绘。
 */
internal class LinuxPtyDriver(
    val shell: LinuxShell,
    initialCols: Int,
    initialRows: Int,
    private val scope: CoroutineScope,
    private val onEof: (String) -> Unit,
) : TerminalViewHost {
    override val emulator = TerminalEmulator(initialCols, initialRows, maxScrollback = MAX_SCROLLBACK_LINES)

    /**
     * 网格变更回调：按帧合并 —— 输出再快，主线程每个消息循环最多派发一次，
     * 终端视图随之最多重绘一次（此前每读到一块字节就触发一次 Compose 重组与整屏重绘）。
     */
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val framePosted = java.util.concurrent.atomic.AtomicBoolean(false)
    private val frameRunnable = Runnable {
        framePosted.set(false)
        listeners.forEach { it() }
    }

    /** 双指缩放：回调 +1 放大一档 / -1 缩小一档。 */
    var onZoom: ((Int) -> Unit)? = null

    /** 需要提示用户的一句话（长按复制等）。 */
    var onNotice: ((String) -> Unit)? = null

    /** 读取剪贴板服务用的上下文（由界面层绑定视图时设置）。 */
    var context: Context? = null

    private val input = FileInputStream(shell.fd.fileDescriptor)
    private val output = FileOutputStream(shell.fd.fileDescriptor)
    private val utf8 = Utf8Chunker()

    /** 启动动画：播放期间的输出暂存在 [held]，落幕后按原顺序放出（见 [emit]）。 */
    private val splashLock = Any()
    private val held = StringBuilder()
    private var splashHolding = false
    private var splashCols = 0
    private var splashRows = 0

    /** 启动动画正在播放。 */
    @Volatile
    override var splashPlaying: Boolean = false
        private set

    @Volatile
    private var closed = false

    init {
        // 程序对终端的查询（光标位置 / 设备属性 / 窗口尺寸）由模拟器给出应答，这里写回 PTY
        emulator.onResponse = { text -> send(text) }
        scope.launch(Dispatchers.IO) {
            try {
                val buffer = ByteArray(READ_CHUNK_BYTES)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    val text = utf8.push(buffer, count)
                    if (text.isNotEmpty()) emit(text)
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
        notifyChanged()
    }

    private fun notifyChanged() {
        if (framePosted.compareAndSet(false, true)) mainHandler.post(frameRunnable)
    }

    // ── TerminalViewHost（原生终端视图的宿主）────────────────────────

    override fun addTerminalListener(listener: () -> Unit) {
        listeners += listener
    }

    override fun removeTerminalListener(listener: () -> Unit) {
        listeners -= listener
    }

    override fun resizeTerminal(cols: Int, rows: Int) {
        resize(cols, rows)
    }

    override fun sendText(text: String) {
        sendInput(text)
    }

    override fun sendKey(sequence: String) {
        sendKeyRaw(sequence)
    }

    override fun paste(text: String) {
        pasteRaw(text)
    }

    override fun onFontScale(factor: Float) {
        onZoom?.invoke(if (factor > 1f) 1 else -1)
    }

    override fun onLineCopied(text: String) {
        val manager = context?.getSystemService(ClipboardManager::class.java) ?: return
        manager.setPrimaryClip(ClipData.newPlainText("terminal", text))
        onNotice?.invoke("已复制本行")
    }

    /** 终端输出唯一入口：启动动画播放期间先暂存（否则提示符会插进画面中间），落幕后按原顺序放出。 */
    private fun emit(text: String) {
        val pass = synchronized(splashLock) {
            when {
                !splashHolding -> true
                // 暂存超过上限：立即停止暂存，宁可画面被打断也不吃内存
                held.length + text.length > HELD_LIMIT_CHARS -> {
                    splashHolding = false
                    true
                }
                else -> {
                    held.append(text)
                    false
                }
            }
        }
        if (pass) append(text)
    }

    /**
     * 播放启动动画（深渊龙卷 → 静态 ABYSS 字标 + Linux 企鹅）。
     * 帧的写入与「是否仍在播放」都在 [splashLock] 内判断，[skipSplash] / [finishSplash] 走同一把锁，
     * 所以跳过之后不会再有迟到的帧盖到静态标志上。
     */
    fun playSplash() {
        if (closed || splashPlaying) return
        val layout = TerminalSplash.Layout(emulator.cols, emulator.rows)
        if (!TerminalSplash.fits(layout.cols, layout.rows)) return
        synchronized(splashLock) {
            held.setLength(0)
            splashHolding = true
        }
        splashPlaying = true
        synchronized(emulator) {
            splashCols = emulator.cols
            splashRows = emulator.rows
            emulator.feed(TerminalSplash.begin(layout, emulator.cursorRow, emulator.rows))
        }
        notifyChanged()
        scope.launch(Dispatchers.Default) { runSplash() }
    }

    private suspend fun runSplash() {
        var index = 0
        while (index < TerminalSplash.FRAME_COUNT) {
            var resized = false
            synchronized(splashLock) {
                if (!splashHolding) return
                synchronized(emulator) {
                    // 网格行列变了（开场时界面刚算出真实尺寸，或播放途中旋转 / 改字号）：原地重画会错位，
                    // 清屏后把动画区挪到屏幕顶部；刚开始播的从头重放，已播大半的直接落幕
                    if (emulator.cols != splashCols || emulator.rows != splashRows) {
                        emulator.feed("${TerminalSplash.ESC}[H${TerminalSplash.ESC}[2J${TerminalSplash.ESC}7")
                        splashCols = emulator.cols
                        splashRows = emulator.rows
                        if (index < SPLASH_RESIZE_RESTART_FRAMES) index = -1 else resized = true
                    } else {
                        val layout = TerminalSplash.Layout(emulator.cols, emulator.rows)
                        emulator.feed(TerminalSplash.restore() + TerminalSplash.frame(layout, index))
                    }
                }
            }
            if (resized) break
            notifyChanged()
            index++
            delay(TerminalSplash.FRAME_INTERVAL_MS)
        }
        finishSplash()
    }

    /** 立即结束启动动画（点按画面 / 按键时触发）；没在播放时什么也不做。 */
    override fun skipSplash() {
        synchronized(splashLock) { if (!splashHolding) return }
        finishSplash()
    }

    /** 落幕：写下静态标志，再按原顺序放出动画期间暂存的输出。 */
    private fun finishSplash() {
        val buffered = synchronized(splashLock) {
            if (!splashHolding) return
            splashHolding = false
            synchronized(emulator) {
                val layout = TerminalSplash.Layout(emulator.cols, emulator.rows)
                if (TerminalSplash.fits(layout.cols, layout.rows)) {
                    emulator.feed(TerminalSplash.end(layout, SPLASH_SUBTITLE) + TerminalSplash.newline())
                }
            }
            val text = held.toString()
            held.setLength(0)
            text
        }
        splashPlaying = false
        append(buffered)
    }

    fun send(text: String): Boolean = write(text.toByteArray(Charsets.UTF_8))

    /** 写入一段按键序列（方向键 / Ctrl 组合 / 功能键等）：原样发送，不经软键盘输入的清理。 */
    fun sendKeyRaw(sequence: String): Boolean {
        if (splashPlaying) skipSplash()
        return send(sequence)
    }

    /** 软键盘输入：去掉会让 PTY 误判为控制序列的 ESC 后发送。 */
    fun sendInput(text: String): Boolean {
        if (splashPlaying) skipSplash()
        return send(TerminalInput.sanitized(text))
    }

    /** 粘贴：换行统一成回车；shell 开启括号粘贴模式时整段包裹，避免编辑器把粘贴内容当击键执行。 */
    fun pasteRaw(text: String): Boolean {
        if (splashPlaying) skipSplash()
        val clean = text.trimEnd('\n')
        if (clean.isEmpty()) return true
        val wrapped = synchronized(emulator) { TerminalInput.paste(emulator, clean) }
        return send(wrapped)
    }

    fun sendControl(code: Int): Boolean = write(byteArrayOf(code.toByte()))

    fun resize(cols: Int, rows: Int): Boolean {
        synchronized(emulator) { emulator.resize(cols, rows) }
        notifyChanged()
        return shell.resize(cols, rows)
    }

    private fun write(bytes: ByteArray): Boolean = runCatching {
        output.write(bytes)
        output.flush()
        true
    }.getOrDefault(false)

    fun close() {
        closed = true
        // 动画随之作废：暂存的输出不再放出，动画协程下一轮检查后自行退出
        synchronized(splashLock) {
            splashHolding = false
            held.setLength(0)
        }
        splashPlaying = false
        runCatching { output.close() }
        shell.close()
    }

    companion object {
        const val READ_CHUNK_BYTES = 4096

        /** 回滚历史行数上限（此前 500 行，稍长的输出就翻不回去）。 */
        const val MAX_SCROLLBACK_LINES = 2000

        /** 启动动画落幕后静态标志下方的一行说明。 */
        const val SPLASH_SUBTITLE = "Linux 环境 · 终端已就绪"

        /** 启动动画期间最多暂存的输出量（字符）；超过即停止暂存、直接写出。 */
        const val HELD_LIMIT_CHARS = 256 * 1024

        /** 启动动画开始后的前几帧内遇到尺寸变化视为「尺寸刚定下来」，从头重放而不是直接落幕。 */
        const val SPLASH_RESIZE_RESTART_FRAMES = 6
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

    /** 启动动画每次打开页面只播一次（重连 / 重试不重复）。 */
    private var splashPlayed = false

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
                    if (!splashPlayed) {
                        splashPlayed = true
                        opened.playSplash()
                    }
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
