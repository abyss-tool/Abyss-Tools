package com.abyss.tools.core.common.disguise

import com.abyss.tools.core.common.Capability

/**
 * 伪装策略路由内核（N-DSG-001，纯 JVM、可单测）——《深渊工具 · 伪装四件套
 * 多路方案与 Android 8~16 兼容矩阵研究报告》第六章「策略路由设计」的代码化。
 *
 * 把「每件套多路」建模为 [DisguiseRoute]：每条路由自报套件、可达层、所需
 * 能力、持久性、恢复代价与 OEM 兼容提示；由 [RoutePlanner] 纯函数按能力
 * 快照与用户偏好选出一条主路 + 有界降级链；执行仍统一走既有 VerifiedAction，
 * 结果只写 [EffectJudgement] 判定的 [EffectVerdict] 与状态事实位。
 *
 * 工程纪律：纯 Kotlin 零 Android 依赖（AGENTS.md 模块纪律 5），与
 * ShizukuCommands / DisguiseModes 同层可单测。元数据即事实 ——「可达层只在
 * 有验证证据时计分」（见 [RouteContext.verifiedLayers]），不做「自洽即满分」。
 */
enum class DisguiseSuite(val label: String) {
    BATTERY("电量"),
    MODEL("机型"),
    SIGNAL("信号"),
    LOCATION("定位"),
}

/**
 * 可达层（报告第五章「可达层」三分）：
 *  - [R] 真实系统态：存在系统消费方，App 读数会变（dumpsys battery /
 *    addTestProvider / CarrierConfig override / 连接性真开关）；
 *  - [C] 配置写入：值写进系统表，但消费方未必存在，只有自洽回读（Settings 名）；
 *  - [P] 仅像素 / 档案：只影响本应用渲染或导出文件，零系统真值写入。
 *
 * [rank] 仅用于排序：R > C > P。
 */
enum class EffectLayer(val code: String, val rank: Int, val label: String) {
    P("P", 0, "仅像素 / 档案"),
    C("C", 1, "配置写入"),
    R("R", 2, "真实系统态"),
}

/**
 * 恢复代价。决定「一键恢复」是否需要写回原值：
 * [needsRestore] = true 的动作进入会话账本逆序恢复计划（[SessionLedger]）。
 */
enum class RecoveryKind(val label: String, val rank: Int, val needsRestore: Boolean) {
    /** 读原值写回（未设则删除），恢复最对称。 */
    REVERSIBLE_WRITE("读原值写回", 0, true),

    /** 会话级自动失效，无需恢复动作。 */
    SESSION_ONLY("会话级自动失效", 1, false),

    /** 移除本应用叠加视图。 */
    REMOVE_VIEW("移除叠加视图", 2, true),

    /** 交还系统页手动恢复，本应用不写回。 */
    MANUAL_HANDOFF("交还系统页手动恢复", 3, false),
}

/**
 * 伪装路由枚举（报告第六章「策略枚举与选择键」）。
 *
 * 每条路由携带静态元数据：套件、可达层、所需能力、持久性、恢复代价、OEM
 * 黑名单、是否需要当次确认（[needsConfirm]）。`tools/route_metadata_lint.py`
 * （N-DSG-001 静态门禁）按本表逐条校验元数据齐全，缺失即 CI 红 —— 防止
 * 「新增一路却漏报恢复代价」式漂移。
 *
 * 命名纪律：`套件_路径` 形态，与 [suite] 一一对应。
 */
