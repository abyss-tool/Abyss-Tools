package com.abyss.tools.core.device.compose

import com.abyss.tools.core.device.adjudicate.CompatAdjudicator
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.compat.DataSource
import com.abyss.tools.core.device.compat.MatchEvidence
import com.abyss.tools.core.device.model.DeviceProfile

/**
 * U8 · 兼容性组合层（N-DCP-001 §3.6 步骤 5 / C-014 / D-8）。
 *
 * **组合后 verdict 是唯一消费形态**（§3.6 强制句②）：任何消费方（UI / 状态机 /
 * 后端执行入口）不得绕过本层直接读取裁决器原始输出或档案声明状态。
 *
 * UNTESTED 的唯一产生面（N1：裁决器输出域不含 UNTESTED，档案禁携）：
 * - 路径②（未注册 adapterId）：VERIFIED / THEORETICAL 基准 → UNTESTED + 强制标注
 *   「后端未注册（adapterId=X）」；PATCHED 穿透（保持 PATCHED + 同样强制标注）；
 *   UNSUPPORTED 穿透（不受注册表影响）。
 * - 路径①（本地无执行记录）：已注册 THEORETICAL 基准 ∧ 本地无执行记录 → UNTESTED
 *   （基准状态入 evidence）；**已注册 VERIFIED 不降级**（强制句①）；PATCHED /
 *   UNSUPPORTED 穿透。
 *
 * 纯函数、无 I/O；作用域独立组合（跨作用域仍不比较，FR-010）；遍历顺序无关
 * （作用域按 adapterId 字典序仅为呈现序）。dataSource 透传不改（E1 不受组合影响：
 * UNTESTED ∧ REMOTE_CURRENT 的 allowsHighPrivilege 仍为 false——status ≠ VERIFIED）。
 */
object CompatComposer {

    /**
     * @param records 经 `parseAndValidate` 的档案全集（作用域 = 按 adapterId 分组）。
     * @return 每作用域一条组合后 verdict（字典序呈现）；空档案 → 单条 UNKNOWN(NO_PROFILE)。
     */
    fun compose(
        profile: DeviceProfile,
        records: List<CompatProfile>,
        dataSource: DataSource = DataSource.None,
        registry: AdapterRegistryQuery,
        history: AdaptationRecordQuery,
        clockMs: () -> Long = System::currentTimeMillis,
    ): List<CompatVerdict> {
        // 无档案 → 无作用域 → UNKNOWN（默认态；复用裁决器自身的无档案语义与证据）
        if (records.isEmpty()) {
            return listOf(CompatAdjudicator.adjudicateScoped(profile, emptyList(), dataSource, clockMs()))
        }
        val nowMs = clockMs()
        val digest = DeviceDigest.of(profile)
        // 遍历顺序无关：作用域按 adapterId 字典序仅为呈现序（sortedMap）
        return records.groupBy { it.adapterId }
            .toSortedMap()
            .map { (adapterId, scopeRecords) ->
                val verdict = CompatAdjudicator.adjudicateScoped(profile, scopeRecords, dataSource, nowMs)
                composeScope(verdict, scopeRecords, adapterId, digest, registry, history)
            }
    }

    /** 单作用域组合（§3.6 步骤 5）。输入为该作用域的裁决 verdict 与档案。 */
    private fun composeScope(
        verdict: CompatVerdict,
        scopeRecords: List<CompatProfile>,
        adapterId: String,
        deviceDigest: String,
        registry: AdapterRegistryQuery,
        history: AdaptationRecordQuery,
    ): CompatVerdict {
        val matchedId = verdict.matchedProfileId
            ?: return verdict.copy(
                // UNKNOWN 各路径（无匹配 / S2 / 冲突）无档案命中，原样透传 +
                // 作用域归属标注（P2-B 前置段消费：多作用域输出按 adapterId
                // 解析归属——N-RTB-001 FR-014；无档案全局态不经本分支、无标注）
                evidence = verdict.evidence +
                    MatchEvidence("SCOPE_ADAPTER", "adapterId", adapterId),
            )
        val byId = scopeRecords.associateBy { it.profileId }
        val record = byId[matchedId]
            // 契约防御：裁决器只会命中输入档案，到达这里说明调用方传入了不一致集合——
            // fail-closed 收敛 UNKNOWN（绝不放行一个无法溯源档案的置信状态）
            ?: return verdict.copy(
                status = CompatibilityStatus.UNKNOWN,
                matchedProfileId = null,
                evidence = verdict.evidence +
                    MatchEvidence("COMPOSER_CONTRACT_VIOLATION", "profileId", "命中档案 $matchedId 不在作用域档案集内（组合层输入不一致）") +
                    MatchEvidence("SCOPE_ADAPTER", "adapterId", adapterId),
            )
        val registered = registry.isRegistered(record.adapterId)
        return when (verdict.status) {
            CompatibilityStatus.VERIFIED ->
                // 强制句①：VERIFIED 不因缺本地执行记录降级（已注册时保持；未注册走路径②）
                if (registered) verdict
                else untestedWithUnregisteredAnnotation(verdict, record)
            CompatibilityStatus.THEORETICAL ->
                when {
                    // 路径②：未注册 → UNTESTED + 强制标注
                    !registered -> untestedWithUnregisteredAnnotation(verdict, record)
                    // 路径①：已注册 ∧ 本地无执行记录 → UNTESTED（基准状态入 evidence）
                    !history.hasRecord(deviceDigest, record.adapterId) -> verdict.copy(
                        status = CompatibilityStatus.UNTESTED,
                        evidence = verdict.evidence + listOf(
                            MatchEvidence("UNTESTED_REASON", "composition", "后端已注册，本机无执行记录"),
                            MatchEvidence("BASELINE_STATUS", "compatibilityStatus", "基准 THEORETICAL（档案 ${record.profileId}）"),
                        ),
                    )
                    else -> verdict // 已注册且有执行记录 → 保持 THEORETICAL
                }
            CompatibilityStatus.PATCHED ->
                // 穿透：保持 PATCHED；未注册时同样强制标注（D-8）
                if (registered) verdict
                else verdict.copy(
                    evidence = verdict.evidence +
                        MatchEvidence("UNREGISTERED_ADAPTER", "adapterId", VerdictTexts.unregisteredAnnotation(record.adapterId)),
                )
            CompatibilityStatus.UNSUPPORTED ->
                // 穿透：声明式排除不受注册表影响（C-014）
                verdict
            // N1 防御：输入不应含 UNTESTED（裁决器输出域不含）；防御性透传
            CompatibilityStatus.UNTESTED -> verdict
            // UNKNOWN 无命中档案（matchedProfileId null 已在上面透传）；防御分支
            CompatibilityStatus.UNKNOWN -> verdict
        }
    }

    /** 路径②：基准 VERIFIED / THEORETICAL → UNTESTED + 强制标注（文本逐字，C-014）。 */
    private fun untestedWithUnregisteredAnnotation(verdict: CompatVerdict, record: CompatProfile): CompatVerdict =
        verdict.copy(
            status = CompatibilityStatus.UNTESTED,
            evidence = verdict.evidence + listOf(
                MatchEvidence("UNREGISTERED_ADAPTER", "adapterId", VerdictTexts.unregisteredAnnotation(record.adapterId)),
                MatchEvidence("BASELINE_STATUS", "compatibilityStatus", "基准 ${record.status}（档案 ${record.profileId}）"),
            ),
        )
}
