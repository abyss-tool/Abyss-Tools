package com.abyss.tools

import android.app.Application
import android.content.Context
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.AbyssServiceChannels
import com.abyss.tools.core.common.AppInfo
import com.abyss.tools.core.common.security.SignatureVerificationException
import com.abyss.tools.core.common.CrashGuard
import com.abyss.tools.core.common.LauncherIcon
import com.abyss.tools.core.common.LauncherIconGateway
import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.common.diagnostics.DiagnosticsLog
import com.abyss.tools.core.common.diagnostics.DiagnosticExporter
import com.abyss.tools.core.plugin.DependencyResolver
import com.abyss.tools.core.plugin.PluginBroker
import com.abyss.tools.core.plugin.PluginChannelClient
import com.abyss.tools.core.plugin.PluginInstaller
import com.abyss.tools.core.plugin.PluginRepository
import com.abyss.tools.core.plugin.SessionGrantIssuer
import com.abyss.tools.core.shell.SessionActor
import com.abyss.tools.core.shell.ShizukuClipboardGateway
import com.abyss.tools.core.shell.SessionLog
import com.abyss.tools.core.shell.SessionOutcome
import com.abyss.tools.core.shell.SessionLogHub
import com.abyss.tools.core.designsystem.component.ExecConsoleIssue
import com.abyss.tools.core.designsystem.component.ExecConsoleState
import com.abyss.tools.core.shell.ExecChannelIssue
import com.abyss.tools.core.shell.ExecEvent
import com.abyss.tools.core.shell.ExecJournal
import com.abyss.tools.core.shell.ExecStream
import com.abyss.tools.core.shell.ShellGateway
import com.abyss.tools.core.shell.ShellGatewayHub
import com.abyss.tools.backend.RootBackendAssembly
import com.abyss.tools.core.privilege.backend.nexusd.ActivationDeclined
import com.abyss.tools.core.privilege.backend.nexusd.ActivationRoute
import com.abyss.tools.core.privilege.backend.nexusd.ActivationRouteKind
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.ShizukuShellGateway
import com.abyss.tools.core.linuxruntime.LinuxPluginPackages
import com.abyss.tools.core.linuxruntime.LinuxRuntimeGateway
import com.abyss.tools.core.linuxruntime.PackageCallerTrust
import com.abyss.tools.core.plugin.CapabilityBinder
import com.abyss.tools.core.plugin.LinuxSessionRegistry
import com.abyss.tools.core.shell.ShizuposedProbe
import com.abyss.tools.core.shell.ShizuposedStatus
import com.abyss.tools.core.shell.ShizukuStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.abyss.tools.backend.SecureAdbKeyStore
import com.abyss.tools.backend.WirelessKeyStoreAssembly
import com.abyss.tools.core.shell.wireless.WirelessAdb
import com.abyss.tools.core.shell.wireless.AdbKeyManager
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import com.abyss.tools.core.shell.UndoCenter
import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.common.NexusFacet
import com.abyss.tools.core.privilege.HostGrantGate
import com.abyss.tools.core.privilege.PrivilegeClient
import com.abyss.tools.feature.downloader.DownloaderRepository
import com.abyss.tools.core.plugin.NexusMigration
import com.abyss.tools.nexus.NexusAuditBridge
import com.abyss.tools.nexus.NexusBinderRegistry
import com.abyss.tools.nexus.NexusCallerResolver
import com.abyss.tools.nexus.NexusGrantPolicy
import com.abyss.tools.nexus.NexusHookScheduler
import com.abyss.tools.nexus.NexusPrivilegeClient
import com.abyss.tools.nexus.NexusRuntimeMonitor
import com.abyss.tools.nexus.NexusShellGateway
import com.abyss.tools.nexus.NexusShellAdapter
import com.abyss.tools.nexus.NexusStarter
import com.abyss.tools.nexus.toFacet
import com.abyss.tools.core.update.AgentReleaseManager
import com.abyss.tools.core.update.ApkInstallGateway
import com.abyss.tools.core.update.HttpTransport
import com.abyss.tools.core.update.ManifestCache
import com.abyss.tools.core.update.MirrorLatencyProbe
import com.abyss.tools.core.update.MirrorRouter
import com.abyss.tools.core.update.MirroredTransport
import com.abyss.tools.core.update.OkHttpTransport
import com.abyss.tools.core.update.SignedHttpTransport
import com.abyss.tools.core.update.UpdateFastFlags
import com.abyss.tools.core.update.UpdateManager
import com.abyss.tools.core.update.signed
import com.abyss.tools.feature.appmgr.AppInfoProvider
import com.abyss.tools.feature.appmgr.PackageManagerProvider
import com.abyss.tools.feature.background.AndroidSystemWallpaperGateway
import com.abyss.tools.feature.background.BackgroundRepository
import com.abyss.tools.feature.background.MpkgScanStore
import com.abyss.tools.feature.background.MpkgScanner
import com.abyss.tools.feature.background.SystemWallpaperGateway
import com.abyss.tools.feature.battery.TelemetryDiagnostics
import com.abyss.tools.feature.clipboard.ClipboardHub
import com.abyss.tools.feature.clipboard.ClipboardHubWiring
import com.abyss.tools.feature.clipboard.ClipboardUserService
import com.abyss.tools.feature.battery.TelemetryHub
import com.abyss.tools.feature.syspower.ScenarioAutoApplyHub
import com.abyss.tools.feature.blueprint.TriggerReceiver
import com.abyss.tools.feature.interactive.MpkgExtractor
import com.abyss.tools.feature.disguise.DisguiseSettings
import com.abyss.tools.feature.settings.HudThemeController
import com.abyss.tools.feature.settings.SettingsRepository
import com.abyss.tools.feature.syspower.AndroidDevicePolicyGateway
import com.abyss.tools.feature.syspower.DevicePolicyGateway
import com.abyss.tools.core.anur.AnurAvailability
import com.abyss.tools.core.anur.AnurInstallResult
import com.abyss.tools.feature.anur.AnurBuiltinPins
import com.abyss.tools.feature.anur.AnurIntervalScheduler
import com.abyss.tools.feature.anur.AnurRegistry
import com.abyss.tools.feature.anur.AnurRuntimeHub
import com.abyss.tools.feature.anur.AnurStoreRepository
import com.abyss.tools.feature.anur.AnurStoreSignatureException
import com.abyss.tools.feature.anur.AnurStoreTransport
import com.abyss.tools.feature.backup.BackupEngine
import com.abyss.tools.telemetry.DeviceTelemetrySampler
import com.abyss.tools.privilege.AbyssDeviceAdminReceiver
import com.abyss.tools.install.PackageInstallerApkGateway
import com.abyss.tools.install.PublisherSignatures
import com.abyss.tools.appearance.AppearancePublisher
import com.abyss.tools.appearance.AppearanceSnapshotFactory
import com.abyss.tools.plugin.api.PluginContract
import com.abyss.tools.privilege.AndroidPrivilegeProbe
import com.abyss.tools.privilege.PrivilegeRepository
import com.abyss.tools.device.AndroidDeviceProbe
import com.abyss.tools.device.DeviceRepository
import com.abyss.tools.device.toDeviceFacet
import java.io.File

/**
 * 手动 DI（框架期不引 Hilt —— 零代码生成依赖，KSP/kapt 面为零，
 * CI 编译面最小）。规模上来后迁移 Hilt 只改本文件。
 */
object ServiceRegistry {

    lateinit var settings: SettingsRepository
    lateinit var pluginRepository: PluginRepository
    lateinit var channelClient: PluginChannelClient
    lateinit var pluginInstaller: PluginInstaller
    lateinit var updateManager: UpdateManager

    /**
     * N-UI-008 · 深渊 HUD 独立主题控制器（旁路皮肤）：独立 pref 文件
     * abyss_hud_theme，不读写 settings 任何键 —— 独立实例与既有主题仓储
     * 物理隔离（§0「不写共享存储」）。
     */
    lateinit var hudTheme: HudThemeController

    /** 桌面图标三选一网关（FEAT-036，PackageManager 别名互斥启停实现）。 */
    lateinit var launcherIconGateway: LauncherIconGateway

    /** 深渊agent 直达下载（FEAT-037，Guru 发布仓通道 + 镜像链 + 网关安装）。 */
    lateinit var agentRelease: AgentReleaseManager

    /**
     * N-APR-001 · 外观快照发布器（abyss-appearance-v1 契约，D-1 单一事实源）：
     * 设置仓储经 AppearanceSnapshotFactory 解析 → 验签 → AppearanceProvider
     * 下发给三个引擎级插件；设置变更经 AppearancePublishObserver 即时重发布。
     */
    lateinit var appearancePublisher: AppearancePublisher

    /**
     * APK 安装网关（N-AUPD-001 起对功能页暴露）：宿主自更新 / 插件安装 / 应用更新
     * 跟踪器共用同一条 PackageInstaller 通道（同签名门禁 + 系统确认页转发 + 结果等待），
     * 功能页不另造安装路径。
     */
    lateinit var apkInstallGateway: ApkInstallGateway

    /**
     * 镜像路由器（v0.7.0）：插件中心 / 设置页「测速」共享同一份探测缓存，
     * 所有下载经 [MirroredTransport] 按路由顺序自动择优 + 回退。
     */
    val mirrorRouter = MirrorRouter()

    /**
     * 伪装四件套 / 内置工具的系统级指令通道（Shizuku adb shell 上下文）。
     * v0.11.0：取 core:shell 的进程级共享实例（含并发闸门）—— 前台守护服务
     * 与 UI 页面共享同一闸门，防后台批量动作挤占交互命令。
     */
    val shellGateway: ShellGateway = ShizukuShellGateway.shared

    /**
     * 执行输出小窗（可最小化）：任何经 [shellGateway] / [nexusShellGateway] 执行的命令
     * 都在这里有可见的逐行输出与失败原因。事件源是 core:shell 的 [ExecJournal]。
     */
    val execConsole = ExecConsoleState()

    /** 伪装四件套的本地状态（用户上次的伪装配置）。 */
    lateinit var disguiseSettings: DisguiseSettings

    /** 深渊护盾（病毒拦截 / 锁机自救）的本地配置。 */

    /** 应用管理器的已装应用数据源（PackageManager 实现，内存缓存）。 */
    lateinit var appInfoProvider: AppInfoProvider

