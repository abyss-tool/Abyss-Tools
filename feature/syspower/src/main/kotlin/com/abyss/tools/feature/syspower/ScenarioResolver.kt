package com.abyss.tools.feature.syspower

/**
 * 场景引擎 v2 合并器（N-SCN-002 FR-009 / AC-008）：把「全局档 × 单应用覆写」
 * 压成一份可逐字段执行的目标清单。**纯函数**——不接收网关、不读文件、不发
 * 命令；预览与执行共用同一份 [ScenarioMergeResult]（命令串只在
 * [ScenarioCommandsV2] 生成一次）。
 *
 * 覆盖与还原模型（spec §3.3）：
 *  - 全局档一次下发长期生效；
 *  - 单应用条目里的 `GLOBAL_OVERRIDABLE` 字段（刷新率 / 分辨率 / 屏幕密度）
 *    是**会话式覆写**：前台切到该应用时改写系统全局键，离开时还原到全局档；
 *    因此这些目标强制 `needsGuard=true` 并追加 FOREGROUND_CHANGE / GUARD_LOST；
 *  - `PER_APP_NATIVE` 字段按包持续生效，不做还原。
 */

enum class ScenarioOrigin {
    GLOBAL,
    PER_APP,
}

enum class ScenarioCapability {
    SUPPORTED,
    UNSUPPORTED,

    /** 未探测 / 读不到：保守按不支持处理。 */
    UNKNOWN,
}

/** 一个可下发字段：目标值 + 命令 + 读回 + 诚实标注（预览行即此结构）。 */
data class ScenarioTargetField(
    val field: ScenarioFieldV2,
    val origin: ScenarioOrigin,
    /** `PER_APP_NATIVE` 字段的目标包；全局字段为 null。 */
    val pkg: String?,
    /** 稳定目标 token（命令生成 / 读回判定 / 撤销共用）。 */
    val targetToken: String,
    val targetLabel: String,
    val command: String,
    val verifyCommands: List<String>,
    val honestLabel: String,
    val invalidatedBy: Set<String>,
    val needsGuard: Boolean,
)

/** 结构性不可执行行（与设备无关的原因，如取不到应用 UID）。 */
data class ScenarioBlockedRow(
    val field: ScenarioFieldV2,
    val reason: String,
)

/** 仅档案字段（有目标无消费方，UI 必须显式标出，不计入成功）。 */
data class ScenarioProfileOnlyRow(
    val field: ScenarioFieldV2,
    val note: String,
)

data class ScenarioMergeResult(
    val profileId: String,
    /** 本次合并针对的应用（null = 仅全局档）。 */
    val pkg: String?,
    val fields: List<ScenarioTargetField>,
    val blocked: List<ScenarioBlockedRow>,
    val profileOnly: List<ScenarioProfileOnlyRow>,
    val needsGuard: Boolean,
    val invalidatedBy: Set<String>,
) {
    /** 会话覆写字段：来自单应用条目的全局键，离开应用时须还原。 */
    fun sessionOverrideFields(): List<ScenarioFieldV2> =
        fields.filter { it.origin == ScenarioOrigin.PER_APP && it.field.scope == ScenarioScope.GLOBAL_OVERRIDABLE }
            .map { it.field }

    /** 是否含会话覆写（含被结构性阻断的字段时按保守口径也算）。 */
    fun hasSessionOverride(): Boolean =
        fields.any { it.origin == ScenarioOrigin.PER_APP && it.field.scope == ScenarioScope.GLOBAL_OVERRIDABLE }
}

object ScenarioResolver {

