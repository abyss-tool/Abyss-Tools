package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.NexusPhase
import com.abyss.tools.core.privilege.ReconnectPlan
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 归墟自动重连循环：等待 → 重探 → 发布 → 审计 → 取下一步计划，用尽即止，可被取消或替换。 */
class NexusReconnectLoopTest {

    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())

    @After
    fun tearDown() {
        scope.cancel()
    }

    private val waits = Collections.synchronizedList(mutableListOf<Long>())
    private val audits = Collections.synchronizedList(mutableListOf<NexusAuditEvent>())

    private fun loop() = NexusReconnectLoop(
        scope = scope,
        wait = { ms ->
            waits += ms
            yield()
        },
        clock = { 1_000L },
        audit = { audits += it },
    )

    private fun state(phase: NexusPhase) = NexusRuntimeState(phase = phase, binderAlive = phase == NexusPhase.Ready)

    /** 按给定脚本依次返回的重探：最后一项之后再有调用即失败。 */
    private fun scripted(vararg outcomes: ProbeOutcome): suspend () -> ProbeOutcome {
        val queue = ArrayDeque(outcomes.toList())
        var calls = 0
        return {
            calls++
            assertTrue("重探次数超出脚本：第 $calls 次", queue.isNotEmpty())
            queue.removeFirst()
        }
    }

    @Test
    fun retriesFollowThePlansUntilReady() {
        val published = Collections.synchronizedList(mutableListOf<NexusPhase>())
        val loop = loop()
        loop.start(
            first = ReconnectPlan(attempt = 1, delayMs = 1_000),
            attempt = scripted(
                ProbeOutcome(state(NexusPhase.Reconnecting), ReconnectPlan(attempt = 2, delayMs = 2_000)),
                ProbeOutcome(state(NexusPhase.Reconnecting), ReconnectPlan(attempt = 3, delayMs = 4_000)),
                ProbeOutcome(state(NexusPhase.Ready), null),
            ),
            publish = { published += it.phase },
        )
        assertEquals(listOf(1_000L, 2_000L, 4_000L), waits.toList())
        assertEquals(listOf(NexusPhase.Reconnecting, NexusPhase.Reconnecting, NexusPhase.Ready), published.toList())
        assertFalse(loop.isRunning)
        assertEquals(
            listOf(
                "reconnect attempt #1 finished: Reconnecting; next #2",
                "reconnect attempt #2 finished: Reconnecting; next #3",
                "reconnect attempt #3 finished: Ready",
            ),
            audits.map { it.detail },
        )
        assertTrue(audits.all { it.kind == NexusAuditKind.RECONNECT && it.atEpochMs == 1_000L })
    }

    @Test
    fun exhaustedRetriesStopAtFailed() {
        val published = Collections.synchronizedList(mutableListOf<NexusPhase>())
        val loop = loop()
        loop.start(
            first = ReconnectPlan(attempt = 3, delayMs = 4_000),
            attempt = scripted(ProbeOutcome(state(NexusPhase.Failed), null)),
            publish = { published += it.phase },
        )
        assertEquals(listOf(4_000L), waits.toList())
        assertEquals(listOf(NexusPhase.Failed), published.toList())
        assertEquals(listOf("reconnect attempt #3 finished: Failed"), audits.map { it.detail })
        assertFalse(loop.isRunning)
    }

    @Test
    fun manualRefreshCancelsThePendingLoop() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val published = Collections.synchronizedList(mutableListOf<NexusPhase>())
        val loop = loop()
        loop.start(
            first = ReconnectPlan(attempt = 1, delayMs = 1_000),
            attempt = {
                gate.await()
                ProbeOutcome(state(NexusPhase.Ready), null)
            },
            publish = { published += it.phase },
        )
        assertTrue(loop.isRunning)
        loop.cancelPending()
        assertFalse(loop.isRunning)
        gate.complete(Unit)
        yield()
        assertEquals("取消后不得再发布状态", emptyList<NexusPhase>(), published.toList())
        assertEquals("取消的那次尝试不算完成", emptyList<String>(), audits.map { it.detail })
    }

    @Test
    fun replacingTheLoopKeepsTheNewSlotWhenTheOldOneEnds() = runBlocking {
        val firstGate = CompletableDeferred<Unit>()
        val secondGate = CompletableDeferred<Unit>()
        val published = Collections.synchronizedList(mutableListOf<String>())
        val loop = loop()
        loop.start(
            first = ReconnectPlan(attempt = 1, delayMs = 1_000),
            attempt = {
                firstGate.await()
                ProbeOutcome(state(NexusPhase.Ready), null)
            },
            publish = { published += "old" },
        )
        loop.start(
            first = ReconnectPlan(attempt = 1, delayMs = 500),
            attempt = {
                secondGate.await()
                ProbeOutcome(state(NexusPhase.Ready), null)
            },
            publish = { published += "new" },
        )
        firstGate.complete(Unit)
        yield()
        assertTrue("旧循环结束不得清掉新循环的槽位", loop.isRunning)
        secondGate.complete(Unit)
        yield()
        assertEquals(listOf("new"), published.toList())
        assertEquals(listOf(1_000L, 500L), waits.toList())
        assertFalse(loop.isRunning)
    }

    @Test
    fun worksWithoutAuditSink() {
        val plain = NexusReconnectLoop(scope = scope, wait = { yield() }, clock = { 0L })
        val published = Collections.synchronizedList(mutableListOf<NexusPhase>())
        plain.start(
            first = ReconnectPlan(attempt = 1, delayMs = 1),
            attempt = scripted(ProbeOutcome(state(NexusPhase.Ready), null)),
            publish = { published += it.phase },
        )
        assertEquals(listOf(NexusPhase.Ready), published.toList())
        assertFalse(plain.isRunning)
    }
}
