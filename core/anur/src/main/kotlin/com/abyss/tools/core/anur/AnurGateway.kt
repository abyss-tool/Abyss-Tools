package com.abyss.tools.core.anur

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** 运行模式：action 执行完即结束；session 有 UI 可暂停；daemon 由触发器在后台拉起；selftest 自检。 */
enum class AnurRunMode(val label: String) {
    ACTION("动作"),
    SESSION("会话"),
    DAEMON("后台触发"),
    SELFTEST("自检"),
}

/**
 * 能力调用的裁决。放行只有 [ALLOW] 一种；拒绝原因逐条可审计、可展示 ——
 * 「为什么我的模块调不动」必须是脚本作者一眼能看懂的话。
 */
enum class AnurDecision(val allowed: Boolean, val label: String) {
    ALLOW(true, "放行"),
    DENY_NOT_DECLARED(false, "模块没有声明这个能力"),
    DENY_UNKNOWN(false, "宿主不认识这个能力标签"),
    DENY_BACKGROUND(false, "后台触发只放行 L0 能力"),
    DENY_SELFTEST(false, "自检会话只允许 L0 能力"),
    DENY_L1_CONSENT(false, "用户没有授权这个可逆能力"),
    DENY_L2_DECLINED(false, "用户拒绝了这次敏感操作"),
    DENY_L3(false, "不可逆能力默认禁用"),
    DENY_ARG(false, "参数没有通过校验"),
    DENY_UNAVAILABLE(false, "当前权限源不可用"),
    DENY_PREVIOUS(false, "读不到当前值，拒绝修改"),
    DENY_RATE(false, "调用过于频繁"),
}

/** 一次运行里的身份与授权事实。 */
data class AnurCallContext(
    val moduleId: String,
    val runId: String,
    val declared: Set<String>,
    /** 安装 / 启用时用户已同意的 L1 标签。 */
    val l1Consented: Set<String>,
    val mode: AnurRunMode,
    val autoRevertSeconds: Int?,
    val ephemeral: Boolean = false,
) {
    /** 后台触发：daemon 模式一律视为用户不在场。 */
    val background: Boolean get() = mode == AnurRunMode.DAEMON
}

/** 能力执行的归一结果：`value` 是解析后给脚本看的结构，`stdout` / `stderr` 只进审计与诊断。 */
data class AnurExecResult(
    val ok: Boolean,
    val value: Any? = null,
    val error: String? = null,
    val stdout: String = "",
    val stderr: String = "",
) {
    companion object {
        fun failed(error: String) = AnurExecResult(ok = false, error = error)
    }
}

/**
 * 特权执行出口：Android 层桥到 ShellGateway（经 PrivilegeClient），并实现 toast / 震动 /
 * 通知 / 网络 / 提示音 / 总线这些宿主通道。这里只见到「已渲染好的单条命令」，
 * 永远见不到模块给的原始字符串。
 */
interface AnurCapabilityExecutor {
    val availability: AnurAvailability

    /** 在已选定的权限源上执行一条命令。实现负责超时与输出上限。 */
    suspend fun shell(command: String, provider: AnurProvider, ctx: AnurCallContext): AnurExecResult

    /** 宿主能力（ui.* / net.* / media.tone / bus.*）。 */
    suspend fun host(spec: AnurCapabilitySpec, args: Map<String, String>, ctx: AnurCallContext): AnurExecResult
}

/** L2 能力的逐次确认。 */
fun interface AnurL2Consent {
    suspend fun confirm(moduleName: String, spec: AnurCapabilitySpec, argSummary: String): Boolean

    companion object {
        val DENY_ALL = AnurL2Consent { _, _, _ -> false }
        val ALLOW_ALL = AnurL2Consent { _, _, _ -> true }
    }
}

sealed interface AnurCallOutcome {
    data class Granted(val result: AnurExecResult, val provider: AnurProvider?) : AnurCallOutcome
    data class Denied(val decision: AnurDecision, val reason: String) : AnurCallOutcome
}

/** 审计条目：时间、模块 id、标签、参数摘要、裁决、结果。参数摘要不记原文（文本类只记字数）。 */
data class AnurAuditEntry(
    val atMs: Long,
    val moduleId: String,
    val runId: String,
    val tag: String,
    val argSummary: String,
    val decision: AnurDecision,
    val detail: String,
    val provider: AnurProvider?,
)

