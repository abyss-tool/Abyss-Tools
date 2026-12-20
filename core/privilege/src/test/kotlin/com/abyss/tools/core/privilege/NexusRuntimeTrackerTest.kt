package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-NXS-003 §5 / QA-009 V-011、V-019：Binder 死亡回收与重入幂等。
 *
 * 断言对象是纯 JVM 的状态机 [NexusRuntimeTracker] 与退避表 [ReconnectPolicy]；
 * Android 侧只按它们给出的时长调度重探，不做任何判定。
 */
class NexusRuntimeTrackerTest {

    private val dead = "abyss_nexus Binder 已死亡，等待重连"
    private val retryFailure = "重探失败：服务不存在"

    @Test
    fun `退避表 - 1s 2s 4s 上限三次`() {
        val policy = ReconnectPolicy()
        assertEquals(3, policy.maxAttempts)
        assertEquals(1_000L, policy.delayFor(1))
        assertEquals(2_000L, policy.delayFor(2))
        assertEquals(4_000L, policy.delayFor(3))
        assertNull("超出上限不再安排重试", policy.delayFor(4))
        assertNull("序号从 1 开始", policy.delayFor(0))
    }

    @Test
    fun `退避表 - 非正时长构造即拒`() {
        var thrown = false
        try {
            ReconnectPolicy(listOf(1_000L, 0L))
        } catch (e: IllegalArgumentException) {
            thrown = true
        }
        assertTrue(thrown)
    }

    @Test
    fun `就绪后死亡 - 先进入可观测的 Dead`() {
        val tracker = NexusRuntimeTracker()
        assertEquals(NexusPhase.Idle, tracker.phase)
        assertEquals(NexusPhase.Ready, tracker.onReady())
        assertTrue("就绪后的死亡是一次新的死亡", tracker.onBinderDied(dead))
        assertEquals(NexusPhase.Dead, tracker.phase)
        assertEquals(0, tracker.attempt)
        assertFalse(tracker.reconnecting)
        assertTrue(tracker.note!!.contains("Binder 已死亡"))
    }

    @Test
    fun `Dead 之后 - Reconnecting 并按退避逐次推进`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        tracker.onBinderDied(dead)

        val first = tracker.nextReconnect()
        assertNotNull(first)
        assertEquals(1, first!!.attempt)
        assertEquals(1_000L, first.delayMs)
        assertEquals(NexusPhase.Reconnecting, tracker.phase)
        assertEquals(1, tracker.attempt)
        assertTrue(tracker.reconnecting)

        val second = tracker.nextReconnect(retryFailure)
        assertEquals(2, second!!.attempt)
        assertEquals(2_000L, second.delayMs)
        assertEquals(NexusPhase.Reconnecting, tracker.phase)
        assertEquals(retryFailure, tracker.note)

        val third = tracker.nextReconnect(retryFailure)
        assertEquals(3, third!!.attempt)
        assertEquals(4_000L, third.delayMs)
    }

    @Test
    fun `重试用尽 - 转 Failed 且不再安排重试`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        assertTrue(tracker.onBinderDied(dead))
        // 死亡之后每次调用 nextReconnect 安排一次重试：1s、2s、4s 共三次
        assertEquals(1, tracker.nextReconnect()!!.attempt)
        assertEquals(2, tracker.nextReconnect(retryFailure)!!.attempt)
        assertEquals(3, tracker.nextReconnect(retryFailure)!!.attempt)
        assertNull("三次重试都已安排过，之后不再安排", tracker.nextReconnect(retryFailure))
        assertEquals(NexusPhase.Failed, tracker.phase)
        assertEquals(0, tracker.attempt)
        assertFalse(tracker.reconnecting)
        assertTrue("失败说明必须写明重试次数", tracker.note!!.contains("已重试 3 次"))
        assertNull("Failed 之后不再安排重试", tracker.nextReconnect())
    }

    @Test
    fun `重连成功 - 回到 Ready 并清零重试计数`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        tracker.onBinderDied(dead)
        tracker.nextReconnect()
        assertEquals(NexusPhase.Ready, tracker.onReady())
        assertEquals(0, tracker.attempt)
        assertNull("就绪后不应残留失败说明", tracker.note)
        assertFalse(tracker.reconnecting)
    }

    @Test
    fun `重连途中重复收到死亡回调 - 保持重连进度不重置计数`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        tracker.onBinderDied(dead)
        tracker.nextReconnect()
        tracker.nextReconnect(retryFailure)
        assertFalse("重连途中的重复死亡回调不是新的死亡", tracker.onBinderDied(dead))
        assertEquals(NexusPhase.Reconnecting, tracker.phase)
        assertEquals(2, tracker.attempt)
        assertEquals(3, tracker.nextReconnect()!!.attempt)
    }

    @Test
    fun `恢复后再次死亡 - 从第一次重试重新开始`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        tracker.onBinderDied(dead)
        tracker.nextReconnect()
        tracker.onReady()
        assertTrue(tracker.onBinderDied(dead))
        assertEquals(NexusPhase.Dead, tracker.phase)
        assertEquals(0, tracker.attempt)
        val again = tracker.nextReconnect()
        assertEquals(1, again!!.attempt)
        assertEquals(1_000L, again.delayMs)
    }

    @Test
    fun `服务不存在与用户重置 - 回到 Idle 且清零计数`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        tracker.onBinderDied(dead)
        assertEquals(NexusPhase.Idle, tracker.onServiceMissing("未检测到 abyss_nexus 服务（未启动或未激活）"))
        assertEquals(0, tracker.attempt)
        assertNull("不在重连流程中时不安排重试", tracker.nextReconnect())

        tracker.onReady()
        tracker.onBinderDied(dead)
        tracker.nextReconnect()
        assertEquals(NexusPhase.Reconnecting, tracker.phase)
        assertEquals(NexusPhase.Idle, tracker.reset("用户重新发起"))
        assertEquals(0, tracker.attempt)
        assertEquals("用户重新发起", tracker.note)
        assertEquals(NexusPhase.Idle, tracker.reset())
        assertNull("不带说明的重置不保留旧说明", tracker.note)
    }

    @Test
    fun `就绪态直接调用安排重连 - 不做任何迁移`() {
        val tracker = NexusRuntimeTracker()
        tracker.onReady()
        assertNull(tracker.nextReconnect())
        assertEquals(NexusPhase.Ready, tracker.phase)
    }
}
