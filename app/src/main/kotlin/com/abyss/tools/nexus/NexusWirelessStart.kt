package com.abyss.tools.nexus

import com.abyss.tools.core.shell.wireless.WirelessAdb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

/**
 * 无线路线启动的等待编排：启动命令的 shell 会话与「常驻服务就绪」并行等待，**就绪即成功**。
 *
 * 为什么不以会话结束为判据：设备端脚本设计为立即返回，但 adb shell 会话何时结束取决于
 * 设备上 adbd 与 shell 的实现。模拟器矩阵实证（Android 13 / 16）：常驻服务早已启动并完成
 * Binder 交接，启动会话却一直挂到客户端超时——mksh 做重定向时会把原描述符另存一份，
 * 等待子进程的子壳因此一直持有会话的输出管道。把「会话没结束」判成启动失败是误报。
 *
 * 真正的失败判据只有两条：会话明确失败 / 非零退出，或等到上限常驻服务仍未就绪。
 */
class NexusWirelessStart(
    private val runSession: () -> WirelessAdb.Outcome,
    private val isReady: () -> Boolean,
    private val probe: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /**
     * 在 [scope] 里跑启动会话（阻塞 IO），同时轮询就绪。
     *
     * - 会话先以失败或非零退出码结束 → 立即失败，不再等就绪；
     * - 就绪 → 成功，并收回仍在跑的会话；
     * - 会话正常结束但到上限仍未就绪 → 失败（附会话的输出片段）。
     */
    suspend fun await(readyTimeoutMs: Long, scope: CoroutineScope, pollMs: Long = POLL_MS): Result<Unit> {
        val session = scope.async(Dispatchers.IO) { runSession() }
        val deadline = clock() + readyTimeoutMs
        var outcome: WirelessAdb.Outcome? = null
        while (!isReady()) {
            if (outcome == null && session.isCompleted) {
                outcome = session.await()
                failureOf(outcome)?.let { return Result.failure(IllegalStateException(it)) }
            }
            if (clock() >= deadline) {
                val detail = outcome?.let(::describe) ?: "启动会话尚未结束"
                return Result.failure(IllegalStateException("启动命令已发出，但没有检测到归墟常驻服务（等待 ${readyTimeoutMs / 1_000} 秒）：$detail"))
            }
            probe()
            delay(pollMs)
        }
        session.cancel()
        return Result.success(Unit)
    }

    private fun failureOf(outcome: WirelessAdb.Outcome): String? = when (outcome) {
        is WirelessAdb.Outcome.Failed -> "归墟启动会话失败：${outcome.reason}"
        is WirelessAdb.Outcome.Shell ->
            if (outcome.exitCode != null && outcome.exitCode != 0) "启动命令退出码 ${outcome.exitCode}：${outcome.stderr.take(200)}" else null
        else -> "未知的返回结果"
    }

    private fun describe(outcome: WirelessAdb.Outcome): String = when (outcome) {
        is WirelessAdb.Outcome.Failed -> outcome.reason
        is WirelessAdb.Outcome.Shell -> "启动命令已执行（退出码 ${outcome.exitCode ?: "未知"}）${outcome.stderr.take(200)}"
        else -> "未知的返回结果"
    }

    companion object {
        /** 启动会话自身的读超时：设备端脚本应立即返回，留足余量给慢设备；它不是就绪等待的上限。 */
        const val SESSION_TIMEOUT_MS: Long = 20_000L

        const val POLL_MS: Long = 250L
    }
}
