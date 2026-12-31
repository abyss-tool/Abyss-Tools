package com.abyss.tools.core.shell

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * U10 · Root 执行通道（N-RTB-001 FR-010，P4 批次）：per-command `su -c`。
 *
 * 实现 [ShellGateway]（接口零改动），管道纪律整体复刻 [ShizukuShellGateway]：
 * 双流并发有界读取（[CappedStreamReader]）+ 看门狗超时强杀 + 有界 join +
 * 超时/放弃如实上报（B-08 语义）。与 Shizuku 通道**并存不互替**——本网关
 * 不注册进 `ServiceRegistry.shellGateway`（通用取权面不变）：它是 ROOT_SU
 * 后端（`backend/rootsu/`）的内部通道，仅执行后端白名单操作（任务书 §5.3：
 * 不向 UI / 外部调用者开放任意 Shell 执行；SEC-003 注入纪律由操作注册表
 * 固定命令面保证——本网关自身零字符串拼接）。
 *
 * su 不可用 / 未授权 → `Result.failure(RootUnavailableException)`（fail-closed，
 * 人话引导）；进程异常退出 / 超时 → 退出码与标志如实上报，绝不吞错。
 */
class RootShellGateway(
    private val defaultTimeoutMs: Long = ShellExecOptions.DEFAULT_TIMEOUT_MS,
    private val maxStreamBytes: Int = ShellExecOptions.DEFAULT_MAX_STREAM_BYTES,
) : ShellGateway {

    internal companion object {
        /** F-4 早退探测窗（su 拒绝几乎立即退出；存活过窗 = 已提交）。 */
        const val SPAWN_EARLY_EXIT_PROBE_MS: Long = 600L

        /** 早退探测轮询间隔。 */
        const val SPAWN_POLL_INTERVAL_MS: Long = 100L
    }

    override suspend fun exec(command: String): Result<ShellResult> =
        exec(command, ShellExecOptions(timeoutMs = defaultTimeoutMs, maxStreamBytes = maxStreamBytes))

    override suspend fun exec(command: String, options: ShellExecOptions): Result<ShellResult> =
        withContext(Dispatchers.IO) {
            runCatching { // 理由：子进程异常统一收敛 RootUnavailableException 人话失败（fail-closed 不吞错）
                val su = locateSu()
                    ?: throw RootUnavailableException(
                        "未找到 su —— 设备未 Root 或管理器未就绪（探测结果见权限中心后端分区）",
                    )
                val process = try {
                    // 理由（吞没注释）：su 拒绝授权（弹窗点拒绝 / 管理器撤销）时子进程
                    // 非零退出——这不是可执行缺陷，而是授权事实，交由调用方按
                    // PERMISSION_DENIED 收敛；构造期异常（su 消失等）同样收敛人话失败
                    ProcessBuilder(su, "-c", command).start()
                } catch (e: Exception) {
                    throw RootUnavailableException("su 调用失败：${e.message ?: e.javaClass.simpleName}")
                }
                try {
                    runWithGuards(process, options)
                } finally {
                    runCatching { process.destroy() } // 理由：清理动作失败无需掩盖结论（退出码已如实携带）
                }
            }
        }

    /** su 定位（F-5（P11-C）：全仓唯一实现 [SuLocator]——本网关执行面与 :app 探测装配同源）。 */
    private fun locateSu(pathEnv: String? = System.getenv("PATH")): String? = SuLocator.locate(pathEnv)

    /**
     * F-4（P11-C）· 启动型命令提交（归墟 daemon 保活语义）。
     *
     * 与 [exec] 的差别：**不 waitFor / 不设看门狗 / 不 destroy**——app_process
     * daemon 需子进程常驻保活（修复前 `NexusStarter` 直接 `Runtime.exec` 不
     * 等待，同语义）；daemon 是否就绪由 `NexusRuntimeMonitor` Binder 探测
     * 独立裁决。su 单落点不变：本网关仍是全仓唯一的 su 执行点。
     *
     * 早退探测（方案审查轮 M4-a）：su 被管理器拒绝 / 通道异常时子进程几乎
     * 立即退出——启动后在 [SPAWN_EARLY_EXIT_PROBE_MS] 窗口内轮询存活，早退
     * 即如实 failure（「su 存活过探测窗」恰对应「命令已提交」）。
     *
     * 输出流：保持默认管道（与修复前 `Runtime.exec` 逐位一致——Redirect
     * DISCARD 需 API 30+ 而 minSdk 26；残余风险如实登记：daemon 写满 64KB
     * stdout 管道可能阻塞——既有行为，低频用户触发）。
     *
     * @param pathEnv PATH 注入口（默认进程环境；供单测注入无 su 的 PATH——
     *   生产调用方一律省略）。
     */
    suspend fun spawn(command: String, pathEnv: String? = System.getenv("PATH")): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching { // 理由：spawn 异常统一收敛人话失败（fail-closed 不吞错）
                val su = locateSu(pathEnv)
                    ?: throw RootUnavailableException(
                        "未找到 su —— 设备未 Root 或管理器未就绪（探测结果见权限中心后端分区）",
                    )
            val process = try {
                ProcessBuilder(su, "-c", command).start()
            } catch (e: Exception) {
                throw RootUnavailableException("su 调用失败：${e.message ?: e.javaClass.simpleName}")
            }
            awaitSubmitted(process, SPAWN_EARLY_EXIT_PROBE_MS, Sleeper { Thread.sleep(it) })
        }
    }

    /**
     * 早退探测：窗口内子进程退出 → 人话失败（su 拒绝/异常退出）；存活到窗口
     * 耗尽 → 已提交。倒计时轮询（注入 [Sleeper] 供单测零真实睡眠）。
     */
    internal fun awaitSubmitted(process: java.lang.Process, probeMs: Long, sleeper: Sleeper) {
        var remaining = probeMs
        while (remaining > 0) {
            if (!process.isAlive) {
                val exit = runCatching { process.exitValue() }.getOrNull() // 理由：读取失败不掩盖「已退出」事实本身
                throw IllegalStateException("su 启动进程立即退出（exit=$exit）——root 管理器可能拒绝了本次授权")
            }
            sleeper.sleep(SPAWN_POLL_INTERVAL_MS)
            remaining -= SPAWN_POLL_INTERVAL_MS
        }
    }

    /** 可注入睡眠（单测零真实等待）。 */
    internal fun interface Sleeper {
        fun sleep(ms: Long)
    }

    /** 双流并发 + 看门狗超时 + 有界 join（ShizukuShellGateway.runWithGuards 同款纪律）。 */
    private fun runWithGuards(process: Process, options: ShellExecOptions): ShellResult {
        val stdoutReader = CappedStreamReader(process.inputStream, "abyss-root-stdout", options.maxStreamBytes)
        val stderrReader = CappedStreamReader(process.errorStream, "abyss-root-stderr", options.maxStreamBytes)
        stdoutReader.start()
        stderrReader.start()

        val watchdogFired = AtomicBoolean(false)
        val watchdog = thread(isDaemon = true, name = "abyss-root-watchdog") {
            runCatching { Thread.sleep(options.timeoutMs) } // 理由：被打断=正常完成，睡眠异常不误杀
                .onFailure { return@thread } // 正常完成被打断：不杀
            watchdogFired.set(true)
            runCatching { process.destroy() } // 理由：超时强杀失败已由 timedOut 标志如实承载
        }

        val exitCode: Int
        val startedAt = System.nanoTime()
        try {
            exitCode = process.waitFor()
        } finally {
            watchdog.interrupt()
        }
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        val timedOut = watchdogFired.get() || elapsedMs >= options.timeoutMs

        val stdout = stdoutReader.await()
        val stderr = stderrReader.await()
        return ShellResult(
            exitCode = exitCode,
            stdout = stdout.text.text,
            stderr = stderr.text.text,
            truncated = stdout.text.truncated || stderr.text.truncated,
            timedOut = timedOut,
            streamAbandoned = stdout.abandoned || stderr.abandoned,
        )
    }

    /** 单流读取线程（守护 + 有界 join；CappedFdReader 同构本地实现）。 */
    private inner class CappedStreamReader(
        private val stream: java.io.InputStream,
        name: String,
        private val maxBytes: Int,
    ) : Thread(name) {

        private val latch = CountDownLatch(1)

        @Volatile
        private var result: CappedText = CappedText("", false)

        @Volatile
        private var abandoned = false

        fun await(): ReadOutcome {
            // 有界 join：孙进程继承管道等极端场景放弃该流（守护线程不阻退出）
            if (!latch.await(2, java.util.concurrent.TimeUnit.SECONDS)) {
                abandoned = true
                return ReadOutcome(CappedText("", true), abandoned = true)
            }
            return ReadOutcome(result, abandoned)
        }

        override fun run() {
            result = try {
                val buffer = StringBuilder()
                val chunk = ByteArray(4 * 1024)
                var total = 0
                var truncated = false
                stream.use { input ->
                    while (true) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes) {
                            truncated = true
                            break
                        }
                        buffer.append(String(chunk, 0, n, Charsets.UTF_8))
                    }
                }
                CappedText(buffer.toString(), truncated)
            } catch (e: Exception) {
                // 理由（吞没注释）：读流异常（进程被杀 / 管道断）按空流 + 截断位
                // 如实上报——exitCode 与 timedOut 已承载执行事实，不因读流失败
                // 丢失整体结论（fail-closed 方向：截断位只增不减）
                CappedText("", true)
            }
            latch.countDown()
        }
    }

    private data class CappedText(val text: String, val truncated: Boolean)
    private data class ReadOutcome(val text: CappedText, val abandoned: Boolean)
}

/** su 不可用（未 Root / 管理器未就绪 / 调用失败）——fail-closed 人话错误。 */
class RootUnavailableException(message: String) : IllegalStateException(message)
