package com.abyss.tools.core.shell

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-C · F-4 · RootShellGateway.spawn（启动型命令提交）回归测试。
 *
 * 早退探测（方案审查轮 M4-a）：su 被拒 / 异常退出几乎立即发生——窗口内
 * 退出 → 如实 failure；存活过窗 → 已提交。CI 无 su 二进制 → spawn 本体
 * fail-closed（RootUnavailableException 人话）。
 */
class RootShellGatewaySpawnTest {

    /** 窗口耗尽计数（no-op 睡眠——零真实等待）。 */
    private val noopSleeper = RootShellGateway.Sleeper { }

    /** 存活假进程（可编程翻转）。 */
    private class FakeProcess(
        var alive: Boolean = true,
        private val exit: Int = 1,
    ) : java.lang.Process() {
        override fun getOutputStream() = java.io.ByteArrayOutputStream()
        override fun getInputStream() = java.io.ByteArrayInputStream(ByteArray(0))
        override fun getErrorStream() = java.io.ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int = exit
        override fun exitValue(): Int = if (alive) throw IllegalThreadStateException("running") else exit
        override fun destroy() { alive = false }
        override fun isAlive(): Boolean = alive
    }

    @Test
    fun `存活过探测窗即已提交`() {
        val gateway = RootShellGateway()
        val alive = FakeProcess(alive = true)
        // 窗口 600ms / 轮询 100ms = 6 次轮询全部存活 → 正常返回（无异常）
        gateway.awaitSubmitted(alive, RootShellGateway.SPAWN_EARLY_EXIT_PROBE_MS, noopSleeper)
        assertTrue(alive.isAlive)
    }

    @Test
    fun `窗口内早退即人话失败（su 被拒语义）`() {
        val gateway = RootShellGateway()
        val dying = FakeProcess(alive = true)
        var polls = 0
        val killerSleeper = RootShellGateway.Sleeper {
            polls++
            // 第二次轮询睡眠后 su 子进程退出（模拟管理器弹窗被拒——几乎立即退出）
            if (polls >= 2) dying.alive = false
        }
        try {
            gateway.awaitSubmitted(dying, RootShellGateway.SPAWN_EARLY_EXIT_PROBE_MS, killerSleeper)
            throw AssertionError("早退进程未被检出——awaitSubmitted 应抛人话失败")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("立即退出"))
            assertTrue(e.message!!.contains("exit=1"))
        }
    }

    @Test
    fun `无 su 时 spawn fail-closed 人话失败`() = runTest {
        // 注入无 su 的 PATH（环境无关——沙盒/CI 宿主自带 /usr/bin/su 不影响判定）：
        // locateSu 为 null → RootUnavailableException（不猜可用）
        val gateway = RootShellGateway()
        val result = gateway.spawn("env -u CLASSPATH /system/bin/app_process 'x'", pathEnv = "/nonexistent-no-su-dir")
        val error = result.exceptionOrNull()
        assertTrue(error is RootUnavailableException)
        assertTrue(error!!.message!!.contains("未找到 su"))
    }
}
