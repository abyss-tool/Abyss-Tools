package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.ops.Idempotency

/**
 * P11-D · 回退决策表（纯函数——《P11-0_权限调度与回退规则.md》§4 6×8 决策表 +
 * 授权书第六步安全规则的落地）。
 *
 * 输入三要素：操作副作用属性（幂等性）/ 失败类型 / **执行进度**（是否已实际发出执行
 * 请求、结果是否已知）。输出 sealed 决策——调度器据此行动，绝不自行创造回退。
 *
 * 铁律（违反即红的断言见 FallbackDecisionTableTest）：
 *  - 自动换后端只允许：READ_ONLY ∧ 尚未发出执行请求 ∧ Unavailable/Busy ∧ 存在**等价**
 *    （非更高权限、能力等价、已过六轴）的备选 ∧ 用户允许替代 ∧ 策略开启；
 *  - 有副作用的操作在「已发出 / 结果未知 / 部分成功」时**一律不自动重试、不换后端**
 *    ——返回终态 + 手动核验指引；
 *  - 未授权 / 身份不符 / 不支持 / 设备不兼容：永不自动回退；
 *  - 任何需要新授权动作的路径恒为用户显式动作。
 */
object FallbackDecisionTable {

    /** 失败类型（与 BackendFailure 13 态 + 引擎 RejectionKind 归并——调度层口径）。 */
    enum class FailureClass {
        UNAVAILABLE,
        BUSY,
        NOT_AUTHORIZED,
        TIMEOUT,
        CHANNEL_ERROR,
        EXECUTION_FAILED,
        IDENTITY_MISMATCH,
        NOT_SUPPORTED,
        DEVICE_INCOMPATIBLE,
        CANCELLED,
        PARTIAL,
        UNKNOWN_STATE,
        USER_DENIED,
        PAYLOAD_INVALID,
    }

    /** 执行进度（决定副作用风险）。 */
    enum class Progress {
        /** 尚未向后端发出任何执行请求（选择 / 前置阶段失败）。 */
        NOT_SENT,

        /** 已发出执行请求，结果不可知（超时 / 通道断开）。 */
        SENT_OUTCOME_UNKNOWN,

        /** 已返回确定结果（退出码非零 / 后置失败）。 */
        RETURNED_FAILED,
    }

    /** 备选后端事实（由调度器从已合格的排序列表取出——只有等价候选才会出现在该列表）。 */
    data class Alternative(
        val backendId: String,
        /** 备选的断言等级 rank（与原后端比较——更高即为权限升级，拒绝）。 */
        val assertedRank: Int,
        /** 备选是否满足原操作全部六轴（等价性）。 */
        val equivalent: Boolean,
    )

    /** 回退决策（sealed——无布尔兜底）。 */
    sealed interface Decision {
        /** 终态：不自动重试 / 不换后端（[retryAllowed] = 用户可显式重试；[manualVerification] 须手动核验设备状态）。 */
        data class NoFallback(val reason: String, val retryAllowed: Boolean, val manualVerification: Boolean) : Decision

        /** 同后端自动重试一次（只读操作 Timeout / ChannelError，预算内）。 */
        data class RetrySameBackend(val reason: String) : Decision

        /** 换到等价备选（仅 READ_ONLY ∧ 未发出 ∧ 用户允许 ∧ 策略开启）。 */
        data class SwitchBackend(val reason: String, val alternative: Alternative) : Decision

        /** 回退被拒绝（备选权限更高 / 能力不等价 / 用户未允许——如实上报，不静默升级）。 */
        data class FallbackRejected(val reason: String) : Decision
    }

