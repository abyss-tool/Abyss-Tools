package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix

/**
 * P11-D · 选择结论（sealed——无布尔兜底）。
 *
 * **选择器零放行面**：[Selected] 只回答「用谁执行」，不产生任何执行许可——执行仍须
 * 引擎四条件（L1 允许 ∧ 用户明示授权 ∧ L2 断言 ∧ grant 签发）。
 */
sealed interface SelectionResult {
    /** 选中首选 + 全部合格候选的确定性排序（回退只允许在此列表内进行）。 */
    data class Selected(
        val operationId: String,
        val primary: ScoredCandidate,
        val ranked: List<ScoredCandidate>,
        val selectionReason: String,
        /** 本轮被淘汰的候选及原因（可追溯——「为什么没选它」）。 */
        val rejections: List<CandidateRejection> = emptyList(),
    ) : SelectionResult

    /** 无任何候选合格——每个被淘汰候选的主要原因（逐轴人话）。 */
    data class Infeasible(
        val operationId: String,
        val rejections: List<CandidateRejection>,
    ) : SelectionResult {
        val humanSummary: String
            get() = rejections.joinToString("；") { "${it.backendId}：${it.reason}" }.ifBlank { "无候选后端" }
    }

    /** 用户钉选的后端不可用 / 不合格——**不自动改用次选**（如实失败 + 恢复指引）。 */
    data class PinnedUnavailable(
        val operationId: String,
        val pinnedBackendId: String,
        val rejection: CandidateRejection,
    ) : SelectionResult
}

/** 排序后的候选（排序键全部显式——可审计）。 */
data class ScoredCandidate(
    val backendId: String,
    val track: BackendTrack,
    /** 断言等级距 minElevation 的贴合度（越小越贴合——就低就实）。 */
    val elevationFit: Int,
    val trackWeight: Double,
    val registrationOrder: Int,
)

/** 后端选择器接口（纯函数——L3 调度层；输入为事实快照，输出为选择结论）。 */
fun interface BackendSelector {
    /**
     * @param requirement 操作需求（已过目录 / 参数校验）
     * @param candidates 全部后端的事实快照（注册序）
     * @param matrixCells 各后端对本操作的六轴判定（调用方经 [BackendCapabilityMatrix.evaluate] 产出；缺项 = 不可判定）
     * @param policy 调度策略
     * @param nowEpochMs 证据时效判定用时钟
 */
    fun select(
        requirement: OperationRequirement,
        candidates: List<BackendCandidateState>,
        matrixCells: Map<String, BackendCapabilityMatrix.CellVerdict>,
        policy: DispatchPolicy,
        nowEpochMs: Long,
    ): SelectionResult
}

/**
 * 默认选择器（纯函数、零 I/O、零放行）。
 *
 * 规则（《P11-0_权限调度与回退规则.md》§2 + 授权书 5.3）：
 *  1. 钉选：候选集 = {pinned}；不合格 → [SelectionResult.PinnedUnavailable]（不静默换模式）；
 *  2. 合格判定 = 生命周期事实（注册 / 初始化 / 通道 / 授权三态）∧ 能力事实（白名单 / 证据
 *     未过期 / 断言等级 ≥ 要求）∧ 兼容可判定 ∧ **六轴矩阵 EXECUTABLE**（含 L1 资格门）；
 *     任一项不满足即淘汰并记录首个失败轴；
 *  3. 排序键：就低就实（断言等级贴合 minElevation）→ 轨道稳定权重 → 注册序；
 *  4. 无合格候选 → [SelectionResult.Infeasible]（逐候选人话）。
 *
 * 禁止的匹配依据：后端名称等同 / 设备型号推断 / 「后端可用 ⇒ 全部操作可用」。
 */
