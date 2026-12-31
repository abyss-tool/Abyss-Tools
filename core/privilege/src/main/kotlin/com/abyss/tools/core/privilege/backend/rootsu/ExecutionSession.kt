package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase

/**
 * U10 · 权限执行会话记录（任务书 §七 / N-RTB-001 FR-012/013，P4 批次）。
 *
 * 一条会话 = 一次完整执行闭环（从 PreFlight 到终态）的全量事实：会话 /
 * 操作 / 后端 / 时间 / 状态 / 结果验证 / 错误 / 异常恢复——**不含命令明文、
 * 密码、令牌或超出业务需要的敏感内容**（FR-013 / N-NXS-002 §4.4 同款纪律）。
 *
 * 诚实纪律：**未完成 ≠ 成功**——[outcome] 为 [INCOMPLETE] 的会话绝不允许
 * 被写成 SUCCESS（应用异常退出后恢复时按此判别）；后置条件无法验证 →
 * [postCondition] = [UNVERIFIED]（不伪造）。
 */
data class ExecutionSession(
    /** 会话 ID（引擎生成：`px-` + 16 位十六进制）。 */
    val sessionId: String,
    /** 操作 ID（RootOperation.operationId）。 */
    val operationId: String,
    /** 后端 ID（BackendMetadata.id）。 */
    val backendId: String,
    /** 设备环境摘要（DeviceDigest 前 8 位——非完整指纹，隐私最小化）。 */
    val deviceDigestShort: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long?,
    /** 终态相位（引擎状态机终值）。 */
    val endPhase: PrivilegeEnginePhase?,
    /** 用户授权事实（false = 拒绝 / 未确认）。 */
    val userAuthorized: Boolean,
    /** 执行结果口径（五态——请求已提交 / 后端已返回 / 退出码零 / 目标验证 / 最终成功 严格区分）。 */
    val outcome: Outcome,
    /** 后端返回的权限等级（身份断言结果——UI 展示用核心层裁决，不自行推断）。 */
    val elevation: com.abyss.tools.core.privilege.backend.PrivilegeElevation?,
    /** 后端返回状态摘要（人话）。 */
    val backendReturnSummary: String?,
    /** 后置条件验证状态。 */
    val postCondition: PostCondition,
    /** 错误类型（null = 无）。 */
    val errorKind: ErrorKind?,
    /** 人话错误说明（null = 无）。 */
    val errorDetail: String?,
    /** 异常事件（超时 / 取消 / 进程异常恢复）。 */
    val anomaly: Anomaly?,
) {
    /** 执行结果五态（任务书 §八：不能把退出码为零当成功）。 */
    enum class Outcome {
        /** 请求已提交（后端调用在途）。 */
        SUBMITTED,
        /** 后端已返回（含非零退出——授权被拒也是返回）。 */
        RETURNED,
        /** 退出码为零（后端子进程正常）。 */
        EXIT_ZERO,
        /** 目标状态已验证（断言 + 后置条件）。 */
        VERIFIED,
        /** 最终失败（拒绝 / 断言失败 / 异常）。 */
        FAILED,
        /** 未完成（引擎中断 / 应用退出——绝不写成成功）。 */
        INCOMPLETE,
    }

    /** 后置条件验证（无法验证时绝不伪造成功）。 */
    enum class PostCondition { VERIFIED, UNVERIFIED, NOT_APPLICABLE }

    /** 错误分类（审计与恢复指引）。 */
    enum class ErrorKind {
        PREFLIGHT_REJECTED,      // 资格门拒绝（兼容性 / 后端发现）
        BACKEND_UNAVAILABLE,     // 后端不可用
        USER_DENIED,             // 用户拒绝授权
        AUTHORIZATION_TIMEOUT,   // 授权超时
        BACKEND_REJECTED,        // su 授权被拒（管理器侧）
        IDENTITY_FAILED,         // 身份断言失败（uid 非预期 / 不可解析）
        EXECUTION_ERROR,         // 执行异常（进程崩溃 / 输出异常）
        POST_CONDITION_FAILED,   // 后置条件验证失败
    }

    /** 异常事件（会话恢复的事实记录）。 */
    enum class Anomaly { TIMEOUT, CANCELLED, PROCESS_CRASHED, RECOVERED_INCOMPLETE }

    /** 审计行（人话；无敏感内容）——DiagnosticsLog / SessionLog 桥接消费。 */
    fun auditLine(): String = buildString {
        append("会话 $sessionId · ${RootOperation.entries.firstOrNull { it.operationId == operationId }?.displayName ?: operationId}")
        append(" · 后端 $backendId · ")
        append(if (userAuthorized) "用户已授权" else "未授权")
        append(" · 终态 ${endPhase ?: "（在途）"} · 结果 $outcome")
        if (postCondition == PostCondition.UNVERIFIED) append(" · 后置条件未验证")
        anomaly?.let { append(" · 异常 $it") }
        errorDetail?.let { append(" · $it") }
    }
}

/**
 * 会话存储契约（任务书 §七：可靠记录 / 关键变化可追踪 / 并发写不损坏 /
 * 未完成不误记成功 / 普通 UI 不可篡改）。
 *
 * `:app` 实现为 JSONL 追加落盘（`session/privilege-sessions.jsonl`——与既有
 * SessionLog 同构架构，不引入新存储体系）；纯 JVM 测试用内存实现。
 */
interface ExecutionSessionStore {
    /** 追加一条会话记录（写失败如实返回 failure——UI 标注「本次未记入」）。 */
    fun append(session: ExecutionSession): Result<Unit>

    /** 最近会话快照（新到旧；展示用）。 */
    fun recent(limit: Int): List<ExecutionSession>

    /**
     * 启动恢复扫描：上次进程退出时仍 INCOMPLETE 的会话——保持 INCOMPLETE
     * （绝不补写成成功）；用于恢复后 UI 如实展示「上次未完成」。
     */
    fun recoverIncomplete(): List<ExecutionSession>
}

/** 会话 ID 生成（`px-` + 16 位十六进制——与 GrantId 形态同源、可辨识）。 */
object SessionId {
    private val PATTERN = Regex("^px-[0-9a-f]{16}$")

    fun isValid(id: String): Boolean = PATTERN.matches(id)

    fun generate(random: () -> Int = { (0..15).random() }): String =
        "px-" + (1..16).joinToString("") { "0123456789abcdef"[random()].toString() }
}
