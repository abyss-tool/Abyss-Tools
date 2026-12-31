package com.abyss.tools.core.privilege.backend.schedule

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * P11-E · 调度审计日志（JSONL，**同步落盘**）——准入规格 §4「审计不可丢（JSONL 写失败即拒绝执行）」
 * 与 P11-0「会话记录链路可见」的落点。
 *
 * 一份文件承载三类行，全部只含标识 / 枚举 / 计数 / 时间（零命令内容、零参数值、零用户输入）：
 *  - `started`：每次尝试进入引擎之前由 [durabilityGate] 落盘；写失败 → 调度器拒绝执行；
 *  - `outcome`：每次调度的终态（含 `ExecutionStateUnknown` / `PartialExecution`——诚实结果持久化）；
 *  - `fallback`：每次实际发生的自动重试 / 换后端（写失败 → 该自动动作不执行）。
 *
 * [outcomeSink] / [fallbackSink] / [durabilityGate] 三个出口任一写失败都抛 [AuditWriteException]，
 * 由 [PrivilegeScheduler] 按各自的 fail-closed 语义处理。每次写入后 fsync；文件位置与访问权限由装配层
 * 决定（必须位于应用私有目录，不得放在外部存储）。
 */
class JsonlDispatchAuditJournal(
    private val file: File,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()

    /** 终态审计出口。 */
    val outcomeSink: DispatchAuditSink = DispatchAuditSink { append(DispatchAuditLine.fromOutcome(it)) }

    /** 回退审计出口（BACKEND_FALLBACK 的持久化副本；归墟审计链仍由装配层另行镜像）。 */
    val fallbackSink: FallbackAuditSink = FallbackAuditSink { record, dispatchId, operationId ->
        append(DispatchAuditLine.fromFallback(record, dispatchId, operationId, clockMs()))
    }

    /** 执行前耐久门：STARTED 行同步落盘后才放行。 */
    val durabilityGate: AuditDurabilityGate = AuditDurabilityGate { append(DispatchAuditLine.fromStarted(it)) }

    /**
     * 追加一行：写入后 fsync（断电 / 内核崩溃也不丢刚写的 STARTED 行），
     * 任何 I/O 失败 → [AuditWriteException]（绝不静默吞掉）。文件须位于应用私有目录（装配层负责）。
     */
    fun append(line: DispatchAuditLine) = synchronized(lock) {
        try {
            file.parentFile?.mkdirs()
            rotateIfOversized()
            FileOutputStream(file, true).use { out ->
                out.write((json.encodeToString(line) + "\n").toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
        } catch (e: IOException) {
            throw AuditWriteException("调度审计日志不可写（${e.javaClass.simpleName}）", e)
        } catch (e: SecurityException) {
            throw AuditWriteException("调度审计日志不可写（${e.javaClass.simpleName}）", e)
        }
    }

    /** 读回全部可解码行（诊断 / 测试用；坏行跳过并计数，不抛）。 */
    fun readAll(): Readback = synchronized(lock) {
        if (!file.isFile) return@synchronized Readback(emptyList(), 0)
        val lines = mutableListOf<DispatchAuditLine>()
        var bad = 0
        file.readLines(Charsets.UTF_8).forEach { raw ->
            if (raw.isBlank()) return@forEach
            val decoded = runCatching { json.decodeFromString<DispatchAuditLine>(raw) }.getOrNull() // 理由：读回只用于诊断——坏行计数后跳过，不影响写路径的 fail-closed
            if (decoded == null) bad++ else lines += decoded
        }
        Readback(lines, bad)
    }

    private fun rotateIfOversized() {
        if (!file.isFile || file.length() <= MAX_FILE_BYTES) return
        val rotated = File(file.parentFile, file.name + ".1")
        if (rotated.exists()) rotated.delete()
        file.renameTo(rotated)
    }

    data class Readback(val lines: List<DispatchAuditLine>, val badLines: Int)

    companion object {
        /** 单文件上限（约数千行）；超过后轮转一份（`.1`），再超过即丢弃最旧——审计有界。 */
        const val MAX_FILE_BYTES = 1L shl 20
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}

/** JSONL 行模型（字段全部为标量——不嵌套、不含自由文本以外的用户数据）。 */
@Serializable
data class DispatchAuditLine(
    /** `started` / `outcome` / `fallback`。 */
    val kind: String,
    val atEpochMs: Long,
    val dispatchId: String,
    val operationId: String,
    val outcomeKind: String? = null,
    val phase: String? = null,
    val selectedBackendId: String? = null,
    val requestedMode: String? = null,
    val selectionReason: String? = null,
    val rejectedCandidateCount: Int? = null,
    val fallbackCount: Int? = null,
    val executionRequestSent: Boolean? = null,
    val sideEffects: String? = null,
    val failureKind: String? = null,
    val durationMs: Long? = null,
    val engineSessionId: String? = null,
    @SerialName("fallbackDecision") val decision: String? = null,
    val fromBackendId: String? = null,
    val toBackendId: String? = null,
    val cause: String? = null,
) {
    companion object {
        const val KIND_STARTED = "started"
        const val KIND_OUTCOME = "outcome"
        const val KIND_FALLBACK = "fallback"

        fun fromOutcome(r: DispatchAuditRecord) = DispatchAuditLine(
            kind = KIND_OUTCOME, atEpochMs = r.atEpochMs, dispatchId = r.dispatchId, operationId = r.operationId,
            outcomeKind = r.outcomeKind, phase = r.phase.name, selectedBackendId = r.selectedBackendId, requestedMode = r.requestedMode,
            selectionReason = r.selectionReason, rejectedCandidateCount = r.rejectedCandidateCount, fallbackCount = r.fallbackCount,
            executionRequestSent = r.executionRequestSent, sideEffects = r.sideEffects.name, failureKind = r.failureKind?.name,
            durationMs = r.durationMs, engineSessionId = r.engineSessionId,
        )

        fun fromStarted(r: DispatchAuditRecord) = fromOutcome(r).copy(kind = KIND_STARTED)

        fun fromFallback(record: FallbackRecord, dispatchId: String, operationId: String, atEpochMs: Long) = DispatchAuditLine(
            kind = KIND_FALLBACK, atEpochMs = atEpochMs, dispatchId = dispatchId, operationId = operationId,
            decision = record.decision, fromBackendId = record.fromBackendId, toBackendId = record.toBackendId, cause = record.cause.name,
        )
    }
}
