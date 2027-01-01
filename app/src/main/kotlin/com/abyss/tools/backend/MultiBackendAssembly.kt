package com.abyss.tools.backend

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import com.abyss.tools.core.privilege.backend.adbwireless.AdbWirelessBackend
import com.abyss.tools.core.privilege.backend.devadmin.DeviceAdminBackend
import com.abyss.tools.core.privilege.backend.dhizuku.DhizukuBackend
import com.abyss.tools.ServiceRegistry
import com.abyss.tools.core.privilege.backend.nexusd.ActivationRoute
import com.abyss.tools.core.privilege.backend.nexusd.NexusDaemonBackend
import com.abyss.tools.core.privilege.backend.ops.ChannelOutcome
import com.abyss.tools.core.privilege.backend.shell.ShellProviderBackend
import com.abyss.tools.core.shell.ShellResult
import com.abyss.tools.core.shell.ShizukuMonitor
import com.abyss.tools.core.shell.wireless.AdbKeyStore
import com.abyss.tools.core.shell.wireless.WirelessAdb
import com.abyss.tools.core.shell.ShizukuShellGateway
import com.abyss.tools.core.shell.ShizukuStatus
import com.abyss.tools.core.shell.ShizukuVariants
import com.abyss.tools.nexus.NexusRuntimeMonitor
import com.abyss.tools.privilege.AbyssDeviceAdminReceiver
import com.abyss.tools.privilege.DhizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * P11-B · 多模式后端 Android 装配（N-RTB-001 FR-023 / 架构规格 §2 规则 2）。
 *
 * L1 后端类引用 L0 通道的唯一形态 = 注入式通道接口——后端实现保持纯 JVM 全
 * Mock 可测（I-4 边界两侧都不破）；本文件是 Android 事实采集的胶水层：
 *  - Shizuku 通道 → [ShellProviderBackend.ShellChannelAccess]；
 *  - Dhizuku 委托链 → [DhizukuBackend.DhizukuPolicyChannel]；
 *  - 本 App 管理员真值 → [DeviceAdminBackend.DeviceAdminPolicyChannel]；
 *  - 归墟运行态与授权闭环 → [NexusDaemonBackend.NexusDaemonChannelAccess]（ADR-025：激活 /
 *    读回断言 / 撤销经 ServiceRegistry 既有入口发起）。
 *
 * 纪律：本文件零放行面（放行仍唯一经 PrivilegeClient / allows()）；授权动作只由后端 SPI
 * 在用户明示触发下发起；全部探测异常 fail-closed（不可用 ≠ 故障）。
 */
object MultiBackendAssembly {

    // ── Shizuku Shell 通道桥 ──────────────────────────────────────────────

    /** S1~S3 通道事实 + 只读断言执行的 Shizuku 装配桥。 */
    class ShizukuExecChannel(private val context: Context) : ShellProviderBackend.ShellChannelAccess {

        override fun snapshot(): ShellProviderBackend.ShellChannelSnapshot {
            // S1：任一 Shizuku 家族变体已安装（包可见性——探测失败按未装，fail-closed）
            val installed = runCatching { ShizukuVariants.anyInstalled(context) }.getOrDefault(false)
            // S2/S3：binder 生死 + 授权态（ShizukuMonitor 唯一状态源——SHL-004）
            val status = runCatching { ShizukuMonitor.current() }.getOrNull() // 理由：状态源读取异常按未运行（fail-closed——S2/S3 如实缺失）
            return ShellProviderBackend.ShellChannelSnapshot(
                managerInstalled = installed,
                binderAlive = status?.binderAlive == true,
                authorized = (status as? ShizukuStatus.Running)?.authorized == true,
                serverUidHint = (status as? ShizukuStatus.Running)?.serverUid,
            )
        }

