package com.abyss.tools.core.privilege

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-NXS-002 / V-004、V-006、V-009：唯一取权入口与审计。 */
class NexusPolicyClientTest {

    private val cert = "9f".repeat(32)
    private val caller = CallerIdentity(10234, "com.abyss.tools", cert)

    private class Harness(initial: NexusSnapshot) {
        var snapshot: NexusSnapshot = initial
        val events = mutableListOf<NexusAuditEvent>()
        val issuer = NexusGrantIssuer(
            clock = { 1_000_000L },
            ttlMs = 60_000L,
            randomHex16 = { "0123456789abcdef" },
        )
        val client = NexusPolicyClient(
            snapshotProvider = { snapshot },
            issuer = issuer,
            audit = { events += it },
            clock = { 1_000_000L },
        )
    }

    @Test
    fun `快照就绪且能力齐备 - 签发成功并审计`() = runTest {
        val h = Harness(
            NexusSnapshot(phase = NexusPhase.Ready, capabilities = setOf(NexusCapability.REMOTE_BINDER)),
        )
        val result = h.client.request(setOf(NexusCapability.REMOTE_BINDER), caller)
        assertTrue(result.isSuccess)
        assertEquals("nx-0123456789abcdef", result.getOrThrow().grantId)
        assertEquals(1, h.events.count { it.kind == NexusAuditKind.GRANT_ISSUED })
    }

    @Test
    fun `快照未就绪 - PHASE_NOT_READY 且审计拒绝`() = runTest {
        val h = Harness(NexusSnapshot(phase = NexusPhase.Dead, capabilities = emptySet()))
        val result = h.client.request(setOf(NexusCapability.REMOTE_BINDER), caller)
        val e = result.exceptionOrNull() as NexusGrantException
        assertEquals(GrantErrorCode.PHASE_NOT_READY, e.code)
        assertEquals(1, h.events.count { it.kind == NexusAuditKind.GRANT_DENIED })
    }

    @Test
    fun `能力不足 - INSUFFICIENT_CAPS`() = runTest {
        val h = Harness(
            NexusSnapshot(phase = NexusPhase.Ready, capabilities = setOf(NexusCapability.REMOTE_BINDER)),
        )
        val result = h.client.request(setOf(NexusCapability.HOOK_SANDBOX), caller)
        assertEquals(GrantErrorCode.INSUFFICIENT_CAPS, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `空能力需求 - EMPTY_REQUIRED`() = runTest {
        val h = Harness(NexusSnapshot(phase = NexusPhase.Ready, capabilities = setOf(NexusCapability.REMOTE_BINDER)))
        val result = h.client.request(emptySet(), caller)
        assertEquals(GrantErrorCode.EMPTY_REQUIRED, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `吊销成功审计 - 未知 grantId 失败`() = runTest {
        val h = Harness(
            NexusSnapshot(phase = NexusPhase.Ready, capabilities = setOf(NexusCapability.REMOTE_BINDER)),
        )
        val grant = h.client.request(setOf(NexusCapability.REMOTE_BINDER), caller).getOrThrow()
        assertTrue(h.client.revoke(grant.grantId).isSuccess)
        assertEquals(1, h.events.count { it.kind == NexusAuditKind.GRANT_REVOKED })
        val unknown = h.client.revoke("nx-0000000000000000")
        assertEquals(GrantErrorCode.NOT_ISSUED, (unknown.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `snapshot 返回同一份快照`() = runTest {
        val h = Harness(NexusSnapshot(phase = NexusPhase.Bound, capabilities = setOf(NexusCapability.USER_SERVICE)))
        assertEquals(NexusPhase.Bound, h.client.snapshot().phase)
    }
}
