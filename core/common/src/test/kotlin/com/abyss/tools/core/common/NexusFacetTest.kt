package com.abyss.tools.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** N-NXS-001 FR-003：归墟运行态并入统一权限快照后的展示面判定（fail-closed）。 */
class NexusFacetTest {

    private val probedAt = 1_700_000_000_000L

    @Test
    fun `未探测 - 不就绪且说明为未探测`() {
        val facet = NexusFacet.UNPROBED
        assertFalse(facet.probed)
        assertFalse(facet.ready)
        assertEquals("未探测", facet.summary)
        assertNull(facet.serverIdentity)
    }

    @Test
    fun `相位 Ready 但缺任何一项都不算就绪`() {
        assertFalse(NexusFacet(phase = NexusFacet.PHASE_READY, capabilities = setOf("REMOTE_BINDER")).ready)
        assertFalse("没有自报能力不算就绪", NexusFacet(phase = NexusFacet.PHASE_READY, probedAtEpochMs = probedAt).ready)
        assertFalse(NexusFacet(phase = "Reconnecting", capabilities = setOf("REMOTE_BINDER"), probedAtEpochMs = probedAt).ready)
    }

    @Test
    fun `就绪 - 身份人话与摘要`() {
        val shell = NexusFacet(
            phase = NexusFacet.PHASE_READY,
            serverUid = 2000,
            pid = 4242,
            niceName = "abyss_nexusd",
            capabilities = setOf("REMOTE_BINDER", "NEW_PROCESS"),
            probedAtEpochMs = probedAt,
        )
        assertTrue(shell.ready)
        assertEquals("shell", shell.serverIdentity)
        assertEquals("已就绪（shell）", shell.summary)

        val root = shell.copy(serverUid = 0)
        assertEquals("root", root.serverIdentity)
        assertEquals("已就绪（root）", root.summary)

        val other = shell.copy(serverUid = 10086)
        assertEquals("uid 10086", other.serverIdentity)
        assertEquals("已就绪（身份未知）", shell.copy(serverUid = null).summary)
    }

    @Test
    fun `未激活与重连中的摘要`() {
        assertEquals("未激活", NexusFacet(phase = NexusFacet.PHASE_IDLE, probedAtEpochMs = probedAt).summary)
        assertEquals(
            "重连中（第 2 次）",
            NexusFacet(phase = "Reconnecting", reconnectAttempt = 2, probedAtEpochMs = probedAt).summary,
        )
        assertEquals("Failed", NexusFacet(phase = "Failed", probedAtEpochMs = probedAt).summary)
    }

    @Test
    fun `相位短标签 - 徽章位四字以内`() {
        assertEquals("未探测", NexusFacet().phaseLabel)
        assertEquals("就绪", NexusFacet(phase = NexusFacet.PHASE_READY, capabilities = setOf("REMOTE_BINDER"), probedAtEpochMs = probedAt).phaseLabel)
        assertEquals("未激活", NexusFacet(phase = NexusFacet.PHASE_IDLE, probedAtEpochMs = probedAt).phaseLabel)
        assertEquals("重连中", NexusFacet(phase = "Reconnecting", reconnectAttempt = 1, probedAtEpochMs = probedAt).phaseLabel)
        assertEquals("启动中", NexusFacet(phase = "Spawning", probedAtEpochMs = probedAt).phaseLabel)
        assertEquals("已断开", NexusFacet(phase = NexusFacet.PHASE_DEAD, probedAtEpochMs = probedAt).phaseLabel)
        assertEquals("启动失败", NexusFacet(phase = NexusFacet.PHASE_FAILED, probedAtEpochMs = probedAt).phaseLabel)
        assertEquals("环境缺失", NexusFacet(phase = "EnvMissing", probedAtEpochMs = probedAt).phaseLabel)
    }

    @Test
    fun `未知相位名如实回落`() {
        assertEquals("SomethingNew", NexusFacet(phase = "SomethingNew", probedAtEpochMs = probedAt).phaseLabel)
    }

    @Test
    fun `并入统一快照 - 不改变能力判定`() {
        val before = PrivilegeSnapshot(capabilities = setOf(Capability.SELF_BRANDING), probedAtEpochMs = probedAt)
        val after = before.copy(
            nexus = NexusFacet(phase = NexusFacet.PHASE_READY, capabilities = setOf("REMOTE_BINDER"), probedAtEpochMs = probedAt),
        )
        assertEquals(before.capabilities, after.capabilities)
        assertEquals(before.tier, after.tier)
        val required = setOf(Capability.SHIZUKU_SHELL)
        assertEquals("归墟就绪不改变功能放行", before.allows(required), after.allows(required))
        assertFalse(after.allows(required))
        assertFalse("归墟就绪不等于 Shizuku 兼容通道已授权", after.has(Capability.SHIZUKU_SHELL))
        assertTrue(after.nexus.ready)
    }

    @Test
    fun `默认快照携带未探测的归墟面`() {
        assertEquals(NexusFacet.UNPROBED, PrivilegeSnapshot().nexus)
        assertFalse(PrivilegeSnapshot().nexus.probed)
    }

    @Test
    fun `就绪且自报 NEW_PROCESS 才算可执行`() {
        val probedAt = 1_000L
        fun facet(caps: Set<String>) = NexusFacet(
            phase = NexusFacet.PHASE_READY,
            capabilities = caps,
            probedAtEpochMs = probedAt,
        )
        assertFalse("只就绪但没有 NEW_PROCESS 不能执行命令", facet(setOf("REMOTE_BINDER", "USER_SERVICE")).execReady)
        assertTrue(facet(setOf("REMOTE_BINDER", "USER_SERVICE", NexusFacet.CAP_NEW_PROCESS)).execReady)
        assertFalse(
            "未探测不算可执行",
            NexusFacet(phase = NexusFacet.PHASE_READY, capabilities = setOf(NexusFacet.CAP_NEW_PROCESS)).execReady,
        )
    }
}