    /**
     * 权限能力快照单一事实源（ARC-011，v0.10.2）：StateFlow 去重扇出，
     * 仪表盘 / 功能页 / 引导页 / 伪装模式卡全部消费同一份快照。
     */
    lateinit var privilegeRepository: PrivilegeRepository

    /**
     * 设备环境读数单一事实源（N-DPR-001 FR-008，P3）：`StateFlow<DeviceProfile?>`
     * 去重扇出；兼容性组合层输出伴生流（`compatibility`——UI 唯一消费形态，
     * N-DCP-001 §3.6 强制句②）。装配在归墟门面之后（通道二依赖 nexusShellGateway）。
     */
    lateinit var deviceRepository: com.abyss.tools.device.DeviceRepository

    /**
     * 权限后端注册表（N-RTB-001 FR-003，P2-B）：双轨分离的注册 / 发现面——
     * 纯 JVM、零放行（授权仍唯一经 [PrivilegeClient]；本注册表不构成任何取权入口）。
     * Track B 研究占位（RM-007 四路线）启动即登记；Track A 后端（ROOT_SU）P4 落地。
     */
    lateinit var backendRegistry: com.abyss.tools.core.privilege.backend.BackendRegistry

    /** GitHub 登录编排（按需授权的能力开关；未登录不影响任何现有功能）。 */
    lateinit var githubAuth: com.abyss.tools.core.github.GitHubAuthManager

    /** 作者公告内容仓读取（更新后首启「公告 → 更新日志」序列 + 设置页复看）。 */
    lateinit var announcements: com.abyss.tools.core.update.AnnouncementRepository

    /**
     * P4 权限执行引擎（N-RTB-001 FR-011 16 阶段闭环）：PreFlight 资格门 → 后端
     * 发现 / 实查 → 用户显式确认（引擎不代答）→ su 授权 → 身份断言 → 后置
     * 验证 → 会话 + 审计。并发互斥（同后端在途请求独占）；零任意命令面。
     */
    lateinit var privilegeEngine: com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine

    /**
     * P4 权限中心控制器（FR-016/017 UI 唯一执行入口）：后端只读状态扇出 +
     * [com.abyss.tools.backend.PrilegeCenterController.runIdentityProbe] 用户
     * 点击触发（零启动 / 自动执行路径）+ 授权确认对话框挂起门。
     */
    lateinit var privilegeCenter: com.abyss.tools.backend.PrivilegeCenterController

    /**
     * P5 远程签名档案链（N-DCP-001 FR-006/007，DC-027）：拉取 → 验签 →
     * parseAndValidate + 防回滚 → minApp → 接收（缓存 + 本会话 CURRENT）。
     * 组合层 `records` / `dataSource` 提供方唯一同源（G-11 会话 = 进程生命周期）。
     */
    lateinit var compatArchiveChain: com.abyss.tools.core.device.archive.CompatArchiveChain

    /** 档案链（装配顺序防御：未装配返回 null）。 */
    fun compatArchiveChainOrNull(): com.abyss.tools.core.device.archive.CompatArchiveChain? =
        if (this::compatArchiveChain.isInitialized) compatArchiveChain else null

    /** 档案链刷新（页面进入 / 手动重探触发；启动装配期已拉取一次）。 */
    fun refreshCompatArchive() {
        runtimeScope.launch {
            // 理由：刷新失败保持既有来源层（链层每步独立 fail-closed，不反噬调用方）
            runCatching { compatArchiveChainOrNull()?.refresh() }
        }
    }

    /** 权限中心控制器（装配顺序防御：未装配返回 null，UI 如实展示未装配态）。 */
    fun privilegeCenterOrNull(): com.abyss.tools.backend.PrivilegeCenterController? =
        if (this::privilegeCenter.isInitialized) privilegeCenter else null

    // ── N-NXS：归墟引擎（第 7 Provider / 唯一取权入口 / 常驻 Binder 监控）─────

    /** 归墟运行态监控（Binder 发现 / 死亡回调 / 相位扇出）。 */
    lateinit var nexusRuntime: NexusRuntimeMonitor

    /** 全 App 唯一取权入口（N-NXS-002 §4.2 / V-007）。 */
    lateinit var privilegeClient: PrivilegeClient

    /** uid → 包名 + 签名证书摘要反查（ADR-020 D-3）。 */
    lateinit var nexusCallerResolver: NexusCallerResolver

    /** 沙箱限定 Hook 调度（N-NXS-004）。 */
    lateinit var nexusHookScheduler: NexusHookScheduler

    /**
     * 归墟兼容门面（实现 ShellGateway，内部经 PrivilegeClient 取权）。
     * 灰度期保留 [shellGateway] 直连；取权失败 fail-closed，不绕过门面。
     */
    lateinit var nexusShellGateway: com.abyss.tools.core.shell.ShellGateway

    /**
     * 跨壳导航请求（内置特权为主）：「去授权」缺少 shell 级通道时落到归墟控制台，
     * 由页面壳取走并清空。取值为 [PENDING_SCREEN_NEXUS] 一类的路由名。
     */
    val pendingScreen = MutableStateFlow<String?>(null)

    /**
     * N-DO-001（v0.10.19）：设备管理器面板的 DPM 网关 —— 官方
     * DevicePolicyManager 通道（与 Shizuku 无关），receiver 组件名由
     * 本仓装配（feature 模块不反向依赖 :app，手动 DI 同构 ShellGateway）。
     */
    lateinit var devicePolicyGateway: DevicePolicyGateway

    /**
     * 宿主 PluginBroker（ARC-104 §4）：主壳内部模块消费 Linux 底座的唯一入口
     * `getInternalSession()` —— 宿主自校验 + 能力收敛 + 60s 内部 grant + 审计分账；
     * 底座未装即 E_RUNTIME_UNAVAILABLE（UI 一键引导），绝不谎报可用。
     */
    lateinit var pluginBroker: PluginBroker
    lateinit var capabilityBinder: CapabilityBinder
    lateinit var linuxRuntime: LinuxRuntimeGateway
    lateinit var shizuposedProbe: ShizuposedProbe
    val shizuposedStatus = MutableStateFlow<ShizuposedStatus?>(null)
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 主壳启动预热：加载插件索引并读取一次 Linux 运行环境状态。 */
    fun warmUpRuntime() {
        linuxRuntime.warmUp(runtimeScope)
    }

    /**
     * 刷新 Linux 运行环境与 ShizuPosed 状态（插件中心进入 / 点击重试时调用）。
     *
     * 崩溃边界（v0.12.28 崩溃报告 20261212-110159 实证）：运行环境刷新是
     * **诊断性动作**，任何失败只落 DiagnosticsLog、状态保持「未探测」（null），
     * 绝不把探测异常放大成进程闪退 —— 旧实现里 shizuposedProbe 未装配时
     * UninitializedPropertyAccessException 在 DefaultDispatcher 工作线程直接
     * 杀死进程（报文 Suppressed 可见 StandaloneCoroutine{Cancelling}，退出中
     * 亦炸）。装配修复见 init() 内 shizuposedProbe 初始化；此处是同源防线。
     */
    fun refreshRuntimeEnvironment() {
        runtimeScope.launch {
            runCatching { linuxRuntime.refresh() }
                .onFailure {
                    DiagnosticsLog.warn(
                        DiagnosticsLog.Kind.GENERAL,
                        subject = "runtime-env",
                        message = "Linux 运行环境刷新失败：${it.message ?: it.javaClass.simpleName}",
                    )
                }
            shizuposedStatus.value = withContext(Dispatchers.IO) {
                runCatching { shizuposedProbe.probe() }
                    .onFailure {
                        DiagnosticsLog.warn(
                            DiagnosticsLog.Kind.GENERAL,
                            subject = "shizuposed",
                            message = "ShizuPosed 探测失败：${it.message ?: it.javaClass.simpleName}",
                        )
                    }
                    .getOrNull()
            }
        }
        nexusRuntime.refresh()
    }

    /** 主壳进程退出：注销全部 grant 并断开与 Linux 插件的绑定。 */
    fun shutdownRuntime() {
        linuxRuntime.shutdown()
        runtimeScope.cancel()
        clipboardScope.cancel()
    }

    /** 控制台 / onResume 触发归墟 Binder 重探（N-NXS-003）。 */
    /** 经无线调试启动后等待归墟就绪的上限。 */
    const val WIRELESS_READY_WAIT_MS: Long = 15_000L

    /** 归墟控制台的路由名（与旧壳 `Screen.Nexus` 的路由字符串同值）。 */
    const val PENDING_SCREEN_NEXUS: String = "nexus"

    fun refreshNexus() {
        nexusRuntime.refresh()
    }

    /**
     * 归墟运行态在统一权限快照里的展示面（N-NXS-001 FR-003）。
     * 归墟尚未装配（启动极早期）或读取失败时返回「未探测」，绝不猜就绪。
     */
    fun nexusFacet(): NexusFacet = runCatching { nexusRuntime.state.value.toFacet() }
        .getOrDefault(NexusFacet.UNPROBED)

    /**
     * 设备环境读数在统一权限快照里的展示面（N-DPR-001 §5，P3）。
     * 装配顺序防御：设备仓储晚于首帧权限探测装配时如实「未探测」，绝不猜。
     */
    fun deviceFacet(): com.abyss.tools.core.common.DeviceFacet =
        deviceRepositoryOrNull()?.profile?.value?.toDeviceFacet()
            ?: com.abyss.tools.core.common.DeviceFacet.UNPROBED

    /** 设备仓储（装配顺序防御：未装配返回 null）。 */
    fun deviceRepositoryOrNull(): com.abyss.tools.device.DeviceRepository? =
        if (this::deviceRepository.isInitialized) deviceRepository else null

