package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ADR-020 D-4 / QA-009 V-004、V-006：授权点桥裁决表与双读窗口。
 *
 * 覆盖 [HostGrantGate] 文档里的整张裁决表：宿主授权模式的四种去向、旧授权点在窗口
 * 内外的两种去向、窗口判定异常时的 fail-closed、审计逐次落账，以及联动吊销。
 */
class HostGrantGateTest {

    private val cert = "9f".repeat(32)
    private val caller = CallerIdentity(uid = 10234, packageName = "com.abyss.tools", certDigest = cert)
    private val caps = setOf(NexusCapability.REMOTE_BINDER)

    private fun nexusGrant(id: String = "nx-0123456789abcdef"): NexusGrant = NexusGrant(
        grantId = id,
        certDigest = cert,
        uid = caller.uid,
        packageName = caller.packageName,
        capabilities = caps,
        issuedAtEpochMs = 1_000L,
        ttlMs = 60_000L,
    )

    private class Harness(
        authority: GrantAuthority?,
        windowOpen: () -> Boolean,
    ) {
        val audits = mutableListOf<Triple<HostGrantDecision, SessionAuthMode, CallerIdentity?>>()
        val gate = HostGrantGate(
            authority = authority,
            dualReadWindowOpen = windowOpen,
            audit = { decision, mode, who -> audits += Triple(decision, mode, who) },
        )
    }

    private fun denyingAuthority(message: String) = object : GrantAuthority {
        override fun authorize(caller: CallerIdentity, required: Set<NexusCapability>) =
            Result.failure<NexusGrant>(NexusGrantException(GrantErrorCode.PHASE_NOT_READY, message))

        override fun revoke(grantId: String) = Unit
    }

    private fun grantingAuthority(revoked: MutableList<String> = mutableListOf()) = object : GrantAuthority {
        var lastCaller: CallerIdentity? = null
        var lastRequired: Set<NexusCapability>? = null

        override fun authorize(caller: CallerIdentity, required: Set<NexusCapability>): Result<NexusGrant> {
            lastCaller = caller
            lastRequired = required
            return Result.success(nexusGrant())
        }

        override fun revoke(grantId: String) {
            revoked += grantId
        }
    }

    // ── 宿主授权模式（HOST_GRANT）────────────────────────────────────────

    @Test
    fun `宿主授权 - 取权成功则放行并携带归墟 grant`() {
        val authority = grantingAuthority()
        val h = Harness(authority) { true }
        val decision = h.gate.authorize(SessionAuthMode.HOST_GRANT, caller)
        val ok = decision as HostGrantDecision.Authorized
        assertEquals(SessionAuthMode.HOST_GRANT, ok.mode)
        assertEquals("nx-0123456789abcdef", ok.nexusGrant?.grantId)
        // 取权口径收到的就是调用方身份与会话所需能力（不放大、不改写）
        assertEquals(caller, authority.lastCaller)
        assertEquals(HostGrantGate.SESSION_REQUIRED_CAPS, authority.lastRequired)
    }

    @Test
    fun `宿主授权 - 宿主未装配归墟即 E_NEXUS_UNAVAILABLE`() {
        val h = Harness(authority = null) { true }
        val denied = h.gate.authorize(SessionAuthMode.HOST_GRANT, caller) as HostGrantDecision.Denied
        assertEquals("E_NEXUS_UNAVAILABLE", denied.code)
        assertEquals(HostGrantDeny.NEXUS_UNAVAILABLE, denied.reason)
        assertTrue(denied.humanReason.contains("升级宿主"))
    }

    @Test
    fun `宿主授权 - 缺少调用方身份即拒绝且不去取权`() {
        val authority = grantingAuthority()
        val h = Harness(authority) { true }
        val denied = h.gate.authorize(SessionAuthMode.HOST_GRANT, null) as HostGrantDecision.Denied
        assertEquals("E_NEXUS_DENIED", denied.code)
        assertNull("没有身份就不该发起取权", authority.lastCaller)
    }

    @Test
    fun `宿主授权 - 归墟取权失败则 E_NEXUS_DENIED 并带出原因`() {
        val h = Harness(denyingAuthority("归墟未就绪（Dead）")) { true }
        val denied = h.gate.authorize(SessionAuthMode.HOST_GRANT, caller) as HostGrantDecision.Denied
        assertEquals("E_NEXUS_DENIED", denied.code)
        assertEquals(HostGrantDeny.NEXUS_DENIED, denied.reason)
        assertTrue(denied.humanReason.contains("归墟未就绪（Dead）"))
    }

    @Test
    fun `宿主授权 - 取权口径抛异常也按拒绝处理，不穿透`() {
        val throwing = object : GrantAuthority {
            override fun authorize(caller: CallerIdentity, required: Set<NexusCapability>): Result<NexusGrant> =
                throw IllegalStateException("binder dead")

            override fun revoke(grantId: String) = Unit
        }
        val h = Harness(throwing) { true }
        val denied = h.gate.authorize(SessionAuthMode.HOST_GRANT, caller) as HostGrantDecision.Denied
        assertEquals("E_NEXUS_DENIED", denied.code)
        assertTrue(denied.humanReason.contains("binder dead"))
    }

    // ── 旧授权点（LEGACY_OWN_AUTH）与双读窗口 ───────────────────────────

