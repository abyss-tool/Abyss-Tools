package com.abyss.tools.core.privilege

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N-NXS-001 FR-003 / ADR-020 D-2：取权快照的两个能力来源与放行公式。
 *
 * 归墟常驻服务与外部 Provider（Shizuku 兼容通道）只是「先问谁」的排序输入；
 * 放行仍只看 [NexusSnapshot.allows]，任何一路就绪即可取权，两路都没有才 fail-closed。
 */
class NexusSnapshotTest {

    private val binder = setOf(NexusCapability.REMOTE_BINDER)
    private val external = setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS)
    private val probedAt = 1_700_000_000_000L

    @Test
    fun `默认快照 - 无归墟无外部权限源即不可取权`() {
        val snapshot = NexusSnapshot()
        assertFalse(snapshot.usable)
        assertFalse(snapshot.daemonReady)
        assertFalse(snapshot.providerReady)
        assertFalse(snapshot.allows(binder))
        assertEquals(binder, snapshot.missing(binder))
    }

    @Test
    fun `归墟就绪 - 自报能力放行`() {
        val snapshot = NexusSnapshot(phase = NexusPhase.Ready, capabilities = binder, probedAtEpochMs = probedAt)
        assertTrue(snapshot.daemonReady)
        assertTrue(snapshot.usable)
        assertTrue(snapshot.allows(binder))
        assertFalse("没有的能力不能放行", snapshot.allows(setOf(NexusCapability.HOOK_SANDBOX)))
    }

    @Test
    fun `归墟未激活但外部 Provider 可用 - 取权照常成立`() {
        val snapshot = NexusSnapshot(phase = NexusPhase.Idle)
            .withProviderCapabilities(external, probedAt)
        assertFalse("归墟常驻服务确实没起来", snapshot.daemonReady)
        assertTrue(snapshot.providerReady)
        assertTrue(snapshot.usable)
        assertTrue(snapshot.allows(binder))
        assertTrue(snapshot.allows(setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS)))
    }

    @Test
    fun `统一快照尚未探测 - 外部能力不计入（首帧空窗 fail-closed）`() {
        val snapshot = NexusSnapshot(phase = NexusPhase.Idle)
            .withProviderCapabilities(external, probedAtEpochMs = 0L)
        assertFalse(snapshot.usable)
        assertTrue(snapshot.providerCapabilities.isEmpty())
        assertFalse(snapshot.allows(binder))
    }

    @Test
    fun `统一快照没有权限源 - 显式空能力同样不可取权`() {
        val snapshot = NexusSnapshot(phase = NexusPhase.Dead)
            .withProviderCapabilities(emptySet(), probedAt)
        assertFalse(snapshot.usable)
    }

    @Test
    fun `归墟非 Ready 时其自报能力一律不计入`() {
        val dead = NexusSnapshot(phase = NexusPhase.Dead, capabilities = binder, probedAtEpochMs = probedAt)
        assertFalse(dead.usable)
        assertEquals("Binder 已死时不得采信自报能力", emptySet<NexusCapability>(), dead.effectiveCapabilities)
    }

    @Test
    fun `两路都就绪 - 能力面取并集，缺口按并集计算`() {
        val snapshot = NexusSnapshot(phase = NexusPhase.Ready, capabilities = binder, probedAtEpochMs = probedAt)
            .withProviderCapabilities(setOf(NexusCapability.NEW_PROCESS), probedAt)
        assertTrue(snapshot.daemonReady)
        assertEquals(binder + NexusCapability.NEW_PROCESS, snapshot.effectiveCapabilities)
        assertTrue(snapshot.allows(setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS)))
        assertEquals(setOf(NexusCapability.HOOK_SANDBOX), snapshot.missing(setOf(NexusCapability.HOOK_SANDBOX, NexusCapability.REMOTE_BINDER)))
    }

    @Test
    fun `并入外部能力不改动归墟自身的字段`() {
        val runtime = NexusSnapshot(
            phase = NexusPhase.Ready,
            capabilities = binder,
            note = "note",
            serverUid = 2000,
            probedAtEpochMs = probedAt,
        )
        val merged = runtime.withProviderCapabilities(external, probedAt + 1)
        assertEquals(runtime.phase, merged.phase)
        assertEquals(runtime.capabilities, merged.capabilities)
        assertEquals(runtime.note, merged.note)
        assertEquals(runtime.serverUid, merged.serverUid)
        assertEquals(runtime.probedAtEpochMs, merged.probedAtEpochMs)
        assertEquals(probedAt + 1, merged.providerProbedAtEpochMs)
    }

    @Test
    fun `取权客户端 - 外部 Provider 可用时归墟未激活也能签发`() = runTest {
        val events = mutableListOf<NexusAuditEvent>()
        val caller = CallerIdentity(10234, "com.abyss.tools", "9f".repeat(32))
        var snapshot = NexusSnapshot(phase = NexusPhase.Idle).withProviderCapabilities(external, probedAt)
        val client = NexusPolicyClient(
            snapshotProvider = { snapshot },
            issuer = NexusGrantIssuer(clock = { 1L }, randomHex16 = { "0123456789abcdef" }),
            audit = { events += it },
            clock = { 1L },
        )
        assertTrue(client.request(binder, caller).isSuccess)
        assertEquals(1, events.count { it.kind == NexusAuditKind.GRANT_ISSUED })

        // 两路都没有：拒绝并给出 PHASE_NOT_READY，绝不签出空凭证
        snapshot = NexusSnapshot(phase = NexusPhase.Idle).withProviderCapabilities(emptySet(), probedAt)
        val denied = client.request(binder, caller)
        assertEquals(GrantErrorCode.PHASE_NOT_READY, (denied.exceptionOrNull() as NexusGrantException).code)
        assertEquals(1, events.count { it.kind == NexusAuditKind.GRANT_DENIED })
    }

    @Test
    fun `取权客户端 - 外部权限源没有的能力仍按能力不足拒绝`() = runTest {
        val caller = CallerIdentity(10234, "com.abyss.tools", "9f".repeat(32))
        val snapshot = NexusSnapshot(phase = NexusPhase.Idle).withProviderCapabilities(binder, probedAt)
        val client = NexusPolicyClient(
            snapshotProvider = { snapshot },
            issuer = NexusGrantIssuer(clock = { 1L }, randomHex16 = { "0123456789abcdef" }),
            audit = { },
            clock = { 1L },
        )
        val denied = client.request(setOf(NexusCapability.HOOK_SANDBOX), caller)
        assertEquals(GrantErrorCode.INSUFFICIENT_CAPS, (denied.exceptionOrNull() as NexusGrantException).code)
    }
}
