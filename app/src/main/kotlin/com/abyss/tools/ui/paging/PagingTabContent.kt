package com.abyss.tools.ui.paging

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abyss.tools.MpkgOpenAssociation
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.shell.ChannelProvider
import com.abyss.tools.core.shell.EffectStateStore
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.humanMessage
import com.abyss.tools.feature.appmgr.AppDetailScreen
import com.abyss.tools.feature.appmgr.AppManagerScreen
import com.abyss.tools.feature.appupdate.AppUpdateScreen
import com.abyss.tools.feature.anur.AnurAuditScreen
import com.abyss.tools.feature.anur.AnurDetailScreen
import com.abyss.tools.feature.anur.AnurScreen
import com.abyss.tools.feature.backup.BackupScreen
import com.abyss.tools.feature.battery.BatteryDoctorScreen
import com.abyss.tools.feature.battery.TelemetryScreen
import com.abyss.tools.feature.blueprint.BlueprintScreen
import com.abyss.tools.feature.blueprint.BlueprintTab
import com.abyss.tools.feature.archivelab.ArchiveLabScreen
import com.abyss.tools.feature.dashboard.DashboardScreen
import com.abyss.tools.feature.dashboard.EffectOverview
import com.abyss.tools.feature.dashboard.ShizukuUi
import com.abyss.tools.feature.disguise.BatterySpoofScreen
import com.abyss.tools.feature.disguise.LocationSpoofScreen
import com.abyss.tools.feature.disguise.ModelSpoofScreen
import com.abyss.tools.feature.disguise.ProviderProbeScreen
import com.abyss.tools.feature.disguise.SignalSpoofScreen
import com.abyss.tools.feature.downloader.DownloaderScreen
import com.abyss.tools.feature.imagelab.ImageLabScreen
import com.abyss.tools.feature.island.IslandScreen
import com.abyss.tools.feature.cleaner.CleanerScreen
import com.abyss.tools.feature.filemgr.FileMgrScreen
import com.abyss.tools.feature.elflab.ElfLabScreen
import com.abyss.tools.feature.setedit.SetEditScreen
import com.abyss.tools.feature.sqllab.SqlLabScreen
import com.abyss.tools.feature.sysprobe.SysProbeScreen
import com.abyss.tools.feature.weblab.HttpShareScreen
import com.abyss.tools.feature.weblab.WebPreviewScreen
import com.abyss.tools.feature.filecrypt.FileCryptScreen
import com.abyss.tools.feature.mcplab.McpScreen
import com.abyss.tools.feature.picklab.PickLabScreen
import com.abyss.tools.feature.uianalyzer.UiaScreen
import com.abyss.tools.ui.StructuredFileHandoff
import com.abyss.tools.feature.lantransfer.LanTransferScreen
import com.abyss.tools.feature.clipboard.ClipboardScreen
import com.abyss.tools.feature.logcat.LogcatScreen
import com.abyss.tools.feature.debloat.DebloatScreen
import com.abyss.tools.feature.media.MediaLabScreen
import com.abyss.tools.feature.navhub.NavHubScreen
import com.abyss.tools.feature.navhub.ToolScreen
import com.abyss.tools.feature.netaudit.NetOptScreen
import com.abyss.tools.feature.plugins.PluginDetailScreen
import com.abyss.tools.feature.plugins.PluginHubScreen
import com.abyss.tools.feature.plugins.PluginAppLauncher
import com.abyss.tools.feature.privacyguard.PrivacyGuardScreen
import com.abyss.tools.feature.polyglot.PolyglotScreen
import com.abyss.tools.feature.qrcraft.QrCraftScreen
import com.abyss.tools.feature.sandbox.SandboxScreen
import com.abyss.tools.feature.settings.AppearanceDetailScreen
import com.abyss.tools.feature.settings.ThemeHubScreen
import com.abyss.tools.feature.settings.ThemeSettingsScreen
import com.abyss.tools.feature.settings.MpkgScanScreen
import com.abyss.tools.feature.settings.SettingsRepository
import com.abyss.tools.feature.settings.SettingsScreen
import com.abyss.tools.feature.settings.SettingsSectionScreen
import com.abyss.tools.feature.settings.SettingsSections
import com.abyss.tools.feature.shizukukit.NexusConsoleScreen
import com.abyss.tools.feature.shizukukit.ShizukuKitScreen
import com.abyss.tools.nexus.applyPinAction
import com.abyss.tools.nexus.rememberNexusConsoleState
import com.abyss.tools.nexus.rememberNexusProviderSummary
import com.abyss.tools.nexus.rememberNexusPermissionSummary
import com.abyss.tools.privilege.UsageStatsForegroundSensor
import com.abyss.tools.privilege.rememberPrivilegeWorkbenchState
import com.abyss.tools.feature.syspower.DeviceAdminScreen
import com.abyss.tools.feature.syspower.ScenarioForegroundSource
import com.abyss.tools.feature.syspower.ScenarioScreen
import com.abyss.tools.feature.syspower.SysControlScreen
import com.abyss.tools.feature.terminal.TerminalScreen
import com.abyss.tools.feature.wallpaper.WallpaperScreen
import com.abyss.tools.feature.widgets.WidgetStudioScreen
import com.abyss.tools.ui.AbyssBackStack
import com.abyss.tools.ui.NavAction
import com.abyss.tools.ui.Screen
import com.abyss.tools.ui.stateKey

