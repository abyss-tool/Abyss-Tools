package com.abyss.tools.core.privilege.backend.ops

/**
 * P11-B · 档案资格门分层（死锁① 载体；N-RTB-001 FR-019 / 架构规格 §3.3）。
 *
 * **封闭枚举**——豁免名单是构造期字段而非运行时判断，扩豁免须改规格并过评审
 * （《P11_产品级死锁解决方案.md》§1.3 第 3 条）。防绕过边界（§1.3 全五条）：
 *  - 豁免只作用于 L1 资格门的「来源要求」（REQUIRED 才进 PreFlight L1）；
 *  - **UNSUPPORTED 声明式排除全轨生效**（豁免 ≠ 绕过）；
 *  - 豁免操作仍须引擎四条件全过（L1 允许 ∧ 用户明示授权 ∧ L2 断言 ∧ grant 签发）；
 *  - 豁免操作的会话记录标注 `archiveGate=EXEMPT`（审计可区分）。
 */
enum class ArchiveGate {
    /** 进 L1 资格门：adapterId 作用域 verdict 须 VERIFIED ∧ 具资格来源（root 写操作恒 REQUIRED——G-7）。 */
    REQUIRED,

    /**
     * 豁免来源要求（只读诊断 / shell / policy 轨分层）；UNSUPPORTED 排除仍生效。
     * P11-B 首例 = `identity-probe`（EXEMPT 待 OPEN-3 裁决前，现役引擎路径行为不变）。
     */
    EXEMPT,

    /** 本轨道不经档案轴（POLICY_DELEGATION 轨操作；UNSUPPORTED 排除仍生效）。 */
    N_A,
}
