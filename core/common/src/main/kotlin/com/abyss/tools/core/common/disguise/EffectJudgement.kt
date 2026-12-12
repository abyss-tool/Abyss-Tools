package com.abyss.tools.core.common.disguise

/**
 * 四层生效判定内核（N-DSG-001，纯 JVM、可单测）—— 报告第五章「生效探测：
 * 四层判定不可混用」与第六章「写后回读断言：按层取证，证据不足即
 * Unverified」的代码化。
 *
 * 「命令下发成功 ≠ 系统接受 ≠ App 读数变化」，四个证据通道互不替代：
 *  - [EffectEvidence.commandOk]  L2 下发态：命令发出且退出码为 0；
 *  - [EffectEvidence.configOk]   配置回读：Settings / CarrierConfig 读回相等；
 *  - [EffectEvidence.pixelOk]    像素证据：截图 / 叠加层渲染确认；
 *  - [EffectEvidence.appReadOk]  App 读数：真实消费方（getLevel / 定位读值）变化。
 *
 * 判定按「路由宣称的可达层」选取唯一决定性通道，绝不拿低层证据冒充高层：
 *  - 层 [EffectLayer.R]：决定性证据是 appReadOk；仅 configOk 只能给
 *    [EffectVerdict.CONFIG_WRITTEN_ONLY] —— 这正是 SHL-007「Settings 回读
 *    相等即满分」的纠偏：自洽 ≠ 生效；
 *  - 层 [EffectLayer.C]：决定性证据是 configOk（该层本就只宣称配置写入）；
 *  - 层 [EffectLayer.P]：决定性证据是 pixelOk（零系统真值，只有像素可验）。
 *
 * 纪律：证据不足一律 [EffectVerdict.UNVERIFIED]，绝不静默升级为 APPLIED。
 */

/** 四层证据（各层互不替代；缺省表示未取证）。 */
data class EffectEvidence(
    val commandOk: Boolean,
    val configOk: Boolean = false,
    val pixelOk: Boolean = false,
    val appReadOk: Boolean = false,
)

/** 判定结果（报告第六章「失败自动降级与降级可见性」）。 */
enum class EffectVerdict(val label: String) {
    /** 决定性证据齐全：系统真的接受了。 */
    APPLIED("已生效"),

    /** 配置已写入且自洽，但消费方 / App 读数未验证（绝不称「已生效」）。 */
    CONFIG_WRITTEN_ONLY("配置已写入，读回未验证"),

    /** 命令成功但读不到决定性证据。 */
    UNVERIFIED("未验证"),

    /** 读回不一致或异常，已回滚。 */
    REVERTED("未生效，已回滚"),

    /** 命令被拦截 / 能力不足 / 未执行。 */
    BLOCKED("被拦截"),
}

object EffectJudgement {

    fun judge(
        layer: EffectLayer,
        evidence: EffectEvidence,
        rolledBack: Boolean = false,
    ): EffectVerdict {
        if (rolledBack) return EffectVerdict.REVERTED
        if (!evidence.commandOk) return EffectVerdict.BLOCKED
        return when (layer) {
            EffectLayer.R -> when {
                evidence.appReadOk -> EffectVerdict.APPLIED
                evidence.configOk -> EffectVerdict.CONFIG_WRITTEN_ONLY
                else -> EffectVerdict.UNVERIFIED
            }

            EffectLayer.C -> if (evidence.configOk) EffectVerdict.APPLIED else EffectVerdict.UNVERIFIED

            EffectLayer.P -> if (evidence.pixelOk) EffectVerdict.APPLIED else EffectVerdict.UNVERIFIED
        }
    }

    /** 便捷入口：按路由宣称的可达层判定。 */
    fun judge(route: DisguiseRoute, evidence: EffectEvidence, rolledBack: Boolean = false): EffectVerdict =
        judge(route.maxLayer, evidence, rolledBack)
}
