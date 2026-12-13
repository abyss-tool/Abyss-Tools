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

/**
 * N-UI-008 §17 · 双语章节微标签冻结映射（装饰层，不进无障碍树）。
 *
 * 参考图三「中文主标题 + 英文全大写副标」语汇的收口：键 = 既有
 * [SectionHeader][com.abyss.tools.core.designsystem.component.SectionHeader]
 * 中文标题字面量，值 = 英文全大写微标签；HUD 章节头把命中项并入「//」
 * 前缀微码（如 `// QUICK TOOLS`），中文标题保持朗读语义。
 *
 * 纪律（与 [HudDecor] 冻结串同构）：
 *  - **装饰文案**：零 `strings.xml`、不参与文案预算、不参与朗读
 *    （消费处 `clearAndSetSemantics`）；
 *  - **三源同值**：本表 / `tools/hud_decoration_lint.py` 的
 *    `FROZEN_SECTION_EN` / `HudThemeTest` 快照 —— 改映射须三处同批；
 *  - **fail-closed**：未登记标题 [sectionEn] 回落 `null`，调用方不渲染
 *    英文微标（保持纯「//」前缀，杜绝逐页散落英文字面量）。
 */
val SECTION_EN: Map<String, String> = mapOf(
    "快捷工具" to "QUICK TOOLS",
    "补丁更新" to "PATCH UPDATE",
    "伪装模式" to "DISGUISE MODE",
    "实时预览" to "LIVE PREVIEW",
    "会话日志" to "SESSION LOG",
    "任务列表" to "TASK LIST",
    "任务队列" to "TASK QUEUE",
    "搜索结果" to "SEARCH RESULTS",
    "内存" to "MEMORY USAGE",
    "耗电排行" to "POWER RANKING",
    "电量趋势" to "BATTERY TREND",
    "电源与性能" to "POWER & PERFORMANCE",
    "自动防护" to "AUTO GUARD",
    "深度查杀" to "DEEP SWEEP",
    "用户空间" to "USER SPACE",
    "我的插件" to "MY PLUGINS",
    "插件生态" to "PLUGIN ECOSYSTEM",
    "配置与插件备份" to "CONFIG BACKUP",
    "脚本库" to "SCRIPT LIBRARY",
    "APK 资料库" to "APK LIBRARY",
    "资产盘点" to "ASSET AUDIT",
    "诊断" to "DIAGNOSTICS",
    "显示与外观" to "DISPLAY & APPEARANCE",
    "隐私与管控" to "PRIVACY & CONTROL",
)

/** 双语微标签 fail-closed 查询：未登记标题 → `null`（不渲染英文微标）。 */
fun sectionEn(title: String): String? = SECTION_EN[title]
