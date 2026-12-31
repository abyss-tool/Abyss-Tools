package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.privilege.BootEnv
import com.abyss.tools.core.privilege.NexusStartSpec

/**
 * P11-C · F-4 · 引擎执行载荷（封闭 sealed——载荷无法夹带任意命令串）。
 *
 * [PrivilegeExecutionEngine] 的操作白名单（[RootOperation]）承载**固定命令
 * 常量**（SEC-003 注入面 = 空）；`nexus-daemon-start` 的启动命令含运行时
 * 参数（本 APK 路径、环境差异），以**结构化数据类**（[NexusStartSpec]，P8
 * 既有纯 JVM 已单测）承载——执行串由 `NexusStartSpec.shellCommand()` 经
 * POSIX 单引号包裹派生，任何调用方都无法在载荷里夹带自由命令文本。
 *
 * 载荷唯一构造入口 = 宿主装配层（`:app` `NexusStarter.buildStartSpec` →
 * `NexusStartSpec.fromEnv`，APK 路径单源 = `packageCodePath`）；引擎对
 * 载荷做操作匹配 + 环境合规**前置校验**（fail-closed，坏 spec 进不了闭环）。
 */
sealed interface OperationPayload {

    /** `nexus-daemon-start` 的启动载荷（[NexusStartSpec]——含 bootEnv 合规事实）。 */
    data class NexusDaemonStart(val spec: NexusStartSpec) : OperationPayload

    companion object {

        /**
         * F-4 前置校验（ADR-020 D-5 starter 红线的正确展开——「审查轮 M1」
         * 修正谓词）：`isCompliant` 本身已内含 `preserved ⊇ {BOOTCLASSPATH} ∧
         * removed ⊆ {CLASSPATH}`；显式复检只多钉两条合法边界：
         * `preserved ⊆ {BOOTCLASSPATH, DEX2OATBOOTCLASSPATH}`（进程环境含
         * DEX2OATBOOTCLASSPATH 时保留它是**合法**变体）与
         * `removed ⊆ {CLASSPATH}`（CLASSPATH 未设置时 removed=∅ 合法）。
         */
        fun validateNexusDaemonSpec(spec: NexusStartSpec): Boolean =
            spec.bootEnv.isCompliant &&
                spec.bootEnv.preserved.all { it == BootEnv.BOOTCLASSPATH || it == BootEnv.DEX2OAT_BOOTCLASSPATH } &&
                spec.bootEnv.removed.all { it == BootEnv.CLASSPATH }
    }
}

/**
 * P11-C · F-4 · 载荷执行器（引擎私有装配注入——引擎是唯一调用方）。
 *
 * 职责：在授权闭环内（身份断言 ≥ 操作 minElevation 之后、终态会话落账之前）
 * 提交载荷命令（归墟 daemon 启动 = `RootShellGateway.spawn`，su 单落点）。
 * 纪律：**不进 ServiceRegistry、无 getter、不经 UI 可达**；未接线（null）
 * 而请求带载荷 → 引擎 fail-closed 拒绝（绝不静默跳过）。
 */
fun interface OperationPayloadExecutor {
    /** 提交载荷（Result.failure = 提交失败——引擎如实落 OPERATION_EXECUTION_FAILED）。 */
    suspend fun execute(payload: OperationPayload): Result<Unit>
}
