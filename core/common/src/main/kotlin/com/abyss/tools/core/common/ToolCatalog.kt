package com.abyss.tools.core.common

/**
 * 工具目录（导航页的数据底座）。
 *
 * 承载形态三分法（v0.8.0 大内置化重构定型）：
 *  - [ToolStatus.READY]      壳内已可用（词汇位保留；插件中心入口已于 v0.9.13
 *                            升级为底部导航「插件」独立 tab，见 FEAT-034）
 *  - [ToolStatus.BUILT_IN]   主壳内置功能 —— v0.8.0 起承载形态大迁移：除
 *                            应用构建器外的全部原重型插件（终端 / 脚本 /
 *                            沙箱 / 媒体 / 网络 / 备份）全部内置化落地真实
 *                            功能页（Shizuku Shell 终端 /
 *                            多用户隔离空间 / MediaMuxer 媒体实验室 /
 *                            netstats 流量审计 / 备份迁移；脚本实验室已于
 *                            FEAT-014 下线，继任者为 FEAT-048 anurjs），外加 v0.8.0
 *                            新增的系统控制中心（授权总管 AppOps + pm
 *                            grant/revoke）与组件工坊（黑洞时钟桌面组件）
 *  - [ToolStatus.PLUGIN]     由大插件承载 —— v0.8.0 起只保留「引擎级」重
 *                            型能力：应用构建器（旗舰）+ 病毒拦截（新）+
 *                            虚拟机（新）。曾经的六仓（终端 / Python /
 *                            沙箱 / 媒体 / 网络 / 备份）已归档
 *
 *  FRAMEWORK（框架占位）词汇位已删除：v0.10.16 目录内清零（FEAT-041）
 *  后渲染层死分支随 SHL-009 P0 一并退役 —— 占位语义统一由能力门禁
 *  （CapabilityGuardCard + fix action）表达，不再有「路线图中」状态卡。
 *
 * 分界纪律（v0.8.0 收紧）：**只有「自带完整引擎」的能力才做成插件**——
 * 构建底座（Alpine+PRoot）、病毒特征引擎（ClamAV 级）、整机虚拟机
 * （QEMU 级）；其余一律内置，避免插件中心碎片化。
 *
 * 插件承载形态分界（v0.9.13 起，FEAT-034）：**引擎级插件能力由底部导航
 * 「插件」独立 tab 承载**；工具目录只登记主壳内置 / 插件承载的工具行，
 * 不再为插件中心保留分类与入口行。
 *
 * UI-001（功能文案精简）：ToolCategory.description 与 ToolDef.summary
 * 装饰字段删除 —— 目录数据只保留 id / title / status / pluginId /
 * iconKey；状态语义经 [ToolStatus.label] 供无障碍朗读。
 *
 * FEAT-039（v0.10.2）：每条工具附带 [ToolAccess]（最小能力集合 + 多模式），
 * 仪表盘 / 功能页 / 工具详情页三处消费同一份权限矩阵（required 能力集合与
 * 《Abyss-Tools-权限矩阵.csv》逐条对齐；矩阵 display_tier 列与代码派生档位
 * 的差异属设计裁决 —— ARC-011 定稿「特殊授权（安装未知应用）与 APP_OBSERVE
 * 不升档」，故含特殊授权的工具（app-builder / linux-runtime / virus-guard）
 * 代码侧最低档位派生为 SENIOR 而非矩阵标注的 ABYSS_MAX，以 ARC-011 为准）；
 * 门禁判定唯一公式 `snapshot.allows(tool.access.required)`。
 */
enum class ToolCategory(
    val id: String,
    val title: String,
) {
    SYSTEM("system", "系统工具"),
    TERMINAL("terminal", "终端与脚本"),
    DEV("dev", "开发与构建"),
    SANDBOX("sandbox", "沙箱与多开"),
    DISGUISE("disguise", "伪装与隐私"),
    MEDIA("media", "媒体工具"),
    AUTOMATION("automation", "自动化"),
    DESKTOP("desktop", "桌面美化"),
    NETWORK("network", "网络守护"),
    DATA("data", "数据与备份"),
}

enum class ToolStatus(val label: String) {
    READY("可用"),
    BUILT_IN("内置"),
    PLUGIN("插件承载"),
}

data class ToolDef(
    val id: String,
    val title: String,
    val category: ToolCategory,
    val status: ToolStatus,
    /** 插件承载形态对应的插件 id（status == PLUGIN 时必填）。 */
    val pluginId: String? = null,
    /** designsystem 侧图标键（AbyssIcons.icon(key) 映射）。 */
    val iconKey: String,
    /**
     * 功能级门禁与多模式（FEAT-039）：打开该工具所需的最小能力集合 +
     * 降级 / 增强路径。默认零权限 —— 既有构造零改动。
     */
    val access: ToolAccess = ToolAccess(),
)

object ToolCatalog {

