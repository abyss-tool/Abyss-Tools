package com.abyss.tools.core.privilege

/**
 * Hook 作用域（N-NXS-004 §5）—— 沙箱限定硬约束。
 *
 * 纪律：
 *  - `forbid` 是**硬拒绝**集合，命中即拒绝并落审计，不提供「确认后继续」；
 *  - `sandboxOnly = true` 时目标必须是隔离空间内的进程；
 *  - 只允许 spawn-only：已运行进程一律拒绝。
 */
data class HookScope(
    val targetPkg: String,
    val sandboxOnly: Boolean = true,
    val forbid: Set<String> = DEFAULT_FORBID,
) {
    companion object {
        /** 默认禁止进程：系统关键进程与常见常驻远端进程。 */
        val DEFAULT_FORBID: Set<String> = setOf(
            "system_server",
            "zygote",
            ":remote",
            "com.android.systemui",
        )
    }
}

/** 拒绝原因枚举（人话映射见 [HookDenyReason.message]）。 */
enum class HookDenyReason(val message: String) {
    EMPTY_PACKAGE("目标包名为空"),
    FORBIDDEN_PROCESS("命中禁止进程清单"),
    NOT_SANDBOX("目标不在隔离空间内"),
    ALREADY_RUNNING("目标进程已在运行（只允许 spawn-only）"),
}

/** 作用域裁决结果。 */
sealed interface HookDecision {
    data class Allowed(val scope: HookScope) : HookDecision

    data class Denied(
        val reason: HookDenyReason,
        val targetPkg: String,
        val detail: String,
    ) : HookDecision
}

/**
 * 作用域判定器（纯函数式，输入显式）。
 *
 * 校验顺序固定：空包名 → 禁止进程 → 沙箱限定 → 已运行。
 * 顺序即「先硬后软」，保证禁止进程永远优先于其它条件被拒绝。
 */
class HookPolicy {

    fun evaluate(
        scope: HookScope,
        isSandboxTarget: Boolean,
        isRunning: Boolean,
    ): HookDecision {
        if (scope.targetPkg.isBlank()) {
            return HookDecision.Denied(HookDenyReason.EMPTY_PACKAGE, scope.targetPkg, "targetPkg 为空白")
        }
        if (scope.targetPkg in scope.forbid) {
            return HookDecision.Denied(
                HookDenyReason.FORBIDDEN_PROCESS,
                scope.targetPkg,
                "命中 forbid：${scope.targetPkg}",
            )
        }
        if (scope.sandboxOnly && !isSandboxTarget) {
            return HookDecision.Denied(HookDenyReason.NOT_SANDBOX, scope.targetPkg, "sandboxOnly=true 但目标不在隔离空间")
        }
        if (isRunning) {
            return HookDecision.Denied(HookDenyReason.ALREADY_RUNNING, scope.targetPkg, "目标进程已运行")
        }
        return HookDecision.Allowed(scope)
    }
}

/** spawn 证据（N-NXS-004 FR-006）：marker 文件或 pid 存活，二者至少一项。 */
data class SpawnEvidence(
    val markerPath: String?,
    val pidAlive: Boolean,
    val windowMs: Long = DEFAULT_WINDOW_MS,
) {
    /** 无 marker 且 pid 不存活 → 无证据（一律算失败）。 */
    val hasEvidence: Boolean
        get() = !markerPath.isNullOrBlank() || pidAlive

    companion object {
        const val DEFAULT_WINDOW_MS: Long = 1_500L

        fun none(): SpawnEvidence = SpawnEvidence(markerPath = null, pidAlive = false)
    }
}

/** 等待窗口内的证据裁决（纯函数；等待本身由 Android 侧协程完成）。 */
object SpawnEvidenceEvaluator {

    fun verify(evidence: SpawnEvidence, nowEpochMs: Long, startedAtEpochMs: Long): Boolean {
        if (!evidence.hasEvidence) return false
        if (evidence.windowMs <= 0) return false
        val elapsed = nowEpochMs - startedAtEpochMs
        if (elapsed < 0) return false
        if (elapsed > evidence.windowMs) return false
        return true
    }
}
