package com.abyss.tools

import android.app.Application
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.abyss.tools.core.common.AbyssChannels
import com.abyss.tools.core.common.AppInfo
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.abyss.tools.core.shell.wireless.WirelessAdb
import com.abyss.tools.core.shell.wireless.FileAdbKeyStore
import com.abyss.tools.core.shell.wireless.AdbKeyManager
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import com.abyss.tools.core.shell.UndoCenter
import com.abyss.tools.core.privilege.CallerIdentity
import com.abyss.tools.core.common.NexusFacet
import com.abyss.tools.core.privilege.HostGrantGate
import com.abyss.tools.core.privilege.PrivilegeClient
import com.abyss.tools.core.plugin.NexusMigration
import com.abyss.tools.nexus.NexusAuditBridge
import com.abyss.tools.nexus.NexusCallerResolver
import com.abyss.tools.nexus.NexusGrantPolicy
import com.abyss.tools.nexus.NexusHookScheduler
import com.abyss.tools.nexus.NexusPrivilegeClient
import com.abyss.tools.nexus.NexusRuntimeMonitor
import com.abyss.tools.nexus.NexusServiceManager
import com.abyss.tools.nexus.NexusShellGateway
import com.abyss.tools.nexus.NexusShellAdapter
import com.abyss.tools.nexus.NexusStarter
import com.abyss.tools.nexus.toFacet
import com.abyss.tools.core.update.AgentReleaseManager
import com.abyss.tools.core.update.ApkInstallGateway
import com.abyss.tools.core.update.HttpTransport
import com.abyss.tools.core.update.ManifestCache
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
import com.abyss.tools.feature.guard.GuardSettings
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
import com.abyss.tools.feature.backup.BackupEngine
import com.abyss.tools.telemetry.DeviceTelemetrySampler
import com.abyss.tools.privilege.AbyssDeviceAdminReceiver
import com.abyss.tools.install.PackageInstallerApkGateway
import com.abyss.tools.install.PublisherSignatures
import com.abyss.tools.plugin.api.PluginContract
import com.abyss.tools.privilege.AndroidPrivilegeProbe
import com.abyss.tools.privilege.PrivilegeRepository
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
    lateinit var guardSettings: GuardSettings

    /** 应用管理器的已装应用数据源（PackageManager 实现，内存缓存）。 */
    lateinit var appInfoProvider: AppInfoProvider

    /**
     * 权限能力快照单一事实源（ARC-011，v0.10.2）：StateFlow 去重扇出，
     * 仪表盘 / 功能页 / 引导页 / 伪装模式卡全部消费同一份快照。
     */
    lateinit var privilegeRepository: PrivilegeRepository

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

    /** Root 激活归墟；返回人话结果（UI 直接展示），并触发一次重探。 */
    fun startNexus(): String {
        val apkPath = appContextRef?.packageCodePath ?: return "无法获取 APK 路径"
        val attempt = NexusStarter.start(apkPath)
        nexusRuntime.refresh()
        return attempt.note
    }

    /** 应用内无线调试（配对 + 连接执行）；私钥只存在应用私有目录。 */
    val wirelessAdb: WirelessAdb by lazy {
        val context = appContextRef ?: throw IllegalStateException("Application 尚未就绪")
        WirelessAdb(AdbKeyManager(FileAdbKeyStore(File(context.filesDir, "wireless-adb"))))
    }

    /** 应用内配对；返回人话结论（配对码错误、通道不通等原因都在这里说清）。 */
    suspend fun pairWireless(host: String, port: Int, code: String): String = withContext(Dispatchers.IO) {
        when (val outcome = wirelessAdb.pair(host, port, code)) {
            is WirelessAdb.Outcome.Paired -> "配对成功，设备的配对标识是 ${outcome.deviceGuidHex ?: "未知"}，现在可以连接并启动归墟"
            is WirelessAdb.Outcome.Failed -> "配对没有成功：${outcome.reason}"
            else -> "配对没有成功：未知的返回结果"
        }
    }

    /**
     * 经无线调试连接端口拉起归墟常驻服务，并等待 Binder 就绪。
     * 启动命令放进独立会话（setsid），连接断开后常驻服务继续运行。
     */
    suspend fun startViaWireless(host: String, port: Int): String = withContext(Dispatchers.IO) {
        val apkPath = appContextRef?.packageCodePath ?: return@withContext "无法获取 APK 路径"
        val start = NexusStarter.adbCommand(apkPath).replace("'", "'\\''")
        val command = "(setsid sh -c '$start' </dev/null >/dev/null 2>&1 || nohup sh -c '$start' </dev/null >/dev/null 2>&1) &"
        when (val outcome = wirelessAdb.shell(host, port, command, 15_000)) {
            is WirelessAdb.Outcome.Failed -> "启动没有成功：${outcome.reason}"
            is WirelessAdb.Outcome.Shell -> {
                if (outcome.exitCode != null && outcome.exitCode != 0) {
                    return@withContext "启动没有成功（退出码 ${outcome.exitCode}）：${outcome.stderr.take(200)}"
                }
                val deadline = System.currentTimeMillis() + WIRELESS_READY_WAIT_MS
                while (System.currentTimeMillis() < deadline) {
                    nexusRuntime.refresh()
                    if (nexusRuntime.state.value.execReady) {
                        privilegeRepository.refresh()
                        return@withContext "已通过无线调试启动归墟常驻服务"
                    }
                    delay(500)
                }
                "启动命令已执行，但没有检测到归墟服务：${outcome.stderr.take(200).ifBlank { "请确认无线调试已开启后重试" }}"
            }
            else -> "启动没有成功：未知的返回结果"
        }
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
        guardSettings = GuardSettings(appContext)
        appInfoProvider = PackageManagerProvider(appContext)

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
        val baseTransport: HttpTransport = MirroredTransport(directTransport, mirrorRouter)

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

        // APK 安装网关（真实实现）：宿主自更新与 APK 插件共用同一条
        // PackageInstaller 通道（同签名门禁 + 用户确认页转发 + 结果广播等待）。
        val apkGateway = PackageInstallerApkGateway(appContext)
        apkInstallGateway = apkGateway

        // FEAT-036：桌面图标三选一（activity-alias 互斥启停）
        launcherIconGateway = PackageLauncherIconGateway(appContext)

        // ARC-011：权限能力探测 + 快照仓储（init 即探测一次，首帧不展示假态）
        // N-NXS-001 FR-003：归墟运行态并入同一份快照 —— 探测时延迟读取，装配顺序无关。
        privilegeRepository = PrivilegeRepository(
            AndroidPrivilegeProbe(appContext, nexusState = { nexusFacet() }),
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
            binder = { NexusServiceManager.getService() },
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
        // 后台组件（Receiver / Service）经 ShellGatewayHub 取到同一份「内置优先」门面（ADR-022）
        ShellGatewayHub.install { nexusFacade }
        // 执行流水 → 输出小窗：功能页不必各自实现「显示输出与失败原因」。
        ExecJournal.addListener(execConsoleFeed)
        // Binder 死亡即旧 grant 全部失效（N-NXS-003）：门面缓存的凭证同步作废。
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
        TelemetryHub.sampler = DeviceTelemetrySampler(appContext, shellGateway)

        // ── N-SCN-002 场景引擎自动套用 ─────────────────────────────────────
        // 仅挂周期核验的网关挂点（零作业：WorkManager 周期任务只有用户在场景
        // 引擎页开启自动套用后才 enqueue —— 冷启动零后台动作）。
        ScenarioAutoApplyHub.gatewayProvider = { shellGateway }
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
                context = appContext,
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
        backgroundRepository = BackgroundRepository(appContext)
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
                    shizuku = ShizukuMonitor.current() is ShizukuStatus.Running,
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
        ServiceRegistry.warmUpRuntime()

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
