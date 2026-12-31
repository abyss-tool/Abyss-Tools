package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.privilege.GrantErrorCode
import com.abyss.tools.core.privilege.NexusPhase

/**
 * U9 · 权限引擎统一相位（N-RTB-001 FR-014 状态机前置段，P2-B 定稿）。
 *
 * 「扩展或新增前置枚举 + 映射」二选一中的**新增枚举**路线：不侵入归墟既有
 * [NexusPhase]（归墟九态描述的是常驻服务激活流；本枚举描述的是权限引擎
 * 后端授权流——两台状态机经 [toNexusPhase] / [toGrantErrorCode] 映射衔接，
 * 不另起第二状态机的意思是转换条件逐态明确 + 映射闭合，而非共用同一枚举）。
 *
 * **前置段**（本批次落地）：
 *  - `INSPECTING → DEVICE_IDENTIFIED → COMPATIBILITY_CHECKING → COMPATIBILITY_CONFIRMED`
 *  - 前置异常态（FR-014 P2-B 定稿）：
 *    · [UNSUPPORTED] = 档案声明式排除（UNSUPPORTED verdict）；
 *    · [UNKNOWN_DEVICE] = 其余一切不具资格情形——UNKNOWN 各路径（无档案 /
 *      无匹配 / 不可判定 S2 / 无唯一最大元冲突）/ 来源无资格（VERIFIED ∧
 *      非 REMOTE_CURRENT）/ 基准非 VERIFIED（THEORETICAL / UNTESTED / PATCHED）；
 *      原因类别经 [CompatibilityRejectionReason] 可追溯（绝不吞掉）。
 *
 * **授权段与失败态**（相位预定义；执行面属 P4 Track A——本批次零执行实现）：
 *  - `AUTHORIZATION_PENDING → AUTHORIZING → VERIFYING → AUTHORIZED`
 *  - `PERMISSION_DENIED / AUTHORIZATION_FAILED / VERIFICATION_FAILED /
 *    SESSION_EXPIRED / SESSION_REVOKED / ERROR`
 *  - [SESSION_REVOKED] **仅指 App 内部会话撤销**（FR-012 (a) closeSession /
 *    用户撤销 / TTL 用尽）；管理器侧 su 授权被撤是外部事实（FR-012 (b)），
 *    按 PERMISSION_DENIED / VERIFICATION_FAILED 收敛，不占用本态。
 *
 * **前置段消费组合层 verdict**（E2-b，N-DCP-001 §3.6 强制句②）：进入
 * COMPATIBILITY_CHECKING 的判定输入是组合层输出（[PreFlight]），不得直读
 * 裁决器原始输出或档案声明状态。
 */
enum class PrivilegeEnginePhase {
    // ── 前置段（P2-B） ─────────────────────────────────────────────
    /** 设备识别中（探测在途 / 尚无 DeviceProfile）。 */
    INSPECTING,

    /** 设备已识别（DeviceProfile 就绪）。 */
    DEVICE_IDENTIFIED,

    /** 兼容性评估中（输入 = 组合层 verdict，E2-b）。 */
    COMPATIBILITY_CHECKING,

    /** 兼容性确认（allowsHighPrivilege == true，可进入授权段）。 */
    COMPATIBILITY_CONFIRMED,

    /** 前置异常：档案声明式排除。 */
    UNSUPPORTED,

    /** 前置异常：不具资格（UNKNOWN / 冲突 / 不可判定 / 来源无资格 / 非 VERIFIED 基准）。 */
    UNKNOWN_DEVICE,

    // ── 授权段（P4 Track A 执行面；本批次仅定义相位与转换） ──────────
    /** 待用户明示授权。 */
    AUTHORIZATION_PENDING,

    /** 授权请求中（用户动作在途，不自动循环重试——A-004）。 */
    AUTHORIZING,

    /** 身份断言中（ElevationJudge 消费读回——唯一可信源）。 */
    VERIFYING,

    /** 已授权（四条件齐：L1 允许 ∧ 用户授权 ∧ L2 断言通过 ∧ grant 签发）。 */
    AUTHORIZED,

    // ── 失败态（FR-015：任何验证失败不得进入 AUTHORIZED） ────────────
    /** 授权被拒（用户拒绝 / su 拒绝 / 管理器侧授权被撤 FR-012 (b)）。 */
    PERMISSION_DENIED,

    /** 授权失败（通道 / 流程异常）。 */
    AUTHORIZATION_FAILED,

    /** 验证失败（断言失败——绝不进入 AUTHORIZED，A-002）。 */
    VERIFICATION_FAILED,

    /** 会话过期（TTL 用尽——不缓存旧 AUTHORIZED，重启后如实降级）。 */
    SESSION_EXPIRED,

    /** 内部会话撤销（FR-012 (a)——不改变管理器侧 su 授权）。 */
    SESSION_REVOKED,

    /** 未分类错误（fail-closed 兜底，人话原因必附）。 */
    ERROR,
    ;

    /** 是否终局态（失败态与前置异常态：后续推进须显式重开 INSPECTING）。 */
    val isTerminal: Boolean
        get() = this in TERMINAL_PHASES

