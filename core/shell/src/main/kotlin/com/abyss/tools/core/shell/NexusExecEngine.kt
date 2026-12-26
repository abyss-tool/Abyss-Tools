package com.abyss.tools.core.shell

import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.min

/** 一次归墟执行的结果（守护进程侧采集，经 AIDL 回传宿主）。 */
data class NexusExecOutcome(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val truncated: Boolean,
    val timedOut: Boolean,
    val streamAbandoned: Boolean,
)

/** 归墟执行通道繁忙（同时执行的命令数已到上限）；命令没有执行。 */
class NexusExecBusyException(message: String) : IllegalStateException(message)

/**
 * 归墟执行通道的参数护栏（守护进程侧同样校验，不信任调用方传参）。
 * 全部是纯函数，零 Android 依赖，可单测。
 */
object NexusExecGuard {

    const val MAX_COMMAND_CHARS: Int = 64 * 1024

    const val MIN_TIMEOUT_MS: Long = 1_000L

    const val MAX_TIMEOUT_MS: Long = 600_000L

    const val MAX_STREAM_BYTES: Int = 1024 * 1024

    /** 单次 Binder 往返回传的字符数上限（Binder 事务有 1MB 共享缓冲，超长输出分片回传）。 */
    const val CHUNK_CHARS: Int = 32 * 1024

    /** 读取线程在进程退出后的最长收尾等待；超过即放弃该流（输出不完整，如实标注）。 */
    const val STREAM_JOIN_MS: Long = 2_000L

    const val STREAM_STDOUT: Int = 1
    const val STREAM_STDERR: Int = 2

    /** 返回 null = 合法；否则是人话原因。 */
    fun violation(command: String, timeoutMs: Long, maxStreamBytes: Int): String? {
        if (command.isBlank()) return "命令为空"
        if (command.length > MAX_COMMAND_CHARS) return "命令过长（上限 $MAX_COMMAND_CHARS 字符）"
        if (command.indexOf('\u0000') >= 0) return "命令含有 NUL 字符"
        if (timeoutMs < MIN_TIMEOUT_MS || timeoutMs > MAX_TIMEOUT_MS) {
            return "超时须在 ${MIN_TIMEOUT_MS / 1_000} 秒到 ${MAX_TIMEOUT_MS / 60_000} 分钟之间"
        }
        if (maxStreamBytes < 1 || maxStreamBytes > MAX_STREAM_BYTES) return "输出上限须在 1 字节到 1MB 之间"
        return null
    }

    /** 把已有开头与总长度对齐：开头已不短于总长度时按总长度截齐（防止对端自报不一致）。 */
    fun headLength(head: String, totalLength: Int): Int = min(head.length, totalLength.coerceAtLeast(0))

    /**
     * 把命令包进带看门狗的壳脚本。
     *
     * 为什么在 shell 里做：Java 侧拿不到子进程树（Android 的 `Process` 没有
     * `toHandle()`），只杀 sh 会留下子进程占着输出管道。壳脚本到点后按 `/proc`
     * 找出作业的全部后代逐个杀掉再杀作业本身；看门狗自己的标准输入输出全部
     * 重定向，不占用输出管道；命令结束后看门狗随即被杀，不留悬挂的 sleep。
     * 退出码原样透传（被强杀时是 128 + 信号）。
     */
    fun wrap(command: String, timeoutMs: Long): String {
        val seconds = (timeoutMs + 999) / 1_000
        return buildString {
            appendLine("nexus_descendants() {")
            appendLine("  for nexus_dir in /proc/[0-9]*; do")
            appendLine("    while read -r nexus_key nexus_value; do")
            appendLine("      if [ \"\$nexus_key\" = PPid: ] && [ \"\$nexus_value\" = \"\$1\" ]; then")
            appendLine("        nexus_child=\${nexus_dir#/proc/}")
            appendLine("        nexus_descendants \"\$nexus_child\"")
            appendLine("        echo \"\$nexus_child\"")
            appendLine("        break")
            appendLine("      fi")
            appendLine("    done < \"\$nexus_dir/status\" 2>/dev/null")
            appendLine("  done")
            appendLine("}")
            appendLine("nexus_kill_tree() {")
            appendLine("  for nexus_pid in \$(nexus_descendants \"\$1\"); do kill -9 \"\$nexus_pid\" 2>/dev/null; done")
            appendLine("  kill -9 \"\$1\" 2>/dev/null")
            appendLine("}")
            appendLine("(")
            appendLine(command)
            appendLine(") &")
            appendLine("nexus_job=\$!")
            appendLine("( sleep $seconds; nexus_kill_tree \"\$nexus_job\" ) >/dev/null 2>&1 </dev/null &")
            appendLine("nexus_watchdog=\$!")
            appendLine("nexus_rc=0")
            appendLine("wait \"\$nexus_job\"")
            appendLine("nexus_rc=\$?")
            appendLine("kill \"\$nexus_watchdog\" 2>/dev/null")
            appendLine("exit \"\$nexus_rc\"")
        }
    }

