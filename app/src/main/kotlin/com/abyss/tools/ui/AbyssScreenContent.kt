package com.abyss.tools.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.shell.EffectStateStore
import com.abyss.tools.core.shell.humanMessage
import com.abyss.tools.feature.appmgr.AppDetailScreen
import com.abyss.tools.feature.appmgr.AppManagerScreen
import com.abyss.tools.feature.backup.BackupScreen
import com.abyss.tools.feature.battery.BatteryDoctorScreen
import com.abyss.tools.feature.battery.TelemetryScreen
import com.abyss.tools.feature.blueprint.BlueprintScreen
import com.abyss.tools.feature.blueprint.BlueprintTab
import com.abyss.tools.feature.dashboard.DashboardScreen
import com.abyss.tools.feature.dashboard.EffectOverview
import com.abyss.tools.feature.dashboard.ShizukuUi
import com.abyss.tools.feature.disguise.BatterySpoofScreen
import com.abyss.tools.feature.disguise.LocationSpoofScreen
import com.abyss.tools.feature.disguise.ModelSpoofScreen
import com.abyss.tools.feature.disguise.ProviderProbeScreen
import com.abyss.tools.feature.disguise.SignalSpoofScreen
import com.abyss.tools.feature.guard.GuardScreen
import com.abyss.tools.feature.island.IslandScreen
import com.abyss.tools.feature.media.MediaLabScreen
import com.abyss.tools.feature.navhub.NavHubScreen
import com.abyss.tools.feature.navhub.ToolScreen
import com.abyss.tools.feature.netaudit.NetAuditScreen
import com.abyss.tools.feature.downloader.DownloaderScreen
import com.abyss.tools.feature.plugins.PluginDetailScreen
import com.abyss.tools.feature.plugins.PluginHubScreen
import com.abyss.tools.feature.privacyguard.PrivacyGuardScreen
import com.abyss.tools.feature.qrcraft.QrCraftScreen
import com.abyss.tools.feature.sandbox.SandboxScreen
import com.abyss.tools.feature.scriptlab.ScriptLabScreen
import com.abyss.tools.feature.settings.SettingsScreen
import com.abyss.tools.feature.settings.SettingsSectionScreen
import com.abyss.tools.feature.settings.SettingsSections
import com.abyss.tools.feature.settings.MpkgScanScreen
import com.abyss.tools.feature.shizukukit.ShizukuKitScreen
import com.abyss.tools.feature.syspower.DeviceAdminScreen
import com.abyss.tools.feature.syspower.ScenarioScreen
import com.abyss.tools.feature.syspower.SysControlScreen
import com.abyss.tools.feature.terminal.TerminalScreen
import com.abyss.tools.feature.widgets.WidgetStudioScreen
import com.abyss.tools.feature.wallpaper.WallpaperScreen
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.MpkgOpenAssociation

/**
 * N-UI-004 P2 · 共享屏幕路由器：`when (screen)` 路由块自 [AbyssRoot] 原样
 * 提取（逐字迁移，语义零改动）—— 旧壳与分页过渡壳共用同一份屏幕接线，
 * 过渡壳四 tab 子栈的详情页渲染不再需要第二套路由（ADR-018 §4.2：业务层
 * 26 个 feature Composable 零改动，§5.4：content() 是唯一入口）。
 *
 * 调用约定：调用方负责各自 [SaveableStateHolder] 与 key 命名空间 ——
 * 旧壳 `screen.stateKey()`；过渡壳 `"tab:{i}:${screen.stateKey()}"`（§5.3
 * 子栈 key 前缀，禁止跨 tab 同键并存）。
 */
