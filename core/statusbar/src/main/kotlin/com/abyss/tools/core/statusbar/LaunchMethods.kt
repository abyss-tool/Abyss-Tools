package com.abyss.tools.core.statusbar

import com.abyss.tools.core.common.Capability

/**
 * N-SBAR-001 · 启动方式注册表（纯 JVM，单一事实源）。
 *
 * 「一种功能多种启动方式 + 统一兜底」的结构性内核：每项状态栏调优功能
 * 登记若干启动方式，每种方式逐条标注 ——
 *  - [LaunchMethod.required]：所需 [Capability]（与 ARC-011 能力集合同一事实源）；
 *  - [LaunchMethod.probe]：可探测性（探测不通过的方式 UI 置灰并标原因，不进尝试序列）；
 *  - [LaunchMethod.scope]：[LaunchScope] 生效范围（谁看得见 / 何时失效 / 诚实标注）；
 *  - [LaunchMethod.wired]：本批次是否已接线 —— 登记未接线的方式如实显示「规划中」，
 *    **绝不**冒充可用，也绝不进尝试序列。
 *
 * 诚实边界（ADR-021）：全部显示面只落在「本应用覆盖层像素 / 本应用通知 /
 * 本应用窗口 / 启动器小组件 / 快捷设置磁贴」；不改 SystemUI、不 Root、不 Xposed。
 */

/** 状态栏调优功能（`N-SBAR-001` §5，v2 由 5 项扩至 9 项）。 */
enum class FeatureId(val label: String) {
    NET_SPEED("网速"),
    BATTERY("电量"),
    LYRICS("歌词"),
    ABYSS_ICON("深渊图标"),
    BAR_SKIN("整体皮肤"),
    CLOCK("时钟"),
    CALENDAR("日历"),
    METRICS("实时监控"),
    CUSTOM_TEXT("自定义文字"),
    ICON_HIDING("图标隐藏"),
}

/**
 * 启动方式稳定 id。DC-023 `launch.*` 里的方式引用只认这些名字，
 * 未知名字 fail-closed 拒绝（给人话错误，不静默丢弃）。
 */
enum class MethodId {
    /** 应用内自绘覆盖层（TYPE_APPLICATION_OVERLAY）。 */
    OVERLAY_BAR,
    /** 常驻通知内容行（通知区）。 */
    NOTIFICATION_ROW,
    /** 通知小图标（状态栏系统图标位）。 */
    NOTIFICATION_SMALL_ICON,
    /** 应用内实时条（本应用功能页内）。 */
    IN_APP_BAR,
    /** 启动器桌面小组件。 */
    LAUNCHER_WIDGET,
    /** 快捷设置磁贴（触发入口 + Android 10 起副标题）。 */
    QS_TILE,
    /** 深链 abyss://statusbar（触发入口）。 */
    DEEP_LINK,
    /** 桌面固定快捷方式（触发入口）。 */
    PINNED_SHORTCUT,
    /** 媒体会话（需通知访问授权，见 ADR-021 D-3）。 */
    MEDIA_SESSION,
    /** 本地 .lrc 歌词导入。 */
    LOCAL_LRC,
    /** 电池粘性广播。 */
    BATTERY_BROADCAST,
    /** TrafficStats 网速采样。 */
    TRAFFIC_STATS,
    /** Shizuku appops 授予悬浮窗。 */
    SHIZUKU_APPOPS_OVERLAY,
    /** Shizuku dumpsys netstats 数据增强。 */
    SHIZUKU_NETSTATS,
    /** Shizuku settings put secure icon_blacklist（实验）。 */
    SHIZUKU_ICON_BLACKLIST,
    /** 设备所有者隐藏状态栏（Android 14+）。 */
    DEVICE_OWNER_HIDE_BAR,
    /** WorkManager 周期刷新（刷新通知 / 小组件）。 */
    WORKMANAGER_REFRESH,
}

/** 方式类别：显示面 / 数据源 / 触发入口 / 授权辅助。 */
enum class MethodKind(val label: String) {
    DISPLAY("显示面"),
    DATA("数据源"),
    TRIGGER("触发入口"),
    AUTH("授权辅助"),
}

