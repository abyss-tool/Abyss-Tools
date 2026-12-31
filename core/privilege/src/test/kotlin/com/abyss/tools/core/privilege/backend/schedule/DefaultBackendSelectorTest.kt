package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.Axis
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.AxisVerdict
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.CellVerdict
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P11-D · 统一后端选择器测试（授权书第九步「调度器测试」逐项：单一候选 / 多候选 /
 * 无可用 / 能力不足 / 未授权 / 未初始化 / 通道断开 / 兼容不可判定 / 用户指定后端 /
 * 不支持的操作 / 参数不合法）。
 */
class DefaultBackendSelectorTest {

    private companion object {
        const val NOW = 1_767_229_200_000L
        const val OP = "identity-probe"
    }

    private val catalog = OperationCatalog.createDefault()
    private val policy = DispatchPolicy.DEFAULT

    private fun requirement(
        mode: DispatchMode = DispatchMode.Auto,
        op: String = OP,
        params: Map<String, String> = emptyMap(),
        allowAlt: Boolean = false,
    ): OperationRequirement {
        val r = OperationRequirement.resolve(catalog, op, params, mode, allowAlt)
        assertTrue("夹具操作须可解析：$r", r is ResolveResult.Ok)
        return (r as ResolveResult.Ok).requirement
    }

    private fun executableCell(backendId: String = "root-su") = CellVerdict(
        operationId = OP,
        backendId = backendId,
        axes = Axis.entries.map { AxisVerdict(it, passed = true, indeterminate = false, reason = "ok") },
        state = CellVerdict.State.EXECUTABLE,
    )

    private fun candidate(
        id: String = "root-su",
        order: Int = 0,
        track: BackendTrack = BackendTrack.EXISTING_ROOT,
        asserted: PrivilegeElevation? = PrivilegeElevation.ROOT_UID,
        registered: Boolean = true,
        initialized: Boolean = true,
        connected: Boolean = true,
        authorization: AuthorizationState = AuthorizationState.EXECUTION_TIME_USER_ACTION,
        supports: Boolean = true,
                evidence: CapabilityEvidence? = CapabilityEvidence(OP, CapabilityEvidence.Source.ASSERTED, NOW - 1000, null),
        compatDeterminable: Boolean = true,
        status: BackendStatus = BackendStatus.AVAILABLE,
        inFlight: Boolean = false,
    ) = BackendCandidateState(
        backendId = id, displayName = id, track = track, registered = registered, initialized = initialized,
        channelConnected = connected, authorization = authorization, supportsOperation = supports,
        capabilityEvidence = evidence, assertedElevation = asserted, compatDeterminable = compatDeterminable,
        status = status, inFlight = inFlight, registrationOrder = order,
    )

    private fun cells(vararg ids: String): Map<String, CellVerdict> = ids.associateWith { executableCell(it) }

    private fun select(
        req: OperationRequirement = requirement(),
        candidates: List<BackendCandidateState>,
        cells: Map<String, CellVerdict> = cells(*candidates.map { it.backendId }.toTypedArray()),
    ) = DefaultBackendSelector.select(req, candidates, cells, policy, NOW)

    // ── 基本 ──────────────────────────────────────────────────────────────

    @Test fun singleEligibleCandidateIsSelected() {
        val r = select(candidates = listOf(candidate()))
        val sel = r as SelectionResult.Selected
        assertEquals("root-su", sel.primary.backendId)
        assertEquals(listOf("root-su"), sel.ranked.map { it.backendId })
        assertTrue(sel.selectionReason.contains("自动"))
    }

    @Test fun multipleCandidatesRankedLowestSufficientElevationFirst() {
        // 就低就实：断言恰好贴合 minElevation 的候选优先于大幅超出者
        val shell = candidate("shizuku-shell", order = 1, track = BackendTrack.SHELL_CHANNEL, asserted = PrivilegeElevation.ADB_SHELL)
        val root = candidate("root-su", order = 0, asserted = PrivilegeElevation.ROOT_UID)
        val r = select(candidates = listOf(root, shell))
        val sel = r as SelectionResult.Selected
        // identity-probe minElevation = NORMAL_APP：两者 fit 分别 1 / 3 → shell 先
        assertEquals(listOf("shizuku-shell", "root-su"), sel.ranked.map { it.backendId })
        assertTrue(sel.selectionReason.contains("其余已排序候选"))
        assertTrue(sel.selectionReason.contains("root-su"))
    }