@Composable
internal fun AbyssScreenContent(screen: Screen, backStack: AbyssBackStack, host: ScreenHost) {
    val registry = ServiceRegistry
    val settings = registry.settings
    val backgroundRepo = registry.backgroundRepository
    val appContext = LocalContext.current

    val shizukuStatus = host.shizukuStatus
    val privilegeSnapshot = host.privilegeSnapshot

    // U3（M3E 改版 §6.1）：app 壳从 core:shell 登记簿映射四态计数（与
    // shizukuUi 的壳层映射模式同构，dashboard 零 shell 依赖）。
    val effectEntries = host.effectEntries
    val effectOverview = remember(effectEntries) {
        effectEntries.values.groupingBy { it.outcome }.eachCount().let { byOutcome ->
            EffectOverview(
                applied = byOutcome[EffectStateStore.Outcome.APPLIED] ?: 0,
                reverted = byOutcome[EffectStateStore.Outcome.REVERTED] ?: 0,
                blocked = byOutcome[EffectStateStore.Outcome.BLOCKED] ?: 0,
                profileOnly = byOutcome[EffectStateStore.Outcome.PROFILE_ONLY] ?: 0,
            )
        }
    }

    // 插件本机状态版本号：安装 / 卸载 / 补丁应用后自增 —— 驱动插件中心
    // 「我的插件」分区、安装徽章与仪表盘统计重读磁盘。
    val pluginStateVersion = host.pluginStateVersion
    val bumpPluginState = host.bumpPluginState
    val installedPluginIds = host.installedPluginIds

    when (screen) {
        Screen.Dashboard -> DashboardScreen(
            // 玻璃采样收敛（v0.8.0）：真实液态玻璃仅底栏一处 ——
            // 页内玻璃卡全 Frosted（GPU 驱动崩溃排查中，页内玻璃
            // 后续再设计；恢复 = 本参数传回 backdrop 即可）
            backdrop = null,
            updateManager = registry.updateManager,
            onOpenTool = { backStack.push(Screen.Tool(it)) },
            // N-UI-003 R07：统计/插件生态/路线图下线，仪表盘
            // 不再拉插件索引（省一次首页网络请求）；插件入口
            // 统一底部「插件」tab。
            bottomClearance = host.bottomClearance,
            // N-UI-003 R08：快捷工具自定义（abyss_settings 单一
            // 事实源；读写均经 SettingsRepository）。
            quickToolIds = settings.quickToolIds,
            onQuickToolsChange = { settings.quickToolIds = it },
            autoCheckUpdates = settings.checkOnLaunch,
            shizukuUi = shizukuStatus.toShizukuUi(),
            installPermGranted = registry.installPermGranted(),
            snapshot = privilegeSnapshot,
            onOpenCapability = host.onOpenCapability,
            // U3 收口（M3E 改版 §6.1）：概览格 → 诊断中心
            // （N-EXP-003 v0.3 时间线页）
            onOpenDiagnostics = {
                backStack.push(
                    Screen.SettingsSection(SettingsSections.DIAGNOSTICS),
                )
            },
            effectOverview = effectOverview,
        )

        Screen.NavHub -> NavHubScreen(
            bottomClearance = host.bottomClearance,
            // FEAT-039 FR-006：路由裁决 —— 解锁直接进真实页；
            // 锁定进 ToolScreen 门禁说明页（ungated=false）
            onOpenTool = { backStack.push(Screen.Tool(it)) },
            snapshot = privilegeSnapshot,
        )

        Screen.Settings -> SettingsScreen(
            settings = registry.settings,
            // FEAT-035：分区入口 → push 子页（栈深 2、底栏隐藏）
            onOpenSection = { backStack.push(Screen.SettingsSection(it)) },
            launcherIcons = registry.launcherIconGateway,
            bottomClearance = host.bottomClearance,
        )

        is Screen.SettingsSection -> SettingsSectionScreen(
            sectionId = screen.sectionId,
            settings = registry.settings,
            updateManager = registry.updateManager,
            versionName = AppInfo.VERSION_NAME,
            launcherIcons = registry.launcherIconGateway,
            onClearPluginCache = { registry.pluginInstaller.clearCache() },
            onRestartOnboarding = host.onReopenOnboarding,
            // N-EXP-002：会话分区接线（全局单例 + 撤销中心人话出口）
            sessionLog = registry.sessionLog,
            onUndoEvent = { eventId ->
                registry.undoCenter.undo(eventId).humanMessage()
            },
            onBack = { backStack.pop() },
            // N-BG-001 §3.2：动态背景族注入（手动 DI，
            // feature:settings 不反向依赖 app）。
            backgroundRepository = registry.backgroundRepository,
            mpkgExtractor = registry.mpkgExtractor,
            systemWallpaperGateway = registry.systemWallpaperGateway,
            // N-BG-009：扫描本机壁纸包入口（返回栈 push）。
            onOpenMpkgScan = { backStack.push(Screen.MpkgScan) },
        )

        // N-BG-009：.mpkg 全机扫描与扫描件预览（手动 DI：
        // 扫描内核 / 索引仓储 / 导入链均来自 ServiceRegistry；
        // 纯用户发起前台协程，零 FGS 零后台任务）。
        Screen.MpkgScan -> MpkgScanScreen(
            settings = registry.settings,
            repo = registry.backgroundRepository,
            mpkg = registry.mpkgExtractor,
            scanner = registry.mpkgScanner,
            store = registry.mpkgScanStore,
            // N-WP-002：图片壁纸应用接线（替换语义单点裁决）。
            wallpaper = host.wallpaperController,
            applyOpenAssociation = { enabled ->
                MpkgOpenAssociation.apply(appContext, enabled)
            },
            onBack = { backStack.pop() },
        )

        // FEAT-034 FR-004：插件中心升为顶层 tab —— onBack = null
        //（无返回箭头），标题与 tab 文案一致；详情页语义零变化。
        Screen.PluginHub -> PluginHubScreen(
            repository = registry.pluginRepository,
            channelClient = registry.channelClient,
            installer = registry.pluginInstaller,
            onBack = null,
            onOpenPlugin = { backStack.push(Screen.PluginDetail(it)) },
            stateVersion = pluginStateVersion,
            onPluginsChanged = bumpPluginState,
            mirrorRouter = registry.mirrorRouter,
            mirrorPreference = settings.downloadMirror,
            onMirrorPreference = { settings.downloadMirror = it },
            title = "插件",
            // FEAT-037：深渊agent 置顶直达
            agentRelease = registry.agentRelease,
        )

        is Screen.PluginDetail -> PluginDetailScreen(
            pluginId = screen.pluginId,
            repository = registry.pluginRepository,
            channelClient = registry.channelClient,
            installer = registry.pluginInstaller,
            // 玻璃采样收敛（v0.8.0）：同 Dashboard —— 页内玻璃全 Frosted
            backdrop = null,
            onBack = { backStack.pop() },
            onPluginsChanged = bumpPluginState,
            // v0.11.22：安装后可直达内置守护页（深渊守护插件）
            onEnterPlugin = if (screen.pluginId == "abyss-plugin-virus-guard") {
                { backStack.push(Screen.Tool(ToolCatalog.ID_ABYSS_GUARD)) }
            } else {
                null
            },
        )

        is Screen.AppManagerDetail -> AppDetailScreen(
            app = screen.app,
            provider = registry.appInfoProvider,
            gateway = registry.shellGateway,
            shizukuStatus = shizukuStatus,
            onRequestShizukuPermission = host.onRequestShizukuPermission,
            onOpenShizuku = host.onOpenShizuku,
            onBack = { backStack.pop() },
        )

        is Screen.Tool -> {
            // FEAT-039 FR-006 路由裁决 + NB-30 会话内粘性：
            // 首次满足门槛即记账（markGatePassed），此后能力中途
            // 丢失不把已进入的功能页换回门禁页（页内守卫横幅 /
            // 网关二次校验兜底）；进程重建后标记丢失，以实时
            // 快照重新裁决 —— 与旧「每次重组重判」的差别只在
            // 会话内降级不丢页，未解锁用户仍一律进门禁页。
            val gateTool = ToolCatalog.byId(screen.toolId)
            val allowedNow = privilegeSnapshot.allows(gateTool?.access?.required ?: emptySet())
            val gateKey = screen.stateKey()
            if (!screen.ungated && gateTool != null && allowedNow) {
                backStack.markGatePassed(gateKey)
            }
            val gateOpen = screen.ungated || gateTool == null || allowedNow ||
                backStack.isGatePassed(gateKey)
            if (gateTool != null && !gateOpen) {
                // v0.11.17：受限模式不能当「绕过 Shizuku 授权」的后门 ——
                // 只要求 SHIZUKU_SHELL 的模式一律不计入，否则「任一模式
                // 可用」会让整页可进，而页内每个动作仍被 Shizuku 拦住。
                val anyModeUsable = gateTool.access.modes
                    .filterNot { Capability.SHIZUKU_SHELL in it.required }
                    .filterNot { it.deprecated }
                    .any { privilegeSnapshot.allows(it.required) }
                ToolScreen(
                    toolId = screen.toolId,
                    onOpenPlugin = { pluginId ->
                        if (pluginId.isBlank()) backStack.selectTab(2)
                        else backStack.push(Screen.PluginDetail(pluginId))
                    },
                    onBack = { backStack.pop() },
                    snapshot = privilegeSnapshot,
                    onOpenCapability = host.onOpenCapability,
                    installedPluginIds = installedPluginIds,
                    onEnterUngated = if (anyModeUsable) {
                        { backStack.replace(Screen.Tool(screen.toolId, ungated = true)) }
                    } else {
                        null
                    },
                )
            } else when (screen.toolId) {
            // ── 伪装四件套（v0.3 内置化：真实功能页）──────────
            ToolCatalog.ID_BATTERY_DISGUISE -> BatterySpoofScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                settings = registry.disguiseSettings,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
            )

            ToolCatalog.ID_MODEL_DISGUISE -> ModelSpoofScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                settings = registry.disguiseSettings,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
            )

            ToolCatalog.ID_SIGNAL_DISGUISE -> SignalSpoofScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                settings = registry.disguiseSettings,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
            )

            ToolCatalog.ID_LOCATION_DISGUISE -> LocationSpoofScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                settings = registry.disguiseSettings,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
            )

            // ── v0.4：七个内置工具落地真实功能页 ──────────────────
            ToolCatalog.ID_APP_MANAGER -> AppManagerScreen(
                provider = registry.appInfoProvider,
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                onOpenApp = { backStack.push(Screen.AppManagerDetail(it)) },
            )

            ToolCatalog.ID_SHIZUKU_KIT -> ShizukuKitScreen(
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_QR_CRAFT -> QrCraftScreen(
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_TASK_BLUEPRINT -> BlueprintScreen(
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_AUTOMATION -> BlueprintScreen(
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                initialTab = BlueprintTab.AUTOMATION,
            )

            ToolCatalog.ID_DYNAMIC_ISLAND -> IslandScreen(
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_LIVE_WALLPAPER -> WallpaperScreen(
                wallpaper = host.wallpaperController,
                staticBackgroundActive = settings.bgEnabled && settings.bgUri != null,
                dynamicBackgroundActive = host.dynamicBackgroundActive,
                // N-WP-002：替换语义 —— 应用时动态背景让位
                //（同步调用，与 DynamicBackgroundCard 关闭确认同款纪律；
                // 失败留诊断不静默，不影响本地状态翻转）。
                onYieldDynamicBackground = {
                    backgroundRepo.disable()
                        .onFailure { failure ->
                            com.abyss.tools.core.common.diagnostics.DiagnosticsLog.warn(
                                com.abyss.tools.core.common.diagnostics.DiagnosticsLog.Kind.GENERAL,
                                subject = "in-app-wallpaper",
                                message = "动态背景让位失败：${failure.javaClass.simpleName}",
                            )
                        }
                },
                onBack = { backStack.pop() },
            )

            // ── v0.8.0：六插件内置化 + 新能力落地真实功能页 ──────
            ToolCatalog.ID_TERMINAL -> TerminalScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_SCRIPT_LAB -> ScriptLabScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                // N-SCR-001 / N-EXP-002：签名脚本仓库 + 会话日志入账
                scriptRepository = registry.scriptRepository,
                sessionLog = registry.sessionLog,
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_SANDBOX_SPACE, ToolCatalog.ID_DUAL_OPEN -> SandboxScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_MEDIA_LAB -> MediaLabScreen(
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_NET_AUDIT -> NetAuditScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                onBack = { backStack.pop() },
            )

            // ── N-DL-001：多线程下载器（零能力门槛，快照流驱动）──
            ToolCatalog.ID_DOWNLOADER -> DownloaderScreen(
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_BACKUP -> BackupScreen(
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_SYS_CONTROL -> SysControlScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            ToolCatalog.ID_WIDGET_STUDIO -> WidgetStudioScreen(
                onOpenTool = { backStack.push(Screen.Tool(it)) },
                onBack = { backStack.pop() },
            )

            // ── N-PRV-001（v0.10.10）：隐私守卫占位转正 ──
            ToolCatalog.ID_PRIVACY_GUARD -> PrivacyGuardScreen(
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                secureScreen = settings.secureScreen,
                onSecureScreenChange = { settings.secureScreen = it },
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
            )

            // ── N-BAT-001（v0.10.11）：电池与性能占位转正 ──
            ToolCatalog.ID_BATTERY_DOCTOR -> BatteryDoctorScreen(
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
            )

            // ── N-DO-001（v0.10.19）：设备管理器能力面板 ──
            ToolCatalog.ID_DEVICE_ADMIN -> DeviceAdminScreen(
                gateway = registry.devicePolicyGateway,
                snapshot = privilegeSnapshot,
                onOpenCapability = host.onOpenCapability,
                onBack = { backStack.pop() },
            )

            // ── 深渊护盾（病毒拦截 / 锁机自救：音量键触发 + 应急处置）──
            ToolCatalog.ID_ABYSS_GUARD -> GuardScreen(
                gateway = registry.shellGateway,
                shizukuStatus = shizukuStatus,
                settings = registry.guardSettings,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            // v0.11.22：病毒拦截插件（已更名「深渊守护」）安装后
            // 直接进入内置守护页；未安装则保留插件承载说明页。
            ToolCatalog.ID_VIRUS_GUARD -> {
                if ("abyss-plugin-virus-guard" in installedPluginIds) {
                    GuardScreen(
                        gateway = registry.shellGateway,
                        shizukuStatus = shizukuStatus,
                        settings = registry.guardSettings,
                        onRequestShizukuPermission = host.onRequestShizukuPermission,
                        onOpenShizuku = host.onOpenShizuku,
                        onBack = { backStack.pop() },
                    )
                } else {
                    ToolScreen(
                        toolId = screen.toolId,
                        onOpenPlugin = { pluginId ->
                            backStack.push(Screen.PluginDetail(pluginId))
                        },
                        onBack = { backStack.pop() },
                        installedPluginIds = installedPluginIds,
                    )
                }
            }

            // ── SHL-008（v0.11.14）：Provider 能力探测（只读诊断）──
            ToolCatalog.ID_PROVIDER_PROBE -> ProviderProbeScreen(
                shizukuStatus = shizukuStatus,
                onBack = { backStack.pop() },
            )

            // ── N-SCN-001（v0.12 M3）：场景化性能引擎 ──
            ToolCatalog.ID_SCENARIO_ENGINE -> ScenarioScreen(
                shizukuStatus = shizukuStatus,
                gateway = registry.shellGateway,
                onRequestShizukuPermission = host.onRequestShizukuPermission,
                onOpenShizuku = host.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            // ── N-VIZ-001（v0.12 M3）：设备健康时间线（本地遥测）──
            ToolCatalog.ID_TELEMETRY -> TelemetryScreen(
                onBack = { backStack.pop() },
            )

            // ── 其余工具：通用占位页（内置卡 / 插件卡 / 路线图卡）──
                else -> ToolScreen(
                    toolId = screen.toolId,
                    onOpenPlugin = { pluginId ->
                        if (pluginId.isBlank()) {
                            // FEAT-034 AC-007：全 app 只有一个插件中心
                            // 深度 —— 统一落顶层「插件」tab，不再 push
                            // 二级插件中心页。
                            backStack.selectTab(2)
                        } else {
                            backStack.push(Screen.PluginDetail(pluginId))
                        }
                    },
                    onBack = { backStack.pop() },
                    installedPluginIds = installedPluginIds,
                    onEnterPlugin = if (screen.toolId == ToolCatalog.ID_VIRUS_GUARD) {
                        { backStack.push(Screen.Tool(ToolCatalog.ID_ABYSS_GUARD)) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** core:shell 状态 → 仪表盘徽章语义（自 AbyssRoot 原样迁移；共享路由用）。 */
internal fun ShizukuStatus.toShizukuUi(): ShizukuUi = when (val s = this) {
    ShizukuStatus.NotRunning -> ShizukuUi.NotRunning
    is ShizukuStatus.Running ->
        if (s.authorized) ShizukuUi.Authorized else ShizukuUi.RunningUnauthorized
}