/** 可探测性种类：Android 侧按此逐项探测并回填 [MethodProbe]。 */
enum class ProbeKind {
    ALWAYS,
    OVERLAY_GRANTED,
    NOTIFICATION_CHANNEL,
    WIDGET_INSTANCES,
    TILE_ADDED,
    LISTENER_ENABLED,
    LRC_FILE,
    BROADCAST,
    TRAFFIC_SUPPORTED,
    SHORTCUT_SUPPORT,
    DEEPLINK_RESOLVER,
    SHIZUKU_BINDER,
    DEVICE_OWNER,
    /** N-SBAR-002：覆盖层几何可探测（[LaunchRegistry] 的覆盖层额外闸门，见 `planLaunch` ⓪）。 */
    OVERLAY_GEOMETRY,
    /** N-SBAR-002：状态栏覆盖层所有权空闲或归本功能（单活）。 */
    OVERLAY_OWNER_FREE,
}

/** 探测结果：[ok] 为 false 时 [reason] 必须是人话（UI 逐条展示，禁止静默吞错）。 */
data class MethodProbe(val id: MethodId, val ok: Boolean, val reason: String = "")

/**
 * 生效范围的诚实声明（与 SHL-009 的 EffectScope 同构，但落在纯 JVM 内核 ——
 * `:core:statusbar` 不依赖 `:core:shell`（Android library），Android 侧再映射）。
 */
data class LaunchScope(
    /** 改了什么：本应用覆盖层像素 / 本应用通知 / 仅触发。 */
    val target: String,
    /** 谁看得见。 */
    val visibleTo: List<String>,
    /** 失效条件；为空 = 声称「永不失效」，fail-closed 拒绝构造。 */
    val invalidatedBy: Set<String>,
    /** 是否需要前台服务守护。 */
    val needsGuard: Boolean,
    /** 一句话诚实标注。 */
    val honestLabel: String,
) {
    init {
        // fail-closed：失效条件为空 = 声称「永不失效」，那是在撒谎
        require(invalidatedBy.isNotEmpty()) { "LaunchScope.invalidatedBy 不能为空：$honestLabel" }
        require(visibleTo.isNotEmpty()) { "LaunchScope.visibleTo 不能为空：$honestLabel" }
        require(honestLabel.isNotBlank()) { "LaunchScope.honestLabel 不能为空" }
    }
}

data class LaunchMethod(
    val id: MethodId,
    val label: String,
    val kind: MethodKind,
    val required: Set<Capability>,
    val probe: ProbeKind,
    val scope: LaunchScope,
    /** 本批次是否已接线；false = 登记未接线（规划中）。 */
    val wired: Boolean,
    /** 实验性方式：默认不进任何策略序列，须用户显式选择。 */
    val experimental: Boolean = false,
)

/** 探测失败时的统一人话（注册表唯一出处，UI 与单测共用）。 */
object ProbeReasons {
    fun text(kind: ProbeKind): String = when (kind) {
        ProbeKind.ALWAYS -> "随时可用"
        ProbeKind.OVERLAY_GRANTED -> "缺少悬浮窗授权"
        ProbeKind.NOTIFICATION_CHANNEL -> "通知渠道已关闭或应用通知被屏蔽"
        ProbeKind.WIDGET_INSTANCES -> "尚未在桌面添加小组件"
        ProbeKind.TILE_ADDED -> "尚未把磁贴拖入快捷设置"
        ProbeKind.LISTENER_ENABLED -> "未授予通知访问（歌词需读取媒体会话）"
        ProbeKind.LRC_FILE -> "未导入本地歌词文件"
        ProbeKind.BROADCAST -> "系统未提供电池广播"
        ProbeKind.TRAFFIC_SUPPORTED -> "本机不支持流量计数"
        ProbeKind.SHORTCUT_SUPPORT -> "当前桌面不支持固定快捷方式"
        ProbeKind.DEEPLINK_RESOLVER -> "深链入口未注册"
        ProbeKind.SHIZUKU_BINDER -> "Shizuku 未运行或未授权"
        ProbeKind.DEVICE_OWNER -> "本应用不是设备所有者"
        ProbeKind.OVERLAY_GEOMETRY -> "状态栏几何不可用，覆盖层无法定位"
        ProbeKind.OVERLAY_OWNER_FREE -> "信号显示伪装已占用状态栏覆盖层"
    }

