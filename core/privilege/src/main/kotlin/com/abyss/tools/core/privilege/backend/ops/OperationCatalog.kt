package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.rootsu.RootOperation
import java.util.concurrent.ConcurrentHashMap

/**
 * P11-B · 操作目录（N-RTB-001 FR-019；架构规格 §3.3 / L2 引擎层）。
 *
 * P11-B 范围 = **目录模型 + 静态注册 + 数据校验机制**——不泛化现役执行引擎
 * （准入规格 §1「明确不做」）：`identity-probe` 经现役 `RootOperation` 引擎
 * 路径照常执行（零回归），目录登记与其同源（命令常量单源引用，防双源漂移）。
 *
 * 纪律：
 *  - operationId 全局唯一，重复注册拒绝；
 *  - 逐条构造期校验（[BackendOperationSpec.init]——坏 spec 进不了目录，
 *    fail-closed 对齐 BackendRegistry）；
 *  - **零运行时拼串**：目录只登记固定命令模板（静态守卫 =
 *    `tools/operation_catalog_gate.py`，P11-B 门禁 PR）；扩表（P11-D）须
 *    逐条评审 + 注入面记录；
 *  - 未实现操作不得登记为可执行——目录条目 = 操作定义，后端是否具备能力由
 *    白名单轴（supportedOperations ⊆ 目录）判，二者不混同。
 */
class OperationCatalog {

    private val byId = ConcurrentHashMap<String, BackendOperationSpec>()

    /**
     * 登记操作（构造期全字段校验）。
     *
     * @return false = operationId 冲突拒绝（已登记的操作不被覆盖——语义单后端性）。
     */
    fun register(spec: BackendOperationSpec): Boolean =
        byId.putIfAbsent(spec.operationId, spec) == null

    /** 按 id 查询（未登记返回 null——不猜测、不默认支持）。 */
    fun find(operationId: String): BackendOperationSpec? = byId[operationId]

    /** 按 id 查询，未登记抛人话（调用方契约——未知操作不得静默通过）。 */
    fun require(operationId: String): BackendOperationSpec =
        find(operationId)
            ?: throw IllegalArgumentException("未知操作：$operationId（目录未登记——拒绝）")

    /** 全量快照（呈现序 = 注册序）。 */
    fun all(): List<BackendOperationSpec> = byId.values.toList().sortedBy { it.operationId }

    /** 当前登记总数。 */
    val size: Int get() = byId.size

    companion object {

        /**
         * 首条目录条目：`identity-probe`（现役迁移——FR-019）。
         *
         * 命令面单源引用 [RootOperation.IDENTITY_PROBE] 固定命令（三段只读读回），
         * 本 spec 不复制命令字面量——现役引擎路径与目录永不同源漂移。
         * `archiveGate = REQUIRED`（OPEN-3 裁决 DL-023：EXEMPT 豁免被否决——
         * Root 轨只读诊断同受 G-7 全额资格门；P11-B 期间的 EXEMPT 登记为
         * 「待裁决」占位，现按裁决回归 REQUIRED，与现役引擎 PreFlight 行为一致）。
         */
        fun identityProbeSpec(): BackendOperationSpec = BackendOperationSpec(
            operationId = RootOperation.IDENTITY_PROBE.operationId,
            displayName = RootOperation.IDENTITY_PROBE.displayName,
            riskNote = RootOperation.IDENTITY_PROBE.riskNote,
            category = OperationCategory.IDENTITY_DIAGNOSIS,
            channelType = ChannelType.ROOT_SU,
            minElevation = PrivilegeElevation.NORMAL_APP,
            requiredNexusCaps = emptySet(),
            archiveGate = ArchiveGate.REQUIRED,
            idempotency = Idempotency.READ_ONLY,
            userConfirmationRequired = true,
            params = OperationParamsSchema.EMPTY,
            commands = RootOperation.IDENTITY_PROBE.commands.map {
                BackendOperationSpec.FixedCommand(it.command, it.purpose)
            },
            assertion = AssertionSpec(
                protocol = AssertionProtocol.SU_THREE_SEGMENT,
                requiredElevation = PrivilegeElevation.ROOT_UID,
            ),
            verify = VerifySpec(
                kind = VerifySpec.VerifyKind.IDENTITY_READBACK,
                description = "三段读回完整可解析且 uid=0（断言即后置——现役引擎阶段 9 同口径）",
            ),
            rollback = null,
        )

        /**
         * 默认目录（P11-B 现役操作全集）：identity-probe 一条。
         * P11-D 扩表（root 五条候选 + shell 三条试点 + policy 三条）须逐条评审后
         * 追加——**本批不预登记任何未评审操作**（未实现能力不得伪装成可用）。
         */
        fun createDefault(): OperationCatalog = OperationCatalog().apply {
            register(identityProbeSpec())
        }
    }
}
