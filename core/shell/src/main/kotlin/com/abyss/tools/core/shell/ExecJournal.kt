package com.abyss.tools.core.shell

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * 执行流水（输出小窗的数据源）。
 *
 * 为什么需要：功能页经 [ShellGateway] 执行的命令此前只有各页自己的结果条，
 * 通道层失败（Shizuku 未运行 / 未授权）或命令失败时，用户往往只看到「没有反应」。
 * 这里在**真实执行通道**上记录每一次执行：命令、逐行输出、退出码与失败原因，
 * 应用外壳据此展示统一的输出小窗 —— 任何用到 Shizuku 的功能都有可见的输出。
 *
 * 纪律：
 *  - 只观测、不改变执行语义：监听方异常一律吞掉，绝不回灌执行通道；
 *  - 只驻留内存、不落盘：命令与输出不写任何日志文件（终端输入明文不入日志的
 *    纪律同样适用于这里）；
 *  - 有界：每次执行最多逐行扇出 [MAX_LINES_PER_RUN] 行、单行最多 [MAX_LINE_CHARS]
 *    字符，超限如实上报 [ExecEvent.Finished.linesDropped]，绝不被大输出拖垮。
 */
sealed interface ExecEvent {
    val runId: Long

    /** 开始执行（命令即将下发）。 */
    data class Started(override val runId: Long, val command: String, val atEpochMs: Long) : ExecEvent

    /** 一行输出（stdout / stderr 分流；未以换行结尾的最后一行在结束时补发）。 */
    data class Line(override val runId: Long, val stream: ExecStream, val text: String) : ExecEvent

    /**
     * 执行结束。[exitCode] 非空 = 进程已退出；[error] 非空 = 通道层失败，命令没有执行。
     * [reason] 是给人看的失败原因（成功为 null）。
     */
    data class Finished(
        override val runId: Long,
        val exitCode: Int?,
        val error: String?,
        val issue: ExecChannelIssue?,
        val reason: String?,
        val timedOut: Boolean,
        val truncated: Boolean,
        val streamAbandoned: Boolean,
        val elapsedMs: Long,
        /** 流水行数超过上限：之后的行没有逐行扇出（输出小窗如实提示）。 */
        val linesDropped: Boolean,
    ) : ExecEvent
}

/** 输出流分流。 */
enum class ExecStream { STDOUT, STDERR }

/** 通道层失败的原因归类（输出小窗据此给出「启动 / 授权」等修复动作）。 */
enum class ExecChannelIssue {
    /** Shizuku 未运行（未安装或未启动）。 */
    NOT_RUNNING,

    /** Shizuku 已运行，但本应用未获授权。 */
    NOT_AUTHORIZED,

    /** 服务刚断开，或两条特权通道（归墟 / Shizuku）都未就绪。 */
    UNAVAILABLE,

    /** 其它通道层异常。 */
    OTHER,
}

/**
 * 把执行终态翻译成人话失败原因；成功返回 null。
 *
 * 纯函数、零依赖：输出小窗与功能页共用同一套口径，不各自解释退出码。
 *
 * @param stderrTail stderr 的最后一个非空行（没有则为 null）。
 */
fun execFailureReason(
    error: String?,
    timedOut: Boolean,
    streamAbandoned: Boolean,
    exitCode: Int?,
    stderrTail: String?,
): String? {
    if (error != null) return error
    if (timedOut) return "执行超时：命令未在限定时间内结束，已被终止"
    if (streamAbandoned) return "输出不完整：进程已结束，但输出流没有读完"
    val code = exitCode ?: return "执行失败：没有拿到退出码"
    if (code == 0) return null
    val hint = when (code) {
        127 -> "，系统找不到这条命令"
        126 -> "，命令没有执行权限"
        else -> ""
    }
    val tail = stderrTail?.takeIf { it.isNotBlank() }
    return if (tail == null) {
        "执行失败（退出码 $code$hint）"
    } else {
        "执行失败（退出码 $code$hint）：$tail"
    }
}

/** 取文本的最后一个非空行（裁掉首尾空白；没有则为 null）。 */
fun lastNonBlankLine(text: String?): String? {
    if (text == null) return null
    var last: String? = null
    text.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.isNotEmpty()) last = trimmed
    }
    return last
}

/**
 * 执行流水的进程级登记处（手动 DI 语义同 [SessionLogHub]）。
 * 由真实执行通道调用，应用外壳挂监听；没有监听时零开销（不切行、不分配事件）。
 */
object ExecJournal {

    /** 每次执行最多逐行扇出的行数（超限只计数，结束时报 linesDropped）。 */
    const val MAX_LINES_PER_RUN: Int = 800

    /** 单行最多保留的字符数（超长行截断显示）。 */
    const val MAX_LINE_CHARS: Int = 2_000

    private val listeners = CopyOnWriteArrayList<(ExecEvent) -> Unit>()
    private val sequence = AtomicLong(0)
    private val lineCounts = ConcurrentHashMap<Long, Int>()

    /** 当前监听数（装配与自测可观测）。 */
    val listenerCount: Int get() = listeners.size

    fun addListener(listener: (ExecEvent) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (ExecEvent) -> Unit) {
        listeners.remove(listener)
    }

    /** 开始一次执行，返回本次执行的编号。 */
    fun start(command: String): Long {
        val runId = sequence.incrementAndGet()
        lineCounts[runId] = 0
        emit(ExecEvent.Started(runId, command, System.currentTimeMillis()))
        return runId
    }

