package com.abyss.tools.core.privilege.backend.ops

/**
 * P11-B · 档案资格门分层字段（N-RTB-001 FR-019 / 架构规格 §3.3）。
 *
 * **OPEN-3 正式裁决（DL-023，2027-01-01）**：采用方案丙（机制分层 + 最小签名
 * 兼容档案），**明确拒绝 EXEMPT 豁免**——P11-B 登记的 `EXEMPT` 值自本批起
 * 从封闭枚举中移除（政策否决在类型系统落地：任何操作都无法再以 EXEMPT 解除
 * `NO_PROFILE`）。决策历史保留于《P11_未决决策登记表》§3 与
 * 《P11_产品级死锁解决方案》§1（原文不删）。
 *
 * 现行两值语义：
 *  - [REQUIRED]：进 L1 资格门——adapterId 作用域 verdict 须 VERIFIED ∧ 具资格来源
 *    （`REMOTE_CURRENT`）。**Root 轨（ROOT_SU 通道）恒 REQUIRED，不设例外（G-7）**；
 *    shell 通道操作同受现役 L1 判定（本裁决不改变 PreFlight 既有语义）。
 *  - [N_A]：本轨道不经档案轴（仅策略类通道 DPM / POLICY——两轴正交，无进程身份
 *    轴）；**UNSUPPORTED 声明式排除全轨仍生效**（N_A ≠ 绕过）。
 *
 * 构造期不变式见 [BackendOperationSpec.init]（ROOT_SU / SHELL / NEXUS 通道不得
 * 为 N_A；N_A 不得用于 Root 轨）。
 */
enum class ArchiveGate {
    /** 进 L1 资格门：adapterId 作用域 verdict 须 VERIFIED ∧ 具资格来源（root 轨恒 REQUIRED——G-7）。 */
    REQUIRED,

    /** 本轨道不经档案轴（仅 DPM / POLICY 策略类通道；UNSUPPORTED 排除仍生效）。 */
    N_A,
}
