package com.abyss.tools.core.privilege.backend.rootsu

import com.abyss.tools.core.privilege.backend.PrivilegeEnginePhase
import com.abyss.tools.core.privilege.backend.PrivilegeElevation
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * U10 · 会话 JSONL 落盘存储（任务书 §七 / N-RTB-001 FR-013，P4 批次）。
 *
 * 与既有 SessionLog 完全同构的架构（不引入新存储体系）：追加写 + 读档容忍坏行 +
 * [ReentrantLock] 串行化（并发写不损坏）。纪律：
 *  - 写失败如实返回 failure（UI 标注「本次未记入」，不吞成成功）；
 *  - 坏枚举名（跨版本 / 手改文件）恢复为 null / [ExecutionSession.Outcome.INCOMPLETE]
 *    / [ExecutionSession.PostCondition.UNVERIFIED]——**fail-closed 方向**，
 *    绝不把坏数据猜成成功或更高等级；
 *  - 恢复扫描按 INCOMPLETE 保持原样（不误记成功——应用退出后如实可查）。
 */
class FileExecutionSessionStore(private val file: File) : ExecutionSessionStore {

    @Serializable
    internal data class SessionDto(
        val sessionId: String,
        val operationId: String,
        val backendId: String,
        val deviceDigestShort: String,
        val startedAtEpochMs: Long,
        val endedAtEpochMs: Long?,
        val endPhase: String?,
        val userAuthorized: Boolean,
        val outcome: String,
        val elevation: String?,
        val backendReturnSummary: String?,
        val postCondition: String,
        val errorKind: String?,
        val errorDetail: String?,
        val anomaly: String?,
    ) {
        fun toDomain() = ExecutionSession(
            sessionId = sessionId,
            operationId = operationId,
            backendId = backendId,
            deviceDigestShort = deviceDigestShort,
            startedAtEpochMs = startedAtEpochMs,
            endedAtEpochMs = endedAtEpochMs,
            // 理由（吞没注释族统一）：JSONL 坏枚举名（跨版本 / 手改文件）降级为
            // null / INCOMPLETE / UNVERIFIED——fail-closed 恢复，不猜成成功或更高等级
            endPhase = endPhase?.let { runCatching { PrivilegeEnginePhase.valueOf(it) }.getOrNull() },
            userAuthorized = userAuthorized,
            outcome = runCatching { ExecutionSession.Outcome.valueOf(outcome) }.getOrDefault(ExecutionSession.Outcome.INCOMPLETE), // 理由：坏结果名降级未完成（不猜成功）
            elevation = elevation?.let {
                // 理由：坏等级名降级 null（等级只由断言读回支撑）
                runCatching { PrivilegeElevation.valueOf(it) }.getOrNull()
            },
            backendReturnSummary = backendReturnSummary,
            postCondition = runCatching { ExecutionSession.PostCondition.valueOf(postCondition) } // 理由：坏后置名降级未验证（不伪造已验证）
                .getOrDefault(ExecutionSession.PostCondition.UNVERIFIED),
            errorKind = errorKind?.let { runCatching { ExecutionSession.ErrorKind.valueOf(it) }.getOrNull() }, // 理由：坏错误名降级 null（按无分类处理）
            errorDetail = errorDetail,
            anomaly = anomaly?.let { runCatching { ExecutionSession.Anomaly.valueOf(it) }.getOrNull() }, // 理由：坏异常名降级 null（非关键维度）
        )

        companion object {
            fun from(s: ExecutionSession) = SessionDto(
                sessionId = s.sessionId,
                operationId = s.operationId,
                backendId = s.backendId,
                deviceDigestShort = s.deviceDigestShort,
                startedAtEpochMs = s.startedAtEpochMs,
                endedAtEpochMs = s.endedAtEpochMs,
                endPhase = s.endPhase?.name,
                userAuthorized = s.userAuthorized,
                outcome = s.outcome.name,
                elevation = s.elevation?.name,
                backendReturnSummary = s.backendReturnSummary,
                postCondition = s.postCondition.name,
                errorKind = s.errorKind?.name,
                errorDetail = s.errorDetail,
                anomaly = s.anomaly?.name,
            )
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = ReentrantLock()

    override fun append(session: ExecutionSession): Result<Unit> = lock.withLock {
        runCatching { // 理由：写失败如实返回 failure（UI 标注「本次未记入」），不吞成成功
            file.parentFile?.mkdirs()
            file.appendText(json.encodeToString(SessionDto.from(session)) + "\n")
        }
    }

    private fun readAll(): List<ExecutionSession> = lock.withLock {
        runCatching { // 理由：读档失败按空历史处理（诊断可查），不阻断启动
            if (!file.isFile) return emptyList()
            file.readLines().mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                runCatching { json.decodeFromString<SessionDto>(line).toDomain() }.getOrNull() // 理由：坏行跳过（不因单行损坏丢整档）
            }
        }.getOrDefault(emptyList())
    }

    /**
     * 同一 sessionId 可能有多行（引擎闭环开启即落 INCOMPLETE 初始行，终态行
     * 随后追加——任务书 §七 SUBMITTED 持久化）：读取口径 = **末次记录为准**
     * （终态行到达自然覆盖初始行；只有初始行 = 进程中断的如实「未完成」）。
     */
    private fun dedupeLast(sessions: List<ExecutionSession>): List<ExecutionSession> {
        val last = LinkedHashMap<String, ExecutionSession>()
        for (s in sessions) last[s.sessionId] = s // 末次覆盖值（保持首见顺序）
        return last.values.toList()
    }

    override fun recent(limit: Int): List<ExecutionSession> =
        dedupeLast(readAll()).takeLast(limit).reversed()

    override fun recoverIncomplete(): List<ExecutionSession> =
        dedupeLast(readAll()).filter { it.outcome == ExecutionSession.Outcome.INCOMPLETE }
}