    /** R0 单活所有权被占用（UI 与台账共用的人话）。 */
    const val OVERLAY_OWNER_BUSY = "信号显示伪装已占用状态栏覆盖层，已改用其它显示面"

    const val NOT_WIRED = "本批次未接线（规划中）"
}

/**
 * 注册表：功能 → 显示面 / 数据源 / 触发入口的权威映射。
 *
 * 不变量（init 期断言，单测再守一遍）：
 *  1. 方式 id 全局唯一；
 *  2. 每项功能登记的**已接线**方式 ≥ 3（spec FR-LCH-001 的硬底线）；
 *  3. 可显示面必须登记在至少一项功能上，数据源 / 触发入口必须被某功能引用。
 */
object LaunchRegistry {

    private val OV = Capability.OVERLAY
    private val SH = Capability.SHIZUKU_SHELL
    private val DO = setOf(Capability.DHIZUKU_ACTIVE, Capability.DEVICE_ADMIN_ACTIVE)

    // ── 生效范围（代码常量：不随契约导入导出，主题包无法篡改生效声明）────
    private val SCOPE_OVERLAY = LaunchScope(
        target = "本应用覆盖层像素",
        visibleTo = listOf("截图", "屏幕共享", "本机肉眼"),
        // N-SBAR-002：几何 / 重叠裁决失效与所有权被占用同样是失效条件（不登记 = 声称永不失效）
        invalidatedBy = setOf(
            "进程被杀", "悬浮窗撤销", "锁屏与下拉面板不显示",
            "几何与重叠裁决失效", "覆盖层所有权被占用",
        ),
        needsGuard = true,
        honestLabel = "仅本应用覆盖层，非系统状态栏修改",
    )
    private val SCOPE_NOTIFICATION = LaunchScope(
        target = "本应用通知",
        visibleTo = listOf("通知区", "状态栏小图标位"),
        invalidatedBy = setOf("通知渠道关闭", "用户划掉通知", "进程被杀"),
        needsGuard = false,
        honestLabel = "仅本应用通知，非系统状态栏修改",
    )
    private val SCOPE_IN_APP = LaunchScope(
        target = "本应用窗口内实时条",
        visibleTo = listOf("本应用功能页"),
        invalidatedBy = setOf("离开功能页"),
        needsGuard = false,
        honestLabel = "仅本应用页面内可见，非系统状态栏修改",
    )
    private val SCOPE_WIDGET = LaunchScope(
        target = "启动器小组件",
        visibleTo = listOf("桌面小组件位"),
        invalidatedBy = setOf("小组件被移除", "桌面被替换", "进程被杀"),
        needsGuard = false,
        honestLabel = "仅桌面小组件，非系统状态栏修改",
    )
    private val SCOPE_TILE = LaunchScope(
        target = "快捷设置磁贴",
        visibleTo = listOf("快捷设置面板"),
        invalidatedBy = setOf("磁贴被移除", "系统限制后台监听"),
        needsGuard = false,
        honestLabel = "仅快捷设置磁贴，非系统状态栏修改",
    )
    private val SCOPE_DATA = LaunchScope(
        target = "数据源（不产生显示面）",
        visibleTo = listOf("无"),
        invalidatedBy = setOf("授权撤销", "会话结束", "文件删除"),
        needsGuard = false,
        honestLabel = "数据源，不直接显示",
    )
    private val SCOPE_TRIGGER = LaunchScope(
        target = "触发入口（不产生显示面）",
        visibleTo = listOf("无"),
        invalidatedBy = setOf("入口被移除"),
        needsGuard = false,
        honestLabel = "仅入口，不直接显示",
    )
    private val SCOPE_SYSTEM_CONFIG = LaunchScope(
        target = "系统配置项（SystemUI 已有开关）",
        visibleTo = listOf("系统界面", "第三方应用"),
        invalidatedBy = setOf("OEM 回写", "重启", "Shizuku 掉线"),
        needsGuard = true,
        honestLabel = "写系统配置项，部分机型无效或重启失效",
    )

