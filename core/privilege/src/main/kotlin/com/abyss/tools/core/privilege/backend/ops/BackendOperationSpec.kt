package com.abyss.tools.core.privilege.backend.ops

import com.abyss.tools.core.privilege.NexusCapability
import com.abyss.tools.core.privilege.backend.PrivilegeElevation

/**
 * P11-B · 操作目录条目（N-RTB-001 FR-019 / 架构规格 §3.3 逐字段）。
 *
 * 授权书「操作目录数据模型」覆盖对照：稳定操作标识 = [operationId]（全局唯一，
 * 目录键）；名称与说明 = [displayName] / [riskNote]；操作类别 = [category]；
 * 参数结构与约束 = [params]；必需权限条件 = [minElevation] + [requiredNexusCaps]；
 * 风险等级 = [riskNote]（人话风险必读）+ [userConfirmationRequired]（默认 true，
 * 关确认即高危）；副作用属性 = [idempotency]；安全重试 = [idempotency]（NON_
 * IDEMPOTENT_WRITE 禁自动重试）+ [rollback]；兼容性前置 = [archiveGate]（封闭
 * 枚举）；资格门要求 = [archiveGate]；可审计信息 = operationId（会话 / 审计 /
 * 矩阵三面引用键）+ 全字段构造期校验。
 *
 * **操作语义单后端性**（架构规格 §3.3）：同一 operationId 在任何后端上 spec
 * 唯一——后端差异只在六轴前置，不在操作定义（回退不改变语义）。
 *
 * **零运行时拼串**：[commands] 是固定命令模板——必须引用既有命令工厂产物或
 * 常量（`RootOperation` 现役命令 / P11-D 起的命令工厂产物）；构造期校验每条
 * 命令为安全字符集字面量（无 `;|&` 反引号 `$` 引号换行——注入面为空），
 * `tools/operation_catalog_gate.py` 静态守卫（P11-B 门禁 PR）。
 */