    /**
     * Root 激活归墟（P11-C · F-4 收口后形态）。
     *
     * 不再直接执行 su——启动规格组装后经 `PrivilegeExecutionEngine` 完整授权
     * 闭环（资格门 → 用户确认对话框（权限后端分区）→ su 管理器授权 → 身份
     * 断言 ≥ ROOT_UID → 载荷提交 `RootShellGateway.spawn` → 会话 + 审计）。
     * 结果经权限中心 lastResultHint / 诊断日志呈现；spawn 提交成功后重探
     * Binder（daemon 就绪由探测独立裁决）。
     */
    fun startNexus(): String {
        val apkPath = appContextRef?.packageCodePath ?: return "无法获取 APK 路径"
        val spec = NexusStarter.buildStartSpec(apkPath)
        return spec.fold(
            onFailure = { "环境缺失，拒绝启动：${it.message}" },
            onSuccess = { startSpec ->
                val center = runCatching { privilegeCenterOrNull() }.getOrNull() // 理由：装配期防御——未装配按 fail-closed 人话处理
                if (center == null) {
                    "ROOT_SU 执行引擎未装配，无法 Root 启动——请改用下方 ADB 激活命令"
                } else {
                    center.runNexusDaemonStart(startSpec) { note ->
                        DiagnosticsLog.info(
                            DiagnosticsLog.Kind.GENERAL,
                            "nexus",
                            note,
                        )
                        nexusRuntime.refresh()
                    }
                    "已发起 Root 启动（授权闭环：待确认与 su 授权，结果见「权限后端」分区）"
                }
            },
        )
    }

    /** 应用内无线调试（配对 + 连接执行）；私钥由系统安全密钥库（AndroidKeyStore）保管（DL-029 工作包 A）。 */
    val wirelessAdb: WirelessAdb by lazy {
        val context = appContextRef ?: throw IllegalStateException("Application 尚未就绪")
        WirelessAdb(AdbKeyManager(WirelessKeyStoreAssembly.store(context)))
    }

    /** 应用内配对；返回人话结论（配对码错误、通道不通等原因都在这里说清）。 */
    suspend fun pairWireless(host: String, port: Int, code: String): String = withContext(Dispatchers.IO) {
        val context = appContextRef
        when (val outcome = wirelessAdb.pair(host, port, code)) {
            is WirelessAdb.Outcome.Paired -> {
                if (context != null) {
                    WirelessKeyStoreAssembly.clearRePairNote(context) // 迁移期「须重新配对」提示在首次配对成功时清除
                    DiagnosticsLog.info(
                        DiagnosticsLog.Kind.NEXUS,
                        "wireless-channel",
                        "配对成功（密钥保管：AndroidKeyStore｜安全等级：${SecureAdbKeyStore().securityLevelDescription()}）",
                    )
                }
                "配对成功，设备的配对标识是 ${outcome.deviceGuidHex ?: "未知"}，现在可以连接并启动归墟"
            }
            is WirelessAdb.Outcome.Failed -> "配对没有成功：${outcome.reason}"
            else -> "配对没有成功：未知的返回结果"
        }
    }

    /**
     * 经无线调试连接端口拉起归墟常驻服务，并等待 Binder 就绪。
     * 启动命令放进独立会话（setsid），连接断开后常驻服务继续运行。
     */
    /** 内置特权：经当前特权通道授予一项权限并读回，返回一句人话结论（双壳同构入口）。 */
    suspend fun grantBuiltinPrivilege(privilege: com.abyss.tools.core.shell.BuiltinPrivilegeCommands.Privilege): String {
        val pkg = appContextRef?.packageName ?: return "无法获取应用包名"
        val note = com.abyss.tools.privilege.BuiltinPrivilegeGranter.grantNote(
            gateway = nexusShellGateway,
            privilege = privilege,
            pkg = pkg,
        )
        privilegeRepository.refresh()
        return note
    }

    suspend fun startViaWireless(host: String, port: Int): String = withContext(Dispatchers.IO) {
        startViaWirelessResult(host, port).fold(
            onSuccess = { "已通过无线调试启动归墟常驻服务" },
            onFailure = { "启动没有成功：${it.message ?: it.javaClass.simpleName}" },
        )
    }

    /**
     * 经无线调试连接端口拉起归墟常驻服务并等待就绪（[startViaWireless] 的结论形态——
     * ADR-025 归墟 daemon 后端的无线路线复用）。失败原因一律人话。
     */
    private suspend fun startViaWirelessResult(host: String, port: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val apkPath = appContextRef?.packageCodePath
            ?: return@withContext Result.failure(IllegalStateException("无法获取 APK 路径"))
        // 设备端直跑 app_process（环境合规先校验——与 Root 路线同一纪律）；
        // 不得用 adbCommand：那是给电脑上 adb 客户端的命令形态，设备端没有 adb 可执行（M7 审查修复项）
        val spec = NexusStarter.buildStartSpec(apkPath)
            .getOrElse { return@withContext Result.failure(IllegalStateException("环境缺失，无线路线拒绝启动：${it.message ?: it.javaClass.simpleName}")) }
        val command = NexusStarter.wirelessStartShell(spec)
        when (val outcome = wirelessAdb.shell(host, port, command, 15_000)) {
            is WirelessAdb.Outcome.Failed -> Result.failure(IllegalStateException(outcome.reason))
            is WirelessAdb.Outcome.Shell -> {
                if (outcome.exitCode != null && outcome.exitCode != 0) {
                    return@withContext Result.failure(IllegalStateException("退出码 ${outcome.exitCode}：${outcome.stderr.take(200)}"))
                }
                if (awaitNexusReady(WIRELESS_READY_WAIT_MS).isFailure) {
                    Result.failure(
                        IllegalStateException(
                            "启动命令已执行，但没有检测到归墟服务：" +
                                outcome.stderr.take(200).ifBlank { "请确认无线调试已开启后重试" },
                        ),
                    )
                } else {
                    Result.success(Unit)
                }
            }
            else -> Result.failure(IllegalStateException("未知的返回结果"))
        }
    }

