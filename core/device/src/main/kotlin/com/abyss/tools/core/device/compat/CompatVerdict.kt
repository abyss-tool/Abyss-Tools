package com.abyss.tools.core.device.compat

/**
 * U4 · 裁决结果与证据模型（N-DCP-001 §5 · FR-003 / AC-005）。
 *
 * 证据三要素（B-3）：rule（哪条规则）/ field（哪个字段）/ detail（什么区间或事实）。
 * PATCHED 覆盖时 evidence 双记录（基准状态 + 补丁级事实，N7）。
 */
data class MatchEvidence(
    val rule: String,
    val field: String,
    val detail: String,
)

data class CompatVerdict(
    val status: CompatibilityStatus, // L1 档案置信，永远不是执行许可（§3.5）
    val matchedProfileId: String?, // null = 无档案匹配 / 冲突 UNKNOWN
    val evidence: List<MatchEvidence>,
    val dataSource: DataSource,
    val adjudicatedAtEpochMs: Long,
) {
    /**
     * E1 资格门（FR-005 / P2A-G-1 / G-7）：仅「VERIFIED ∧ 来源具资格（REMOTE_CURRENT）」
     * 允许进入用户授权流程——不是任何形式的执行许可（执行许可四条件见 §3.5，
     * Track A ROOT_SU 不设例外）。
     */
    fun allowsHighPrivilege(): Boolean = status == CompatibilityStatus.VERIFIED && dataSource.isEligible
}