    /** 按 [CHUNK_CHARS] 切一段；越界返回空串（调用方据此结束分片）。 */
    fun slice(text: String, offset: Int): String {
        if (offset < 0 || offset >= text.length) return ""
        return text.substring(offset, min(text.length, offset + CHUNK_CHARS))
    }
}

/**
 * 归墟守护进程侧的命令执行（`sh -c`），纯 JVM。
 *
 * 管道纪律与 Shizuku 通道（`ShizukuShellGateway.runWithGuards`）一致：
 *  - stdout / stderr 各起一条读取线程并发消费（顺序读会在大输出上管道死锁）；
 *  - 每条流按字节上限截断并继续排空（截断如实上报，排空防子进程写阻塞）；
 *  - 看门狗超时后强杀整棵进程树（壳脚本按 /proc 找后代逐个杀，只杀 sh 会留下
 *    子进程占着管道；Java 侧另有兜底强杀）；
 *  - 读取线程有界 join，放弃的流如实标注 `streamAbandoned`。
 *
 * 与 Android 无关：单测直接在 CI 的 JVM 上跑真实的 `sh`。
 */
class NexusExecEngine(
    private val maxConcurrent: Int = DEFAULT_MAX_CONCURRENT,
) {

    init {
        require(maxConcurrent > 0) { "maxConcurrent 必须为正数：$maxConcurrent" }
    }

    private val gate = Semaphore(maxConcurrent)

    /**
     * 执行一条命令。
     *
     * @throws IllegalArgumentException 参数不合法（命令没有执行）
     * @throws NexusExecBusyException 并发已满（命令没有执行）
     * @throws IllegalStateException 无法启动 shell（命令没有执行）
     */
    fun run(command: String, timeoutMs: Long, maxStreamBytes: Int): NexusExecOutcome {
        NexusExecGuard.violation(command, timeoutMs, maxStreamBytes)?.let { throw IllegalArgumentException(it) }
        if (!gate.tryAcquire()) {
            throw NexusExecBusyException("归墟执行通道繁忙（同时最多 $maxConcurrent 条命令），请稍后重试")
        }
        try {
            return runUnguarded(command, timeoutMs, maxStreamBytes)
        } finally {
            gate.release()
        }
    }

    private fun runUnguarded(command: String, timeoutMs: Long, maxStreamBytes: Int): NexusExecOutcome {
        val process = try {
            ProcessBuilder("sh", "-c", NexusExecGuard.wrap(command, timeoutMs)).start()
        } catch (e: IOException) {
            throw IllegalStateException("无法启动 shell：${e.message ?: e.javaClass.simpleName}")
        }
        val stdoutReader = StreamReader(process.inputStream, maxStreamBytes)
        val stderrReader = StreamReader(process.errorStream, maxStreamBytes)
        stdoutReader.start()
        stderrReader.start()

        val fired = AtomicBoolean(false)
        val watchdog = thread(isDaemon = true, name = "abyss-nexus-watchdog") {
            try {
                Thread.sleep(timeoutMs)
            } catch (e: InterruptedException) {
                return@thread
            }
            fired.set(true)
            killTree(process)
        }

        val startedAt = System.nanoTime()
        val exitCode = try {
            process.waitFor()
        } finally {
            watchdog.interrupt()
        }
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        val timedOut = fired.get() || elapsedMs >= timeoutMs

        val stdout = stdoutReader.await()
        val stderr = stderrReader.await()
        return NexusExecOutcome(
            exitCode = exitCode,
            stdout = stdout.text.text,
            stderr = stderr.text.text,
            truncated = stdout.text.truncated || stderr.text.truncated,
            timedOut = timedOut,
            streamAbandoned = stdout.abandoned || stderr.abandoned,
        )
    }

    /** 超时强杀的本体兜底：进程树由壳脚本里的看门狗负责，这里只保证包装壳一定退出。 */
    private fun killTree(process: Process) {
        runCatching { process.destroyForcibly() }
    }

    companion object {
        /** Binder 线程池有限，守护进程同时执行的命令数必须设上限。 */
        const val DEFAULT_MAX_CONCURRENT: Int = 4
    }
}

