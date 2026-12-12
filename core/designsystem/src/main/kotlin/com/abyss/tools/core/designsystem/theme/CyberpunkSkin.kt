package com.abyss.tools.core.designsystem.theme

/**
 * FEAT-046 · 赛博档内皮肤档（v0.12.29 M1 皮肤内核）。
 *
 * 在不改动、不替换、不降级 `ARC-014` 既有能力的前提下，为赛博主题档
 * （`cyberpunk = true`）提供**档内皮肤**选择：
 *  - [VIDEO_NEON]：现状档（义眼红 / 霓虹青 / 荧光黄强调色子档原样生效）；
 *  - [NCITY_HUD]：夜之城 HUD 皮肤（参考图「暗红结构线 + 近黑留黑 +
 *    少量青焦点 + 切角 / 编号分区 / 警告标签」语汇复刻，色板见
 *    [NightCityColors]）。
 *
 * v0.12.32（FEAT-046 M2 命名 + 缺省翻转裁决）：设置侧主题档用户面命名
 * 「赛博朋克2077」，档内缺省皮肤翻转为 NCITY_HUD —— 主题开箱即参考图
 * 红黑视觉；[parse] 的 fail-closed 回落仍钉 VIDEO_NEON（历史损坏值回落
 * 现状霓虹档 = 已知安全态，第 19 步门禁与 CyberpunkSkinTest 双锚不变）。
 *
 * 工程纪律（与 [CyberpunkAccent] 同源）：
 *  - **纯 Kotlin 枚举（零 Compose 状态）**：持久化字符串经 [parse]
 *    fail-closed 收敛 —— 未知 / 空 / 损坏值一律回落 [VIDEO_NEON]（已知
 *    安全档），绝不猜测（与 ThemeFlags / CyberpunkAccent 同款纪律）；
 *  - 皮肤只是「档内选择项」：总开关仍是既有 `cyberpunkTheme`（互斥
 *    裁决、后开者胜、ThemeFlags 单点全部零改动）—— **禁止第二套
 *    开关体系**（FEAT-046 §1 硬约束二）；
 *  - [label] / [labelEn] 为设置页皮肤卡消费的 token 属性（文案层，
 *    业务页零硬编码）；
 *  - 皮肤状态不写入 version.json / patches.json，不发热补丁（FEAT-046
 *    §4：资源随 APK 全量发布，更新链零风险）。
 */
enum class CyberpunkSkin(val key: String) {
    /** 现状档（默认）：三强调色子档原样生效，与基线零差异。 */
    VIDEO_NEON("video_neon"),

    /** 夜之城 HUD 皮肤（FEAT-046）：冻结红黑战术色板整档换装。 */
    NCITY_HUD("ncity_hud");

    /** 皮肤卡中文名（【中文】+ ALL-CAPS 英文副标，同 CyberpunkAccent 风格）。 */
    val label: String
        get() = when (this) {
            VIDEO_NEON -> "霓虹夜城"
            NCITY_HUD -> "夜之城 HUD"
        }

    /** 皮肤卡 ALL-CAPS 英文副标（HUD 标签风格）。 */
    val labelEn: String
        get() = when (this) {
            VIDEO_NEON -> "VIDEO NEON"
            NCITY_HUD -> "NIGHT CITY HUD"
        }

    companion object {
        /** 持久化解析（fail-closed）：未知 / 空 / 损坏值回落默认档 VIDEO_NEON。 */
        fun parse(raw: String?): CyberpunkSkin =
            entries.firstOrNull { it.key == raw } ?: VIDEO_NEON
    }
}
