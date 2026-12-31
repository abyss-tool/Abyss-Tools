package com.abyss.tools.core.device.adjudicate

import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.compat.MatchEvidence
import com.abyss.tools.core.device.model.DeviceProfile

/**
 * U3 · 兼容性裁决内核（N-DCP-001 FR-003 / FR-004 / FR-010 + §3.6）。
 *
 * 纯函数、无 I/O、无全局状态；遍历顺序无关（禁 first/maxBy；证据按 profileId
 * 字典序仅为呈现序）。输出域不含 UNTESTED（N1——UNTESTED 由组合层 P3 产出）。
 *
 * 裁决引用纪律：注释中签批表裁决一律带 P2A- 限定前缀（命名空间方案 A+B）。
 */
object CompatAdjudicator {

    /** FR-003：裁决入口。dataSource 由调用方传入（P2-A 内核不做装配）。 */
    fun adjudicate(
        profile: DeviceProfile,
        records: List<CompatProfile>,
        dataSource: DataSource = DataSource.None,
        clockMs: () -> Long = System::currentTimeMillis,
    ): CompatVerdict = adjudicateScoped(profile, records, dataSource, clockMs())

    internal fun adjudicateScoped(
        profile: DeviceProfile,
        records: List<CompatProfile>,
        dataSource: DataSource,
        nowMs: Long,
    ): CompatVerdict {
        // 步骤 0 · 作用域划分（FR-010 / P2A-R-5a）：按 adapterId 分组；
        // 不匹配档案出局且不属于任何作用域（含 apiLevel 区间外的「不适用」）。
        val scopes = records.groupBy { it.adapterId }
        // 无任何作用域 → 无档案 → UNKNOWN（默认态）
        if (scopes.isEmpty()) {
            return unknownVerdict(emptyList(), dataSource, nowMs, "NO_PROFILE")
        }
        // 每作用域独立求值（跨作用域不比较）；此处按 P2-A 单裁决域语义：
        // 消费方（组合层 P3）按 adapterId 逐作用域调用；本入口对全部作用域
        // 各自产出后聚合为「最保守结果」——存在多作用域时，任何作用域 UNKNOWN
        // 即整体 UNKNOWN（fail-closed；单作用域调用时即该作用域 verdict）。
        val verdicts = scopes.values.map { scope -> adjudicateScope(profile, scope, dataSource, nowMs) }
        // 跨作用域不比较（FR-010）；单入口对多作用域输入取「最保守」聚合：
        // 严重度序 UNKNOWN > UNSUPPORTED > PATCHED > THEORETICAL > VERIFIED；平局按
        // matchedProfileId 字典序——确定性、遍历顺序无关（fail-closed）。
        fun rank(s: com.abyss.tools.core.device.compat.CompatibilityStatus): Int = when (s) {
            com.abyss.tools.core.device.compat.CompatibilityStatus.UNKNOWN -> 5
            com.abyss.tools.core.device.compat.CompatibilityStatus.UNSUPPORTED -> 4
            com.abyss.tools.core.device.compat.CompatibilityStatus.PATCHED -> 3
            com.abyss.tools.core.device.compat.CompatibilityStatus.THEORETICAL -> 2
            com.abyss.tools.core.device.compat.CompatibilityStatus.VERIFIED -> 1
            com.abyss.tools.core.device.compat.CompatibilityStatus.UNTESTED -> 5 // 防御性：输出域不含 UNTESTED（N1）
        }
        // 确定性来源 = 全序排序键（严重度 + profileId 字典序），非输入顺序；
        // 取 [0] 而非 first()/maxBy()（FR-010 字面纪律），排列不变性有 C-009 测试证明
        val ordered = verdicts.sortedWith(
            compareByDescending<CompatVerdict> { rank(it.status) }.thenBy { it.matchedProfileId ?: "" }
        )
        return ordered[0]
    }