    val methods: List<LaunchMethod> = listOf(
        LaunchMethod(
            MethodId.OVERLAY_BAR, "自绘覆盖层", MethodKind.DISPLAY, setOf(OV),
            ProbeKind.OVERLAY_GRANTED, SCOPE_OVERLAY, wired = true,
        ),
        LaunchMethod(
            MethodId.NOTIFICATION_ROW, "通知内容行", MethodKind.DISPLAY, emptySet(),
            ProbeKind.NOTIFICATION_CHANNEL, SCOPE_NOTIFICATION, wired = true,
        ),
        LaunchMethod(
            MethodId.NOTIFICATION_SMALL_ICON, "通知小图标", MethodKind.DISPLAY, emptySet(),
            ProbeKind.NOTIFICATION_CHANNEL, SCOPE_NOTIFICATION, wired = true,
        ),
        LaunchMethod(
            MethodId.IN_APP_BAR, "应用内实时条", MethodKind.DISPLAY, emptySet(),
            ProbeKind.ALWAYS, SCOPE_IN_APP, wired = true,
        ),
        LaunchMethod(
            MethodId.LAUNCHER_WIDGET, "桌面小组件", MethodKind.DISPLAY, emptySet(),
            ProbeKind.WIDGET_INSTANCES, SCOPE_WIDGET, wired = true,
        ),
        LaunchMethod(
            MethodId.QS_TILE, "快捷磁贴", MethodKind.TRIGGER, emptySet(),
            ProbeKind.TILE_ADDED, SCOPE_TILE, wired = true,
        ),
        LaunchMethod(
            MethodId.DEEP_LINK, "深链入口", MethodKind.TRIGGER, emptySet(),
            ProbeKind.DEEPLINK_RESOLVER, SCOPE_TRIGGER, wired = false,
        ),
        LaunchMethod(
            MethodId.PINNED_SHORTCUT, "桌面快捷方式", MethodKind.TRIGGER, emptySet(),
            ProbeKind.SHORTCUT_SUPPORT, SCOPE_TRIGGER, wired = false,
        ),
        // 官方口径：MediaSessionManager.getActiveSessions 需 MEDIA_CONTENT_CONTROL（签名级
        // 权限，第三方不可得），或本应用是「已启用的通知监听服务」—— 免权限拿不到会话。
        LaunchMethod(
            MethodId.MEDIA_SESSION, "媒体会话", MethodKind.DATA, emptySet(),
            ProbeKind.LISTENER_ENABLED, SCOPE_DATA, wired = true,
        ),
        LaunchMethod(
            MethodId.LOCAL_LRC, "本地歌词", MethodKind.DATA, emptySet(),
            ProbeKind.LRC_FILE, SCOPE_DATA, wired = true,
        ),
        LaunchMethod(
            MethodId.BATTERY_BROADCAST, "电池广播", MethodKind.DATA, emptySet(),
            ProbeKind.BROADCAST, SCOPE_DATA, wired = true,
        ),
        LaunchMethod(
            MethodId.TRAFFIC_STATS, "流量计数", MethodKind.DATA, emptySet(),
            ProbeKind.TRAFFIC_SUPPORTED, SCOPE_DATA, wired = true,
        ),
        LaunchMethod(
            MethodId.SHIZUKU_APPOPS_OVERLAY, "Shizuku 授予悬浮窗", MethodKind.AUTH, setOf(SH),
            ProbeKind.SHIZUKU_BINDER, SCOPE_TRIGGER, wired = false,
        ),
        LaunchMethod(
            MethodId.SHIZUKU_NETSTATS, "Shizuku 流量增强", MethodKind.DATA, setOf(SH),
            ProbeKind.SHIZUKU_BINDER, SCOPE_DATA, wired = false,
        ),
        LaunchMethod(
            MethodId.SHIZUKU_ICON_BLACKLIST, "系统图标隐藏", MethodKind.DISPLAY, setOf(SH),
            ProbeKind.SHIZUKU_BINDER, SCOPE_SYSTEM_CONFIG, wired = true, experimental = true,
        ),
        LaunchMethod(
            MethodId.DEVICE_OWNER_HIDE_BAR, "设备所有者隐藏状态栏", MethodKind.DISPLAY, DO,
            ProbeKind.DEVICE_OWNER, SCOPE_SYSTEM_CONFIG, wired = false, experimental = true,
        ),
        LaunchMethod(
            MethodId.WORKMANAGER_REFRESH, "周期刷新", MethodKind.DISPLAY, emptySet(),
            ProbeKind.ALWAYS, SCOPE_NOTIFICATION, wired = false,
        ),
    )

