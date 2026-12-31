package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compose.CompatComposer
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.SelinuxState
import com.abyss.tools.core.privilege.backend.BackendRegistry
import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * QA-015（P4 批次）· 执行引擎 16 阶段闭环矩阵（N-RTB-001 FR-011/012/013）。
 *
 * 全 Mock 通道 + 内存会话存储：闭环终态 / 拒绝路径分类 / 状态机纪律（显式重开、
 * 终局无出边）/ 并发互斥 / 结论与记录原子对应——全部不经真机覆盖（任务书 §10.2）。
 */
class PrivilegeExecutionEngineTest {

    // ---- 夹具（组合层真实产出——强制句②，同 PreFlightTest 口径） ----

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

        /** 终态视图（同 sessionId 末次记录——与 FileStore.dedupeLast 同语义）。 */
        fun terminal(): List<ExecutionSession> {
            val last = LinkedHashMap<String, ExecutionSession>()
            sessions.forEach { last[it.sessionId] = it }
            return last.values.toList()
        }
    }

    /** 读回脚本：授权探测 id → [idOut]；断言三连按参数（[verifyIdOut] 独立——
     *  授权后管理器才撤销 / 身份漂移的场景）。 */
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
                        // 断言阶段读回（独立脚本：授权后被撤销 / 身份漂移）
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

    private fun suAvailable() = RootAvailabilityProbe.evaluate(
        RootAvailabilityProbe.RootProbeInputs("/system/bin/su", emptySet()),
    )

    private class Harness(
        val store: MemStore = MemStore(),
        val audits: MutableList<ExecutionSession> = CopyOnWriteArrayList(),
        val registry: BackendRegistry = BackendRegistry(),
    ) {
        val engine = PrivilegeExecutionEngine(
            registry = registry,
            sessionStore = store,
            audit = { audits += it },
            clockMs = { 1_767_052_900_000L },
        )
    }

    private fun request(
        harness: Harness,
        confirmation: PrivilegeExecutionEngine.UserConfirmation =
            PrivilegeExecutionEngine.UserConfirmation { _, _ -> true },
        profile: DeviceProfile? = device(),
        records: List<CompatProfile> = verifiedRecords(),
        backendId: String = RootSuBackend.BACKEND_ID,
    ) = PrivilegeExecutionEngine.ExecutionRequest(
        operation = RootOperation.IDENTITY_PROBE,
        backendId = backendId,
        deviceProfile = profile,
        compatVerdicts = verdicts(records),
        compatRecords = records,
        userConfirmation = confirmation,
        deviceDigest = digest,
    )

    private fun registeredHarness(
        onExec: (String) -> Result<RootShellOutcome>,
        availability: () -> RootAvailabilityProbe.RootAvailability = ::suAvailable,
    ): Harness {
        val h = Harness()
        h.registry.register(RootSuBackend(MockChannel(onExec), availability))
        return h
    }

    // ---- 成功闭环 ----

    @Test
    fun fullLoopSucceedsWithVerifiedSessionAndAudit() = runTest {
        val h = registeredHarness(readbacks())
        val result = h.engine.execute(request(h))
        assertTrue(result is PrivilegeExecutionEngine.ExecutionResult.Success)
        val s = (result as PrivilegeExecutionEngine.ExecutionResult.Success)
        assertEquals(PrivilegeElevation.ROOT_WITH_RESTRICTED_SELINUX, s.elevation)
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, h.engine.currentState(RootSuBackend.BACKEND_ID))
        // 结论与记录原子对应：返回时会话 + 审计都已落账——闭环开启的
        // INCOMPLETE 初始行 + 终态 VERIFIED 行（末次覆盖口径见 terminal()）
        assertEquals(2, h.store.sessions.size)
        assertEquals(
            ExecutionSession.Outcome.INCOMPLETE,
            h.store.sessions.first().outcome,
        ) // 初始行（SUBMITTED 持久化）
        val session = h.store.terminal().single()
        assertEquals(ExecutionSession.Outcome.VERIFIED, session.outcome)
        assertEquals(PrivilegeEnginePhase.AUTHORIZED, session.endPhase)
        assertEquals(ExecutionSession.PostCondition.VERIFIED, session.postCondition)
        assertEquals(s.sessionId, session.sessionId)
        assertEquals(digest.take(8), session.deviceDigestShort)
        assertEquals(1, h.audits.size)
    }

    @Test
    fun secondRunRestartsMachineAfterTerminalFailure() = runTest {
        // A-006 / FR-012：终局态无出边，唯一出口显式重开——首次 USER_DENIED 落
        // PERMISSION_DENIED 终局后，第二次闭环仍可走通
        val h = registeredHarness(readbacks())
        val deny = PrivilegeExecutionEngine.UserConfirmation { _, _ -> false }
        val r1 = h.engine.execute(request(h, confirmation = deny))
        assertTrue(r1 is PrivilegeExecutionEngine.ExecutionResult.Rejected)
        assertEquals(PrivilegeEnginePhase.PERMISSION_DENIED, h.engine.currentState(RootSuBackend.BACKEND_ID))
        val r2 = h.engine.execute(request(h))
        assertTrue(r2 is PrivilegeExecutionEngine.ExecutionResult.Success)
    }

    // ---- 拒绝路径分类（每条：终相位 + 会话 + 错误类别） ----

    @Test
    fun userDeniedRecordsUnAuthorizedSession() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> false }))
        assertTrue(r is PrivilegeExecutionEngine.ExecutionResult.Rejected)
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.USER_DENIED, rej.reason)
        assertEquals(PrivilegeEnginePhase.PERMISSION_DENIED, rej.phase)
        val session = h.store.terminal().single()
        assertEquals(ExecutionSession.ErrorKind.USER_DENIED, session.errorKind)
        assertFalse(session.userAuthorized)
        assertEquals(PrivilegeEnginePhase.PERMISSION_DENIED, session.endPhase)
    }

    @Test
    fun suDeniedLandsPermissionDeniedWithSession() = runTest {
        val h = registeredHarness(readbacks(authExit = 1))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.AUTHORIZATION_FAILED, rej.reason)
        assertEquals(PrivilegeEnginePhase.PERMISSION_DENIED, rej.phase)
        val session = h.store.terminal().single()
        assertEquals(ExecutionSession.Outcome.FAILED, session.outcome)
        assertEquals(ExecutionSession.ErrorKind.AUTHORIZATION_TIMEOUT, session.errorKind)
        assertEquals(ExecutionSession.Anomaly.TIMEOUT, session.anomaly)
    }

    @Test
    fun identityFailureNeverReachesAuthorized() = runTest {
        // 授权通过（id 可解析）但断言阶段身份漂移（uid 读回不可解析）——
        // 授权成功绝不等于身份成立
        val h = registeredHarness(readbacks(verifyIdOut = "garbage no uid"))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.IDENTITY_FAILED, rej.reason)
        assertEquals(PrivilegeEnginePhase.VERIFICATION_FAILED, rej.phase)
        assertEquals(PrivilegeEnginePhase.VERIFICATION_FAILED, h.engine.currentState(RootSuBackend.BACKEND_ID))
    }

    @Test
    fun adbShellElevationFailsPostCondition() = runTest {
        // 授权通过但断言只到 ADB_SHELL（uid=2000）——后置条件不伪造成功
        val h = registeredHarness(readbacks(idOut = "uid=2000(shell) gid=2000(shell)"))
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.POST_CONDITION_FAILED, rej.reason)
        assertEquals(PrivilegeEnginePhase.ERROR, rej.phase)
        val session = h.store.terminal().single()
        assertEquals(ExecutionSession.PostCondition.NOT_APPLICABLE, session.postCondition)
    }

    @Test
    fun noRecordsPreflightRejected() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, records = emptyList()))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED, rej.reason)
        assertEquals(PrivilegeEnginePhase.UNKNOWN_DEVICE, rej.phase)
        assertEquals(ExecutionSession.ErrorKind.PREFLIGHT_REJECTED, h.store.terminal().single().errorKind)
    }

    @Test
    fun nullProfileStaysInspecting() = runTest {
        val h = registeredHarness(readbacks())
        val r = h.engine.execute(request(h, profile = null))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED, rej.reason)
        assertEquals(PrivilegeEnginePhase.INSPECTING, rej.phase)
    }

    @Test
    fun unregisteredBackendRejectedBeforeAnything() = runTest {
        val h = Harness() // 空注册表（fail-closed：不默认可用）
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.BACKEND_NOT_REGISTERED, rej.reason)
        // 未进入闭环：无用户确认、无通道调用、无 INCOMPLETE 初始行（互斥前拒绝），
        // 终态行照记（结论与记录原子对应）
        assertEquals(1, h.store.sessions.size)
    }

    @Test
    fun unavailableBackendRejected() = runTest {
        val h = Harness()
        h.registry.register(
            RootSuBackend(
                channel = MockChannel { Result.success(RootShellOutcome(0, "", "", false)) },
                availability = {
                    RootAvailabilityProbe.evaluate(RootAvailabilityProbe.RootProbeInputs(null, emptySet()))
                },
            ),
        )
        val r = h.engine.execute(request(h))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.BACKEND_UNAVAILABLE, rej.reason)
        assertEquals(ExecutionSession.ErrorKind.BACKEND_UNAVAILABLE, h.store.terminal().single().errorKind)
    }

    @Test
    fun researchBackendNeverExecutes() = runTest {
        // Track B 占位仅登记（status REGISTERED ≠ AVAILABLE）——引擎如实拒不可执行
        val h = Harness()
        h.registry.register(
            com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS.first(),
        )
        val r = h.engine.execute(request(h, backendId = h.registry.all().first().metadata().id))
        val rej = r as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.BACKEND_UNAVAILABLE, rej.reason)
        assertTrue(rej.humanDetail.contains("占位"))
    }

    // ---- 并发互斥（在途请求独占状态机） ----

    @Test
    fun concurrentSecondRequestIsRejectedBusy() = runTest {
        val h = registeredHarness(readbacks())
        val gate = CompletableDeferred<Boolean>()
        val first = async {
            h.engine.execute(
                request(h, confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> gate.await() }),
            )
        }
        // 等首个请求真正挂起在确认门上再发第二个
        while (h.engine.currentState(RootSuBackend.BACKEND_ID) != PrivilegeEnginePhase.AUTHORIZATION_PENDING) {
            kotlinx.coroutines.yield()
        }
        val second = h.engine.execute(request(h))
        val rej = second as PrivilegeExecutionEngine.ExecutionResult.Rejected
        assertEquals(PrivilegeExecutionEngine.RejectionKind.BUSY_IN_FLIGHT, rej.reason)
        assertNull(rej.phase) // 未进入闭环——终相位 null（不动在途状态机）
        gate.complete(false)
        val firstResult = first.await()
        assertTrue(firstResult is PrivilegeExecutionEngine.ExecutionResult.Rejected)
        assertEquals(
            PrivilegeExecutionEngine.RejectionKind.USER_DENIED,
            (firstResult as PrivilegeExecutionEngine.ExecutionResult.Rejected).reason,
        )
        // 两个拒绝 + 0 成功——并发不绕过、不重复执行（BUSY 无初始行、
        // 用户拒有初始 INCOMPLETE 行：3 行原始 / 2 条终态）
        assertEquals(3, h.store.sessions.size)
        assertEquals(2, h.store.terminal().size)
    }

    @Test
    fun mutexReleasedAfterCompletion() = runTest {
        val h = registeredHarness(readbacks())
        h.engine.execute(request(h))
        // 首次成功后互斥释放——第二次请求不被 BUSY 拒（新闭环全量重评估）
        val second = h.engine.execute(request(h))
        assertTrue(second is PrivilegeExecutionEngine.ExecutionResult.Success)
    }

    // ---- F1/F2 审查修复回归（独立最终审查发现，见 P4 独立审查报告）----

    @Test
    fun earlyRejectionsNeverRecordUserAuthorized() = runTest {
        // F2：互斥前 + 资格门拒绝路径从未发起用户确认——授权事实必须为 false
        val h = registeredHarness(readbacks())
        // 未注册（互斥前）
        val missing = Harness()
        h.engine.execute(request(h, backendId = "ghost"))
        // BUSY（互斥前）
        val gate = CompletableDeferred<Boolean>()
        val first = async {
            h.engine.execute(
                request(h, confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> gate.await() }),
            )
        }
        while (h.engine.currentState(RootSuBackend.BACKEND_ID) != PrivilegeEnginePhase.AUTHORIZATION_PENDING) {
            kotlinx.coroutines.yield()
        }
        h.engine.execute(request(h))
        gate.complete(false)
        first.await()
        // 资格门拒绝（互斥后——同样未到用户确认）
        h.engine.execute(request(h, records = emptyList()))
        assertTrue(
            "从未发起用户确认的拒绝路径不得记「用户已授权」",
            h.store.terminal().all { !it.userAuthorized },
        )
        assertTrue(h.store.sessions.size >= 4)
    }

    @Test
    fun authorizationStageFailuresRecordUserAuthorized() = runTest {
        // F2 对称面：授权段之后的失败（用户已确认操作）授权事实为 true
        val h = registeredHarness(readbacks(authExit = 1))
        val r = h.engine.execute(request(h))
        assertTrue(r is PrivilegeExecutionEngine.ExecutionResult.Rejected)
        val s = h.store.terminal().single()
        assertEquals(ExecutionSession.Outcome.FAILED, s.outcome)
        assertTrue("授权段失败（用户已确认操作）应记 userAuthorized=true", s.userAuthorized)
    }

    @Test
    fun midLoopCancellationLeavesIncompleteRecord() = runTest {
        // F1：闭环开启即落 INCOMPLETE——用户确认挂起中被取消（协程取消 /
        // 应用退出语义），会话恢复扫描按末次记录命中「未完成」
        val h = registeredHarness(readbacks())
        val gate = CompletableDeferred<Boolean>()
        val job = launch {
            h.engine.execute(
                request(h, confirmation = PrivilegeExecutionEngine.UserConfirmation { _, _ -> gate.await() }),
            )
        }
        while (h.engine.currentState(RootSuBackend.BACKEND_ID) != PrivilegeEnginePhase.AUTHORIZATION_PENDING) {
            kotlinx.coroutines.yield()
        }
        job.cancelAndJoin() // 等取消清理完成（INCOMPLETE 初始行早已同步落盘）
        // 初始 INCOMPLETE 行已在（终态行永不到达）
        val recovered = h.store.recoverIncomplete()
        assertEquals(1, recovered.size)
        assertEquals(ExecutionSession.Outcome.INCOMPLETE, recovered[0].outcome)
    }

    // ---- 会话内容纪律 ----

    @Test
    fun sessionsContainNoCommandPlaintext() = runTest {
        val h = registeredHarness(readbacks())
        h.engine.execute(request(h))
        // 全部行（初始 INCOMPLETE 行 + 终态行）都不含命令明文
        val line = h.store.sessions.joinToString("\n") { it.auditLine() + it.errorDetail.orEmpty() }
        assertTrue(line.isNotEmpty())
        listOf("id -Z", "grep CapEff", "su -c").forEach { forbidden ->
            assertTrue("会话记录不得含命令明文：$forbidden", !line.contains(forbidden))
        }
    }

    @Test
    fun sessionIdShapeHolds() {
        val id = SessionId.generate()
        assertTrue(SessionId.isValid(id))
        assertTrue(id.startsWith("px-"))
        assertEquals(19, id.length)
        assertTrue(SessionId.isValid("px-0000000000000000"))
        assertTrue(!SessionId.isValid("gr-0000000000000000"))
    }

    @Test
    fun operationWhitelistHoldsIdentityProbeAndDaemonStart() {
        // P4 操作面 = 身份断言（只读三连）；P11-C（F-4）新增 nexus-daemon-start
        //（引擎授权点收口——原 NexusStarter 直连旁路销除）。白名单之外零操作。
        assertEquals(2, RootOperation.entries.size)
        val op = RootOperation.IDENTITY_PROBE
        assertEquals("identity-probe", op.operationId)
        assertEquals(3, op.commands.size)
        assertTrue(op.commands.all { it.command == it.command.trim() && ' ' !in it.command.take(2) })
        assertTrue(op.riskNote.isNotBlank())
        assertNotNull(op.displayName)
        assertEquals(60_000L, RootOperationPolicy.AUTHORIZATION_TIMEOUT_MS)
        assertEquals(15_000L, RootOperationPolicy.READBACK_TIMEOUT_MS)
        // F-4：daemon 启动操作入白名单（ROOT_UID 下限；载体前缀常量声明）
        val spawn = RootOperation.NEXUS_DAEMON_START
        assertEquals("nexus-daemon-start", spawn.operationId)
        assertEquals(PrivilegeElevation.ROOT_UID, spawn.minElevation)
        assertTrue(spawn.riskNote.contains("Binder"))
        assertEquals(SPAWN_CARRIER_PREFIX, spawn.commands.single().command)
    }
}
