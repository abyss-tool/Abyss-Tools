package com.abyss.tools.feature.battery

import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.ShizukuCommands
import com.abyss.tools.core.shell.execFailureReason
import com.abyss.tools.core.shell.lastNonBlankLine
import java.util.Locale

/**
 * 性能优化：真实、可还原、状态取自设备的开关。
 *
 * 每个开关都走同一条流程：**先读设备现状 → 下发命令并核对退出码 → 再读一次确认生效**。
 * 确认不通过就恢复原值并如实报告 —— 绝不把「命令退出码为 0」当成已经生效。
 * 每一步的真实输出都随结果带回，界面与执行输出小窗都会显示。
 *
 * 为什么是这几项：
 *  - 后台限制（`appops RUN_IN_BACKGROUND`）：系统「限制后台」同一机制，让目标应用
 *    不再在后台跑任务与唤醒设备，是这里最直接、可还原的一项；
 *  - 待机极少（`am set-standby-bucket rare`）：把应用钉到最少运行的分档；系统之后
 *    会按使用情况重新归档，所以它是阶段性的；
 *  - 动画加速（三项动画时长缩放）：系统真实生效的设置，关闭时恢复为 1.0；
 *  - 释放后台内存（`am kill-all`）：一次性动作，系统只会回收可安全结束的后台进程，
 *    执行前后对比可用内存。
 */

/** 后台运行模式（`appops get <包名> RUN_IN_BACKGROUND` 的读回）。 */
enum class BackgroundMode(val cli: String) {
    ALLOW("allow"),
    FOREGROUND("foreground"),
    IGNORE("ignore"),
    DEFAULT("default"),
    ;

    /** 是否已被限制后台运行。 */
    val restricted: Boolean get() = this == IGNORE || this == FOREGROUND
}

/** 一次开关操作的结果：是否生效、一句话结论，以及每条命令的真实输出。 */
data class TuneOutcome(val ok: Boolean, val summary: String, val output: List<String>)

/** 一个应用在性能优化里的现状（全部来自设备读回；null = 读不到，不猜）。 */
data class AppPerfState(
    val background: BackgroundMode?,
    val bucket: StandbyBucket?,
) {
    val backgroundRestricted: Boolean? get() = background?.restricted
}

/** 三项动画时长缩放的现状。 */
data class AnimationState(val scales: Map<String, Float?>) {
    /** 三项都不大于 [PerfTuneCommands.FAST_SCALE] 才算已加速；任何一项读不到就不下结论。 */
    val fast: Boolean?
        get() {
            val values = PerfTuneCommands.ANIMATION_KEYS.map { key -> scales[key] ?: return null }
            return values.all { it <= PerfTuneCommands.FAST_SCALE }
        }
}

/** 命令与读回解析（纯函数）。 */
object PerfTuneCommands {
    const val FAST_SCALE: Float = 0.5f
    const val DEFAULT_SCALE: Float = 1.0f
    const val KILL_BACKGROUND: String = "am kill-all"

    val ANIMATION_KEYS: List<String> = listOf(
        "window_animation_scale",
        "transition_animation_scale",
        "animator_duration_scale",
    )

    fun backgroundGet(pkg: String): String = "appops get " + token(pkg) + " RUN_IN_BACKGROUND"

    fun backgroundSet(pkg: String, mode: BackgroundMode): String =
        "appops set " + token(pkg) + " RUN_IN_BACKGROUND " + mode.cli

    fun animationGet(key: String): String = "settings get global " + animationKey(key)

    fun animationSet(key: String, scale: Float): String =
        "settings put global " + animationKey(key) + " " + scaleText(scale)

    /**
     * `appops get` 的输出 → 模式。`No operations.` 表示从未设置（default）；
     * 报错或形态不认识返回 null（不猜）。
     */
    fun parseBackgroundMode(output: String): BackgroundMode? {
        val text = output.trim()
        if (text.isEmpty()) return null
        if (text.contains("No operations", ignoreCase = true)) return BackgroundMode.DEFAULT
        val match = Regex("""(?i)RUN_IN_BACKGROUND\s*:\s*([a-z]+)""").find(text) ?: return null
        return BackgroundMode.entries.firstOrNull { it.cli.equals(match.groupValues[1], ignoreCase = true) }
    }

