package com.abyss.tools.core.anur

/**
 * 单个能力标签在这台设备上的可用性。详情页用它逐条打勾：✓ 可用 / △ 可用但要授权 /
 * ✗ 用不了 —— 用户在「装」之前就看清这个模块在自己手机上能做到哪一步。
 */
enum class AnurCapState(val label: String, val mark: String) {
    AVAILABLE("可用", "✓"),

    /** 能力在，但它是 L1 / L2：安装时要用户同意，L2 每次执行还要确认。 */
    CONSENTED("需授权", "△"),
    NEED_PROVIDER("缺权限源", "✗"),
    NEED_SDK("系统版本不足", "✗"),
    UNKNOWN("宿主不支持", "✗"),
}

data class AnurCapStatus(
    val tag: String,
    val state: AnurCapState,
    val risk: AnurRisk?,
    val summary: String,
    val note: String? = null,
) {
    /** ✓ 与 △ 都算「这台设备上做得成」。 */
    val usable: Boolean get() = state == AnurCapState.AVAILABLE || state == AnurCapState.CONSENTED
}

object AnurCapAvailability {

    fun of(tag: String, registry: AnurCapabilityLookup, availability: AnurAvailability): AnurCapStatus {
        val spec = registry.find(tag)
            ?: return AnurCapStatus(tag, AnurCapState.UNKNOWN, null, "宿主不认识的能力标签", "需要更新宿主，或该能力尚未实现")
        if (spec.exec == AnurExec.HOST) {
            val state = if (spec.risk == AnurRisk.L0) AnurCapState.AVAILABLE else AnurCapState.CONSENTED
            return AnurCapStatus(tag, state, spec.risk, spec.summary, spec.deviceNote)
        }
        if (!availability.supportsSdk(spec.minSdk)) {
            return AnurCapStatus(tag, AnurCapState.NEED_SDK, spec.risk, spec.summary, spec.deviceNote)
        }
        if (spec.providers.isNotEmpty() && availability.firstAvailable(spec.providers) == null) {
            return AnurCapStatus(tag, AnurCapState.NEED_PROVIDER, spec.risk, spec.summary, "需要 Shizuku 或 Root")
        }
        val state = if (spec.risk == AnurRisk.L0) AnurCapState.AVAILABLE else AnurCapState.CONSENTED
        return AnurCapStatus(tag, state, spec.risk, spec.summary, spec.deviceNote)
    }

    /** 清单里声明的全部能力，按声明顺序。 */
    fun forManifest(m: AnurManifest, registry: AnurCapabilityLookup, availability: AnurAvailability): List<AnurCapStatus> =
        m.capabilities.map { of(it, registry, availability) }
}

enum class AnurPlanAction { RUN, DEGRADE, SWITCH, ABORT }

/**
 * 启动前定下的运行方案。降级链在这里落地：核心能力不可用时，按清单声明走
 * `degrade`（带「降级模式」标记继续跑）/ `switch`（换一个入口）/ `abort`（明确失败并说明原因），
 * 而不是让用户对着白屏猜。
 */
data class AnurRunPlan(
    val action: AnurPlanAction,
    val faceId: String,
    val params: Map<String, String>,
    val missingTag: String? = null,
    val reason: String = "",
) {
    val degraded: Boolean get() = action == AnurPlanAction.DEGRADE || action == AnurPlanAction.SWITCH

    /** 给脚本看的降级信息（`anur.self.degraded` / `anur.self.missing`）。 */
    val degradeNote: String? get() = if (degraded && missingTag != null) "$missingTag|$reason" else null

    /** 结构化的降级说明；正常运行（[action] 为 [AnurPlanAction.RUN]）为 null。 */
    val degrade: AnurDegradeInfo? get() = if (degraded && missingTag != null) AnurDegradeInfo(missingTag, reason) else null
}

/**
 * 降级运行的说明，由宿主落到 `anur.self` 上：`degraded`（布尔）、`missing`（缺的能力标签）、
 * `degradeReason`（人话原因）。模块据此收起做不到的功能，而不是调用了才报错。
 */
data class AnurDegradeInfo(val missingTag: String, val reason: String)

object AnurFallbackPlanner {