/** 单流读取线程（守护线程 + 有界 join 语义）。 */
private class StreamReader(
    private val input: InputStream,
    private val maxBytes: Int,
) : Thread("abyss-nexus-exec-reader") {

    private val latch = CountDownLatch(1)

    @Volatile
    var text: CappedText = CappedText("", true)
        private set

    @Volatile
    var abandoned: Boolean = false
        private set

    init {
        isDaemon = true
    }

    override fun run() {
        text = try {
            StreamGuards.readTextCapped(input, maxBytes)
        } catch (e: IOException) {
            // 读到一半失败：已读到的内容不可信，按「截断的空输出」如实上报
            CappedText("", true)
        }
        latch.countDown()
    }

    fun await(): StreamReader {
        if (!latch.await(NexusExecGuard.STREAM_JOIN_MS, TimeUnit.MILLISECONDS)) abandoned = true
        return this
    }
}

/**
 * 执行结果暂存（超长输出分片回传用）。
 *
 * 只留最近 [maxEntries] 条、存放 [ttlMs] 内有效；每条记录绑定签发它的调用方 uid，
 * 别的 uid 即使拿到记录号也读不到内容。
 */
class NexusExecStore(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { randomId() },
) {

    private class Entry(val ownerUid: Int, val outcome: NexusExecOutcome, val storedAt: Long)

    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, false)

    init {
        require(maxEntries > 0) { "maxEntries 必须为正数：$maxEntries" }
        require(ttlMs > 0) { "ttlMs 必须为正数：$ttlMs" }
    }

    /** 存入一次执行结果，返回记录号。 */
    @Synchronized
    fun put(ownerUid: Int, outcome: NexusExecOutcome): String {
        sweep()
        val id = newId()
        entries[id] = Entry(ownerUid, outcome, clock())
        while (entries.size > maxEntries) {
            entries.remove(entries.keys.first())
        }
        return id
    }

    /**
     * 读一段输出。
     *
     * @throws SecurityException 记录属于别的调用方
     * @throws IllegalArgumentException 流编号非法
     */
    @Synchronized
    fun read(execId: String, ownerUid: Int, stream: Int, offset: Int): String? {
        sweep()
        val entry = entries[execId] ?: return null
        if (entry.ownerUid != ownerUid) throw SecurityException("执行记录不属于调用方")
        val text = when (stream) {
            NexusExecGuard.STREAM_STDOUT -> entry.outcome.stdout
            NexusExecGuard.STREAM_STDERR -> entry.outcome.stderr
            else -> throw IllegalArgumentException("流编号非法：$stream")
        }
        if (offset < 0) throw IllegalArgumentException("起始位置非法：$offset")
        return NexusExecGuard.slice(text, offset)
    }

    /** 当前保留的记录数（诊断用）。 */
    @Synchronized
    fun size(): Int {
        sweep()
        return entries.size
    }

    private fun sweep() {
        val now = clock()
        entries.entries.removeAll { now - it.value.storedAt > ttlMs }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 8
        const val DEFAULT_TTL_MS: Long = 60_000L

        private val random = SecureRandom()

        /** 16 字节随机数的十六进制（32 位），不可猜测。 */
        fun randomId(): String {
            val bytes = ByteArray(16)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
