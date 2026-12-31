package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.backend.PrivilegeBackend

/**
 * P11-B · 执行能力面（N-RTB-001 FR-020 / 架构规格 §3.2）——**独立接口**，
 * 非「第九方法」：SPI 八方法契约（FR-001「方法集合不得缺项」）保持封闭，
 * 本接口不进 `PrivilegeBackend`。
 *
 * 职责边界（授权书第三步核对项）：SPI 八方法承载**生命周期与身份**；本接口
 * 承载**操作执行**。三面分离——`status()`（检测）≠ `supportedOperations()`
 * （能力声明）≠ `verifyGrantedCapabilities()`（身份断言，唯一可信源）：
 * 「后端检测成功 ≠ 全部操作可执行」由三面独立性保证；「能力声明 ≠ 操作允许
 * 执行」由六轴矩阵判定保证（白名单轴只是六分之一）。
 *
 * P11-B 状态：**接口与契约测试落地，执行面接线不做**（P11-D——准入规格 §1
 * 「明确不做：OperationCapableBackend 执行面接线」）。本批生产后端零实现
 * （静态守卫：operation_catalog_gate.py），`executeOperation` 语义由测试
 * 契约先行钉死：
 *  - [supportedOperations] ⊆ OperationCatalog 全集（构造期一致性——登记
 *    目录外操作即越权声明）；
 *  - 未登记操作 / 敌意参数 → `Result.failure`（fail-closed）；
 *  - 返回**纯传输结果**——语义判定（后置验证 / 五态折算 / BackendFailure
 *    归类）归引擎，本接口不裁决成功。
 */
interface OperationCapableBackend : PrivilegeBackend {

    /** 后端操作白名单（⊆ OperationCatalog 全集——能力声明面，非放行面）。 */
    fun supportedOperations(): Set<String>

    /**
     * 执行目录操作（纯传输）。
     *
     * @param op 目录 spec（调用方经 `OperationCatalog.require` 取得——未知操作
     *   不得到达此处）。
     * @param params 已过 schema 校验的值对象（通道层零自由字符串）。
     * @param budget 逐操作预算（deadlineMs / maxOutputBytes）。
     */
    suspend fun executeOperation(
        op: BackendOperationSpec,
        params: ValidatedParams,
        budget: ExecutionBudget,
    ): Result<ChannelOutcome>
}
