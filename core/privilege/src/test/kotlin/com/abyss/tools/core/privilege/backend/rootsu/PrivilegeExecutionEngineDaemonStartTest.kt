package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.BootEnvSource
import com.abyss.tools.core.privilege.NexusStartSpec
import com.abyss.tools.core.privilege.backend.BackendRegistry
import com.abyss.tools.core.privilege.backend.rootsu.ApkPathPolicy
import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-C · F-4 · `nexus-daemon-start` 引擎闭环专项回归测试。
 *
 * 登记表 §4「必需回归测试」逐条：确认门拒绝 → 不启动；断言失败 → 不启动；
 * 成功路径会话记录断言；daemon 激活冒烟（模拟器无 root → 如实 UNAVAILABLE，
 * 见 :app androidTest）；授权链旁路销除（执行器唯一调用点 = 引擎闭环内）。
 * 方案审查轮（M1/m2/m6）补充：合法 bootEnv 变体放行、载荷不匹配拒绝落会话、
 * 双向互斥、INCOMPLETE、审计行内容、执行串前缀锚。
 */
class PrivilegeExecutionEngineDaemonStartTest {

    /** 夹具 APK 路径（spec 与宿主事实源同源——NOTE-1 等值断言的合法基线）。 */
    private companion object { const val TEST_APK_PATH = "/data/app/com.abyss.tools-abc/base.apk" }

    private val now = 1_767_052_800_000L
    private val digest = "0123456789abcdef"

    private fun device() = DeviceProfile(
        manufacturer = "Google", model = "redfin", device = "redfin", product = "redfin",
        brand = "google", socManufacturer = null, socModel = null,
        abis = listOf("arm64-v8a"), apiLevel = 33, releaseVersion = "13",
        fingerprint = "google/redfin/redfin:13/T:user/release-keys",
        kernelVersion = KernelVersion(6, 1, 75, "6.1.75"),
        securityPatch = "2026-10-05", selinux = SelinuxState.ENFORCING,
        bootloaderLocked = null, probedAtEpochMs = now, fieldNotes = emptyMap(),
    )

    private fun verifiedRecords() = listOf(
        CompatProfile(
            profileId = "p-1", manufacturer = "Google", model = null, fingerprintPattern = null,
            apiLevelMin = null, apiLevelMax = null, kernelBuild = null, patchedAfter = null,
            adapterId = RootSuBackend.BACKEND_ID, adapterVersion = "1.0.0",
            status = com.abyss.tools.core.device.compat.CompatibilityStatus.VERIFIED,
            verificationDate = null, notes = null,
        ),
    )

    private fun verdicts(records: List<CompatProfile>) = CompatComposer.compose(
        device(), records, DataSource.RemoteCurrent(3),
        AdapterRegistryQuery { it == RootSuBackend.BACKEND_ID },
        com.abyss.tools.core.device.compose.AdaptationRecordQuery { _, _ -> false },
    ) { now }

    private class MockChannel(var onExec: (String) -> Result<RootShellOutcome>) : RootExecChannel {
        override suspend fun exec(command: String, timeoutMs: Long): Result<RootShellOutcome> = onExec(command)
    }

    private class MemStore : ExecutionSessionStore {
        val sessions = CopyOnWriteArrayList<ExecutionSession>()
        override fun append(session: ExecutionSession): Result<Unit> {
            sessions += session
            return Result.success(Unit)
        }
        override fun recent(limit: Int): List<ExecutionSession> = sessions.takeLast(limit).reversed()
        override fun recoverIncomplete(): List<ExecutionSession> = sessions.filter { it.outcome == ExecutionSession.Outcome.INCOMPLETE }
        fun terminal(): List<ExecutionSession> {
            val last = LinkedHashMap<String, ExecutionSession>()
            sessions.forEach { last[it.sessionId] = it }
            return last.values.toList()
        }
    }

    /** 合规启动规格（BOOTCLASSPATH 保留 / 仅 unset CLASSPATH——ADR-020 D-5）。 */
    private fun spec(
        preserved: Set<String> = setOf(BootEnv.BOOTCLASSPATH),
        removed: Set<String> = setOf(BootEnv.CLASSPATH),
    ) = NexusStartSpec(
        apkPath = TEST_APK_PATH,
        bootEnv = BootEnv(preserved = preserved, removed = removed, source = BootEnvSource.INHERITED),
    )