    private fun adjudicateScope(
        profile: DeviceProfile,
        scope: List<CompatProfile>,
        dataSource: DataSource,
        nowMs: Long,
    ): CompatVerdict {
        val evidence = mutableListOf<MatchEvidence>()
        // 步骤 1 · 结构匹配三分类（FR-004 / N3 / N4″ / P2A-R-5b）
        val matched = mutableListOf<Pair<CompatProfile, List<MatchEvidence>>>()
        val indeterminate = mutableListOf<Pair<CompatProfile, List<String>>>()
        for (record in scope.sortedBy { it.profileId }) { // 字典序仅为呈现序，不影响结果
            when (val c = classify(profile, record)) {
                is Classification.NonMatch -> Unit // 出局（含 apiLevel 区间外「不适用」）
                is Classification.Indeterminate -> indeterminate += record to c.missingFields
                is Classification.Match -> matched += record to c.evidence
            }
        }
        // 作用域终判（S2 / P2A-R-5b）：任一不可判定候选 → 整体 UNKNOWN，终判优先于偏序选择
        if (indeterminate.isNotEmpty()) {
            val ev = buildList {
                for ((r, missing) in indeterminate) {
                    for (f in missing) add(MatchEvidence("S2_INDETERMINATE", f, "档案 ${r.profileId} 受本维约束而设备读数缺失或可信度不足"))
                }
            }
            return unknownVerdict(ev, dataSource, nowMs, "S2")
        }
        if (matched.isEmpty()) {
            return unknownVerdict(emptyList(), dataSource, nowMs, "NO_MATCH_IN_SCOPE")
        }
        // 步骤 2～4 · 逐档案合成序（§3.6）
        data class Synth(val record: CompatProfile, val status: com.abyss.tools.core.device.compat.CompatibilityStatus, val evidence: List<MatchEvidence>)
        val synthesized = matched.map { (r, ev) ->
            val status: com.abyss.tools.core.device.compat.CompatibilityStatus
            val ev2 = ev.toMutableList()
            if (r.status == com.abyss.tools.core.device.compat.CompatibilityStatus.UNSUPPORTED) {
                // 步骤 2 · 声明式排除先判（patchedAfter 对其无裁决作用，契约禁携）
                status = r.status
            } else if (r.patchedAfter != null && profile.securityPatch != null && profile.securityPatch >= r.patchedAfter) {
                // 步骤 3 · PATCHED 覆盖（N7 / P2A-D-1α-1）：evidence 双记录
                status = com.abyss.tools.core.device.compat.CompatibilityStatus.PATCHED
                ev2 += MatchEvidence("PATCHED_OVERRIDE_BASE", "securityPatch", "基准 ${r.status}（档案 ${r.profileId}）")
                ev2 += MatchEvidence("PATCHED_OVERRIDE_FACT", "patchedAfter", "设备 ${profile.securityPatch} ≥ ${r.patchedAfter}（含当日）")
            } else {
                // 步骤 4 · 声明基准
                status = r.status
            }
            Synth(r, status, ev2)
        }
        // 偏序选择（FR-010 / P2A-R-5a）：唯一最大元胜出；无唯一最大元 → UNKNOWN + 冲突证据
        val maximal = synthesized.filter { s -> synthesized.none { o -> o !== s && strictlyNarrower(o.record, s.record) } }
        return when {
            maximal.size == 1 -> {
                val m = maximal[0]
                CompatVerdict(m.status, m.record.profileId, m.evidence, dataSource, nowMs)
            }
            else -> unknownVerdict(
                maximal.map { MatchEvidence("CONFLICT_NO_UNIQUE_MAX", "profileId", it.record.profileId) },
                dataSource,
                nowMs,
                "CONFLICT",
            )
        }
    }

    private sealed interface Classification {
        data object NonMatch : Classification
        data class Indeterminate(val missingFields: List<String>) : Classification
        data class Match(val evidence: List<MatchEvidence>) : Classification
    }

