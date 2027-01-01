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
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 调度请求（值对象——操作标识 + 原始参数 + 用户模式 + 幂等键 + 封闭载荷）。 */
data class DispatchRequest(
    val operationId: String,
    val params: Map<String, String> = emptyMap(),
    val mode: DispatchMode,
    /**
     * 幂等键：同一 requestId 重投递返回既有结论，**不重复执行**（重复请求防护）。
     * 用户显式重试须使用新的 requestId（既有结论含失败——重试是新请求，不是重投递）。
     * requestId 由调用方生成（现役 = 每次 UUID），不得跨操作 / 参数 / 模式复用。
     */
    val requestId: String,
    val allowAlternativeBackends: Boolean = false,
    /**
     * 封闭载荷（仅引擎白名单操作携带——由引擎阶段 0 校验，调度器不解读）。
     * 注意：[params] 过目录 schema 校验后**不被执行路径消费**；执行以本载荷为准，
     * 引擎阶段 0 的等值断言是比 schema 更强的校验（两处须由同一调用点从同一来源构造）。
     */
    val payload: OperationPayload? = null,
)

/** 后端事实源（:app 按通道事实逐项填充——零推断；测试注入脚本化实现）。 */
interface BackendFactsProvider {
    /** 针对指定操作采集候选事实（白名单 / 能力证据按操作绑定）。 */
    suspend fun candidates(operationId: String): List<BackendCandidateState>
    suspend fun matrixCells(operationId: String): Map<String, BackendCapabilityMatrix.CellVerdict>

    /** 执行前复核（授权撤销 / 通道死亡 / 在途 / 能力变化——按**本次操作**取当前事实；null = 后端已不存在）。 */
    suspend fun reverify(backendId: String, operationId: String): BackendCandidateState?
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

/** 单次调度中「当前这一次尝试」的进度标记（截止与异常映射的事实依据；每次尝试重置）。 */
private class DispatchProgress {
    /** 用户确认已给出（无论同意 / 拒绝）——截止从此刻起算；按尝试重置（重试 / 换后端后引擎会再次征询）。 */
    var confirmationResolved = CompletableDeferred<Unit>()

    /** 引擎已被调用（请求进入 16 相位闭环）。 */
    @Volatile var engineEntered = false

    /** 当前尝试的轨迹与回退轨迹（异常映射沿用——不丢「在哪一个后端上出的事」）。 */
    @Volatile var currentTrace: DispatchTrace? = null
    @Volatile var currentFallbacks: List<FallbackRecord> = emptyList()
}

/**
 * P11-D · 统一权限调度器（编排面——授权书 5.4 十二步）。
 *
 *  1 接收请求 → 2 校验目录 → 3 校验参数 → 4 资格判定（六轴矩阵档案轴 = PreFlight 同源；
 *  引擎阶段 1 再判）→ 5 收集后端状态 → 6 能力匹配 → 7 选择后端 → 8 执行前复核授权 /
 *  通道 / 能力 → 9 经引擎闭环执行 → 10 收集结果（含回退决策）→ 11 审计 → 12 清理。
 *
 * 纪律：
 *  - **零放行面**：本类不产生任何执行许可——执行唯一经引擎四条件；
 *  - **四机制分层**：兼容证据（档案 → 矩阵档案轴）/ 资格判定 / 后端能力 / 用户授权与执行
 *    许可分别由矩阵、引擎、选择器、引擎阶段 6~8 承担，互不代行；
 *  - **一次请求不重复执行**：同操作在途互斥（Busy）+ requestId 幂等缓存；
 *  - **回退不升级**：只在选择器已合格的排序列表内、经决策表放行、且执行前复核通过；
 *  - **用户钉选不替换**：Pinned 模式永不咨询回退表；
 *  - **截止不计用户思考时间**：执行截止自用户确认起算（与直连路径一致）；截止为软截止——
 *    引擎内阻塞式 su 调用不可中断，调度器在引擎真正退出前不返回（绝不与在途执行重叠）；
 *  - **异常不静默**：调度路径上的任何异常映射为终态结果并审计（调用方取消除外——如实传播）；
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
    /** P11-E：审计耐久门（执行前落 STARTED 审计；写失败即拒绝执行）。null = 不设门（P11-D 行为）。 */
    private val auditGate: AuditDurabilityGate? = null,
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

