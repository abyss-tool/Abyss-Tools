package com.abyss.tools.feature.syspower

import com.abyss.tools.core.shell.ActionError
import com.abyss.tools.core.shell.ActionRunner
import com.abyss.tools.core.shell.EffectScope
import com.abyss.tools.core.shell.EffectState
import com.abyss.tools.core.shell.RollbackRegistry
import com.abyss.tools.core.shell.SessionActor
import com.abyss.tools.core.shell.SessionDeclaration
import com.abyss.tools.core.shell.SessionLogHub
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.VerifiedAction
import java.util.UUID
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * 场景引擎 v2（N-SCN-002 FR-012 / §7）：逐字段 [VerifiedAction] → 读当前真值 →
 * 安全预检 → 差异才下发 → 两次读回断言 → 不一致自动回滚。
 *
 * 失败语义（每字段独立判定，不整档回滚也不整档假成功）：
 *  - 能力探测未过 / 取不到 UID → `Blocked(E_SCN_CAPABILITY)`；
 *  - 读当前值失败或输出不可解析 → `Blocked(E_SCN_READ)`，不下发、不猜；
 *  - 分辨率面积 / 长宽比越界、缓存进程旧值超安全域、系统应用收编 →
 *    `Blocked(E_SCN_UNSAFE)`；
 *  - 读回两次不一致 → 自动回滚 `Reverted`（回滚失败由 ActionRunner 记录，
 *    不掩盖读回失败）。
 *
 * 会话覆写：单应用条目的全局键字段在应用时记录「下发前旧态 token」
 * （[Report.priorTokens]），离开应用时由 [restore] 逐值还原到全局档；
 * 还原动作同样是 VerifiedAction（读回断言还原值），禁止裸命令撤销。
 *
 * 取消语义：批量按 [BATCH_SIZE] 分批，批间检查协程取消（CancellationException
 * 穿透，绝不吞成 Blocked / Reverted）。
 */
object ScenarioEngineV2 {

    const val CODE_READ_FAILED = "E_SCN_READ"
    const val CODE_CAPABILITY = "E_SCN_CAPABILITY"
    const val CODE_UNSAFE = "E_SCN_UNSAFE"

    /** 单批字段动作上限（spec §7-8：批量可取消、防命令风暴）。 */
    const val BATCH_SIZE = 8

    private const val ID_PREFIX = "syspower.scenario.v2."

    data class FieldOutcome(
        val field: ScenarioFieldV2,
        val origin: ScenarioOrigin,
        val pkg: String?,
        val state: EffectState<List<String>>,
        /** 已是目标态（无需下发，读回即验证）。 */
        val alreadyOk: Boolean,
        /** 下发前旧态 token（会话还原的依据；未下发或不可还原为 null）。 */
        val priorToken: String? = null,
    )

    data class Report(
        val profileId: String,
        val profileTitle: String,
        /** 本次应用针对的应用（null = 仅全局档）。 */
        val pkg: String?,
        val outcomes: List<FieldOutcome>,
        val appliedAtMs: Long,
        val sessionId: String,
    ) {
        /** 「已生效 X / Y」口径：ProfileOnly / Blocked / Reverted 不计入。 */
        fun appliedCount(): Int = outcomes.count { it.state is EffectState.Applied<*> && !it.alreadyOk }

        fun alreadyOkCount(): Int = outcomes.count { it.state is EffectState.Applied<*> && it.alreadyOk }

        fun failed(): List<FieldOutcome> =
            outcomes.filter { it.state is EffectState.Blocked || it.state is EffectState.Reverted }

        /** 需要还原的会话字段旧态（只收已 Applied 且实际下发过的字段）。 */
        fun priorTokens(): Map<ScenarioFieldV2, String> =
            outcomes.filter { it.priorToken != null && it.state is EffectState.Applied<*> && !it.alreadyOk }
                .associate { it.field to it.priorToken!! }
    }