    /** 等待归墟常驻服务就绪（期间持续重探）；超时如实失败。 */
    private suspend fun awaitNexusReady(timeoutMs: Long): Result<Unit> {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            nexusRuntime.refresh()
            if (nexusRuntime.state.value.execReady) {
                privilegeRepository.refresh()
                return Result.success(Unit)
            }
            delay(500)
        }
        return Result.failure(IllegalStateException("等待归墟常驻服务就绪超时（${timeoutMs / 1000} 秒）"))
    }

    /** 电脑 ADB 路线的等待上限：用户需要看命令、切到电脑执行，给足时间。 */
    const val COMPUTER_ADB_READY_WAIT_MS: Long = 180_000L

    /** 当前可走的归墟激活路线（Root 仅在定位到 su 时给出；无线调试与电脑 ADB 恒为可选项）。 */
    fun nexusActivationRoutes(): List<ActivationRoute> = buildList {
        if (RootBackendAssembly.locateSuPath() != null) add(ActivationRoute(ActivationRouteKind.ROOT_SU))
        add(ActivationRoute(ActivationRouteKind.WIRELESS_ADB))
        add(ActivationRoute(ActivationRouteKind.COMPUTER_ADB))
    }

    /**
     * ADR-025：经指定路线激活归墟常驻服务（阻塞到就绪或失败；用户取消确认抛 [ActivationDeclined]）。
     * Root 路线走权限引擎完整闭环（资格门 → 确认 → su → 身份断言 → 载荷提交）；
     * 无线路线经配对过的无线调试通道以 shell 身份拉起；电脑路线只等待用户在电脑上执行命令。
     */
    suspend fun activateNexusDaemon(route: ActivationRoute): Result<Unit> = when (route.kind) {
        ActivationRouteKind.ROOT_SU -> {
            val apkPath = appContextRef?.packageCodePath
                ?: return Result.failure(IllegalStateException("无法获取 APK 路径"))
            val spec = NexusStarter.buildStartSpec(apkPath)
                .getOrElse { return Result.failure(IllegalStateException("环境缺失，拒绝启动：${it.message}")) }
            val center = privilegeCenterOrNull()
                ?: return Result.failure(IllegalStateException("权限中心未装配，无法 Root 启动——可改用无线调试或电脑 ADB 路线"))
            center.executeNexusDaemonStart(spec).getOrElse { error ->
                return if (error is ActivationDeclined) {
                    Result.failure(error)
                } else {
                    Result.failure(IllegalStateException("Root 启动未完成：${error.message ?: error.javaClass.simpleName}", error))
                }
            }
            awaitNexusReady(WIRELESS_READY_WAIT_MS)
        }
        ActivationRouteKind.WIRELESS_ADB -> {
            val host = route.host?.takeIf { it.isNotBlank() }
            val port = route.port
            if (host == null || port == null) {
                Result.failure(IllegalStateException("无线调试路线需要连接地址（IP 与端口）"))
            } else {
                startViaWirelessResult(host, port)
            }
        }
        ActivationRouteKind.COMPUTER_ADB -> awaitNexusReady(COMPUTER_ADB_READY_WAIT_MS)
    }

    /** 停用归墟常驻服务（吊销全部 grant 并退出 daemon）。 */
    suspend fun revokeNexusDaemon(): Result<Unit> = nexusRuntime.shutdown()

    // ── ADR-025 内置特权授权向导的界面回调入口（结论经权限中心 lastResultHint 回显）────

    fun authorizeBuiltin(kindKey: String, host: String?, port: Int?) {
        val kind = ActivationRouteKind.entries.firstOrNull { it.name == kindKey } ?: return
        privilegeCenterOrNull()?.authorizeNexusDaemon(ActivationRoute(kind, host, port))
    }

    fun verifyBuiltin() {
        privilegeCenterOrNull()?.verifyNexusDaemon()
    }

    fun revokeBuiltin() {
        privilegeCenterOrNull()?.revokeNexusDaemon()
    }

    fun authorizeWirelessChannel(host: String, connectPort: Int, pairingPort: Int?, pairingCode: String?) {
        privilegeCenterOrNull()?.authorizeWireless(host, connectPort, pairingPort, pairingCode)
    }

    fun disconnectWirelessChannel() {
        privilegeCenterOrNull()?.disconnectWireless()
    }

    /** 撤销配对（彻底）：断开并删除本机配对密钥——重新连接须重新配对（M7 C5-D）。 */
    fun revokeWirelessPairingChannel() {
        privilegeCenterOrNull()?.revokeWirelessPairing()
    }

    /**
     * N-EXP-002（v0.12）：统一会话日志（filesDir/session/session-log.jsonl，
     * JSONL 只增不改；ActionRunner 终态经 [SessionLogHub] 全局入账）。
     */
    lateinit var sessionLog: SessionLog

    /** N-EXP-002：撤销中心（进程内 rollbackRef 注册表 + 读回断言编排）。 */
    lateinit var undoCenter: UndoCenter

    // ── N-BG-001 §3.2（第 33 / 34 个模块）：动态背景族装配 ──────────────

    /** DC-014 动态背景清单单一事实源（AbyssRoot 双平面 / 设置页共享）。 */
    lateinit var backgroundRepository: BackgroundRepository

    /** N-BG-005：.mpkg 本地解包器（平台 ZipFile + MpkgContract 炸弹防护）。 */
    lateinit var mpkgExtractor: MpkgExtractor

    /** N-BG-004：通道 B 系统静态壁纸网关（只写 poster 静帧）。 */
    lateinit var systemWallpaperGateway: SystemWallpaperGateway

    /**
     * N-BG-009：全机扫描内核（三通道 / 去重 / 增量 / 可取消；
     * 纯用户发起前台协程，零 FGS 零后台任务）。
     */
    lateinit var mpkgScanner: MpkgScanner

    /**
     * N-BG-009：`abyss-mpkg-scan-v1` 本地索引仓储（发现层缓存，
     * 与 DC-014 清单严格分界 —— 不递增 revision、不进诊断导出）。
     */
    lateinit var mpkgScanStore: MpkgScanStore

    /**
     * N-CLP-001：剪贴板历史协调器（`filesDir/clipboard/history.json` +
     * 前台监听 / Shizuku 用户服务后台监听两条入口的唯一落盘点）。进程级单例：
     * 页面关闭后后台记录仍要继续，所以不挂在页面生命周期上。
     */
    lateinit var clipboardHub: ClipboardHub

    /** N-CLP-001：协调器协程作用域（历史读档 / 后台事件串行入史），随主壳退出取消。 */
    private val clipboardScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // ── FEAT-048 anurjs 模块生态（第 36 个模块）───────────────────────────
    // 装配根：模块仓库 / 能力网关（shell 走归墟门面取权，宿主能力走平台 API）/
    // 回滚心跳 / 总线 / 审计 / WorkManager 间隔触发（存在间隔模块才排队）。

    lateinit var anurRegistry: AnurRegistry

    /** FEAT-048 §7：官方模块仓库客户端（anurjs 注册表，签名索引 + 下载校验）。 */
    lateinit var anurStoreRepository: AnurStoreRepository

    val ready: Boolean
        get() = ::settings.isInitialized

    fun init(context: Context) {
        val appContext = context.applicationContext
        appContextRef = appContext

        settings = SettingsRepository(appContext)
        // N-UI-008：深渊 HUD 独立控制器先行装配（在 ready 判定依赖的
        // settings 之后、与其它仓储同批；mpkg 打开页竞态期读它时 ready
        // 门控已生效）。
        hudTheme = HudThemeController(appContext)
        disguiseSettings = DisguiseSettings(appContext)
        appInfoProvider = PackageManagerProvider(appContext)

        // ── N-APR-001 外观快照发布链（D-1 单一事实源）──────────────────────
        //  工厂读 settings / hudTheme 解析「已生效外观」，先验签后发布；
        //  Provider（manifest 声明 com.abyss.tools.appearance）按需重算下发。
        //  装配期即发布一次：宿主刚启动、插件先来查询时 Hub 已有载荷。
        appearancePublisher = AppearancePublisher(
            context = appContext,
            snapshotProvider = {
                AppearanceSnapshotFactory.build(appContext, settings, hudTheme.effectiveMotion)
            },
        )
        appearancePublisher.refresh()

        // ── N-EXP-003 诊断日志（M1）：本地沙箱环形缓冲 + 滚动文件，零外传 ──
        DiagnosticsLog.attachLogDir(File(appContext.filesDir, "diag"))
        DiagnosticExporter.bind(DiagnosticsLog)

        // 传输层（v0.7.0）：镜像感知装饰器包住 OkHttp —— 更新检查 / 插件
        // 索引 / APK 与补丁下载全链路按「用户偏好 / 延迟实测」择优镜像，
        // 单镜像失败自动回退下一镜像（国内网络下载可用性的一揽子修复）。
        mirrorRouter.preferenceProvider = { settings.downloadMirror }
        // N-UPD-004 v3（v0.12.20）· 实验全量下线裁决：镜像健康分 + 竞速内置化
        // （MirrorHealthStore / raceEnabled / localRegion）随实验链移除 ——
        // 择镜回退 v0.11.49 基线（目录序 + probeCache 延迟升序 + 失败冷却），
        // 用户偏好镜像锁定行为与现状一致。
        // ── v0.12.28 更新失败修复（同源成对验签）──────────────────────
        // 验签装饰器改为**直连 delegate + 自控镜像改写**（signed(...) 注入
        // mirrorRouter）：清单与 .minisig 成对走同一镜像源，验签失败成对
        // 换源重试，杜绝「清单走 A 镜像、签名走 B 镜像」的 CDN 缓存错配
        // 伪验签失败（发布仓签名本身合法，实测失败全在拉取侧错配）。
        // delegate 必须是直连实现 —— 镜像改写由装饰器按源自控，叠一层
        // MirroredTransport 会双重择镜。
        val directTransport: HttpTransport = OkHttpTransport()
        val mirroredTransport = MirroredTransport(directTransport, mirrorRouter)
        val baseTransport: HttpTransport = mirroredTransport
        // 收敛网络重置入口：清空保活连接（下载 + 探测）+ 镜像失败冷却记忆
        mirrorRouter.onNetworkReset = {
            OkHttpTransport.resetConnections()
            MirrorLatencyProbe.resetConnections()
            mirroredTransport.resetFailures()
        }

        // ── N-SEC-001 清单 detached 签名验签装饰器（M1 默认开启，fail-closed） ──
        // 版本清单 / 插件索引 / 插件补丁通道 三份清单均走 .minisig 验签；
        // APK 与补丁二进制不走 minisign（走 SHA-256 摘要 + Android 安装器签名校验）。
        // N-UPD-006（热补丁通道止血）：提速开关逐项默认关（全关 == 基线行为）。
        // 开关读自调试偏好 abyss_update_fast（update.fast.batch / update.fast.index304），
        // 本批不提供 UI —— A/B 时经 adb 写入；开启前须有同环境前后对比报告。
        // 清单协商缓存落应用缓存目录（私有，随系统清理），只缓存「验签通过」的字节对。
        val fastPrefs = appContext.getSharedPreferences("abyss_update_fast", Context.MODE_PRIVATE)
        val fastFlags = {
            UpdateFastFlags(
                batch = fastPrefs.getBoolean(UpdateFastFlags.PREF_BATCH, false),
                index304 = fastPrefs.getBoolean(UpdateFastFlags.PREF_INDEX304, false),
            )
        }
        val manifestCache = ManifestCache(File(appContext.cacheDir, "manifest-cache"))
        val versionSigned = directTransport.signed(
            "version.json",
            mirrorRouter = mirrorRouter,
            manifestCache = manifestCache,
            fastFlags = fastFlags,
        )
        val changelogSigned = directTransport.signed("changelog.json", mirrorRouter = mirrorRouter)
        val pluginIndexSigned = directTransport.signed("plugins.json", mirrorRouter = mirrorRouter)
        val pluginPatchSigned = directTransport.signed("patches/index.json", mirrorRouter = mirrorRouter)
        // FEAT-048 §7：anurjs 模块仓库索引与插件索引同一套纪律（.minisig 先验签再解析）
        val anurRegistrySigned = directTransport.signed("registry.json", mirrorRouter = mirrorRouter)

        // APK 安装网关（真实实现）：宿主自更新与 APK 插件共用同一条
        // PackageInstaller 通道（同签名门禁 + 用户确认页转发 + 结果广播等待）。
        val apkGateway = PackageInstallerApkGateway(appContext)
        // N-DL-006：下载器「安装」衔接 —— 完成通知 / 任务卡「安装」共用同一 PackageInstaller 通道
        //（同签名门禁 / 用户确认转发 / 结果等待）；下载页按需懒建单例，此处先注入网关。
        DownloaderRepository.get(appContext).setApkInstaller(apkGateway)
        apkInstallGateway = apkGateway

        // FEAT-036：桌面图标三选一（activity-alias 互斥启停）
        launcherIconGateway = PackageLauncherIconGateway(appContext)

        // ARC-011：权限能力探测 + 快照仓储（init 即探测一次，首帧不展示假态）
        // N-NXS-001 FR-003：归墟运行态并入同一份快照 —— 探测时延迟读取，装配顺序无关。
        privilegeRepository = PrivilegeRepository(
            AndroidPrivilegeProbe(
                appContext,
                nexusState = { nexusFacet() },
                deviceState = { deviceFacet() },
            ),
        )

        // N-DO-001：设备管理器面板网关（官方 DPM 通道，receiver 组件名在此装配）
        devicePolicyGateway = AndroidDevicePolicyGateway(
            context = appContext,
            adminComponent = android.content.ComponentName(
                appContext,
                AbyssDeviceAdminReceiver::class.java,
            ),
        )

        // ── N-EXP-002 统一会话日志与撤销中心（M2）──────────────────────
        // ActionRunner 终态全局入账（与 EffectStateStore 的 object 登记簿同构）；
        // 读档失败不阻断启动（坏行已在 load 内跳过并计数，诊断中心可查）。
        sessionLog = SessionLog(file = File(appContext.filesDir, "session/session-log.jsonl"))
        runCatching { sessionLog.load() }
            .onFailure {
                DiagnosticsLog.warn(
                    DiagnosticsLog.Kind.GENERAL,
                    subject = "session-log",
                    message = "会话日志读档失败：${it.message ?: it.javaClass.simpleName}",
                )
            }
        undoCenter = UndoCenter(sessionLog)
        SessionLogHub.log = sessionLog

        // ── N-NXS 归墟引擎装配（M1）：监控 + 唯一取权入口 + 审计 + 门面 ──
        // 宿主自身身份用发布者指纹常量（与 PublisherSignatures 同源，零反查开销）；
        // 客户端身份由 NexusCallerResolver 在跨进程场景反查。
        nexusCallerResolver = NexusCallerResolver(appContext)
        val nexusAudit = NexusAuditBridge(sessionLog)
        nexusRuntime = NexusRuntimeMonitor(runtimeScope, audit = nexusAudit::record)
        val nexusClient = NexusPrivilegeClient(
            monitor = nexusRuntime,
            audit = nexusAudit,
            // 外部 Provider（Shizuku 兼容通道）的能力来自统一权限快照：归墟未激活时
            // 它是唯一的取权来源，两路都没有才 fail-closed。
            hostSnapshot = { privilegeRepository.current },
        )
        privilegeClient = nexusClient
        nexusHookScheduler = NexusHookScheduler(audit = nexusAudit)
        // I-10 接线迁移：全部功能页经本门面取权。grant 按「放行事实指纹」复用
        // （NexusGrantPolicy：归墟运行态 + 统一快照能力集）—— 高频 exec 不再
        // 逐条签发 grant、不再逐条写审计；事实一变即重新取权，fail-closed 不变。
        val nexusSelf = CallerIdentity(
            uid = android.os.Process.myUid(),
            packageName = appContext.packageName,
            // 发布者指纹常量是冒号分隔大写十六进制；CallerIdentity 契约要求
            // 64 位小写十六进制（与 NexusCallerResolver 同口径），此处归一。
            certDigest = PublisherSignatures.PINNED_SHA256.replace(":", "").lowercase(),
        )
        // 归墟执行通道：命令在常驻服务里执行，不依赖 Shizuku（内置优先，Shizuku 兜底）
        val nexusDaemonChannel = NexusShellGateway(
            binder = { NexusBinderRegistry.current() },
            caller = { nexusCallerResolver.resolveSelf() ?: nexusSelf },
        )
        val nexusFacade = NexusShellAdapter(
            delegate = shellGateway,
            client = privilegeClient,
            caller = nexusSelf,
            nexusChannel = nexusDaemonChannel,
            nexusReady = { nexusRuntime.state.value.execReady },
            policyVersion = {
                NexusGrantPolicy.of(nexusRuntime.state.value, privilegeRepository.current)
            },
            // 取权失败时说清是哪一步没到位（Shizuku 未运行 / 未授权），输出小窗据此给修复动作
            channelStatus = { ShizukuMonitor.current() },
        )
        nexusShellGateway = nexusFacade
        // 后台组件（Receiver / Service）经 ShellGatewayHub 取到同一份「内置优先」门面（ADR-024）
        // ADR-025：后台组件的就绪判定与功能页门禁同口径（归墟可执行命令，或 Shizuku 已授权）
        ShellGatewayHub.install({ nexusFacade }, { nexusRuntime.state.value.execReady })
        // 执行流水 → 输出小窗：功能页不必各自实现「显示输出与失败原因」。
        ExecJournal.addListener(execConsoleFeed)
        // ADR-025：归墟运行态变化（就绪 / 死亡）即时反映到权限中心的授权态与断言缓存
        runtimeScope.launch { nexusRuntime.state.collect { privilegeCenterOrNull()?.refreshDaemon() } }
        // Binder 死亡即旧 grant 全部失效（N-NXS-003）：门面缓存的凭证同步作废。
        NexusBinderRegistry.onAccepted = { NexusBinderRegistry.welcome(nexusRuntime, nexusFacade, nexusDaemonChannel) } // Binder 交来即重探
        nexusRuntime.addOnBinderDead {
            nexusFacade.invalidate()
            nexusDaemonChannel.invalidate()
        }
        // 归墟就绪 / 退出都会改变「shell 级能力由谁提供」：运行态一变就重探统一权限快照，
        // 功能页的放行与仪表盘据此在归墟与 Shizuku 之间如实切换（探测不改运行态，不会成环）
        runtimeScope.launch {
            nexusRuntime.state
                .map { it.execReady to it.phase }
                .distinctUntilChanged()
                .drop(1)
                .collect { privilegeRepository.refresh() }
        }
        nexusRuntime.refresh()
        // ADR-020 迁移序列第 4 步：归墟运行态变化（探测 / 死亡 / 重连）即重算统一权限
        // 快照 —— 仪表盘 / 引导页 / 控制台 / 功能页读同一份事实，不另起权限 Flow。
        // 快照探测只读取归墟状态、不反向触发归墟探测，两侧不成环。
        runtimeScope.launch {
            nexusRuntime.state.collect { privilegeRepository.refresh() }
        }
        // P2-B（N-RTB-001 FR-003）：权限后端注册表——Track B 研究占位（RM-007
        // 四路线，零可执行逻辑）启动即登记；Track A（ROOT_SU）P4 落地。注册表
        // 只做注册 / 发现，零放行面（授权仍唯一经 PrivilegeClient，I-9 不变）。
        backendRegistry = com.abyss.tools.core.privilege.backend.BackendRegistry().also { registry ->
            com.abyss.tools.core.privilege.backend.research.RESEARCH_BACKENDS.forEach(registry::register)
        }

        // P4（N-RTB-001 FR-009/010）：Track A ROOT_SU 后端注册进真注册表——
        // 探测事实由宿主装配一处采集（RootBackendAssembly），注册失败 fail-soft
        // 落诊断（引擎按未注册如实拒绝，绝不假可用）。
        // P11-C（F-4）：RootShellGateway 提升到装配处单实例——同一实例既作后端
        // 内部通道（GatewayRootExecChannel）又作引擎载荷执行器底层（spawn），
        // su 执行面收敛单点（全仓唯一 su 落点不变）。
        val rootSuGateway = com.abyss.tools.core.shell.RootShellGateway()
        val rootSuBackend = runCatching { // 理由：装配失败 fail-soft 落诊断——引擎按未注册如实拒绝，不假可用
            com.abyss.tools.backend.createRootSuBackend(appContext, rootSuGateway).also { backendRegistry.register(it) }
        }.getOrElse {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.GENERAL,
                subject = "privilege-backend",
                message = "ROOT_SU 后端装配失败：${it.message ?: it.javaClass.simpleName}",
            )
            null
        }

        // P11-B（N-RTB-001 FR-023/024，死锁② D2-2/D2-5）+ ADR-025：多模式后端注册——
        // shizuku-shell / dhizuku / device-admin / nexus-daemon（授权闭环：激活 → id 读回
        // 断言 → AUTHORIZED，支持停用）/ adb-wireless-local（配对 / 连接 / 断言）。
        // **零放行面**：不接线操作执行面（P11-D）；授权动作只由后端 SPI 在用户明示触发下
        // 发起（放行仍唯一经 PrivilegeClient / allows()——I-1/I-9）。
        runCatching { // 理由：视图装配失败 fail-soft 落诊断——其余后端照常登记，总览按缺行如实
            listOf(
                com.abyss.tools.backend.MultiBackendAssembly.createShellProviderBackend(appContext),
                com.abyss.tools.backend.MultiBackendAssembly.createDhizukuBackend(appContext),
                com.abyss.tools.backend.MultiBackendAssembly.createDeviceAdminBackend(appContext),
                com.abyss.tools.backend.MultiBackendAssembly.createNexusDaemonBackend(nexusRuntime) { command, timeout ->
                    nexusDaemonChannel.exec(command, timeout)
                },
                com.abyss.tools.backend.MultiBackendAssembly.createAdbWirelessBackend(appContext, wirelessAdb),
            ).forEach { backendRegistry.register(it) }
        }.onFailure {
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.GENERAL,
                subject = "privilege-backend",
                message = "P11-B 后端视图装配失败（其余后端照常登记）：${it.message ?: it.javaClass.simpleName}",
            )
        }

        // ── P5（N-DCP-001 FR-006/007，DC-027）：远程签名档案链 ──────────────
        //  信任链 = 拉取（字节对）→ minisign detached 验签 → parseAndValidate
        //  矩阵 + 防回滚（高水位）→ minApp 比较 → 接收（缓存落盘 + 本会话
        //  REMOTE_CURRENT）。会话边界（G-11 定案）= 进程生命周期：重启后
        //  缓存降级 REMOTE_CACHED（不具资格）。读取层级 REMOTE_CURRENT →
        //  REMOTE_CACHED → LOCAL_BUILTIN → NONE 逐层降级、每层过校验。
        //  诚实边界：拉取点为契约约定落点，当前无生产档案资产——拉取失败
        //  如实降级（内置空档案集 = 全 UNKNOWN），绝不伪造「已接收」。
        compatArchiveChain = com.abyss.tools.core.device.archive.CompatArchiveChain(
            fetch = com.abyss.tools.device.CompatArchiveAssembly.httpFetch(
                com.abyss.tools.core.common.CompatArchiveChannels.COMPAT_ARCHIVE_JSON,
            ),
            builtin = com.abyss.tools.device.CompatArchiveAssembly.builtin(appContext),
            store = com.abyss.tools.device.CompatArchiveAssembly.fileStore(appContext),
            hostVersion = { AppInfo.version },
            trustedKeys = com.abyss.tools.core.common.security.ChannelSignatureVerifier.TRUSTED_KEYS,
            onEvent = { event ->
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.GENERAL,
                    subject = "compat-archive",
                    message = "档案链事件：$event",
                )
            },
        )
        runCatching { compatArchiveChain.loadInitial() } // 理由：启动装载失败按 NONE 态（各层已独立 fail-closed，不阻断启动）
        // 理由：启动拉取失败按层级降级（内置兜底——诊断事件已由链层落账）
        runtimeScope.launch { runCatching { compatArchiveChain.refresh() } }

        // P3（N-DPR-001 FR-002/008）：设备环境读数仓储——通道二经 nexusShellGateway
        //（I-10 唯一取权入口，只读不取权）；特权通道可用性随归墟运行态扇出，
        // 变化即自动重探。P5 集成：组合层档案 / 来源层桥接档案链（同源事实——
        // 组合层 verdict 的 dataSource 与链路来源层同拍快照）。
        // P10（DC-028 / DL-019）：设备档案仓库——本地型号档案 + 运行时观测（零上传）；
        // 事件桥到诊断日志（只记层级 / 原因 / entryId，不记档案内容）。
        val deviceArchive = com.abyss.tools.device.DeviceArchiveAssembly.registry(appContext) { event ->
            DiagnosticsLog.info(
                DiagnosticsLog.Kind.GENERAL,
                subject = "device-archive",
                message = "档案事件：$event",
            )
        }
        runCatching { deviceArchive.load() } // 理由：装载失败按注册表自身的 fail-closed 语义（损坏隔离 / 只读 / 内存态）处理，不阻断启动

        // P11-B 死锁②（FR-024 / D2-2）：设备探测 shell 侧采集入口与归墟 daemon
        // 解耦——「任一 shell 通道 S2∧S3」即可采集；daemon 就绪只是通道之一。
        // Shizuku 通道事实经 ShizukuMonitor 监听扇出（授权态变化即重探）；探测
        // 命令面不变（六条固定只读命令、27 键白名单——本处只改采集入口判定）。
        val p11ShellChannelReady = com.abyss.tools.backend.shizukuChannelReadinessFlow()
        ShizukuMonitor.addListener {
            p11ShellChannelReady.value = com.abyss.tools.backend.ShellAvailabilityPolicy.shellChannelReady(it)
        }
        deviceRepository = com.abyss.tools.device.DeviceRepository(
            // P9：本地通道读取器（/proc、GL、设置、包可见性——零权限；唯一 Android 触点）
            probe = com.abyss.tools.device.AndroidDeviceProbe(
                gateway = nexusShellGateway,
                local = com.abyss.tools.device.AndroidLocalReaders(appContext),
            ),
            archive = deviceArchive,
            shellAvailability = kotlinx.coroutines.flow.combine(
                nexusRuntime.state.map { it.toFacet().ready },
                p11ShellChannelReady,
            ) { daemonReady, channelReady ->
                com.abyss.tools.backend.ShellAvailabilityPolicy.collectionReady(daemonReady, channelReady)
            }.distinctUntilChanged(),
            records = { compatArchiveChain.currentProfiles() },
            dataSource = { compatArchiveChain.currentDataSource() },
            registry = com.abyss.tools.core.device.compose.AdapterRegistryQuery { backendRegistry.isRegistered(it) },
        )
        // P5 集成：档案链状态变化（接收 / 降级）即重算组合层 verdict——
        // 组合层输出与档案来源层保持同拍（ADR-020 D-4 同款扇出模式；探测
        // 只读链状态、不反向触发档案拉取，两侧不成环）。
        runtimeScope.launch {
            compatArchiveChain.state.collect { deviceRepository.refresh() }
        }

        // P4（N-RTB-001 FR-011~013）：执行闭环引擎 + JSONL 会话存储 + 权限中心
        // 控制器。会话存储与 SessionLog 同构（ReentrantLock 串行追加；INCOMPLETE
        // 恢复扫描保持原样不误记成功——仅落一条诊断计数）。
        if (rootSuBackend != null) {
            val privilegeSessionStore = com.abyss.tools.core.privilege.backend.rootsu.FileExecutionSessionStore(
                File(appContext.filesDir, "session/privilege-sessions.jsonl"),
            )
            runCatching { privilegeSessionStore.recoverIncomplete() } // 理由：恢复扫描失败仅少一条诊断计数（会话本身不受影响）
                .onSuccess { recovered ->
                    if (recovered.isNotEmpty()) {
                        DiagnosticsLog.warn(
                            DiagnosticsLog.Kind.GENERAL,
                            subject = "privilege-backend",
                            message = "上次退出存在 ${recovered.size} 条未完成执行会话（已如实保留 INCOMPLETE）",
                        )
                    }
                }
            privilegeEngine = com.abyss.tools.core.privilege.backend.rootsu.PrivilegeExecutionEngine(
                registry = backendRegistry,
                sessionStore = privilegeSessionStore,
                audit = com.abyss.tools.backend.PrivilegeCenterController.auditBridge(),
                // P11-C（F-4）：引擎载荷执行器——授权闭环内提交归墟 daemon 启动
                // 命令（RootShellGateway.spawn，早退探测；引擎是唯一调用方）。
                payloadExecutor = com.abyss.tools.core.privilege.backend.rootsu.OperationPayloadExecutor { payload ->
                    when (payload) {
                        is com.abyss.tools.core.privilege.backend.rootsu.OperationPayload.NexusDaemonStart ->
                            rootSuGateway.spawn(payload.spec.shellCommand())
                    }
                },
                // P11-D（F-4 NOTE-1）：apkPath 等值断言事实源——本包代码路径（系统提供单源）
                apkPathPolicy = com.abyss.tools.core.privilege.backend.rootsu.ApkPathPolicy { appContext.packageCodePath },
            )
            // P11-E：调度审计日志（JSONL 同步落盘——「审计不可丢：写失败即拒绝执行」）与钉选偏好
            // （SharedPreferences 本地持久化——不进档案、不上传；偏好只决定 DispatchMode，不参与放行）。
            // P11-F 后续（F-POST-01）：轮转失败经回调进诊断日志（可见化——不静默；行仍追加、零删除）。
            val dispatchJournal = com.abyss.tools.core.privilege.backend.schedule.JsonlDispatchAuditJournal(
                File(appContext.filesDir, "diag/privilege-dispatch.jsonl"),
                onRotationStateChange = { state ->
                    if (state.succeeded) {
                        DiagnosticsLog.info(
                            DiagnosticsLog.Kind.GENERAL,
                            "privilege-dispatch",
                            "调度审计日志轮转完成（.1 已归档替换）",
                        )
                    } else {
                        DiagnosticsLog.warn(
                            DiagnosticsLog.Kind.GENERAL,
                            "privilege-dispatch",
                            "调度审计日志轮转失败（${state.diagnosis}）——审计行仍在追加、历史记录未删除；下次追加自动重试",
                        )
                    }
                },
            )
            val dispatchPrefs = appContext.getSharedPreferences("privilege_dispatch_prefs", android.content.Context.MODE_PRIVATE)
            val dispatchPreferenceStore = com.abyss.tools.core.privilege.backend.schedule.KeyValueDispatchPreferenceStore(
                default = com.abyss.tools.core.privilege.backend.schedule.DispatchChoice.Pin(
                    com.abyss.tools.core.privilege.backend.rootsu.RootSuBackend.BACKEND_ID,
                ),
                read = { key -> dispatchPrefs.getString(key, null) },
                write = { key, value ->
                    // commit 失败时 SharedPreferences 的内存值已被改动——回滚到写前值，保证「失败即未写入」在本进程内也成立
                    val before = dispatchPrefs.getString(key, null)
                    val editor = dispatchPrefs.edit()
                    if (value == null) editor.remove(key) else editor.putString(key, value)
                    if (!editor.commit()) {
                        dispatchPrefs.edit().putString(key, before).commit()
                        error("调度偏好写入失败：$key")
                    }
                },
                keys = { dispatchPrefs.all.keys.toList() },
            )
            privilegeCenter = com.abyss.tools.backend.PrivilegeCenterController(
                // P11-F：su 探测输入经注入口采集（控制器零 Android 依赖，可纯 JVM 单测）——同一调用、同在 IO 线程
                suProbe = { com.abyss.tools.backend.RootBackendAssembly.probeInputs(appContext) },
                registry = backendRegistry,
                backend = rootSuBackend,
                engine = privilegeEngine,
                sessionStore = privilegeSessionStore,
                deviceRepository = deviceRepository,
                compatRecords = { compatArchiveChain.currentProfiles() },
                // ADR-025：电脑 ADB 激活命令（宿主注入；控制器零 Android 依赖）
                adbCommand = { NexusStarter.adbCommand(appContext.packageCodePath) },
                // DL-029 工作包 A：迁移期「须重新配对」提示（首配对成功即清除）
                wirelessMigrationNote = { WirelessKeyStoreAssembly.rePairNote(appContext) },
                // P11-B：操作目录（identity-probe 现役迁移——总览 S5 与矩阵同源）+
                // grant 轴能力快照（NexusSnapshot.capabilities 只读消费）
                catalog = com.abyss.tools.core.privilege.backend.ops.OperationCatalog.createDefault(),
                nexusCapabilities = {
                    runCatching { privilegeClient.snapshot().capabilities }.getOrDefault(emptySet()) // 理由：快照读取失败按空集（grant 轴 fail-closed）
                },
                // P11-D：统一权限调度器审计出口——接线即启用调度路径（钉选 root-su；引擎闭环仍唯一执行入口）。
                // 只记标识 / 枚举 / 计数（零命令内容、零参数）。
                dispatchAudit = com.abyss.tools.core.privilege.backend.schedule.DispatchAuditSink { rec ->
                    // P11-E：先同步落盘（失败即抛——调度器保留执行结论并标注「审计未落账」）；
                    // 诊断日志镜像放在 finally：落盘失败时诊断证据仍不丢
                    try {
                        dispatchJournal.outcomeSink.record(rec)
                    } finally {
                        DiagnosticsLog.info(
                            DiagnosticsLog.Kind.GENERAL,
                            "privilege-dispatch",
                            "dispatch=${rec.dispatchId} op=${rec.operationId} outcome=${rec.outcomeKind} " +
                                "backend=${rec.selectedBackendId} mode=${rec.requestedMode} phase=${rec.phase} sent=${rec.executionRequestSent} " +
                                "sideEffects=${rec.sideEffects} failure=${rec.failureKind} rejected=${rec.rejectedCandidateCount} fallbacks=${rec.fallbackCount} " +
                                "session=${rec.engineSessionId ?: "-"} ${rec.durationMs}ms reason=${rec.selectionReason ?: "-"}",
                        )
                    }
                },
                // 回退审计（BACKEND_FALLBACK）：每次候选切换 / 重试单独落归墟审计链——自动行为对用户可见
                fallbackAudit = com.abyss.tools.core.privilege.backend.schedule.FallbackAuditSink { rec, dispatchId, operationId ->
                    // P11-E：回退审计先落盘——写失败则该自动重试 / 换后端不执行（审计不可丢）；
                    // 归墟审计链镜像放在 finally：落盘失败时事件仍进诊断证据，并如实标明该回退已被拒绝
                    var persisted = false
                    try {
                        dispatchJournal.fallbackSink.record(rec, dispatchId, operationId)
                        persisted = true
                    } finally {
                        nexusAudit.record(
                            com.abyss.tools.core.privilege.NexusAuditEvent(
                                kind = com.abyss.tools.core.privilege.NexusAuditKind.BACKEND_FALLBACK,
                                atEpochMs = rec.atEpochMs,
                                detail = "dispatch=$dispatchId op=$operationId ${rec.decision} ${rec.cause} " +
                                    "${rec.fromBackendId ?: "-"}→${rec.toBackendId ?: "-"}" +
                                    if (persisted) "" else " journal=FAILED（审计不可写，回退已拒绝、未执行）",
                            ),
                        )
                    }
                },
                // P11-E：执行前耐久门（STARTED 审计写失败 → 拒绝执行）+ 钉选偏好
                auditGate = dispatchJournal.durabilityGate,
                preferences = dispatchPreferenceStore,
                // P11-F 后续（F-POST-01）：审计存储健康入口（权限中心「后端总览」如实呈现轮转失败）
                auditRotationState = { dispatchJournal.rotationState() },
            )
        }
        // ADR-020 D-4 授权点桥：会话令牌签发前经归墟取权裁决（双读窗口见 NexusMigration）。
        // 取权口径同步桥接到 Binder 线程；唯一取权入口仍是 PrivilegeClient。
        val hostGrantGate = HostGrantGate(
            authority = nexusClient.grantAuthority(),
            dualReadWindowOpen = { NexusMigration.dualReadWindowOpen(AppInfo.version) },
            audit = { decision, mode, caller ->
                NexusAuditBridge.hostGrantAudit(decision, mode, caller, System.currentTimeMillis())
                    ?.let(nexusAudit::record)
            },
        )

        // ── N-VIZ-001 本地遥测（M3）──────────────────────────────────────
        // 仅挂采样器与诊断出口（零作业：WorkManager 周期任务只有用户在
        // 「设备健康时间线」页开启开关后才 enqueue —— 冷启动零后台动作）。
        // F-3（P11-C）：后台只读命令改经归墟门面（I-10 同一取权链）——不再
        // 直连 ShizukuShellGateway.shared；行为零变化（纯注入面迁移，
        // 快照无能力时 fail-closed，与通道断开同收敛）。
        TelemetryHub.sampler = DeviceTelemetrySampler(appContext, nexusShellGateway)

        // ── N-SCN-002 场景引擎自动套用 ─────────────────────────────────────
        // 仅挂周期核验的网关挂点（零作业：WorkManager 周期任务只有用户在场景
        // 引擎页开启自动套用后才 enqueue —— 冷启动零后台动作）。
        // F-3（P11-C）：同上——经门面取权，销记后台直连口径差。
        ScenarioAutoApplyHub.gatewayProvider = { nexusShellGateway }
        TelemetryDiagnostics.sink = TelemetryDiagnostics { msg ->
            DiagnosticsLog.warn(
                DiagnosticsLog.Kind.GENERAL,
                subject = "telemetry",
                message = msg,
            )
        }

        // 注：N-SCR-001 签名脚本仓库（ScriptLab 消费）已随 FEAT-014 脚本实验室下线；
        // 脚本能力的继任者是 FEAT-048 anurjs 模块生态，装配见 anurRegistry。

        // ARC-104 §4：宿主自消费通道 —— 宿主身份 = 自身包名 + 发布者指纹常量；
        // 审计走 DiagnosticsLog（PLUGIN_SESSION 分账，requesterId 为 subject）。
        // 中介与能力绑定共用同一个签发器：grant 的签发 / 吊销走同一本账；
        // 签发前一律经授权点桥（ADR-020 D-4）—— 授权动作只在宿主。
        val grantIssuer = SessionGrantIssuer(hostGrantGate = hostGrantGate)
        // 审计走 DiagnosticsLog（PLUGIN_SESSION 分账，requesterId 为 subject）
        // + N-EXP-002 统一会话日志（非 EffectState 来源的直挂通道）。
        pluginBroker = PluginBroker(
            resolver = DependencyResolver(hostAppVersion = AppInfo.version),
            grantIssuer = grantIssuer,
            hostPackage = appContext.packageName,
            hostSignerSha256 = PublisherSignatures.PINNED_SHA256,
            hostUid = android.os.Process.myUid(),
            onAudit = { ev ->
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.PLUGIN_SESSION,
                    ev.requesterId,
                    "${ev.outcome} ${ev.capability} ${ev.sessionId}" +
                        (ev.baseVersion?.let { " base=$it" } ?: ""),
                )
                runCatching {
                    sessionLog.append(
                        sessionLog.newEvent(
                            actionId = "plugin.session.${ev.capability}",
                            toolId = "plugins",
                            outcome = if (ev.outcome.startsWith("DENIED")) {
                                SessionOutcome.BLOCKED
                            } else {
                                SessionOutcome.APPLIED
                            },
                            note = "${ev.outcome} ${ev.capability}（${ev.requesterId}）",
                            actor = SessionActor.USER,
                        ),
                    )
                }
            },
        )
        capabilityBinder = CapabilityBinder(
            resolver = DependencyResolver(hostAppVersion = AppInfo.version),
            grantIssuer = grantIssuer,
            trust = PackageCallerTrust(
                pluginSignersSha256 = PublisherSignatures.PLUGIN_SIGNERS_SHA256,
                installed = { installedPluginVersions() },
                // 动态登记：已装插件 manifest 的 packageName（hub 0.5.0 起透传）→
                // 包名到插件 id 的映射；缺字段时退静态兜底表。
                installedPackageNames = { installedPluginPackageNames() },
            ),
        )
        linuxRuntime = LinuxRuntimeGateway(
            context = appContext,
            broker = pluginBroker,
            capabilityBinder = capabilityBinder,
            registry = LinuxSessionRegistry(grantIssuer),
            pluginPackage = LinuxPluginPackages.LINUX_PACKAGE,
            pluginSignersSha256 = PublisherSignatures.PLUGIN_SIGNERS_SHA256,
            hostPackage = appContext.packageName,
            hostSignerSha256 = PublisherSignatures.PINNED_SHA256,
            installedVersions = { installedPluginVersions() },
            indexLoader = { pluginRepository.fetchIndex().getOrNull() },
            hostUid = android.os.Process.myUid(),
        )

        // ── 崩溃修复（v0.12.28 崩溃报告 20261212-110159）───────────────
        // 补上 #142 遗漏的装配：shizuposedProbe 自引入起只有声明、从未初始化，
        // 插件中心进入即触发 refreshRuntimeEnvironment() →
        // UninitializedPropertyAccessException（AbyssApplication.kt:140）闪退。
        // 探测器入参只有 context + Shizuku 运行态闭包（宿主注入，避免本类依赖
        // Shizuku API 初始化时序，见 ShizuposedProbe KDoc）；current() 恒不抛。
        shizuposedProbe = ShizuposedProbe(
            context = appContext,
            shizukuRunning = { ShizukuMonitor.current() is ShizukuStatus.Running },
        )

        // FEAT-037：深渊agent 直达下载（Guru 发布仓 version.json 固定通道；
        // 走同一镜像感知 transport —— 下载资产自动吃 MirrorRouter 镜像链）
        agentRelease = AgentReleaseManager(
            transport = baseTransport,
            versionJsonUrl = AbyssChannels.AGENT_VERSION_JSON,
            cacheDir = File(appContext.filesDir, "agent"),
            apkGateway = apkGateway,
        )

        // N-BG-001 §3.2：动态背景族（清单 / 解包 / 系统壁纸桥）。
        backgroundRepository = BackgroundRepository(appContext.filesDir)
        mpkgExtractor = MpkgExtractor(backgroundRepository)
        systemWallpaperGateway = AndroidSystemWallpaperGateway(appContext)

        // N-BG-009 §5.3/§5.4：.mpkg 发现层装配（filesDir/mpkg_scan/index.json；
        // 独立本地索引，非 DC-014 资产清单 —— 零清单写入）。
        mpkgScanStore = MpkgScanStore(File(appContext.filesDir, "mpkg_scan/index.json"))
        mpkgScanner = MpkgScanner(mpkgScanStore)

        // ── N-CLP-001：剪贴板历史装配 ────────────────────────────────
        // 后台捕获走 Shizuku 用户服务：Shizuku API 只出现在 core:shell 的
        // ShizukuClipboardGateway，这里只传入不含 Shizuku 类型的通道接口。
        // 用户服务类名由 ComponentName 指定（服务端按类名反射实例化）。
        clipboardHub = ClipboardHubWiring.create(
            context = appContext,
            channel = ShizukuClipboardGateway(
                component = android.content.ComponentName(appContext, ClipboardUserService::class.java),
            ),
            scope = clipboardScope,
        )

        // ── FEAT-048 anurjs 装配（第 36 个模块）──────────────────────────
        // shell 能力走归墟门面（唯一取权入口）；无权限源时网关 fail-closed。
        // 间隔模块出现 / 消失 → WorkManager 唯一周期任务同步（幂等 KEEP）。
        // 固定哈希表随装配接入：随 APK 分发的示例按「内置信任」装机（record.builtin），
        // 应用升级带来更高版本的示例时自动升级。
        anurRegistry = AnurRegistry(
            context = appContext,
            shell = nexusShellGateway,
            availabilityProvider = {
                AnurAvailability(
                    // ADR-025：shell 级通道由内置特权或 Shizuku 任一提供即可（不再只看 Shizuku 是否在运行）
                    shizuku = ShellGatewayHub.isReady(),
                    root = false, // v1 只有一条 adb 通道，ROOT 与 SHIZUKU 同路执行
                    sdkInt = android.os.Build.VERSION.SDK_INT,
                )
            },
            pins = AnurBuiltinPins,
        )
        AnurRuntimeHub.repository = anurRegistry.repository
        anurRegistry.repository.onIntervalNeedChanged = { needed ->
            runCatching { AnurIntervalScheduler.sync(appContext, needed) }
        }
        // 官方模块仓库客户端：索引走已验签传输，资产走直连传输（域白名单 + 重定向落点复检
        // 由 OkHttpTransport 负责）；下载先落缓存目录并核对字节，再交给与侧载相同的安装链。
        anurStoreRepository = AnurStoreRepository(
            transport = object : AnurStoreTransport {
                override fun getIndex(url: String): String = try {
                    anurRegistrySigned.getSigned(url)
                } catch (e: SignatureVerificationException) {
                    throw AnurStoreSignatureException(e.message ?: "签名校验失败")
                }

                override fun download(url: String, dest: File, onProgress: (readBytes: Long, totalBytes: Long) -> Unit) =
                    directTransport.download(url, dest, onProgress)
            },
            indexUrl = AbyssChannels.ANUR_REGISTRY_JSON,
            downloadDir = File(appContext.cacheDir, "anur-store"),
            hostVersion = { AppInfo.VERSION_NAME },
            installed = { anurRegistry.repository.modules.value },
        )
        // 备份迁移（FEAT-018）带上 anurjs：导出已装模块与模块存储；恢复时安装包逐个
        // 重装 —— 信任重新校验，高风险能力的授权不随备份迁移。
        BackupEngine.anurBridge = object : BackupEngine.AnurBridge {
            override fun packages(): List<Pair<String, ByteArray>> =
                anurRegistry.store.records().mapNotNull { record ->
                    anurRegistry.store.packageBytes(record.id)?.let { record.sha256Hex + ".anur" to it }
                }

            override fun kvDir(): File = anurRegistry.store.kvDirectory()

            override fun install(bytes: ByteArray): String? =
                when (val result = anurRegistry.repository.install(bytes)) {
                    is AnurInstallResult.Installed -> null
                    is AnurInstallResult.Rejected -> "拒绝安装：${result.detail}"
                    is AnurInstallResult.Failed -> "安装失败：${result.message}"
                }
        }

        // 插件域：索引（插件中心仓）+ 补丁通道 + 安装器
        pluginRepository = PluginRepository(pluginIndexSigned, AbyssChannels.PLUGIN_INDEX_JSON)
        channelClient = PluginChannelClient(pluginPatchSigned)
        pluginInstaller = PluginInstaller(
            pluginsRoot = File(appContext.filesDir, PluginContract.PLUGINS_DIR),
            transport = baseTransport,
            apkGateway = apkGateway,
        )

        // GitHub 身份域：OAuth（PKCE 主路径 + Device Flow 回退）+ 反馈 Issue API；
        // token 经 Android Keystore 加密落盘，client_secret 绝不入 APK。
        githubAuth = com.abyss.tools.core.github.GitHubAuthManager(
            client = okhttp3.OkHttpClient.Builder().callTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build(),
            store = com.abyss.tools.github.KeystoreTokenStore(appContext),
            loginStateStore = com.abyss.tools.github.LoginStatePrefs(appContext),
            clientId = com.abyss.tools.BuildConfig.GITHUB_OAUTH_CLIENT_ID.ifBlank { AbyssServiceChannels.GITHUB_OAUTH_CLIENT_ID },
        )
        // 作者公告内容仓（raw 直出，FetchHostPolicy 白名单主机）
        announcements = com.abyss.tools.core.update.AnnouncementRepository(
            transport = baseTransport,
            indexUrl = AbyssServiceChannels.ANNOUNCEMENTS_INDEX_JSON,
            rawBase = AbyssServiceChannels.ANNOUNCEMENTS_RAW_BASE,
        )

        // App 自身更新域：发布仓 version.json / changelog.json 固定读取点
        updateManager = UpdateManager(
            transport = baseTransport,
            versionSigned = versionSigned,
            changelogSigned = changelogSigned,
            versionJsonUrl = AbyssChannels.VERSION_JSON,
            cacheDir = File(appContext.filesDir, "updates"),
            changelogJsonUrl = AbyssChannels.CHANGELOG_JSON,
            // BUG-P1（补丁更新排查报告 §五·P1-2）：patches.json 读取点接线 ——
            // 跨版本补丁链回放自此可用（通道暂无资产时诚实回退整包）
            patchesJsonUrl = AbyssChannels.PATCHES_JSON,
            apkGateway = apkGateway,
            fastFlags = fastFlags,
        )
        // N-UPD-004 v3（v0.12.20）· 实验全量下线（用户指令：「下载速度还没
        // 之前快，恢复之前的下载方式，实验性内容直接不要了」）：加速链
        // AUTO 注入与 WiFi 预热条件安装器全量移除 —— 更新域回退 v0.11.49
        // 基线行为（逐份验签 + 单连接断点续传 + 整包缓存命中秒回）。
    }

    /**
     * 本机已装插件版本账本（PluginBroker.getInternalSession 的 installed 入参）。 */
    fun installedPluginVersions(): Map<String, SemVer> =
        runCatching {
            pluginInstaller.installed().mapNotNull { m ->
                SemVer.parse(m.version)?.let { m.id to it }
            }.toMap()
        }.getOrDefault(emptyMap())

    /** 已装插件 manifest 的「Android 包名 → 插件 id」册子（Linux 消费方动态登记）。 */
    fun installedPluginPackageNames(): Map<String, String> =
        runCatching {
            pluginInstaller.installed().mapNotNull { m ->
                m.packageName?.takeIf { it.isNotBlank() }?.let { it to m.id }
            }.toMap()
        }.getOrDefault(emptyMap())

    /** 「安装未知应用」授权态（新手引导 / 仪表盘徽章共用）。 */
    fun installPermGranted(): Boolean = runCatching {
        appContextRef?.packageManager?.canRequestPackageInstalls() ?: false
    }.getOrDefault(false)

    private var appContextRef: Context? = null
}

class AbyssApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // 崩溃防护网必须最先挂载（比任何服务初始化都早）：此后任何未捕获
        // 异常都会落盘 files/crash/last-crash.txt，设置页「诊断」可查看 ——
        // 侧载渠道无 Play 统计，闪退现场全靠本地取证（v0.7.0）。
        CrashGuard.install(filesDir)
        // Shizuku 变体接线（v0.8.5）：Sui（Root 集成形态）的 binder 必须经
        // Sui.init 显式挂载，且要先于一切 Shizuku API 调用 —— 官方 Shizuku /
        // Shevery / Shizuku+ 不需要，但也在此幂等探测一次。
        ShizukuMonitor.ensureInit(this)
        ServiceRegistry.init(this)
        // GitHub 登录态恢复（有 token 则重新验证身份；失败按未登录展示，不阻断启动）
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            ServiceRegistry.githubAuth.restore()
        }
        ServiceRegistry.warmUpRuntime()
        registerMirrorNetworkObserver()

        // ── N-BP-002 事件触发动态注册（v0.10.25）──────────────────────────
        // 充电 / 电量 / 安装类广播属「非豁免隐式广播」：targetSdk ≥ 26 时清单
        // 静态注册收不到（Android 8.0 隐式广播限制），必须在进程存活时动态注册。
        // 豁免的开机 / 卸载仍走 manifest 静态接收。注册幂等，失败静默（绝不因
        // 触发器注册阻断启动）。
        runCatching { TriggerReceiver.register(this) }

        // ── FEAT-036 图标档位自愈 + N-ICON-002 旧档迁移（后台线程）──────
        // 档位扩容后老用户可能残留「两枚 alias 同时 enabled」（manifest 默认
        // 只对从未显式设置过的组件生效）。此处仅在数量异常时按偏好收敛，
        // 恰好一枚 = 零动作；失败静默，绝不因图标状态阻断启动。
        // N-ICON-002（2026-12-10）：UI 已精简为「少女」单档 —— 组件态仍停在
        // legacy 四档（少年/碧眼/绯眼/隐眼）的存量用户，启动即迁回默认档
        //（apply 互斥启停；隐匿态 current() 回退默认档，不误伤）。
        runCatching {
            val gateway = ServiceRegistry.launcherIconGateway
            val preferred = ServiceRegistry.settings.launcherIcon
            Thread({
                runCatching { gateway.reconcile(preferred) }
                runCatching {
                    if (!gateway.current().selectable) {
                        gateway.apply(LauncherIcon.DEFAULT)
                    }
                }
            }, "abyss-icon-reconcile").start()
        }

        // ── ARC-011 FR-008 快照刷新时机（全部不跨会话缓存）────────────
        // ① Shizuku binder 生死 / 授权结果 → 重算快照（监听器首调即同步一次）
        runCatching {
            ShizukuMonitor.addListener { ServiceRegistry.privilegeRepository.refresh() }
        }
        // ② 无障碍开关：Secure 设置变更即刷（系统设置里直接关闭也能实时降档）
        runCatching {
            contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                false,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        ServiceRegistry.privilegeRepository.refresh()
                    }
                },
            )
        }
        // ③ DeviceAdminReceiver.onEnabled/onDisabled 在 receiver 内直接刷新
        // ④ 安装未知应用 / 悬浮窗 / Dhizuku 授权页返回：MainActivity.onResume
    }

    /**
     * 网络 / 代理节点切换感知：清空 OkHttp 保活连接与镜像测速缓存，使下一次
     * 「测速」和下载立即走当前链路 —— 修复「用户从无节点切到有节点后，GitHub
     * 直连下载仍是原国内速度」（旧 TCP 保活连接 + 10 分钟旧测速缓存粘住）。
     * registerDefaultNetworkCallback 无需额外权限，失败静默不阻断启动。
     */
    private fun registerMirrorNetworkObserver() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun onRouteChanged() {
                // 单次入口同时作废旧测速缓存、保活连接与失败冷却记忆
                ServiceRegistry.mirrorRouter.invalidateProbe()
                DiagnosticsLog.info(
                    DiagnosticsLog.Kind.NETWORK,
                    "mirror-router",
                    "网络链路变化：已清空保活连接与镜像测速缓存",
                )
            }

            override fun onAvailable(network: Network) = onRouteChanged()
            override fun onLost(network: Network) = onRouteChanged()
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) =
                onRouteChanged()
        }
        // 可选能力探测：回调注册失败只影响测速缓存自动刷新，不影响下载与验签主链
        runCatching { cm.registerDefaultNetworkCallback(callback) }
    }

    override fun onTerminate() {
        ServiceRegistry.shutdownRuntime()
        super.onTerminate()
    }
}

