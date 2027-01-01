package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.CallerIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** daemon 侧调用方鉴权（ADR-025）：以 Binder uid 反查为准，自报身份必须一致，拒绝落审计。 */
class NexusCallerAuthenticatorTest {

    private val host = CallerIdentity(uid = 10123, packageName = "com.abyss.tools", certDigest = "76:03:78")

    private val denials = mutableListOf<String>()

    private var now = 0L
    private var lookups = 0

    private fun authenticator(resolve: (Int) -> CallerIdentity?) = NexusCallerAuthenticator(
        resolve = { uid -> lookups++; resolve(uid) },
        deny = { denials += it },
        clock = { now },
    )

    @Test
    fun hostWithConsistentSelfReportIsVerified() {
        val verified = authenticator { uid -> if (uid == host.uid) host else null }
            .verify(host.uid, CallerIdentity(host.uid, host.packageName, "760378"))
        assertEquals(host, verified)
        assertTrue(denials.isEmpty())
    }

    @Test
    fun uidWithoutHostPackageIsDenied() {
        try {
            authenticator { null }.verify(2000, CallerIdentity(2000, "com.abyss.tools", host.certDigest))
            fail("shell uid 不应拿到身份")
        } catch (e: SecurityException) {
            assertEquals("调用方不是归墟宿主", e.message)
        }
        assertEquals(listOf("uid=2000 不是宿主包的持有者"), denials)
    }

    @Test
    fun selfReportedUidMustMatchBinderUid() {
        try {
            authenticator { uid -> if (uid == host.uid) host else null }
                .verify(host.uid, CallerIdentity(2000, host.packageName, host.certDigest))
            fail("自报 uid 不符应拒绝")
        } catch (e: SecurityException) {
            assertEquals("调用方 uid 与自报身份不符", e.message)
        }
        assertTrue(denials.single().startsWith("uid=${host.uid} 自报 uid=2000"))
    }

    @Test
    fun selfReportedPackageOrDigestMustMatchSystemRecord() {
        val auth = authenticator { uid -> if (uid == host.uid) host else null }
        try {
            auth.verify(host.uid, CallerIdentity(host.uid, "com.evil", host.certDigest))
            fail("冒牌包名应拒绝")
        } catch (e: SecurityException) {
            assertEquals("调用方自报身份与系统记录不符", e.message)
        }
        try {
            auth.verify(host.uid, CallerIdentity(host.uid, host.packageName, "deadbeef"))
            fail("证书摘要不符应拒绝")
        } catch (e: SecurityException) {
            assertEquals("调用方自报身份与系统记录不符", e.message)
        }
        assertEquals(2, denials.size)
    }

    @Test
    fun resolvedIdentityIsCachedPerUidUntilTtl() {
        val auth = authenticator { uid -> if (uid == host.uid) host else null }
        auth.verify(host.uid, host)
        auth.verify(host.uid, host)
        assertEquals(1, lookups)
        now = NexusCallerAuthenticator.DEFAULT_CACHE_TTL_MS
        val again = auth.verify(host.uid, host)
        assertEquals(2, lookups)
        assertSame(host, again)
    }

    @Test
    fun resolverReturningForeignUidIsTreatedAsUnknown() {
        try {
            authenticator { host }.verify(2000, CallerIdentity(2000, host.packageName, host.certDigest))
            fail("反查结果与调用方 uid 不符应拒绝")
        } catch (e: SecurityException) {
            assertEquals("调用方不是归墟宿主", e.message)
        }
    }
}
