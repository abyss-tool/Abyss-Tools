package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.AdaptationRecordQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusStartSpec
import com.abyss.tools.core.privilege.backend.BackendRegistry
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine.RejectionKind
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-D · F-4 独立审查遗留 NOTE 的关闭测试。
 *
 * NOTE-1（apkPath 等值断言）：安全不变量 = **root 身份启动的 app_process 的类路径
 * 必须恰好是本 APK**（否则构成以 root 执行任意代码的通道）。断言在引擎阶段 0
 * （早于用户确认、早于任何 su 调用）；路径规范化只做字符串层（折叠 `/`、丢 `.`、
 * 忽略末尾 `/`），`..` 段与相对路径直接非法；符号链接不解析（两侧同源同串）。
 *
 * NOTE-2（结构化穷尽 when）：载荷前置校验对 `RootOperation` × `OperationPayload`
 * 穷尽分支、无 `else → 放行` 兜底；新增状态必须显式处理——枚举全组合对照表
 * 钉死「任何未显式允许的组合都是阶段 0 拒绝且零确认调用」。
 */
class PrivilegeExecutionEnginePayloadInvariantTest {

    private companion object {
        const val HOST_APK = "/data/app/~~Xk3abc==/com.abyss.tools-xyz==/base.apk"
        const val NOW = 1_767_229_200_000L
    }

    private class MemStore : ExecutionSessionStore {
        val sessions = CopyOnWriteArrayList<ExecutionSession>()
        override fun append(session: ExecutionSession): Result<Unit> {
            sessions += session
            return Result.success(Unit)
        }

        override fun recent(limit: Int): List<ExecutionSession> = sessions.takeLast(limit).reversed()
        override fun recoverIncomplete(): List<ExecutionSession> = emptyList()
    }

    private class RecordingExecutor : OperationPayloadExecutor {
        val calls = AtomicInteger(0)
        override suspend fun execute(payload: OperationPayload): Result<Unit> {
            calls.incrementAndGet()
            return Result.success(Unit)
        }
    }

    private val rootReadbacks: (String) -> Result<RootShellOutcome> = { cmd ->
        when (cmd) {
            "id" -> Result.success(RootShellOutcome(0, "uid=0(root) gid=0(root)", "", false))
            "id -Z" -> Result.success(RootShellOutcome(0, "u:r:magisk:s0", "", false))
            "grep CapEff /proc/self/status" -> Result.success(RootShellOutcome(0, "CapEff:\tffffffffffffffff", "", false))
            else -> Result.success(RootShellOutcome(127, "", "", false))
        }
    }