        /**
         * 只读断言执行：固定命令常量 `id` 经 Shizuku 通道（既有命令面——
         * 零参数拼接；命令面封闭校验在前）。输出截断/流弃位如实合并上报。
         */
        override suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> {
            require(command == ShellProviderBackend.ASSERTION_COMMAND) { "断言命令面封闭（仅固定常量 id）" }
            return ShizukuShellGateway.shared.exec(command, timeoutMs).mapCatching { r ->
                ChannelOutcome(
                    exitCode = r.exitCode,
                    stdout = r.stdout,
                    stderr = r.stderr,
                    timedOut = r.timedOut,
                    truncated = r.truncated || r.streamAbandoned,
                )
            }
        }
    }

    /** ShellProviderBackend 构造（:app 装配入口）。 */
    fun createShellProviderBackend(context: Context): ShellProviderBackend =
        ShellProviderBackend(ShizukuExecChannel(context.applicationContext))

    // ── Dhizuku 委托链桥 ──────────────────────────────────────────────────

    /** 三方交叉事实的 Dhizuku 装配桥（DO 真值 + DhizukuBridge 公开 API 三方法）。 */
    class DhizukuPolicyChannelImpl(private val context: Context) : DhizukuBackend.DhizukuPolicyChannel {

        override fun snapshot(): DhizukuBackend.DhizukuChannelSnapshot {
            val appContext = context.applicationContext
            val deviceOwnerInPlace = runCatching {
                val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                dpm != null && ShizukuVariants.DEVICE_OWNER_PROVIDERS.any { dpm.isDeviceOwnerApp(it) }
            }.getOrDefault(false) // 理由：DO 真值探测异常按不在位（fail-closed 不猜在位）
            val providerInstalled = DhizukuBridge.providerInstalled(appContext)
            // init 触达提供端 ContentProvider（跨进程调用——调用方须在后台线程）
            val initConnected = deviceOwnerInPlace && DhizukuBridge.init(appContext)
            val permissionGranted = initConnected && DhizukuBridge.isPermissionGranted()
            return DhizukuBackend.DhizukuChannelSnapshot(
                deviceOwnerInPlace = deviceOwnerInPlace,
                providerInstalled = providerInstalled,
                initConnected = initConnected,
                permissionGranted = permissionGranted,
            )
        }
    }

    /** DhizukuBackend 构造（:app 装配入口）。 */
    fun createDhizukuBackend(context: Context): DhizukuBackend =
        DhizukuBackend(DhizukuPolicyChannelImpl(context.applicationContext))

    // ── 本 App 设备管理员真值桥 ───────────────────────────────────────────

    /** 管理员层级真值的 DPM 装配桥（isAdminActive 系统真值 + DO/PO 层级事实）。 */
    class DeviceAdminPolicyChannelImpl(private val context: Context) : DeviceAdminBackend.DeviceAdminPolicyChannel {

        private val component: ComponentName
            get() = ComponentName(context, AbyssDeviceAdminReceiver::class.java)

        override fun snapshot(): DeviceAdminBackend.DeviceAdminSnapshot {
            val dpm = runCatching {
                context.applicationContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            }.getOrNull() // 理由：系统服务获取异常按无 DPM（fail-closed——管理员面如实全部未激活）
            return DeviceAdminBackend.DeviceAdminSnapshot(
                adminActive = dpm != null && runCatching { dpm.isAdminActive(component) }.getOrDefault(false),
                deviceOwner = dpm != null && runCatching { dpm.isDeviceOwnerApp(context.packageName) }.getOrDefault(false),
                profileOwner = dpm != null && runCatching { dpm.isProfileOwnerApp(context.packageName) }.getOrDefault(false),
            )
        }
    }

    /** DeviceAdminBackend 构造（:app 装配入口）。 */
    fun createDeviceAdminBackend(context: Context): DeviceAdminBackend =
        DeviceAdminBackend(DeviceAdminPolicyChannelImpl(context.applicationContext))

    // ── 归墟 daemon 授权闭环桥（ADR-025：激活 / 读回断言 / 撤销）────────────────