    /** 扇出一行输出（超出 [MAX_LINES_PER_RUN] 的行只计数，不再扇出）。 */
    fun line(runId: Long, stream: ExecStream, text: String) {
        if (text.isEmpty()) return
        // 只在这次执行仍在进行时计数；已结束的执行迟到的行不再扇出
        val count = lineCounts.compute(runId) { _, current ->
            if (current == null) null else current + 1
        } ?: return
        if (count > MAX_LINES_PER_RUN) return
        val shown = if (text.length > MAX_LINE_CHARS) text.take(MAX_LINE_CHARS) else text
        emit(ExecEvent.Line(runId, stream, shown))
    }

    /** 命令执行完毕（进程已退出）。 */
    fun finish(runId: Long, result: ShellResult, elapsedMs: Long) {
        finish(
            runId = runId,
            exitCode = result.exitCode,
            error = null,
            issue = null,
            timedOut = result.timedOut,
            truncated = result.truncated,
            streamAbandoned = result.streamAbandoned,
            stderrTail = lastNonBlankLine(result.stderr),
            elapsedMs = elapsedMs,
        )
    }

    /** 命令没有执行：通道层失败。 */
    fun fail(runId: Long, error: Throwable, issue: ExecChannelIssue, elapsedMs: Long) {
        val message = error.message ?: error.javaClass.simpleName
        finish(
            runId = runId,
            exitCode = null,
            error = message,
            issue = issue,
            timedOut = false,
            truncated = false,
            streamAbandoned = false,
            stderrTail = null,
            elapsedMs = elapsedMs,
        )
    }

    /**
     * 通道在更外层就拒绝了命令（例如归墟门面取权失败，命令没有到达执行通道）：
     * 记为一次「开始即结束」的执行，输出小窗同样给出原因与修复动作。
     */
    fun reportChannelFailure(command: String, error: String, issue: ExecChannelIssue) {
        if (listeners.isEmpty()) return
        val runId = sequence.incrementAndGet()
        emit(ExecEvent.Started(runId, command, System.currentTimeMillis()))
        emit(
            ExecEvent.Finished(
                runId = runId,
                exitCode = null,
                error = error,
                issue = issue,
                reason = error,
                timedOut = false,
                truncated = false,
                streamAbandoned = false,
                elapsedMs = 0,
                linesDropped = false,
            ),
        )
    }

    private fun finish(
        runId: Long,
        exitCode: Int?,
        error: String?,
        issue: ExecChannelIssue?,
        timedOut: Boolean,
        truncated: Boolean,
        streamAbandoned: Boolean,
        stderrTail: String?,
        elapsedMs: Long,
    ) {
        val emitted = lineCounts.remove(runId) ?: 0
        if (listeners.isEmpty()) return
        emit(
            ExecEvent.Finished(
                runId = runId,
                exitCode = exitCode,
                error = error,
                issue = issue,
                reason = execFailureReason(error, timedOut, streamAbandoned, exitCode, stderrTail),
                timedOut = timedOut,
                truncated = truncated,
                streamAbandoned = streamAbandoned,
                elapsedMs = elapsedMs,
                linesDropped = emitted > MAX_LINES_PER_RUN,
            ),
        )
    }

    private fun emit(event: ExecEvent) {
        listeners.forEach { listener ->
            try {
                listener(event)
            } catch (_: Exception) {
                // 监听方出错不回灌执行通道：这一条事件丢弃，执行照常
            }
        }
    }
}

/**
 * 把字节流切成整行（纯 JVM）。
 *
 * 只在换行处解码：跨读取块的多字节字符不会被切成乱码；超过 [maxLineBytes] 的
 * 超长行分段扇出，单行不会无界占用内存。
 */
internal class LineSplitter(
    private val maxLineBytes: Int = DEFAULT_MAX_LINE_BYTES,
    private val onLine: (String) -> Unit,
) {
    private var pending = ByteArray(minOf(maxLineBytes, 8 * 1024))
    private var size = 0

    /** 喂入一段字节（只含被保留的部分；被截断丢弃的部分不喂）。 */
    fun onBytes(chunk: ByteArray, offset: Int, length: Int) {
        var start = offset
        val end = offset + length
        var index = offset
        while (index < end) {
            if (chunk[index] == NEWLINE) {
                append(chunk, start, index - start)
                flush()
                start = index + 1
            }
            index++
        }
        append(chunk, start, end - start)
    }

    /** 流结束：把没有以换行结尾的最后一行补发一次。 */
    fun flush() {
        if (size == 0) return
        val text = decode(pending, 0, size)
        size = 0
        onLine(text)
    }

    private fun append(chunk: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        if (size + length > maxLineBytes) {
            flush()
            var cursor = offset
            var remaining = length
            // 超长行：按上限连续分段扇出，不丢字节、也不把整段攒进内存
            while (remaining >= maxLineBytes) {
                onLine(decode(chunk, cursor, maxLineBytes))
                cursor += maxLineBytes
                remaining -= maxLineBytes
            }
            if (remaining == 0) return
            append(chunk, cursor, remaining)
            return
        }
        if (pending.size < size + length) {
            pending = pending.copyOf(size + length)
        }
        System.arraycopy(chunk, offset, pending, size, length)
        size += length
    }

    private fun decode(bytes: ByteArray, offset: Int, length: Int): String {
        val text = String(bytes, offset, length, Charsets.UTF_8)
        return if (text.endsWith("\r")) text.dropLast(1) else text
    }

    private companion object {
        val NEWLINE: Byte = '\n'.code.toByte()
        const val DEFAULT_MAX_LINE_BYTES = 8 * 1024
    }
}