    /**
     * @param statuses 清单能力的可用性（[AnurCapAvailability.forManifest]）
     * @param params 已按 schema 规范化的呈现文本
     */
    fun plan(
        manifest: AnurManifest,
        faceId: String,
        params: Map<String, String>,
        statuses: List<AnurCapStatus>,
    ): AnurRunPlan {
        val byTag = statuses.associateBy { it.tag }
        val run = AnurRunPlan(AnurPlanAction.RUN, faceId, params)
        val fallback = manifest.fallback ?: return run
        val core = byTag[fallback.on] ?: return run
        if (core.usable) return run

        val why = "核心能力「${core.tag}」在当前设备不可用" + (core.note?.let { "（$it）" } ?: "")
        val overrides = fallback.params.orEmpty().mapNotNull { (k, v) ->
            manifest.params[k]?.coerce(v)?.let { k to it }
        }.toMap()

        return when (fallback.action) {
            "degrade" -> run.copy(
                action = AnurPlanAction.DEGRADE,
                params = params + overrides,
                missingTag = core.tag,
                reason = "$why，以降级模式运行",
            )
            "switch" -> {
                val isSession = manifest.faceById(faceId)?.mode == "session" || manifest.sessionFace()?.id == faceId
                val target = if (isSession) manifest.actionFaces().firstOrNull() else manifest.sessionFace()
                if (target == null || target.id == faceId) {
                    run.copy(
                        action = AnurPlanAction.DEGRADE,
                        params = params + overrides,
                        missingTag = core.tag,
                        reason = "$why，没有可切换的入口，以降级模式运行",
                    )
                } else {
                    AnurRunPlan(
                        action = AnurPlanAction.SWITCH,
                        faceId = target.id,
                        params = params + overrides + target.params.orEmpty().mapNotNull { (k, v) ->
                            manifest.params[k]?.coerce(v)?.let { k to it }
                        },
                        missingTag = core.tag,
                        reason = "$why，改从入口「${target.label ?: target.id}」运行",
                    )
                }
            }
            else -> AnurRunPlan(
                action = AnurPlanAction.ABORT,
                faceId = faceId,
                params = params,
                missingTag = core.tag,
                reason = "无法运行：$why。模块声明了遇到这种情况就停止，而不是带病运行",
            )
        }
    }
}

/** 自检项状态。`degraded` = 能用但打折（如 ROM 只允许写部分设置键）。 */
enum class AnurCheckState(val label: String, val severity: Int) {
    OK("通过", 0),
    SKIP("跳过", 1),
    DEGRADED("降级", 2),
    FAIL("失败", 3),
}

data class AnurSelftestCheck(val name: String, val state: AnurCheckState, val note: String?) {
    fun toMap(): Map<String, Any?> = mapOf("name" to name, "state" to state.name.lowercase(), "note" to note)
}

/**
 * 自检报告。自检是「装的时候就知道能不能用」：模块在只读沙箱里实测这台设备，
 * 结果直接进详情页，而不是让用户对照文档里的理论矩阵。
 */
data class AnurSelftestReport(
    val ok: Boolean,
    val checks: List<AnurSelftestCheck>,
    val atMs: Long,
    val timedOut: Boolean = false,
    val error: String? = null,
) {
    /** 最差的一项（severity：通过 < 跳过 < 降级 < 失败；一项都没有按跳过算）。 */
    val worst: AnurCheckState
        get() = checks.maxByOrNull { it.state.severity }?.state ?: AnurCheckState.SKIP

    val summary: String
        get() = when {
            error != null -> error
            timedOut -> "自检超时（没有在时限内返回）"
            checks.isEmpty() -> "自检没有返回任何检查项"
            ok -> checks.count { it.state == AnurCheckState.OK }.let { "全部通过（$it 项）" }
            else -> "可用，但 ${checks.count { it.state != AnurCheckState.OK }} 项打折"
        }

    fun toMap(): Map<String, Any?> = mapOf(
        "ok" to ok,
        "checks" to checks.map { it.toMap() },
        "timedOut" to timedOut,
        "error" to error,
    )
}

object AnurSelftestReportParser {

    private const val MAX_CHECKS = 24
    private const val MAX_NAME = 32
    private const val MAX_NOTE = 160

    /**
     * 解析自检脚本的返回值（宿主已把 JS 对象转成 Map / List / String / Boolean）。
     * 形如 `{ ok: true, checks: [{ name, state: "ok" | "degraded" | "fail" | "skip", note }] }`。
     */
    fun parse(raw: Any?, atMs: Long, timedOut: Boolean = false, error: String? = null): AnurSelftestReport {
        val map = raw as? Map<*, *>
            ?: return AnurSelftestReport(
                false, emptyList(), atMs, timedOut,
                // 超时也要说「超时」：没有返回是因为被掐断，不是结构不对
                error ?: if (timedOut) "自检超时（没有在时限内返回）" else "自检脚本没有返回 { ok, checks } 结构",
            )
        val rawChecks = map["checks"] as? List<*> ?: emptyList<Any?>()
        val checks = rawChecks.take(MAX_CHECKS).mapNotNull { item ->
            val entry = item as? Map<*, *> ?: return@mapNotNull null
            val name = (entry["name"] as? String)?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            AnurSelftestCheck(name, state(entry["state"]), (entry["note"] as? String)?.take(MAX_NOTE))
        }
        val ok = (map["ok"] as? Boolean) ?: checks.none { it.state == AnurCheckState.FAIL || it.state == AnurCheckState.DEGRADED }
        return AnurSelftestReport(ok = ok && !timedOut, checks = checks, atMs = atMs, timedOut = timedOut, error = error)
    }

    private fun state(raw: Any?): AnurCheckState = when ((raw as? String)?.trim()?.lowercase()) {
        "ok", "pass", "passed" -> AnurCheckState.OK
        "degraded", "partial", "warn" -> AnurCheckState.DEGRADED
        "skip", "skipped", "na", "n/a" -> AnurCheckState.SKIP
        else -> AnurCheckState.FAIL
    }
}