    @Test fun rankingIsDeterministicRegardlessOfInputOrder() {
        val a = candidate("a", order = 2, track = BackendTrack.SHELL_CHANNEL, asserted = PrivilegeElevation.NORMAL_APP)
        val b = candidate("b", order = 1, track = BackendTrack.SHELL_CHANNEL, asserted = PrivilegeElevation.NORMAL_APP)
        val c = candidate("c", order = 0, track = BackendTrack.EXISTING_ROOT, asserted = PrivilegeElevation.NORMAL_APP)
        val forward = select(candidates = listOf(a, b, c)) as SelectionResult.Selected
        val backward = select(candidates = listOf(c, b, a)) as SelectionResult.Selected
        assertEquals(forward.ranked, backward.ranked)
        assertEquals(listOf("b", "a", "c"), forward.ranked.map { it.backendId }) // 同 fit 同权重 → 注册序；root 权重低
    }

    @Test fun researchTrackRanksLastButRemainsSelectableOnlyIfEligible() {
        val research = candidate("research-x", order = 0, track = BackendTrack.TEMPORARY_ROOT_RESEARCH, asserted = PrivilegeElevation.NORMAL_APP)
        val root = candidate("root-su", order = 1, asserted = PrivilegeElevation.NORMAL_APP)
        val sel = select(candidates = listOf(research, root)) as SelectionResult.Selected
        assertEquals(listOf("root-su", "research-x"), sel.ranked.map { it.backendId })
    }

    // ── 无可用后端 ────────────────────────────────────────────────────────

    @Test fun noCandidatesIsInfeasible() {
        val r = select(candidates = emptyList())
        assertTrue(r is SelectionResult.Infeasible)
        assertEquals("无候选后端", (r as SelectionResult.Infeasible).humanSummary)
    }

    @Test fun everyCandidateRejectionIsTraceablePerAxis() {
        val r = select(
            candidates = listOf(
                candidate("unreg", registered = false),
                candidate("uninit", initialized = false),
                candidate("disc", connected = false),
                candidate("unauth", authorization = AuthorizationState.NOT_GRANTED),
                candidate("nosup", supports = false),
                candidate("noev", evidence = null),
            ),
        ) as SelectionResult.Infeasible
        val axes = r.rejections.associate { it.backendId to it.axis }
        assertEquals(RejectionAxis.UNREGISTERED, axes["unreg"])
        assertEquals(RejectionAxis.NOT_INITIALIZED, axes["uninit"])
        assertEquals(RejectionAxis.CHANNEL_DISCONNECTED, axes["disc"])
        assertEquals(RejectionAxis.NOT_AUTHORIZED, axes["unauth"])
        assertEquals(RejectionAxis.CAPABILITY_UNSUPPORTED, axes["nosup"])
        assertEquals(RejectionAxis.CAPABILITY_EVIDENCE_MISSING, axes["noev"])
        assertTrue(r.rejections.all { it.reason.isNotBlank() })
    }