    /**
     * 全局档 × 单应用条目 → 目标字段清单。
     *  - [entry] 为 null 或 `inherit=true` → 只展开全局档；
     *  - [uidOf] 取不到 UID 时后台流量策略进 [ScenarioMergeResult.blocked]；
     *  - [capability] 未通过的字段同样进 blocked（引擎把它判成 Blocked，不静默丢弃）。
     */
    fun merge(
        global: ScenarioProfileV2,
        entry: ScenarioPerAppV2? = null,
        uidOf: (String) -> Int? = { null },
        capability: (ScenarioFieldV2) -> ScenarioCapability = { ScenarioCapability.SUPPORTED },
    ): ScenarioMergeResult {
        val fields = mutableListOf<ScenarioTargetField>()
        val blocked = mutableListOf<ScenarioBlockedRow>()
        val profileOnly = mutableListOf<ScenarioProfileOnlyRow>()
        val pkg = entry?.pkg?.takeIf { !entry.inherit }
        val origin = if (pkg != null) ScenarioOrigin.PER_APP else ScenarioOrigin.GLOBAL
        val sessionOverride = pkg != null
        val invalidated = global.effectScope.invalidatedBy.toSet()
        val uid = pkg?.let(uidOf)

        fun add(
            field: ScenarioFieldV2,
            token: String,
            label: String,
            fieldPkg: String? = null,
            fieldUid: Int? = null,
            command: () -> String,
        ) {
            val cap = capability(field)
            if (cap != ScenarioCapability.SUPPORTED) {
                blocked += ScenarioBlockedRow(field, capabilityReason(field, cap))
                return
            }
            val session = sessionOverride && field.scope == ScenarioScope.GLOBAL_OVERRIDABLE
            fields += ScenarioTargetField(
                field = field,
                origin = origin,
                pkg = fieldPkg,
                targetToken = token,
                targetLabel = label,
                command = command(),
                verifyCommands = ScenarioCommandsV2.verifyCommands(field, fieldPkg, fieldUid),
                honestLabel = honestLabel(field, session),
                invalidatedBy = if (session) invalidated + setOf("FOREGROUND_CHANGE", "GUARD_LOST") else invalidated,
                needsGuard = global.effectScope.needsGuard || session,
            )
        }

        if (origin == ScenarioOrigin.GLOBAL) {
            val expansion = ScenarioPresetsV2.expand(global.quality.preset)
            val refresh = expansion?.refreshRate ?: global.display.refreshRate
            refresh?.let { rate ->
                val token = ScenarioCommandsV2.refreshTarget(rate)
                add(ScenarioFieldV2.REFRESH_RATE, token, ScenarioLabelsV2.refresh(rate)) {
                    ScenarioCommandsV2.setRefreshRate(token)
                }
            }
            val resolution = expansion?.resolution ?: global.display.resolution
            resolution?.let { target ->
                add(ScenarioFieldV2.RESOLUTION, target, ScenarioLabelsV2.resolution(target)) {
                    ScenarioCommandsV2.setResolution(target)
                }
            }
            global.display.density?.let { density ->
                add(ScenarioFieldV2.DENSITY, density.toString(), ScenarioLabelsV2.density(density)) {
                    DisplayCommands.setDensity(density)
                }
            }
            val animation = expansion?.animationScale ?: global.display.animationScale
            animation?.let { scale ->
                val token = ScenarioCommandsV2.animationTarget(scale)
                add(ScenarioFieldV2.ANIMATION_SCALE, token, ScenarioLabelsV2.animation(token)) {
                    ScenarioCommandsV2.setAnimationScale(token)
                }
            }
            global.display.brightness?.let { brightness ->
                val token = ScenarioCommandsV2.brightnessTarget(brightness)
                add(ScenarioFieldV2.BRIGHTNESS, token, ScenarioLabelsV2.brightness(brightness)) {
                    ScenarioCommandsV2.setBrightness(token)
                }
            }
            global.memory.cacheProcesses?.let { cache ->
                add(ScenarioFieldV2.CACHE_PROCESSES, cache, ScenarioLabelsV2.cache(cache)) {
                    ScenarioCommandsV2.setCacheProcesses(cache)
                }
            }
            if (global.overlay.enabled) {
                profileOnly += ScenarioProfileOnlyRow(
                    ScenarioFieldV2.OVERLAY,
                    "浮层效果仅写入档位档案，无服务启动（不新增前台服务红线）",
                )
            }
        } else {
            val app = requireNotNull(entry)
            val appPkg = requireNotNull(pkg)
            app.display.refreshRate?.let { rate ->
                val token = ScenarioCommandsV2.refreshTarget(rate)
                add(ScenarioFieldV2.REFRESH_RATE, token, ScenarioLabelsV2.refresh(rate)) {
                    ScenarioCommandsV2.setRefreshRate(token)
                }
            }
            app.display.resolution?.let { target ->
                add(ScenarioFieldV2.RESOLUTION, target, ScenarioLabelsV2.resolution(target)) {
                    ScenarioCommandsV2.setResolution(target)
                }
            }
            app.display.density?.let { density ->
                add(ScenarioFieldV2.DENSITY, density.toString(), ScenarioLabelsV2.density(density)) {
                    DisplayCommands.setDensity(density)
                }
            }
            app.quality.gameMode?.takeIf { it != ScenarioContractV2.GAME_MODE_UNCHANGED }?.let { mode ->
                add(ScenarioFieldV2.GAME_MODE, mode, ScenarioLabelsV2.gameMode(mode), command = { ScenarioCommandsV2.setGameMode(appPkg, mode) }, fieldPkg = appPkg)
            }
            app.scheduler.background.appOps?.let { mode ->
                add(ScenarioFieldV2.BACKGROUND_APP_OPS, mode, ScenarioLabelsV2.appOps(mode), command = { ScenarioCommandsV2.setAppOps(appPkg, mode) }, fieldPkg = appPkg)
            }
            app.scheduler.background.netPolicy?.let { policy ->
                if (uid == null) {
                    blocked += ScenarioBlockedRow(ScenarioFieldV2.BACKGROUND_NET_POLICY, "取不到应用 UID，后台流量策略无法下发")
                } else {
                    add(
                        ScenarioFieldV2.BACKGROUND_NET_POLICY,
                        policy,
                        ScenarioLabelsV2.netPolicy(policy),
                        command = { ScenarioCommandsV2.setNetPolicy(uid, policy) },
                        fieldPkg = appPkg,
                        fieldUid = uid,
                    )
                }
            }
            app.scheduler.background.dozeWhitelist?.takeIf { it != "default" }?.let { target ->
                add(ScenarioFieldV2.BACKGROUND_DOZE, target, ScenarioLabelsV2.doze(target), command = { ScenarioCommandsV2.setDozeWhitelist(appPkg, target) }, fieldPkg = appPkg)
            }
            app.memory.residency?.let { residency ->
                add(ScenarioFieldV2.RESIDENCY, residency, ScenarioLabelsV2.residency(residency), command = { ScenarioCommandsV2.setResidency(appPkg, residency) }, fieldPkg = appPkg)
            }
            if (app.memory.reclaim == true) {
                add(ScenarioFieldV2.RECLAIM, ScenarioCommandsV2.RECLAIM_TARGET, ScenarioLabelsV2.reclaim(), command = { ScenarioCommandsV2.forceStop(appPkg) }, fieldPkg = appPkg)
            }
        }

        return ScenarioMergeResult(
            profileId = global.id,
            pkg = pkg,
            fields = fields,
            blocked = blocked,
            profileOnly = profileOnly,
            needsGuard = global.effectScope.needsGuard || fields.any { it.needsGuard },
            invalidatedBy = invalidated,
        )
    }

