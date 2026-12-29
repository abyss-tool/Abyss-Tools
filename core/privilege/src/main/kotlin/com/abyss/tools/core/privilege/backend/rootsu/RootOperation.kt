package com.abyss.tools.core.privilege.backend.rootsu

/**
 * U10 · Root 操作白名单注册表（任务书 §5.3：每个受支持操作必须有明确的
 * 操作标识 / 参数校验 / 授权条件 / 执行策略和结果判定；N-RTB-001 FR-011）。
 *
 * P4 支持的操作集 = **身份断言类**（只读验证：`id` / `id -Z` / `CapEff` 读回
 * ——FR-006/007 断言动作）。不提供任意命令操作面——「将未定义的操作伪装成
 * 已支持能力」是红线；后续业务操作（如具体提权动作）须逐个评审扩表。
 */
enum class RootOperation(
    /** 操作标识（审计与会话记录引用）。 */
    val operationId: String,
    /** 用户可见的操作名称（授权确认对话框展示）。 */
    val displayName: String,
    /** 风险说明（用户确认前必读——任务书 §六.8「向用户展示操作内容和风险」）。 */
    val riskNote: String,
    /** 执行命令（固定常量——零参数拼接，SEC-003 注入面 = 空）。 */
    val commands: List<FixedCommand>,
) {
    /** 身份断言（FR-006/007）：三段只读读回 → ElevationJudge 判级。 */
    IDENTITY_PROBE(
        operationId = "identity-probe",
        displayName = "Root 身份验证（只读）",
        riskNote = "将以 su 请求 Root 身份并执行 id / id -Z / 能力位三条只读命令，用于验证设备 Root 身份与等级。不修改任何系统设置。",
        commands = listOf(
            FixedCommand("id", "读回进程 uid（uid=0 才是 root 进程）"),
            FixedCommand("id -Z", "读回 SELinux 域（受限域判定依据）"),
            FixedCommand("grep CapEff /proc/self/status", "读回有效能力位（FULL 级判定依据）"),
        ),
    ),
    ;

    /** 固定命令（不可变；`timeoutMs` 由执行策略统一给定）。 */
    data class FixedCommand(val command: String, val purpose: String)
}

/** 执行策略常量（超时预算：断言类只读命令毫秒级完成，给足弹窗等待余量）。 */
object RootOperationPolicy {
    /** 授权探测 + 单命令超时（su 弹窗期间进程挂起等待用户——预算单独放宽）。 */
    const val AUTHORIZATION_TIMEOUT_MS: Long = 60_000
    const val READBACK_TIMEOUT_MS: Long = 15_000
}
