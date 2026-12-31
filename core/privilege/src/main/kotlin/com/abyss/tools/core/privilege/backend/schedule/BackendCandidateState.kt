package com.abyss.tools.core.privilege.backend.schedule

import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.BackendTrack
import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * P11-D · 后端候选状态（调度器第 5 步「收集后端状态」的产物）。
 *
 * **四机制分层之二：本类型只描述后端的「事实」，不描述「本次是否允许执行」。**
 * 每一项独立采集、独立判定——不得合并为一个布尔（授权书 5.2：后端注册成功 ≠
 * 后端已初始化 ≠ 通道已连接 ≠ 已获授权 ≠ 具备当前操作能力；「后端可用」≠「当前
 * 操作获准」）。由装配层按通道事实逐项填充（零推断）。
 */
data class BackendCandidateState(
    val backendId: String,
    val displayName: String,
    val track: BackendTrack,
    /** 后端身份 + 是否已注册（注册表事实）。 */
    val registered: Boolean,
    /** 是否已初始化（装配事实）。 */
    val initialized: Boolean,
    /** 通道是否已连接（S2 通道就绪事实）。 */
    val channelConnected: Boolean,
    /**
     * 授权事实（S3）。三态：已授权 / 未授权 / **执行时用户动作**（如 root-su 的
     * su 弹窗——授权在引擎阶段 7 由用户当场完成；调度器不把它当作「已授权」，
     * 也不当作「未授权」拒绝，而是如实交由引擎闭环；被拒即 [NOT_AUTHORIZED] 结果）。
     */
    val authorization: AuthorizationState,
    /** 白名单轴：后端是否声明支持当前操作。 */
    val supportsOperation: Boolean,
    /** 能力证据来源与时效（null = 无证据——不得凭后端名称或型号推断能力）。 */
    val capabilityEvidence: CapabilityEvidence?,
    /** 身份轴：最近断言等级（S4；null = 本进程尚未断言——闭环内断言将先行建立，失败即拒绝）。 */
    val assertedElevation: PrivilegeElevation?,
    /** 档案轴可判定性：当前设备兼容性是否可判定（false = 无法判定 → 不猜测）。 */
    val compatDeterminable: Boolean,
    /** 运行时实查状态。 */
    val status: BackendStatus,
    /** 同后端是否已有执行在途（互斥）。 */
    val inFlight: Boolean,
    /** 注册序（平局打破——确定性输出）。 */
    val registrationOrder: Int,
)

/** 授权事实三态。 */
enum class AuthorizationState { GRANTED, NOT_GRANTED, EXECUTION_TIME_USER_ACTION }

/**
 * 能力证据（可追溯）：来源（声明 / 断言）+ 采集时间 + 可选有效期。
 * 过期证据 = 无证据（不得把「能力未知」当成「能力存在」）。
 */
data class CapabilityEvidence(
    /** 证据针对的操作（不得跨操作复用——独立审查加固项）。 */
    val operationId: String,
    val source: Source,
    val capturedAtEpochMs: Long,
    val expiresAtEpochMs: Long?,
    /** 证据覆盖的能力（人话标识，如「三段读回断言」）。 */
    val capability: String = "identity-readback",
) {
    enum class Source {
        /** 后端自报声明（不采信为能力证据——白名单轴另算）。 */
        DECLARED,

        /** 读回断言（S4——唯一可信源）。 */
        ASSERTED,

        /**
         * 通道探测（S1/S2：su 二进制在位且管理器已装 / binder 在线）——只证明「通道可尝试」，
         * 不证明身份；身份由引擎闭环内断言（阶段 8）在**任何执行之前**建立。
         */
        PROBED,
    }

    /** 过期判定：显式有效期优先；否则按策略 TTL 自采集时间起算（null = 进程生命周期内有效）。 */
    fun isExpired(nowEpochMs: Long, ttlMs: Long? = null): Boolean {
        val deadline = expiresAtEpochMs ?: ttlMs?.let { capturedAtEpochMs + it }
        return deadline != null && nowEpochMs >= deadline
    }
}

/** 候选被淘汰的轴（逐轴人话——「被拒绝候选的主要原因」可追溯）。 */
enum class RejectionAxis {
    UNREGISTERED,
    NOT_INITIALIZED,
    CHANNEL_DISCONNECTED,
    NOT_AUTHORIZED,
    CAPABILITY_UNSUPPORTED,
    CAPABILITY_EVIDENCE_MISSING,
    CAPABILITY_EVIDENCE_EXPIRED,
    ELEVATION_INSUFFICIENT,
    COMPAT_INDETERMINATE,
    GATE_REJECTED,
    UNAVAILABLE,
    IN_FLIGHT,
}

/** 单候选淘汰记录（首个失败轴 + 人话）。 */
data class CandidateRejection(
    val backendId: String,
    val axis: RejectionAxis,
    val reason: String,
    /** 六轴未全过时首个失败轴（仅 GATE_REJECTED 携带；结果映射按轴结构化判定，不匹配人话文本）。 */
    val matrixAxis: com.abyss.tools.core.privilege.backend.matrix.BackendCapabilityMatrix.Axis? = null,
)