    /** `settings get global <key>` 的输出 → 数值；`null`（未设置）或读不懂返回 null。 */
    fun parseScale(output: String): Float? = output.trim().toFloatOrNull()

    fun scaleText(scale: Float): String = String.format(Locale.US, "%.1f", scale)

    fun gib(kilobytes: Long): String = String.format(Locale.US, "%.1f GB", kilobytes / 1048576.0)

    private fun token(pkg: String): String {
        val trimmed = pkg.trim()
        require(trimmed.isNotEmpty()) { "包名不能为空" }
        require(!trimmed.startsWith("-")) { "包名不能以 - 开头（选项形态）" }
        return ShizukuCommands.requireSafeToken(trimmed, "包名")
    }

    private fun animationKey(key: String): String {
        require(key in ANIMATION_KEYS) { "不支持的动画设置项：$key" }
        return key
    }
}

/**
 * 性能优化引擎（纯 Kotlin，可用假网关单测）。
 * 每个公开方法对应界面上的一个开关或按钮。
 */
internal class PerfTuneEngine(private val gateway: ShellGateway) {

    /** 开启「待机极少」之前应用所在的分档，关闭时据此恢复。 */
    private val bucketBefore = mutableMapOf<String, StandbyBucket>()

    /** 读取一个应用的现状。 */
    suspend fun probeApp(pkg: String): AppPerfState {
        val log = mutableListOf<String>()
        // 通道不可用就不再往下发命令
        val backgroundResult = exec(PerfTuneCommands.backgroundGet(pkg), log)
            ?: return AppPerfState(background = null, bucket = null)
        val background = PerfTuneCommands.parseBackgroundMode(backgroundResult.stdout)
        val bucket = exec(StandbyBucketCommands.get(pkg), log)
            ?.takeIf { it.isSuccess }
            ?.let { StandbyBucketCommands.parse(it.stdout) }
        return AppPerfState(background = background, bucket = bucket)
    }

    /** 后台限制开关。 */
    suspend fun restrictBackground(pkg: String, restrict: Boolean): TuneOutcome {
        val log = mutableListOf<String>()
        val beforeResult = exec(PerfTuneCommands.backgroundGet(pkg), log) ?: return channelFailure(log)
        val before = PerfTuneCommands.parseBackgroundMode(beforeResult.stdout)
        val target = if (restrict) BackgroundMode.IGNORE else BackgroundMode.ALLOW
        val applied = exec(PerfTuneCommands.backgroundSet(pkg, target), log) ?: return channelFailure(log)
        if (!applied.isSuccess) return commandFailure(applied, log)

        val afterResult = exec(PerfTuneCommands.backgroundGet(pkg), log)
        if (afterResult == null) return unconfirmed(log)
        val after = PerfTuneCommands.parseBackgroundMode(afterResult.stdout)
        if (after?.restricted == restrict) {
            return TuneOutcome(true, if (restrict) "后台限制已开启" else "后台限制已关闭", log)
        }
        // 读回与目标不一致：恢复原模式（原本从未设置过就恢复为默认），恢复得怎么样也如实说
        val restoreTo = before?.takeIf { it != BackgroundMode.IGNORE } ?: BackgroundMode.ALLOW
        val readback = if (after == null) "读回失败" else "读回为 ${after.cli}"
        val restoreNote = restoreNote(exec(PerfTuneCommands.backgroundSet(pkg, restoreTo), log), restoreTo.cli)
        return TuneOutcome(false, "没有生效（$readback）$restoreNote", log)
    }

