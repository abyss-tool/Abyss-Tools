package com.abyss.tools.core.privilege.backend.matrix

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.model.DeviceProfile
import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.BackendStatus
import com.abyss.tools.core.privilege.backend.PrivilegeBackend
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import com.abyss.tools.core.privilege.backend.ops.ArchiveGate
import com.abyss.tools.core.privilege.backend.ops.BackendOperationSpec
import com.abyss.tools.core.privilege.backend.ops.ChannelTypeMap
import com.abyss.tools.core.privilege.backend.ops.OperationCapableBackend

/**
 * P11-B · 六轴能力矩阵运行时判定（N-RTB-001 FR-022 / 架构规格 §3.4 / 矩阵
 * 正式版 §1）。
 *
 * 后端 B 可执行操作 O ⇔ **六轴全过**（判定次序即列举序）：
 *  ① 白名单轴 O.operationId ∈ B.supportedOperations()
 *  ② 身份轴   B 断言身份 ≥ O.minElevation（唯一可信源 = 读回断言）
 *  ③ grant 轴 O.requiredNexusCaps ⊆ 当前可用能力（快照 allows 同族判定）
 *  ④ 通道轴   channelType(B) 匹配 O.channelType（封闭映射表）
 *  ⑤ 档案轴   O.archiveGate：REQUIRED→PreFlight L1（Root 轨恒 REQUIRED——G-7 / DL-023）；
 *             N_A（仅策略类通道）→跳过（**UNSUPPORTED 声明式排除全轨仍生效**）
 *  ⑥ 运行时轴 status()==AVAILABLE ∧ 互斥空闲 ∧ 预算未超
 *
 * 禁止的匹配依据：后端名称等同 / 设备型号推断 / 「后端可用 ⇒ 历史操作全可用」。
 * 双层矩阵：静态文档（《P11_后端能力矩阵正式版.md》）与运行时
 * [BackendCapabilityMatrix.evaluate] —— 单测断言双源一致
 * （`StaticMatrixConsistencyTest` + 门禁 `operation_catalog_gate.py`）。
 *
 * **零放行面**（架构规格 §2 规则 3）：本矩阵只判定「谁可执行」，不产生任何
 * 执行许可——放行仍唯一走 `PrivilegeSnapshot.allows()`，执行许可仍四条件
 * （L1 允许 ∧ 用户明示授权 ∧ L2 断言 ∧ grant 签发）。
 */
object BackendCapabilityMatrix {

    /** 轴（六值——判定次序即列举序；矩阵正式版 §1）。 */
    enum class Axis { WHITELIST, IDENTITY, GRANT, CHANNEL, ARCHIVE, RUNTIME }

    /** 单轴判定（passed / indeterminate / 人话理由——「无法判定」如实返回）。 */
    data class AxisVerdict(
        val axis: Axis,
        val passed: Boolean,
        val indeterminate: Boolean,
        val reason: String,
    ) {
        init {
            // 不可判定即非通过（fail-closed——indeterminate 不得伪装 passed）
            if (indeterminate) require(!passed) { "轴 ${axis} 不可判定不得标通过" }
        }
    }

    /** 单格结论：六轴逐轴 + 总态（不可判定不猜测——整体恒非 EXECUTABLE）。 */
    data class CellVerdict(
        val operationId: String,
        val backendId: String,
        val axes: List<AxisVerdict>,
        val state: State,
    ) {
        enum class State { EXECUTABLE, NOT_EXECUTABLE, INDETERMINATE }

        init {
            require(axes.size == Axis.entries.size) { "六轴判定缺轴：${axes.map { it.axis }}" }
        }

        /** 逐轴人话清单（PREREQ_MISSING 口径——审计与 UI 消费）。 */
        val humanLines: List<String> get() = axes.map { "轴 ${it.axis}: ${it.reason}" }
    }

    /**
     * 判定输入（纯值对象——快照能力 / 断言缓存 / 组合层 verdict 同源事实，
     * 由装配桥注入；矩阵自身零 I/O、零缓存、零放行）。
     */
    data class MatrixInput(
        /** 身份轴：后端断言身份（S4 缓存 = 进程生命周期；null = 未断言）。 */
        val assertedElevation: PrivilegeElevation?,
        /** grant 轴：当前快照可用能力（调用方传 `PrivilegeSnapshot.capabilities`）。 */
        val availableCapabilities: Set<NexusCapability>,
        /**
         * 白名单轴：后端已声明操作面。P11-B 口径——未接线
         * [OperationCapableBackend] 的后端为空集（含 root-su：现役
         * `identity-probe` 经引擎路径执行，装配层如实传现役声明）；P11-D 起
         * 由 `supportedOperations()` 直接供给。
         */
        val declaredOperations: Set<String>,
        /** 运行时轴：同后端在途互斥（引擎 inFlight 事实）。 */
        val backendInFlight: Boolean,
        /** 运行时轴：预算是否已超（调用方按预算窗口事实传值）。 */
        val budgetExceeded: Boolean,
        /** 档案轴：设备读数（null = 探测在途——档案轴不可判定）。 */
        val deviceProfile: DeviceProfile?,
        /** 档案轴：组合层 verdict 全集（N-DCP-001 §3.6 强制句②——组合层输出）。 */
        val compatVerdicts: List<CompatVerdict>,
        /** 档案轴：同源档案全集（作用域解析用——与 PreFlight 同一份数据）。 */
        val compatRecords: List<CompatProfile>,
        /** 档案轴：后端注册事实查询（桥接 BackendRegistry.isRegistered）。 */
        val registry: AdapterRegistryQuery,
    )