    /**
     * 归墟 daemon 的装配桥：六态事实来自 [NexusRuntimeMonitor]；激活与撤销经 [ServiceRegistry]
     * （Root 走权限引擎闭环、无线调试经配对通道拉起、电脑 ADB 只等待就绪）；身份断言只经
     * **daemon 自己的执行通道**（[exec]），不回落 Shizuku——断言的是归墟身份，不是别人的。
     */
    class NexusDaemonChannelImpl(
        private val monitor: NexusRuntimeMonitor,
        private val exec: suspend (String, Long) -> Result<ShellResult>,
    ) : NexusDaemonBackend.NexusDaemonChannelAccess {

        override fun snapshot(): NexusDaemonBackend.NexusDaemonSnapshot {
            val state = monitor.state.value
            return NexusDaemonBackend.NexusDaemonSnapshot(
                // S1：任一激活路线可用（Root / 无线调试 / 电脑 ADB——后两者恒为可选）
                startableChannelPresent = ServiceRegistry.nexusActivationRoutes().isNotEmpty(),
                binderAlive = state.binderAlive,
                activatedReady = state.execReady,
                selfReportedUid = state.uid,
                phaseName = state.phase.name,
            )
        }

        override fun activationRoutes(): List<ActivationRoute> = ServiceRegistry.nexusActivationRoutes()

        override suspend fun activate(route: ActivationRoute): Result<Unit> = ServiceRegistry.activateNexusDaemon(route)

        override suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> {
            require(command == NexusDaemonBackend.ASSERTION_COMMAND) { "断言命令面封闭（仅固定常量 id）" }
            return exec(command, timeoutMs).mapCatching { r ->
                ChannelOutcome(
                    exitCode = r.exitCode,
                    stdout = r.stdout,
                    stderr = r.stderr,
                    timedOut = r.timedOut,
                    truncated = r.truncated || r.streamAbandoned,
                )
            }
        }

        override suspend fun revoke(): Result<Unit> = ServiceRegistry.revokeNexusDaemon()
    }

    // ── 无线调试通道桥（ADR-025：配对 / 连接 / id 读回断言）──────────────────

    /**
     * 无线调试通道的装配桥：协议由 `core:shell` 的纯 JVM 实现 [WirelessAdb] 承担，
     * 配对密钥由 [AdbKeyStore]（生产 = AndroidKeyStore 迁移桥，DL-029）保管，连接地址只记在内存（断开即忘）。
     * 阻塞 IO 一律下沉 [Dispatchers.IO]。
     */
    class WirelessChannelImpl(
        private val wireless: WirelessAdb,
        private val keyStore: AdbKeyStore,
        private val onPaired: () -> Unit = {},
    ) : AdbWirelessBackend.WirelessChannelAccess {

        @Volatile
        private var endpoint: Pair<String, Int>? = null

        override fun snapshot(): AdbWirelessBackend.WirelessChannelSnapshot = AdbWirelessBackend.WirelessChannelSnapshot(
            pairedKeyPresent = runCatching { keyStore.load() != null }.getOrDefault(false), // 理由：密钥读不到按未配对（fail-closed，不猜已配对）
            connected = endpoint != null,
            endpoint = endpoint?.let { "${it.first}:${it.second}" },
        )

        override suspend fun pair(host: String, port: Int, code: String): Result<Unit> = withContext(Dispatchers.IO) {
            when (val outcome = wireless.pair(host, port, code)) {
                is WirelessAdb.Outcome.Paired -> {
                    onPaired() // DL-029：迁移期「须重新配对」提示在配对成功时清除
                    Result.success(Unit)
                }
                is WirelessAdb.Outcome.Failed -> Result.failure(IllegalStateException(outcome.reason))
                else -> Result.failure(IllegalStateException("未知的返回结果"))
            }
        }

        /** 连接 = 握手后跑一次固定常量 `id`（退出码 0 才算通道可用），成功即记住地址。 */
        override suspend fun connect(host: String, port: Int): Result<Unit> = withContext(Dispatchers.IO) {
            when (val outcome = wireless.shell(host, port, AdbWirelessBackend.ASSERTION_COMMAND, CONNECT_PROBE_TIMEOUT_MS)) {
                is WirelessAdb.Outcome.Shell ->
                    if (outcome.exitCode == 0) {
                        endpoint = host to port
                        Result.success(Unit)
                    } else {
                        Result.failure(IllegalStateException("连接后 id 读回退出码 ${outcome.exitCode}：${outcome.stderr.take(200)}"))
                    }
                is WirelessAdb.Outcome.Failed -> Result.failure(IllegalStateException(outcome.reason))
                else -> Result.failure(IllegalStateException("未知的返回结果"))
            }
        }

        override suspend fun execAssertion(command: String, timeoutMs: Long): Result<ChannelOutcome> {
            require(command == AdbWirelessBackend.ASSERTION_COMMAND) { "断言命令面封闭（仅固定常量 id）" }
            val target = endpoint ?: return Result.failure(IllegalStateException("无线调试通道未连接"))
            return withContext(Dispatchers.IO) {
                when (val outcome = wireless.shell(target.first, target.second, command, timeoutMs)) {
                    is WirelessAdb.Outcome.Shell -> Result.success(
                        ChannelOutcome(
                            exitCode = outcome.exitCode ?: -1,
                            stdout = outcome.stdout,
                            stderr = outcome.stderr,
                            timedOut = false,
                            truncated = false,
                        ),
                    )
                    is WirelessAdb.Outcome.Failed -> Result.failure(IllegalStateException(outcome.reason))
                    else -> Result.failure(IllegalStateException("未知的返回结果"))
                }
            }
        }

        override fun disconnect(): Result<Unit> {
            endpoint = null
            return Result.success(Unit)
        }

        /** 撤销配对：断开并删除配对密钥（重新连接须重新配对——M7 C5-D）。 */
        override fun forgetPairing(): Result<Unit> {
            endpoint = null
            return runCatching { keyStore.delete() }
        }

        private companion object {
            const val CONNECT_PROBE_TIMEOUT_MS = 10_000L
        }
    }

