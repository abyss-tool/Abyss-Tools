package com.abyss.tools.ui

/**
 * P8-A · AbyssRoot.kt 拆分产物（N-ENG-012 台账销记批）。
 * 提取式迁移：代码逐字保留，行为零变化；可见性仅按跨文件引用最小放宽。
 */
import android.content.ClipData
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.common.Capability
import com.abyss.tools.core.common.PrivilegeSnapshot
import com.abyss.tools.core.common.ToolCatalog
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.feature.appmgr.AppManagerScreen
import com.abyss.tools.feature.appupdate.AppUpdateScreen
import com.abyss.tools.feature.backup.BackupScreen
import com.abyss.tools.feature.battery.BatteryDoctorScreen
import com.abyss.tools.feature.battery.TelemetryScreen
import com.abyss.tools.feature.blueprint.BlueprintScreen
import com.abyss.tools.feature.blueprint.BlueprintTab
import com.abyss.tools.feature.disguise.BatterySpoofScreen
import com.abyss.tools.feature.disguise.LocationSpoofScreen
import com.abyss.tools.feature.archivelab.ArchiveLabScreen
import com.abyss.tools.feature.disguise.ModelSpoofScreen
import com.abyss.tools.feature.disguise.ProviderProbeScreen
import com.abyss.tools.feature.disguise.SignalSpoofScreen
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
import com.abyss.tools.feature.lantransfer.LanTransferScreen
import com.abyss.tools.feature.clipboard.ClipboardScreen
import com.abyss.tools.feature.logcat.LogcatScreen
import com.abyss.tools.feature.debloat.DebloatScreen
import com.abyss.tools.feature.media.MediaLabScreen
import com.abyss.tools.feature.navhub.ToolScreen
import com.abyss.tools.feature.statusbar.StatusBarTuningScreen
import com.abyss.tools.feature.netaudit.NetOptScreen
import com.abyss.tools.feature.downloader.DownloaderScreen
import com.abyss.tools.feature.plugins.PluginAppLauncher
import com.abyss.tools.feature.privacyguard.PrivacyGuardScreen
import com.abyss.tools.feature.polyglot.PolyglotScreen
import com.abyss.tools.feature.qrcraft.QrCraftScreen
import com.abyss.tools.feature.sandbox.SandboxScreen
import com.abyss.tools.feature.shizukukit.ShizukuKitScreen
import com.abyss.tools.privilege.UsageStatsForegroundSensor
import com.abyss.tools.feature.syspower.DeviceAdminScreen
import com.abyss.tools.feature.syspower.ScenarioForegroundSource
import com.abyss.tools.feature.syspower.ScenarioScreen
import com.abyss.tools.feature.syspower.SysControlScreen
import com.abyss.tools.feature.terminal.TerminalScreen
import com.abyss.tools.feature.wallpaper.InAppWallpaperController
import com.abyss.tools.feature.wallpaper.WallpaperScreen
import com.abyss.tools.feature.widgets.WidgetStudioScreen
import com.abyss.tools.feature.settings.SettingsRepository
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.core.common.background.ResolvedBackground