    /** 待机极少开关。 */
    suspend fun pinRare(pkg: String, rare: Boolean): TuneOutcome {
        val log = mutableListOf<String>()
        val beforeResult = exec(StandbyBucketCommands.get(pkg), log) ?: return channelFailure(log)
        val before = beforeResult.takeIf { it.isSuccess }?.let { StandbyBucketCommands.parse(it.stdout) }
        if (rare) {
            bucketBefore[pkg] = before ?: StandbyBucket.ACTIVE
        }
        val target = if (rare) StandbyBucket.RARE else bucketBefore.remove(pkg) ?: StandbyBucket.ACTIVE
        val applied = exec(StandbyBucketCommands.set(pkg, target), log) ?: return channelFailure(log)
        if (!applied.isSuccess) return commandFailure(applied, log)

        val afterResult = exec(StandbyBucketCommands.get(pkg), log)
        if (afterResult == null) return unconfirmed(log)
        val after = afterResult.takeIf { it.isSuccess }?.let { StandbyBucketCommands.parse(it.stdout) }
        if (after != null && after == target) {
            val summary = if (rare) "待机桶已设为极少" else "待机桶已恢复为 ${target.label}"
            return TuneOutcome(true, summary, log)
        }
        // 读回与目标不一致：知道原分档才谈得上恢复，否则只如实报告读回结果
        val readback = if (after == null) "读回失败" else "读回为 ${after.label}"
        val original = before
        val canRestore = rare && original != null && original != StandbyBucket.RARE && original != target
        if (!canRestore) return TuneOutcome(false, "没有生效（$readback）", log)
        val restoreNote = restoreNote(exec(StandbyBucketCommands.set(pkg, original), log), original.label)
        return TuneOutcome(false, "没有生效（$readback）$restoreNote", log)
    }

    /** 读取三项动画时长缩放。 */
    suspend fun probeAnimation(): AnimationState {
        val log = mutableListOf<String>()
        val scales = PerfTuneCommands.ANIMATION_KEYS.associateWith { key ->
            scaleOf(exec(PerfTuneCommands.animationGet(key), log))
        }
        return AnimationState(scales)
    }

    /** `settings get global` 的读回：未设置（输出 null）按系统默认计；读不到返回 null。 */
    private fun scaleOf(result: ShellResult?): Float? {
        if (result == null || !result.isSuccess) return null
        val text = result.stdout.trim()
        if (text == "null") return PerfTuneCommands.DEFAULT_SCALE
        return PerfTuneCommands.parseScale(text)
    }

    /** 动画加速开关：开启写入 0.5，关闭恢复为系统默认 1.0。 */
    suspend fun setAnimationFast(fast: Boolean): TuneOutcome {
        val log = mutableListOf<String>()
        val before = mutableMapOf<String, Float?>()
        PerfTuneCommands.ANIMATION_KEYS.forEach { key ->
            val result = exec(PerfTuneCommands.animationGet(key), log) ?: return channelFailure(log)
            before[key] = scaleOf(result)
        }
        val target = if (fast) PerfTuneCommands.FAST_SCALE else PerfTuneCommands.DEFAULT_SCALE
        val writes = PerfTuneCommands.ANIMATION_KEYS.map { key ->
            exec(PerfTuneCommands.animationSet(key, target), log) ?: return channelFailure(log)
        }
        (writes.firstOrNull { !it.isSuccess })?.let { return commandFailure(it, log) }

        val after = mutableMapOf<String, Float?>()
        PerfTuneCommands.ANIMATION_KEYS.forEach { key ->
            val result = exec(PerfTuneCommands.animationGet(key), log) ?: return unconfirmed(log)
            after[key] = scaleOf(result)
        }
        val effective = PerfTuneCommands.ANIMATION_KEYS.all { key -> after[key] == target }
        if (effective) {
            val summary = if (fast) "动画已加速到 0.5 倍" else "动画已恢复为 1.0 倍"
            return TuneOutcome(true, summary, log)
        }
        // 读回不一致：恢复开启前的值（读不到的项恢复默认），恢复得怎么样也如实说
        var restoreFailed = false
        PerfTuneCommands.ANIMATION_KEYS.forEach { key ->
            val result = exec(PerfTuneCommands.animationSet(key, before[key] ?: PerfTuneCommands.DEFAULT_SCALE), log)
            if (result == null || !result.isSuccess) restoreFailed = true
        }
        val summary = if (restoreFailed) {
            "没有生效，恢复原值的命令没有全部执行成功，当前值请以输出里的读回为准"
        } else {
            "没有生效，已恢复原状"
        }
        return TuneOutcome(false, summary, log)
    }

