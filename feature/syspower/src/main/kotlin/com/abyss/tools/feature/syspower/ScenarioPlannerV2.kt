package com.abyss.tools.feature.syspower

/**
 * 场景引擎 v2 差异预览（N-SCN-002 FR-011 / AC-001）：**纯函数、零 gateway**
 * ——签名里没有网关参数，这是「预览态零下发」的结构性保证
 * （`tools/scenario_v2_gate.py` S7 静态断言本函数签名）。
 *
 * 预览行直接复用 [ScenarioResolver.merge] 的目标字段：目标值人话 / 将下发的
 * 命令（等宽展示）/ 生效范围 / 失效条件 / 诚实标注；`ProfileOnly` 与
 * `Blocked`（能力探测未过 / 取不到 UID）分组显式列出。
 */
object ScenarioPlannerV2 {

    data class Preview(
        val profileId: String,
        val profileTitle: String,
        /** 本次预览针对的应用（null = 仅全局档）。 */
        val pkg: String?,
        val rows: List<ScenarioTargetField>,
        val blockedRows: List<ScenarioBlockedRow>,
        val profileOnlyRows: List<ScenarioProfileOnlyRow>,
        val needsGuard: Boolean,
        val invalidatedBy: Set<String>,
        /** 会话覆写提示（存在单应用全局键覆写时非空）。 */
        val sessionNote: String?,
        val triggerNote: String?,
    ) {
        /** 存在可下发字段（确认按钮的可用条件之一）。 */
        val executable: Boolean get() = rows.isNotEmpty()
    }

    fun preview(
        profile: ScenarioProfileV2,
        entry: ScenarioPerAppV2? = null,
        uidOf: (String) -> Int? = { null },
        capability: (ScenarioFieldV2) -> ScenarioCapability = { ScenarioCapability.SUPPORTED },
    ): Preview {
        val merge = ScenarioResolver.merge(profile, entry, uidOf, capability)
        val triggers = entry?.triggers?.takeIf { it.isNotEmpty() } ?: profile.triggers.takeIf { it.isNotEmpty() }
        return Preview(
            profileId = profile.id,
            profileTitle = profile.title.ifBlank { profile.id },
            pkg = merge.pkg,
            rows = merge.fields,
            blockedRows = merge.blocked,
            profileOnlyRows = merge.profileOnly,
            needsGuard = merge.needsGuard,
            invalidatedBy = merge.invalidatedBy,
            sessionNote = if (merge.hasSessionOverride()) {
                "刷新率 / 分辨率 / 屏幕密度是系统全局键：前台切到该应用时改写，离开时还原到全局档"
            } else {
                null
            },
            triggerNote = triggers?.let { "登记 ${it.size} 条触发器（自动套用在本页打开期间与周期核验时生效）" },
        )
    }
}
