package com.abyss.tools.core.designsystem.theme.hud

import com.abyss.tools.core.designsystem.theme.CyberpunkAccent
import java.util.Locale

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

    // ── §28 视频贴近重构 · 新增装饰词（不入 ALL_MARKERS 冻结表；与冻结串
    //    同治理：只在本绘制层持有、零 strings.xml、不参与朗读 / 文案预算）──

    /** §28 区域牌前缀（区域牌 = `"ZONE : " + 强调色档 zoneEn`，随档换装）。 */
    const val ZONE = "ZONE"

    /** §28 区域牌分隔（前缀 : 区域名）。 */
    const val ZONE_SEP = " : "

    /** §28 启动文本第二行：握手 → 链路（冻结串 HANDSHAKE / LINK 拼接）。 */
    const val BOOT_LINK = "//"

    /** §28 动作项括号 —— 左（《 全角左书名号，参考视频「《数据搜索器》」语汇）。 */
    const val BRACKET_OPEN = "《"

    /** §28 动作项括号 —— 右（》 全角右书名号）。 */
    const val BRACKET_CLOSE = "》"

    /** §28 读数条括号标签（参考视频「【电池状态】」括号语汇；本层不读真实
     *  遥测，标签明示为链路读数而非电池状态）。 */
    const val TAG_OPEN = "【"

    /** §28 读数条括号标签右括号。 */
    const val TAG_CLOSE = "】"

    /** §28 十六进制转储截断标记（超过 [HUD_HEX_DUMP_MAX_BYTES] 字节时尾缀）。 */
    const val HEX_MORE = " .."
}

/**
 * §28 区域牌：`"ZONE : DANGER"` 形态（前缀 + 当前强调色档的区域名）。
 * 纯函数（JVM 单测锚点）；随 [CyberpunkAccent] 档位换装。
 */
fun hudZoneTag(accent: CyberpunkAccent): String =
    HudDecor.ZONE + HudDecor.ZONE_SEP + accent.zoneEn

/** §28 十六进制转储最多展示的字节数（参考视频区域牌下方约 6 对微码的密度；
 *  窄屏下不挤压左簇微码）。 */
const val HUD_HEX_DUMP_MAX_BYTES: Int = 8

/**
 * §28 十六进制转储：ASCII 文本逐字节 `%02X` 以空格连接（参考视频区域牌
 * 下方 `64 61 6E 67 65 72` 式微码行）。纯函数、fail-closed：空串 → 空串；
 * 非 ASCII 字节按 US-ASCII 编码落 `3F`（问号）—— 不猜测、不静默吞字；
 * 超过 [maxBytes] 字节截断并以 [HudDecor.HEX_MORE] 明示（不静默丢字）。
 */
fun hudHexDump(text: String, maxBytes: Int = HUD_HEX_DUMP_MAX_BYTES): String {
    if (text.isEmpty() || maxBytes <= 0) return ""
    val bytes = text.toByteArray(Charsets.US_ASCII)
    val head = bytes.take(maxBytes).joinToString(" ") { b ->
        String.format(Locale.ROOT, "%02X", b)
    }
    return if (bytes.size > maxBytes) head + HudDecor.HEX_MORE else head
}

/**
 * §28 顶栏双语微标签冻结映射（装饰层，不进无障碍树）。
 *
 * 键 = [com.abyss.tools.core.designsystem.glass.AbyssNavItem] 中文标签字面量，
 * 值 = 英文全大写微标签；舰坞页签（HudDock）把命中项渲染为标题下一行的
 * 微码。与 [SECTION_EN] 同纪律：零 `strings.xml`、不参与文案预算 / 朗读
 *（消费处 `clearAndSetSemantics`）；**fail-closed**：未登记标签回落 `null`，
 * 调用方不渲染英文微标（杜绝逐处散落英文字面量）。
 */
val NAV_LABEL_EN: Map<String, String> = mapOf(
    "仪表盘" to "DASHBOARD",
    "功能" to "FUNCTIONS",
    "插件" to "PLUGINS",
    "设置" to "SETTINGS",
)

/** 顶栏双语微标签 fail-closed 查询：未登记标签 → `null`（不渲染英文微标）。 */
fun navLabelEn(label: String): String? = NAV_LABEL_EN[label]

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
