package com.abyss.tools.nexus

import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.NexusAuditSink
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

    private companion object {
        val WARN_KINDS = setOf(
            NexusAuditKind.GRANT_DENIED,
            NexusAuditKind.START_FAILED,
            NexusAuditKind.HOOK_DENIED,
        )
    }
}