/**
 * 过渡壳依赖快照（N-UI-004 §5.4）：MainActivity 主 composition 每次重组
 * 重建并推入 PagingShellController（快照值，非对象共享 —— 与 BackdropBridge
 * 同纪律：跨 composition 只传值不传生命周期）。
 */
class PagingShellDeps(
    val shizukuStatus: ShizukuStatus,
    val onRequestShizukuPermission: () -> Unit,
    val onOpenShizuku: () -> Unit,
    val onReopenOnboarding: () -> Unit,
    val privilegeSnapshot: PrivilegeSnapshot,
    val onOpenCapability: (Capability) -> Unit,
    val glassEnabled: Boolean,
    val lensEnabled: Boolean,
    val motionEnabled: Boolean,
)

/**
 * tab 内容入口（ComposeTabFragment → AbyssTheme 内调用）：读壳控制器，
 * 未就绪 fail-closed 渲染空内容并记诊断（不猜、不闪退）。
 */
@Composable
fun PagingTabContentHost(tabIndex: Int) {
    val controller = PagingShellController.active
    val deps = controller?.deps
    if (controller == null || deps == null) {
        // 壳未挂载 / 依赖未推（窗口切换瞬态）：空内容 + 诊断（fail-closed）
        DiagnosticsLog.warn(
            DiagnosticsLog.Kind.GENERAL,
            subject = "paging-shell",
            message = "tab $tabIndex 内容请求时壳未就绪（controller=${controller != null}, deps=${deps != null}）",
        )
        Box(Modifier.fillMaxSize())
        return
    }
    PagingTabContent(tabIndex = tabIndex, controller = controller, deps = deps)
}

/**
 * 单 tab 内容（N-UI-004 FR-005/006/007）：本 tab 独立 AbyssBackStack 子栈 +
 * AnimatedContent 路由承载（N-ANIM-002 换页链路全直切：跨 tab 平移由
 * VP2 FlatPageTransformer 唯一承担，两套转场不同时可见触发）+
 * 屏幕路由镜像（旧壳 AbyssRoot 的 when 分支逐字对齐，参数改由依赖快照与
 * 本 tab 栈供给；26 个 feature 模块签名零改动，FR-023）。
 *
 * - stateKey 命名空间：`tab:{index}:{screen.stateKey()}`（§5.3，禁止跨
 *   tab 同键并存 / 双页预览 —— N-UI-003 0.4 三重 runtime 契约裁决）；
 * - 返回键（§6.3）：先出子栈 → 子栈见底且非 tab 0 → 回 tab 0 → 系统默认；
 * - 子栈深度 > 1 → 通知控制器关闭 VP2 横滑（FR-006 / §6.4）；
 * - 进程重建首帧按 NavAction.TAB 处理，不播放推入动画（§6.2，ADR-005 FR-003）。
 */