    /** 释放后台内存（一次性）：清理可安全结束的后台进程，并对比前后可用内存。 */
    suspend fun releaseMemory(): TuneOutcome {
        val log = mutableListOf<String>()
        val beforeResult = exec(BatteryDoctorCommands.meminfo(), log) ?: return channelFailure(log)
        val before = BatteryDoctorCommands.parseMeminfo(beforeResult.stdout)?.memAvailableKb
        val killed = exec(PerfTuneCommands.KILL_BACKGROUND, log) ?: return channelFailure(log)
        if (!killed.isSuccess) return commandFailure(killed, log)
        val after = exec(BatteryDoctorCommands.meminfo(), log)
            ?.let { BatteryDoctorCommands.parseMeminfo(it.stdout) }?.memAvailableKb
        val summary = if (before == null || after == null) {
            "已清理后台进程（可用内存读数不可用）"
        } else {
            val delta = after - before
            val trend = if (delta >= 0) "增加" else "减少"
            "已清理后台进程：可用内存 ${PerfTuneCommands.gib(before)} → " +
                "${PerfTuneCommands.gib(after)}（$trend ${PerfTuneCommands.gib(kotlin.math.abs(delta))}）"
        }
        return TuneOutcome(true, summary, log)
    }

    /** 执行一条命令并把真实输出记入日志；通道失败返回 null。 */
    private suspend fun exec(command: String, log: MutableList<String>): ShellResult? {
        val outcome = gateway.exec(command)
        val failure = outcome.exceptionOrNull()
        if (failure != null) {
            log += "$command\n命令没有执行：${failure.message ?: failure.javaClass.simpleName}"
            return null
        }
        val result = outcome.getOrThrow()
        log += buildString {
            append("$ ").append(command)
            val out = result.stdout.trim()
            val err = result.stderr.trim()
            if (out.isNotEmpty()) append('\n').append(out)
            if (err.isNotEmpty()) append('\n').append("[stderr] ").append(err)
        }
        return result
    }

    private fun channelFailure(log: List<String>): TuneOutcome =
        TuneOutcome(ok = false, summary = "命令没有执行：特权通道不可用，详见输出", output = log)

    /** 已经下发、但读回没有完成：当前状态未能确认，不能说生效也不能说已恢复。 */
    private fun unconfirmed(log: List<String>): TuneOutcome =
        TuneOutcome(ok = false, summary = "已下发，但读回没有完成（特权通道不可用），当前状态未能确认，详见输出", output = log)

    private fun commandFailure(result: ShellResult, log: List<String>): TuneOutcome =
        TuneOutcome(ok = false, summary = reasonOf(result), output = log)

    private fun reasonOf(result: ShellResult): String = execFailureReason(
        error = null,
        timedOut = result.timedOut,
        streamAbandoned = result.streamAbandoned,
        exitCode = result.exitCode,
        stderrTail = lastNonBlankLine(result.stderr),
    ) ?: "执行失败"

    /** 恢复原值的命令执行得怎么样，接在「没有生效（…）」后面。 */
    private fun restoreNote(result: ShellResult?, label: String): String = when {
        result == null -> "，恢复为 $label 的命令没有执行（特权通道不可用），当前状态可能仍是上面的读回值"
        !result.isSuccess -> "，恢复为 $label 的命令被系统拒绝（${reasonOf(result)}）"
        else -> "，已恢复为 $label"
    }
}