/** 审计日志：内存环形缓冲（[version] 供 UI 感知变化），导出由上层落盘。 */
class AnurAuditLog(private val capacity: Int = AnurSpec.AUDIT_CAPACITY) {
    private val lock = Any()
    private val ring = ArrayList<AnurAuditEntry>(capacity)

    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    fun record(entry: AnurAuditEntry) {
        synchronized(lock) {
            ring.add(entry)
            while (ring.size > capacity) ring.removeAt(0)
        }
        _version.value = _version.value + 1
    }

    /** 最新在前。 */
    fun entries(): List<AnurAuditEntry> = synchronized(lock) { ring.asReversed() }

    fun forModule(moduleId: String): List<AnurAuditEntry> = entries().filter { it.moduleId == moduleId }

    fun size(): Int = synchronized(lock) { ring.size }

    fun clear() {
        synchronized(lock) { ring.clear() }
        _version.value = _version.value + 1
    }

    /** 导出为可读文本（一条一行，制表符分隔）。 */
    fun exportText(): String = buildString {
        appendLine("时间\t模块\t标签\t参数\t裁决\t权限源\t结果")
        entries().asReversed().forEach { e ->
            append(java.time.Instant.ofEpochMilli(e.atMs).toString()).append('\t')
            append(e.moduleId).append('\t').append(e.tag).append('\t')
            append(e.argSummary).append('\t').append(e.decision.label).append('\t')
            append(e.provider?.label ?: "宿主").append('\t').append(e.detail).append('\n')
        }
    }
}

/** 回滚票据：写系统状态时登记，到点按 [restoreCommands] 顺序执行。 */
@Serializable
data class AnurRevertTicket(
    val id: String,
    /** 同一目标（模块 / 标签 / 目标键）的身份：重复写同一目标只保留一张票、最早的旧值。 */
    val identity: String,
    val moduleId: String,
    val tag: String,
    val kindLabel: String,
    val restoreCommands: List<String>,
    /** 写之前的旧值；[wasUnset] = 旧值是「从未设置」。 */
    val previous: String? = null,
    val wasUnset: Boolean = false,
    val createdAtMs: Long,
    val dueAtMs: Long,
)

/** 回滚登记簿：同一目标只保留最早读到的旧值，到期时间取最新一次写入的。 */
class AnurRevertBook(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val tickets = LinkedHashMap<String, AnurRevertTicket>()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    /** 登记或合并（按 [AnurRevertTicket.identity]），返回票据 id。合并只顺延到期时间，旧值永远是最早那次读到的。 */
    fun register(ticket: AnurRevertTicket): String = synchronized(lock) {
        val merged = tickets[ticket.identity]?.let { old -> old.copy(dueAtMs = ticket.dueAtMs) } ?: ticket
        tickets[ticket.identity] = merged
        bump()
        merged.id
    }

    fun remove(id: String) {
        synchronized(lock) {
            if (tickets.entries.removeIf { it.value.id == id }) bump()
        }
    }

    fun remove(ids: Collection<String>) {
        val set = ids.toSet()
        synchronized(lock) {
            if (tickets.entries.removeIf { it.value.id in set }) bump()
        }
    }

    fun forModule(moduleId: String): List<AnurRevertTicket> = synchronized(lock) { tickets.values.filter { it.moduleId == moduleId } }

    fun all(): List<AnurRevertTicket> = synchronized(lock) { tickets.values.toList() }

    fun due(nowMs: Long = clock()): List<AnurRevertTicket> = synchronized(lock) { tickets.values.filter { it.dueAtMs <= nowMs } }

    fun nextDueMs(): Long? = synchronized(lock) { tickets.values.minOfOrNull { it.dueAtMs } }

    fun clear() {
        synchronized(lock) {
            if (tickets.isEmpty()) return
            tickets.clear()
            bump()
        }
    }

    private var counter = 0L

    private fun bump() {
        counter++
        _version.value = counter
    }
}

/** 写之前读到的旧值：有值 / 从未设置 / 读不出来。 */
sealed interface AnurPrevious {
    data class Value(val text: String) : AnurPrevious
    data object Unset : AnurPrevious
    data object Unreadable : AnurPrevious
}