    /** 伪装四件套的稳定 id（AbyssRoot 路由消费，避免散落字符串）。 */
    const val ID_BATTERY_DISGUISE = "battery-disguise"
    const val ID_MODEL_DISGUISE = "model-disguise"
    const val ID_SIGNAL_DISGUISE = "signal-disguise"
    const val ID_LOCATION_DISGUISE = "location-disguise"

    /** 内置功能页的稳定 id。 */
    const val ID_APP_MANAGER = "app-manager"
    const val ID_SHIZUKU_KIT = "shizuku-kit"
    const val ID_QR_CRAFT = "qr-craft"

    /** FEAT-047：Polyglot 生成器（高级实验性 · 分级白名单 + 流式拼接 + ZIP 偏移修正）。 */
    const val ID_POLYGLOT = "polyglot"
    const val ID_TASK_BLUEPRINT = "task-blueprint"
    const val ID_AUTOMATION = "automation"
    const val ID_DYNAMIC_ISLAND = "dynamic-island"
    const val ID_LIVE_WALLPAPER = "live-wallpaper"

    /** N-DO-001（v0.10.19）：设备管理器能力面板（官方 DPM 通道，零 Shizuku 依赖）。 */
    const val ID_DEVICE_ADMIN = "device-admin"

    /** N-DL-001（v0.11.x）：多线程下载器（零能力门槛，直链下载工具）。 */
    const val ID_DOWNLOADER = "downloader"

    /** N-IMG-001（v0.12.x）：图像实验室（纯平台 API 本地图片处理：缩放 / 格式 / 裁剪 / EXIF）。 */
    const val ID_IMAGE_LAB = "image-lab"

    /** N-PRV-001（v0.10.10）：隐私守卫占位转正。 */
    const val ID_PRIVACY_GUARD = "privacy-guard"

    /** N-BAT-001（v0.10.11）：电池与性能占位转正。 */
    const val ID_BATTERY_DOCTOR = "battery-doctor"

    /** v0.8.0 大内置化：原六插件 + 新能力的稳定 id。 */
    const val ID_TERMINAL = "terminal"

    /** N-LOG-001（v0.12.x）：Logcat 查看器（shell uid 读 logcat · dump 窗口）。 */
    const val ID_LOGCAT = "logcat"

    /** N-DBL-001（v0.12.x）：预装应用清理（pm uninstall -k --user 0 / install-existing）。 */
    const val ID_DEBLOAT = "debloat"

    /** N-CLN-001（v0.12.x）：存储清理（应用残留 / 空目录 / 占用排行）。 */
    const val ID_STORAGE_CLEAN = "storage-clean"
    /** N-AUPD-001：应用更新跟踪器（GitHub Releases 源 · 签名一致才装）。 */
    const val ID_APP_UPDATE = "app-update"
    /** N-LSND-001（v0.12.x）：局域网互传（LocalSend 协议 v2 兼容收发端，零权限门槛）。 */
    const val ID_LAN_TRANSFER = "lan-transfer"
    /** N-ZIP-001（v0.12.x）：压缩档实验室（SAF 选档 · 魔数识别 · fail-closed 解压闸）。 */
    const val ID_ARCHIVE_LAB = "archive-lab"

    /** N-CLP-001：剪贴板历史（前台零权限记录 / Shizuku 用户服务后台记录）。 */
    const val ID_CLIPBOARD_HISTORY = "clipboard-history"

    /** N-FM-001（v0.13.x）：文件管理器（SAF 共享存储 + shell 全域双通道 · 快速环境 · 回收站）。 */
    const val ID_FILE_MANAGER = "file-manager"

    /** N-ELF-001（v0.13.x）：ELF 静态检查器（.so/.o 纯 JVM 解析 · 符号 / 重定位 / xref）。 */
    const val ID_ELF_INSPECTOR = "elf-inspector"

    /** N-PMON-001（v0.13.x）：进程监视器（ps 列表 / meminfo 详情 / 强停读回断言）。 */
    const val ID_PROCESS_MONITOR = "process-monitor"

    /** N-SETE-001（v0.13.x）：SetEdit 系统设置编辑器（三命名空间 · 断言回滚 · 危险键红名单）。 */
    const val ID_SETTINGS_EDITOR = "settings-editor"

    /** N-SQLV-001（v0.13.x）：SQLite 查看器（工作副本只读浏览 · 只读裁决 · 显式就地编辑）。 */
    const val ID_SQLITE_VIEWER = "sqlite-viewer"

    /** N-WPV-001（v0.13.x）：网页预览工作室（WebView 零网络本地预览 · JS 控制台 · 实时重载）。 */
    const val ID_WEB_PREVIEW = "web-preview"

    /** N-HFS-001（v0.13.x）：HTTP 文件服务器（纯 JVM 内核 · token 鉴权 · 页面可见才运行）。 */
    const val ID_HTTP_SHARE = "http-share"

    /** N-ENCR-001（v0.13.x）：文件加密与解密（abyssenc-v1 · AES-256-GCM · PBKDF2 探针快拒）。 */
    const val ID_FILE_CRYPT = "file-crypt"