    private fun capabilityReason(field: ScenarioFieldV2, cap: ScenarioCapability): String = when (field) {
        ScenarioFieldV2.GAME_MODE -> "该设备无 GameManager 通道（cmd game 探测未通过）"
        else -> if (cap == ScenarioCapability.UNKNOWN) "能力未探测，保守按不可用处理" else "能力探测未通过，该字段不可用"
    }

    private fun honestLabel(field: ScenarioFieldV2, session: Boolean): String {
        val base = when (field) {
            ScenarioFieldV2.REFRESH_RATE -> "settings 官方键，重启保持，ROM 可能回写，读回是设置真值而非实际渲染帧率"
            ScenarioFieldV2.RESOLUTION -> "wm size 显示驱动层覆写，重启失效需重下，极端值可能破坏布局"
            ScenarioFieldV2.DENSITY -> "wm density 覆写，撤销可还原"
            ScenarioFieldV2.ANIMATION_SCALE -> "settings 三表同步写入，重启保持，ROM 可能回写"
            ScenarioFieldV2.BRIGHTNESS -> "settings 官方键，手动档会同时关闭自动亮度"
            ScenarioFieldV2.CACHE_PROCESSES -> "device_config 键，Google 同步可能回写，delete 回系统默认，不承诺精确内存分配"
            ScenarioFieldV2.GAME_MODE -> "cmd game 官方通道（Android 12+），只切换游戏模式档位，不改动纹理或 GPU"
            ScenarioFieldV2.BACKGROUND_APP_OPS -> "只决定能不能在后台运行，无速率与优先级语义"
            ScenarioFieldV2.BACKGROUND_NET_POLICY -> "只决定能不能在后台联网，无速率与优先级语义"
            ScenarioFieldV2.BACKGROUND_DOZE -> "Doze 白名单只豁免深睡期联网与同步，系统内置条目移除会被拒绝"
            ScenarioFieldV2.RESIDENCY -> "am 待机桶单次显式设置，系统会按使用习惯自行迁移，不构成长效保活，不承诺精确内存分配"
            ScenarioFieldV2.RECLAIM -> "一次性 am force-stop，系统应用拒绝收编，进程被重新拉起则如实报已回滚"
            ScenarioFieldV2.PRESET, ScenarioFieldV2.OVERLAY -> ""
        }
        return if (session) {
            "系统全局键，切换应用时改写，退出还原到全局档，需要前台感知守护"
        } else {
            base
        }
    }
}

