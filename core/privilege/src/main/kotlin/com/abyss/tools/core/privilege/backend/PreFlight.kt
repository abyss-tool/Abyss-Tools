package com.abyss.tools.core.privilege.backend

import com.abyss.tools.core.device.compose.AdapterRegistryQuery
import com.abyss.tools.core.device.compat.CompatProfile
import com.abyss.tools.core.device.compat.CompatVerdict
import com.abyss.tools.core.device.compat.CompatibilityStatus
import com.abyss.tools.core.device.model.DeviceProfile

/**
 * U9 · 前置段评估器（N-RTB-001 FR-014 / E2-b，P2-B 批次）。
 *
 * **只消费组合层 verdict**（N-DCP-001 §3.6 强制句②——入参 [verdicts] 须为
 * `CompatComposer.compose` 输出；本评估器不接触裁决器与档案声明状态）。
 * 作用域归属经 [records] 的 profileId → adapterId 解析（与 CompatComposer
 * 内部同款方式——[CompatVerdict] 本身不携带 adapterId，不虚构证据字段）。
 *
 * 纯函数、无 I/O；QA-015 A-010 前置段部分的单测对象。
 *
 * 职责：按目标后端 adapterId 对组合层 verdict 做 L1 资格门判定（FR-011），
 * 给出前置段下一相位 + 不具资格原因（[CompatibilityRejectionReason]，绝不
 * 吞掉）。**不产生任何执行许可**——COMPATIBILITY_CONFIRMED 的语义是「可
 * 进入用户授权段」，授权仍须四条件（L1 允许 ∧ 用户授权 ∧ L2 断言 ∧ grant
 * 签发，N-DCP-001 §3.5）。
 */
object PreFlight {

    /** 评估结论：下一相位 + 命中档案 + 不具资格原因（null = 通过资格门）。 */
    data class Outcome(
        val nextPhase: PrivilegeEnginePhase,
        val matchedProfileId: String?,
        val rejection: CompatibilityRejectionReason?,
    )

    /**
     * 对目标后端做前置评估（FR-011 L1 资格门，Track A 不设例外——G-7）。
     *
     * @param verdicts 组合层输出全集（多作用域，各自独立）。
     * @param records 同源档案全集（组合层消费的同一份——作用域解析用）。
     * @param adapterId 目标后端 id（与档案 `adapterId` / `BackendMetadata.id` 同一命名空间）。
     * @param registry 后端注册事实查询（桥接 [BackendRegistry.isRegistered]）。
     */
    fun evaluate(
        profile: DeviceProfile?,
        verdicts: List<CompatVerdict>,
        records: List<CompatProfile>,
        adapterId: String,
        registry: AdapterRegistryQuery,
    ): Outcome {
        // 设备识别未就绪 → 停留前置首态（探测在途不冒进，fail-closed）
        if (profile == null) return Outcome(PrivilegeEnginePhase.INSPECTING, null, null)

        // 目标后端作用域的档案（跨作用域不比较，FR-010）
        val scopeIds = records.filter { it.adapterId == adapterId }.map { it.profileId }.toSet()
        // 该作用域的组合层 verdict：命中档案按 profileId 解析；无命中（UNKNOWN
        // 各路径——matchedProfileId 为 null）按组合层 SCOPE_ADAPTER 归属标注解析
        //（P2-B 集成协议：UNKNOWN 输出携带作用域归属；无档案全局态无标注 → miss）
        val verdict = verdicts.firstOrNull { it.matchedProfileId in scopeIds }
            ?: verdicts.firstOrNull { v ->
                v.evidence.any { it.rule == "SCOPE_ADAPTER" && it.detail == adapterId }
            }
        if (verdict == null) {
            // 无该后端作用域的档案 / 无匹配 → UNKNOWN_DEVICE（无档案默认态，C-002）
            return Outcome(PrivilegeEnginePhase.UNKNOWN_DEVICE, null, CompatibilityRejectionReason.NO_PROFILE)
        }

        return when (verdict.status) {
            // 声明式排除（先判；不受注册表影响，D-5 / C-014）
            CompatibilityStatus.UNSUPPORTED ->
                Outcome(PrivilegeEnginePhase.UNSUPPORTED, verdict.matchedProfileId, null)

            // L1 资格门（FR-011 / E1）：VERIFIED ∧ REMOTE_CURRENT 才进入授权段
            CompatibilityStatus.VERIFIED ->
                if (verdict.allowsHighPrivilege()) {
                    Outcome(PrivilegeEnginePhase.COMPATIBILITY_CONFIRMED, verdict.matchedProfileId, null)
                } else {
                    // VERIFIED ∧ 非 REMOTE_CURRENT：来源不具资格——status 不降级，
                    // 资格门拒绝进入授权段（A-010 / G-1；离线代价明知登记）
                    Outcome(
                        PrivilegeEnginePhase.UNKNOWN_DEVICE,
                        verdict.matchedProfileId,
                        CompatibilityRejectionReason.SOURCE_NOT_ELIGIBLE,
                    )
                }

            // UNKNOWN 各路径：按组合层证据规则码归类原因（绝不吞掉）
            CompatibilityStatus.UNKNOWN ->
                Outcome(PrivilegeEnginePhase.UNKNOWN_DEVICE, null, unknownReason(verdict))

            // 非 VERIFIED 基准：研究展示层，不得获得执行许可（FR-005）
            CompatibilityStatus.THEORETICAL, CompatibilityStatus.PATCHED ->
                Outcome(
                    PrivilegeEnginePhase.UNKNOWN_DEVICE,
                    verdict.matchedProfileId,
                    CompatibilityRejectionReason.BASELINE_NOT_VERIFIED,
                )

            // UNTESTED：后端未注册（路径②）或本机无执行记录（路径①）
            CompatibilityStatus.UNTESTED ->
                Outcome(
                    PrivilegeEnginePhase.UNKNOWN_DEVICE,
                    verdict.matchedProfileId,
                    if (!registry.isRegistered(adapterId)) {
                        CompatibilityRejectionReason.ADAPTER_UNREGISTERED
                    } else {
                        CompatibilityRejectionReason.BASELINE_NOT_VERIFIED
                    },
                )
        }
    }

    /** UNKNOWN 证据规则码 → 原因类别（不可判定 / 冲突 / 无匹配 / 无档案）。 */
    private fun unknownReason(verdict: CompatVerdict): CompatibilityRejectionReason =
        when (verdict.evidence.firstOrNull { it.rule == "UNKNOWN_REASON" }?.detail) {
            "NO_PROFILE" -> CompatibilityRejectionReason.NO_PROFILE
            "NO_MATCH_IN_SCOPE" -> CompatibilityRejectionReason.NO_MATCH
            "S2" -> CompatibilityRejectionReason.INDETERMINATE
            "CONFLICT" -> CompatibilityRejectionReason.CONFLICT
            else -> CompatibilityRejectionReason.NO_PROFILE // 未知代码保守归无档案（fail-closed）
        }
}
