package com.abyss.tools.core.designsystem.theme.hud

/**
 * 融合动效 · 随机触发换档裁决（纯函数，JVM 可单测）。
 *
 * 用户指令「把四个动效融合为一个，随机触发切换」的落点：
 *  - **四档合一**：[HudMotion] 的四档（全量 / 减弱 / 静态 / 高对比）不再
 *    作为用户可选档暴露，设置页收敛为唯一「融合动效」入口；四档成为随机池
 *    [pool]，投影矩阵 `resolveHudMotion` 零改动；
 *  - **随机触发**：App 壳观察返回栈页变更（一级 tab / 二级 / 三级页 / 闸门
 *    全覆盖）—— 每次界面变更都是一次裁决机会，以 [TriggerProbability]
 *    概率换档，目标在「其余三档」中均匀随机；
 *  - **同源纪律**：与 `CyberpunkAccentRandomizer` 同构 —— 纯 Kotlin、随机值
 *    由调用方注入（`trigger` / `pick` 两个 [0,1) 均匀随机数）、**永不返回
 *    当前档**、fail-closed（NaN / 越界一律返回 `null` 不换档，绝不猜测）。
 *
 * 换档结果写入 `HudThemeController.fusionMotion`（`theme_hud_fusion_motion`
 * 独立 pref 键，与设置页展示态同源 —— 重启保持最近档）；四装配点经
 * `effectiveMotion` 下发四档之一，装配链与消费者零改动。
 */
object HudMotionFusion {

    /** 每次界面变更触发换档的概率（1/3：平均每三次切页换一档）。 */
    const val TriggerProbability: Float = 1f / 3f

    /** 随机池 = 原四档（顺序冻结：全量 / 减弱 / 静态 / 高对比）。 */
    val pool: List<HudMotion> = listOf(
        HudMotion.FULL,
        HudMotion.REDUCED_MOTION,
        HudMotion.STATIC,
        HudMotion.HIGH_CONTRAST,
    )

    /**
     * 随机换档裁决（纯函数，fail-closed：任一输入 NaN / 越界一律不换档）。
     *
     * @param current 当前活动档（四档之一；[HudMotion.FUSION] 仅设置态，
     *   防御性视作「不在池内」→ 候选集为完整四档）
     * @param trigger 均匀随机数 ∈ [0,1)：`< [TriggerProbability]` 即触发换档
     * @param pick 均匀随机数 ∈ [0,1)：在「其余档」中均匀选择目标档
     * @return 触发时返回与 [current] 不同的随机档；未触发 / 输入越界返回 `null`
     */
    fun roll(
        current: HudMotion,
        trigger: Float,
        pick: Float,
    ): HudMotion? {
        if (trigger.isNaN() || trigger < 0f || trigger >= TriggerProbability) return null
        if (pick.isNaN() || pick < 0f || pick >= 1f) return null
        val candidates = pool.filter { it != current }
        if (candidates.isEmpty()) return null
        return candidates[(pick * candidates.size).toInt()]
    }
}
