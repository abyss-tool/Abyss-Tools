package com.abyss.tools.feature.onboarding

/**
 * U10 · 引导页序状态机（N-ENG-012 补测试批次从 OnboardingScreen 内联 lambda
 * 提取的纯函数面 —— 行为零改动，Composable 只消费结论）。
 *
 * 语义（FEAT-004 / NB-20）：
 *  - 八步门：步 0 免责声明（未勾选不得前进）、步 2..5 权限步可跳过；
 *  - 跳过 = 直达首个不可跳步（权限步全部越过，不阻断流程）；
 *  - 末步「下一步」= 完成（返回 null 由调用方触发 onDone）；
 *  - 步 0 无「上一步」（返回 null 不回退越界）。
 */
internal object OnboardingNav {

    /** 总步数（0..7）。 */
    const val TOTAL_STEPS: Int = 8

    /** 可跳过的权限步骤区间（步 2..5）。 */
    val SKIPPABLE_STEPS: IntRange = 2..5

    /** 步 0 闸门：免责声明未接受不得前进（其余步恒可前进）。 */
    fun canAdvance(step: Int, disclaimerAccepted: Boolean): Boolean =
        step != 0 || disclaimerAccepted

    /** 前进一步：末步返回 null = 流程完成（调用方 onDone）。 */
    fun next(step: Int): Int? =
        if (step < TOTAL_STEPS - 1) step + 1 else null

    /** 后退一步：步 0 返回 null = 无上一步（按钮本就不显示，双保险）。 */
    fun back(step: Int): Int? =
        if (step > 0) step - 1 else null

    /** 跳过权限设置：直达可跳区间之后的第一个步（权限步全越）。 */
    fun skipTo(): Int = SKIPPABLE_STEPS.last + 1

    /** 进度条占比（步 1/8 = 1/8 起步 —— 已进入的步算已达成）。 */
    fun progress(step: Int): Float = (step + 1f) / TOTAL_STEPS

    /** 当前是否为末步（按钮文案 / 图标切换）。 */
    fun isLastStep(step: Int): Boolean = step == TOTAL_STEPS - 1

    /** 跳过键显隐：只在可跳步出现。 */
    fun isSkippable(step: Int): Boolean = step in SKIPPABLE_STEPS

    /** 返回键显隐：步 0 无上一步。 */
    fun canGoBack(step: Int): Boolean = step > 0
}