    /** 三重拒绝零提交（审查轮强调保留的「零调用」断言形态）。 */
    private class RecordingExecutor(var result: Result<Unit> = Result.success(Unit)) : OperationPayloadExecutor {
        val calls = AtomicInteger(0)
        val payloads = CopyOnWriteArrayList<OperationPayload>()
        override suspend fun execute(payload: OperationPayload): Result<Unit> {
            calls.incrementAndGet()
            payloads += payload
            return result
        }
    }

    private fun readbacks(
        idOut: String = "uid=0(root) gid=0(root)",
        selinuxOut: String? = "u:r:magisk:s0",
        capOut: String? = "CapEff:\tffffffffffffffff",
        authExit: Int = 0,
        verifyIdOut: String? = null,
    ): (String) -> Result<RootShellOutcome> {
        var authorized = false
        return { cmd ->
            when (cmd) {
                "id" -> {
                    if (!authorized) {
                        authorized = authExit == 0
                        Result.success(
                            if (authExit == 0) RootShellOutcome(0, idOut, "", false)
                            else RootShellOutcome(authExit, "", "", false),
                        )
                    } else {
                        // 断言阶段独立脚本（授权后被撤销 / 身份漂移场景）
                        verifyIdOut?.let { Result.success(RootShellOutcome(0, it, "", false)) }
                            ?: Result.success(RootShellOutcome(0, idOut, "", false))
                    }
                }
                "id -Z" -> selinuxOut?.let { Result.success(RootShellOutcome(0, it, "", false)) }
                    ?: Result.success(RootShellOutcome(1, "", "", false))
                "grep CapEff /proc/self/status" -> capOut?.let { Result.success(RootShellOutcome(0, it, "", false)) }
                    ?: Result.success(RootShellOutcome(1, "", "", false))
                else -> Result.success(RootShellOutcome(127, "", "", false))
            }
        }
    }

    private class Harness(
        val executor: RecordingExecutor,
        val store: MemStore = MemStore(),
        val audits: MutableList<ExecutionSession> = CopyOnWriteArrayList(),
        val registry: BackendRegistry = BackendRegistry(),
        // P11-D（NOTE-1）：宿主包代码路径事实源——与本测试夹具 spec 的 apkPath 同源
        apkPathPolicy: ApkPathPolicy = ApkPathPolicy { TEST_APK_PATH },
    ) {
        val engine = PrivilegeExecutionEngine(
            registry = registry,
            sessionStore = store,
            audit = { audits += it },
            clockMs = { 1_767_052_900_000L },
            payloadExecutor = executor,
            apkPathPolicy = apkPathPolicy,
        )
    }

    private fun registeredHarness(
        onExec: (String) -> Result<RootShellOutcome>,
        executor: RecordingExecutor = RecordingExecutor(),
    ): Harness {
        val h = Harness(executor)
        h.registry.register(
            RootSuBackend(
                MockChannel(onExec),
                {
                    RootAvailabilityProbe.evaluate(
                        RootAvailabilityProbe.RootProbeInputs("/system/bin/su", emptySet()),
                    )
                },
            ),
        )
        return h
    }

    private fun request(
        h: Harness,
        spec: NexusStartSpec = spec(),
        payload: OperationPayload? = OperationPayload.NexusDaemonStart(spec),
        confirmation: PrivilegeExecutionEngine.UserConfirmation =
            PrivilegeExecutionEngine.UserConfirmation { _, _ -> true },
        records: List<CompatProfile> = verifiedRecords(),
        profile: DeviceProfile? = device(),
        operation: RootOperation = RootOperation.NEXUS_DAEMON_START,
    ) = PrivilegeExecutionEngine.ExecutionRequest(
        operation = operation,
        backendId = RootSuBackend.BACKEND_ID,
        deviceProfile = profile,
        compatVerdicts = verdicts(records),
        compatRecords = records,
        userConfirmation = confirmation,
        deviceDigest = digest,
        payload = payload,
    )

    // ---- 三重拒绝：确认门 / su 授权 / 身份断言——零提交 ----

