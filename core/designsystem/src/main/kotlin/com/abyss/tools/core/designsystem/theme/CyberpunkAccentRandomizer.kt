package com.abyss.tools.core.designsystem.theme

/**
 * 合并批次（赛博朋克2077 = 深渊HUD主线）· 强调色「随机界面随机触发」
 * 换装裁决（纯函数，JVM 可单测）。
 *
 * 用户指令「将强调色切换改为随机界面随机触发」的落点：
 *  - **随机界面**：App 壳观察返回栈页变更（一级 tab / 二级 / 三级页 / 闸门
 *    全覆盖）—— 每次界面变更都是一次裁决机会，哪个界面触发由概率决定；
 *  - **随机触发**：每次界面变更以 [TriggerProbability] 概率换装，目标档
 *    在其余两强调色中均匀随机（义眼红 / 霓虹青 / 荧光黄）；
 *  - 换装结果写入既有 `theme_cyberpunk_accent` 持久化键（与设置页展示态
 *    同源 —— 重启保持最近档，无第二存储）；换装过渡由 Theme 层
 *    `animateHudScheme` 承接（420ms 线族平滑渐变，减弱动效降级直切）。
 *
 * 工程纪律：
 *  - **纯 Kotlin（零 Compose / 随机源依赖）**：随机值由调用方注入
 *    （`trigger` / `pick` 两个 [0,1) 均匀随机数），裁决可确定性单测；
 *  - **永不返回当前档**（换装语义）；未命中概率返回 `null`（不换装）；
 *  - `next()` 顺序轮换（FEAT-046 M4 单控点击轮换）随点击控制 UI 退役，
 *    由本随机裁决整体替代。
 */
object CyberpunkAccentRandomizer {

    /** 每次界面变更触发换装的概率（1/3：平均每三次切页换一次色）。 */
    const val TriggerProbability: Float = 1f / 3f

    /**
     * 随机换装裁决（纯函数，fail-closed：任一输入 NaN / 越界一律不换装）。
     *
     * @param current 当前强调色档
     * @param trigger 均匀随机数 ∈ [0,1)：`< [TriggerProbability]` 即触发换装
     * @param pick 均匀随机数 ∈ [0,1)：在「其余两档」中均匀选择目标档
     * @return 触发时返回与 [current] 不同的随机强调色；未触发 / 输入越界
     *   返回 `null`
     */
    fun roll(
        current: CyberpunkAccent,
        trigger: Float,
        pick: Float,
    ): CyberpunkAccent? {
        if (trigger.isNaN() || trigger < 0f || trigger >= TriggerProbability) return null
        if (pick.isNaN() || pick < 0f || pick >= 1f) return null
        val candidates = CyberpunkAccent.entries.filter { it != current }
        return candidates[(pick * candidates.size).toInt()]
    }

    /**
     * §15 去白批次 · 字色随机裁决：在「未被启用的两个强调色」中均匀随机
     * 选择正文色（用户指令「不允许出现白色，字体颜色用强调色未被启用的
     * 两个颜色中随机选择」—— 暖白正文 token 随本裁决整体退役）。
     *
     * 语义（与 [roll] 同源纪律，但字色**恒有值** —— 不存在「不选」态）：
     *  - **永不返回当前档**：字色恒为未启用强调色（结构上与当前线族区分）；
     *  - **永不返回白色**：候选集即强调色枚举本身，白色不在射程；
     *  - fail-closed：pick 越界 / NaN 回落**确定性首选**（candidates.first()，
     *    与 [CyberpunkAccent.parse] 的 `?: EYE_RED` 同构 —— 拒绝猜测但保证
     *    字色恒可解析，绝不悬空）；
     *  - 换掷节拍：与 [roll] 的「随机界面随机触发」同批 —— HudTheme wrapper
     *    以 `remember(accent)` 挂接，强调色每次换装字色同批重掷（无第二
     *    持久化键、无第二数据链）。
     */
    fun rollTextAccent(current: CyberpunkAccent, pick: Float): CyberpunkAccent {
        val candidates = CyberpunkAccent.entries.filter { it != current }
        if (candidates.isEmpty()) return current // 枚举三档，防御性兜底（不可达）
        if (pick.isNaN() || pick < 0f || pick >= 1f) return candidates.first()
        return candidates[(pick * candidates.size).toInt()]
    }
}
