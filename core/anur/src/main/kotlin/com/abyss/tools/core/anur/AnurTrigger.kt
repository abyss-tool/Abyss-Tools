package com.abyss.tools.core.anur

/**
 * 触发器（FROZEN，四种，不扩）。
 *
 *  - `manual`：用户手动触发，每个模块必须支持；
 *  - `interval:30m`：固定间隔，单位 s / m / h / d；
 *  - `broadcast:ACTION`：系统广播，可加 `:category`；
 *  - `boot`：宿主启动后 —— 非特权源（Shizuku 无线调试）重启后失效，声明了 boot
 *    的模块必须能降级，宿主在权限源不可用时不启动并记录原因。
 */
sealed interface AnurTrigger {
    data object Manual : AnurTrigger

    data class Interval(val periodMs: Long, val raw: String) : AnurTrigger

    data class Broadcast(val action: String, val category: String?, val raw: String) : AnurTrigger

    data object Boot : AnurTrigger
}

object AnurTriggerParser {

    /** 规范允许的最短间隔：1 分钟。宿主实际排期时再抬到 [AnurScheduling.MIN_WORK_PERIOD_MS]。 */
    const val MIN_INTERVAL_MS: Long = 60_000L

    private const val ACTION_DOT = "[A-Za-z0-9_]+"
    private val BROADCAST = Regex(
        "^broadcast:([A-Za-z](?:$ACTION_DOT)*\\.(?:$ACTION_DOT\\.)+$ACTION_DOT)(?::([A-Za-z0-9_.-]{1,64}))?$",
    )
    private val INTERVAL = Regex("^interval:(\\d{1,6})([smhd])$")

    fun parse(raw: String): AnurTrigger? {
        val text = raw.trim()
        INTERVAL.matchEntire(text)?.let { m ->
            val n = m.groupValues[1].toLong()
            val unitMs = when (m.groupValues[2]) {
                "s" -> 1_000L
                "m" -> 60_000L
                "h" -> 3_600_000L
                else -> 86_400_000L
            }
            val periodMs = n * unitMs
            return if (periodMs >= MIN_INTERVAL_MS) AnurTrigger.Interval(periodMs, text) else null
        }
        if (text == "manual") return AnurTrigger.Manual
        if (text == "boot") return AnurTrigger.Boot
        BROADCAST.matchEntire(text)?.let { m ->
            return AnurTrigger.Broadcast(m.groupValues[1], m.groupValues[2].ifEmpty { null }, text)
        }
        return null
    }

    fun describe(trigger: AnurTrigger): String = when (trigger) {
        AnurTrigger.Manual -> "手动触发"
        is AnurTrigger.Interval -> "每 ${humanPeriod(trigger.periodMs)}"
        is AnurTrigger.Broadcast -> "收到广播 ${trigger.action}" + (trigger.category?.let { "（$it）" } ?: "")
        AnurTrigger.Boot -> "宿主启动后"
    }

    fun humanPeriod(periodMs: Long): String {
        if (periodMs % 86_400_000L == 0L) return "${periodMs / 86_400_000L} 天"
        if (periodMs % 3_600_000L == 0L) return "${periodMs / 3_600_000L} 小时"
        if (periodMs % 60_000L == 0L) return "${periodMs / 60_000L} 分钟"
        return "${periodMs / 1_000L} 秒"
    }
}

/** 宿主排期策略：v1 只对 interval 触发实际排期，且下限取系统最短周期。 */
object AnurScheduling {
    /** WorkManager 周期任务的系统下限（15 分钟）；规范值低于它的被抬到这个值并写审计。 */
    const val MIN_WORK_PERIOD_MS: Long = 15 * 60_000L

    const val MAX_WORK_PERIOD_MS: Long = 24L * 60 * 60 * 1000

    fun clampPeriod(periodMs: Long): Long = periodMs.coerceIn(MIN_WORK_PERIOD_MS, MAX_WORK_PERIOD_MS)
}
