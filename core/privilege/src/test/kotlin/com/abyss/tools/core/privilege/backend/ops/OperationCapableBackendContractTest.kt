package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.AuthorizationHandle
import com.abyss.tools.core.privilege.backend.BackendMetadata
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.device.compat.CompatibilityStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-B · OperationCapableBackend 契约测试（FR-020：独立接口，不进 SPI 八方法）。
 *
 * P11-B 生产后端零实现（执行面接线 = P11-D）——契约由本测试先行钉死；
 * 「未实现扩展接口的后端行为」= 白名单轴恒空（见矩阵测试），本类另证：
 *  - 实现类白名单 ⊆ 目录全集（越权声明构造期即拒）；
 *  - 未声明操作执行 → fail-closed 拒绝；
 *  - 敌意参数到不了通道（ValidatedParams 唯一入口）；
 *  - 返回纯传输结果（语义判定归引擎）。
 */
class OperationCapableBackendContractTest {

    /** 契约测试桩：白名单可注入、执行面记录调用（P11-D 实现类的行为模板）。 */
    private class ContractStubBackend(
        private val supported: Set<String>,
        private val catalog: OperationCatalog,
    ) : OperationCapableBackend {

        val executedOps = mutableListOf<String>()

        override fun metadata(): BackendMetadata = BackendMetadata(
            id = "contract-stub", version = "1.0.0", track = BackendTrack.SHELL_CHANNEL,
            displayName = "契约桩", authMethods = listOf("测试"), deviceScope = "测试",
            systemScope = "测试", requiredPermissions = listOf("无"), riskLevel = "低",
            verificationStatus = CompatibilityStatus.THEORETICAL, sourceUrl = null,
            licenseState = "测试",
        )

        override fun checkCompatibility(profile: DeviceProfile, verdict: com.abyss.tools.core.device.compat.CompatVerdict) = true
        override fun requiredCapabilities(): Set<NexusCapability> = emptySet()
        override fun status(): BackendStatus = BackendStatus.AVAILABLE
        override suspend fun requestAuthorization() = Result.success(AuthorizationHandle(0L))
        override suspend fun verifyGrantedCapabilities() = Result.success(PrivilegeElevation.ADB_SHELL)
        override suspend fun revokeAuthorization() = Result.success(Unit)
        override suspend fun closeSession() = Result.success(Unit)

        override fun supportedOperations(): Set<String> = supported

        override suspend fun executeOperation(
            op: BackendOperationSpec,
            params: ValidatedParams,
            budget: ExecutionBudget,
        ): Result<ChannelOutcome> {
            // 契约①：白名单外操作必须拒绝（能力声明面 = 执行准入面）
            if (op.operationId !in supported) {
                return Result.failure(IllegalStateException("操作不在白名单：${op.operationId}"))
            }
            // 契约②：入参必须是已校验值对象（类型系统保证——非法参数无 ValidatedParams 形态）
            assertNotNull(params)
            // 契约③：预算合法（构造期校验兜底）
            assertTrue(budget.deadlineMs > 0)
            executedOps += op.operationId
            return Result.success(ChannelOutcome(0, "uid=2000(shell)", "", timedOut = false, truncated = false))
        }
    }

    private val catalog = OperationCatalog.createDefault()
    private val stub = ContractStubBackend(
        supported = setOf("identity-probe"), // ⊆ 目录全集
        catalog = catalog,
    )

    // ---- 契约：接口独立于 SPI（八方法零新增）----

    @Test fun operationCapableExtendsPrivilegeBackendButAddsNoSpiMethod() {
        // 实现类可作 PrivilegeBackend 消费（SPI 兼容）；扩展面经独立接口暴露
        val asSpi: PrivilegeBackend = stub
        assertEquals("contract-stub", asSpi.metadata().id)
        // JVM 会给 suspend 函数名追加混淆后缀（如 requestAuthorization-IoAF18A）——
        // 归一化剥离后对比（八方法名单零增删的判据不受编译器命名细节影响）
        val spiMethods = PrivilegeBackend::class.java.methods
            .map { it.name.substringBefore('-') }
            .toSet()
        // SPI 八方法原名单（P2-B/P4 定稿——零新增零删改）
        assertEquals(
            setOf(
                "metadata", "checkCompatibility", "requiredCapabilities", "status",
                "requestAuthorization", "verifyGrantedCapabilities", "revokeAuthorization", "closeSession",
            ),
            spiMethods - setOf("equals", "hashCode", "toString"),
        )
        // 扩展面不在 SPI 上
        assertFalse(spiMethods.contains("supportedOperations"))
        assertFalse(spiMethods.contains("executeOperation"))
    }

    // ---- 契约：白名单 ⊆ 目录 ----

    @Test fun whitelistMustBeSubsetOfCatalog() {
        // 越权声明（目录外操作）在装配层校验口径下必须被拒——契约桩自检：
        val declared = stub.supportedOperations()
        val catalogIds = catalog.all().map { it.operationId }.toSet()
        assertTrue("白名单越权：${declared - catalogIds}", (declared - catalogIds).isEmpty())
    }

    // ---- 契约：执行行为 ----

    @Test fun declaredOperationExecutesAsTransport() = runBlocking {
        val op = catalog.require("identity-probe")
        val params = op.params.validate(emptyMap()).getOrThrow()
        val result = stub.executeOperation(op, params, ExecutionBudget.READONLY_DEFAULT)
        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrThrow().exitCode)
        assertTrue(result.getOrThrow().exitZero)
        assertEquals(listOf("identity-probe"), stub.executedOps)
    }

    @Test fun undeclaredOperationFailsClosed() = runBlocking {
        // 后端未声明 identity-probe → 白名单外执行拒绝（绝不含糊成功）
        val narrow = ContractStubBackend(supported = emptySet(), catalog = catalog)
        val op = catalog.require("identity-probe")
        val params = op.params.validate(emptyMap()).getOrThrow()
        val result = narrow.executeOperation(op, params, ExecutionBudget.READONLY_DEFAULT)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("不在白名单"))
        assertTrue(narrow.executedOps.isEmpty())
    }

    @Test fun hostileParamsNeverReachChannel() = runBlocking {
        // 敌意参数在 schema 层被拒——ValidatedParams 不可构造，通道只见校验产物
        val schema = OperationParamsSchema(listOf(ParamSpec.Token("pkg")))
        val hostile = schema.validate(mapOf("pkg" to "a;rm -rf x"))
        assertTrue(hostile.isFailure)
        // 通道层零自由字符串：传给 executeOperation 的参数对象只能来自 validate
        val ok = schema.validate(mapOf("pkg" to "com.ok")).getOrThrow()
        assertEquals("com.ok", ok.token("pkg"))
    }

    // ---- 契约：预算与传输结果语义 ----

    @Test fun budgetValidatedAtConstruction() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ExecutionBudget(deadlineMs = 0, maxOutputBytes = 1)
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ExecutionBudget(deadlineMs = 1, maxOutputBytes = 0)
        }
    }

    @Test fun channelOutcomeHonestyBits() {
        // timedOut / truncated 任何一位置位 → exitZero 恒 false（超时 ≠ 成功）
        assertFalse(ChannelOutcome(0, "x", "", timedOut = true, truncated = false).exitZero)
        assertFalse(ChannelOutcome(0, "x", "", timedOut = false, truncated = true).exitZero)
        assertTrue(ChannelOutcome(0, "x", "", timedOut = false, truncated = false).exitZero)
        assertFalse(ChannelOutcome(1, "x", "", timedOut = false, truncated = false).exitZero)
    }
}