    @Test
    fun userDeniedNeverSubmitsPayload() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(
            request(h, confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> false }),
        )
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.USER_DENIED, rej.reason)
        assertEquals(0, h.executor.calls.get())
        assertEquals(PrivilegeEnginePhase.PERMISSION_DENIED, rej.phase)
    }

    @Test
    fun suDeniedNeverSubmitsPayload() = runTest {
        val h = registeredHarness(readbacks(authExit = 1))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.AUTHORIZATION_FAILED, rej.reason)
        assertEquals(0, h.executor.calls.get())
    }

    @Test
    fun identityFailureNeverSubmitsPayload() = runTest {
        // 授权通过（uid 可解析）但断言阶段身份漂移（断言读回不可解析）——
        // 授权成功绝不等于身份成立；零提交
        val h = registeredHarness(readbacks(verifyIdOut = "garbage no uid"))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.IDENTITY_FAILED, rej.reason)
        assertEquals(0, h.executor.calls.get())
    }

    @Test
    fun nonRootElevationFailsPostConditionWithoutSubmit() = runTest {
        // uid=2000（ADB_SHELL）< 操作 minElevation(ROOT_UID)——后置不伪造，零提交
        val h = registeredHarness(readbacks(idOut = "uid=2000(shell) gid=2000(shell)"))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.POST_CONDITION_FAILED, rej.reason)
        assertEquals(PrivilegeEnginePhase.ERROR, rej.phase)
        assertEquals(0, h.executor.calls.get())
    }

    // ---- 资格门：G-7 全额（无豁免——空档案如实拒绝，不打扰用户确认） ----

    @Test
    fun emptyArchiveRejectsAtQualificationWithoutDisturbingUser() = runTest {
        // 生产现状（OPEN-3 死锁①）：档案恒空 → NO_PROFILE 如实拒绝——G-7
        // 「Track A 不设例外」；确认对话框从不出现（资格门先于用户确认）
        val h = registeredHarness(readbacks())
        var confirmationAsked = 0
        val r = h.engine.execute(
            request(
                h,
                records = emptyList(),
                confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ ->
                    confirmationAsked++
                    true
                },
            ),
        )
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED, rej.reason)
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, rej.phase)
        assertEquals(0, confirmationAsked)
        assertEquals(0, h.executor.calls.get())
        assertEquals(ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, h.store.terminal().single().errorKind)
    }

    @Test
    fun nullProfileStaysInspecting() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, profile = null))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED, rej.reason)
        assertEquals(PrivilegeEnginePhase.INSPECTING, rej.phase)
        assertEquals(0, h.executor.calls.get())
    }

    // ---- 成功闭环：载荷提交一次 + 会话/审计断言 ----

    @Test
    fun successSubmitsPayloadOnceWithVerifiedSession() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h))
        assertTrue(r is PrivilegeExecutionEngine.ExecutionResult.Success)
        assertEquals(1, h.executor.calls.get())
        val submitted = h.executor.payloads.single() as OperationPayload.NexusDaemonStart
        assertEquals("/data/app/com.abyss.tools-abc/base.apk", submitted.spec.apkPath)
        // 会话：VERIFIED 契约 = 已验证身份下提交命令（不是 daemon 已就绪）
        val session = h.store.terminal().single()
        assertEquals(RootOperation.NEXUS_DAEMON_START.operationId, session.operationId)
        assertEquals(ExecutionSession.Outcome.VERIFIED, session.outcome)
        assertEquals(ExecutionSession.PostCondition.VERIFIED, session.postCondition)
        assertTrue(session.userAuthorized)
        // summary 措辞锚（防「已就绪」过度声明漂移——审查轮 Q3 条件①）
        val summary = session.backendReturnSummary!!
        assertTrue(summary.contains("已提交"))
        assertTrue(summary.contains("Binder 探测独立裁决"))
        // 审计行（内容断言——审查轮 m6.6）
        val line = session.auditLine()
        assertTrue(line.contains("nexus-daemon-start") || line.contains(RootOperation.NEXUS_DAEMON_START.displayName))
        assertTrue(line.contains("用户已授权"))
        assertEquals(1, h.audits.size)
    }

    // ---- 载荷提交失败 / 执行面未接线 ----

    @Test
    fun payloadSubmissionFailureRecordsExecutionError() = runTest {
        val h = registeredHarness(readbacks(), RecordingExecutor(Result.failure(IllegalStateException("su 启动进程立即退出（exit=1）"))))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.OPERATION_EXECUTION_FAILED, rej.reason)
        assertEquals(PrivilegeEnginePhase.ERROR, rej.phase)
        assertTrue(rej.humanDetail.contains("立即退出"))
        val session = h.store.terminal().single()
        assertEquals(ExecutionSession.ErrorKind.EXECUTION_ERROR, session.errorKind)
        assertEquals(ExecutionSession.Outcome.FAILED, session.outcome)
        assertTrue(session.userAuthorized) // 用户已确认——授权事实如实
    }

    @Test
    fun missingExecutorFailsClosedBeforeLoop() = runTest {
        // 执行面未接线 → fail-closed（前置拒绝，不进闭环、不打扰用户确认）
        val store = MemStore()
        val audits = CopyOnWriteArrayList<ExecutionSession>()
        val registry = BackendRegistry()
        val engine = PrivilegeExecutionEngine(
            registry = registry,
            sessionStore = store,
            audit = { audits += it },
            clockMs = { 1_767_052_900_000L },
            payloadExecutor = null,
            apkPathPolicy = ApkPathPolicy { TEST_APK_PATH },
        )
        registry.register(
            RootSuBackend(
                MockChannel(readbacks()),
                { RootAvailabilityProbe.evaluate(RootAvailabilityProbe.RootProbeInputs("/system/bin/su", emptySet())) },
            ),
        )
        val r = engine.execute(request(h = Harness(RecordingExecutor(), store, audits, registry)))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.OPERATION_EXECUTION_FAILED, rej.reason)
        assertEquals(null, rej.phase) // 前置拒绝——终相位 null（与 BUSY 同款）
        assertTrue(rej.humanDetail.contains("未接线"))
        assertEquals(1, store.terminal().size) // 拒绝同样落会话（审查轮 m2）
    }

    // ---- 载荷前置校验（操作 ↔ 载荷匹配 + 环境合规） ----

    @Test
    fun daemonStartWithoutPayloadRejected() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, payload = null))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID, rej.reason)
        assertEquals(null, rej.phase)
        assertEquals(ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, h.store.terminal().single().errorKind)
    }

    @Test
    fun identityProbeWithPayloadRejected() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, operation = RootOperation.IDENTITY_PROBE))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID, rej.reason)
        assertTrue(rej.humanDetail.contains("不接受任何载荷"))
        assertEquals(0, h.executor.calls.get())
    }

    @Test
    fun nonCompliantBootEnvSpecRejected() = runTest {
        // 敌意/漂移规格：差异集越界（removed 含非 CLASSPATH 项）——前置拒绝
        val h = registeredHarness(readbacks())
        val hostile = spec(removed = setOf(BootEnv.CLASSPATH, "BOOTCLASSPATH"))
        val r = h.engine.execute(request(h, spec = hostile))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID, rej.reason)
        assertTrue(rej.humanDetail.contains("不合规"))
        assertEquals(0, h.executor.calls.get())
    }

    @Test
    fun preservedBeyondAllowedSetRejected() = runTest {
        // preserved 含 BOOTCLASSPATH/DEX2OATBOOTCLASSPATH 之外的项——拒绝
        val h = registeredHarness(readbacks())
        val hostile = spec(preserved = setOf(BootEnv.BOOTCLASSPATH, "LD_PRELOAD"))
        val r = h.engine.execute(request(h, spec = hostile))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID, rej.reason)
        assertEquals(0, h.executor.calls.get())
    }

    @Test
    fun legalBootEnvVariantsPassValidation() = runTest {
        // 审查轮 M1 反向用例：CLASSPATH 未设置（removed=∅）与含
        // DEX2OATBOOTCLASSPATH（合法保留）都必须放行——不得误拒合法启动
        val unsetClasspath = spec(removed = emptySet())
        val withDex2oat = spec(preserved = setOf(BootEnv.BOOTCLASSPATH, BootEnv.DEX2OAT_BOOTCLASSPATH))
        assertTrue(OperationPayload.validateNexusDaemonSpec(unsetClasspath))
        assertTrue(OperationPayload.validateNexusDaemonSpec(withDex2oat))
        // 合法变体走全闭环同样成功
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, spec = withDex2oat))
        assertTrue(r is PrivilegeExecutionEngine.ExecutionResult.Success)
    }

    // ---- 并发互斥（双向）与 INCOMPLETE ----

    @Test
    fun daemonStartInFlightBlocksIdentityProbe() = runTest {
        val h = registeredHarness(readbacks())
        val gate = CompletableDeferred<Boolean>()
        val first = async {
            h.engine.execute(
                request(
                    h,
                    confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> gate.await() },
                ),
            )
        }
        while (h.engine.currentState(RootSuBackend.BACKEND_ID) != PrivilegeEnginePhase.AUTHORIZATION_PENDING) {
            kotlinx.coroutines.yield()
        }
        // 反向：identity-probe 同后端被 BUSY 拒（审查轮 m6.5）
        val second = h.engine.execute(
            PrivilegeExecutionEngine.ExecutionRequest(
                operation = RootOperation.IDENTITY_PROBE,
                backendId = RootSuBackend.BACKEND_ID,
                deviceProfile = device(),
                compatVerdicts = verdicts(verifiedRecords()),
                compatRecords = verifiedRecords(),
                userConfirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> true },
                deviceDigest = digest,
            ),
        )
        assertEquals(
            PrivilegeExecutionEngine.RejectionKind.BUSY_IN_FLIGHT,
            (second as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason,
        )
        gate.complete(false)
        assertTrue(first.await() is PrivilegeExecutionEngine.ExecutionResult.Rejected)
    }

    @Test
    fun midLoopCancellationLeavesIncompleteRecord() = runTest {
        // daemon-start 在途（确认门挂起）被取消 → 会话 INCOMPLETE 不误记成功
        val h = registeredHarness(readbacks())
        val gate = CompletableDeferred<Boolean>()
        val job = launch {
            h.engine.execute(
                request(
                    h,
                    confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> gate.await() },
                ),
            )
        }
        while (h.engine.currentState(RootSuBackend.BACKEND_ID) != PrivilegeEnginePhase.AUTHORIZATION_PENDING) {
            kotlinx.coroutines.yield()
        }
        job.cancelAndJoin()
        val recovered = h.store.recoverIncomplete()
        assertEquals(1, recovered.size)
        assertEquals(RootOperation.NEXUS_DAEMON_START.operationId, recovered[0].operationId)
        assertEquals(ExecutionSession.Outcome.INCOMPLETE, recovered[0].outcome)
    }

    // ---- 执行串前缀锚（M3-b：防 commands 声明与实现静默漂移） ----

    @Test
    fun shellCommandKeepsDeclaredCarrierShape() {
        // 目录声明（RootOperation.commands）为载体前缀——执行串必须保持该
        // 形态：`env -u CLASSPATH ` 起头 + 单引号包裹的 app_process 载体 token
        //（shellQuote 对每个 token 单引号包裹——前缀断言按语义形态而非裸字符串）
        val cmd = spec().shellCommand()
        assertTrue("执行串必须以载体前缀起头：$cmd", cmd.startsWith("env -u CLASSPATH "))
        assertTrue(
            "执行串必须含单引号包裹的 app_process 载体：$cmd",
            cmd.contains("'/system/bin/app_process'"),
        )
        assertTrue("载体前缀常量与断言口径一致", SPAWN_CARRIER_PREFIX.startsWith("env -u CLASSPATH /system/bin/app_process"))
    }

    @Test
    fun sessionsContainNoCommandPlaintext() = runTest {
        // daemon-start 会话同样不含命令明文（FR-013 纪律延伸核对）
        val h = registeredHarness(readbacks())
        h.engine.execute(request(h))
        val line = h.store.sessions.joinToString("\n") { it.auditLine() + it.errorDetail.orEmpty() }
        listOf("app_process", "su -c", "env -u").forEach { forbidden ->
            assertTrue("会话记录不得含命令明文：$forbidden", !line.contains(forbidden))
        }
    }
}