        // 互斥：同操作在途 → Busy（不排队重放；finally 清理）。F-POST-02：重复请求拒绝同样携带失败类型
        if (inFlight.putIfAbsent(request.operationId, true) != null) {
            return finish(request, dispatchId, start, DispatchResult.Busy(traceOf(request, dispatchId, start, DispatchPhase.SELECTING, "同操作已有调度在途（重复请求被拒）").copy(failureKind = FailureClass.BUSY)))
        }
        val progress = DispatchProgress()
        try {
            val result = try {
                run(request, dispatchId, confirmation, start, progress)
            } catch (e: CancellationException) {
                // 调用方作用域取消（页面销毁等）——不是本调度器的结论，如实传播；在途由 finally 释放
                throw e
            } catch (e: Exception) {
                exceptionToResult(request, dispatchId, start, progress, e)
            }
            val final = finish(request, dispatchId, start, result)
            synchronized(results) {
                results[request.requestId] = final // 缓存与首次返回同一实例（重投递原样返回）
                while (results.size > MAX_CACHED_RESULTS) results.remove(results.keys.first())
            }
            return final
        } finally {
            inFlight.remove(request.operationId)
        }
    }

    private suspend fun run(
        request: DispatchRequest,
        dispatchId: String,
        confirmation: PrivilegeExecutionEngine.UserConfirmation,
        start: Long,
        progress: DispatchProgress,
    ): DispatchResult {
        // 1~3 解析 / 目录 / 参数（F-POST-02：解析段早退同样携带结构化失败类型——只进轨迹 / 审计 / UI，不参与放行）
        val requirement = when (val r = OperationRequirement.resolve(catalog, request.operationId, request.params, request.mode, request.allowAlternativeBackends)) {
            is ResolveResult.Ok -> r.requirement
            is ResolveResult.Error -> return when (r.error) {
                ResolveError.UNKNOWN_OPERATION -> DispatchResult.NotSupported(traceOf(request, dispatchId, start, DispatchPhase.RESOLVING, r.detail).copy(failureKind = FailureClass.NOT_SUPPORTED))
                ResolveError.INVALID_PARAMS -> DispatchResult.NotSupported(traceOf(request, dispatchId, start, DispatchPhase.RESOLVING, "参数不合法：${r.detail}").copy(failureKind = FailureClass.PAYLOAD_INVALID))
                ResolveError.PINNED_WITH_ALTERNATIVES -> DispatchResult.FallbackRejected(traceOf(request, dispatchId, start, DispatchPhase.RESOLVING, r.detail).copy(failureKind = FailureClass.NOT_SUPPORTED))
            }
        }

        // 4~7 资格 / 收集 / 匹配 / 选择（矩阵六轴含 L1 档案轴；选择器零放行）。
        // F-POST-02（OPEN-7 裁决后落地）：PinnedUnavailable / Infeasible 等选择阶段早退此前不带 failureKind
        //（终态审计行缺结构化失败类型）——现统一补齐：复用执行前复核同款「淘汰轴 → FailureClass」映射，
        // 与回退咨询路径同源。该字段只进轨迹 / 审计 / UI 展示，不参与放行、调度顺序与回退决策。
        val candidates = facts.candidates(request.operationId)
        val cells = facts.matrixCells(request.operationId)
        val selection = selector.select(requirement, candidates, cells, policy, clockMs())
        when (selection) {
            is SelectionResult.PinnedUnavailable -> {
                val t = traceOf(request, dispatchId, start, DispatchPhase.SELECTING, "钉选后端 ${selection.pinnedBackendId} 不可用：${selection.rejection.reason}（不自动改用其它权限模式）")
                    .copy(selectedBackendId = selection.pinnedBackendId, rejectedCandidates = listOf(selection.rejection))
                return rejectionToResult(t, selection.rejection)
            }
            is SelectionResult.Infeasible -> {
                val primary = selection.rejections.firstOrNull()
                    ?: return DispatchResult.NotSupported(traceOf(request, dispatchId, start, DispatchPhase.SELECTING, "无候选后端").copy(failureKind = FailureClass.NOT_SUPPORTED))
                return rejectionToResult(
                    traceOf(request, dispatchId, start, DispatchPhase.SELECTING, "无合格后端：${selection.humanSummary}")
                        .copy(rejectedCandidates = selection.rejections),
                    primary,
                )
            }
            is SelectionResult.Selected -> Unit
        }
        val selected = selection as SelectionResult.Selected
        val trace0 = DispatchTrace(
            dispatchId = dispatchId, operationId = request.operationId, requestedMode = request.mode,
            selectedBackendId = selected.primary.backendId, selectionReason = selected.selectionReason,
            rejectedCandidates = selected.rejections, phase = DispatchPhase.SELECTING,
            executionRequestSent = false, sideEffects = SideEffects.NONE, retryAllowed = false, failureKind = null,
            fallbacks = emptyList(), auditRef = dispatchId, humanDetail = "", startedAtEpochMs = start, endedAtEpochMs = start,
        )

        // 8~10 逐候选：复核 → 执行 → 结果 → 回退决策（只在已合格排序列表内）
        val fallbacks = mutableListOf<FallbackRecord>()
        var retriesUsed = 0
        var attemptIndex = 0
        // F-POST-02：最近一次尝试的失败类型（「候选耗尽」防御路径的失败类型来源——不猜测）
        var lastFailureClass: FailureClass? = null
        while (attemptIndex < selected.ranked.size) {
            val candidate = selected.ranked[attemptIndex]
            val backendId = candidate.backendId
            // 每次尝试的轨迹以「实际尝试的后端」为选中后端（回退后不再停留在主选）
            val attemptTrace = trace0.copy(selectedBackendId = backendId)
            progress.confirmationResolved = CompletableDeferred() // 每次尝试重新等待确认——截止不得覆盖新一轮的确认等待
            progress.engineEntered = false
            progress.currentTrace = attemptTrace
            progress.currentFallbacks = fallbacks.toList()

            // 8 执行前复核授权 / 通道 / 在途 / 能力（授权撤销与执行并发 → 如实拒绝，不执行）
            // 注意：不可写成 `x?.let { reverify(it) } ?: …`——内层返回 null（复核通过）会误落兜底分支
            val current = facts.reverify(backendId, request.operationId)
            val reverifyRejection = if (current == null) {
                CandidateRejection(backendId, RejectionAxis.UNREGISTERED, "执行前复核：后端已不存在")
            } else {
                reverify(current, requirement.spec.operationId)
            }
            if (reverifyRejection != null) {
                // 复核失败 = 后端当前不可用（不是「执行中超时」）——不重试同一后端，直接走换后端闸门
                val failure = failureClassOf(reverifyRejection.axis)
                lastFailureClass = failure
                val natural = rejectionToResult(attemptTrace.copy(phase = DispatchPhase.REVERIFYING, humanDetail = "执行前复核未通过：${reverifyRejection.reason}"), reverifyRejection)
                when (val next = consultFallback(request, requirement, selected, candidate, failure, Progress.NOT_SENT, retriesUsed, fallbacks, natural, attemptIndex)) {
                    is FallbackConsult.Pending -> {
                        attemptIndex = next.nextIndex
                        if (next.retrySame) retriesUsed++ else retriesUsed = 0 // 预算按后端计：换到新后端即重置
                    }
                    is FallbackConsult.Terminal -> return next.result
                }
                continue
            }

            // 9 进入已授权执行路径（引擎 16 相位闭环；调度层截止 = 结果未知而非猜测）
            val sentTrace = attemptTrace.copy(phase = DispatchPhase.EXECUTING)
            // P11-E 审计不可丢：进入引擎之前先落本次尝试的 STARTED 审计；写失败 → 拒绝执行（未发出请求）
            auditGate?.let { gate ->
                try {
                    gate.ensureDurable(
                        DispatchAuditRecord(
                            dispatchId = dispatchId, operationId = request.operationId, outcomeKind = STARTED_OUTCOME, phase = DispatchPhase.EXECUTING,
                            selectedBackendId = backendId, requestedMode = request.mode.toString(), selectionReason = attemptTrace.selectionReason,
                            rejectedCandidateCount = attemptTrace.rejectedCandidates.size, fallbackCount = fallbacks.size, executionRequestSent = false,
                            sideEffects = SideEffects.NONE, failureKind = null, durationMs = clockMs() - start, atEpochMs = clockMs(), engineSessionId = null,
                        ),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val name = e::class.simpleName ?: "Exception"
                    return DispatchResult.AuditUnavailable(
                        sentTrace.copy(
                            executionRequestSent = false, sideEffects = SideEffects.NONE, retryAllowed = true,
                            fallbacks = fallbacks.toList(), // 已实际发生的回退不因本次被拒而丢失
                            humanDetail = "审计不可写（$name）——已拒绝执行，未发出执行请求；存储恢复后可重试",
                        ),
                    )
                }
            }
            // 用户确认由引擎阶段 6 发起；确认一旦给出，截止才开始计时（用户思考时间不计入）
            val trackedConfirmation = PrivilegeExecutionEngine.UserConfirmation { op, name ->
                val answer = confirmation.confirm(op, name)
                progress.confirmationResolved.complete(Unit)
                answer
            }
            val outcome = withDeadlineAfterConfirmation(policy.executionDeadlineMs, progress) {
                progress.engineEntered = true
                engine.execute(backendId, requirement, request.payload, trackedConfirmation)
            }
            val (rawResult, failure, progressStage) = if (outcome == null) {
                timedOut(requirement, sentTrace)
            } else {
                mapEngineOutcome(outcome, requirement, sentTrace)
            }
            if (rawResult !is DispatchResult.Success) lastFailureClass = failure
            // 失败类型写入轨迹（钉选模式不经回退咨询——否则生产路径的审计恒缺该字段）
            val result = rawResult.withTrace(rawResult.trace.copy(failureKind = if (rawResult is DispatchResult.Success) null else failure))
            // 成功也要携带回退轨迹（「本次由 X 执行（自动回退自 Y）」对用户可见）
            if (result is DispatchResult.Success) return result.withTrace(result.trace.copy(fallbacks = fallbacks.toList()))
            when (val next = consultFallback(request, requirement, selected, candidate, failure, progressStage, retriesUsed, fallbacks, result, attemptIndex)) {
                is FallbackConsult.Pending -> {
                    attemptIndex = next.nextIndex
                    if (next.retrySame) retriesUsed++ else retriesUsed = 0
                }
                is FallbackConsult.Terminal -> return next.result
            }
        }
        // 防御路径（分析上不可达——SwitchBackend 只在确有下一位时放行；见 F-POST-02 说明）：
        // 失败类型取最近一次尝试的实录值，无实录则不猜（保持无 failureKind——此时无任何失败可归类）
        return DispatchResult.FallbackRejected(trace0.copy(humanDetail = "无可用执行路径（候选耗尽）", fallbacks = fallbacks, failureKind = lastFailureClass))
    }

    /**
     * 执行截止：**自用户确认起算**（确认前的等待不计时——与直连路径一致，避免把「用户还没点确认」
     * 误判为执行超时）。超时取消引擎协程；软截止——引擎内阻塞式 su 调用退出前本函数不返回。
     * 返回 null = 截止已到；调用方作用域被取消时如实抛出 CancellationException。
     */
    private suspend fun <T> withDeadlineAfterConfirmation(deadlineMs: Long, progress: DispatchProgress, block: suspend () -> T): T? = coroutineScope {
        val timedOut = AtomicBoolean(false)
        val job = async { block() }
        val watchdog = launch {
            progress.confirmationResolved.await()
            delay(deadlineMs)
            timedOut.set(true)
            job.cancel(CancellationException("P11-D 执行截止 ${deadlineMs}ms"))
        }
        try {
            job.await()
        } catch (e: CancellationException) {
            if (timedOut.get()) null else throw e
        } finally {
            watchdog.cancel()
        }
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

    /** P11-E：回退审计先于自动动作落账；出口抛出 = 审计不可写 → 返回 false（调用方不得执行该自动动作）。 */
    private fun auditFallback(record: FallbackRecord, dispatchId: String, operationId: String): Boolean = try {
        fallbackAudit.record(record, dispatchId, operationId)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    /** P11-E：自动回退因审计不可写而被拒绝——沿用「回退被拒绝」的结果语义，不升级、不重试。 */
    private fun fallbackBlockedByAudit(natural: DispatchResult, failure: FailureClass, progress: Progress, fallbacks: List<FallbackRecord>): FallbackConsult.Terminal =
        if (progress == Progress.NOT_SENT) {
            FallbackConsult.Terminal(
                DispatchResult.FallbackRejected(
                    natural.trace.copy(failureKind = failure, fallbacks = fallbacks.toList(), humanDetail = "${natural.trace.humanDetail}；自动回退被拒绝：审计不可写"),
                ),
            )
        } else {
            FallbackConsult.Terminal(
                natural.withTrace(natural.trace.copy(failureKind = failure, fallbacks = fallbacks.toList(), humanDetail = "${natural.trace.humanDetail}；未自动回退：审计不可写")),
            )
        }

    /**
     * 回退咨询：仅 Auto 模式；决策为 Retry / Switch 时返回 [FallbackConsult.Pending]，否则返回终态结果。
     * 只有**实际发生**的重试 / 切换写入回退轨迹并落回退审计；被拒绝 / 无回退的决策只体现在
     * 结果种类、失败类型与人话中（回退计数不虚高）。决策表给出的「可否重试 / 须否手动核验」回写轨迹。
     */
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
        attemptIndex: Int,
    ): FallbackConsult {
        val auto = request.mode is DispatchMode.Auto
        // 备选 = 已合格排序列表中的下一位（ranked 成员对本操作六轴全过 = 能力等价；贴合度不高于主选才可放行）；钉选模式无备选
        val next = selected.ranked.getOrNull(attemptIndex + 1) // 理由：列表越界 = 无备选（null 走「无其它可用后端」分支，非吞没异常）
        val alternative = if (auto) next?.let { FallbackDecisionTable.Alternative(it.backendId, it.elevationFit, equivalent = true) } else null
        val decision = FallbackDecisionTable.decide(policy, requirement.spec.idempotency, failure, progress, candidate.elevationFit, alternative, auto && request.allowAlternativeBackends, retriesUsed)
        if (!auto) {
            // 钉选：永不自动重试 / 换后端（不静默替换模式）；只借用决策表的「可否重试 / 须否手动核验」提示
            return if (decision is Decision.NoFallback) {
                FallbackConsult.Terminal(natural.withTrace(natural.trace.copy(failureKind = failure, retryAllowed = decision.retryAllowed, humanDetail = withManualVerification(natural.trace.humanDetail, decision.manualVerification))))
            } else {
                FallbackConsult.Terminal(natural)
            }
        }
        return when (decision) {
            is Decision.RetrySameBackend -> {
                val record = FallbackRecord(candidate.backendId, null, failure, decision::class.simpleName ?: "?", clockMs())
                if (!auditFallback(record, natural.trace.dispatchId, requirement.spec.operationId)) return fallbackBlockedByAudit(natural, failure, progress, fallbacks)
                fallbacks += record // 只记实际发生的重试（审计被拒 = 未发生）
                FallbackConsult.Pending(attemptIndex, retrySame = true)
            }
            is Decision.SwitchBackend -> {
                val record = FallbackRecord(candidate.backendId, decision.alternative.backendId, failure, decision::class.simpleName ?: "?", clockMs())
                if (!auditFallback(record, natural.trace.dispatchId, requirement.spec.operationId)) return fallbackBlockedByAudit(natural, failure, progress, fallbacks)
                fallbacks += record // 只记实际发生的切换
                FallbackConsult.Pending(attemptIndex + 1, retrySame = false)
            }
            is Decision.FallbackRejected -> FallbackConsult.Terminal(
                if (progress == Progress.NOT_SENT) {
                    // 尚未发出：失败原因就是「无法获得可用执行路径」→ 回退被拒绝即结论
                    DispatchResult.FallbackRejected(
                        natural.trace.copy(failureKind = failure, fallbacks = fallbacks.toList(), humanDetail = "${natural.trace.humanDetail}；回退被拒绝：${decision.reason}"),
                    )
                } else {
                    // 已发出：操作本身的结论（超时 / 失败 / 未知）是主结论；回退被拒只是补充说明
                    natural.withTrace(
                        natural.trace.copy(failureKind = failure, fallbacks = fallbacks.toList(), humanDetail = "${natural.trace.humanDetail}；未自动回退：${decision.reason}"),
                    )
                },
            )
            is Decision.NoFallback -> FallbackConsult.Terminal(
                natural.withTrace(
                    natural.trace.copy(
                        failureKind = failure, fallbacks = fallbacks.toList(), retryAllowed = decision.retryAllowed,
                        humanDetail = withManualVerification(natural.trace.humanDetail, decision.manualVerification),
                    ),
                ),
            )
        }
    }

    /** 执行前复核（授权撤销 / 通道断开 / 在途 / 不可用 / 能力或证据变化——与选择同口径的廉价轴）。 */
    private fun reverify(c: BackendCandidateState, operationId: String): CandidateRejection? {
        val now = clockMs()
        return when {
            c.authorization == AuthorizationState.NOT_GRANTED -> CandidateRejection(c.backendId, RejectionAxis.NOT_AUTHORIZED, "执行前复核：授权已撤销")
            !c.channelConnected -> CandidateRejection(c.backendId, RejectionAxis.CHANNEL_DISCONNECTED, "执行前复核：通道已断开")
            c.inFlight -> CandidateRejection(c.backendId, RejectionAxis.IN_FLIGHT, "执行前复核：后端已有执行在途")
            c.status != BackendStatus.AVAILABLE -> CandidateRejection(c.backendId, RejectionAxis.UNAVAILABLE, "执行前复核：后端运行时不可用")
            !c.supportsOperation -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_UNSUPPORTED, "执行前复核：后端已不再支持本操作")
            c.capabilityEvidence == null || c.capabilityEvidence.operationId != operationId || c.capabilityEvidence.source == CapabilityEvidence.Source.DECLARED ->
                CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_EVIDENCE_MISSING, "执行前复核：本操作的能力证据已不可采信")
            c.capabilityEvidence.isExpired(now, policy.capabilityEvidenceTtlMs) -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, "执行前复核：能力证据已过期")
            else -> null
        }
    }

    /**
     * 引擎结论 → 统一结果（+ 回退表输入：失败类型 / 执行进度）。
     * `executionRequestSent` = 执行请求（载荷 / 读回命令）是否已发往后端；仅发起授权请求（su 弹窗）不算。
     */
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
                    // 仅发起授权请求（su 弹窗）即被拒 / 超时——执行请求未发出
                    PrivilegeExecutionEngine.RejectionKind.AUTHORIZATION_FAILED -> Triple(DispatchResult.NotAuthorized(t.copy(retryAllowed = true)), FailureClass.NOT_AUTHORIZED, Progress.NOT_SENT)
                    // 身份读回命令已执行（以目标身份运行）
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

    /**
     * 淘汰轴 → 失败类型（F-POST-02：选择阶段早退与执行前复核**同源**的轴映射——两类路径的
     * `failureKind` 语义完全一致，不存在同轴不同类）。
     */
    private fun failureClassOf(axis: RejectionAxis): FailureClass = when (axis) {
        RejectionAxis.NOT_AUTHORIZED -> FailureClass.NOT_AUTHORIZED
        RejectionAxis.IN_FLIGHT -> FailureClass.BUSY
        RejectionAxis.CAPABILITY_UNSUPPORTED, RejectionAxis.CAPABILITY_EVIDENCE_MISSING,
        RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, RejectionAxis.ELEVATION_INSUFFICIENT,
        -> FailureClass.NOT_SUPPORTED
        RejectionAxis.COMPAT_INDETERMINATE, RejectionAxis.GATE_REJECTED -> FailureClass.DEVICE_INCOMPATIBLE
        else -> FailureClass.UNAVAILABLE
    }

    /**
     * 候选淘汰 → 统一结果（按淘汰轴结构化映射；六轴未全过按首个失败轴判定）。
     * F-POST-02：淘汰路径的终态结果携带 [FailureClass]（此前选择阶段早退的审计行不带 failureKind——
     * 该字段只进轨迹 / 审计 / UI，不参与放行、调度顺序或回退决策）。
     */
    private fun rejectionToResult(trace: DispatchTrace, r: CandidateRejection): DispatchResult {
        val t = trace.copy(failureKind = failureClassOf(r.axis))
        return when (r.axis) {
        RejectionAxis.UNREGISTERED, RejectionAxis.NOT_INITIALIZED -> DispatchResult.BackendNotInitialized(t)
        RejectionAxis.CHANNEL_DISCONNECTED -> DispatchResult.ChannelDisconnected(t.copy(retryAllowed = true))
        RejectionAxis.NOT_AUTHORIZED -> DispatchResult.NotAuthorized(t.copy(retryAllowed = true))
        RejectionAxis.CAPABILITY_UNSUPPORTED, RejectionAxis.CAPABILITY_EVIDENCE_MISSING, RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, RejectionAxis.ELEVATION_INSUFFICIENT -> DispatchResult.CapabilityInsufficient(t)
        RejectionAxis.COMPAT_INDETERMINATE -> DispatchResult.CompatibilityIndeterminate(t)
        // 六轴未全过：档案轴 → 资格不足；格缺失 / 不可判定 / 绑定不符（无失败轴）→ 兼容无法判定；其余轴 → 能力不足
        RejectionAxis.GATE_REJECTED -> when (r.matrixAxis) {
            BackendCapabilityMatrix.Axis.ARCHIVE -> DispatchResult.EligibilityInsufficient(t)
            null -> DispatchResult.CompatibilityIndeterminate(t)
            else -> DispatchResult.CapabilityInsufficient(t)
        }
        RejectionAxis.UNAVAILABLE -> DispatchResult.ChannelDisconnected(t.copy(retryAllowed = true))
        RejectionAxis.IN_FLIGHT -> DispatchResult.Busy(t)
    }
    }

    /** 调度路径异常 → 终态结果（不记录异常消息——可能含路径；只记异常类名）。 */
    private fun exceptionToResult(
        request: DispatchRequest,
        dispatchId: String,
        start: Long,
        progress: DispatchProgress,
        e: Exception,
    ): DispatchResult {
        val name = e::class.simpleName ?: "Exception"
        val readOnly = catalog.find(request.operationId)?.idempotency == Idempotency.READ_ONLY
        // 沿用当前尝试的轨迹（选中后端 / 被拒候选 / 回退轨迹）——异常发生在「哪一个后端上」必须可追溯
        val base = (progress.currentTrace ?: traceOf(request, dispatchId, start, DispatchPhase.COLLECTING, ""))
            .copy(fallbacks = progress.currentFallbacks)
        return if (!progress.confirmationResolved.isCompleted || !progress.engineEntered) {
            // 用户确认前 / 引擎外的异常：执行请求未发出
            DispatchResult.ExecutionFailed(
                base.copy(phase = if (progress.engineEntered) DispatchPhase.EXECUTING else base.phase, executionRequestSent = false, sideEffects = SideEffects.NONE, retryAllowed = true, failureKind = FailureClass.EXECUTION_FAILED, humanDetail = "调度异常（$name）——未发出执行请求，可重试"),
            )
        } else if (readOnly) {
            DispatchResult.ExecutionFailed(
                base.copy(phase = DispatchPhase.EXECUTING, executionRequestSent = true, sideEffects = SideEffects.NONE, retryAllowed = true, failureKind = FailureClass.EXECUTION_FAILED, humanDetail = "调度异常（$name）——执行请求已发出，结果未取得"),
            )
        } else {
            DispatchResult.ExecutionStateUnknown(
                base.copy(phase = DispatchPhase.EXECUTING, executionRequestSent = true, sideEffects = SideEffects.UNKNOWN, retryAllowed = false, failureKind = FailureClass.UNKNOWN_STATE, humanDetail = "调度异常（$name）——执行请求已发出，结果未知；请手动核验设备状态"),
            )
        }
    }

    private fun withManualVerification(detail: String, manualVerification: Boolean): String =
        if (manualVerification && !detail.contains("手动核验")) "$detail——请手动核验设备状态" else detail

    private fun traceOf(request: DispatchRequest, dispatchId: String, start: Long, phase: DispatchPhase, detail: String): DispatchTrace = DispatchTrace(
        dispatchId = dispatchId, operationId = request.operationId, requestedMode = request.mode,
        selectedBackendId = null, selectionReason = null, rejectedCandidates = emptyList(), phase = phase,
        executionRequestSent = false, sideEffects = SideEffects.NONE, retryAllowed = false, failureKind = null,
        fallbacks = emptyList(), auditRef = dispatchId, humanDetail = detail, startedAtEpochMs = start, endedAtEpochMs = clockMs(),
    )

    /** 11 审计（只记标识 / 枚举 / 计数——零命令内容、零用户输入）；结束时间以审计时刻为准。 */
    private fun finish(request: DispatchRequest, dispatchId: String, start: Long, result: DispatchResult): DispatchResult {
        val stamped = result.withTrace(result.trace.copy(endedAtEpochMs = clockMs()))
        val t = stamped.trace
        val durable = try {
            audit.record(
                DispatchAuditRecord(
                    dispatchId = dispatchId, operationId = request.operationId, outcomeKind = result.kindName, phase = t.phase,
                    selectedBackendId = t.selectedBackendId, requestedMode = request.mode.toString(), selectionReason = t.selectionReason,
                    rejectedCandidateCount = t.rejectedCandidates.size, fallbackCount = t.fallbacks.size, executionRequestSent = t.executionRequestSent,
                    sideEffects = t.sideEffects, failureKind = t.failureKind, durationMs = clockMs() - start, atEpochMs = clockMs(),
                    engineSessionId = t.auditRef.takeIf { it.startsWith("px-") },
                ),
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        // P11-E 审计不可丢：执行已经发生——终态审计写失败不能吞掉执行结论，但必须如实标注（UI 可见）
        return if (durable) {
            stamped
        } else {
            stamped.withTrace(t.copy(auditDurable = false, humanDetail = "${t.humanDetail}$AUDIT_NOT_DURABLE_NOTE"))
        }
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
        is DispatchResult.AuditUnavailable -> copy(trace = t)
    }

    private companion object {
        const val MAX_CACHED_RESULTS = 64

        /** 执行前 STARTED 审计记录的类别名（终态记录仍用结果类别名）。 */
        const val STARTED_OUTCOME = "Started"
    }
}