    /** 六轴全量判定（任一轴不可判定 → 整体 INDETERMINATE，绝不猜）。 */
    fun evaluate(
        backend: PrivilegeBackend,
        op: BackendOperationSpec,
        input: MatrixInput,
    ): CellVerdict {
        val backendId = backend.metadata().id
        val axes = listOf(
            whitelistAxis(backendId, op, input),
            identityAxis(backendId, op, input),
            grantAxis(op, input),
            channelAxis(backend, op),
            archiveAxis(backendId, op, input),
            runtimeAxis(backend, input),
        )
        val state = when {
            axes.any { it.indeterminate } -> CellVerdict.State.INDETERMINATE
            axes.all { it.passed } -> CellVerdict.State.EXECUTABLE
            else -> CellVerdict.State.NOT_EXECUTABLE
        }
        return CellVerdict(operationId = op.operationId, backendId = backendId, axes = axes, state = state)
    }

    /** ① 白名单轴：操作 ∈ 后端声明操作面（未声明 = 不支持，不猜测）。 */
    private fun whitelistAxis(
        backendId: String,
        op: BackendOperationSpec,
        input: MatrixInput,
    ): AxisVerdict {
        val declared = input.declaredOperations
        return if (op.operationId in declared) {
            AxisVerdict(Axis.WHITELIST, passed = true, indeterminate = false, reason = "在白名单（$backendId 声明 ${declared.size} 项）")
        } else {
            AxisVerdict(
                Axis.WHITELIST,
                passed = false,
                indeterminate = false,
                reason = "不在后端操作白名单（P11-B 执行面未接线——P11-D 起由 supportedOperations 供给）",
            )
        }
    }

    /** ② 身份轴：断言身份 ≥ minElevation（未断言 = 不通过——fail-closed）。 */
    private fun identityAxis(
        backendId: String,
        op: BackendOperationSpec,
        input: MatrixInput,
    ): AxisVerdict {
        val asserted = input.assertedElevation
            ?: return AxisVerdict(
                Axis.IDENTITY,
                passed = false,
                indeterminate = false,
                reason = "后端身份未断言（S4 未完成——读回断言是唯一可信源）",
            )
        return if (asserted.rank >= op.minElevation.rank) {
            AxisVerdict(Axis.IDENTITY, passed = true, indeterminate = false, reason = "断言 ${asserted.label} ≥ 要求 ${op.minElevation.label}")
        } else {
            AxisVerdict(
                Axis.IDENTITY,
                passed = false,
                indeterminate = false,
                reason = "断言 ${asserted.label} 低于要求 ${op.minElevation.label}（$backendId）",
            )
        }
    }

    /** ③ grant 轴：requiredNexusCaps ⊆ 快照可用能力（allows 同族超集判定）。 */
    private fun grantAxis(op: BackendOperationSpec, input: MatrixInput): AxisVerdict {
        val missing = op.requiredNexusCaps - input.availableCapabilities
        return if (missing.isEmpty()) {
            AxisVerdict(Axis.GRANT, passed = true, indeterminate = false, reason = "能力位齐备（要求 ${op.requiredNexusCaps.size} 项）")
        } else {
            AxisVerdict(
                Axis.GRANT,
                passed = false,
                indeterminate = false,
                reason = "快照缺能力：${missing.sortedBy { it.code }}",
            )
        }
    }

    /** ④ 通道轴：后端 ↔ 通道封闭映射表（未登记映射 = 不可判定，不猜测）。 */
    private fun channelAxis(backend: PrivilegeBackend, op: BackendOperationSpec): AxisVerdict {
        val channel = ChannelTypeMap.channelTypeOf(backend)
            ?: return AxisVerdict(
                Axis.CHANNEL,
                passed = false,
                indeterminate = true,
                reason = "后端 ${backend.metadata().id} 无通道映射（封闭表未登记——不可判定）",
            )
        return if (channel == op.channelType) {
            AxisVerdict(Axis.CHANNEL, passed = true, indeterminate = false, reason = "通道匹配（$channel）")
        } else {
            AxisVerdict(
                Axis.CHANNEL,
                passed = false,
                indeterminate = false,
                reason = "通道不匹配（后端 $channel ≠ 操作 ${op.channelType}）",
            )
        }
    }