@Composable
internal fun AbyssToolRoute(
    screen: Screen.Tool,
    backStack: AbyssBackStack,
    registry: ServiceRegistry,
    settings: SettingsRepository,
    shizukuStatus: ShizukuStatus,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenCapability: (Capability) -> Unit,
    privilegeSnapshot: PrivilegeSnapshot,
    installedPluginIds: Set<String>,
    appContext: android.content.Context,
    backgroundRepo: BackgroundRepository,
    resolvedBackground: ResolvedBackground,
    wallpaperController: InAppWallpaperController,
) {
    when (screen.toolId) {
                                // ── 伪装四件套（v0.3 内置化：真实功能页）──────────
                                ToolCatalog.ID_BATTERY_DISGUISE -> BatterySpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                ToolCatalog.ID_MODEL_DISGUISE -> ModelSpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                ToolCatalog.ID_SIGNAL_DISGUISE -> SignalSpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                ToolCatalog.ID_LOCATION_DISGUISE -> LocationSpoofScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    settings = registry.disguiseSettings,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                // ── v0.4：七个内置工具落地真实功能页 ──────────────────
                                ToolCatalog.ID_APP_MANAGER -> AppManagerScreen(
                                    provider = registry.appInfoProvider,
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    onOpenApp = { backStack.push(Screen.AppManagerDetail(it)) },
                                )

                                ToolCatalog.ID_SHIZUKU_KIT -> ShizukuKitScreen(
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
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
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_AUTOMATION -> BlueprintScreen(
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    initialTab = BlueprintTab.AUTOMATION,
                                )

                                ToolCatalog.ID_DYNAMIC_ISLAND -> IslandScreen(
                                    onBack = { backStack.pop() },
                                )

                                // N-UI-006 回滚（用户指令「删掉自定义壁纸、恢复系统壁纸桥按钮」）：
                                // 应用内壁纸功能页入口随壁纸分区重组回滚恢复。
                                ToolCatalog.ID_LIVE_WALLPAPER -> WallpaperScreen(
                                    wallpaper = wallpaperController,
                                    staticBackgroundActive = settings.bgEnabled && settings.bgUri != null,
                                    dynamicBackgroundActive = resolvedBackground.active,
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
                                    gateway = registry.nexusShellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    linux = registry.linuxRuntime.terminalBackend,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_SANDBOX_SPACE, ToolCatalog.ID_DUAL_OPEN -> SandboxScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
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
                                            // N-FM-001 FR-008 二级路由：结构化格式交专页，其余走通用预览。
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

                                // ── N-PMON-001：进程监视器（dump 快照 · 强停读回断言）──
                                ToolCatalog.ID_PROCESS_MONITOR -> SysProbeScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-SETE-001：SetEdit（哨兵键路由回功能页栈）──
                                ToolCatalog.ID_SETTINGS_EDITOR -> SetEditScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    onBack = { backStack.pop() },
                                    onOpenTool = { id -> backStack.push(Screen.Tool(id)) },
                                )

                                // ── N-SQLV-001：SQLite 查看器（工作副本只读 · 显式编辑）──
                                ToolCatalog.ID_SQLITE_VIEWER -> {
                                    val handoff = StructuredFileHandoff.sqlite
                                    StructuredFileHandoff.sqlite = null
                                    SqlLabScreen(
                                        onBack = { backStack.pop() },
                                        initial = handoff,
                                    )
                                }

                                // ── N-WPV-001：网页预览工作室（WebView 零网络本地预览）──
                                ToolCatalog.ID_WEB_PREVIEW -> WebPreviewScreen(
                                    onBack = { backStack.pop() },
                                )

                                // ── N-HFS-001：HTTP 文件服务器（页面可见才运行）──
                                ToolCatalog.ID_HTTP_SHARE -> HttpShareScreen(
                                    onBack = { backStack.pop() },
                                )

                                // ── N-ENCR-001：文件加密（abyssenc-v1 容器）──
                                ToolCatalog.ID_FILE_CRYPT -> FileCryptScreen(
                                    onBack = { backStack.pop() },
                                )

                                // ── N-UIA-001：UI 层级分析（dump 快照 · 零 AccessibilityService）──
                                ToolCatalog.ID_UI_ANALYZER -> UiaScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-COLP-001：取色器（图片取色 · 零权限）──
                                ToolCatalog.ID_PICK_COLOR -> PickLabScreen(
                                    onBack = { backStack.pop() },
                                )

                                // ── N-MCP-001：MCP 能力服务（默认关闭 · 页面可见才运行）──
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

                                // ── N-DL-001：多线程下载器（零能力门槛，快照流驱动）──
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
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                ToolCatalog.ID_WIDGET_STUDIO -> WidgetStudioScreen(
                                    onOpenTool = {
                                        backStack.push(Screen.Tool(it))
                                    },
                                    onBack = { backStack.pop() },
                                )

                                // ── N-PRV-001（v0.10.10）：隐私守卫占位转正 ──
                                ToolCatalog.ID_PRIVACY_GUARD -> PrivacyGuardScreen(
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    secureScreen = settings.secureScreen,
                                    onSecureScreenChange = { settings.secureScreen = it },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                // ── N-BAT-001（v0.10.11）：电池与性能占位转正 ──
                                ToolCatalog.ID_BATTERY_DOCTOR -> BatteryDoctorScreen(
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
                                )

                                // ── N-DO-001（v0.10.19）：设备管理器能力面板 ──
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

                                // ── SHL-008（v0.11.14）：Provider 能力探测（只读诊断）──
                                ToolCatalog.ID_PROVIDER_PROBE -> ProviderProbeScreen(
                                    shizukuStatus = shizukuStatus,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-SCN-001（v0.12 M3）：场景化性能引擎 ──
                                ToolCatalog.ID_SCENARIO_ENGINE -> ScenarioScreen(
                                    shizukuStatus = shizukuStatus,
                                    gateway = registry.nexusShellGateway,
                                    foregroundSource = ScenarioForegroundSource {
                                        UsageStatsForegroundSensor.latestForeground(appContext)
                                    },
                                    onRequestShizukuPermission = onRequestShizukuPermission,
                                    onOpenShizuku = onOpenShizuku,
                                    onBack = { backStack.pop() },
                                )

                                // ── N-VIZ-001（v0.12 M3）：设备健康时间线（本地遥测）──
                                ToolCatalog.ID_TELEMETRY -> TelemetryScreen(
                                    onBack = { backStack.pop() },
                                )

                                // ── N-SBAR-001（v0.12）：状态栏调整控制 ──
                                // 取权经 onOpenCapability（app 层 CapabilityGuideIntents）；
                                // 实验性 Shizuku 方式只经 ShellGateway（Composable 内零 Shizuku 直调）。
                                ToolCatalog.ID_STATUS_BAR_TUNING -> StatusBarTuningScreen(
                                    gateway = registry.nexusShellGateway,
                                    shizukuStatus = shizukuStatus,
                                    privilegeSnapshot = privilegeSnapshot,
                                    onOpenCapability = onOpenCapability,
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
                                            { PluginAppLauncher.launch(appContext, "com.abyss.plugin.virusguard") }
                                        } else {
                                            null
                                        },
                                    )
    }
}