    @Test fun expiredEvidenceIsRejected() {
        val stale = candidate(evidence = CapabilityEvidence(OP, CapabilityEvidence.Source.ASSERTED, NOW - 10_000, NOW - 1))
        val r = select(candidates = listOf(stale)) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, r.rejections.single().axis)
    }

    @Test fun insufficientElevationIsRejected() {
        val low = candidate(asserted = PrivilegeElevation.ADB_SHELL, evidence = CapabilityEvidence("nexus-daemon-start", CapabilityEvidence.Source.ASSERTED, NOW, null))
        val req = requirement(op = "nexus-daemon-start", params = mapOf("apkPath" to "/data/app/x/base.apk", "mainClass" to "m", "niceName" to "n"))
        val cells = mapOf("root-su" to executableCell())
        val r = DefaultBackendSelector.select(req, listOf(low), cells, policy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.ELEVATION_INSUFFICIENT, r.rejections.single().axis)
    }

    @Test fun unassertedBackendIsEligibleWithIdentityPendingInLoop() {
        // 未断言：允许进入闭环（引擎阶段 8 在执行前断言）——矩阵格身份轴未过但其余五轴全过
        val cell = executableCell().copy(
            axes = Axis.entries.map { a -> if (a == Axis.IDENTITY) AxisVerdict(a, false, false, "后端身份未断言（S4 未完成——读回断言是唯一可信源）") else AxisVerdict(a, true, false, "ok") },
            state = CellVerdict.State.NOT_EXECUTABLE,
        )
        val r = DefaultBackendSelector.select(requirement(), listOf(candidate(asserted = null)), mapOf("root-su" to cell), policy, NOW)
        assertTrue("未断言后端应可选（身份待闭环内断言）：$r", r is SelectionResult.Selected)
        // 已断言但不足 → 拒绝（见 insufficientElevationIsRejected）
        // 其余轴未过（如档案轴）→ 仍不可选
        val archiveFail = executableCell().copy(
            axes = Axis.entries.map { a -> if (a == Axis.ARCHIVE) AxisVerdict(a, false, false, "NO_PROFILE") else AxisVerdict(a, true, false, "ok") },
            state = CellVerdict.State.NOT_EXECUTABLE,
        )
        val r2 = DefaultBackendSelector.select(requirement(), listOf(candidate(asserted = null)), mapOf("root-su" to archiveFail), policy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.GATE_REJECTED, r2.rejections.single().axis)
    }

    // ── 六轴矩阵消费（能力判定机制） ─────────────────────────────────────

    @Test fun missingMatrixCellIsRejectedAsIndeterminate() {
        val r = DefaultBackendSelector.select(requirement(), listOf(candidate()), emptyMap(), policy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.GATE_REJECTED, r.rejections.single().axis)
        assertTrue(r.rejections.single().reason.contains("不可判定"))
    }

    @Test fun nonExecutableMatrixCellIsRejectedWithFirstFailingAxisReason() {
        val cell = executableCell().copy(
            axes = Axis.entries.map { a -> if (a == Axis.ARCHIVE) AxisVerdict(a, false, false, "无该后端作用域档案（NO_PROFILE——fail-closed）") else AxisVerdict(a, true, false, "ok") },
            state = CellVerdict.State.NOT_EXECUTABLE,
        )
        val r = DefaultBackendSelector.select(requirement(), listOf(candidate()), mapOf("root-su" to cell), policy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.GATE_REJECTED, r.rejections.single().axis)
        assertTrue(r.rejections.single().reason.contains("NO_PROFILE"))
    }

    @Test fun indeterminateMatrixCellIsRejectedNotGuessed() {
        val cell = executableCell().copy(
            axes = Axis.entries.map { a -> if (a == Axis.RUNTIME) AxisVerdict(a, false, true, "状态实查异常") else AxisVerdict(a, true, false, "ok") },
            state = CellVerdict.State.INDETERMINATE,
        )
        val r = DefaultBackendSelector.select(requirement(), listOf(candidate()), mapOf("root-su" to cell), policy, NOW) as SelectionResult.Infeasible
        assertTrue(r.rejections.single().reason.contains("INDETERMINATE"))
    }

    @Test fun compatIndeterminableIsRejected() {
        val r = select(candidates = listOf(candidate(compatDeterminable = false))) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.COMPAT_INDETERMINATE, r.rejections.single().axis)
    }

    @Test fun evidenceForOtherOperationOrDeclaredOnlyIsRejected() {
        val wrongOp = candidate(evidence = CapabilityEvidence("nexus-daemon-start", CapabilityEvidence.Source.ASSERTED, NOW, null))
        assertEquals(RejectionAxis.CAPABILITY_EVIDENCE_MISSING, (select(candidates = listOf(wrongOp)) as SelectionResult.Infeasible).rejections.single().axis)
        val declared = candidate(evidence = CapabilityEvidence(OP, CapabilityEvidence.Source.DECLARED, NOW, null))
        assertEquals(RejectionAxis.CAPABILITY_EVIDENCE_MISSING, (select(candidates = listOf(declared)) as SelectionResult.Infeasible).rejections.single().axis)
        val probed = candidate(evidence = CapabilityEvidence(OP, CapabilityEvidence.Source.PROBED, NOW, null))
        assertTrue(select(candidates = listOf(probed)) is SelectionResult.Selected)
    }

    @Test fun policyTtlExpiresEvidenceWithoutExplicitDeadline() {
        val ttlPolicy = DispatchPolicy(capabilityEvidenceTtlMs = 5_000)
        val old = candidate(evidence = CapabilityEvidence(OP, CapabilityEvidence.Source.ASSERTED, NOW - 10_000, null))
        val r = DefaultBackendSelector.select(requirement(), listOf(old), cells("root-su"), ttlPolicy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, r.rejections.single().axis)
    }

    @Test fun matrixCellBoundToOtherOperationOrBackendIsRejected() {
        val wrongOp = executableCell().copy(operationId = "nexus-daemon-start")
        val r = DefaultBackendSelector.select(requirement(), listOf(candidate()), mapOf("root-su" to wrongOp), policy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.GATE_REJECTED, r.rejections.single().axis)
        assertTrue(r.rejections.single().reason.contains("不匹配"))
        val wrongBackend = executableCell("shizuku-shell")
        val r2 = DefaultBackendSelector.select(requirement(), listOf(candidate()), mapOf("root-su" to wrongBackend), policy, NOW) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.GATE_REJECTED, r2.rejections.single().axis)
    }

    // ── 运行时轴 ─────────────────────────────────────────────────────────

    @Test fun unavailableOrInFlightBackendIsRejected() {
        val r = select(candidates = listOf(candidate("a", status = BackendStatus.UNAVAILABLE), candidate("b", inFlight = true))) as SelectionResult.Infeasible
        assertEquals(RejectionAxis.UNAVAILABLE, r.rejections.first { it.backendId == "a" }.axis)
        assertEquals(RejectionAxis.IN_FLIGHT, r.rejections.first { it.backendId == "b" }.axis)
    }

    // ── 用户指定后端（钉选） ───────────────────────────────────────────────

    @Test fun pinnedEligibleBackendIsSelectedAlone() {
        val other = candidate("shizuku-shell", order = 1, track = BackendTrack.SHELL_CHANNEL, asserted = PrivilegeElevation.ADB_SHELL)
        val r = select(requirement(DispatchMode.Pinned("root-su")), listOf(other, candidate()))
        val sel = r as SelectionResult.Selected
        assertEquals("root-su", sel.primary.backendId)
        assertEquals(listOf("root-su"), sel.ranked.map { it.backendId }) // 钉选：备选不进排序列表
    }

    @Test fun pinnedUnavailableNeverSilentlySwitches() {
        val eligible = candidate("shizuku-shell", order = 1, track = BackendTrack.SHELL_CHANNEL, asserted = PrivilegeElevation.ADB_SHELL)
        val pinnedDown = candidate(connected = false)
        val r = select(requirement(DispatchMode.Pinned("root-su")), listOf(eligible, pinnedDown))
        val p = r as SelectionResult.PinnedUnavailable
        assertEquals("root-su", p.pinnedBackendId)
        assertEquals(RejectionAxis.CHANNEL_DISCONNECTED, p.rejection.axis)
    }

    @Test fun pinnedUnregisteredBackendIsReported() {
        val r = select(requirement(DispatchMode.Pinned("ghost")), listOf(candidate()))
        val p = r as SelectionResult.PinnedUnavailable
        assertEquals(RejectionAxis.UNREGISTERED, p.rejection.axis)
    }

    // ── 操作需求解析（目录 / 参数校验） ───────────────────────────────────

    @Test fun unknownOperationIsRejected() {
        val r = OperationRequirement.resolve(catalog, "appops-set", emptyMap(), DispatchMode.Auto)
        assertTrue((r as ResolveResult.Error).error == ResolveError.UNKNOWN_OPERATION)
    }

    @Test fun invalidParamsAreRejected() {
        val r = OperationRequirement.resolve(catalog, "nexus-daemon-start", mapOf("apkPath" to "/data/app/../x.apk", "mainClass" to "m", "niceName" to "n"), DispatchMode.Auto)
        assertEquals(ResolveError.INVALID_PARAMS, (r as ResolveResult.Error).error)
        val missing = OperationRequirement.resolve(catalog, "nexus-daemon-start", emptyMap(), DispatchMode.Auto)
        assertEquals(ResolveError.INVALID_PARAMS, (missing as ResolveResult.Error).error)
        val unknownKey = OperationRequirement.resolve(catalog, OP, mapOf("extra" to "x"), DispatchMode.Auto)
        assertEquals(ResolveError.INVALID_PARAMS, (unknownKey as ResolveResult.Error).error)
    }

    @Test fun pinnedModeCannotDeclareAlternatives() {
        val r = OperationRequirement.resolve(catalog, OP, emptyMap(), DispatchMode.Pinned("root-su"), allowAlternativeBackends = true)
        assertEquals(ResolveError.PINNED_WITH_ALTERNATIVES, (r as ResolveResult.Error).error)
    }

    @Test fun validDaemonStartParamsResolve() {
        val r = OperationRequirement.resolve(catalog, "nexus-daemon-start", mapOf("apkPath" to "/data/app/~~x==/pkg/base.apk", "mainClass" to "com.abyss.tools.nexus.NexusMain", "niceName" to "abyss_nexusd"), DispatchMode.Auto)
        assertTrue(r is ResolveResult.Ok)
    }
}