    /** AdbWirelessBackend 构造（:app 装配入口）。 */
    fun createAdbWirelessBackend(context: Context, wireless: WirelessAdb): AdbWirelessBackend =
        // DL-029 工作包 A：与 AbyssApplication 共用同一密钥事实源（MigratingAdbKeyStore——
        // AndroidKeyStore 安全存储 + 旧文件钥迁移收口），不再各自构造文件存储。
        AdbWirelessBackend(
            WirelessChannelImpl(
                wireless,
                WirelessKeyStoreAssembly.store(context),
                onPaired = { WirelessKeyStoreAssembly.clearRePairNote(context) },
            ),
        )

    /** NexusDaemonBackend 构造（:app 装配入口——授权闭环已接线）。 */
    fun createNexusDaemonBackend(
        monitor: NexusRuntimeMonitor,
        exec: suspend (String, Long) -> Result<ShellResult>,
    ): NexusDaemonBackend = NexusDaemonBackend(NexusDaemonChannelImpl(monitor, exec))
}

/**
 * P11-B 死锁② · Shell 可用性策略（纯函数——设备探测采集入口与归墟 daemon 解耦）。
 *
 * 语义拆解（死锁② §2.3 P11-B 部分）：设备探测的 shell 侧采集 = 「任一 shell
 * 通道 S2∧S3」即可执行（采集命令只读、零确认门——与工具面同级）；**归墟
 * daemon 就绪只是通道之一**，不再是唯一代理。策略纯函数化 → JVM 单测直测。
 */
object ShellAvailabilityPolicy {

    /** Shizuku 通道 S2∧S3（binder 在线 ∧ 本 App 已授权）。 */
    fun shellChannelReady(status: ShizukuStatus): Boolean =
        status.binderAlive && (status as? ShizukuStatus.Running)?.authorized == true

    /** 采集入口判定：daemon 就绪 或 任一 shell 通道 S2∧S3（解耦——D2-2 语义）。 */
    fun collectionReady(daemonReady: Boolean, anyShellChannelReady: Boolean): Boolean =
        daemonReady || anyShellChannelReady
}

/** Shizuku 通道事实扇出（监听器侧 StateFlow——:app 装配消费）。 */
fun shizukuChannelReadinessFlow(): MutableStateFlow<Boolean> =
    MutableStateFlow(ShellAvailabilityPolicy.shellChannelReady(ShizukuMonitor.current()))