    /** 功能 → 可承载它的显示面（顺序即默认尝试序，UI 可按用户排序覆盖）。 */
    private val display: Map<FeatureId, List<MethodId>> = mapOf(
        FeatureId.NET_SPEED to listOf(
            MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR,
            MethodId.LAUNCHER_WIDGET, MethodId.WORKMANAGER_REFRESH,
        ),
        FeatureId.BATTERY to listOf(
            MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR,
            MethodId.LAUNCHER_WIDGET,
        ),
        FeatureId.LYRICS to listOf(
            MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR,
            MethodId.LAUNCHER_WIDGET,
        ),
        FeatureId.ABYSS_ICON to listOf(
            MethodId.NOTIFICATION_SMALL_ICON, MethodId.OVERLAY_BAR, MethodId.IN_APP_BAR,
            MethodId.LAUNCHER_WIDGET,
        ),
        FeatureId.BAR_SKIN to listOf(
            MethodId.OVERLAY_BAR, MethodId.IN_APP_BAR, MethodId.LAUNCHER_WIDGET,
            MethodId.NOTIFICATION_ROW,
        ),
        FeatureId.CLOCK to listOf(
            MethodId.OVERLAY_BAR, MethodId.IN_APP_BAR, MethodId.LAUNCHER_WIDGET,
            MethodId.NOTIFICATION_ROW, MethodId.QS_TILE,
        ),
        FeatureId.CALENDAR to listOf(
            MethodId.OVERLAY_BAR, MethodId.IN_APP_BAR, MethodId.LAUNCHER_WIDGET,
            MethodId.NOTIFICATION_ROW,
        ),
        FeatureId.METRICS to listOf(
            MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR,
            MethodId.LAUNCHER_WIDGET, MethodId.QS_TILE,
        ),
        FeatureId.CUSTOM_TEXT to listOf(
            MethodId.OVERLAY_BAR, MethodId.NOTIFICATION_ROW, MethodId.IN_APP_BAR,
            MethodId.LAUNCHER_WIDGET, MethodId.QS_TILE,
        ),
        FeatureId.ICON_HIDING to listOf(
            MethodId.SHIZUKU_ICON_BLACKLIST, MethodId.DEVICE_OWNER_HIDE_BAR,
            MethodId.OVERLAY_BAR,
        ),
    )

    /**
     * 功能 → 数据依赖（每项依赖是一列候选数据源，按序取第一个可用的；
     * 整列都不可用 = 该功能无数据源，不进尝试序列并给出人话原因）。
     */
    private val data: Map<FeatureId, List<List<MethodId>>> = mapOf(
        FeatureId.NET_SPEED to listOf(listOf(MethodId.TRAFFIC_STATS, MethodId.SHIZUKU_NETSTATS)),
        FeatureId.BATTERY to listOf(listOf(MethodId.BATTERY_BROADCAST)),
        FeatureId.METRICS to listOf(listOf(MethodId.BATTERY_BROADCAST), listOf(MethodId.TRAFFIC_STATS)),
        FeatureId.LYRICS to listOf(listOf(MethodId.MEDIA_SESSION)),
        FeatureId.CLOCK to emptyList(),
        FeatureId.CALENDAR to emptyList(),
        FeatureId.CUSTOM_TEXT to emptyList(),
        FeatureId.ABYSS_ICON to emptyList(),
        FeatureId.BAR_SKIN to emptyList(),
        FeatureId.ICON_HIDING to emptyList(),
    )

