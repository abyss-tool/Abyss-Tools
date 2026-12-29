package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.NexusCapability
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-002 元数据构造校验 + FR-003 注册表纪律 + A-003 Track B 零可执行。 */
class BackendRegistryTest {

    /** 最小合法元数据（缺项矩阵的基线）。 */
    private fun meta(
        id: String = "test-backend",
        track: BackendTrack = BackendTrack.EXISTING_ROOT,
        status: CompatibilityStatus = CompatibilityStatus.VERIFIED,
    ) = BackendMetadata(
        id = id, version = "1.0.0", track = track, displayName = "测试后端",
        authMethods = listOf("su"), deviceScope = "全部", systemScope = "仅授权设备",
        requiredPermissions = listOf("无"), riskLevel = "低",
        verificationStatus = status, sourceUrl = null, licenseState = "Apache-2.0",
    )

    /** 测试用后端（P4 真实实现落地前的装配桩——能力声明与状态可注入）。 */
    private class FakeBackend(
        private val m: BackendMetadata,
        private val statusValue: BackendStatus = BackendStatus.AVAILABLE,
    ) : PrivilegeBackend {
        override fun metadata() = m
        override fun checkCompatibility(profile: DeviceProfile, verdict: com.abyss.tools.core.device.compat.CompatVerdict) = true
        override fun requiredCapabilities(): Set<NexusCapability> = emptySet()
        override fun status(): BackendStatus = statusValue
        override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
        override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.NORMAL_APP)
        override suspend fun revokeAuthorization() = Result.success(Unit)
        override suspend fun closeSession() = Result.success(Unit)
    }

    // ---- FR-002 构造期全字段校验（缺项即拒）----

    @Test fun metadataMissingFieldIsRejected() {
        for (bad in listOf(
            { meta(id = "BAD_ID") },            // id 形态违规（大写）
            { meta(id = "") },                   // id 空
            { meta().copy(version = "") },
            { meta().copy(displayName = "") },
            { meta().copy(authMethods = emptyList()) },
            { meta().copy(deviceScope = "") },
            { meta().copy(systemScope = "") },
            { meta().copy(requiredPermissions = emptyList()) },
            { meta().copy(riskLevel = "") },
            { meta().copy(licenseState = "") },
        )) {
            try {
                bad()
                throw AssertionError("缺项元数据应被拒")
            } catch (e: IllegalArgumentException) {
                // expected：构造期 require 拒绝
            }
        }
    }

    @Test fun forbiddenVerificationStatusIsRejected() {
        // UNTESTED / PATCHED 是运行时产物，不是后端维护者验证口径——拒
        for (s in listOf(CompatibilityStatus.UNTESTED, CompatibilityStatus.PATCHED)) {
            try {
                meta(status = s)
                throw AssertionError("禁携状态 $s 应被拒")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test fun trackBPlaceholderCannotClaimVerified() {
        // Track B 红线（FR-003 / RM-007 §4）：四关未过不得 VERIFIED
        try {
            meta(track = BackendTrack.TEMPORARY_ROOT_RESEARCH, status = CompatibilityStatus.VERIFIED)
            throw AssertionError("Track B 占位禁携 VERIFIED 应被拒")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    // ---- FR-003 注册表纪律 ----

    @Test fun registerQueryUnregisterLifecycle() {
        val registry = BackendRegistry()
        val backend = FakeBackend(meta(id = "root-su"))
        assertTrue(registry.register(backend))
        assertNotNull(registry.find("root-su"))
        assertTrue(registry.isRegistered("root-su"))
        assertEquals(1, registry.size)
        assertTrue(registry.unregister("root-su"))
        assertNull(registry.find("root-su"))
        assertFalse(registry.isRegistered("root-su"))
        assertFalse(registry.unregister("root-su")) // 幂等：再注销 false
    }

    @Test fun duplicateRegistrationIsRejected() {
        // 防重复注册：同 id 二次注册拒绝，首个注册不被覆盖（防状态污染）
        val registry = BackendRegistry()
        val first = FakeBackend(meta(id = "root-su"))
        val second = FakeBackend(meta(id = "root-su"))
        assertTrue(registry.register(first))
        assertFalse(registry.register(second))
        assertEquals(first, registry.find("root-su"))
    }

    @Test fun emptyRegistryIsFailClosed() {
        // 空注册表 fail-closed：无可用后端 ≠ 全部允许——未注册恒 miss
        val registry = BackendRegistry()
        assertEquals(0, registry.size)
        assertNull(registry.find("anything"))
        assertFalse(registry.isRegistered("anything"))
        assertTrue(registry.all().isEmpty())
    }

    @Test fun trackEnumerationSeparatesDualTrack() {
        // 双轨分离（ADR-023 D-1）；Track B 占位禁携 VERIFIED → THEORETICAL
        val registry = BackendRegistry()
        registry.register(FakeBackend(meta(id = "root-su", track = BackendTrack.EXISTING_ROOT)))
        registry.register(
            FakeBackend(
                meta(
                    id = "research-x",
                    track = BackendTrack.TEMPORARY_ROOT_RESEARCH,
                    status = CompatibilityStatus.THEORETICAL,
                ),
            ),
        )
        assertEquals(listOf("root-su"), registry.byTrack(BackendTrack.EXISTING_ROOT).map { it.metadata().id })
        assertEquals(listOf("research-x"), registry.byTrack(BackendTrack.TEMPORARY_ROOT_RESEARCH).map { it.metadata().id })
    }

    @Test fun concurrentRegistrationIsSafe() {
        // 并发注册同一 id：恰一个成功（防重复注册的并发面）
        val registry = BackendRegistry()
        val threads = (1..8).map { i ->
            Thread { registry.register(FakeBackend(meta(id = "concurrent-backend"))) }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertEquals(1, registry.size)
    }

    // ---- A-003 Track B 占位零可执行 ----

    @Test fun researchBackendsAreMetadataOnlyWithConstantStatus() = runBlocking {
        val research = com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS
        assertEquals(4, research.size) // RM-007 四条路线
        for (b in research) {
            val m = b.metadata()
            assertEquals(BackendTrack.TEMPORARY_ROOT_RESEARCH, m.track)
            assertEquals(BackendStatus.REGISTERED, b.status()) // 恒 REGISTERED（非 AVAILABLE）
            assertTrue(m.verificationStatus != CompatibilityStatus.VERIFIED)
            // 零可执行：一切可执行方法 fail-closed 拒绝（A-003）
            assertTrue(b.requestAuthorization().isFailure)
            assertTrue(b.verifyGrantedCapabilities().isFailure)
            assertTrue(b.revokeAuthorization().isFailure)
            assertTrue(b.closeSession().isFailure)
            // 能力位零声明（Q-25：PERSISTENT_SESSION 未实测不得声明）
            assertTrue(b.requiredCapabilities().isEmpty())
        }
    }

    @Test fun researchBackendIdsMatchRm007() {
        // RM-007 四路线 id（Stellar 命名消歧：research- 前缀 + -private 后缀）
        val ids = com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS.map { it.metadata().id }
        assertEquals(
            setOf("research-ghostlock", "research-dirtyfrag", "research-ghostkey", "research-stellar-private"),
            ids.toSet(),
        )
    }

    @Test fun researchBackendsRegisteredInRegistry() {
        // 装配语义（:app 同款）：注册后组合层桥接查询可见
        val registry = BackendRegistry()
        com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS.forEach(registry::register)
        assertTrue(registry.isRegistered("research-ghostlock"))
        assertEquals(4, registry.size)
    }
}