data class BackendOperationSpec(
    /** 稳定操作标识（全局唯一目录键，kebab-case；审计 / 矩阵 / 会话引用）。 */
    val operationId: String,
    val displayName: String,
    /** 风险说明（用户确认前必读人话）。 */
    val riskNote: String,
    /** 操作类别（归类与审计展示——不参与放行判定）。 */
    val category: OperationCategory,
    /** 通道类型（通道轴判据）。 */
    val channelType: ChannelType,
    /** 进程身份轴下限（DPM/POLICY 类恒 NORMAL_APP——两轴正交）。 */
    val minElevation: PrivilegeElevation,
    /** grant 轴：操作要求的归墟能力位。 */
    val requiredNexusCaps: Set<NexusCapability>,
    /** 档案资格门分层（封闭枚举 REQUIRED / N_A——EXEMPT 已废止（DL-023）；UNSUPPORTED 排除全轨仍生效）。 */
    val archiveGate: ArchiveGate,
    /** 副作用属性（回退决策表输入）。 */
    val idempotency: Idempotency,
    /** 用户确认必选（默认 true；false 仅限只读诊断类且须评审记录）。 */
    val userConfirmationRequired: Boolean = true,
    /** 参数 schema（无参操作 = EMPTY）。 */
    val params: OperationParamsSchema = OperationParamsSchema.EMPTY,
    /** 固定命令模板（非空；零参数拼接）。 */
    val commands: List<FixedCommand>,
    /** 身份断言协议。 */
    val assertion: AssertionSpec,
    /** 后置读回验证（VerifiedAction 范式）。 */
    val verify: VerifySpec,
    /** 可选回滚（只读操作恒 null）。 */
    val rollback: RollbackSpec? = null,
) {
    init {
        require(operationId.matches(OPERATION_ID_RE)) {
            "operationId 形态违规（^[a-z0-9]+(-[a-z0-9]+)*$）：$operationId"
        }
        require(displayName.isNotBlank()) { "displayName 缺失：$operationId" }
        require(riskNote.isNotBlank()) { "riskNote 缺失：$operationId" }
        // 身份轴与进程轴正交：策略类通道无进程身份提升——minElevation 恒 NORMAL_APP
        if (channelType == ChannelType.DPM || channelType == ChannelType.POLICY) {
            require(minElevation == PrivilegeElevation.NORMAL_APP) {
                "策略类通道操作的 minElevation 必须为 NORMAL_APP（两轴正交）：$operationId"
            }
        }
        // OPEN-3 裁决（DL-023）：EXEMPT 已从枚举移除；G-7「Root 轨 L1 资格门不设例外」
        // 在构造期钉死——ROOT_SU / SHELL / NEXUS 通道操作恒 REQUIRED（N_A 不得用于任何
        // 具备进程身份轴的通道），N_A 仅限策略类通道。运行时无从绕过。
        if (archiveGate == ArchiveGate.N_A) {
            require(channelType == ChannelType.DPM || channelType == ChannelType.POLICY) {
                "archiveGate=N_A 仅限策略类通道（DPM / POLICY）——$operationId 为 $channelType，必须 REQUIRED（G-7 / DL-023）"
            }
        }
        // 红线 14 前置：非幂等写必须过用户确认门（构造期钉死，运行时无从绕过）
        if (idempotency == Idempotency.NON_IDEMPOTENT_WRITE) {
            require(userConfirmationRequired) {
                "NON_IDEMPOTENT_WRITE 操作必须 userConfirmationRequired=true：$operationId"
            }
        }
        // 只读操作无回滚（回滚只描述写操作的撤销策略）
        if (idempotency == Idempotency.READ_ONLY) {
            require(rollback == null) { "READ_ONLY 操作不得登记回滚：$operationId" }
        }
        // 关确认即高危：只读诊断类方可 false（本目录首例 identity-probe = true）
        if (!userConfirmationRequired) {
            require(idempotency == Idempotency.READ_ONLY) {
                "非只读操作不得关用户确认门：$operationId"
            }
        }
        // 固定命令模板：非空 + 安全字符集字面量 + 无重复（零运行时拼串的构造期面）
        require(commands.isNotEmpty()) { "commands 不得为空：$operationId" }
        require(commands.size == commands.map { it.command }.toSet().size) {
            "commands 存在重复：$operationId"
        }
        commands.forEach { fixed ->
            require(fixed.command.matches(FIXED_COMMAND_RE)) {
                "命令含非法字符（白名单 ${FIXED_COMMAND_RE.pattern}）：\"${fixed.command}\""
            }
            // 矩阵 §3.5：`su -c <任意串>` 永不开放——su 升级前缀不得经目录命令面
            // 混入（root-su 通道自身在通道层执行 su -c，目录命令恒为普通命令形态）
            require(fixed.command.split(' ').first() != "su") {
                "命令不得以 su 升级前缀开头（通道层职责，目录命令面禁携）：\"${fixed.command}\""
            }
            require(fixed.purpose.isNotBlank()) { "命令缺少 purpose 说明：$operationId" }
        }
        // 断言协议与身份轴一致性：SU 三段断言要求 root 档位；读回协议最低 NORMAL_APP
        if (assertion.protocol == AssertionProtocol.SU_THREE_SEGMENT) {
            require(assertion.requiredElevation.rank >= PrivilegeElevation.ROOT_UID.rank) {
                "SU 三段断言操作的 requiredElevation 须 ≥ ROOT_UID：$operationId"
            }
        }
    }

    /** 固定命令（不可变模板；执行预算由引擎按操作策略给定）。 */
    data class FixedCommand(val command: String, val purpose: String)

    companion object {
        /** 目录键形态（kebab-case；与矩阵正式版 §3 operationId 键一致）。 */
        val OPERATION_ID_RE: Regex = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")

        /**
         * 固定命令安全字符集（注入面为空的构造期口径）：字母数字开头，
         * 只允许空格 / `.` / `_` / `:` / `-` / `/`——排除 `;|&` 反引号 `$`
         * 引号重定向换行等一切元字符。
         */
        val FIXED_COMMAND_RE: Regex = Regex("^[A-Za-z0-9][A-Za-z0-9 ._:/-]*$")
    }
}
