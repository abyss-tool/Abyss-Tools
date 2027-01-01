package com.abyss.tools.nexus

import com.abyss.tools.core.shell.wireless.WirelessAdb
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 无线路线启动的等待编排：就绪才是成功判据。
 *
 * 回归钉（模拟器矩阵实证的误报）：启动会话迟迟不结束、常驻服务却已就绪——
 * 修复前把「会话超时」判成启动失败；修复后就绪即成功，并收回仍在跑的会话。
 */
class NexusWirelessStartTest {

    private val scope = CoroutineScope(SupervisorJob())

    @Test
    fun readyWinsEvenWhenTheSessionNeverEnds() {
        val release = CountDownLatch(1)
        val probes = AtomicInteger()
        val starter = NexusWirelessStart(
            runSession = { release.await(); WirelessAdb.Outcome.Shell(0, "", "") },
            isReady = { probes.get() >= 2 },
            probe = { probes.incrementAndGet() },
        )
        try {
            val startedAt = System.currentTimeMillis()
            val result = runBlocking { starter.await(readyTimeoutMs = 5_000, scope = scope, pollMs = 10) }
            assertTrue("就绪应判成功，实际 ${result.exceptionOrNull()}", result.isSuccess)
            assertTrue("就绪后应立即返回，不应等会话结束", System.currentTimeMillis() - startedAt < 2_000)
        } finally {
            release.countDown()
            scope.cancel()
        }
    }

    @Test
    fun failedSessionFailsFastWithoutWaitingForTheDeadline() {
        var probes = 0
        val starter = NexusWirelessStart(
            runSession = { WirelessAdb.Outcome.Failed("连接超时：请确认无线调试已开启") },
            isReady = { false },
            probe = { probes++ },
        )
        val result = runBlocking { starter.await(readyTimeoutMs = 60_000, scope = scope, pollMs = 10) }
        val error = result.exceptionOrNull()
        assertTrue("会话失败应判失败，实际成功", error is IllegalStateException)
        assertTrue((error as IllegalStateException).message!!.contains("连接超时"))
        assertTrue("会话失败后不应继续等就绪，实际探测了 $probes 次", probes <= 1)
    }

    @Test
    fun nonZeroExitCodeIsReportedWithItsOutput() {
        val starter = NexusWirelessStart(
            runSession = { WirelessAdb.Outcome.Shell(127, "", "sh: setsid: not found") },
            isReady = { false },
            probe = { },
        )
        val result = runBlocking { starter.await(readyTimeoutMs = 60_000, scope = scope, pollMs = 10) }
        val message = (result.exceptionOrNull() as IllegalStateException).message!!
        assertTrue(message, message.contains("退出码 127"))
        assertTrue(message, message.contains("setsid: not found"))
    }

    @Test
    fun cleanSessionThatNeverBecomesReadyTimesOutWithSessionDetail() {
        val starter = NexusWirelessStart(
            runSession = { WirelessAdb.Outcome.Shell(0, "", "") },
            isReady = { false },
            probe = { },
        )
        val startedAt = System.currentTimeMillis()
        val result = runBlocking { starter.await(readyTimeoutMs = 150, scope = scope, pollMs = 10) }
        val message = (result.exceptionOrNull() as IllegalStateException).message!!
        assertTrue(message, message.contains("没有检测到归墟常驻服务"))
        assertTrue(message, message.contains("退出码 0"))
        assertTrue("到上限即返回", System.currentTimeMillis() - startedAt < 3_000)
    }

    @Test
    fun nullExitCodeWithCleanSessionIsNotTreatedAsFailure() {
        // 设备未给出退出码（exitCode = null）不算失败：继续等就绪
        val probes = AtomicInteger()
        val starter = NexusWirelessStart(
            runSession = { WirelessAdb.Outcome.Shell(null, "", "") },
            isReady = { probes.get() >= 1 },
            probe = { probes.incrementAndGet() },
        )
        val result = runBlocking { starter.await(readyTimeoutMs = 5_000, scope = scope, pollMs = 10) }
        if (result.isFailure) fail("退出码未知不应判失败：${result.exceptionOrNull()}")
    }

    @Test
    fun sessionTimeoutCannotOutliveItsOwnBound() {
        // 契约：会话自身的读超时是常量，调用方据此传给 WirelessAdb.shell
        assertTrue(NexusWirelessStart.SESSION_TIMEOUT_MS > NexusWirelessStart.POLL_MS)
        assertTrue(TimeUnit.MILLISECONDS.toSeconds(NexusWirelessStart.SESSION_TIMEOUT_MS) >= 15L)
    }
}