    private fun classify(profile: DeviceProfile, r: CompatProfile): Classification {
        val evidence = mutableListOf<MatchEvidence>()
        val missing = mutableListOf<String>()
        // manufacturer（精确，大小写归一；档案恒在场）
        val dm = profile.manufacturer
        if (dm == null) {
            missing += "manufacturer"
        } else if (!dm.equals(r.manufacturer, ignoreCase = true)) {
            return Classification.NonMatch
        } else {
            evidence += MatchEvidence("MATCH_DIMENSION", "manufacturer", "${dm} = ${r.manufacturer}（大小写归一）")
        }
        // model ∧ fingerprintPattern（同设 AND——N3）
        if (r.model != null) {
            val dv = profile.model
            if (dv == null) missing += "model"
            else if (!dv.equals(r.model, ignoreCase = true)) return Classification.NonMatch
            else evidence += MatchEvidence("MATCH_DIMENSION", "model", "${dv} = ${r.model}")
        }
        if (r.fingerprintPattern != null) {
            val fp = profile.fingerprint
            if (fp == null) {
                missing += "fingerprint"
            } else {
                // C1（方案 i）：单字段正则、须与指纹后缀完整匹配（匹配区间以指纹末尾结束）
                val hit = Regex("(?:${r.fingerprintPattern})$").find(fp)
                if (hit == null) return Classification.NonMatch
                evidence += MatchEvidence("MATCH_DIMENSION", "fingerprintPattern", "后缀完整命中：…${fp.substring(maxOf(0, fp.length - 48))}")
            }
        }
        // apiLevel 区间（设备侧恒可读；区间外 = 不适用 → 出局，非 UNSUPPORTED）
        if (r.apiLevelMin != null && profile.apiLevel < r.apiLevelMin) return Classification.NonMatch
        if (r.apiLevelMax != null && profile.apiLevel > r.apiLevelMax) return Classification.NonMatch
        if (r.apiLevelMin != null || r.apiLevelMax != null) {
            evidence += MatchEvidence("MATCH_DIMENSION", "apiLevel", "${profile.apiLevel} ∈ [${r.apiLevelMin ?: "−∞"}, ${r.apiLevelMax ?: "+∞"}]")
        }
        // kernelBuild（C3′ / P2A-R-5c）
        if (r.kernelBuild != null) {
            val kv = profile.kernelVersion
            if (kv == null) {
                missing += "kernelVersion"
            } else {
                if (!kernelBuildMatches(r.kernelBuild, kv)) return Classification.NonMatch
                evidence += MatchEvidence("MATCH_DIMENSION", "kernelBuild", "${r.kernelBuild} ↔ ${kv.raw}（数值段前缀 / 完整串精确相等）")
            }
        }
        // securityPatch / patchedAfter（仅影响 PATCHED 判定；在场 ∧ 设备缺失 → 不可判定）
        if (r.patchedAfter != null && profile.securityPatch == null) missing += "securityPatch"
        // ── v2 维度（DC-027 0.5；P10-D6 fail-closed）：档案受约束而设备侧读数缺失或可信度 < MEDIUM
        // → 不可判定（作用域 UNKNOWN），绝不按通配放行——否则「骁龙变体 VERIFIED」会命中低可信 SoC 读数的设备
        // SoC / GPU 家族：设备值投影为枚举名；Android 版本：按档案给定的段数做前缀比较（"14" 命中 "14.1.2"，"14.1" 命中 "14.1.2"）
        for ((field, recordValue, reading) in v2Dimensions(r, profile)) {
            val value = reading.value
            val trusted = (reading.confidence == com.abyss.tools.core.device.identification.Confidence.MEDIUM || reading.confidence == com.abyss.tools.core.device.identification.Confidence.HIGH) &&
                (value !is Enum<*> || value.name != "UNKNOWN") // 枚举 UNKNOWN 值视同未知（与档案识别键口径一致）
            val projected = if (value != null && trusted) projectV2(field, recordValue, value) else null
            if (projected == null) {
                missing += field
                continue
            }
            if (projected != recordValue) return Classification.NonMatch
            evidence += MatchEvidence("MATCH_DIMENSION", field, "$projected = $recordValue")
        }
        return if (missing.isEmpty()) Classification.Match(evidence) else Classification.Indeterminate(missing)
    }

