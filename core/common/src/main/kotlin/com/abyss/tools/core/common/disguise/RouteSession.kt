package com.abyss.tools.core.common.disguise

/**
 * 会话编排内核（N-DSG-001，纯 JVM、可单测）—— 报告第六章「失败自动降级与降级
 * 可见性」与「一键恢复与状态事实位」的执行侧代码化。
 *
 * 把 [RoutePlanner] 选出的主路 + 降级链逐条交给 [RouteExecutor] 取证，用
 * [EffectJudgement] 裁决，产出「有序、有界、可解释」的会话轨迹：
 *  - 有序：严格按 [RoutePlan.chain] 顺序尝试，不跳步、不重排；
 *  - 有界：链长由 [RoutePlanner.MAX_CHAIN] 决定（≤3），本内核不额外扩张；
 *  - 可解释：每一步都带结构化 [RouteFailure] 原因码，不吞异常、不静默降级。
 *
 * 两条硬纪律（报告「降级链走到 Overlay 即停」与「禁止静默降级到真断网」）：
 *  - [DisguiseRoute.needsConfirm] 的路由（如实断网）永不进自动降级链，只能被
 *    用户显式锁定后才执行；
 *  - 叠加视图类路由（[RecoveryKind.REMOVE_VIEW]，Overlay 一族）一旦失败，视为
 *    「没授权」，立即停止降级并转手动引导（[RouteSessionOutcome.handedOff]）。
 *
 * 工程纪律：纯 Kotlin 零 Android 依赖（AGENTS.md 模块纪律 5）。真实 I/O 由
 * [RouteExecutor] 实现侧承担，本内核只做编排与裁决，可注入假执行器确定性单测。
 */

/** 结构化失败原因码：降级必须可解释（报告第六章），不吞异常。 */
enum class RouteFailure(val code: String, val label: String) {
    /** 该路由需用户当次确认（如实断网），不参与自动降级。 */
    CONFIRM_REQUIRED("E_CONFIRM", "需当次确认，不参与自动降级"),
    /** shell 身份被服务端拒绝（如三星对 overrideConfig 的拒绝）。 */
    SHELL_DENIED("E_SHELL_DENIED", "shell 身份被拒"),
    /** 无有效订阅 / 无目标 subId。 */
    NO_SUBSCRIPTION("E_NO_SUB", "无有效订阅"),
    /** 回读与原值不一致，已回滚。 */
    READBACK_MISMATCH("E_READBACK", "回读不一致"),
    /** 配置已写入，但 App 读数未变（消费方不存在，如 SHL-007）。 */
    APP_READ_UNCHANGED("E_APP_READ", "App 读数未变"),
    /** 像素证据未确认（仅像素层未渲染出预期）。 */
    PIXEL_UNCONFIRMED("E_PIXEL", "像素证据未确认"),
    /** 能力不足 / 未授权，命令被拦截。 */
    CAPABILITY_MISSING("E_CAPABILITY", "能力不足 / 未授权"),
    /** 探测 / 执行超时（探测层 1~2s 上限）。 */
    TIMEOUT("E_TIMEOUT", "探测 / 执行超时"),
    /** 执行抛异常（记异常不吞）。 */
    EXECUTION_ERROR("E_EXEC", "执行异常"),
}

/**
 * 一次路由执行的取证结果。真实 I/O 与写前快照回滚由实现侧完成，内核只裁决。
 *
 * [failure] 由实现侧在能给出更精确原因码时填写；缺省由内核按判定兜底推导。
 * [rolledBack] 表示实现侧已按写前快照逆序撤掉本次部分写入。
 */
data class RouteExecution(
    val evidence: EffectEvidence,
    val failure: RouteFailure? = null,
    val rolledBack: Boolean = false,
)

/** 执行器契约：真实 I/O 在实现侧，内核不碰系统。 */
fun interface RouteExecutor {
    fun execute(route: DisguiseRoute): RouteExecution
}

