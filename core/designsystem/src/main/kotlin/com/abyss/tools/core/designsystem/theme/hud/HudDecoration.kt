package com.abyss.tools.core.designsystem.theme.hud

/**
 * N-UI-008 §2.3 · HUD 装饰文案规格。
 *
 * 装饰文案治理（N-UI-001 / UI 文案预算对齐）：
 *  - 语义文案（「检查补丁更新」等）→ strings.xml / 朗读 ✅
 *  - **HUD 装饰（本文件冻结串）→ Canvas / Compose 绘制，不进
 *    strings.xml、不参与 UI 文案预算计数、不参与朗读**（AC-3）；
 *  - 用户数据（温度 / 时间 / 真实任务名）→ 正常数据绑定。
 *
 * 装饰串改用通用战术术语（§8 IP 规避替换表：不复刻游戏专有词）。
 * 门禁：tools/hud_decoration_lint.py 冻结镜像 + `strings.xml` 零出现
 * 断言（装饰层统一 `clearAndSetSemantics { }`、`contentDescription = null`）。
 *
 * @param density 小字密度（0 = 全关；1 = 全量）。缺省 1 —— 设置卡预览与
 * 全局装饰层按此单一旋钮控制，不做逐串开关。
 */
data class HudDecorationSpec(
    val density: Float = 1f,
) {
    init {
        require(density in 0f..1f) { "hud decoration density must be within 0f..1f" }
    }
}

/**
 * HUD 装饰串冻结表（§2.3 + §8 替换表落库值）。
 *
 * 与 tools/hud_decoration_lint.py 的 [FROZEN_DECOR_MARKERS] 三源同值
 * （改串须三处同批：本表 / 门禁冻结表 / HudThemeTest 快照）。
 */
object HudDecor {
    /** 左簇微码（通用系统语汇，非游戏专有词）。 */
    const val MICROCODE = "//SYS.ABYSS_HUD_V1"

    /** 区域状态（替换原「ZONE DANGER」为通用警示语义）。 */
    const val ZONE_ACTIVE = "ZONE ACTIVE"

    /** 链路状态（替换原「FLATLINED / CALL」族）。 */
    const val LINK = "LINK"

    /** 节点标识（通用战术术语）。 */
    const val NODE = "NODE-07"

    /** 握手状态（通用战术术语）。 */
    const val HANDSHAKE = "HANDSHAKE"

    /** 零遥测声明（替换原「NO DATA / RIO DATA」族）。 */
    const val NO_TELEMETRY = "NO TELEMETRY"

    /** 空缓冲（同上替换族）。 */
    const val BUFFER_EMPTY = "BUFFER EMPTY"

    /** 装饰性读数（明示非真实遥测 —— 仅 Canvas 绘制，不绑定数据）。 */
    const val READOUT = "84 40"

    /**
     * N-UI-009 §4.4 · 主题转场状态串（开启）：幕布全黑保持期绘制。
     *
     * 新增转场装饰串只允许 `THEME ONLINE` / `THEME OFFLINE`，且必须三源
     * 同批冻结：本表 / `tools/hud_decoration_lint.py` / `HudThemeTest`。
     */
    const val THEME_ONLINE = "THEME ONLINE"

    /** N-UI-009 §4.4 · 主题转场状态串（关闭）。三源冻结同 [THEME_ONLINE]。 */
    const val THEME_OFFLINE = "THEME OFFLINE"

    /** 冻结装饰串全集（门禁镜像源）。 */
    val ALL_MARKERS: List<String> = listOf(
        MICROCODE, ZONE_ACTIVE, LINK, NODE, HANDSHAKE, NO_TELEMETRY, BUFFER_EMPTY, READOUT,
        THEME_ONLINE, THEME_OFFLINE,
    )
}