    /** v2 维度三元组（字段名 / 档案值 / 设备读数 / 投影函数）；未约束的维度不出现。 */
    private fun v2Dimensions(r: CompatProfile, profile: DeviceProfile): List<Triple<String, String, com.abyss.tools.core.device.identification.FieldReading<*>>> =
        listOfNotNull(
            r.socFamily?.let { Triple("socFamily", it, profile.identity.soc.family) },
            r.gpuFamily?.let { Triple("gpuFamily", it, profile.identity.gpu.family) },
            r.androidRelease?.let { Triple("androidRelease", it, profile.identity.androidBuild.release) },
        )

    /**
     * 设备值投影到档案取值空间：枚举 → 枚举名；Android 版本 → 按档案给出的段数取前缀
     * （"14" 命中 "14.1.2"，"14.1" 命中 "14.1.2"；设备段数不足 → null = 不可比）。段解析手写
     * 逐字符扫描：Android 版本号不是 SemVer（允许两段），不适用 core:common 的 SemVer。
     */
    private fun projectV2(field: String, recordValue: String, value: Any?): String? = when (field) {
        "androidRelease" -> {
            val device = releasePrefixSegments(value?.toString()?.trim().orEmpty(), recordValue.count { it == '.' } + 1)
            if (device == null || device.isEmpty()) null else device.joinToString(".")
        }
        else -> (value as? Enum<*>)?.name
    }

    /** 取版本串前 [count] 段（段 = 两个 `.` 之间的数字串）；任一段缺失 / 非数字 → null。 */
    private fun releasePrefixSegments(release: String, count: Int): List<String>? {
        val segments = mutableListOf<String>()
        var start = 0
        while (segments.size < count) {
            val end = release.indexOf('.', start)
            val segment = if (end < 0) release.substring(start) else release.substring(start, end)
            if (segment.isEmpty() || segment.any { !it.isDigit() }) return null
            segments += segment
            if (end < 0) break
            start = end + 1
        }
        return if (segments.size == count) segments else null
    }

    /** C3′：数值形态按数值段逐段前缀（6.6 ↔ 6.6.87 ✓；6.6.8 ↔ 6.6.87 ✗）；完整串与 raw 精确相等；跨形态 v1 不可比（不命中）。 */
    internal fun kernelBuildMatches(kb: String, kv: com.abyss.tools.core.device.model.KernelVersion): Boolean {
        val seg = kb.split('.').mapNotNull { it.toIntOrNull() }
        return if (kb.all { it.isDigit() || it == '.' }) {
            when (seg.size) {
                2 -> seg[0] == kv.major && seg[1] == kv.minor
                3 -> seg[0] == kv.major && seg[1] == kv.minor && seg[2] == kv.patch
                else -> false
            }
        } else {
            kb == kv.raw
        }
    }

