package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix
import com.abyss.tools.core.privilege.backend.ops.Idempotency
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.rootsu.OperationPayload
import com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.Decision
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.FailureClass
import com.abyss.tools.core.privilege.backend.schedule.FallbackDecisionTable.Progress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.withTimeoutOrNull

/** 调度请求（值对象——操作标识 + 原始参数 + 用户模式 + 幂等键 + 封闭载荷）。 */
data class DispatchRequest(
    val operationId: String,
    val params: Map<String, String> = emptyMap(),
    val mode: DispatchMode,
    /** 幂等键：同一 requestId 重投递返回既有结论，**不重复执行**（重复请求防护）。 */
    val requestId: String,
    val allowAlternativeBackends: Boolean = false,
    /** 封闭载荷（仅引擎白名单操作携带——由引擎阶段 0 校验，调度器不解读）。 */
    val payload: OperationPayload? = null,
)

/** 后端事实源（:app 按通道事实逐项填充——零推断；测试注入脚本化实现）。 */
interface BackendFactsProvider {
    /** 针对指定操作采集候选事实（白名单 / 能力证据按操作绑定）。 */
    suspend fun candidates(operationId: String): List<BackendCandidateState>
    suspend fun matrixCells(operationId: String): Map<String, BackendCapabilityMatrix.CellVerdict>

    /** 执行前复核（授权撤销 / 通道死亡 / 在途——返回当前事实；null = 后端已不存在）。 */
    suspend fun reverify(backendId: String): BackendCandidateState?
}

/**
 * 引擎派发器——**唯一执行入口**。:app 实现 = 构造与现役路径逐字段一致的
 * `PrivilegeExecutionEngine.ExecutionRequest` 并调用 `engine.execute`（16 相位闭环：
 * PreFlight → 用户确认 → 后端授权 → L2 断言 → 后置 → 载荷 → 会话审计）。
 * 调度器不建立第二套执行路径。
 */
fun interface EngineDispatcher {
    suspend fun execute(
        backendId: String,
        requirement: OperationRequirement,
        payload: OperationPayload?,
        confirmation: PrivilegeExecutionEngine.UserConfirmation,
    ): PrivilegeExecutionEngine.ExecutionResult
}

/** 回退咨询结论（内部）：继续下一候选 / 同后端重试，或终态结果。 */
private sealed interface FallbackConsult {
    data class Pending(val nextIndex: Int, val retrySame: Boolean) : FallbackConsult
    data class Terminal(val result: DispatchResult) : FallbackConsult
}

/**
 * P11-D · 统一权限调度器（编排面——授权书 5.4 十二步）。
 *
 *  1 接收请求 → 2 校验目录 → 3 校验参数 → 4 资格判定（六轴矩阵档案轴 = PreFlight 同源；
 *  引擎阶段 1 再判）→ 5 收集后端状态 → 6 能力匹配 → 7 选择后端 → 8 执行前复核授权 /
 *  通道 → 9 经引擎闭环执行 → 10 收集结果（含回退决策）→ 11 审计 → 12 清理。
 *
 * 纪律：
 *  - **零放行面**：本类不产生任何执行许可——执行唯一经引擎四条件；
 *  - **四机制分层**：兼容证据（档案 → 矩阵档案轴）/ 资格判定 / 后端能力 / 用户授权与执行
 *    许可分别由矩阵、引擎、选择器、引擎阶段 6~8 承担，互不代行；
 *  - **一次请求不重复执行**：同操作在途互斥（Busy）+ requestId 幂等缓存；
 *  - **回退不升级**：只在选择器已合格的排序列表内、经决策表放行、且执行前复核通过；
 *  - **用户钉选不替换**：Pinned 模式永不咨询回退表；
 *  - 审计只记标识 / 枚举 / 计数 / 调度器自身人话（零命令内容、零用户输入）。
 */
