package com.abyss.tools.nexus

import android.os.IBinder
import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.NexusGrant
import com.abyss.tools.core.shell.ExecChannelIssue
import com.abyss.tools.core.shell.ExecJournal
import com.abyss.tools.core.shell.ExecStream
import com.abyss.tools.core.shell.ShellExecOptions
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 归墟执行通道不可用。
 *
 * @param commandStarted false = 命令还没有送达常驻服务（绑定 / 签发执行凭证 / 参数被拒），
 *    调用方可以安全地改走别的通道；true = 常驻服务已接收命令后通道才断开，
 *    命令可能已经执行，不得自动重跑。
 */
class NexusChannelException(
    message: String,
    cause: Throwable?,
    val commandStarted: Boolean,
) : IllegalStateException(message, cause)

/**
 * 经归墟常驻服务（`abyss_nexusd`）执行命令的 [ShellGateway]。
 *
 * 这是「脱离 Shizuku」的执行通道：命令在常驻服务进程里以 `sh -c` 运行，
 * 常驻服务由 Root 或 ADB（无线调试 / 电脑）拉起，与 Shizuku 是否安装无关。
 *
 * 放行链（与 [NexusShellAdapter] 的分工）：
 *  - 「能不能做」由门面经 `PrivilegeClient` 取权裁决（唯一取权入口不变）；
 *  - 「以什么身份跑」在这里：先向常驻服务出示调用方身份换一枚含 NEW_PROCESS 的
 *    执行凭证，再凭这枚凭证执行；常驻服务按 Binder 调用方 uid 与签发记录复核，
 *    任何一项不符都会在命令送达前拒绝。
 *
 * 超长输出：Binder 单次事务有上限，常驻服务只回传开头一段，其余部分经
 * `readExecOutput` 分片读回；记录丢失时如实标注截断，不假装读全。
 */