    /**
     * FR-010 偏序：P ⊐ Q ⟺ 维度覆盖 ⊇ ∧ 共同维度区域不宽 ∧ 至少一处严格。
     * 可比维度：apiLevel 区间整数包含（null 端点 = 无界）、kernelBuild 数值段精度前缀；
     * patchedAfter / model / fingerprintPattern 值不可比（仅在场性——双方在场即阻断严格序）；
     * manufacturer 恒在场不参与。
     */
    internal fun strictlyNarrower(p: CompatProfile, q: CompatProfile): Boolean {
        val dims = listOf("model", "fingerprintPattern", "apiLevel", "kernelBuild", "patchedAfter", "socFamily", "gpuFamily", "androidRelease")
        fun present(r: CompatProfile, d: String): Boolean = when (d) {
            "model" -> r.model != null
            "fingerprintPattern" -> r.fingerprintPattern != null
            "apiLevel" -> r.apiLevelMin != null || r.apiLevelMax != null
            "kernelBuild" -> r.kernelBuild != null
            "socFamily" -> r.socFamily != null
            "gpuFamily" -> r.gpuFamily != null
            "androidRelease" -> r.androidRelease != null
            else -> r.patchedAfter != null
        }
        fun value(r: CompatProfile, d: String): String? = when (d) {
            "socFamily" -> r.socFamily
            "gpuFamily" -> r.gpuFamily
            "androidRelease" -> r.androidRelease
            else -> null
        }
        // (1) 维度覆盖：P 覆盖 ⊇ Q 覆盖
        if (dims.any { present(q, it) && !present(p, it) }) return false
        var strict = false
        for (d in dims) {
            val pp = present(p, d)
            val qp = present(q, d)
            if (pp && !qp) { strict = true; continue }
            if (pp && qp) {
                when (d) {
                    "apiLevel" -> {
                        val pMin = p.apiLevelMin ?: Int.MIN_VALUE
                        val pMax = p.apiLevelMax ?: Int.MAX_VALUE
                        val qMin = q.apiLevelMin ?: Int.MIN_VALUE
                        val qMax = q.apiLevelMax ?: Int.MAX_VALUE
                        if (!(pMin >= qMin && pMax <= qMax)) return false // P 区域不得更宽
                        if (pMin > qMin || pMax < qMax) strict = true
                    }
                    "kernelBuild" -> {
                        // present() 已保证非空；局部 val 复检避免 !! 断言（D1-13）
                        val pkb = p.kernelBuild ?: return false
                        val qkb = q.kernelBuild ?: return false
                        val pn = pkb.all { it.isDigit() || it == '.' }
                        val qn = qkb.all { it.isDigit() || it == '.' }
                        if (pn && qn) {
                            val ps = pkb.split('.').map { it.toInt() }
                            val qs = qkb.split('.').map { it.toInt() }
                            // P 更窄 = 段数更多且前缀一致
                            if (ps.size <= qs.size || qs != ps.subList(0, qs.size)) return false
                            strict = true
                        } else {
                            return false // 跨形态 / 值形态不可比
                        }
                    }
                    "androidRelease" -> {
                        // 按段数前缀比较（匹配语义同前缀）：P 段数更多且 Q 是 P 的前缀 → P 更窄；否则不提供严格性
                        val ps = p.androidRelease?.split('.')?.mapNotNull { it.toIntOrNull() } ?: return false
                        val qs = q.androidRelease?.split('.')?.mapNotNull { it.toIntOrNull() } ?: return false
                        if (ps.size > qs.size && qs == ps.subList(0, qs.size)) strict = true else if (ps != qs) return false
                    }
                    "socFamily", "gpuFamily" -> {
                        // 枚举值相等可比：双方在场且同值 → 该维度不提供严格性（继续）；异值 → 不可同时命中同一设备，不可证严格
                        val pv = value(p, d) ?: return false
                        val qv = value(q, d) ?: return false
                        if (pv != qv) return false
                    }
                    else -> return false // model / fingerprintPattern / patchedAfter 值不可比：双方在场即不可证严格
                }
            }
        }
        return strict
    }

    private fun unknownVerdict(
        evidence: List<MatchEvidence>,
        dataSource: DataSource,
        nowMs: Long,
        reason: String,
    ): CompatVerdict = CompatVerdict(
        com.abyss.tools.core.device.compat.CompatibilityStatus.UNKNOWN,
        null,
        listOf(MatchEvidence("UNKNOWN_REASON", "verdict", reason)) + evidence,
        dataSource,
        nowMs,
    )
}