/**
 * 执行流水 → 输出小窗。只搬运事件，不含判定：原因归类在 core:shell 的 ExecJournal，
 * 何时展开、如何归并在 ExecConsoleState。
 */
private val execConsoleFeed: (ExecEvent) -> Unit = { event ->
    val console = ServiceRegistry.execConsole
    when (event) {
        is ExecEvent.Started -> console.onStarted(event.runId, event.command, event.atEpochMs)
        is ExecEvent.Line -> console.onLine(event.runId, event.stream == ExecStream.STDERR, event.text)
        is ExecEvent.Finished -> console.onFinished(
            runId = event.runId,
            exitCode = event.exitCode,
            reason = event.reason,
            issue = when (event.issue) {
                ExecChannelIssue.NOT_RUNNING -> ExecConsoleIssue.NOT_RUNNING
                ExecChannelIssue.NOT_AUTHORIZED -> ExecConsoleIssue.NOT_AUTHORIZED
                ExecChannelIssue.UNAVAILABLE -> ExecConsoleIssue.UNAVAILABLE
                ExecChannelIssue.OTHER -> ExecConsoleIssue.OTHER
                null -> null
            },
            truncated = event.truncated,
            linesDropped = event.linesDropped,
            elapsedMs = event.elapsedMs,
        )
    }
}
