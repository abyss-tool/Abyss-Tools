package com.abyss.tools.core.device.compose

import com.abyss.tools.core.device.compat.CompatibilityStatus

/**
 * U8 · 兼容性人话文案（N-DCP-001 FR-009 / QA-015 C-002 / C-005 / C-007 / C-014 UI 部分）。
 *
 * 全部为展示层文案，**不参与任何判定**；单测逐字钉死（防文案漂移与越界承诺）。
 * 口径红线（ADR-023 D-7）：三口径强制区分，绝不出现「支持 / 已验证本机」类越界表述。
 */
object VerdictTexts {

    /** 三口径（ADR-023 D-7；UI 与发布说明强制）。 */
    const val MOTTO: String = "全机型识别 ≠ 全机型兼容 ≠ 全机型提权成功"

    /** C-005：THEORETICAL 必标。 */
    const val THEORETICAL_ANNOTATION: String = "理论适配，未实测"

    /** C-014：未注册强制标注（逐字，含实际 adapterId 值）。 */
    fun unregisteredAnnotation(adapterId: String): String = "后端未注册（adapterId=$adapterId）"

    /** 六状态徽章人话（L1 档案置信口径——VERIFIED 是「维护者他机实测」，非本机证明）。 */
    fun statusLabel(status: CompatibilityStatus): String = when (status) {
        CompatibilityStatus.VERIFIED -> "已验证（他机实测）"
        CompatibilityStatus.THEORETICAL -> "理论适配（未实测）"
        CompatibilityStatus.UNTESTED -> "未测试"
        CompatibilityStatus.PATCHED -> "已修补（按补丁级推断）"
        CompatibilityStatus.UNSUPPORTED -> "不支持（声明排除）"
        CompatibilityStatus.UNKNOWN -> "未知（默认拒绝）"
    }

    /** 裁决器 / 组合层 UNKNOWN_REASON 代码 → 人话；未知代码如实回落原码（不猜）。 */
    fun unknownReasonText(reasonCode: String): String = when (reasonCode) {
        "NO_PROFILE" -> "暂无兼容性档案——档案链随后续版本提供"
        "S2" -> "读数不足以判定（部分字段需授权后可读）"
        "CONFLICT" -> "多条档案冲突，无法唯一定位"
        "NO_MATCH_IN_SCOPE" -> "本机不在任何已知档案范围内"
        else -> reasonCode
    }

    /** 证据规则代码 → 人话标签；未知规则如实回落原码。 */
    fun evidenceRuleLabel(rule: String): String = when (rule) {
        "MATCH_DIMENSION" -> "维度匹配"
        "PATCHED_OVERRIDE_BASE" -> "覆盖前基准"
        "PATCHED_OVERRIDE_FACT" -> "补丁级事实"
        "S2_INDETERMINATE" -> "读数缺失"
        "CONFLICT_NO_UNIQUE_MAX" -> "档案冲突"
        "UNKNOWN_REASON" -> "未知原因"
        "UNREGISTERED_ADAPTER" -> "后端注册"
        "UNTESTED_REASON" -> "未测试原因"
        "BASELINE_STATUS" -> "基准状态"
        else -> rule
    }

    /** 证据字段名 → 人话标签；未知字段如实回落原名。 */
    fun fieldLabel(field: String): String = when (field) {
        "manufacturer" -> "厂商"
        "model" -> "机型"
        "fingerprint" -> "指纹"
        "fingerprintPattern" -> "指纹模式"
        "apiLevel" -> "系统版本"
        "kernelBuild" -> "内核版本"
        "kernelVersion" -> "内核版本"
        "securityPatch" -> "安全补丁级"
        "patchedAfter" -> "修复日期"
        "adapterId" -> "后端标识"
        "verdict" -> "判定"
        "compatibilityStatus" -> "基准状态"
        "composition" -> "组合层"
        "profileId" -> "档案"
        else -> field
    }
}
