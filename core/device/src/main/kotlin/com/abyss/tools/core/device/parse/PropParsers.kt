package com.abyss.tools.core.device.parse

import com.abyss.tools.core.device.model.KernelVersion
import com.abyss.tools.core.device.model.PropReadings
import com.abyss.tools.core.device.model.SelinuxState

/**
 * U5 · 设备侧解析内核（N-DPR-001 FR-003/004/005/007；纯 JVM + 夹具单测）。
 * 坏输入逐条拒绝、计数如实上报（N-PMON-001 坏行纪律）；绝不本地猜测默认值。
 */
object PropParsers {

    /** FR-004：`uname -r` / `/proc/version` 尾段 → KernelVersion；不可解析 → null（不猜）。 */
    fun parseKernelVersion(raw: String): KernelVersion? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // 常见形态 "5.15.94-g1234-ab" 或 "6.6.87"；取前三个点分段的可解析数值前缀
        val segments = trimmed.split('.')
        if (segments.size < 2) return null
        val major = segments[0].toIntOrNull() ?: return null
        val minor = segments[1].toIntOrNull() ?: return null
        // 理由：patch 段缺失 / 非数字前缀即整体不可解析 → null（fail-closed 拒绝，
        // 绝不猜默认补丁号；FR-004「无特权通道时 null，不猜」同款纪律）
        // 理由：patch 段超长数字串用 toInt() 会抛 NumberFormatException 并让整个探测收敛为失败——按不可解析处理（P9 独立审查第 11 项）
        val patch = segments.getOrNull(2)?.takeWhile { it.isDigit() }?.takeIf { it.isNotEmpty() }?.toIntOrNull() ?: return null
        if (major < 0 || minor < 0 || patch < 0) return null
        return KernelVersion(major, minor, patch, trimmed)
    }

    /** FR-002：安全补丁级 YYYY-MM-DD；形态坏 → null（不猜）。 */
    fun parseSecurityPatch(raw: String): String? {
        val t = raw.trim()
        return if (DATE_RE.matches(t)) t else null
    }

    /** FR-003：getenforce 输出；不可识别 → UNKNOWN（本规格只读不改）。 */
    fun parseSelinux(raw: String): SelinuxState = when (raw.trim().lowercase()) {
        "enforcing" -> SelinuxState.ENFORCING
        "permissive" -> SelinuxState.PERMISSIVE
        "disabled" -> SelinuxState.DISABLED
        else -> SelinuxState.UNKNOWN
    }

    /**
     * FR-005（P1 裁决 P2A-D-6(b) / P2A-D-9）：verifiedbootstate 与 flash.locked 交叉。
     * 取值域 {true, null}——green 单独成立 → true；green ∧ flash.locked=0（矛盾）→ null；
     * 其余（非 green / 全缺 / 其他矛盾）→ null。任何输入不产出 false。
     * B-2：实参契约由 B-005 用例驱动定稿——(verifiedbootstate, flash.locked)。
     */
    fun parseVerifiedBootState(verifiedBootState: String?, flashLocked: String?): Boolean? {
        if (verifiedBootState?.trim() != "green") return null
        return when (flashLocked?.trim()) {
            null, "1" -> true
            "0" -> null // green ∧ 未锁：矛盾组合，不可判（fail-closed）
            else -> null
        }
    }

    /**
     * FR-007（P2 裁决）：getprop 输出解析。行形态 `[key]: [value]`。
     * 重复键：同值首见 + 计数；异值不可判（进 conflictingKeys）+ 计数；绝不静默覆盖。
     */
    fun parseGetpropOutput(raw: String): PropReadings {
        val values = LinkedHashMap<String, String>()
        val seen = HashMap<String, String>()
        val conflicts = LinkedHashSet<String>()
        var skipped = 0
        var duplicates = 0
        // 空输入零坏行；末尾换行产生的空尾段不计（中间空行仍如实计数）
        val lines = if (raw.isEmpty()) emptyList() else raw.lines().let {
            if (it.size > 1 && it.last().isEmpty()) it.dropLast(1) else it
        }
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                skipped++
                continue
            }
            val m = GETPROP_LINE_RE.matchEntire(trimmed) ?: run { skipped++; continue }
            val key = m.groupValues[1]
            val value = m.groupValues[2]
            val first = seen[key]
            if (first == null) {
                seen[key] = value
                values[key] = value
            } else if (first == value) {
                duplicates++ // 同值重复：首见值生效，如实计数
            } else {
                duplicates++ // 异值冲突：该键不可判，绝不静默覆盖
                conflicts.add(key)
                values.remove(key)
            }
        }
        return PropReadings(values, skipped, duplicates, conflicts)
    }

    private val DATE_RE = Regex("""\d{4}-\d{2}-\d{2}""")
    private val GETPROP_LINE_RE = Regex("""\[([^\]]+)\]: \[(.*)\]""")
}
