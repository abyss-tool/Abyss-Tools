package com.abyss.tools.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * ═══════════════════════════════════════════════════════════════════
 *  赛博强调色契约（ARC-014 M3 D-13 → FEAT-046 → 合并批次）
 * ═══════════════════════════════════════════════════════════════════
 *
 * 合并批次（赛博朋克2077 = 深渊HUD主线）：本枚举是合并后唯一主题的
 * 强调色契约 —— 义眼红 / 霓虹青 / 荧光黄三档，经 `LocalCyberpunkAccent`
 * 下发，由 `hudColorScheme(accent)`（core:designsystem theme/hud）线族
 * 换装承载（近黑骨架冻结共享，线族随强调色整档换装 + 420ms 过渡）。
 *
 * §26 三色制（用户指令「每个颜色主题只允许保留三个颜色，一个主色调，
 * 一个副色调，再加一个白色过度」）：[swatch] = 该档**主色调**；副色调
 * 与白色过渡随档冻结在 HudAccentLineFamilies（副色调 = 未轮换位常态
 * 青 / 红，白色过渡三档共用 HudTokens.White），业务页零硬编码不变。
 *
 * 随机换装（用户指令「将强调色切换改为随机界面随机触发」）：
 *  - `next()` 顺序轮换（FEAT-046 M4 单控点击轮换）随点击控制 UI 退役，
 *    由 [CyberpunkAccentRandomizer]（随机界面随机触发，App 壳观察返回栈
 *    页变更）整体替代；
 *  - [swatch] / [label] / [labelEn] 为设置页展示态消费的 token 属性
 *    （色值仍定义在 designsystem 本层，业务页零硬编码）。
 *
 * 工程纪律：
 *  - **纯 Kotlin 枚举（零 Compose 状态）**：持久化字符串经 [parse]
 *    fail-closed 收敛 —— 未知 / 损坏值一律回落 [EYE_RED]（默认档），
 *    绝不猜测（与 ThemeFlags 同源纪律）；
 *  - 存量持久化值（`theme_cyberpunk_accent` 键）原样生效，零迁移。
 */
enum class CyberpunkAccent(val key: String) {
    /** 义眼红（默认档）：HUD 线族 = 义眼红结构线 + 状态青 + 告警琥珀。 */
    EYE_RED("eye_red"),

    /** 霓虹青：HUD 线族换装 —— 结构线青，状态位与义眼红互换。 */
    NEON_CYAN("neon_cyan"),

    /** 荧光黄：HUD 线族换装 —— 结构线荧光黄，状态青保持。 */
    FLUX_YELLOW("flux_yellow");

    /** 展示态色样（≈ 线族 primary；token 层持有，业务页经此消费；
     *  §16 红艳与 HudTokens.Red 同批提纯）。 */
    val swatch: Color
        get() = when (this) {
            EYE_RED -> Color(0xFFFF0A3C)
            NEON_CYAN -> Color(0xFF00E5FF)
            FLUX_YELLOW -> Color(0xFFFCEE0A)
        }

    /** 展示态中文名（【中文】+ ALL-CAPS 英文副标，HUD 双层文案风格）。 */
    val label: String
        get() = when (this) {
            EYE_RED -> "义眼红"
            NEON_CYAN -> "霓虹青"
            FLUX_YELLOW -> "荧光黄"
        }

    /** 展示态 ALL-CAPS 英文副标（HUD 标签风格）。 */
    val labelEn: String
        get() = when (this) {
            EYE_RED -> "EYE RED"
            NEON_CYAN -> "NEON CYAN"
            FLUX_YELLOW -> "FLUX YELLOW"
        }

    /**
     * §28 区域名（中文，展示态）：强调色档 ↔ 区域状态一一对应 —— 义眼红 =
     * 危险区 / 霓虹青 = 公共区 / 荧光黄 = 限制区（通用战术术语，非游戏
     * 专有词；参考视频「区域设置」面板语汇）。设置卡「区域 // ZONE」行消费。
     */
    val zoneCn: String
        get() = when (this) {
            EYE_RED -> "危险区"
            NEON_CYAN -> "公共区"
            FLUX_YELLOW -> "限制区"
        }

    /**
     * §28 区域名（英文全大写，展示态）：页顶装饰条区域牌
     * `"ZONE : DANGER"` 与其下方十六进制转储行的数据源。
     */
    val zoneEn: String
        get() = when (this) {
            EYE_RED -> "DANGER"
            NEON_CYAN -> "PUBLIC"
            FLUX_YELLOW -> "RESTRICTED"
        }

    companion object {
        /** 持久化解析（fail-closed）：未知 / 空 / 损坏值回落默认档 EYE_RED。 */
        fun parse(raw: String?): CyberpunkAccent =
            entries.firstOrNull { it.key == raw } ?: EYE_RED
    }
}