    fun decide(
        policy: DispatchPolicy,
        idempotency: Idempotency,
        failure: FailureClass,
        progress: Progress,
        primaryRank: Int,
        alternative: Alternative?,
        userAllowedAlternatives: Boolean,
        retriesUsed: Int = 0,
    ): Decision {
        // 永不自动回退的类型（终态）
        when (failure) {
            FailureClass.CANCELLED, FailureClass.PARTIAL, FailureClass.UNKNOWN_STATE ->
                return Decision.NoFallback("$failure 为终态——不自动重试 / 不换后端", retryAllowed = false, manualVerification = failure != FailureClass.CANCELLED)

            FailureClass.IDENTITY_MISMATCH, FailureClass.NOT_SUPPORTED, FailureClass.DEVICE_INCOMPATIBLE, FailureClass.PAYLOAD_INVALID ->
                return Decision.NoFallback("$failure 永不自动回退（能力 / 身份 / 兼容性 / 载荷问题须用户处置）", retryAllowed = false, manualVerification = false)

            FailureClass.USER_DENIED, FailureClass.NOT_AUTHORIZED ->
                return Decision.NoFallback("$failure——授权是用户动作，不自动发起", retryAllowed = true, manualVerification = false)

            else -> Unit
        }

        // 副作用纪律：非只读操作一旦已发出请求且结果未知 → 终态 + 手动核验（绝不盲目重试）
        if (idempotency != Idempotency.READ_ONLY && progress != Progress.NOT_SENT) {
            return when (progress) {
                Progress.SENT_OUTCOME_UNKNOWN -> Decision.NoFallback(
                    "已发出执行请求但结果未知（${idempotency}）——不自动重试 / 不换后端，请手动核验设备状态",
                    // 幂等写：用户可显式重试（重放收敛同一目标态）；非幂等写：不得重试（可能重复副作用）
                    retryAllowed = idempotency == Idempotency.IDEMPOTENT_WRITE,
                    manualVerification = true,
                )
                Progress.RETURNED_FAILED -> when (failure) {
                    FailureClass.TIMEOUT, FailureClass.CHANNEL_ERROR -> Decision.NoFallback(
                        "执行通道异常（${idempotency}）——请用户确认后重试",
                        retryAllowed = true,
                        manualVerification = true,
                    )
                    else -> Decision.NoFallback(
                        "执行失败（${failure}，${idempotency}）——不自动重试",
                        retryAllowed = true,
                        manualVerification = idempotency == Idempotency.NON_IDEMPOTENT_WRITE,
                    )
                }
                Progress.NOT_SENT -> error("unreachable")
            }
        }

        // 以下：READ_ONLY（任意进度）或 非只读 ∧ 尚未发出
        return when (failure) {
            FailureClass.UNAVAILABLE, FailureClass.BUSY ->
                if (idempotency == Idempotency.READ_ONLY && progress == Progress.NOT_SENT) {
                    switchDecision(policy, alternative, userAllowedAlternatives, primaryRank, "$failure")
                } else {
                    Decision.NoFallback("$failure（${idempotency}）——不自动换后端，提示用户换选", retryAllowed = true, manualVerification = false)
                }

            FailureClass.TIMEOUT, FailureClass.CHANNEL_ERROR ->
                if (idempotency == Idempotency.READ_ONLY) {
                    if (retriesUsed < policy.retryBudgetPerBackend) {
                        Decision.RetrySameBackend("$failure（只读操作）——同后端自动重试 1 次（预算 ${policy.retryBudgetPerBackend}）")
                    } else {
                        switchDecision(policy, alternative, userAllowedAlternatives, primaryRank, "$failure 且重试预算已用尽")
                    }
                } else {
                    Decision.NoFallback("$failure（${idempotency}，尚未发出）——请用户确认后重试", retryAllowed = true, manualVerification = false)
                }

            FailureClass.EXECUTION_FAILED ->
                Decision.NoFallback("执行失败（exit≠0 / 后置失败）——命令级失败可能环境性，不自动重试", retryAllowed = true, manualVerification = false)

            else -> Decision.NoFallback("$failure——无自动回退规则", retryAllowed = false, manualVerification = false)
        }
    }

    /** 换后端的四重闸门：策略开启 ∧ 用户允许 ∧ 备选等价 ∧ 备选权限不更高。 */
    private fun switchDecision(
        policy: DispatchPolicy,
        alternative: Alternative?,
        userAllowedAlternatives: Boolean,
        primaryRank: Int,
        cause: String,
    ): Decision {
        if (!policy.autoFallbackReadOnly) return Decision.FallbackRejected("$cause：策略关闭只读自动回退")
        if (!userAllowedAlternatives) return Decision.FallbackRejected("$cause：用户未明确允许替代后端")
        val alt = alternative ?: return Decision.NoFallback("$cause：无其它可用后端", retryAllowed = true, manualVerification = false)
        if (!alt.equivalent) return Decision.FallbackRejected("$cause：备选 ${alt.backendId} 能力不等价（拒绝回退）")
        if (alt.assertedRank > primaryRank) return Decision.FallbackRejected("$cause：备选 ${alt.backendId} 权限更高（回退不得成为权限升级通道）")
        return Decision.SwitchBackend("$cause：只读操作自动切换到等价备选 ${alt.backendId}", alt)
    }
}
