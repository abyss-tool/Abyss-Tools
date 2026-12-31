package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.ops.BackendOperationSpec
import com.abyss.tools.core.privilege.backend.ops.OperationCatalog
import com.abyss.tools.core.privilege.backend.ops.ValidatedParams

/**
 * P11-D · 操作需求（统一权限调度器第 1~3 步的产物：解析操作目录 → 校验操作 → 校验参数）。
 *
 * **四机制分层之一：操作需求只描述「要做什么」，不携带任何授权结论。** 资格判定
 * （L1 / 资格门）、后端能力判定、用户授权与执行许可分别在调度器后续步骤独立完成。
 *
 * 构造纪律：[resolve] 是唯一入口——未登记操作 / 参数不合法一律拒绝（Result 左值，
 * 不静默通过）；参数已过 schema 校验（[ValidatedParams] 唯一构造入口 = schema.validate）。
 */
@ConsistentCopyVisibility
data class OperationRequirement private constructor(
    val spec: BackendOperationSpec,
    val params: ValidatedParams,
    /** 用户选择的模式（钉选 / 自动）。 */
    val mode: DispatchMode,
    /**
     * 用户是否明确允许替代后端（仅 [DispatchMode.Auto] 下有意义）。替代后端仍须
     * 满足原操作的全部安全语义（六轴全过）——本开关不放宽任何判定。
     */
    val allowAlternativeBackends: Boolean,
) {
    companion object {
        /**
         * 从目录解析操作需求。
         * - 未登记操作 → [ResolveError.UNKNOWN_OPERATION]（不猜测、不默认支持）；
         * - 参数不过 schema → [ResolveError.INVALID_PARAMS]（敌意 / 缺失 / 未知键全拒）；
         * - 钉选模式下不得同时声明「允许替代后端」——钉选的语义就是「不替换」。
         */
        fun resolve(
            catalog: OperationCatalog,
            operationId: String,
            rawParams: Map<String, String>,
            mode: DispatchMode,
            allowAlternativeBackends: Boolean = false,
        ): ResolveResult {
            val spec = catalog.find(operationId)
                ?: return ResolveResult.Error(ResolveError.UNKNOWN_OPERATION, "未知操作：$operationId（目录未登记——拒绝）")
            val params = spec.params.validate(rawParams).getOrElse {
                return ResolveResult.Error(ResolveError.INVALID_PARAMS, it.message ?: "参数不合法")
            }
            if (mode is DispatchMode.Pinned && allowAlternativeBackends) {
                return ResolveResult.Error(ResolveError.PINNED_WITH_ALTERNATIVES, "钉选模式不得声明允许替代后端（钉选 = 不静默替换）")
            }
            return ResolveResult.Ok(OperationRequirement(spec, params, mode, allowAlternativeBackends))
        }
    }
}

/** 解析失败原因分类（可追溯）。 */
enum class ResolveError { UNKNOWN_OPERATION, INVALID_PARAMS, PINNED_WITH_ALTERNATIVES }

/** 解析结论（sealed——无布尔兜底）。 */
sealed interface ResolveResult {
    data class Ok(val requirement: OperationRequirement) : ResolveResult
    data class Error(val error: ResolveError, val detail: String) : ResolveResult
}

/**
 * 用户选择的执行模式。
 * - [Pinned]：用户明确指定后端——调度只在该后端上执行或如实失败，**不静默改用其它权限模式**；
 * - [Auto]：按策略排序自动选择（仍须六轴全过；选择器不创造权限）。
 */
sealed interface DispatchMode {
    data class Pinned(val backendId: String) : DispatchMode
    data object Auto : DispatchMode
}
