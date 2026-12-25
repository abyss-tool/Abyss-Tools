package com.abyss.tools.core.common.disguise

/**
 * 生效判定 → UI 呈现的纯映射（N-DSG-002，纯 JVM、可单测）。
 *
 * 报告第十二章「六态状态可视化」「四层生效证据的时间线 UI」的数据层：
 * `core:common` 不依赖 designsystem，故这里只产出**语气枚举与短文案**，
 * 颜色 role / 图标 / 形状三通道由 `core:designsystem` 的 EffectBadge 消费。
 *
 * 纪律（与 `EffectJudgement` 同源）：只有 [EffectTone.APPLIED] 允许成功语气；
 * [EffectTone.UNVERIFIED] 与 [EffectTone.CONFIG_WRITTEN_ONLY] 一律中性，
 * 绝不能因为「命令成功」或「配置读回相等」被 UI 画成绿色已生效。
 */

/** 六态语气（designsystem 的 EffectBadgeTone 与之逐一对应）。 */
enum class EffectTone {
    APPLIED,
    REVERTED,
    BLOCKED,
    UNVERIFIED,
    CONFIG_WRITTEN_ONLY,
    PROFILE_ONLY,
}

/** 徽章呈现：语气 + 状态词 + 诚实标注（全部短句，不进 UI-001 长文案预算）。 */
data class EffectPresentation(
    val tone: EffectTone,
    val stateLabel: String,
    val honestLabel: String,
)

object EffectPresentations {

    fun of(verdict: EffectVerdict): EffectPresentation = when (verdict) {
        EffectVerdict.APPLIED -> EffectPresentation(
            EffectTone.APPLIED, "读回一致", "决定性证据齐全"
        )
        EffectVerdict.CONFIG_WRITTEN_ONLY -> EffectPresentation(
            EffectTone.CONFIG_WRITTEN_ONLY, "仅配置", "自洽不等于生效"
        )
        EffectVerdict.UNVERIFIED -> EffectPresentation(
            EffectTone.UNVERIFIED, "未验证", "缺决定性证据"
        )
        EffectVerdict.REVERTED -> EffectPresentation(
            EffectTone.REVERTED, "已回滚", "系统未接受"
        )
        EffectVerdict.BLOCKED -> EffectPresentation(
            EffectTone.BLOCKED, "被拦截", "下发层失败"
        )
    }

    fun toneOf(verdict: EffectVerdict): EffectTone = of(verdict).tone

    /**
     * 四层证据 → 时间线行（顺序固定，缺证据写「未取得」，不得显示缓存值）。
     * 与 `EffectEvidence` 四字段一一对应，供 UI 逐层渲染。
     */
    fun evidenceRows(evidence: EffectEvidence): List<Pair<String, String>> = listOf(
        "命令下发" to mark(evidence.commandOk),
        "配置回读" to mark(evidence.configOk),
        "像素证据" to mark(evidence.pixelOk),
        "App 读数" to mark(evidence.appReadOk),
    )

    /**
     * 按路由宣称的可达层给出决定性证据名（P 层没有 App 读数层）。
     * UI 用它标注「本路由只到像素层」，避免 P 层被误读为系统真值改变。
     */
    fun decisiveLayer(route: DisguiseRoute): String = when (route.maxLayer) {
        EffectLayer.R -> "App 读数"
        EffectLayer.C -> "配置回读"
        EffectLayer.P -> "像素证据"
    }

    /** 路由计划 → 一行人话（降级链有界、无可用路由时不猜）。 */
    fun planSummary(plan: RoutePlan): String {
        val primary = plan.primary ?: return "无可用路由"
        return "${primary.name} · ${plan.chain.size} 条降级链"
    }

    private fun mark(ok: Boolean): String = if (ok) "已取得" else "未取得"
}