    /** N-UIA-001（v0.13.x）：UI 层级分析（uiautomator dump 快照 · 零 AccessibilityService）。 */
    const val ID_UI_ANALYZER = "ui-analyzer"

    /** N-COLP-001（v0.13.x）：取色器（图片取色 · HEX/RGB 复制 · 20 条历史）。 */
    const val ID_PICK_COLOR = "pick-color"

    /** N-MCP-001（v0.13.x）：MCP 能力服务（局域网 AI 客户端只读外联 · 默认关）。 */
    const val ID_MCP_SERVICE = "mcp-service"
    const val ID_SANDBOX_SPACE = "sandbox-space"
    const val ID_DUAL_OPEN = "dual-open"
    const val ID_MEDIA_LAB = "media-lab"
    const val ID_NET_AUDIT = "network-audit"
    const val ID_BACKUP = "backup-master"
    const val ID_SYS_CONTROL = "system-control"
    const val ID_WIDGET_STUDIO = "widget-studio"

    /** 病毒拦截插件（abyss-plugin-virus-guard）的稳定 id。 */
    const val ID_VIRUS_GUARD = "virus-guard"

    /** 深渊护盾（病毒拦截 / 锁机自救：音量键快捷触发 + 应急处置 + 自保护）。 */
    const val ID_ABYSS_GUARD = "abyss-guard"

    /** SHL-008（v0.11.14）：Provider 能力探测页（变体 × 能力面只读诊断）。 */
    const val ID_PROVIDER_PROBE = "provider-probe"

    /** N-SCN-001（v0.12 M3）：场景化性能引擎（DC-017 配置档 + 差异预览）。 */
    const val ID_SCENARIO_ENGINE = "scenario-engine"

    /** N-VIZ-001（v0.12 M3）：设备健康时间线（本地遥测，零网络）。 */
    const val ID_TELEMETRY = "telemetry"

    /** N-SBAR-001：状态栏调整控制（应用内条预览零授权；覆盖层 / 通知 / 小组件 / 磁贴多点显示）。 */
    const val ID_STATUS_BAR_TUNING = "status-bar-tuning"

    /**
     * 仪表盘快捷工具单一数据源（FEAT-039 FR-007）：此前 `items(count = 4)`
     * 与 `listOf(...)` 双源，增删项必出 off-by-one；现在 count / key 全部
     * 由本列表推导，缺条目 mapNotNull 诚实跳过。
     */
    val QUICK_TOOL_IDS: List<String> = listOf(
        ID_SYS_CONTROL, ID_TERMINAL, ID_MEDIA_LAB, "app-builder",
    )

    // ── 能力缩写（权限矩阵可读性）──────────────────────────────────
    private val SH = Capability.SHIZUKU_SHELL
    private val ACC = Capability.ACCESSIBILITY
    private val INST = Capability.INSTALL_UNKNOWN
    private val OV = Capability.OVERLAY
    private val OBS = Capability.APP_OBSERVE
    private val DHZ = Capability.DHIZUKU_ACTIVE
    private val DAD = Capability.DEVICE_ADMIN_ACTIVE
    private val NONE: Set<Capability> = emptySet()
    private val DO: Set<Capability> = setOf(DHZ, DAD)

    private fun mode(
        name: String,
        required: Set<Capability>,
        note: String,
        deprecated: Boolean = false,
    ) = ToolMode(name = name, required = required, note = note, deprecated = deprecated)

    /** 只读 / 预览零权限 + 执行需 Shizuku 的标准双模式。 */
    private fun shizukuDual(readonly: String, exec: String, vararg extra: ToolMode): List<ToolMode> =
        listOf(
            mode(readonly, NONE, "无需授权"),
            mode(exec, setOf(SH), "系统级执行"),
        ) + extra

    val categories: List<ToolCategory> = ToolCategory.entries.toList()