    /**
     * ⑤ 档案轴：按 [ArchiveGate] 分层消费（矩阵正式版 §1 轴⑤ / 架构规格 §3.4）。
     * REQUIRED → PreFlight L1 资格门（adapterId 作用域 verdict）；N_A（仅策略类
     * 通道）→ 跳过来源要求，**UNSUPPORTED 声明式排除全轨仍生效**。
     * EXEMPT 已随 OPEN-3 裁决（DL-023）废止——不存在「跳过来源要求」的 Root 路径。
     */
    private fun archiveAxis(
        backendId: String,
        op: BackendOperationSpec,
        input: MatrixInput,
    ): AxisVerdict {
        // 作用域 verdict 解析（与 PreFlight 同款——scopeIds + SCOPE_ADAPTER 归属标注）
        val scopeVerdict = scopeVerdictOf(backendId, input)

        // UNSUPPORTED 声明式排除：豁免 ≠ 绕过——全轨生效（死锁① §1.2 表末行）
        if (scopeVerdict?.status == CompatibilityStatus.UNSUPPORTED) {
            return AxisVerdict(
                Axis.ARCHIVE,
                passed = false,
                indeterminate = false,
                reason = "档案声明式排除（UNSUPPORTED——全轨生效）",
            )
        }

        return when (op.archiveGate) {
            ArchiveGate.REQUIRED -> requiredGateVerdict(backendId, scopeVerdict, input)
            ArchiveGate.N_A -> AxisVerdict(
                Axis.ARCHIVE,
                passed = true,
                indeterminate = false,
                reason = "本轨道不经档案轴（archiveGate=N_A，仅策略类通道；UNSUPPORTED 排除仍生效）",
            )
        }
    }

    /** REQUIRED 档案轴：PreFlight L1 同源语义（不复制实现——消费其结论口径）。 */
    private fun requiredGateVerdict(
        backendId: String,
        scopeVerdict: CompatVerdict?,
        input: MatrixInput,
    ): AxisVerdict {
        if (input.deviceProfile == null) {
            return AxisVerdict(
                Axis.ARCHIVE,
                passed = false,
                indeterminate = true,
                reason = "设备读数未就绪（探测在途）——不可判定",
            )
        }
        val verdict = scopeVerdict
            ?: return AxisVerdict(
                Axis.ARCHIVE,
                passed = false,
                indeterminate = false,
                reason = "无该后端作用域档案（NO_PROFILE——fail-closed）",
            )
        return when {
            verdict.status == CompatibilityStatus.VERIFIED && verdict.allowsHighPrivilege() ->
                AxisVerdict(Axis.ARCHIVE, passed = true, indeterminate = false, reason = "L1 资格门通过（VERIFIED ∧ 具资格来源）")
            verdict.status == CompatibilityStatus.VERIFIED ->
                AxisVerdict(
                    Axis.ARCHIVE,
                    passed = false,
                    indeterminate = false,
                    reason = "来源不具资格（VERIFIED ∧ 非 REMOTE_CURRENT）",
                )
            verdict.status == CompatibilityStatus.UNTESTED && !input.registry.isRegistered(backendId) ->
                AxisVerdict(
                    Axis.ARCHIVE,
                    passed = false,
                    indeterminate = false,
                    reason = "后端未注册（组合层路径②——ADAPTER_UNREGISTERED）",
                )
            else ->
                AxisVerdict(
                    Axis.ARCHIVE,
                    passed = false,
                    indeterminate = false,
                    reason = "基准非 VERIFIED（${verdict.status}——研究展示层不得获得执行许可）",
                )
        }
    }

    /** adapterId 作用域 verdict 解析（PreFlight 同款口径——单源注释，不复制其输出枚举）。 */
    private fun scopeVerdictOf(backendId: String, input: MatrixInput): CompatVerdict? {
        val scopeIds = input.compatRecords.filter { it.adapterId == backendId }.map { it.profileId }.toSet()
        return input.compatVerdicts.firstOrNull { it.matchedProfileId in scopeIds }
            ?: input.compatVerdicts.firstOrNull { v ->
                v.evidence.any { it.rule == "SCOPE_ADAPTER" && it.detail == backendId }
            }
    }

    /** ⑥ 运行时轴：status 实查 ∧ 互斥空闲 ∧ 预算未超。 */
    private fun runtimeAxis(backend: PrivilegeBackend, input: MatrixInput): AxisVerdict {
        val status = runCatching { backend.status() }.getOrNull() // 理由：状态实查异常按不可判定（fail-closed——不猜可用，下方 unknown 分支收敛）
            ?: return AxisVerdict(
                Axis.RUNTIME,
                passed = false,
                indeterminate = true,
                reason = "状态实查异常（不可判定——不猜测可用）",
            )
        if (status != BackendStatus.AVAILABLE) {
            return AxisVerdict(
                Axis.RUNTIME,
                passed = false,
                indeterminate = false,
                reason = "后端不可用（status=$status）",
            )
        }
        if (input.backendInFlight) {
            return AxisVerdict(
                Axis.RUNTIME,
                passed = false,
                indeterminate = false,
                reason = "该后端已有执行在途（互斥）",
            )
        }
        if (input.budgetExceeded) {
            return AxisVerdict(
                Axis.RUNTIME,
                passed = false,
                indeterminate = false,
                reason = "执行预算已超",
            )
        }
        return AxisVerdict(Axis.RUNTIME, passed = true, indeterminate = false, reason = "后端可用 ∧ 空闲 ∧ 预算内")
    }
}
