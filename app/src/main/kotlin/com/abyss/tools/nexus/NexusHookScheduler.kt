package com.abyss.tools.nexus

import com.abyss.tools.core.privilege.HookDecision
import com.abyss.tools.core.privilege.HookPolicy
import com.abyss.tools.core.privilege.HookScope
import com.abyss.tools.core.privilege.NexusAuditEvent
import com.abyss.tools.core.privilege.NexusAuditKind
import com.abyss.tools.core.privilege.NexusAuditSink
import com.abyss.tools.core.privilege.SpawnEvidence
import com.abyss.tools.core.privilege.SpawnEvidenceEvaluator

/**
 * Hook 调度器（N-NXS-004 §5）：作用域裁决 + spawn 证据链 + 审计。
 *
 * 本类只做调度与证据，**不含** native 注入实现；native 后端须单独立项并过 ADR。
 * 等待窗口由调用方在调用本类之前完成（或传入真实 evidence），本类不做 sleep。
 */
class NexusHookScheduler(
    private val audit: NexusAuditSink,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Outcome(
        val success: Boolean,
        val reason: String,
        val scope: HookScope? = null,
    )

    fun schedule(
        scope: HookScope,
        isSandboxTarget: Boolean,
        isRunning: Boolean,
        evidenceProvider: () -> SpawnEvidence,
    ): Outcome {
        val decision = HookPolicy().evaluate(scope, isSandboxTarget, isRunning)
        return when (decision) {
            is HookDecision.Denied -> {
                audit.record(
                    NexusAuditEvent(
                        kind = NexusAuditKind.HOOK_DENIED,
                        atEpochMs = clock(),
                        packageName = scope.targetPkg,
                        detail = "${decision.reason}: ${decision.detail}",
                    ),
                )
                Outcome(success = false, reason = decision.reason.message)
            }

            is HookDecision.Allowed -> {
                val startedAt = clock()
                val evidence = evidenceProvider()
                val verified = SpawnEvidenceEvaluator.verify(evidence, clock(), startedAt)
                if (!verified) {
                    audit.record(
                        NexusAuditEvent(
                            kind = NexusAuditKind.START_FAILED,
                            atEpochMs = clock(),
                            packageName = scope.targetPkg,
                            detail = "spawn 无证据（marker=${evidence.markerPath} pidAlive=${evidence.pidAlive}）",
                        ),
                    )
                    return Outcome(success = false, reason = "无 spawn 证据，按失败处理")
                }
                Outcome(success = true, reason = "spawn 证据成立", scope = scope)
            }
        }
    }
}
