package com.abyss.tools.nexus

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.privilege.HostGrantDecision
import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.NexusAuditSink
import com.abyss.tools.core.privilege.SessionAuthMode
import com.abyss.tools.core.shell.SessionActor
import com.abyss.tools.core.shell.SessionLog
import com.abyss.tools.core.shell.SessionOutcome
import java.util.Locale

/**
 * 归墟审计桥（N-NXS-002 §4.4 / V-018）：把 `NexusAuditEvent` 落到
 * `DiagnosticsLog`（NEXUS 分账）与 `SessionLog`（JSONL 追加）。
 *
 * 纪律：只记 grantId / uid / 包名 / 能力 / 结果 / 原因，**绝不**记录命令
 * 明文或终端输入；日志写失败不阻断取权主流程（与 N-EXP-002 一致）。
 */
class NexusAuditBridge(
    private val sessionLog: SessionLog? = null,
) : NexusAuditSink {

    override fun record(event: NexusAuditEvent) {
        val subject = event.grantId ?: event.packageName ?: "nexus"
        val warn = event.kind in WARN_KINDS
        if (warn) {
            DiagnosticsLog.warn(DiagnosticsLog.Kind.NEXUS, subject, event.detail)
        } else {
            DiagnosticsLog.info(DiagnosticsLog.Kind.NEXUS, subject, event.detail)
        }
        // 旧授权点的续签放行大约每 50 秒一条：只进诊断日志供窗口收口前核对存量，
        // 不进会话日志 —— 控制台审计面板只展示会话日志里最近的 8 条，不能被它刷满。
        // P11-D 后端回退记录同理：它是调度器的自动决策（非用户动作、非拦截），会话日志的
        // APPLIED/BLOCKED × USER 语义不适用——只进诊断日志（NEXUS 分账）。
        if (event.kind == NexusAuditKind.SESSION_LEGACY_AUTH || event.kind == NexusAuditKind.BACKEND_FALLBACK) return
        sessionLog?.let { log ->
            val outcome = when (event.kind) {
                NexusAuditKind.GRANT_ISSUED, NexusAuditKind.GRANT_REVOKED -> SessionOutcome.APPLIED
                else -> SessionOutcome.BLOCKED
            }
            val actionId = "nexus.${event.kind.name.lowercase(Locale.ROOT)}"
            log.append(
                log.newEvent(
                    actionId = actionId,
                    toolId = "nexus",
                    outcome = outcome,
                    note = event.detail,
                    reversible = false,
                    actor = SessionActor.USER,
                ),
            )
        }
    }

    companion object {
        private val WARN_KINDS = setOf(
            NexusAuditKind.GRANT_DENIED,
            NexusAuditKind.START_FAILED,
            NexusAuditKind.HOOK_DENIED,
            NexusAuditKind.SESSION_AUTH_DENIED,
            NexusAuditKind.RECONNECT,
        )

        /**
         * 授权点裁决 → 审计事件（ADR-020 D-4）。
         *
         * 旧授权点放行只在双读窗口内出现，逐条进诊断日志便于窗口收口前核对存量
         * （不进会话日志，见 [record]）；宿主授权放行已由取权本身记了 `GRANT_ISSUED`，
         * 这里不重复记账。
         * 事件只含包名、错误码与人话原因，不含任何命令或用户数据（DC-021 §6）。
         */
        fun hostGrantAudit(
            decision: HostGrantDecision,
            mode: SessionAuthMode,
            caller: com.abyss.tools.core.privilege.CallerIdentity?,
            atEpochMs: Long,
        ): NexusAuditEvent? = when (decision) {
            is HostGrantDecision.Authorized ->
                if (mode == SessionAuthMode.LEGACY_OWN_AUTH) {
                    NexusAuditEvent(
                        kind = NexusAuditKind.SESSION_LEGACY_AUTH,
                        atEpochMs = atEpochMs,
                        uid = caller?.uid,
                        packageName = caller?.packageName,
                        detail = "legacy own-auth allowed inside the dual-read window",
                    )
                } else {
                    null
                }

            is HostGrantDecision.Denied -> NexusAuditEvent(
                kind = NexusAuditKind.SESSION_AUTH_DENIED,
                atEpochMs = atEpochMs,
                uid = caller?.uid,
                packageName = caller?.packageName,
                detail = "${decision.code}: ${decision.humanReason}",
            )
        }
    }
}