    private fun device() = DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = NOW, fieldNotes = emptyMap(),
    )

    private fun verifiedRecords() = listOf(
        CompatProfile(
            profileId = "p-root", manufacturer = "Google", model = null, fingerprintPattern = null,
            apiLevelMin = null, apiLevelMax = null, kernelBuild = null, patchedAfter = null,
            adapterId = RootSuBackend.BACKEND_ID, adapterVersion = "1.0.0",
            status = CompatibilityStatus.VERIFIED, verificationDate = "2027-01-01", notes = null,
        ),
    )

    private fun verdicts(records: List<CompatProfile>) = CompatComposer.compose(
        device(), records, DataSource.RemoteCurrent(1),
        AdapterRegistryQuery { it == RootSuBackend.BACKEND_ID },
        AdaptationRecordQuery { _, _ -> false },
    ) { NOW }

    private fun compliantSpec(apkPath: String = HOST_APK) = NexusStartSpec(
        apkPath = apkPath,
        bootEnv = BootEnv(preserved = setOf(BootEnv.BOOTCLASSPATH), removed = setOf(BootEnv.CLASSPATH), source = BootEnvSource.INHERITED),
    )

    private inner class Harness(apkPathPolicy: ApkPathPolicy?) {
        val executor = RecordingExecutor()
        val store = MemStore()
        val audits = CopyOnWriteArrayList<ExecutionSession>()
        val registry = BackendRegistry().apply {
            register(
                RootSuBackend(
                    object : RootExecChannel {
                        override suspend fun exec(command: String, timeoutMs: Long) = rootReadbacks(command)
                    },
                    { RootAvailabilityProbe.evaluate(RootAvailabilityProbe.RootProbeInputs("/system/bin/su", emptySet())) },
                ),
            )
        }

        /** 确认门调用计数（阶段 0 拒绝必须零调用——坏载荷不打扰用户）。 */
        val confirmCalls = AtomicInteger(0)

        val engine = PrivilegeExecutionEngine(
            registry = registry, sessionStore = store, audit = { audits += it }, clockMs = { NOW },
            payloadExecutor = executor, apkPathPolicy = apkPathPolicy,
        )

        fun request(
            operation: RootOperation,
            payload: OperationPayload?,
        ) = PrivilegeExecutionEngine.ExecutionRequest(
            operation = operation,
            backendId = RootSuBackend.BACKEND_ID,
            deviceProfile = device(),
            compatVerdicts = verdicts(verifiedRecords()),
            compatRecords = verifiedRecords(),
            userConfirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ ->
                confirmCalls.incrementAndGet()
                true
            },
            deviceDigest = "digest",
            payload = payload,
        )
    }

    // ── ApkPathInvariant 纯函数 ────────────────────────────────────────────

    @Test fun apkPathInvariantAcceptsEquivalentSpellings() {
        // 合法路径不得被误拒：末尾斜杠 / 连续斜杠 / `.` 段 均为同一包路径的等价表达
        assertTrue(ApkPathInvariant.check(HOST_APK, HOST_APK) is ApkPathInvariant.Check.Match)
        assertTrue(ApkPathInvariant.check("$HOST_APK/", HOST_APK) is ApkPathInvariant.Check.Match)
        assertTrue(ApkPathInvariant.check("/data/app//com.abyss.tools-abc/base.apk", "/data/app/com.abyss.tools-abc/base.apk") is ApkPathInvariant.Check.Match)
        assertTrue(ApkPathInvariant.check("/data/app/./com.abyss.tools-abc/base.apk", "/data/app/com.abyss.tools-abc/base.apk") is ApkPathInvariant.Check.Match)
    }

    @Test fun apkPathInvariantRejectsConfusion() {
        // 路径混淆：指向其他 APK / 其他包目录 / 前缀相似——一律 Mismatch（拒绝）
        assertTrue(ApkPathInvariant.check(HOST_APK, "/data/app/~~Xk3abc==/com.evil-1==/base.apk") is ApkPathInvariant.Check.Mismatch)
        assertTrue(ApkPathInvariant.check(HOST_APK, HOST_APK.replace("base.apk", "base.APK")) is ApkPathInvariant.Check.Mismatch)
        assertTrue(ApkPathInvariant.check(HOST_APK, "/data/app/~~Xk3abc==/com.abyss.tools-xyz==/base.apk/../base.apk") is ApkPathInvariant.Check.IllegalActual)
    }

    @Test fun apkPathInvariantRejectsTraversalRelativeAndBlank() {
        assertTrue(ApkPathInvariant.check(HOST_APK, "data/app/base.apk") is ApkPathInvariant.Check.IllegalActual)
        assertTrue(ApkPathInvariant.check(HOST_APK, "/") is ApkPathInvariant.Check.IllegalActual)
        assertTrue(ApkPathInvariant.check(HOST_APK, "") is ApkPathInvariant.Check.IllegalActual)
        assertTrue(ApkPathInvariant.check(HOST_APK, "/data/app/../base.apk") is ApkPathInvariant.Check.IllegalActual)
        assertTrue(ApkPathInvariant.check(HOST_APK, "/data/app/..") is ApkPathInvariant.Check.IllegalActual)
    }

    @Test fun apkPathInvariantRejectsUntrustedHostFact() {
        // 宿主事实源自身非法 → 拒绝（不猜）：相对 / 空 / 含 `..`
        assertTrue(ApkPathInvariant.check("base.apk", HOST_APK) is ApkPathInvariant.Check.IllegalExpected)
        assertTrue(ApkPathInvariant.check("", HOST_APK) is ApkPathInvariant.Check.IllegalExpected)
        assertTrue(ApkPathInvariant.check("/data/app/../x", HOST_APK) is ApkPathInvariant.Check.IllegalExpected)
    }

    // ── 引擎阶段 0：等值断言 ────────────────────────────────────────────────

    @Test fun matchingApkPathPassesStageZeroAndCompletesLoop() = runTest {
        val h = Harness(ApkPathPolicy { "$HOST_APK/" }) // 宿主报告带末尾斜杠——规范化后等值
        val r = h.engine.execute(h.request(RootOperation.NEXUS_DAEMON_START, OperationPayload.NexusDaemonStart(compliantSpec())))
        assertTrue(r is PrivilegeExecutionEngine.ExecutionResult.Success)
        assertEquals(1, h.executor.calls.get())
        assertEquals(1, h.confirmCalls.get())
    }

    @Test fun mismatchedApkPathRejectedBeforeAnyConfirmation() = runTest {
        val h = Harness(ApkPathPolicy { HOST_APK })
        val r = h.engine.execute(
            h.request(
                RootOperation.NEXUS_DAEMON_START,
                OperationPayload.NexusDaemonStart(compliantSpec("/data/app/~~Xk3abc==/com.evil-1==/base.apk")),
            ),
        )
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(RejectionKind.OPERATION_PAYLOAD_INVALID, rej.reason)
        assertTrue(rej.humanDetail.contains("不一致"))
        assertEquals("阶段 0 拒绝——用户确认零调用", 0, h.confirmCalls.get())
        assertEquals("执行器零提交", 0, h.executor.calls.get())
        assertEquals(1, h.audits.size) // 拒绝同样落会话 + 审计
    }

    @Test fun traversalApkPathRejectedBeforeAnyConfirmation() = runTest {
        val h = Harness(ApkPathPolicy { HOST_APK })
        val r = h.engine.execute(
            h.request(
                RootOperation.NEXUS_DAEMON_START,
                OperationPayload.NexusDaemonStart(compliantSpec("$HOST_APK/../../other.apk")),
            ),
        )
        assertEquals(RejectionKind.OPERATION_PAYLOAD_INVALID, (r as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason)
        assertTrue(r.humanDetail.contains("非法"))
        assertEquals(0, h.confirmCalls.get())
    }

    @Test fun missingApkPathPolicyFailsClosed() = runTest {
        // 事实源未接线 → 无法确认「类路径 = 本 APK」→ 拒绝（绝不默认放行）
        val h = Harness(apkPathPolicy = null)
        val r = h.engine.execute(h.request(RootOperation.NEXUS_DAEMON_START, OperationPayload.NexusDaemonStart(compliantSpec())))
        assertEquals(RejectionKind.OPERATION_PAYLOAD_INVALID, (r as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason)
        assertTrue(r.humanDetail.contains("未接线"))
        assertEquals(0, h.confirmCalls.get())
        assertEquals(0, h.executor.calls.get())
    }

    @Test fun nullHostPathFailsClosed() = runTest {
        val h = Harness(ApkPathPolicy { null })
        val r = h.engine.execute(h.request(RootOperation.NEXUS_DAEMON_START, OperationPayload.NexusDaemonStart(compliantSpec())))
        assertEquals(RejectionKind.OPERATION_PAYLOAD_INVALID, (r as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason)
        assertTrue(r.humanDetail.contains("不可得"))
        assertEquals(0, h.executor.calls.get())
    }

    // ── NOTE-2：结构化穷尽——全组合对照表 ───────────────────────────────────

    /** 编译期穷尽证明：本 when 无 else——新增 OperationPayload 子类型即编译失败（NOTE-2）。 */
    private fun describe(payload: OperationPayload): String = when (payload) {
        is OperationPayload.NexusDaemonStart -> "NexusDaemonStart"
    }

    @Test fun payloadTypesArePinnedToReviewedSet() {
        assertEquals("NexusDaemonStart", describe(OperationPayload.NexusDaemonStart(compliantSpec())))
        assertEquals(2, RootOperation.entries.size)
    }

    @Test fun everyOperationPayloadCombinationHasExplicitOutcome() = runTest {
        val payloads: List<Pair<String, OperationPayload?>> = listOf(
            "无载荷" to null,
            "NexusDaemonStart(合规)" to OperationPayload.NexusDaemonStart(compliantSpec()),
            "NexusDaemonStart(apkPath 混淆)" to OperationPayload.NexusDaemonStart(compliantSpec("/data/app/other.apk")),
            "NexusDaemonStart(环境不合规)" to OperationPayload.NexusDaemonStart(
                NexusStartSpec(
                    apkPath = HOST_APK,
                    bootEnv = BootEnv(preserved = emptySet(), removed = setOf(BootEnv.BOOTCLASSPATH), source = BootEnvSource.INHERITED),
                ),
            ),
        )
        // 显式期望表：每个组合都必须登记（true = 允许进入闭环；false = 阶段 0 拒绝）
        val expected: Map<Pair<String, String>, Boolean> = mapOf(
            ("identity-probe" to "无载荷") to true,
            ("identity-probe" to "NexusDaemonStart(合规)") to false,
            ("identity-probe" to "NexusDaemonStart(apkPath 混淆)") to false,
            ("identity-probe" to "NexusDaemonStart(环境不合规)") to false,
            ("nexus-daemon-start" to "无载荷") to false,
            ("nexus-daemon-start" to "NexusDaemonStart(合规)") to true,
            ("nexus-daemon-start" to "NexusDaemonStart(apkPath 混淆)") to false,
            ("nexus-daemon-start" to "NexusDaemonStart(环境不合规)") to false,
        )
        assertEquals("期望表须覆盖全部组合", RootOperation.entries.size * payloads.size, expected.size)
        for (op in RootOperation.entries) {
            for ((label, payload) in payloads) {
                val h = Harness(ApkPathPolicy { HOST_APK })
                val r = h.engine.execute(h.request(op, payload))
                val key = op.operationId to label
                assertTrue("组合 $key 未登记期望表（新增操作 / 载荷须显式裁定）", key in expected)
                if (expected.getValue(key)) {
                    assertTrue("$key 应进入闭环并成功（夹具全绿）", r is PrivilegeExecutionEngine.ExecutionResult.Success)
                } else {
                    val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
                    assertEquals("$key 须阶段 0 拒绝", RejectionKind.OPERATION_PAYLOAD_INVALID, rej.reason)
                    assertEquals("$key 拒绝须零确认调用", 0, h.confirmCalls.get())
                }
            }
        }
    }

    @Test fun customMainClassOrNiceNameRejectedBeforeConfirmation() = runTest {
        val h = Harness(ApkPathPolicy { HOST_APK })
        for (spec in listOf(compliantSpec().copy(mainClass = "com.evil.Main"), compliantSpec().copy(niceName = "system_server"))) {
            val r = h.engine.execute(h.request(RootOperation.NEXUS_DAEMON_START, OperationPayload.NexusDaemonStart(spec)))
            assertEquals(RejectionKind.OPERATION_PAYLOAD_INVALID, (r as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason)
        }
        assertEquals(0, h.confirmCalls.get())
        assertEquals(0, h.executor.calls.get())
    }

    @Test fun identityProbeRejectsDaemonPayloadEvenWhenValid() = runTest {
        // 操作 ↔ 载荷交叉：只读诊断操作不得夹带 daemon 启动载荷（免审执行面）
        val h = Harness(ApkPathPolicy { HOST_APK })
        val r = h.engine.execute(h.request(RootOperation.IDENTITY_PROBE, OperationPayload.NexusDaemonStart(compliantSpec())))
        assertEquals(RejectionKind.OPERATION_PAYLOAD_INVALID, (r as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason)
        assertEquals(0, h.executor.calls.get())
    }
}