object DefaultBackendSelector : BackendSelector {
    override fun select(
        requirement: OperationRequirement,
        candidates: List<BackendCandidateState>,
        matrixCells: Map<String, BackendCapabilityMatrix.CellVerdict>,
        policy: DispatchPolicy,
        nowEpochMs: Long,
    ): SelectionResult {
        val op = requirement.spec
        val mode = requirement.mode
        val pool = when (mode) {
            is DispatchMode.Pinned -> candidates.filter { it.backendId == mode.backendId }
            DispatchMode.Auto -> candidates
        }
        val modeLabel = if (mode is DispatchMode.Pinned) "钉选 ${mode.backendId}" else "自动"

        val ranked = mutableListOf<ScoredCandidate>()
        val rejections = mutableListOf<CandidateRejection>()
        for (c in pool) {
            val rejection = evaluate(c, op.operationId, op.minElevation.rank, matrixCells[c.backendId], nowEpochMs, policy.capabilityEvidenceTtlMs)
            if (rejection != null) {
                rejections += rejection
            } else {
                // 合格候选的 assertedElevation 必非空（evaluate 已拒绝未断言者）；此处仍以可空链
                // 表达，缺值归最大贴合度（排最后）而非 !! 断言
                ranked += ScoredCandidate(
                    backendId = c.backendId,
                    track = c.track,
                    elevationFit = c.assertedElevation?.rank?.minus(op.minElevation.rank)?.coerceAtLeast(0) ?: Int.MAX_VALUE,
                    trackWeight = policy.stabilityWeights[c.track] ?: 0.0,
                    registrationOrder = c.registrationOrder,
                )
            }
        }

        if (ranked.isEmpty()) {
            return if (mode is DispatchMode.Pinned) {
                SelectionResult.PinnedUnavailable(op.operationId, mode.backendId, rejections.firstOrNull()
                    ?: CandidateRejection(mode.backendId, RejectionAxis.UNREGISTERED, "钉选的后端未注册（候选集中不存在）"))
            } else {
                SelectionResult.Infeasible(op.operationId, rejections.sortedBy { it.backendId })
            }
        }

        val trackOrder = policy.tieBreakOrder.withIndex().associate { it.value to it.index }
        val ordered = ranked.sortedWith(
            compareBy<ScoredCandidate> { it.elevationFit }
                .thenByDescending { it.trackWeight }
                .thenBy { trackOrder[it.track] ?: 0 }
                .thenBy { it.registrationOrder }
                .thenBy { it.backendId },
        )
        val primary = ordered.first()
        val reason = buildString {
            append(modeLabel)
            // 未断言候选贴合度为哨兵值——对外说「待闭环断言」，不暴露 Int.MAX_VALUE
            val fitText = if (primary.elevationFit == Int.MAX_VALUE) "待闭环断言" else primary.elevationFit.toString()
            append("；就低就实：断言贴合度 $fitText；轨道权重 ${primary.trackWeight}；合格候选 ${ordered.size} 个")
            if (ordered.size > 1) append("（其余已排序候选——回退须逐一经决策表放行：${ordered.drop(1).joinToString(",") { it.backendId }}）")
        }
        return SelectionResult.Selected(op.operationId, primary, ordered, reason, rejections.sortedBy { it.backendId })
    }