    /**
     * 功能 → 可选增强源（不构成硬依赖：可用则启用，不可用不影响功能放行）。
     * 例：歌词的本地 .lrc —— 媒体会话自带歌词元数据时不需它，没有时由它补上同步歌词。
     */
    private val enhancers: Map<FeatureId, List<MethodId>> = mapOf(
        FeatureId.LYRICS to listOf(MethodId.LOCAL_LRC),
    )

    private val byId: Map<MethodId, LaunchMethod> = methods.associateBy { it.id }

    init {
        require(byId.size == methods.size) {
            "启动方式 id 重复：${methods.groupBy { it.id }.filterValues { it.size > 1 }.keys}"
        }
        FeatureId.entries.forEach { feature ->
            val ids = display.getValue(feature)
            require(ids.size >= MIN_METHODS_PER_FEATURE) {
                "${feature.name} 登记的显示面不足 $MIN_METHODS_PER_FEATURE 种：${ids.size}"
            }
            require(ids.distinct() == ids && ids.all { it in byId }) { "${feature.name} 显示面登记漂移" }
            require(methodsFor(ids).none { it.kind != MethodKind.DISPLAY && it.kind != MethodKind.TRIGGER }) {
                "${feature.name} 把非显示面登记成了显示面"
            }
            // 硬底线：每项功能此刻至少有一种真正可用的显示面（登记未接线不得冒充可用）
            require(wiredCount(feature) >= 1) { "${feature.name} 没有任何已接线的显示面" }
        }
        val referenced = display.values.flatten() + data.values.flatten().flatten() + enhancers.values.flatten()
        // 显示面与数据源必须被某项功能引用；授权辅助与全局触发入口（深链 / 快捷方式）按整功能登记
        methods.filter { it.kind == MethodKind.DISPLAY || it.kind == MethodKind.DATA }.forEach { m ->
            require(m.id in referenced) { "启动方式 ${m.id} 未被任何功能引用（注册表漂移）" }
        }
    }

    const val MIN_METHODS_PER_FEATURE = 3

    fun method(id: MethodId): LaunchMethod = byId.getValue(id)

    fun methodsFor(ids: List<MethodId>): List<LaunchMethod> = ids.map(::method)

    /** 某功能已接线的显示面数量（单测逐功能钉死，规格表如实登记）。 */
    fun wiredCount(feature: FeatureId): Int = displaysOf(feature).count { method(it).wired }

    /** 某功能登记的全部显示面（已接线在前未接线在后，次序稳定）。 */
    fun displaysOf(feature: FeatureId): List<MethodId> = display.getValue(feature)

    /** 某功能的可选增强源。 */
    fun enhancersOf(feature: FeatureId): List<MethodId> = enhancers[feature] ?: emptyList()

    /** 某功能的数据依赖列。 */
    fun dataOf(feature: FeatureId): List<List<MethodId>> = data.getValue(feature)

    /** 某功能可选触发入口（已接线 + 登记未接线全部列出，UI 如实展示）。 */
    fun triggersOf(feature: FeatureId): List<MethodId> =
        displaysOf(feature).filter { method(it).kind == MethodKind.TRIGGER }

    /** 磁贴副标题可承载的功能（Android 10 起副标题，其余版本仅标题）。 */
    fun supportsTileSubtitle(feature: FeatureId): Boolean =
        MethodId.QS_TILE in displaysOf(feature)

    /** 全部已接线显示面（默认策略 AUTO_FALLBACK 的初始顺序即注册表顺序）。 */
    fun defaultOrder(feature: FeatureId): List<MethodId> = displaysOf(feature)
}