    /**
     * 应用「全局档 × 单应用条目」。[onlyFields] 非空时只处理这些字段（自动套用
     * 只下发会话覆写字段时使用）。
     */
    suspend fun apply(
        global: ScenarioProfileV2,
        entry: ScenarioPerAppV2? = null,
        gateway: ShellGateway,
        runner: ActionRunner = ActionRunner(),
        uidOf: (String) -> Int? = { null },
        capability: (ScenarioFieldV2) -> ScenarioCapability = { ScenarioCapability.SUPPORTED },
        clock: () -> Long = System::currentTimeMillis,
        sessionId: String = UUID.randomUUID().toString(),
        onlyFields: Set<ScenarioFieldV2>? = null,
    ): Report {
        val merge = ScenarioResolver.merge(global, entry, uidOf, capability)
        val outcomes = mutableListOf<FieldOutcome>()
        val wanted: (ScenarioFieldV2) -> Boolean = { field -> onlyFields == null || field in onlyFields }

        merge.blocked.filter { wanted(it.field) }.forEach { row ->
            outcomes += FieldOutcome(
                field = row.field,
                origin = if (merge.pkg != null) ScenarioOrigin.PER_APP else ScenarioOrigin.GLOBAL,
                pkg = if (row.field.scope == ScenarioScope.PER_APP_NATIVE) merge.pkg else null,
                state = EffectState.Blocked(
                    ActionError(code = CODE_CAPABILITY, humanMessage = row.reason),
                    scopeOf(row.field, ScenarioOrigin.GLOBAL, merge.pkg, global, merge.pkg != null, row.reason),
                ),
                alreadyOk = false,
            )
        }

        val targets = merge.fields.filter { wanted(it.field) }
        targets.chunked(BATCH_SIZE).forEach { batch ->
            coroutineContext.ensureActive() // 批间取消点：取消穿透，不吞成失败态
            batch.forEach { target ->
                outcomes += applyField(target, global, gateway, runner, uidOf, clock, sessionId)
            }
        }

        return Report(
            profileId = global.id,
            profileTitle = global.title.ifBlank { global.id },
            pkg = merge.pkg,
            outcomes = outcomes,
            appliedAtMs = clock(),
            sessionId = sessionId,
        )
    }

    /** 还原会话覆写：把记录的旧态 token 逐字段写回并读回断言（无可还原项即空报告）。 */
    suspend fun restore(
        global: ScenarioProfileV2,
        priorTokens: Map<ScenarioFieldV2, String>,
        gateway: ShellGateway,
        runner: ActionRunner = ActionRunner(),
        capability: (ScenarioFieldV2) -> ScenarioCapability = { ScenarioCapability.SUPPORTED },
        clock: () -> Long = System::currentTimeMillis,
        sessionId: String = UUID.randomUUID().toString(),
    ): Report {
        val outcomes = mutableListOf<FieldOutcome>()
        // 会话还原只针对全局键字段（按包生效的字段没有「离开应用即还原」的语义）
        priorTokens.filterKeys { it.scope == ScenarioScope.GLOBAL_OVERRIDABLE }.forEach { (field, prior) ->
            val scope = scopeOf(field, ScenarioOrigin.GLOBAL, null, global, session = false, honest = "")
            if (capability(field) != ScenarioCapability.SUPPORTED) {
                outcomes += blocked(field, ScenarioOrigin.GLOBAL, null, scope, "能力探测未通过，${field.label} 无法还原（可能残留）")
                return@forEach
            }
            val reader = reader(field)
            val outputs = readOutputs(gateway, reader) ?: run {
                outcomes += blocked(field, ScenarioOrigin.GLOBAL, null, scope, "读取当前值失败，${field.label} 无法确认是否已还原（可能残留）")
                return@forEach
            }
            if (ScenarioCommandsV2.matches(field, prior, outputs, null)) {
                outcomes += FieldOutcome(
                    field, ScenarioOrigin.GLOBAL, null,
                    EffectState.Applied(outputs, clock(), scope), alreadyOk = true,
                )
                return@forEach
            }
            val command = ScenarioCommandsV2.restoreCommand(field, null, null, prior) ?: run {
                outcomes += blocked(field, ScenarioOrigin.GLOBAL, null, scope, "${field.label} 无还原命令（可能残留）")
                return@forEach
            }
            val action = VerifiedAction(
                id = "$ID_PREFIX${global.id}.restore.${field.key}",
                scope = scope,
                apply = { execWrite(gateway, command, "${field.label} 还原") },
                verify = { readOutputs(gateway, reader) },
                rollback = { Unit },
                expect = { read -> ScenarioCommandsV2.matches(field, prior, read, null) },
            )
            outcomes += FieldOutcome(field, ScenarioOrigin.GLOBAL, null, runner.run(action), alreadyOk = false)
        }
        return Report(
            profileId = global.id,
            profileTitle = global.title.ifBlank { global.id },
            pkg = null,
            outcomes = outcomes,
            appliedAtMs = clock(),
            sessionId = sessionId,
        )
    }