    /** 逐项独立判定（次序固定——首个失败轴即主要原因）。null = 合格。 */
    private fun evaluate(
        c: BackendCandidateState,
        operationId: String,
        minElevationRank: Int,
        cell: BackendCapabilityMatrix.CellVerdict?,
        nowEpochMs: Long,
        policyTtlMs: Long?,
    ): CandidateRejection? = when {
        !c.registered -> CandidateRejection(c.backendId, RejectionAxis.UNREGISTERED, "后端未注册")
        !c.initialized -> CandidateRejection(c.backendId, RejectionAxis.NOT_INITIALIZED, "后端未初始化")
        !c.channelConnected -> CandidateRejection(c.backendId, RejectionAxis.CHANNEL_DISCONNECTED, "通道未连接 / 已断开")
        c.authorization == AuthorizationState.NOT_GRANTED -> CandidateRejection(c.backendId, RejectionAxis.NOT_AUTHORIZED, "后端未授权（授权是用户动作——不自动发起）")
        !c.supportsOperation -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_UNSUPPORTED, "后端未声明支持本操作（未实现能力不伪装可用）")
        c.capabilityEvidence == null -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_EVIDENCE_MISSING, "无能力证据（不得凭后端名称 / 设备型号推断）")
        c.capabilityEvidence.operationId != operationId -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_EVIDENCE_MISSING, "能力证据不针对本操作（不得跨操作复用）")
        // 证据来源：读回断言或通道探测可采信；自报声明不采信
        c.capabilityEvidence.source == CapabilityEvidence.Source.DECLARED -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_EVIDENCE_MISSING, "能力证据仅为自报声明（不采信——须读回断言或通道探测）")
        c.capabilityEvidence.isExpired(nowEpochMs, policyTtlMs) -> CandidateRejection(c.backendId, RejectionAxis.CAPABILITY_EVIDENCE_EXPIRED, "能力证据已过期")
        // 身份轴：已断言但不足 → 拒绝（设备已知不满足）；**未断言 → 闭环内断言**（引擎阶段 8 在
        // 任何执行之前建立身份，失败即拒绝——调度器不宣称能力存在，只是选择「在谁上尝试闭环」）
        c.assertedElevation != null && c.assertedElevation.rank < minElevationRank ->
            CandidateRejection(c.backendId, RejectionAxis.ELEVATION_INSUFFICIENT, "断言身份低于要求（rank ${c.assertedElevation.rank} < $minElevationRank，唯一可信源 = 读回断言）")
        !c.compatDeterminable -> CandidateRejection(c.backendId, RejectionAxis.COMPAT_INDETERMINATE, "设备兼容性无法判定（不猜测）")
        cell == null -> CandidateRejection(c.backendId, RejectionAxis.GATE_REJECTED, "六轴判定缺失（不可判定——不猜测）")
        // 格绑定：矩阵格必须正是「本操作 × 本后端」——防止拿别的操作的格冒充资格判定
        cell.operationId != operationId || cell.backendId != c.backendId ->
            CandidateRejection(c.backendId, RejectionAxis.GATE_REJECTED, "六轴判定与本操作 / 本后端不匹配（${cell.operationId}@${cell.backendId}）——拒绝")
        cell.state != BackendCapabilityMatrix.CellVerdict.State.EXECUTABLE && !isIdentityPendingOnly(cell, c) ->
            CandidateRejection(
                c.backendId,
                RejectionAxis.GATE_REJECTED,
                "六轴未全过（${cell.state}）：${cell.axes.firstOrNull { !it.passed }?.reason ?: "未知轴"}",
                // 结构化失败轴（结果映射依据）；不可判定格无「失败轴」可言 → null
                if (cell.state == BackendCapabilityMatrix.CellVerdict.State.NOT_EXECUTABLE) cell.axes.firstOrNull { !it.passed }?.axis else null,
            )
        c.status != BackendStatus.AVAILABLE -> CandidateRejection(c.backendId, RejectionAxis.UNAVAILABLE, "后端运行时不可用（status=${c.status}）")
        c.inFlight -> CandidateRejection(c.backendId, RejectionAxis.IN_FLIGHT, "该后端已有执行在途（互斥）")
        else -> null
    }

    /**
     * 「仅身份轴待闭环内断言」：矩阵格唯一未过的轴是身份轴，且原因是没有缓存断言
     * （assertedElevation == null——结构判定，不匹配人话文本）。此时允许进入闭环，
     * 由引擎阶段 8 断言；若断言不足，引擎在执行前拒绝。其余任何轴未过均不可选。
     */
    private fun isIdentityPendingOnly(cell: BackendCapabilityMatrix.CellVerdict, c: BackendCandidateState): Boolean {
        if (c.assertedElevation != null) return false
        val failing = cell.axes.filter { !it.passed }
        return failing.size == 1 && failing.single().axis == BackendCapabilityMatrix.Axis.IDENTITY && !failing.single().indeterminate
    }
}