    val tools: List<ToolDef> = listOf(
        // ── 开发与构建（引擎级插件：构建底座 + 纯 JVM 静态检查器）────────
        ToolDef(
            id = "app-builder",
            title = "应用构建器",
            category = ToolCategory.DEV,
            status = ToolStatus.PLUGIN,
            pluginId = "abyss-plugin-app-builder",
            iconKey = "construction",
            access = ToolAccess(
                required = setOf(SH, INST),
                modes = listOf(
                    mode("构建态", setOf(SH), "需 Linux 底座插件"),
                    mode("安装态", setOf(INST), "安装构建产物"),
                ),
                guide = ToolGuide.PLUGINS,
            ),
        ),
        // N-ELF-001：ELF 静态检查器 —— 纯 JVM 解析（ELF32/64：头 / 节区 /
        // 程序头 / 依赖 / 符号 / 重定位 / xref），零权限零网络零 shell。
        ToolDef(
            id = ID_ELF_INSPECTOR,
            title = "ELF 检查器",
            category = ToolCategory.DEV,
            status = ToolStatus.BUILT_IN,
            iconKey = "code",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("静态解析", NONE, "只读随机访问，不反汇编不脱壳")),
            ),
        ),
        // N-WPV-001：网页预览工作室 —— WebView 零网络本地预览（http(s) 一律拦截）；
        // JS 控制台 / 响应式尺寸档 / FileObserver 实时重载。
        ToolDef(
            id = ID_WEB_PREVIEW,
            title = "网页预览工作室",
            category = ToolCategory.DEV,
            status = ToolStatus.BUILT_IN,
            iconKey = "lan",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("本地预览", NONE, "零网络红线：远程请求一律拦截")),
            ),
        ),
        ToolDef(
            id = "linux-runtime",
            title = "Linux 运行环境",
            category = ToolCategory.DEV,
            status = ToolStatus.PLUGIN,
            pluginId = "abyss-plugin-linux",
            iconKey = "terminal",
            access = ToolAccess(
                required = setOf(SH, INST),
                modes = listOf(
                    mode("PRoot 域", NONE, "用户态执行，仅本地"),
                    mode("Shizuku 域", setOf(SH), "挂载与网络"),
                ),
                guide = ToolGuide.PLUGINS,
            ),
        ),

        // ── 系统工具 ───────────────────────────────────────────────────
        // N-DBL-001：预装应用清理 —— 对当前用户移除系统应用（保留数据）并可原样恢复。
        ToolDef(
            id = ID_DEBLOAT,
            title = "预装应用清理",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "storage",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "移除 / 恢复"), guide = ToolGuide.SHIZUKU),
        ),
        // N-CLN-001：存储清理 —— 应用残留目录 / 空目录删除（读回验证）+ 共享存储占用排行。
        ToolDef(
            id = ID_STORAGE_CLEAN,
            title = "存储清理",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "folder",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "扫描 / 清理"), guide = ToolGuide.SHIZUKU),
        ),
        // N-CLP-001：剪贴板历史 —— 前台记录零权限；后台记录经 Shizuku 用户服务
        // （shell uid）在应用退到后台时继续记录。
        ToolDef(
            id = ID_CLIPBOARD_HISTORY,
            title = "剪贴板历史",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "history",
            access = ToolAccess(required = NONE, modes = shizukuDual("前台记录", "后台记录"), guide = ToolGuide.SHIZUKU),
        ),
        // N-FM-001：文件管理器 —— 双通道文件中枢（SAF 共享存储零权限浏览 +
        // shell 全域只读浏览 / 白名单前缀写入读回断言）；快速环境（N-QENV-001）
        // 与回收站（N-RECV-001，7 天保留）为子功能页。
        ToolDef(
            id = ID_FILE_MANAGER,
            title = "文件管理器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "folder",
            access = ToolAccess(required = NONE, modes = shizukuDual("SAF 浏览", "全域通道"), guide = ToolGuide.SHIZUKU),
        ),
        // N-PMON-001：进程监视器 —— dump 快照语义（页面离开即停）；
        // ps 按表头定位解析，强停走 pidof 读回断言。
        ToolDef(
            id = ID_PROCESS_MONITOR,
            title = "进程监视器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "memory",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "列表 / 强停"), guide = ToolGuide.SHIZUKU),
        ),
        // N-UIA-001：UI 层级分析 —— uiautomator dump 快照语义（零 AccessibilityService，
        // 避开 N-ACC-001 红线）；树查看 / 搜索 / 三通道标注；不做实时监听。
        ToolDef(
            id = ID_UI_ANALYZER,
            title = "UI 层级分析",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "account_tree",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "dump 与查看"), guide = ToolGuide.SHIZUKU),
        ),
        // N-SETE-001：SetEdit —— 三命名空间结构化键值编辑，写入走读回断言与
        // 自动回滚；危险键追加确认，哨兵键路由到对应功能页。
        ToolDef(
            id = ID_SETTINGS_EDITOR,
            title = "设置编辑器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "tune",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "列表 / 编辑"), guide = ToolGuide.SHIZUKU),
        ),
        // N-SQLV-001：SQLite 查看器 —— 工作副本（SHA-256 指纹）只读浏览 +
        // 只读 SQL 控制台；就地编辑为显式高级模式（源指纹复核 + 二次读回）。
        ToolDef(
            id = ID_SQLITE_VIEWER,
            title = "SQLite 查看器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "storage",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("SAF 打开", NONE, "零授权选档"),
                    mode("只读快照", NONE, "经文件管理器分块拷贝移交"),
                ),
            ),
        ),
        ToolDef(
            id = ID_APP_MANAGER,
            title = "应用管理器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "apps",
            access = ToolAccess(
                required = setOf(SH),
                modes = shizukuDual("只读列表", "冻结 / 隐藏 / 强停", mode("恢复安装", setOf(INST), "装回备份 APK")),
            ),
        ),
        // N-AUPD-001：应用更新跟踪器 —— 从 GitHub Releases 获取已装应用的更新。
        // 权限口径如实登记：检查更新零授权；下载安装走系统 PackageInstaller 确认页，
        // 依赖的是「安装未知应用」授权而不是 Shizuku（仓内没有 Shizuku 静默安装通道）。
        ToolDef(
            id = ID_APP_UPDATE,
            title = "应用更新跟踪器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "update",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("检查更新", NONE, "无需授权"),
                    mode("下载安装", setOf(INST), "经系统安装器确认安装"),
                ),
            ),
        ),
        ToolDef(
            id = ID_SYS_CONTROL,
            title = "系统控制中心",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "tune",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("只读诊断", "写入 settings / appops"), guide = ToolGuide.SHIZUKU),
        ),
        ToolDef(
            id = ID_SHIZUKU_KIT,
            title = "Shizuku 工具箱",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "security",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "执行指令"), guide = ToolGuide.SHIZUKU),
        ),
        ToolDef(
            id = ID_BATTERY_DOCTOR,
            title = "电池与性能",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "bolt",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("实时读数", NONE, "本地 BatteryManager"),
                    mode("耗电排行", setOf(SH), "batterystats 尽力而为"),
                    mode("收编与内存", setOf(SH), "force-stop / trim-memory"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_VIRUS_GUARD,
            title = "深渊守护",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.PLUGIN,
            pluginId = "abyss-plugin-virus-guard",
            iconKey = "shield",
            access = ToolAccess(
                required = setOf(SH, INST, OBS),
                modes = listOf(
                    mode("扫描", setOf(OBS), "特征比对与观察"),
                    mode("处置", setOf(SH), "隔离 / 卸载"),
                ),
                guide = ToolGuide.PLUGINS,
            ),
        ),
        ToolDef(
            id = ID_DEVICE_ADMIN,
            title = "设备管理器",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "shield",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("身份查看", NONE, "零授权，激活引导"),
                    mode("策略动作", setOf(DAD), "官方 DPM API"),
                    mode("隐藏状态栏", setOf(DAD), "设备所有者 + Android 14"),
                ),
                guide = ToolGuide.DEVICE_ADMIN,
            ),
        ),
        ToolDef(
            id = ID_ABYSS_GUARD,
            title = "深渊护盾",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "shield",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("自动防护", NONE, "本地巡检 + 开关，无需授权"),
                    mode("锁屏自救", setOf(OV), "被病毒包裹时唤出拦截窗（需悬浮窗）"),
                    mode("一键处置", setOf(SH), "强停 / 卸载并清理病毒进程"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_PROVIDER_PROBE,
            title = "Provider 探测",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "security",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("只读探测", NONE, "零授权，包管理可见性即可"),
                    mode("通道读数", setOf(SH), "binder / uid / 版本线"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_SCENARIO_ENGINE,
            title = "场景性能引擎",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "speed",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("本地预览", NONE, "零授权，纯函数差异预览"),
                    mode("下发配置档", setOf(SH), "逐字段读回断言"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_TELEMETRY,
            title = "设备健康时间线",
            category = ToolCategory.SYSTEM,
            status = ToolStatus.BUILT_IN,
            iconKey = "timeline",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("本地回看", NONE, "零授权，纯本机数据"),
                    mode("周期采样", NONE, "默认关，用户开启"),
                ),
            ),
        ),

        // ── N-SBAR-001（v0.12）：状态栏调整控制 ──────────────────────────
        // 页面本身零门槛（应用内条预览 + 通知行 / 小组件）；覆盖层按方式逐个取权，
        // 实验性 Shizuku 方式只读回断言不冒充生效（ADR-021）。
        ToolDef(
            id = ID_STATUS_BAR_TUNING,
            title = "状态栏调整",
            category = ToolCategory.DESKTOP,
            status = ToolStatus.BUILT_IN,
            iconKey = "status_bar",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("预览与配置", NONE, "应用内条实时预览，零授权"),
                    mode("覆盖层皮肤", setOf(OV), "悬浮窗自绘，非系统状态栏修改"),
                    mode("通知与小组件", NONE, "通知行 / 桌面小组件 / 磁贴"),
                    mode("Shizuku 增强", setOf(SH), "实验性图标黑名单，读回断言"),
                ),
                guide = ToolGuide.OVERLAY,
            ),
        ),

        // ── 终端与脚本（v0.8.0 内置化：Shizuku Shell 真实执行）──────────
        ToolDef(
            id = ID_TERMINAL,
            title = "内置终端",
            category = ToolCategory.TERMINAL,
            status = ToolStatus.BUILT_IN,
            iconKey = "terminal",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("查看历史", "执行命令"), guide = ToolGuide.SHIZUKU),
        ),
        // N-LOG-001：Logcat 查看器 —— 开发者诊断（shell uid 读 logcat，dump 窗口）。
        ToolDef(
            id = ID_LOGCAT,
            title = "Logcat 查看器",
            category = ToolCategory.TERMINAL,
            status = ToolStatus.BUILT_IN,
            iconKey = "bug_report",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("说明卡", "读取日志"), guide = ToolGuide.SHIZUKU),
        ),
        // 注：脚本实验室（script-lab）已下线 —— 继任者 anurjs 模块生态是底部导航
        // 独立入口（FEAT-048），不占「终端与脚本」分类的工具位。
        ToolDef(
            id = ID_TASK_BLUEPRINT,
            title = "任务蓝图",
            category = ToolCategory.TERMINAL,
            status = ToolStatus.BUILT_IN,
            iconKey = "account_tree",
            access = ToolAccess(
                required = setOf(SH),
                modes = shizukuDual(
                    "编排 JSON", "执行步骤链",
                    // N-ACC-001（v0.12）：无障碍代点已下线 —— 该模式仅作兼容期
                    // 展示残留（deprecated），替代路径见系统控制中心权限策略模板。
                    mode(
                        "自动确认",
                        setOf(SH, ACC),
                        "已降级：请改用系统控制中心的权限策略模板",
                        deprecated = true,
                    ),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),

        // ── 沙箱与多开（v0.8.0 内置化：多用户隔离引擎）──────────────────
        ToolDef(
            id = ID_SANDBOX_SPACE,
            title = "隔离空间",
            category = ToolCategory.SANDBOX,
            status = ToolStatus.BUILT_IN,
            iconKey = "layers",
            access = ToolAccess(
                required = setOf(SH),
                modes = listOf(
                    mode("多用户基础", setOf(SH), "pm install --user"),
                    mode("DO 托管", DO, "设备所有者策略"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_DUAL_OPEN,
            title = "应用双开",
            category = ToolCategory.SANDBOX,
            status = ToolStatus.BUILT_IN,
            iconKey = "copy",
            access = ToolAccess(
                required = setOf(SH),
                modes = listOf(
                    mode("多用户基础", setOf(SH), "pm install --user"),
                    mode("DO 托管", DO, "设备所有者策略"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        // ── 虚拟机（已收编 · HUB-014 归档纪律）────────────────────────
        // ADR-100 D-4：abyss-plugin-virtual-machine 归档，QEMU 整机能力由
        // Linux 插件的 QEMU_VM 执行域承接（见 DEV 分类的「Linux 运行环境」）。
        // 归档能力不得复活为插件（SRS-004 FR-005）—— 此条目仅作历史索引。

        // ── 伪装与隐私（v0.3：四件套内置，Shizuku 免 Root）────────────
        ToolDef(
            id = ID_BATTERY_DISGUISE,
            title = "电量伪装",
            category = ToolCategory.DISGUISE,
            status = ToolStatus.BUILT_IN,
            iconKey = "battery",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("配置预览", "dumpsys battery"), guide = ToolGuide.SHIZUKU),
        ),
        ToolDef(
            id = ID_LOCATION_DISGUISE,
            title = "定位伪装",
            category = ToolCategory.DISGUISE,
            status = ToolStatus.BUILT_IN,
            iconKey = "location",
            access = ToolAccess(required = setOf(SH), modes = shizukuDual("配置预览", "mock_location appops"), guide = ToolGuide.SHIZUKU),
        ),
        ToolDef(
            id = ID_SIGNAL_DISGUISE,
            title = "信号伪装",
            category = ToolCategory.DISGUISE,
            status = ToolStatus.BUILT_IN,
            iconKey = "signal",
            access = ToolAccess(
                required = setOf(SH),
                modes = shizukuDual(
                    "配置预览", "连通性开关",
                    mode("状态栏覆盖层", setOf(OV), "悬浮窗或 Shizuku appops"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_MODEL_DISGUISE,
            title = "机型伪装",
            category = ToolCategory.DISGUISE,
            status = ToolStatus.BUILT_IN,
            iconKey = "smartphone",
            access = ToolAccess(
                required = setOf(SH),
                modes = shizukuDual(
                    "配置预览", "NAME_ONLY 设备名",
                    mode("STANDARD / DEEP 档案", setOf(SH), "仅导出，待 Hook 层"),
                    mode("档案注入", DO, "设备所有者策略"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),
        ToolDef(
            id = ID_PRIVACY_GUARD,
            title = "隐私守卫",
            category = ToolCategory.DISGUISE,
            status = ToolStatus.BUILT_IN,
            iconKey = "visibility_off",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("防护开关", NONE, "FLAG_SECURE 本地生效"),
                    mode("权限审计", setOf(SH), "dumpsys 危险权限"),
                    mode("时序监控", setOf(SH), "appops 差分记录"),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),

        // ── 媒体工具（v0.8.0 内置化：MediaMuxer 无重编码引擎）──────────
        // N-COLP-001：取色器 —— SAF 选图 + 拖动准星取色 + HEX/RGB 复制 + 历史
        // 20 条；不申请 MediaProjection（屏幕实时取色列入 backlog）。
        ToolDef(
            id = ID_PICK_COLOR,
            title = "取色器",
            category = ToolCategory.MEDIA,
            status = ToolStatus.BUILT_IN,
            iconKey = "brush",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("图片取色", NONE, "零权限；屏幕实时取色列入后续批次")),
            ),
        ),
        ToolDef(
            id = ID_MEDIA_LAB,
            title = "媒体实验室",
            category = ToolCategory.MEDIA,
            status = ToolStatus.BUILT_IN,
            iconKey = "movie",
            access = ToolAccess(),
        ),
        ToolDef(
            id = ID_QR_CRAFT,
            title = "二维码工坊",
            category = ToolCategory.MEDIA,
            status = ToolStatus.BUILT_IN,
            iconKey = "qr",
            access = ToolAccess(),
        ),
        // N-IMG-001：图像实验室 —— 纯平台 API 的本地图片处理（SAF 选图零存储权限，
        // 图片不出本机，无 Shizuku 增强路径，故只有单一零权限模式）。
        ToolDef(
            id = ID_IMAGE_LAB,
            title = "图像实验室",
            category = ToolCategory.MEDIA,
            status = ToolStatus.BUILT_IN,
            iconKey = "image",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("本地处理", NONE, "无需授权，图片不出本机")),
            ),
        ),

        // ── 开发与构建 · 高级实验性（FEAT-047）──────────────────────────
        ToolDef(
            id = ID_POLYGLOT,
            title = "Polyglot 生成器",
            category = ToolCategory.DEV,
            status = ToolStatus.BUILT_IN,
            iconKey = "folder_zip",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("生成", NONE, "本地流式拼接"),
                    mode("双轨检测", NONE, "宿主轨 + ZIP 轨"),
                ),
            ),
        ),

        // ── 自动化 ────────────────────────────────────────────────────
        ToolDef(
            id = ID_AUTOMATION,
            title = "自动化编排",
            category = ToolCategory.AUTOMATION,
            status = ToolStatus.BUILT_IN,
            iconKey = "bolt",
            access = ToolAccess(
                // N-ACC-001（v0.12）：代点模式已降级，无障碍不再作为执行能力，
                // 整页门禁降为 Shizuku 单门槛（与 ID_TASK_BLUEPRINT 同构）。
                required = setOf(SH),
                modes = listOf(
                    mode("编排编辑", NONE, "无需授权"),
                    mode("命令编排", setOf(SH), "系统级执行"),
                    mode(
                        "代点",
                        setOf(ACC),
                        "已降级：请改用系统控制中心的权限策略模板",
                        deprecated = true,
                    ),
                ),
                guide = ToolGuide.SHIZUKU,
            ),
        ),

        // ── 桌面美化（v0.9.0 引力场：组件银河四成员）───────────────
        ToolDef(
            id = ID_WIDGET_STUDIO,
            title = "组件工坊",
            category = ToolCategory.DESKTOP,
            status = ToolStatus.BUILT_IN,
            iconKey = "widgets",
            access = ToolAccess(),
        ),
        ToolDef(
            id = ID_DYNAMIC_ISLAND,
            title = "灵动岛与悬浮球",
            category = ToolCategory.DESKTOP,
            status = ToolStatus.BUILT_IN,
            iconKey = "swap",
            access = ToolAccess(
                required = setOf(OV),
                modes = listOf(
                    mode("手动授权", setOf(OV), "系统设置开启悬浮窗"),
                    mode("一键授予", setOf(SH), "Shizuku appops"),
                ),
                guide = ToolGuide.OVERLAY,
            ),
        ),
        ToolDef(
            id = ID_LIVE_WALLPAPER,
            title = "应用内壁纸",
            category = ToolCategory.DESKTOP,
            status = ToolStatus.BUILT_IN,
            iconKey = "wallpaper",
            access = ToolAccess(),
        ),

        // ── 网络守护（v0.8.0 内置化：netstats 流量审计 → N-NET-002 合并升级为
        //    网络优化：诊断 / 流量审计 / 优化策略三页签，原审计功能逐项保留）──
        ToolDef(
            id = ID_NET_AUDIT,
            title = "网络优化",
            category = ToolCategory.NETWORK,
            status = ToolStatus.BUILT_IN,
            iconKey = "lan",
            access = ToolAccess(
                required = NONE,
                modes = shizukuDual("本机概览", "诊断与策略"),
            ),
        ),

        // ── N-DL-001（v0.11.x）：多线程下载器（网络守护域，零能力门槛）──
        ToolDef(
            id = ID_DOWNLOADER,
            title = "多线程下载器",
            category = ToolCategory.NETWORK,
            status = ToolStatus.BUILT_IN,
            iconKey = "download",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("直链下载", NONE, "无需授权")),
            ),
        ),

        // ── N-MCP-001：MCP 能力服务（网络守护域，默认关闭）—— 局域网 AI 客户端
        //    只读外联：L0/L1 白名单 + 配对码 token 鉴权 + 限速 + 全量审计。
        ToolDef(
            id = ID_MCP_SERVICE,
            title = "MCP 能力服务",
            category = ToolCategory.NETWORK,
            status = ToolStatus.BUILT_IN,
            iconKey = "lan",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("只读外联", NONE, "默认关闭 · 配对鉴权 · 全程审计")),
            ),
        ),

        // ── N-HFS-001：HTTP 文件服务器（网络守护域，零能力门槛）—— 纯 JVM 最小
        //    内核 + token 鉴权 + Range 分块；页面可见才运行离开即停；上传默认关。
        ToolDef(
            id = ID_HTTP_SHARE,
            title = "HTTP 文件服务器",
            category = ToolCategory.NETWORK,
            status = ToolStatus.BUILT_IN,
            iconKey = "lan",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("浏览 / 下载", NONE, "SAF 共享根 + token 鉴权")),
            ),
        ),

        // ── N-LSND-001：局域网互传（网络守护域，零能力门槛）—— LocalSend 协议
        //    v2 兼容：接收须显式确认 / 发送到局域网设备 / 分享链接；页面离开即停。
        ToolDef(
            id = ID_LAN_TRANSFER,
            title = "局域网互传",
            category = ToolCategory.NETWORK,
            status = ToolStatus.BUILT_IN,
            iconKey = "send",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("收发文件", NONE, "无需授权")),
            ),
        ),

        // ── 数据与备份（v0.8.0 内置化：APK 库 + zip 引擎）──────────────
        ToolDef(
            id = ID_BACKUP,
            title = "备份迁移",
            category = ToolCategory.DATA,
            status = ToolStatus.BUILT_IN,
            iconKey = "backup",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("zip / APK 库", NONE, "无需授权"),
                    mode("恢复安装", setOf(INST), "装回备份 APK"),
                ),
            ),
        ),

        // ── N-ENCR-001（v0.13.x）：文件加密（数据与备份域，零能力门槛）—— AES-256-GCM
        //    流式 + PBKDF2 21 万迭代；abyssenc-v1 容器；错密码探针快拒；密码不落盘。
        ToolDef(
            id = ID_FILE_CRYPT,
            title = "文件加密",
            category = ToolCategory.DATA,
            status = ToolStatus.BUILT_IN,
            iconKey = "security",
            access = ToolAccess(
                required = NONE,
                modes = listOf(mode("加密 / 解密", NONE, "SAF 进出，密码不落盘")),
            ),
        ),

        // ── N-ZIP-001（v0.12.x）：压缩档实验室（数据与备份域，零能力门槛）──
        //   SAF 选档零权限；解压前的安全闸与解压预算全在纯 JVM 内核，页面只编排状态。
        ToolDef(
            id = ID_ARCHIVE_LAB,
            title = "压缩档实验室",
            category = ToolCategory.DATA,
            status = ToolStatus.BUILT_IN,
            iconKey = "folder_zip",
            access = ToolAccess(
                required = NONE,
                modes = listOf(
                    mode("解压", NONE, "本地解压"),
                    mode("压缩", NONE, "本地生成"),
                ),
            ),
        ),

        // ── 系统工具：临时时间修改（保留占位）──────────────────────────
    )

    fun toolsOf(category: ToolCategory): List<ToolDef> =
        tools.filter { it.category == category }

    fun byId(id: String): ToolDef? = tools.firstOrNull { it.id == id }

    /**
     * 全量工具 id 集（N-UI-003 R08：快捷工具偏好的合法 id 域）。
     * `QuickToolsPrefs.normalize` 用它裁决「未知 id 静默丢弃」；与
     * [byId] 同一数据源，不引入第二事实源。
     */
    val allIds: Set<String> = tools.map { it.id }.toSet()

    /**
     * 功能页工具搜索（N-SRCH-001）：关键词在全量目录中过滤工具。
     *
     * 匹配面 = id / 标题 / 插件 id / 分类 id / 分类标题（一律小写化后
     * contains，中文按原字符直接比对）；空白关键词 = 浏览态，返回全量
     * 目录 —— 与分类视图同一数据源，不引入第二事实源。结果保持目录
     * 注册序（目录按分类手工编排，序即语义），不做相关性排序。
     */
    fun search(rawQuery: String): List<ToolDef> {
        val query = rawQuery.trim().lowercase()
        if (query.isEmpty()) return tools
        return tools.filter { tool -> searchHaystack(tool).contains(query) }
    }

    /** 单工具可检索文本：id / 标题 / 插件 id / 分类 id / 分类标题（小写）。 */
    private fun searchHaystack(tool: ToolDef): String =
        listOfNotNull(
            tool.id,
            tool.title,
            tool.pluginId,
            tool.category.id,
            tool.category.title,
        ).joinToString(separator = " ").lowercase()

    /** 插件承载形态的工具数（仪表盘统计用）。 */
    val pluginDrivenCount: Int get() = tools.count { it.status == ToolStatus.PLUGIN }

    /** 主壳内置形态的工具数（v0.8 大内置化后的一等公民）。 */
    val builtInCount: Int get() = tools.count { it.status == ToolStatus.BUILT_IN }
}