class PrivilegeScheduler(
    private val catalog: OperationCatalog,
    private val facts: BackendFactsProvider,
    private val engine: EngineDispatcher,
    private val audit: DispatchAuditSink,
    private val fallbackAudit: FallbackAuditSink = FallbackAuditSink { _, _, _ -> },
    private val selector: BackendSelector = DefaultBackendSelector,
    private val policy: DispatchPolicy = DispatchPolicy.DEFAULT,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val inFlight = ConcurrentHashMap<String, Boolean>()
    private val results = LinkedHashMap<String, DispatchResult>(64, 0.75f, true)

    suspend fun dispatch(
        request: DispatchRequest,
        confirmation: PrivilegeExecutionEngine.UserConfirmation,
    ): DispatchResult {
        val start = clockMs()
        val dispatchId = "dp-${UUID.randomUUID().toString().replace("-", "").take(16)}"

        // 幂等：同一 requestId 已有结论 → 原样返回（不重复执行、不重复审计）
        synchronized(results) { results[request.requestId] }?.let { return it }

        // 互斥：同操作在途 → Busy（不排队重放；finally 清理）
        if (inFlight.putIfAbsent(request.operationId, true) != null) {
            return finish(request, dispatchId, start, DispatchResult.Busy(traceOf(request, dispatchId, start, DispatchPhase.SELECTING, "同操作已有调度在途（重复请求被拒）")))
        }
        try {
            val result = run(request, dispatchId, confirmation, start)
            synchronized(results) {
                results[request.requestId] = result
                while (results.size > MAX_CACHED_RESULTS) results.remove(results.keys.first())
            }
            return finish(request, dispatchId, start, result)
        } finally {
            inFlight.remove(request.operationId)
        }
    }

    private suspend fun run(
        request: DispatchRequest,
        dispatchId: String,
        confirmation: PrivilegeExecutionEngine.UserConfirmation,
        start: Long,
    ): DispatchResult {
        // 1~3 解析 / 目录 / 参数
        val requirement = when (val r = OperationRequirement.resolve(catalog, request.operationId, request.params, request.mode, request.allowAlternativeBackends)) {
            is ResolveResult.Ok -> r.requirement
            is ResolveResult.Error -> return when (r.error) {
                ResolveError.UNKNOWN_OPERATION -> DispatchResult.NotSupported(traceOf(request, dispatchId, start, DispatchPhase.RESOLVING, r.detail))
                ResolveError.INVALID_PARAMS -> DispatchResult.NotSupported(traceOf(request, dispatchId, start, DispatchPhase.RESOLVING, "参数不合法：${r.detail}"))
                ResolveError.PINNED_WITH_ALTERNATIVES -> DispatchResult.FallbackRejected(traceOf(request, dispatchId, start, DispatchPhase.RESOLVING, r.detail))
            }
        }

        // 4~7 资格 / 收集 / 匹配 / 选择（矩阵六轴含 L1 档案轴；选择器零放行）
        val candidates = facts.candidates(request.operationId)
        val cells = facts.matrixCells(request.operationId)
        val selection = selector.select(requirement, candidates, cells, policy, clockMs())
        val base = traceOf(request, dispatchId, start, DispatchPhase.SELECTING, "")
        when (selection) {
            is SelectionResult.PinnedUnavailable -> return rejectionToResult(
                base.copy(rejectedCandidates = listOf(selection.rejection), humanDetail = "钉选后端 ${selection.pinnedBackendId} 不可用：${selection.rejection.reason}（不自动改用其它权限模式）"),
                selection.rejection,
            )
            is SelectionResult.Infeasible -> {
                val primary = selection.rejections.firstOrNull()
                    ?: return DispatchResult.NotSupported(base.copy(humanDetail = "无候选后端"))
                return rejectionToResult(base.copy(rejectedCandidates = selection.rejections, humanDetail = "无合格后端：${selection.humanSummary}"), primary)
            }
            is SelectionResult.Selected -> Unit
        }
        val selected = selection as SelectionResult.Selected
        val trace0 = base.copy(selectedBackendId = selected.primary.backendId, selectionReason = selected.selectionReason)

        // 8~10 逐候选：复核 → 执行 → 结果 → 回退决策（只在已合格排序列表内）
        val fallbacks = mutableListOf<FallbackRecord>()
        var retriesUsed = 0
        var attemptIndex = 0
        while (attemptIndex < selected.ranked.size) {
            val candidate = selected.ranked[attemptIndex]
            val backendId = candidate.backendId

            // 8 执行前复核授权 / 通道 / 在途（授权撤销与执行并发 → 如实拒绝，不执行）
            // 注意：不可写成 `x?.let { reverify(it) } ?: …`——内层返回 null（复核通过）会误落兜底分支
            val current = facts.reverify(backendId)
            val reverifyRejection = if (current == null) {
                CandidateRejection(backendId, RejectionAxis.UNREGISTERED, "执行前复核：后端已不存在")
            } else {
                reverify(current)
            }
            if (reverifyRejection != null) {
                // 复核失败 = 后端当前不可用（不是「执行中超时」）——不重试同一后端，直接走换后端闸门
                val failure = when (reverifyRejection.axis) {
                    RejectionAxis.NOT_AUTHORIZED -> FailureClass.NOT_AUTHORIZED
                    RejectionAxis.IN_FLIGHT -> FailureClass.BUSY
                    else -> FailureClass.UNAVAILABLE
                }
                val natural = rejectionToResult(trace0.copy(phase = DispatchPhase.REVERIFYING, humanDetail = "执行前复核未通过：${reverifyRejection.reason}"), reverifyRejection)
                val next = consultFallback(request, requirement, selected, candidate, failure, Progress.NOT_SENT, retriesUsed, fallbacks, natural, trace0, attemptIndex)
                if (next is FallbackConsult.Pending) { attemptIndex = next.nextIndex; if (next.retrySame) retriesUsed++ } else return (next as FallbackConsult.Terminal).result
                continue
            }

            // 9 进入已授权执行路径（引擎 16 相位闭环；调度层截止 = 结果未知而非猜测）
            val sentTrace = trace0.copy(phase = DispatchPhase.EXECUTING)
            val outcome = withTimeoutOrNull(policy.executionDeadlineMs) {
                engine.execute(backendId, requirement, request.payload, confirmation)
            }
            val (result, failure, progress) = if (outcome == null) {
                timedOut(requirement, sentTrace)
            } else {
                mapEngineOutcome(outcome, requirement, sentTrace)
            }
            // 成功也要携带回退轨迹（「本次由 X 执行（自动回退自 Y）」对用户可见）
            if (result is DispatchResult.Success) return result.withTrace(result.trace.copy(fallbacks = fallbacks.toList()))
            val next = consultFallback(request, requirement, selected, candidate, failure, progress, retriesUsed, fallbacks, result, trace0, attemptIndex)
            if (next is FallbackConsult.Pending) { attemptIndex = next.nextIndex; if (next.retrySame) retriesUsed++ } else return (next as FallbackConsult.Terminal).result
        }
        return DispatchResult.FallbackRejected(trace0.copy(humanDetail = "无可用执行路径（候选耗尽）", fallbacks = fallbacks))
    }

    /** 调度层截止：引擎未在预算内返回——已发出请求、结果未知（只读可重试；有副作用须手动核验）。 */
    private fun timedOut(requirement: OperationRequirement, sent: DispatchTrace): Triple<DispatchResult, FailureClass, Progress> {
        val idem = requirement.spec.idempotency
        val t = sent.copy(executionRequestSent = true, failureKind = FailureClass.TIMEOUT)
        return if (idem == Idempotency.READ_ONLY) {
            Triple(DispatchResult.TimedOut(t.copy(sideEffects = SideEffects.NONE, retryAllowed = true, humanDetail = "执行超时（只读操作——可重试）")), FailureClass.TIMEOUT, Progress.SENT_OUTCOME_UNKNOWN)
        } else {
            Triple(
                DispatchResult.ExecutionStateUnknown(t.copy(sideEffects = SideEffects.UNKNOWN, retryAllowed = idem == Idempotency.IDEMPOTENT_WRITE, humanDetail = "执行超时且结果未知（已发出执行请求）——请手动核验设备状态")),
                FailureClass.TIMEOUT, Progress.SENT_OUTCOME_UNKNOWN,
            )
        }
    }

    /** 回退咨询：仅 Auto 模式；决策为 Retry / Switch 时返回 [FallbackPending]，否则返回终态结果。 */
    private fun consultFallback(
        request: DispatchRequest,
        requirement: OperationRequirement,
        selected: SelectionResult.Selected,
        candidate: ScoredCandidate,
        failure: FailureClass,
        progress: Progress,
        retriesUsed: Int,
        fallbacks: MutableList<FallbackRecord>,
        natural: DispatchResult,
        trace0: DispatchTrace,
        attemptIndex: Int,
    ): FallbackConsult {
        if (request.mode !is DispatchMode.Auto) return FallbackConsult.Terminal(natural) // 钉选：永不咨询回退表（不静默替换模式）
        val next = selected.ranked.getOrNull(attemptIndex + 1) // 理由：列表越界 = 无备选（null 走「无其它可用后端」分支，非吞没异常）
        val alternative = next?.let { FallbackDecisionTable.Alternative(it.backendId, it.elevationFit, equivalent = true) }
        val decision = FallbackDecisionTable.decide(policy, requirement.spec.idempotency, failure, progress, candidate.elevationFit, alternative, request.allowAlternativeBackends, retriesUsed)
        val record = FallbackRecord(candidate.backendId, (decision as? Decision.SwitchBackend)?.alternative?.backendId, failure, decision::class.simpleName ?: "?", clockMs())
        return when (decision) {
            is Decision.RetrySameBackend -> {
                fallbacks += record
                fallbackAudit.record(record, trace0.dispatchId, requirement.spec.operationId)
                FallbackConsult.Pending(attemptIndex, retrySame = true)
            }
            is Decision.SwitchBackend -> {
                fallbacks += record
                fallbackAudit.record(record, trace0.dispatchId, requirement.spec.operationId)
                FallbackConsult.Pending(attemptIndex + 1, retrySame = false)
            }
            is Decision.FallbackRejected -> FallbackConsult.Terminal(
                DispatchResult.FallbackRejected(
                    natural.trace.copy(fallbacks = fallbacks + record, failureKind = failure, humanDetail = "${natural.trace.humanDetail}；回退被拒绝：${decision.reason}"),
                ),
            )
            is Decision.NoFallback -> FallbackConsult.Terminal(natural.withTrace(natural.trace.copy(fallbacks = fallbacks + record, failureKind = failure)))
        }
    }

    /** 执行前复核（授权撤销 / 通道断开 / 在途 / 不可用）。 */
    private fun reverify(c: BackendCandidateState): CandidateRejection? = when {
        c.authorization == AuthorizationState.NOT_GRANTED -> CandidateRejection(c.backendId, RejectionAxis.NOT_AUTHORIZED, "执行前复核：授权已撤销")
        !c.channelConnected -> CandidateRejection(c.backendId, RejectionAxis.CHANNEL_DISCONNECTED, "执行前复核：通道已断开")
        c.inFlight -> CandidateRejection(c.backendId, RejectionAxis.IN_FLIGHT, "执行前复核：后端已有执行在途")
        c.status != BackendStatus.AVAILABLE -> CandidateRejection(c.backendId, RejectionAxis.UNAVAILABLE, "执行前复核：后端运行时不可用")
        else -> null
    }

    /** 引擎结论 → 统一结果（+ 回退表输入：失败类型 / 执行进度）。发送标志按拒绝类别如实标注。 */
    private fun mapEngineOutcome(
        outcome: PrivilegeExecutionEngine.ExecutionResult,
        requirement: OperationRequirement,
        trace: DispatchTrace,
    ): Triple<DispatchResult, FailureClass, Progress> {
        val idem = requirement.spec.idempotency
        return when (outcome) {
            is PrivilegeExecutionEngine.ExecutionResult.Success -> Triple(
                DispatchResult.Success(outcome.sessionId, outcome.elevation, trace.copy(executionRequestSent = true, sideEffects = if (idem == Idempotency.READ_ONLY) SideEffects.NONE else SideEffects.POSSIBLE, auditRef = outcome.sessionId, humanDetail = "成功")),
                FailureClass.EXECUTION_FAILED, Progress.RETURNED_FAILED,
            )

            is PrivilegeExecutionEngine.ExecutionResult.Rejected -> {
                val t = trace.copy(auditRef = outcome.sessionId, humanDetail = outcome.humanDetail)
                when (outcome.reason) {
                    PrivilegeExecutionEngine.RejectionKind.PREFLIGHT_REJECTED -> Triple(DispatchResult.EligibilityInsufficient(t), FailureClass.DEVICE_INCOMPATIBLE, Progress.NOT_SENT)
                    PrivilegeExecutionEngine.RejectionKind.USER_DENIED -> Triple(DispatchResult.UserDenied(t.copy(retryAllowed = true)), FailureClass.USER_DENIED, Progress.NOT_SENT)
                    // 授权请求已发出（su 弹窗 / 授权动作）——被拒或超时：授权是用户动作
                    PrivilegeExecutionEngine.RejectionKind.AUTHORIZATION_FAILED -> Triple(DispatchResult.NotAuthorized(t.copy(executionRequestSent = true, retryAllowed = true)), FailureClass.NOT_AUTHORIZED, Progress.NOT_SENT)
                    // 身份读回命令已执行
                    PrivilegeExecutionEngine.RejectionKind.IDENTITY_FAILED -> Triple(DispatchResult.CapabilityInsufficient(t.copy(executionRequestSent = true)), FailureClass.IDENTITY_MISMATCH, Progress.RETURNED_FAILED)
                    PrivilegeExecutionEngine.RejectionKind.POST_CONDITION_FAILED -> Triple(DispatchResult.ExecutionFailed(t.copy(executionRequestSent = true, retryAllowed = true)), FailureClass.EXECUTION_FAILED, Progress.RETURNED_FAILED)
                    PrivilegeExecutionEngine.RejectionKind.OPERATION_PAYLOAD_INVALID -> Triple(DispatchResult.NotSupported(t), FailureClass.PAYLOAD_INVALID, Progress.NOT_SENT)
                    PrivilegeExecutionEngine.RejectionKind.OPERATION_EXECUTION_FAILED ->
                        if (idem == Idempotency.NON_IDEMPOTENT_WRITE) {
                            // 载荷可能已提交（spawn 不等待）——状态未知，绝不整单报失败
                            Triple(DispatchResult.ExecutionStateUnknown(t.copy(executionRequestSent = true, sideEffects = SideEffects.UNKNOWN, humanDetail = "${outcome.humanDetail}——启动命令可能已提交，结果未知；请手动核验（daemon 就绪由 Binder 探测独立裁决）")), FailureClass.UNKNOWN_STATE, Progress.SENT_OUTCOME_UNKNOWN)
                        } else {
                            Triple(DispatchResult.ExecutionFailed(t.copy(executionRequestSent = true, retryAllowed = true)), FailureClass.EXECUTION_FAILED, Progress.RETURNED_FAILED)
                        }
                    PrivilegeExecutionEngine.RejectionKind.BUSY_IN_FLIGHT -> Triple(DispatchResult.Busy(t), FailureClass.BUSY, Progress.NOT_SENT)
                    // 引擎实查不可用（未发出请求）——按 Unavailable 走换后端闸门，不重试同一后端
                    PrivilegeExecutionEngine.RejectionKind.BACKEND_UNAVAILABLE -> Triple(DispatchResult.ChannelDisconnected(t.copy(retryAllowed = true)), FailureClass.UNAVAILABLE, Progress.NOT_SENT)
                    PrivilegeExecutionEngine.RejectionKind.BACKEND_NOT_REGISTERED -> Triple(DispatchResult.BackendNotInitialized(t), FailureClass.UNAVAILABLE, Progress.NOT_SENT)
                }
            }
        }
    }

    private fun rejectionToResult(trace: DispatchTrace, r: CandidateRejection): DispatchResult = when (r.axis) {
        RejectionAxis.UNREGISTERED, RejectionAxis.NOT_INITIALIZED -> DispatchResult.BackendNotInitialized(trace)
        RejectionAxis.CHANNEL_DISCONNECTED -> DispatchResult.ChannelDisconnected(trace.copy(retryAllowed = true))
        RejectionAxis.NOT_AUTHORIZED -> DispatchResult.NotAuthorized(trace.copy(retryAllowed = true))
        RejectionAxis.CAPABILITY_UNSUPPORTED, RejectionAxis.CAPABILITY_EVIDENCE_MISSING, RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, RejectionAxis.ELEVATION_INSUFFICIENT -> DispatchResult.CapabilityInsufficient(trace)
        RejectionAxis.COMPAT_INDETERMINATE -> DispatchResult.CompatibilityIndeterminate(trace)
        // 六轴未全过：档案轴 / 不可判定 → 资格 / 兼容；其余轴 → 能力
        RejectionAxis.GATE_REJECTED -> when {
            r.reason.contains("INDETERMINATE") -> DispatchResult.CompatibilityIndeterminate(trace)
            r.reason.contains("档案") || r.reason.contains("NO_PROFILE") || r.reason.contains("L1") || r.reason.contains("UNSUPPORTED") -> DispatchResult.EligibilityInsufficient(trace)
            else -> DispatchResult.CapabilityInsufficient(trace)
        }
        RejectionAxis.UNAVAILABLE -> DispatchResult.ChannelDisconnected(trace.copy(retryAllowed = true))
        RejectionAxis.IN_FLIGHT -> DispatchResult.Busy(trace)
    }

    private fun traceOf(request: DispatchRequest, dispatchId: String, start: Long, phase: DispatchPhase, detail: String): DispatchTrace = DispatchTrace(
        dispatchId = dispatchId, operationId = request.operationId, requestedMode = request.mode,
        selectedBackendId = null, selectionReason = null, rejectedCandidates = emptyList(), phase = phase,
        executionRequestSent = false, sideEffects = SideEffects.NONE, retryAllowed = false, failureKind = null,
        fallbacks = emptyList(), auditRef = dispatchId, humanDetail = detail, startedAtEpochMs = start, endedAtEpochMs = clockMs(),
    )

    /** 11 审计（只记标识 / 枚举 / 计数——零命令内容、零用户输入）。 */
    private fun finish(request: DispatchRequest, dispatchId: String, start: Long, result: DispatchResult): DispatchResult {
        val t = result.trace
        audit.record(
            DispatchAuditRecord(
                dispatchId = dispatchId, operationId = request.operationId, outcomeKind = result.kindName, phase = t.phase,
                selectedBackendId = t.selectedBackendId, requestedMode = request.mode.toString(), selectionReason = t.selectionReason,
                rejectedCandidateCount = t.rejectedCandidates.size, fallbackCount = t.fallbacks.size, executionRequestSent = t.executionRequestSent,
                sideEffects = t.sideEffects, failureKind = t.failureKind, durationMs = clockMs() - start, atEpochMs = clockMs(),
                engineSessionId = t.auditRef.takeIf { it.startsWith("px-") },
            ),
        )
        return result
    }

    private fun DispatchResult.withTrace(t: DispatchTrace): DispatchResult = when (this) {
        is DispatchResult.Success -> copy(trace = t)
        is DispatchResult.UserDenied -> copy(trace = t)
        is DispatchResult.NotAuthorized -> copy(trace = t)
        is DispatchResult.EligibilityInsufficient -> copy(trace = t)
        is DispatchResult.NotSupported -> copy(trace = t)
        is DispatchResult.CapabilityInsufficient -> copy(trace = t)
        is DispatchResult.CompatibilityIndeterminate -> copy(trace = t)
        is DispatchResult.BackendNotInitialized -> copy(trace = t)
        is DispatchResult.ChannelDisconnected -> copy(trace = t)
        is DispatchResult.TimedOut -> copy(trace = t)
        is DispatchResult.Cancelled -> copy(trace = t)
        is DispatchResult.ExecutionFailed -> copy(trace = t)
        is DispatchResult.PartialExecution -> copy(trace = t)
        is DispatchResult.ExecutionStateUnknown -> copy(trace = t)
        is DispatchResult.FallbackRejected -> copy(trace = t)
        is DispatchResult.Busy -> copy(trace = t)
    }

    private companion object {
        const val MAX_CACHED_RESULTS = 64
    }
}