enum class DisguiseRoute(
    val suite: DisguiseSuite,
    val maxLayer: EffectLayer,
    val requires: Set<Capability>,
    val persistent: Boolean,
    val recovery: RecoveryKind,
    val oemBlacklist: Set<String> = emptySet(),
    /**
     * 是否需用户当次确认才执行。报告第六章：真断网路由「永远需要当次确认，
     * 且不参与自动降级链，只能被显式锁定」。缺省 false；[SIGNAL_REAL_CONNECTIVITY]
     * 为 true，由 `tools/route_metadata_lint.py` 哨兵钉住。
     */
    val needsConfirm: Boolean = false,
) {
    // ── 电量（报告第四章「电量多路」）
    BATTERY_DUMPSYS(
        suite = DisguiseSuite.BATTERY,
        maxLayer = EffectLayer.R,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    BATTERY_DEMO(
        suite = DisguiseSuite.BATTERY,
        maxLayer = EffectLayer.P,
        requires = emptySet(),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    BATTERY_OVERLAY(
        suite = DisguiseSuite.BATTERY,
        maxLayer = EffectLayer.P,
        requires = setOf(Capability.OVERLAY),
        persistent = false,
        recovery = RecoveryKind.REMOVE_VIEW,
    ),
    // ── 机型（报告第四章「机型多路」）
    MODEL_SETTINGS_NAMES(
        suite = DisguiseSuite.MODEL,
        maxLayer = EffectLayer.C,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    MODEL_SETTINGS_DEEPLINK(
        suite = DisguiseSuite.MODEL,
        maxLayer = EffectLayer.C,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    MODEL_PROFILE_EXPORT(
        suite = DisguiseSuite.MODEL,
        maxLayer = EffectLayer.P,
        requires = emptySet(),
        persistent = false,
        recovery = RecoveryKind.MANUAL_HANDOFF,
    ),
    // ── 信号（报告第四章「信号多路」；CarrierConfig shell 在三星等机型被服务端拒）
    SIGNAL_CARRIER_CONFIG_SHELL(
        suite = DisguiseSuite.SIGNAL,
        maxLayer = EffectLayer.R,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
        oemBlacklist = setOf("samsung"),
    ),
    SIGNAL_CARRIER_CONFIG_DELEGATE(
        suite = DisguiseSuite.SIGNAL,
        maxLayer = EffectLayer.R,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    SIGNAL_DEMO_NETWORK(
        suite = DisguiseSuite.SIGNAL,
        maxLayer = EffectLayer.P,
        requires = emptySet(),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    SIGNAL_OVERLAY_ART(
        suite = DisguiseSuite.SIGNAL,
        maxLayer = EffectLayer.P,
        requires = setOf(Capability.OVERLAY),
        persistent = false,
        recovery = RecoveryKind.REMOVE_VIEW,
    ),
    SIGNAL_REAL_CONNECTIVITY(
        suite = DisguiseSuite.SIGNAL,
        maxLayer = EffectLayer.R,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
        needsConfirm = true,
    ),
    // ── 定位（报告第四章「定位多路」）
    LOCATION_TEST_PROVIDER(
        suite = DisguiseSuite.LOCATION,
        maxLayer = EffectLayer.R,
        requires = setOf(Capability.SHIZUKU_SHELL),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    LOCATION_DEVELOPER_HANDOFF(
        suite = DisguiseSuite.LOCATION,
        maxLayer = EffectLayer.P,
        requires = emptySet(),
        persistent = false,
        recovery = RecoveryKind.MANUAL_HANDOFF,
    ),
    LOCATION_DEMO_ICON(
        suite = DisguiseSuite.LOCATION,
        maxLayer = EffectLayer.P,
        requires = emptySet(),
        persistent = false,
        recovery = RecoveryKind.REVERSIBLE_WRITE,
    ),
    ;

    /** 该路由是否可在给定能力集下放行（超集判定，与功能放行同一公式）。 */
    fun availableWith(capabilities: Set<Capability>): Boolean = capabilities.containsAll(requires)

    /** 是否被 OEM 黑名单排除（大小写不敏感，黑名单为空则恒定放行）。 */
    fun blockedFor(oem: String?): Boolean = oem != null && oem.lowercase() in oemBlacklist

    companion object {
        /** 按套件分组的路由（UI 与测试共用）。 */
        fun bySuite(suite: DisguiseSuite): List<DisguiseRoute> =
            DisguiseRoute.entries.filter { it.suite == suite }
    }
}