    @Test
    fun `旧授权点 - 双读窗口内放行且不携带归墟 grant`() {
        val authority = grantingAuthority()
        val h = Harness(authority) { true }
        val ok = h.gate.authorize(SessionAuthMode.LEGACY_OWN_AUTH, caller) as HostGrantDecision.Authorized
        assertEquals(SessionAuthMode.LEGACY_OWN_AUTH, ok.mode)
        assertNull("旧授权点的授权动作在插件自己那边，宿主不代持 grant", ok.nexusGrant)
        assertNull("旧授权点不该发起宿主取权", authority.lastCaller)
    }

    @Test
    fun `旧授权点 - 窗口关闭即 E_PLUGIN_UPGRADE_REQUIRED`() {
        val h = Harness(authority = null) { false }
        val denied = h.gate.authorize(SessionAuthMode.LEGACY_OWN_AUTH, caller) as HostGrantDecision.Denied
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", denied.code)
        assertEquals(HostGrantDeny.PLUGIN_UPGRADE_REQUIRED, denied.reason)
        assertTrue("必须给出升级插件的人话提示", denied.humanReason.contains("升级插件"))
    }

    @Test
    fun `旧授权点 - 窗口判定抛异常按窗口已关闭处理`() {
        val h = Harness(authority = null) { error("version unknown") }
        val denied = h.gate.authorize(SessionAuthMode.LEGACY_OWN_AUTH, caller) as HostGrantDecision.Denied
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", denied.code)
    }

    @Test
    fun `窗口关闭不影响宿主授权模式`() {
        val authority = grantingAuthority()
        val h = Harness(authority) { false }
        val ok = h.gate.authorize(SessionAuthMode.HOST_GRANT, caller) as HostGrantDecision.Authorized
        assertNotNull(ok.nexusGrant)
    }

    // ── 审计与联动吊销 ───────────────────────────────────────────────────

    @Test
    fun `每次裁决都落审计 - 放行与拒绝都记`() {
        val revoked = mutableListOf<String>()
        val h = Harness(grantingAuthority(revoked)) { false }
        h.gate.authorize(SessionAuthMode.HOST_GRANT, caller)
        h.gate.authorize(SessionAuthMode.LEGACY_OWN_AUTH, caller)
        h.gate.authorize(SessionAuthMode.HOST_GRANT, null)
        assertEquals(3, h.audits.size)
        assertEquals(SessionAuthMode.HOST_GRANT, h.audits[0].second)
        assertEquals(caller, h.audits[0].third)
        assertTrue(h.audits[1].first is HostGrantDecision.Denied)
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", (h.audits[1].first as HostGrantDecision.Denied).code)
        assertNull(h.audits[2].third)
    }

    @Test
    fun `审计出口抛异常不影响裁决结果`() {
        val gate = HostGrantGate(
            authority = grantingAuthority(),
            dualReadWindowOpen = { true },
            audit = { _, _, _ -> error("disk full") },
        )
        assertTrue(gate.authorize(SessionAuthMode.HOST_GRANT, caller) is HostGrantDecision.Authorized)
    }

    @Test
    fun `会话回收联动吊销归墟 grant`() {
        val revoked = mutableListOf<String>()
        val gate = HostGrantGate(authority = grantingAuthority(revoked), dualReadWindowOpen = { true })
        gate.revoke("nx-0123456789abcdef")
        gate.revoke(null)
        assertEquals(listOf("nx-0123456789abcdef"), revoked)
    }

    @Test
    fun `未装配取权口径时联动吊销无事可做也不抛`() {
        HostGrantGate.unassembled().revoke("nx-0123456789abcdef")
    }

    // ── 授权模式推导 ─────────────────────────────────────────────────────

    @Test
    fun `授权模式由提供方 ownAuth 声明推导 - 未声明按宿主授权`() {
        assertEquals(SessionAuthMode.LEGACY_OWN_AUTH, SessionAuthMode.ofProviderOwnAuth(true))
        assertEquals(SessionAuthMode.HOST_GRANT, SessionAuthMode.ofProviderOwnAuth(false))
        assertEquals("索引里找不到提供方也不能当作插件自己会授权", SessionAuthMode.HOST_GRANT, SessionAuthMode.ofProviderOwnAuth(null))
    }

    @Test
    fun `未装配形态 - 旧授权点窗口恒开、宿主授权一律拒绝`() {
        val gate = HostGrantGate.unassembled()
        assertTrue(gate.authorize(SessionAuthMode.LEGACY_OWN_AUTH, caller) is HostGrantDecision.Authorized)
        val denied = gate.authorize(SessionAuthMode.HOST_GRANT, caller) as HostGrantDecision.Denied
        assertEquals("E_NEXUS_UNAVAILABLE", denied.code)
    }

    @Test
    fun `拒绝错误码与异常形态 - 人话可读`() {
        val denied = HostGrantDecision.Denied("E_NEXUS_DENIED", "宿主取权失败", HostGrantDeny.NEXUS_DENIED)
        val e = HostGrantDeniedException(denied)
        assertEquals("[E_NEXUS_DENIED] 宿主取权失败", e.message)
        assertEquals(denied, e.decision)
        assertEquals("E_PLUGIN_UPGRADE_REQUIRED", HostGrantDeny.PLUGIN_UPGRADE_REQUIRED.errorCode())
        assertEquals("E_NEXUS_UNAVAILABLE", HostGrantDeny.NEXUS_UNAVAILABLE.errorCode())
    }
}