@Composable
fun PagingTabContent(
    tabIndex: Int,
    controller: PagingShellController,
    deps: PagingShellDeps,
) {
    val registry = ServiceRegistry
    val settings = registry.settings
    val appContext = LocalContext.current
    val backStack = remember(tabIndex, controller) { controller.stack(tabIndex) }
    // 内置特权为主：「去授权」缺少 shell 级通道时切到首页并打开归墟控制台（只由首页标签消费）
    val pendingScreen by registry.pendingScreen.collectAsState()
    LaunchedEffect(pendingScreen, backStack) {
        if (tabIndex == 0 && pendingScreen == ServiceRegistry.PENDING_SCREEN_NEXUS && backStack != null) {
            ServiceRegistry.pendingScreen.value = null
            if (controller.currentTabIndex != tabIndex) controller.selectTab(tabIndex, smooth = false)
            backStack.push(Screen.Nexus)
        }
    }
    if (backStack == null) {
        // 子栈缺失（壳未挂载 / 索引起界）：fail-closed 空内容 + 诊断，不猜不闪退
        DiagnosticsLog.warn(
            DiagnosticsLog.Kind.GENERAL,
            subject = "paging-shell",
            message = "tab $tabIndex 子栈缺失（fail-closed 渲染空页）",
        )
        Box(Modifier.fillMaxSize())
        return
    }
    val shizukuStatus = deps.shizukuStatus
    val privilegeSnapshot = deps.privilegeSnapshot
    val onOpenCapability = deps.onOpenCapability

    // 屏幕级状态保持：本 tab 独立 holder（Fragment SavedStateRegistry 归属；
    // §5.3 双层归属单一：栈只在 Activity Bundle，表单态只在这里）
    val stateHolder = rememberSaveableStateHolder()

    // 插件本机状态版本（旧壳同款，本 tab 作用域）
    var pluginStateVersion by remember { mutableStateOf(0) }
    val bumpPluginState = { pluginStateVersion += 1 }
    val installedPluginIds = remember(pluginStateVersion) {
        registry.pluginInstaller.installed().map { it.id }.toSet()
    }

    // U3 生效态四分类计数（旧壳同构，dashboard 零 shell 依赖）
    val effectEntries by EffectStateStore.entries.collectAsState()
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

    // 恢复出的待重挂应用详情（一次性消费；key 不挂 pending 值 —— NB-15 同款纪律）
    LaunchedEffect(Unit) {
        val pkg = backStack.pendingAppDetailPackage ?: return@LaunchedEffect
        backStack.pendingAppDetailPackage = null
        val onAppManager = (backStack.current as? Screen.Tool)?.toolId == ToolCatalog.ID_APP_MANAGER
        if (!onAppManager) return@LaunchedEffect
        val app = registry.appInfoProvider.installedApps()
            .firstOrNull { it.packageName == pkg }
        if (app != null) backStack.push(Screen.AppManagerDetail(app))
    }

    // 返回键（§6.3）：子栈出栈 → 回 tab 0 → 系统默认；仅当前 tab 生效
    //（offscreen 页的 BackHandler 关门，多 tab 叠放不抢返回键）
    val isCurrentTab = controller.currentTabIndex == tabIndex
    BackHandler(enabled = isCurrentTab && (backStack.canPop || tabIndex != 0)) {
        if (backStack.canPop) {
            backStack.pop()
        } else {
            controller.selectTab(0, smooth = false)
        }
    }

    // 子栈深度 → VP2 横滑总闸（FR-006 / §6.4：详情页横滑禁用；
    // §6.4 降级矩阵：动效关闭档横滑同样关闭）
    val currentScreen = backStack.current
    LaunchedEffect(isCurrentTab, currentScreen, deps.motionEnabled) {
        if (isCurrentTab) {
            controller.onCurrentTabStateChanged(backStack.showBottomBar, deps.motionEnabled)
        }
    }

    // 内容底部让位（FR-018）：BNV 栏高（含 nav inset）+ IME inset + 呼吸位
    val barMetrics by BarInsetPolicy.metrics.collectAsState()
    val bottomClearance = with(LocalDensity.current) {
        (barMetrics.barHeightPx + barMetrics.imeInsetPx).toDp()
    } + BottomBreathingRoom

    // N-ANIM-002 FR-006①② / FR-007 双壳一致：过渡壳换页链路**全直切** ——
    // ① PUSH/POP 视差（it÷8 对 -it÷12）与 TAB 缩放 + 6dp 纵向位移档是
    // 「换页面很晃」的根因（症状②：flag 一旦开启即复发），全链路下线
    //（旧壳同批收口，两壳同一张动效分派表）；
    // ② 跨 tab 平移由 VP2 FlatPageTransformer（1:1 履带）唯一承担 ——
    // 本页 AnimatedContent 只承载同 tab 栈内路由，两套转场不得同时
    // 可见触发（N-UI-004 §7.5）；REDUCED 降级档语义重合（同为直切）。
    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = {
            EnterTransition.None togetherWith ExitTransition.None
        },
        label = "paging-tab-$tabIndex",
    ) { screen ->
        stateHolder.SaveableStateProvider(key = "tab:${tabIndex}:${screen.stateKey()}") {
            PagingScreenRouter(
                screen = screen,
                controller = controller,
                deps = deps,
                backStack = backStack,
                registry = registry,
                settings = settings,
                appContext = appContext,
                shizukuStatus = shizukuStatus,
                privilegeSnapshot = privilegeSnapshot,
                onOpenCapability = onOpenCapability,
                bottomClearance = bottomClearance,
                effectOverview = effectOverview,
                pluginStateVersion = pluginStateVersion,
                bumpPluginState = bumpPluginState,
                installedPluginIds = installedPluginIds,
            )
        }
    }
}

/**
 * 底部让位兜底（FR-018）：悬浮底栏会盖住页面底部的内容。少数页面自己按 [bottomClearance]
 * 给列表留白（[handlesOwnBottomClearance]）；其余页面（各类工具页、详情页）此前没有任何让位，
 * 底部的按钮 / 列表末尾够不着 —— 由壳层统一让出底栏高度。
 */
internal fun Screen.handlesOwnBottomClearance(): Boolean = when (this) {
    Screen.Dashboard, Screen.NavHub, Screen.Settings, Screen.Anur, Screen.PluginHub, is Screen.PluginDetail -> true
    else -> false
}