    /**
     * 周期核验的只读读回：会话覆写字段当前是否仍等于登记时的目标
     * （读不到 → false，按「读回不一致」走还原兜底）。零写命令。
     */
    suspend fun verifySession(
        entry: ScenarioPerAppV2,
        targets: Map<ScenarioFieldV2, String>,
        gateway: ShellGateway,
        uidOf: (String) -> Int? = { null },
    ): Map<ScenarioFieldV2, Boolean> {
        val uid = uidOf(entry.pkg)
        return targets.mapValues { (field, token) ->
            val reader = ScenarioCommandsV2.verifyCommands(field, entry.pkg.takeIf { field.scope == ScenarioScope.PER_APP_NATIVE }, uid)
            val outputs = readOutputs(gateway, reader)
            outputs != null && ScenarioCommandsV2.matches(field, token, outputs, entry.pkg)
        }
    }

    // ── 单字段执行 ─────────────────────────────────────────────────────

    private suspend fun applyField(
        target: ScenarioTargetField,
        global: ScenarioProfileV2,
        gateway: ShellGateway,
        runner: ActionRunner,
        uidOf: (String) -> Int?,
        clock: () -> Long,
        sessionId: String,
    ): FieldOutcome {
        val field = target.field
        val pkg = target.pkg
        val session = target.origin == ScenarioOrigin.PER_APP && field.scope == ScenarioScope.GLOBAL_OVERRIDABLE
        val scope = scopeOf(field, target.origin, pkg, global, session, target.honestLabel)
        val origin = target.origin

        val outputs = readOutputs(gateway, target.verifyCommands)
            ?: return blocked(field, origin, pkg, scope, "读取当前值失败（Shizuku 未就绪或系统拒绝），该字段不下发")

        // 安全预检：分辨率面积 / 长宽比、缓存进程旧值安全域
        ScenarioCommandsV2.precheck(field, target.targetToken, outputs)?.let { reason ->
            return blocked(field, origin, pkg, scope, reason, CODE_UNSAFE)
        }

        // 收编守卫：系统分区应用拒绝收编
        if (field == ScenarioFieldV2.RECLAIM) {
            val pmPath = gateway.exec(ScenarioCommandsV2.pmPath(requireNotNull(pkg))).getOrNull()?.stdout
                ?: return blocked(field, origin, pkg, scope, "读取应用分区失败，收编不下发")
            if (ScenarioCommandsV2.isSystemApp(pmPath)) {
                return blocked(field, origin, pkg, scope, "系统应用不可收编（pm path 落在系统分区）", CODE_UNSAFE)
            }
        }

        val prior = ScenarioCommandsV2.priorToken(field, outputs, pkg)
            ?: return blocked(field, origin, pkg, scope, "当前值不可解析（${field.label}），该字段不下发")

        if (ScenarioCommandsV2.matches(field, target.targetToken, outputs, pkg)) {
            return FieldOutcome(
                field, origin, pkg,
                EffectState.Applied(outputs, clock(), scope), alreadyOk = true,
            )
        }

        val uid = pkg?.let(uidOf)
        val restore = ScenarioCommandsV2.restoreCommand(field, pkg, uid, prior)
        val baseRef = "$ID_PREFIX${global.id}.${pkg ?: "global"}.${field.key}"
        val action = VerifiedAction(
            id = baseRef,
            scope = scope,
            apply = { execWrite(gateway, target.command, field.label) },
            verify = { readOutputs(gateway, target.verifyCommands) },
            rollback = { restore?.let { execWrite(gateway, it, "${field.label} 回滚") } ?: Unit },
            expect = { read -> ScenarioCommandsV2.matches(field, target.targetToken, read, pkg) },
        )
        SessionLogHub.declare(
            baseRef,
            SessionDeclaration(
                toolId = "syspower",
                actor = SessionActor.USER,
                reversible = restore != null,
                rollbackRef = if (restore != null) "$baseRef.undo.$sessionId" else null,
            ),
        )
        if (restore != null) {
            val undoRef = "$baseRef.undo.$sessionId"
            RollbackRegistry.register(undoRef) {
                VerifiedAction(
                    id = "$undoRef.action",
                    scope = scope,
                    apply = { execWrite(gateway, restore, "${field.label} 撤销") },
                    verify = { readOutputs(gateway, target.verifyCommands) },
                    rollback = { Unit },
                    expect = { read -> ScenarioCommandsV2.matches(field, prior, read, pkg) },
                )
            }
        }
        val state = runner.run(action)
        val recordedPrior = if (state is EffectState.Applied<*> && restore != null) prior else null
        return FieldOutcome(field, origin, pkg, state, alreadyOk = false, priorToken = recordedPrior)
    }