class NexusShellGateway(
    private val binder: () -> IBinder? = { NexusServiceManager.getService() },
    private val caller: () -> CallerIdentity,
    private val clock: () -> Long = System::currentTimeMillis,
) : ShellGateway {

    /** 一枚可复用的执行凭证：绑定签发它的 Binder（常驻服务重启即作废）。 */
    private data class CachedGrant(val binder: IBinder, val grant: NexusGrant)

    private val lock = Mutex()

    @Volatile
    private var cached: CachedGrant? = null

    /** 作废缓存的执行凭证（Binder 死亡时由宿主回调）。 */
    fun invalidate() {
        cached = null
    }

    override suspend fun exec(command: String): Result<ShellResult> =
        exec(command, ShellExecOptions.DEFAULT)

    override suspend fun exec(command: String, options: ShellExecOptions): Result<ShellResult> =
        withContext(Dispatchers.IO) {
            val startedAt = System.nanoTime()
            // 执行流水：经归墟通道的命令同样有开始 / 输出 / 结束记录（输出小窗）
            val runId = ExecJournal.start(command)
            try {
                val service = api()
                val grant = execGrant(service.first, service.second)
                val reply = runCatching {
                    service.second.exec(grant.toParcel(), command, options.timeoutMs, options.maxStreamBytes)
                }.getOrElse { error ->
                    // 常驻服务在命令送达前的拒绝（凭证 / 参数）会原样抛回；其余异常无法判断命令是否已开始
                    val rejected = error is SecurityException ||
                        error is IllegalArgumentException ||
                        error is IllegalStateException
                    throw NexusChannelException(
                        message = if (rejected) {
                            "归墟常驻服务拒绝了这条命令：${error.message ?: error.javaClass.simpleName}"
                        } else {
                            "归墟执行通道中断：${error.message ?: error.javaClass.simpleName}"
                        },
                        cause = error,
                        commandStarted = !rejected,
                    )
                } ?: throw NexusChannelException("归墟常驻服务没有返回执行结果", null, commandStarted = true)

                val stdout = fullText(service.second, reply.execId, ExecStream.STDOUT, reply.stdout, reply.stdoutLength)
                val stderr = fullText(service.second, reply.execId, ExecStream.STDERR, reply.stderr, reply.stderrLength)
                // 输出逐行扇出到执行流水（与 Shizuku 通道的输出小窗体验一致；超出行数上限由流水自行截停）
                publishLines(runId, ExecStream.STDOUT, stdout.text)
                publishLines(runId, ExecStream.STDERR, stderr.text)
                val result = ShellResult(
                    exitCode = reply.exitCode,
                    stdout = stdout.text,
                    stderr = stderr.text,
                    truncated = reply.truncated || !stdout.complete || !stderr.complete,
                    timedOut = reply.timedOut,
                    streamAbandoned = reply.streamAbandoned,
                )
                ExecJournal.finish(runId, result, elapsedMsSince(startedAt))
                Result.success(result)
            } catch (e: NexusChannelException) {
                ExecJournal.fail(runId, e, ExecChannelIssue.UNAVAILABLE, elapsedMsSince(startedAt))
                Result.failure(e)
            }
        }

    /** 取常驻服务的 Binder 代理；服务不在按「命令未开始」处理。 */
    private fun api(): Pair<IBinder, INexusRuntime> {
        val binder = runCatching { binder() }.getOrNull() // 理由：取不到 Binder 等价于通道不在（命令送达前被拒），由门面回落 Shizuku
            ?: throw NexusChannelException("未检测到 abyss_nexus 服务（归墟未启动或已退出）", null, commandStarted = false)
        return binder to INexusRuntime.Stub.asInterface(binder)
    }

    /** 执行凭证：同一枚 Binder 上有效期内的凭证直接复用，否则重新签发。 */
    private suspend fun execGrant(binder: IBinder, api: INexusRuntime): NexusGrant {
        reusable(binder)?.let { return it }
        return lock.withLock {
            reusable(binder)?.let { return it }
            val grant = runCatching {
                api.issueGrant(caller().toParcel(), EXEC_CAPABILITIES.toParcel())?.toGrant()
            }.getOrElse { error ->
                throw NexusChannelException(
                    "归墟签发执行凭证失败：${error.message ?: error.javaClass.simpleName}",
                    error,
                    commandStarted = false,
                )
            } ?: throw NexusChannelException("归墟签发执行凭证失败：返回为空或能力序号非法", null, commandStarted = false)
            cached = CachedGrant(binder, grant)
            grant
        }
    }

    private fun reusable(binder: IBinder): NexusGrant? {
        val entry = cached ?: return null
        if (entry.binder !== binder) return null
        val grant = entry.grant
        if (!EXEC_CAPABILITIES.all { it in grant.capabilities }) return null
        if (clock() - grant.issuedAtEpochMs >= grant.ttlMs - REFRESH_MARGIN_MS) return null
        return grant
    }

    /** 开头 + 分片读回剩余；记录丢失时标注不完整（调用方按截断处理）。 */
    private fun fullText(
        api: INexusRuntime,
        execId: String,
        stream: ExecStream,
        head: String,
        totalLength: Int,
    ): Chars {
        if (head.length >= totalLength) return Chars(head, complete = true)
        val builder = StringBuilder(totalLength.coerceAtMost(MAX_TRANSFER_CHARS)).append(head)
        val streamId = if (stream == ExecStream.STDOUT) STREAM_STDOUT else STREAM_STDERR
        var complete = true
        while (builder.length < totalLength && builder.length < MAX_TRANSFER_CHARS) {
            val chunk = runCatching { api.readExecOutput(execId, streamId, builder.length) }.getOrNull() // 理由：分片读回失败按记录丢失处理，结果标注为不完整而不是抛出
            if (chunk.isNullOrEmpty()) {
                complete = false
                break
            }
            builder.append(chunk)
        }
        if (builder.length < totalLength) complete = false
        return Chars(builder.toString(), complete)
    }

    private fun publishLines(runId: Long, stream: ExecStream, text: String) {
        var published = 0
        for (line in text.lineSequence()) {
            if (published >= MAX_PUBLISHED_LINES) return
            ExecJournal.line(runId, stream, line)
            published++
        }
    }

    private fun elapsedMsSince(startedAt: Long): Long = (System.nanoTime() - startedAt) / 1_000_000

    private data class Chars(val text: String, val complete: Boolean)

    companion object {
        /** 执行通道要求的归墟能力：能起新进程才能跑命令。 */
        val EXEC_CAPABILITIES: Set<NexusCapability> = setOf(NexusCapability.NEW_PROCESS)

        /** 复用余量：距到期不足该值即重新签发（默认 TTL 60s 的 10%，与门面同口径）。 */
        const val REFRESH_MARGIN_MS: Long = 6_000L

        /** 单次执行经 Binder 回传的字符上限（1MB 字节上限的输出按 UTF-8 解码后不会超过它）。 */
        const val MAX_TRANSFER_CHARS: Int = 4 * 1024 * 1024

        /** 逐行扇出到执行流水的上限（流水自身也有每条执行的行数上限）。 */
        const val MAX_PUBLISHED_LINES: Int = 800

        const val STREAM_STDOUT: Int = 1
        const val STREAM_STDERR: Int = 2
    }
}