@Composable
internal fun BottomClearanceBox(screen: Screen, bottomClearance: Dp, content: @Composable () -> Unit) {
    Box(
        modifier = if (screen.handlesOwnBottomClearance()) Modifier else Modifier.padding(bottom = bottomClearance),
    ) { content() }
}

/** tab 内容底部呼吸位（BNV 已按实测栏高让位，此处补旧壳同款净空语义）。 */
private val BottomBreathingRoom = 24.dp

/**
 * 屏幕路由（旧壳 AbyssRoot 路由镜像）：when 分支与 v0.11.83 逐字对齐，
 * `backStack` 指向本 tab 子栈；过渡壳专属差异（玻璃降级 backdrop=null，
 * §4.5 PAGING_BRIDGE 静态 tint）按 N-UI-004 裁决。此镜像随 ADR-018 终态
 * 回归整体删除（桥接层删除清单成员）。
 */
@Composable
private fun PagingScreenRouter(
    screen: Screen,
    controller: PagingShellController,
    deps: PagingShellDeps,
    backStack: AbyssBackStack,
    registry: ServiceRegistry,
    settings: SettingsRepository,
    appContext: Context,
    shizukuStatus: ShizukuStatus,
    privilegeSnapshot: PrivilegeSnapshot,
    onOpenCapability: (Capability) -> Unit,
    bottomClearance: Dp,
    effectOverview: EffectOverview,
    pluginStateVersion: Int,
    bumpPluginState: () -> Unit,
    installedPluginIds: Set<String>,
) {
    BottomClearanceBox(screen, bottomClearance) {
        when (screen) {
            Screen.Dashboard -> DashboardScreen(
                // 过渡壳玻璃降级（§4.5）：页内玻璃全 Frosted（静态 tint，同 v0.8.0 收敛）
                backdrop = null,
                updateManager = registry.updateManager,
                onOpenTool = { backStack.push(Screen.Tool(it)) },
                bottomClearance = bottomClearance,
                quickToolIds = settings.quickToolIds,
                onQuickToolsChange = { settings.quickToolIds = it },
                autoCheckUpdates = settings.checkOnLaunch,
                shizukuUi = shizukuStatus.toShizukuUi(),
                installPermGranted = registry.installPermGranted(),
                snapshot = privilegeSnapshot,
                onOpenCapability = onOpenCapability,
                effectOverview = effectOverview,
                onOpenDiagnostics = {
                    backStack.push(Screen.SettingsSection(SettingsSections.DIAGNOSTICS))
                },
                // N-NXS-001 M4：归墟引擎卡（原权限管理）—— Provider 读数 + 控制台
                // 独立页入口 + 重新探测（双壳同构）。
                nexusProviders = rememberNexusProviderSummary(shizukuStatus),
                onOpenNexus = { backStack.push(Screen.Nexus) },
                onRefreshNexus = { registry.refreshNexus() },
            )

            Screen.NavHub -> NavHubScreen(
                bottomClearance = bottomClearance,
                onOpenTool = { backStack.push(Screen.Tool(it)) },
                snapshot = privilegeSnapshot,
            )

            Screen.Settings -> SettingsScreen(
                settings = registry.settings,
                onOpenSection = { backStack.push(Screen.SettingsSection(it)) },
                launcherIcons = registry.launcherIconGateway,
                bottomClearance = bottomClearance,
                githubAuth = registry.githubAuth,
            )

            // N-NXS-001 M4：归墟引擎控制台独立页（仪表盘首屏卡 / 工具箱页头 /
            // 设置权限分区三处入口，双壳同构）。
            Screen.Nexus -> {
                val nexusConsole = rememberNexusConsoleState(shizukuStatus, privilegeSnapshot)
                // FR-008：页面进入即重探设备读数（不跨会话缓存旧读数）
                LaunchedEffect(Unit) { registry.deviceRepositoryOrNull()?.refresh() }
                // P4：权限中心后端分区——进入即重探 su 可用性 + 会话快照
                LaunchedEffect(Unit) {
                    registry.privilegeCenterOrNull()?.run {
                        refreshAvailability()
                        refreshSessions()
                    }
                }
                // P5：进入即刷新远程签名档案链（接收后组合层自动重算）
                LaunchedEffect(Unit) { registry.refreshCompatArchive() }
                NexusConsoleScreen(
                    state = nexusConsole,
                    onBack = { backStack.pop() },
                    onRefresh = { registry.refreshNexus() },
                    onStartRoot = { registry.startNexus() },
                    onOpenShizuku = deps.onOpenShizuku,
                    onReprobeDevice = { registry.deviceRepositoryOrNull()?.refresh() },
                    onRunIdentityProbe = { registry.privilegeCenterOrNull()?.runIdentityProbe() },
                    onAnswerConfirmation = { registry.privilegeCenterOrNull()?.answerConfirmation(it) },
                    shellChannelReady = privilegeSnapshot.has(com.abyss.tools.core.common.Capability.SHIZUKU_SHELL),
                    onPairWireless = { host, port, code -> registry.pairWireless(host, port, code) },
                    onStartWireless = { host, port -> registry.startViaWireless(host, port) },
                    onGrantPrivilege = { registry.grantBuiltinPrivilege(it) },
                    onAuthorizeBuiltin = { kindKey, host, port -> registry.authorizeBuiltin(kindKey, host, port) },
                    onVerifyBuiltin = { registry.verifyBuiltin() },
                    onRevokeBuiltin = { registry.revokeBuiltin() },
                    onAuthorizeWirelessChannel = { host, connectPort, pairingPort, code ->
                        registry.authorizeWirelessChannel(host, connectPort, pairingPort, code)
                    },
                    onDisconnectWirelessChannel = { registry.disconnectWirelessChannel() },
                    onRevokeWirelessPairingChannel = { registry.revokeWirelessPairingChannel() },
                    onPinAction = { action -> registry.privilegeCenterOrNull()?.applyPinAction(action) }, // P11-E：钉选管理（双壳成对）
                )
            }

            // FEAT-048 anurjs：模块库 / 详情与运行容器 / 审计接线台（第 5 个 tab）
            Screen.Anur -> AnurScreen(
                repository = registry.anurRegistry.repository,
                store = registry.anurStoreRepository,
                onOpenModule = { backStack.push(Screen.AnurDetail(it)) },
                onOpenAudit = { backStack.push(Screen.AnurAudit) },
                bottomClearance = bottomClearance,
                onBack = null,
            )

            is Screen.AnurDetail -> AnurDetailScreen(
                moduleId = screen.moduleId,
                registry = registry.anurRegistry,
                onBack = { backStack.pop() },
            )

            Screen.AnurAudit -> AnurAuditScreen(
                registry = registry.anurRegistry,
                onBack = { backStack.pop() },
            )

            is Screen.SettingsSection -> SettingsSectionScreen(
                sectionId = screen.sectionId,
                settings = registry.settings,
                updateManager = registry.updateManager,
                versionName = AppInfo.VERSION_NAME,
                launcherIcons = registry.launcherIconGateway,
                onClearPluginCache = { registry.pluginInstaller.clearCache() },
                // N-UPD-005：更新分区镜像可选（共享路由器，probeCache 互通）
                mirrorRouter = registry.mirrorRouter,
                onRestartOnboarding = deps.onReopenOnboarding,
                sessionLog = registry.sessionLog,
                onUndoEvent = { eventId ->
                    registry.undoCenter.undo(eventId).humanMessage()
                },
                onBack = { backStack.pop() },
                // N-BG-001 §3.2：动态背景仓储（系统壁纸桥一键启动消费；双壳同构）。
                backgroundRepository = registry.backgroundRepository,
                // N-UI-006：自定义壁纸状态注入（双壳同构，旧壳同款单点扇出）。
                wallpaper = controller.wallpaperController,
                // N-UI-008：深渊 HUD 独立主题控制器（双壳同构，独立 pref）。
                hudTheme = registry.hudTheme,
                onOpenAppearanceDetail = { pageId ->
                    backStack.push(Screen.AppearanceDetail(pageId))
                },
                onOpenThemeHub = { backStack.push(Screen.ThemeHub) },
                announcements = registry.announcements,
                githubAuth = registry.githubAuth,
                onOpenAccountSection = {
                    backStack.push(Screen.SettingsSection(SettingsSections.ACCOUNT))
                },
                // N-NXS-001：归墟引擎摘要与控制台入口（设置 → 权限分区，双壳同构；
                // M4 起直达控制台独立页）
                nexusSummary = rememberNexusPermissionSummary(),
                onOpenNexus = { backStack.push(Screen.Nexus) },
                // N-PRW-001：提权工作台（归墟卡之后 · 五档阶梯 / Shizuku 四态，双壳同构）
                workbench = rememberPrivilegeWorkbenchState(shizukuStatus, privilegeSnapshot),
                workbenchSnapshot = privilegeSnapshot,
                onOpenWorkbenchCapability = onOpenCapability,
            )

            // N-UI-005 · 外观三级详情页（设置 → 界面 → 详情，双壳同构）
            is Screen.AppearanceDetail -> AppearanceDetailScreen(
                pageId = screen.pageId,
                settings = registry.settings,
                launcherIcons = registry.launcherIconGateway,
                onBack = { backStack.pop() },
                // N-UI-006 · 自定义壁纸页注入（双壳同构；动态背景让位接线同旧壳）。
                wallpaper = controller.wallpaperController,
                staticBackgroundActive = settings.bgEnabled && settings.bgUri != null,
                dynamicBackgroundActive = controller.dynamicBackgroundActive,
                onYieldDynamicBackground = {
                    registry.backgroundRepository.disable()
                        .onFailure { failure ->
                            DiagnosticsLog.warn(
                                DiagnosticsLog.Kind.GENERAL,
                                subject = "in-app-wallpaper",
                                message = "动态背景让位失败：${failure.javaClass.simpleName}",
                            )
                        }
                },
            )

            // 主题中心 / 主题设置页（双壳同构，旧壳 AbyssRoot 同款接线）
            Screen.ThemeHub -> ThemeHubScreen(
                settings = registry.settings,
                onBack = { backStack.pop() },
                onOpenThemeSettings = { id -> backStack.push(Screen.ThemeSettings(id.name)) },
                onOpenAppearanceDetail = { pageId -> backStack.push(Screen.AppearanceDetail(pageId)) },
            )
            is Screen.ThemeSettings -> ThemeSettingsScreen(
                themeId = screen.themeId,
                settings = registry.settings,
                hudTheme = registry.hudTheme,
                onBack = { backStack.pop() },
                onOpenAppearanceDetail = { pageId -> backStack.push(Screen.AppearanceDetail(pageId)) },
            )

            Screen.MpkgScan -> MpkgScanScreen(
                settings = registry.settings,
                repo = registry.backgroundRepository,
                mpkg = registry.mpkgExtractor,
                scanner = registry.mpkgScanner,
                store = registry.mpkgScanStore,
                wallpaper = controller.wallpaperController,
                applyOpenAssociation = { enabled ->
                    MpkgOpenAssociation.apply(appContext, enabled)
                },
                onBack = { backStack.pop() },
            )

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
                agentRelease = registry.agentRelease,
                // FR-018：内容在底栏（BNV 栏高 + IME inset）下方收尾，不被栏盖住
                bottomClearance = bottomClearance,
            )

            is Screen.PluginDetail -> PluginDetailScreen(
                pluginId = screen.pluginId,
                repository = registry.pluginRepository,
                channelClient = registry.channelClient,
                installer = registry.pluginInstaller,
                backdrop = null,
                onBack = { backStack.pop() },
                onPluginsChanged = bumpPluginState,
                bottomClearance = bottomClearance,
                onEnterPlugin = if (screen.pluginId == "abyss-plugin-virus-guard") {
                    { PluginAppLauncher.launch(appContext, "com.abyss.plugin.virusguard") }
                } else {
                    null
                },
            )

            is Screen.AppManagerDetail -> AppDetailScreen(
                app = screen.app,
                provider = registry.appInfoProvider,
                gateway = registry.nexusShellGateway,
                shizukuStatus = shizukuStatus,
                onRequestShizukuPermission = deps.onRequestShizukuPermission,
                onOpenShizuku = deps.onOpenShizuku,
                onBack = { backStack.pop() },
            )

            is Screen.Tool -> {
                // 「以受限模式进入」已取消：工具页一律直达；缺少特权通道时由功能页与
                // 执行流水如实给出输出提示（不再在路由层拦截）。
                when (screen.toolId) {
                    ToolCatalog.ID_BATTERY_DISGUISE -> BatterySpoofScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        settings = registry.disguiseSettings,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    ToolCatalog.ID_MODEL_DISGUISE -> ModelSpoofScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        settings = registry.disguiseSettings,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    ToolCatalog.ID_SIGNAL_DISGUISE -> SignalSpoofScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        settings = registry.disguiseSettings,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    ToolCatalog.ID_LOCATION_DISGUISE -> LocationSpoofScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        settings = registry.disguiseSettings,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    ToolCatalog.ID_APP_MANAGER -> AppManagerScreen(
                        provider = registry.appInfoProvider,
                        gateway = registry.nexusShellGateway,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        onOpenApp = { backStack.push(Screen.AppManagerDetail(it)) },
                    )

                    ToolCatalog.ID_SHIZUKU_KIT -> ShizukuKitScreen(
                        gateway = registry.nexusShellGateway,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        // N-NXS-001 M4：页头「归墟引擎」直达控制台独立页
                        onOpenNexus = { backStack.push(Screen.Nexus) },
                    )

                    ToolCatalog.ID_QR_CRAFT -> QrCraftScreen(
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_POLYGLOT -> PolyglotScreen(
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_TASK_BLUEPRINT -> BlueprintScreen(
                        gateway = registry.nexusShellGateway,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_AUTOMATION -> BlueprintScreen(
                        gateway = registry.nexusShellGateway,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        initialTab = BlueprintTab.AUTOMATION,
                    )

                    ToolCatalog.ID_DYNAMIC_ISLAND -> IslandScreen(
                        onBack = { backStack.pop() },
                    )

                    // N-UI-006 回滚（用户指令「删掉自定义壁纸、恢复系统壁纸桥按钮」）：
                    // 应用内壁纸功能页入口随壁纸分区重组回滚恢复（双壳同构）。
                    ToolCatalog.ID_LIVE_WALLPAPER -> WallpaperScreen(
                        wallpaper = controller.wallpaperController,
                        staticBackgroundActive = settings.bgEnabled && settings.bgUri != null,
                        dynamicBackgroundActive = controller.dynamicBackgroundActive,
                        onYieldDynamicBackground = {
                            registry.backgroundRepository.disable()
                                .onFailure { failure ->
                                    DiagnosticsLog.warn(
                                        DiagnosticsLog.Kind.GENERAL,
                                        subject = "in-app-wallpaper",
                                        message = "动态背景让位失败：${failure.javaClass.simpleName}",
                                    )
                                }
                        },
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_TERMINAL -> TerminalScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_SANDBOX_SPACE, ToolCatalog.ID_DUAL_OPEN -> SandboxScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_MEDIA_LAB -> MediaLabScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-IMG-001：图像实验室（零权限门槛，纯平台 API 本地处理）──
                    ToolCatalog.ID_IMAGE_LAB -> ImageLabScreen(
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_NET_AUDIT -> NetOptScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    // ── N-LSND-001：局域网互传（零能力门槛，页面离开即停服务）──
                    ToolCatalog.ID_LAN_TRANSFER -> LanTransferScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-LOG-001：Logcat 查看器（shell uid 读 logcat）──
                    ToolCatalog.ID_LOGCAT -> LogcatScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    // ── N-CLN-001：存储清理（shell uid 扫描 / 删除）──
                    ToolCatalog.ID_STORAGE_CLEAN -> CleanerScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    // ── N-FM-001：文件管理器（SAF + shell 双通道 · 快速环境 · 回收站）──
                    ToolCatalog.ID_FILE_MANAGER -> {
                        val entryContext = LocalContext.current
                        FileMgrScreen(
                            shizukuStatus = shizukuStatus,
                            gateway = registry.nexusShellGateway,
                            onBack = { backStack.pop() },
                            onOpenPreview = { uri, name ->
                                val lower = name.lowercase()
                                when {
                                    lower.endsWith(".db") || lower.endsWith(".sqlite") ||
                                        lower.endsWith(".sqlite3") || lower.endsWith(".db3") -> {
                                        StructuredFileHandoff.sqlite = uri to name
                                        backStack.push(Screen.Tool(ToolCatalog.ID_SQLITE_VIEWER))
                                    }
                                    lower.endsWith(".so") -> {
                                        StructuredFileHandoff.elf = uri to name
                                        backStack.push(Screen.Tool(ToolCatalog.ID_ELF_INSPECTOR))
                                    }
                                    else -> entryContext.startActivity(
                                        Intent(entryContext, com.abyss.tools.PreviewOpenActivity::class.java).apply {
                                            action = Intent.ACTION_SEND
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            clipData = ClipData.newUri(entryContext.contentResolver, name, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        },
                                    )
                                }
                            },
                            onShare = { intent ->
                                entryContext.startActivity(Intent.createChooser(intent, "分享文件"))
                            },
                        )
                    }

                    // ── N-ELF-001：ELF 检查器（纯 JVM 静态解析，零权限）──
                    ToolCatalog.ID_ELF_INSPECTOR -> {
                        val handoff = StructuredFileHandoff.elf
                        StructuredFileHandoff.elf = null
                        ElfLabScreen(
                            onBack = { backStack.pop() },
                            initial = handoff,
                        )
                    }

                    // ── N-PMON-001：进程监视器 ──
                    ToolCatalog.ID_PROCESS_MONITOR -> SysProbeScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    // ── N-SETE-001：SetEdit（哨兵键路由）──
                    ToolCatalog.ID_SETTINGS_EDITOR -> SetEditScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                        onOpenTool = { id -> backStack.push(Screen.Tool(id)) },
                    )

                    // ── N-SQLV-001：SQLite 查看器 ──
                    ToolCatalog.ID_SQLITE_VIEWER -> {
                        val handoff = StructuredFileHandoff.sqlite
                        StructuredFileHandoff.sqlite = null
                        SqlLabScreen(
                            onBack = { backStack.pop() },
                            initial = handoff,
                        )
                    }

                    // ── N-WPV-001：网页预览工作室 ──
                    ToolCatalog.ID_WEB_PREVIEW -> WebPreviewScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-HFS-001：HTTP 文件服务器 ──
                    ToolCatalog.ID_HTTP_SHARE -> HttpShareScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-ENCR-001：文件加密 ──
                    ToolCatalog.ID_FILE_CRYPT -> FileCryptScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-UIA-001：UI 层级分析 ──
                    ToolCatalog.ID_UI_ANALYZER -> UiaScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    // ── N-COLP-001：取色器 ──
                    ToolCatalog.ID_PICK_COLOR -> PickLabScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-MCP-001：MCP 能力服务 ──
                    ToolCatalog.ID_MCP_SERVICE -> McpScreen(
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    // ── N-CLP-001：剪贴板历史（前台零权限记录 / Shizuku 用户服务后台记录）──
                    ToolCatalog.ID_CLIPBOARD_HISTORY -> ClipboardScreen(
                        shizukuStatus = shizukuStatus,
                        hub = registry.clipboardHub,
                        onBack = { backStack.pop() },
                    )

                    // ── N-DBL-001：预装应用清理（shell uid 执行 pm）──
                    ToolCatalog.ID_DEBLOAT -> DebloatScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_DOWNLOADER -> DownloaderScreen(
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_BACKUP -> BackupScreen(
                        onBack = { backStack.pop() },
                    )

                    // ── N-ZIP-001：压缩档实验室（零能力门槛，SAF 选档）──
                    ToolCatalog.ID_ARCHIVE_LAB -> ArchiveLabScreen(
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_SYS_CONTROL -> SysControlScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_WIDGET_STUDIO -> WidgetStudioScreen(
                        onOpenTool = { backStack.push(Screen.Tool(it)) },
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_PRIVACY_GUARD -> PrivacyGuardScreen(
                        gateway = registry.nexusShellGateway,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        secureScreen = settings.secureScreen,
                        onSecureScreenChange = { settings.secureScreen = it },
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    ToolCatalog.ID_BATTERY_DOCTOR -> BatteryDoctorScreen(
                        gateway = registry.nexusShellGateway,
                        shizukuStatus = shizukuStatus,
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                        privilegeSnapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                    )

                    ToolCatalog.ID_DEVICE_ADMIN -> DeviceAdminScreen(
                        gateway = registry.devicePolicyGateway,
                        snapshot = privilegeSnapshot,
                        onOpenCapability = onOpenCapability,
                        onBack = { backStack.pop() },
                    )

                    // ── N-AUPD-001：应用更新跟踪器（GitHub Releases 源）──
                    ToolCatalog.ID_APP_UPDATE -> AppUpdateScreen(
                        installGateway = registry.apkInstallGateway,
                        onBack = { backStack.pop() },
                    )

                    // 统一病毒拦截（v0.12.154）：内置「深渊护盾」已并入 abyss-plugin-virus-guard，
                    // 已安装则拉起插件自己的 Material 3 拦截页；未安装保留插件承载说明页。
                    ToolCatalog.ID_VIRUS_GUARD -> {
                        if ("abyss-plugin-virus-guard" in installedPluginIds &&
                            PluginAppLauncher.launch(appContext, "com.abyss.plugin.virusguard")
                        ) {
                            backStack.pop()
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

                    ToolCatalog.ID_PROVIDER_PROBE -> ProviderProbeScreen(
                        shizukuStatus = shizukuStatus,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_SCENARIO_ENGINE -> ScenarioScreen(
                        shizukuStatus = shizukuStatus,
                        gateway = registry.nexusShellGateway,
                        foregroundSource = ScenarioForegroundSource {
                            UsageStatsForegroundSensor.latestForeground(appContext)
                        },
                        onRequestShizukuPermission = deps.onRequestShizukuPermission,
                        onOpenShizuku = deps.onOpenShizuku,
                        onBack = { backStack.pop() },
                    )

                    ToolCatalog.ID_TELEMETRY -> TelemetryScreen(
                        onBack = { backStack.pop() },
                    )

                    else -> ToolScreen(
                        toolId = screen.toolId,
                        onOpenPlugin = { pluginId ->
                            if (pluginId.isBlank()) {
                                // FEAT-034 AC-007 同款：全 app 只有一个插件中心深度
                                controller.selectTab(2, smooth = true)
                            } else {
                                backStack.push(Screen.PluginDetail(pluginId))
                            }
                        },
                        onBack = { backStack.pop() },
                        installedPluginIds = installedPluginIds,
                        onEnterPlugin = if (screen.toolId == ToolCatalog.ID_VIRUS_GUARD) {
                            { PluginAppLauncher.launch(appContext, "com.abyss.plugin.virusguard") }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

/** core:shell 状态 → 仪表盘徽章语义（旧壳同款映射，私有镜像）。 */
private fun ShizukuStatus.toShizukuUi(): ShizukuUi = when (val s = this) {
    ShizukuStatus.NotRunning -> ShizukuUi.NotRunning
    is ShizukuStatus.Running -> when {
        // ADR-025：归墟在提供通道时不说「Shizuku 已授权」，按实际通道说话
        s.provider == ChannelProvider.NEXUS -> ShizukuUi.BuiltinReady
        s.authorized -> ShizukuUi.Authorized
        else -> ShizukuUi.RunningUnauthorized
    }
}