/** 目标值人话（预览行与报告卡共用）。 */
object ScenarioLabelsV2 {

    fun refresh(rate: ScenarioRefreshRateV2): String = when (rate.mode) {
        ScenarioRefreshRateV2.MODE_AUTO -> "自适应（回系统默认）"
        ScenarioRefreshRateV2.MODE_FIXED -> "${rate.peakHz}Hz 固定"
        ScenarioRefreshRateV2.MODE_RANGE -> "${rate.minHz}-${rate.peakHz}Hz 区间"
        else -> rate.mode
    }

    fun resolution(token: String): String =
        if (token == ScenarioContractV2.RESOLUTION_RESET) "物理分辨率（清除覆写）" else token

    fun density(dpi: Int): String = "${dpi}dpi"

    fun animation(token: String): String = "${token}x"

    fun brightness(brightness: ScenarioBrightness): String = when (brightness) {
        ScenarioBrightness.Auto -> "自动亮度"
        is ScenarioBrightness.Manual -> "手动亮度 ${brightness.value}"
    }

    fun cache(token: String): String = if (token == "default") "系统默认" else "$token 个"

    fun gameMode(mode: String): String = when (mode) {
        "standard" -> "标准"
        "performance" -> "性能"
        "battery" -> "省电"
        "custom" -> "自定义"
        ScenarioContractV2.GAME_MODE_UNCHANGED -> "不变"
        else -> mode
    }

    fun appOps(mode: String): String = when (mode) {
        "allow" -> "允许后台运行"
        "ignore" -> "禁止后台运行"
        "default" -> "回默认（清除设置）"
        else -> mode
    }

    fun netPolicy(policy: String): String = when (policy) {
        ScenarioCommandsV2.NET_POLICY_DEFAULT -> "默认（清除策略）"
        ScenarioCommandsV2.NET_POLICY_REJECT -> "拒绝后台流量"
        else -> policy
    }

    fun doze(target: String): String = when (target) {
        "add" -> "加入白名单"
        "remove" -> "移出白名单"
        else -> target
    }

    fun residency(value: String): String = when (value) {
        "active" -> "活跃"
        "working_set" -> "工作集"
        "frequent" -> "常用"
        "rare" -> "极少"
        "restricted" -> "受限"
        "never" -> "从不"
        else -> value
    }

    fun reclaim(): String = "强制停止一次"

    /** 档位摘要行（列表 / 详情页标题下的一行��览）。 */
    fun summary(profile: ScenarioProfileV2): String {
        val parts = mutableListOf<String>()
        val expansion = ScenarioPresetsV2.expand(profile.quality.preset)
        val refresh = expansion?.refreshRate ?: profile.display.refreshRate
        refresh?.let { parts += "刷新 ${refresh(it)}" }
        profile.quality.preset?.let { parts += "组合档 $it" }
        profile.display.density?.let { parts += density(it) }
        profile.memory.cacheProcesses?.let { parts += "缓存进程 ${cache(it)}" }
        if (profile.perApp.isNotEmpty()) parts += "单应用 ${profile.perApp.size} 项"
        return if (parts.isEmpty()) "全部不触碰（空档）" else parts.joinToString(" · ")
    }

    /** 单应用条目自定义了几个字段（列表行「已自定义 N 项」口径）。 */
    fun customizedCount(entry: ScenarioPerAppV2): Int {
        if (entry.inherit) return 0
        var count = 0
        entry.display.refreshRate?.let { count++ }
        entry.display.resolution?.let { count++ }
        entry.display.density?.let { count++ }
        entry.quality.gameMode?.takeIf { it != ScenarioContractV2.GAME_MODE_UNCHANGED }?.let { count++ }
        entry.scheduler.background.appOps?.let { count++ }
        entry.scheduler.background.netPolicy?.let { count++ }
        entry.scheduler.background.dozeWhitelist?.takeIf { it != "default" }?.let { count++ }
        entry.memory.residency?.let { count++ }
        if (entry.memory.reclaim == true) count++
        return count
    }
}