/** 会话内一步：路由 + 判定 + 结构化失败码（成功步 failure 为 null）。 */
data class RouteStep(
    val route: DisguiseRoute,
    val verdict: EffectVerdict,
    val failure: RouteFailure?,
) {
    /** 人话解释（UI 时间线用），如「因 shell 身份被拒（E_SHELL_DENIED）」。 */
    val explain: String
        get() = failure?.let { "${route.name} 未生效：因 ${it.label}（${it.code}）" }
            ?: "${route.name} 已生效"
}

/**
 * 会话结果。
 *
 * [handedOff] = 已转手动引导（Overlay 失败，不再自动降级）。
 * [exhausted] = 降级链走完仍未落点且未转引导（全部失败）。
 */
data class RouteSessionOutcome(
    val steps: List<RouteStep>,
    val applied: DisguiseRoute?,
    val handedOff: Boolean,
    val ledger: List<SessionEntry>,
) {
    val exhausted: Boolean get() = applied == null && !handedOff

    /** 时间线人话（每步一行，供 UI 呈现降级可见性）。 */
    val timeline: List<String> get() = steps.map { it.explain }
}

object RouteSession {

    /**
     * 按计划跑一轮会话。
     *
     * @param plan    [RoutePlanner] 产出的主路 + 有界降级链；
     * @param executor 真实执行与取证（实现侧）；
     * @param locked   用户显式锁定的路由；仅它可越过 [DisguiseRoute.needsConfirm]；
     * @param startSeq 账本起始序号（多套件共用账本时递增）；
     * @param clock    时间戳源（缺省 0，便于确定性单测）。
     */
    fun run(
        plan: RoutePlan,
        executor: RouteExecutor,
        locked: DisguiseRoute? = null,
        startSeq: Int = 0,
        clock: () -> Long = { 0L },
    ): RouteSessionOutcome {
        val steps = mutableListOf<RouteStep>()
        val ledger = mutableListOf<SessionEntry>()
        var applied: DisguiseRoute? = null
        var handedOff = false

        for ((index, route) in plan.chain.withIndex()) {
            // 需当次确认的路由不进自动降级链（除非用户显式锁定）。
            if (route.needsConfirm && route != locked) {
                steps += RouteStep(route, EffectVerdict.BLOCKED, RouteFailure.CONFIRM_REQUIRED)
                continue
            }

            val execution = executor.execute(route)
            val verdict = EffectJudgement.judge(route.maxLayer, execution.evidence, execution.rolledBack)
            val failure = if (verdict == EffectVerdict.APPLIED) {
                null
            } else {
                execution.failure ?: deriveFailure(route, verdict)
            }
            steps += RouteStep(route, verdict, failure)

            if (verdict == EffectVerdict.APPLIED) {
                applied = route
                ledger += SessionEntry(
                    route = route,
                    seq = startSeq + index,
                    startedAtEpochMs = clock(),
                    verdict = verdict,
                )
                break
            }

            // Overlay 一族失败 = 没授权，停止降级，转手动引导。
            if (route.recovery == RecoveryKind.REMOVE_VIEW) {
                handedOff = true
                break
            }
        }

        return RouteSessionOutcome(
            steps = steps,
            applied = applied,
            handedOff = handedOff,
            ledger = ledger,
        )
    }

    /** 判定 → 原因码兜底（实现侧未给更精确码时）。 */
    private fun deriveFailure(route: DisguiseRoute, verdict: EffectVerdict): RouteFailure = when (verdict) {
        EffectVerdict.BLOCKED -> RouteFailure.CAPABILITY_MISSING
        EffectVerdict.REVERTED -> RouteFailure.READBACK_MISMATCH
        EffectVerdict.CONFIG_WRITTEN_ONLY -> RouteFailure.APP_READ_UNCHANGED
        EffectVerdict.UNVERIFIED -> when (route.maxLayer) {
            EffectLayer.R -> RouteFailure.APP_READ_UNCHANGED
            EffectLayer.C -> RouteFailure.READBACK_MISMATCH
            EffectLayer.P -> RouteFailure.PIXEL_UNCONFIRMED
        }
        // 调用点已排除成功态；此处仅为 when 穷尽性兜底，正常路径不会触发。
        EffectVerdict.APPLIED -> RouteFailure.EXECUTION_ERROR
    }
}
