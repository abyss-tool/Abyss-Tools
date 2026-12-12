package com.abyss.tools.core.privilege

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** N-NXS-002 / V-004/V-005：证书级授权、TTL、吊销与拒绝矩阵。 */
class NexusGrantIssuerTest {

    private val certA = "9f".repeat(32)
    private val certB = "aa".repeat(32)

    private fun issuer(now: Long = 1_000_000L, ttl: Long = NexusGrantIssuer.DEFAULT_TTL_MS) =
        NexusGrantIssuer(
            clock = { now },
            ttlMs = ttl,
            randomHex16 = { "0123456789abcdef" },
        )

    private val caller = CallerIdentity(uid = 10234, packageName = "com.abyss.tools", certDigest = certA)

    @Test
    fun `签发成功 - grantId 形态与能力集透传`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS))
        assertEquals("nx-0123456789abcdef", grant.grantId)
        assertEquals(certA, grant.certDigest)
        assertEquals(10234, grant.uid)
        assertEquals("com.abyss.tools", grant.packageName)
        assertEquals(setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS), grant.capabilities)
        assertEquals(1_000_000L, grant.issuedAtEpochMs)
    }

    @Test
    fun `坏身份四类全部拒绝`() {
        val issuer = issuer()
        val bad = listOf(
            caller.copy(certDigest = "not-a-digest"),
            caller.copy(uid = -1),
            caller.copy(packageName = "  "),
        )
        bad.forEach { badCaller ->
            try {
                issuer.issue(badCaller, setOf(NexusCapability.REMOTE_BINDER))
                fail("应当拒绝坏身份：$badCaller")
            } catch (e: NexusGrantException) {
                assertTrue(e.message!!.isNotBlank())
            }
        }
        try {
            issuer.issue(caller, emptySet())
            fail("空能力集应当拒绝")
        } catch (e: NexusGrantException) {
            assertEquals(GrantErrorCode.BAD_CAP, e.code)
        }
    }

    @Test
    fun `消费成功 - 证书 uid TTL 能力全命中`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER, NexusCapability.NEW_PROCESS))
        val result = issuer.consume(
            grant = grant,
            caller = caller,
            required = setOf(NexusCapability.REMOTE_BINDER),
            nowEpochMs = 1_000_001L,
        )
        assertTrue(result.isSuccess)
    }

    @Test
    fun `证书不符 - 拒绝 CERT_MISMATCH`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER))
        val result = issuer.consume(
            grant,
            caller.copy(certDigest = certB),
            setOf(NexusCapability.REMOTE_BINDER),
            1_000_001L,
        )
        assertEquals(GrantErrorCode.CERT_MISMATCH, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `uid 不符 - 拒绝 UID_MISMATCH`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER))
        val result = issuer.consume(grant, caller.copy(uid = 99999), setOf(NexusCapability.REMOTE_BINDER), 1_000_001L)
        assertEquals(GrantErrorCode.UID_MISMATCH, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `过期 - 拒绝 EXPIRED`() {
        val issuer = issuer(now = 1_000_000L, ttl = 1_000L)
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER))
        val result = issuer.consume(grant, caller, setOf(NexusCapability.REMOTE_BINDER), 1_001_000L)
        assertEquals(GrantErrorCode.EXPIRED, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `能力不足 - 拒绝 INSUFFICIENT_CAPS`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER))
        val result = issuer.consume(grant, caller, setOf(NexusCapability.HOOK_SANDBOX), 1_000_001L)
        assertEquals(GrantErrorCode.INSUFFICIENT_CAPS, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `吊销即时失效 - 重复吊销返回 false`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER))
        assertTrue(issuer.revoke(grant.grantId))
        assertFalse(issuer.revoke(grant.grantId))
        val result = issuer.consume(grant, caller, setOf(NexusCapability.REMOTE_BINDER), 1_000_001L)
        assertEquals(GrantErrorCode.REVOKED, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `未知 grantId - 拒绝 NOT_ISSUED`() {
        val issuer = issuer()
        val forged = NexusGrant(
            grantId = "nx-0123456789abcdef",
            certDigest = certA,
            uid = 10234,
            packageName = "com.abyss.tools",
            capabilities = setOf(NexusCapability.REMOTE_BINDER),
            issuedAtEpochMs = 1_000_000L,
            ttlMs = 60_000L,
        )
        val result = issuer.consume(forged, caller, setOf(NexusCapability.REMOTE_BINDER), 1_000_001L)
        assertEquals(GrantErrorCode.NOT_ISSUED, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `伪造高能力 grant - 以签发记录为准拒绝`() {
        val issuer = issuer()
        val grant = issuer.issue(caller, setOf(NexusCapability.REMOTE_BINDER))
        val forged = grant.copy(capabilities = setOf(NexusCapability.REMOTE_BINDER, NexusCapability.HOOK_SANDBOX))
        val result = issuer.consume(forged, caller, setOf(NexusCapability.HOOK_SANDBOX), 1_000_001L)
        assertEquals(GrantErrorCode.INSUFFICIENT_CAPS, (result.exceptionOrNull() as NexusGrantException).code)
    }

    @Test
    fun `TTL 上限 10 分钟 - 超限构造即拒`() {
        try {
            issuer(ttl = NexusGrantIssuer.MAX_TTL_MS + 1)
            fail("超限 TTL 应当抛 IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("上限"))
        }
    }
}