/**
 * 能力网关：模块能干什么的唯一出口。
 *
 * 裁决顺序（每一步都写审计）：
 *  1. 标签必须在这次运行的声明里 → 否则 DENY_NOT_DECLARED；
 *  2. 标签必须已注册 → 否则 DENY_UNKNOWN；
 *  3. 上下文限制：后台触发只放行 L0；自检只放行 L0；瞬态不写状态；
 *  4. 参数强校验 → 规范字符串；命令模板只由本网关渲染；
 *  5. 风险策略：L1 需用户事先同意；L2 逐次确认；L3 禁用；
 *  6. 权限源可用（含 minSdk）；
 *  7. 写状态的能力先读旧值，读不到就拒绝修改（没有旧值就没有回滚）；
 *  8. 执行；写状态成功即登记回滚票据。
 */
class AnurCapabilityGateway(
    private val registry: AnurCapabilityLookup = AnurCapabilities,
    private val executor: AnurCapabilityExecutor,
    private val consent: AnurL2Consent,
    private val reverts: AnurRevertBook,
    private val audit: AnurAuditLog,
    private val clock: () -> Long = System::currentTimeMillis,
    private val selfPackageName: String? = null,
    private val protectedPackages: Set<String> = emptySet(),
) {
    private val rateLock = Any()
    private val callTimes = HashMap<String, ArrayList<Long>>()
    private var ticketSeq = 0L

    /** 每个 10 秒窗口内单模块最多这么多次能力调用：防脚本把网关当鼓敲。 */
    private val rateLimit = 120

    suspend fun call(ctx: AnurCallContext, tag: String, rawArgs: Map<String, Any?>): AnurCallOutcome {
        val now = clock()
        if (!allowRate(ctx.moduleId, now)) {
            return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_RATE, "10 秒内调用超过 $rateLimit 次，先缓一缓")
        }
        if (tag !in ctx.declared) {
            return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_NOT_DECLARED, "「$tag」没有在模块的 capabilities 里声明")
        }
        val spec = registry.find(tag) ?: return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_UNKNOWN, "宿主不认识能力「$tag」")
        if (ctx.background && spec.risk != AnurRisk.L0) {
            return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_BACKGROUND, "后台触发只放行 L0 能力，「$tag」是 ${spec.risk.label}")
        }
        if (ctx.mode == AnurRunMode.SELFTEST && spec.risk != AnurRisk.L0) {
            return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_SELFTEST, "自检只允许只读能力，「$tag」是 ${spec.risk.label}")
        }
        if (ctx.ephemeral && (spec.writesState || tag == "bus.subscribe")) {
            return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_BACKGROUND, "瞬态模块不允许「$tag」")
        }

        val validated = AnurArgs.validate(spec, rawArgs, protectedPackages, selfPackageName)
        val args: Map<String, String>
        val summary: String
        when (validated) {
            is AnurArgsResult.Bad -> return deny(ctx, tag, summarizeRaw(rawArgs), AnurDecision.DENY_ARG, validated.reason)
            is AnurArgsResult.Ok -> {
                args = validated.args
                summary = validated.summary
            }
        }
        val route = if (spec.exec == AnurExec.SHELL) spec.routeFor(args) else null
        if (spec.exec == AnurExec.SHELL && route == null) {
            return deny(ctx, tag, summary, AnurDecision.DENY_ARG, "参数组合不受支持")
        }

        when (spec.risk) {
            AnurRisk.L1 -> if (tag !in ctx.l1Consented) {
                return deny(ctx, tag, summary, AnurDecision.DENY_L1_CONSENT, "「$tag」会写系统状态，需要用户在安装 / 启用时同意")
            }
            AnurRisk.L2 -> if (!consent.confirm(ctx.moduleId, spec, summary)) {
                return deny(ctx, tag, summary, AnurDecision.DENY_L2_DECLINED, "用户拒绝了这次「$tag」调用")
            }
            AnurRisk.L3 -> return deny(ctx, tag, summary, AnurDecision.DENY_L3, "「$tag」不可逆，默认禁用")
            AnurRisk.L0 -> Unit
        }

        val outcome = try {
            if (spec.exec == AnurExec.SHELL) executeShell(ctx, spec, route!!, args, summary) else executeHost(ctx, spec, args, summary)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException && e !is TimeoutCancellationException) throw e
            val reason = if (e is TimeoutCancellationException) "执行超时" else "执行失败：${e.message ?: e::class.simpleName}"
            audit(ctx, tag, summary, AnurDecision.ALLOW, reason, null)
            AnurCallOutcome.Granted(AnurExecResult.failed("「$tag」$reason"), null)
        }
        return outcome
    }

    private suspend fun executeShell(
        ctx: AnurCallContext,
        spec: AnurCapabilitySpec,
        route: AnurCommandRoute,
        args: Map<String, String>,
        summary: String,
    ): AnurCallOutcome {
        val availability = executor.availability
        val provider = availability.firstAvailable(spec.providers) ?: run {
            return deny(
                ctx, spec.tag, summary, AnurDecision.DENY_UNAVAILABLE,
                "需要 shell 级特权通道（内置特权或 Shizuku）或 Root（当前特权通道 ${if (availability.shizuku) "可用" else "不可用"} / Root ${if (availability.root) "可用" else "不可用"}）",
            )
        }
        if (!availability.supportsSdk(spec.minSdk)) {
            return deny(ctx, spec.tag, summary, AnurDecision.DENY_UNAVAILABLE, "需要 Android ${sdkName(spec.minSdk)} 及以上${spec.deviceNote?.let { "：$it" }.orEmpty()}")
        }

        // 先读旧值：读不出来就没有回滚，那就不许写
        val revert = spec.revert
        var previous: AnurPrevious = AnurPrevious.Value("")
        if (revert?.read != null) {
            val readCommand = AnurArgs.render(revert.read, spec, args)
                ?: return deny(ctx, spec.tag, summary, AnurDecision.DENY_ARG, "读旧值的命令渲染失败")
            previous = parsePrevious(revert.kind, executor.shell(readCommand, provider, ctx))
            when (previous) {
                AnurPrevious.Unreadable -> return deny(ctx, spec.tag, summary, AnurDecision.DENY_PREVIOUS, "读不到「${spec.tag}」的当前值，拒绝修改（没有旧值就无法回滚）")
                AnurPrevious.Unset -> if (revert.restoreIfUnset == null) {
                    return deny(ctx, spec.tag, summary, AnurDecision.DENY_PREVIOUS, "「${spec.tag}」当前值未设置，而该能力不支持「删除」式回滚")
                }
                is AnurPrevious.Value -> if (revert.restore.contains("{value}") && !AnurArgs.isRestorable(previous.text)) {
                    return deny(ctx, spec.tag, summary, AnurDecision.DENY_PREVIOUS, "「${spec.tag}」的当前值含无法安全写回的字符，拒绝修改")
                }
            }
        }

        val commands = route.commands.map { template ->
            AnurArgs.render(template, spec, args) ?: return deny(ctx, spec.tag, summary, AnurDecision.DENY_ARG, "命令模板渲染失败")
        }
        var result = AnurExecResult(ok = true)
        for (command in commands) {
            result = executor.shell(command, provider, ctx)
            if (!result.ok) break
        }
        val ok = result.ok
        if (ok && revert != null) registerTicket(ctx, spec, args, revert, previous)
        val outcome = if (ok) {
            AnurExecResult(
                ok = true,
                value = if (revert == null) (spec.parse?.parse(result.stdout) ?: result.stdout) else result.stdout,
                stdout = result.stdout,
                stderr = result.stderr,
            )
        } else {
            AnurExecResult(ok = false, error = result.error ?: "命令失败", stdout = result.stdout, stderr = result.stderr)
        }
        audit(
            ctx, spec.tag, summary, AnurDecision.ALLOW,
            if (ok) "成功" + (revert?.let { "，${it.kind.label}将在 ${ctx.autoRevertSeconds ?: 60} 秒后恢复" }.orEmpty())
            else "失败：${outcome.error}" + outcome.stderr.take(120),
            provider,
        )
        return AnurCallOutcome.Granted(outcome, provider)
    }

    private suspend fun executeHost(
        ctx: AnurCallContext,
        spec: AnurCapabilitySpec,
        args: Map<String, String>,
        summary: String,
    ): AnurCallOutcome {
        val result = executor.host(spec, args, ctx)
        audit(ctx, spec.tag, summary, AnurDecision.ALLOW, if (result.ok) "成功" else "失败：${result.error}", null)
        return AnurCallOutcome.Granted(result, null)
    }

    private fun deny(ctx: AnurCallContext, tag: String, summary: String, decision: AnurDecision, reason: String): AnurCallOutcome {
        audit(ctx, tag, summary, decision, reason, null)
        return AnurCallOutcome.Denied(decision, reason)
    }

    /**
     * 旧值解析：settings 类取最后一行文本（`null` = 未设置）；音量取 `volume is N` 里的 N。
     *
     * 输出形态对照 AOSP `MediaShellCommand` / `VolumeCtrl`：`--get` 打印
     * `[V] volume is N in range [min..max]`，同一行后面还跟着最小 / 最大音量两个数字，
     * 所以锚定 `volume is` 取第一个整数，不能见数字就取。
     */
    private fun parsePrevious(kind: AnurRevertKind, read: AnurExecResult): AnurPrevious {
        if (!read.ok) return AnurPrevious.Unreadable
        return when (kind) {
            AnurRevertKind.VOLUME ->
                Regex("volume is\\s*(\\d+)").find(read.stdout)?.groupValues?.get(1)?.let(AnurPrevious::Value) ?: AnurPrevious.Unreadable
            else -> read.stdout.trim().lines().lastOrNull()?.trim().let { text ->
                when {
                    text.isNullOrEmpty() -> AnurPrevious.Unreadable
                    text == "null" -> AnurPrevious.Unset
                    else -> AnurPrevious.Value(text)
                }
            } ?: AnurPrevious.Unreadable
        }
    }

    private fun registerTicket(
        ctx: AnurCallContext,
        spec: AnurCapabilitySpec,
        args: Map<String, String>,
        revert: AnurRevertSpec,
        previous: AnurPrevious,
    ) {
        val oldText = (previous as? AnurPrevious.Value)?.text
        val template = if (previous == AnurPrevious.Unset) revert.restoreIfUnset ?: revert.restore else revert.restore
        val restoreArgs = if (oldText == null) args else args + ("value" to oldText)
        val commands = template.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { AnurArgs.render(it, spec, restoreArgs) }
        if (commands.isEmpty()) return
        val seconds = ctx.autoRevertSeconds?.takeIf { it > 0 } ?: 60
        val now = clock()
        // 身份只取「回滚目标」参数：同一个键 / 同一路音量反复写，只留一张票
        val target = revert.targetArgs.sorted().mapNotNull { name -> args[name]?.let { "$name=$it" } }.joinToString(",")
        synchronized(rateLock) { ticketSeq++ }
        reverts.register(
            AnurRevertTicket(
                id = "${ctx.moduleId}#$ticketSeq",
                identity = "${ctx.moduleId}|${spec.tag}|$target",
                moduleId = ctx.moduleId,
                tag = spec.tag,
                kindLabel = revert.kind.label,
                restoreCommands = commands,
                previous = oldText,
                wasUnset = previous == AnurPrevious.Unset,
                createdAtMs = now,
                dueAtMs = now + seconds * 1000L,
            ),
        )
    }

    private fun allowRate(moduleId: String, now: Long): Boolean = synchronized(rateLock) {
        val times = callTimes.getOrPut(moduleId) { ArrayList() }
        times.removeAll { it <= now - AnurSpec.BUS_RATE_WINDOW_MS }
        if (times.size >= rateLimit) return false
        times.add(now)
        true
    }

    private fun audit(ctx: AnurCallContext, tag: String, summary: String, decision: AnurDecision, detail: String, provider: AnurProvider?) {
        audit.record(AnurAuditEntry(clock(), ctx.moduleId, ctx.runId, tag, summary, decision, detail, provider))
    }

    /** 校验前的摘要（拒绝路径用）：不记文本原文。 */
    private fun summarizeRaw(raw: Map<String, Any?>): String =
        raw.entries.joinToString(" ") { (k, v) -> "$k=" + (v as? String)?.let { if (v.length > 24) "（${v.length} 字）" else v }.orEmpty() }

    private fun sdkName(minSdk: Int): String = when (minSdk) {
        26 -> "8.0"; 27 -> "8.1"; 28 -> "9"; 29 -> "10"; 30 -> "11"; 31 -> "12"; 32 -> "12L"; 33 -> "13"; 34 -> "14"; 35 -> "15"
        else -> "API $minSdk"
    }
}