    private fun blocked(
        field: ScenarioFieldV2,
        origin: ScenarioOrigin,
        pkg: String?,
        scope: EffectScope,
        reason: String,
        code: String = CODE_READ_FAILED,
    ): FieldOutcome = FieldOutcome(
        field = field,
        origin = origin,
        pkg = pkg,
        state = EffectState.Blocked(ActionError(code = code, humanMessage = reason), scope),
        alreadyOk = false,
    )

    /** 读回清单；任一读失败 / 超时 / 流截断 / `pidof` 不可判定 → null（读不到）。 */
    private suspend fun readOutputs(gateway: ShellGateway, commands: List<String>): List<String>? {
        if (commands.isEmpty()) return null
        val outputs = ArrayList<String>(commands.size)
        for (command in commands) {
            val result = gateway.exec(command).getOrNull() ?: return null
            if (result.timedOut || result.streamAbandoned) return null
            if (command.startsWith("pidof ")) {
                outputs += ScenarioCommandsV2.classifyProcessState(result.exitCode, result.stdout, result.stderr)
                    ?: return null
            } else {
                outputs += result.stdout
            }
        }
        return outputs
    }

    private suspend fun execWrite(gateway: ShellGateway, command: String, what: String) {
        val result = gateway.exec(command).getOrThrow()
        if (!result.isSuccess) {
            throw IllegalStateException("$what 命令被拒（exit ${result.exitCode}）：${result.stderr.take(120)}")
        }
    }

    private fun reader(field: ScenarioFieldV2): List<String> =
        ScenarioCommandsV2.verifyCommands(field, null, null)

    private fun scopeOf(
        field: ScenarioFieldV2,
        origin: ScenarioOrigin,
        pkg: String?,
        global: ScenarioProfileV2,
        session: Boolean,
        honest: String,
    ): EffectScope {
        val targetText = when (field.scope) {
            ScenarioScope.PER_APP_NATIVE -> "${field.label}（$pkg）"
            ScenarioScope.GLOBAL_OVERRIDABLE -> if (session) "${field.label}（会话覆写，前台 $pkg）" else "${field.label}（全局）"
            ScenarioScope.GLOBAL_ONLY -> "${field.label}（全局）"
            ScenarioScope.ARCHIVE_ONLY -> "档位档案（仅本应用）"
        }
        return EffectScope(
            target = targetText,
            visibleTo = if (field.scope == ScenarioScope.PER_APP_NATIVE) "仅 $pkg" else "系统界面与全部应用",
            invalidatedBy = if (session) {
                global.effectScope.invalidatedBy.toSet() + setOf("FOREGROUND_CHANGE", "GUARD_LOST")
            } else {
                global.effectScope.invalidatedBy.toSet()
            },
            needsGuard = global.effectScope.needsGuard || session,
            honestLabel = honest.ifBlank { field.label },
        )
    }
}