    /** 到归墟相位的映射（授权段 ↔ 归墟激活与 grant 流衔接，FR-014）。 */
    fun toNexusPhase(): NexusPhase = when (this) {
        AUTHORIZED -> NexusPhase.Ready
        INSPECTING, DEVICE_IDENTIFIED -> NexusPhase.Idle
        COMPATIBILITY_CHECKING, COMPATIBILITY_CONFIRMED, AUTHORIZATION_PENDING -> NexusPhase.Spawning
        AUTHORIZING, VERIFYING -> NexusPhase.Bound
        // 失败与前置异常 → Failed（note 附人话；归墟九态的 Failed 即「不再可用」）
        UNSUPPORTED, UNKNOWN_DEVICE, PERMISSION_DENIED, AUTHORIZATION_FAILED,
        VERIFICATION_FAILED, SESSION_EXPIRED, SESSION_REVOKED, ERROR,
        -> NexusPhase.Failed
    }

    /**
     * 失败态 → GrantErrorCode 映射（复用既有失败语义，FR-014）：
     * 授权被拒 / 授权失败 = grant 从未签发（NOT_ISSUED）；断言失败 = 读回身份
     * 与要求不符（UID_MISMATCH——FR-006 uid 断言语义）；TTL / 撤销一一直接对应。
     */
    fun toGrantErrorCode(): GrantErrorCode? = when (this) {
        PERMISSION_DENIED, AUTHORIZATION_FAILED -> GrantErrorCode.NOT_ISSUED
        VERIFICATION_FAILED -> GrantErrorCode.UID_MISMATCH
        SESSION_EXPIRED -> GrantErrorCode.EXPIRED
        SESSION_REVOKED -> GrantErrorCode.REVOKED
        else -> null // 非失败态与未分类错误无 grant 码映射（归墟侧以 Failed 相位呈现）
    }

    companion object {
        private val TERMINAL_PHASES = setOf(
            UNSUPPORTED, UNKNOWN_DEVICE, PERMISSION_DENIED, AUTHORIZATION_FAILED,
            VERIFICATION_FAILED, SESSION_EXPIRED, SESSION_REVOKED, ERROR,
        )

        /**
         * 合法转换全集（FR-014「逐态有明确转换条件」；非法转换被
         * [EngineStateMachine.advance] 拒绝——D-001 单测矩阵）。
         *
         * 纪律：终局态（[isTerminal]）不接受任何前向转换——重开须显式
         * `restart()` 回 INSPECTING（不缓存旧结论，A-006 / FR-012）。
         */
        val TRANSITIONS: Map<PrivilegeEnginePhase, Set<PrivilegeEnginePhase>> = buildMap {
            put(INSPECTING, setOf(INSPECTING, DEVICE_IDENTIFIED, ERROR))
            put(DEVICE_IDENTIFIED, setOf(DEVICE_IDENTIFIED, COMPATIBILITY_CHECKING, ERROR))
            put(COMPATIBILITY_CHECKING, setOf(COMPATIBILITY_CONFIRMED, UNSUPPORTED, UNKNOWN_DEVICE, ERROR))
            put(COMPATIBILITY_CONFIRMED, setOf(COMPATIBILITY_CONFIRMED, AUTHORIZATION_PENDING, UNKNOWN_DEVICE, ERROR))
            put(AUTHORIZATION_PENDING, setOf(AUTHORIZATION_PENDING, AUTHORIZING, PERMISSION_DENIED, AUTHORIZATION_FAILED, ERROR))
            put(AUTHORIZING, setOf(VERIFYING, PERMISSION_DENIED, AUTHORIZATION_FAILED, ERROR))
            put(VERIFYING, setOf(AUTHORIZED, VERIFICATION_FAILED, ERROR))
            put(AUTHORIZED, setOf(AUTHORIZED, SESSION_EXPIRED, SESSION_REVOKED, VERIFICATION_FAILED, ERROR))
            // 终局态：无出边（重开走 restart）
            for (t in TERMINAL_PHASES) put(t, emptySet())
        }
    }
}

/**
 * 前置不具资格的原因类别（FR-014：证据标注原因类别——不可判定 / 冲突 /
 * 来源无资格等，绝不吞掉）。
 */
enum class CompatibilityRejectionReason(val humanText: String) {
    /** 无任何兼容性档案。 */
    NO_PROFILE("暂无兼容性档案"),

    /** 有档案但本机无匹配作用域。 */
    NO_MATCH("本机不在任何已知档案范围内"),

    /** 作用域内存在不可判定候选（读数缺失，S2）。 */
    INDETERMINATE("读数不足以判定（需授权后可读）"),

    /** 无唯一最大元（档案冲突）。 */
    CONFLICT("多条档案冲突，无法唯一定位"),

    /** VERIFIED ∧ 来源非 REMOTE_CURRENT（E1 资格门，G-1）。 */
    SOURCE_NOT_ELIGIBLE("档案来源不具资格（须本会话验签接收）"),

    /** 基准非 VERIFIED（THEORETICAL / UNTESTED / PATCHED——仅研究展示层）。 */
    BASELINE_NOT_VERIFIED("基准状态非已验证（理论 / 未测试 / 已修补）"),

    /** 后端 adapterId 未注册（组合层路径②，D-8）。 */
    ADAPTER_UNREGISTERED("后端未注册（adapterId 缺失）"),
}
