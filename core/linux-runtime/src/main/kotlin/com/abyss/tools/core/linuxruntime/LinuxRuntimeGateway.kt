package com.abyss.tools.core.linuxruntime

import android.content.Context
import android.content.pm.PackageManager
import android.os.IBinder
import com.abyss.plugin.linux.runtime.ILinuxRuntime
import com.abyss.plugin.linux.runtime.ILinuxSession
import com.abyss.plugin.linux.runtime.RuntimeInfoData
import com.abyss.plugin.linux.runtime.SessionGrantData
import com.abyss.plugin.linux.runtime.SessionSpecData
import com.abyss.tools.core.common.SemVer
import com.abyss.tools.core.plugin.CapabilityBinder
import com.abyss.tools.core.plugin.LinuxRuntimePhase
import com.abyss.tools.core.plugin.LinuxRuntimeRemedy
import com.abyss.tools.core.plugin.LinuxRuntimeSnapshot
import com.abyss.tools.core.plugin.LinuxRuntimeStatus
import com.abyss.tools.core.plugin.LinuxRuntimeStatusReducer
import com.abyss.tools.core.plugin.LinuxSessionRegistry
import com.abyss.tools.core.plugin.PluginBroker
import com.abyss.tools.core.plugin.PluginIndex
import com.abyss.tools.plugin.api.PluginContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Linux 运行时能力中介（全应用统一入口）。
 *
 * 两条通道共用同一个客户端、会话账本与状态流：
 *  - 内部通道：主壳自身功能（内置终端）经 [PluginBroker.getInternalSession] 取得内部令牌；
 *  - 消费方通道：其它插件经 Broker 服务进入 [CapabilityBinder.getCapability] 四重校验。
 * 会话由主壳打开（插件只认主壳），再把会话 Binder 与以消费方为 driver 的 grant 交给消费方；
 * grant 的签发、续签、回收全部由主壳的 [LinuxSessionRegistry] 管理。
 */
class LinuxRuntimeGateway(
    private val context: Context,
    private val broker: PluginBroker,
    private val capabilityBinder: CapabilityBinder,
    private val registry: LinuxSessionRegistry,
    pluginPackage: String,
    /** 钉死的插件发布指纹集合（abyss-plugin-linux 的 APK 必须命中其一才绑定）。 */
    pluginSignersSha256: Collection<String>,
    private val hostPackage: String,
    private val hostSignerSha256: String,
    private val installedVersions: () -> Map<String, SemVer>,
    private val indexLoader: suspend () -> PluginIndex?,
    private val hostApiVersion: Int = PluginContract.HOST_API_VERSION,
    /** 宿主自身 uid（ADR-020 D-4：宿主授权模式下内部会话经归墟取权的身份）。 */
    private val hostUid: Int? = null,
) {
    private val client = LinuxRuntimeClient(context.applicationContext, pluginPackage, pluginSignersSha256) { onRuntimeDied() }
    private val statusFlow = MutableStateFlow(LinuxRuntimeStatusReducer.reduce(installedVersions()[PluginBroker.LINUX_BASE_PLUGIN_ID], null))
    private val refreshLock = Mutex()
    @Volatile private var cachedIndex: PluginIndex? = null
    private val sessions = ConcurrentHashMap<String, ILinuxSession>()
    private val sessionDeaths = ConcurrentHashMap<String, IBinder.DeathRecipient>()

    /** 运行环境状态流：插件中心状态卡与终端后端选择都订阅它。 */
    val status: StateFlow<LinuxRuntimeStatus> = statusFlow.asStateFlow()

    /** 内置终端使用的稳定后端对象（随网关生命周期存在，不随界面重建）。 */
    val terminalBackend: LinuxTerminalBackend = HostLinuxTerminalBackend(this)

    /** 刷新状态：安装账本 → 插件索引缓存 → 绑定并读取首帧快照 → 归约发布。 */
    suspend fun refresh(): LinuxRuntimeStatus = refreshLock.withLock {
        val installed = installedVersions()[PluginBroker.LINUX_BASE_PLUGIN_ID]
        if (installed == null) {
            client.unbind()
            cachedIndex = null
            return publish(LinuxRuntimeStatusReducer.reduce(null, null))
        }
        if (cachedIndex == null) {
            cachedIndex = withContext(Dispatchers.IO) { indexLoader() }
        }
        var snapshot: LinuxRuntimeSnapshot? = null
        var failure: String? = null
        withContext(Dispatchers.IO) {
            when (val state = client.bind()) {
                is LinuxRuntimeClient.State.Failed -> failure = state.humanReason
                is LinuxRuntimeClient.State.Bound -> snapshot = readSnapshot(state.runtime)
            }
        }
        publish(LinuxRuntimeStatusReducer.reduce(installed, snapshot, failure, hostApiVersion))
    }

    sealed interface LinuxSessionOutcome {
        data class Opened(val handle: LinuxSessionHandle) : LinuxSessionOutcome
        data class Rejected(val code: String, val humanReason: String, val remedy: LinuxRuntimeRemedy) : LinuxSessionOutcome
    }

    sealed interface ConsumerOpen {
        data class Opened(val sessionId: String, val sessionBinder: IBinder, val grant: SessionGrantData) : ConsumerOpen
        data class Rejected(val code: String, val humanReason: String) : ConsumerOpen
    }

    /** 消费方续签 grant 的结果。 */
    sealed interface ConsumerRefresh {
        data class Renewed(val grant: SessionGrantData) : ConsumerRefresh

        /** 会话未登记、已关闭，或不属于当前调用方。 */
        object Unknown : ConsumerRefresh

        /** 续签被授权点拒绝（归墟吊销 / 窗口到期）：会话已由主壳收尾，原因原样带给消费方。 */
        data class Denied(val code: String, val humanReason: String) : ConsumerRefresh
    }

    /**
     * 内部通道：主壳自身功能建立会话（requesterId 形如 `internal:terminal`）。
     * 运行环境未就绪时不发起绑定，直接带原因与引导动作拒绝。
     */
    suspend fun openInternalSession(
        requesterId: String,
        spec: SessionSpecData? = null,
    ): LinuxSessionOutcome {
        val status = refresh()
        if (!status.isReady) {
            return LinuxSessionOutcome.Rejected(CODE_RUNTIME_UNAVAILABLE, status.reason, status.remedy)
        }
        val index = cachedIndex
            ?: return LinuxSessionOutcome.Rejected(
                CODE_RUNTIME_UNAVAILABLE,
                "插件索引尚未加载，请联网后在插件中心刷新后重试",
                LinuxRuntimeRemedy.RETRY,
            )
        val sessionId = UUID.randomUUID().toString()
        val request = PluginBroker.Request(
            requesterId = requesterId,
            capability = PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
            callerPackage = hostPackage,
            callerSignerSha256 = hostSignerSha256,
        )
        val outcome = withContext(Dispatchers.IO) {
            when (val binding = broker.getInternalSession(request, index, installedVersions(), sessionId)) {
                is PluginBroker.Binding.Denied -> {
                    LinuxSessionOutcome.Rejected(binding.code, binding.humanReason, LinuxRuntimeRemedy.RETRY)
                }
                is PluginBroker.Binding.Authorized -> {
                    // ADR-020 D-4：broker 已经经授权点签发了首个令牌；账本只登记会话并沿用
                    // 它（钉住授权模式与取权身份，续签沿用同一口径），不在这里再取权、再签发。
                    registry.registerWith(
                        sessionId,
                        LinuxSessionRegistry.Driver(
                            callerPackage = hostPackage,
                            callerSignerSha256 = hostSignerSha256,
                            owner = LinuxSessionRegistry.Owner.HOST_INTERNAL,
                            requesterId = requesterId,
                            authMode = binding.authMode,
                            callerUid = hostUid,
                        ),
                        binding.grant,
                    )
                    openOnPlugin(sessionId, spec ?: defaultSessionSpec("host-$requesterId"))
                }
            }
        }
        if (outcome is LinuxSessionOutcome.Rejected) refresh()
        return outcome
    }

    /**
     * 消费方通道：其它插件建立会话。调用方身份（包名 + 签名）由 Broker 服务从 Binder uid 反查，
     * 再经 CapabilityBinder 校验：能力已注册、调用方在白名单、签名命中发布者指纹、
     * 索引条目声明了依赖 linux-runtime-v1、依赖解析通过；任何一步失败都拒绝。
     *
     * @param callerUid Binder 调用方 uid（ADR-020 D-4：宿主授权模式取权必填；旧授权点模式不使用）
     */
    fun openConsumerSession(
        callerPackage: String,
        callerSignerSha256: String?,
        spec: SessionSpecData,
        callerUid: Int? = null,
    ): ConsumerOpen {
        val index = cachedIndex
            ?: return ConsumerOpen.Rejected(CODE_RUNTIME_UNAVAILABLE, "插件索引尚未加载，请先打开主壳插件中心刷新后重试")
        val sessionId = UUID.randomUUID().toString()
        val binding = capabilityBinder.getCapability(
            CapabilityBinder.CallerIdentity(callerPackage, callerSignerSha256),
            PluginContract.CAPABILITY_LINUX_RUNTIME_V1,
            index,
            installedVersions(),
            sessionId,
            callerUid = callerUid,
        )
        return when (binding) {
            is CapabilityBinder.Binding.Denied -> ConsumerOpen.Rejected(binding.code, binding.humanReason)
            is CapabilityBinder.Binding.Authorized -> {
                // ADR-020 D-4：同内部通道 —— 沿用能力绑定器已签发的首个令牌，
                // 授权模式跟随底座提供方，取权身份是消费方自己。
                registry.registerWith(
                    sessionId,
                    LinuxSessionRegistry.Driver(
                        callerPackage = callerPackage,
                        callerSignerSha256 = callerSignerSha256.orEmpty(),
                        owner = LinuxSessionRegistry.Owner.CONSUMER_PLUGIN,
                        authMode = binding.authMode,
                        callerUid = callerUid,
                    ),
                    binding.grant,
                )
                when (val outcome = openOnPlugin(sessionId, spec)) {
                    is LinuxSessionOutcome.Rejected -> ConsumerOpen.Rejected(outcome.code, outcome.humanReason)
                    is LinuxSessionOutcome.Opened -> ConsumerOpen.Opened(
                        sessionId,
                        outcome.handle.session.asBinder(),
                        binding.grant.toContract(),
                    )
                }
            }
        }
    }

    /** 消费方为同一会话续签 grant：只有该会话的 driver 才能领取。 */
    fun refreshConsumerGrant(callerPackage: String, sessionId: String): ConsumerRefresh {
        if (!owns(callerPackage, sessionId)) return ConsumerRefresh.Unknown
        return when (val lookup = registry.grantFor(sessionId)) {
            is LinuxSessionRegistry.Lookup.Granted -> ConsumerRefresh.Renewed(lookup.grant.toContract())
            is LinuxSessionRegistry.Lookup.Rejected -> {
                // 续签被授权点拒绝（归墟吊销 / 窗口到期）：会话已不可用，按统一口径收尾 ——
                // 通知插件关闭、摘除死亡回调、收缩账本，不留「driver 还在、令牌拿不到」的半开会话。
                // 授权点给出的错误码与人话原因原样带回，由中介服务转告消费方。
                closeSession(sessionId, "consumer:grant-denied", renewIfExpired = false)
                ConsumerRefresh.Denied(lookup.code, lookup.humanReason)
            }
        }
    }

    fun closeByConsumer(callerPackage: String, sessionId: String) {
        if (!owns(callerPackage, sessionId)) return
        closeSession(sessionId, "consumer:closed")
    }

    /** 消费方登记回调 Binder：消费方进程死亡时由主壳回收其会话。 */
    fun linkConsumerCallback(callerPackage: String, sessionId: String, callback: IBinder) {
        if (!owns(callerPackage, sessionId)) return
        val death = IBinder.DeathRecipient { closeSession(sessionId, "consumer:died") }
        runCatching { callback.linkToDeath(death, 0) }
    }

    /**
     * 包名是否已登记为 Linux 能力消费方：静态表（旧插件兜底）或信任锚的动态登记
     * （索引中声明 depends 的消费方，新消费方无需主壳发版即可入册）。
     * 只作中介服务的前置门；真正的放行仍在 [CapabilityBinder.getCapability]（四重校验）。
     */
    fun isRegisteredConsumer(packageName: String): Boolean =
        LinuxPluginPackages.CONSUMER_PACKAGES.containsKey(packageName) || capabilityBinder.isRegisteredConsumer(packageName)

    /** 由 Binder 调用方 uid 反查「包名 + 签名」；共享 uid 或读不到签名时返回 null（fail-closed）。 */
    @Suppress("DEPRECATION")
    fun identifyCaller(uid: Int): Pair<String, String>? {
        val packages = runCatching { context.packageManager.getPackagesForUid(uid)?.toList().orEmpty() }
            .getOrDefault(emptyList())
        if (packages.size != 1) return null
        val pkg = packages.single()
        val signer = runCatching {
            context.packageManager
                .getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES)
                .currentSignerSha256()
        }.getOrNull() ?: return null
        return pkg to signer
    }

    /** 消费方握手引导用的首帧快照（未安装 / 未就绪时为 null，由调用方转为类型化错误）。 */
    fun runtimeInfoForConsumer(): RuntimeInfoData? = when (val state = client.bind()) {
        is LinuxRuntimeClient.State.Failed -> null
        is LinuxRuntimeClient.State.Bound -> when (val call = linuxCall { state.runtime.getRuntimeInfo() }) {
            is LinuxCall.Err -> null
            is LinuxCall.Ok -> call.value
        }
    }

    /** 主壳启动时预热：加载索引并读取一次状态，后续会话请求无需等待网络。 */
    fun warmUp(scope: CoroutineScope) {
        scope.launch { refresh() }
    }

    /** 主壳退出：注销全部 grant、断开与插件的绑定。 */
    fun shutdown() {
        registry.releaseAll()
        sessions.clear()
        sessionDeaths.clear()
        client.unbind()
    }

    private fun owns(callerPackage: String, sessionId: String): Boolean {
        val driver = registry.driverOf(sessionId) ?: return false
        return driver.owner == LinuxSessionRegistry.Owner.CONSUMER_PLUGIN && driver.callerPackage == callerPackage
    }

    private fun publish(status: LinuxRuntimeStatus): LinuxRuntimeStatus {
        statusFlow.value = status
        return status
    }

    private fun readSnapshot(runtime: ILinuxRuntime): LinuxRuntimeSnapshot? = runCatching {
        val info = runtime.getRuntimeInfo() ?: return null
        LinuxRuntimeSnapshot(
            pluginVersion = info.pluginVersion,
            hostApi = info.hostApi,
            domains = info.domains.map { it.id },
            assetsReady = info.assetsReady,
            shizukuState = info.shizukuState,
            probeSummary = info.probeSummary,
            engineVersions = info.engineVersions,
        )
    }.getOrNull()

    private fun openOnPlugin(sessionId: String, spec: SessionSpecData): LinuxSessionOutcome {
        val runtime = when (val state = client.bind()) {
            is LinuxRuntimeClient.State.Failed -> {
                registry.release(sessionId)
                return LinuxSessionOutcome.Rejected(CODE_RUNTIME_UNAVAILABLE, state.humanReason, LinuxRuntimeRemedy.RETRY)
            }
            is LinuxRuntimeClient.State.Bound -> state.runtime
        }
        val grant = when (val lookup = registry.grantFor(sessionId)) {
            is LinuxSessionRegistry.Lookup.Rejected -> {
                // 续签被授权点拒绝（归墟吊销 / 窗口到期）：会话已不可用，账本同步收缩，
                // 不留「driver 还在、令牌拿不到」的半开会话。
                registry.release(sessionId)
                return LinuxSessionOutcome.Rejected(lookup.code, lookup.humanReason, LinuxRuntimeRemedy.REOPEN_SESSION)
            }
            is LinuxSessionRegistry.Lookup.Granted -> lookup.grant
        }
        val sessionBinder: IBinder = when (val call = linuxCall { runtime.openSession(spec, grant.toContract()) }) {
            is LinuxCall.Err -> {
                registry.release(sessionId)
                return LinuxSessionOutcome.Rejected(call.error.code, call.error.humanHint, call.error.remedy)
            }
            is LinuxCall.Ok -> {
                val raw = call.value?.asBinder()
                if (raw == null || !raw.isBinderAlive) {
                    registry.release(sessionId)
                    return LinuxSessionOutcome.Rejected(
                        CODE_RUNTIME_UNAVAILABLE,
                        "Linux 运行环境拒绝了会话请求",
                        LinuxRuntimeRemedy.RETRY,
                    )
                }
                raw
            }
        }
        val session = ILinuxSession.Stub.asInterface(sessionBinder)
        val death = IBinder.DeathRecipient { onSessionDied(sessionId) }
        runCatching { sessionBinder.linkToDeath(death, 0) }
        sessions[sessionId] = session
        sessionDeaths[sessionId] = death
        return LinuxSessionOutcome.Opened(LinuxSessionHandle(sessionId, session, registry))
    }

    /**
     * @param renewIfExpired 账本里的令牌已过期时，是否为收尾再续签一次。授权点已经拒绝续签的
     *        路径传 false —— 不再重复取权，也不为一个要关闭的会话签发新令牌。
     */
    private fun closeSession(sessionId: String, reason: String, renewIfExpired: Boolean = true) {
        val session = sessions.remove(sessionId)
        sessionDeaths.remove(sessionId)?.let { death ->
            runCatching { session?.asBinder()?.unlinkToDeath(death, 0) }
        }
        // 收尾要用的令牌：先用账本里尚未过期的那份（不为「关闭」这个动作再取权、再签发，
        // 授权点拒绝续签时也能把插件侧会话关掉）；它已过期才按常规续签 ——
        // 关闭通知不能因为「手头没有可用令牌」而送不到插件。
        val grant = (
            registry.cachedGrant(sessionId)
                ?: if (renewIfExpired) {
                    (registry.grantFor(sessionId) as? LinuxSessionRegistry.Lookup.Granted)?.grant
                } else {
                    null
                }
            )?.toContract()
        if (session != null && grant != null) runCatching { session.close(reason, grant) }
        registry.release(sessionId)
    }

    private fun onSessionDied(sessionId: String) {
        sessions.remove(sessionId)
        sessionDeaths.remove(sessionId)
        registry.release(sessionId)
    }

    private fun onRuntimeDied() {
        sessions.clear()
        sessionDeaths.clear()
        registry.releaseAll()
        statusFlow.value = LinuxRuntimeStatusReducer.reduce(
            installedVersions()[PluginBroker.LINUX_BASE_PLUGIN_ID],
            null,
            "Linux 运行环境连接已断开",
            hostApiVersion,
        )
    }

    companion object {
        const val ACTION_LINUX_RUNTIME_BROKER: String = "com.abyss.tools.plugin.action.LINUX_RUNTIME_BROKER"
        const val REQUESTER_TERMINAL: String = "internal:terminal"
        const val CODE_RUNTIME_UNAVAILABLE: String = "E_RUNTIME_UNAVAILABLE"

        /** 未拿到首帧快照时的执行域兜底值；拿到快照后以快照里的 PRoot 域 id 为准。 */
        const val DEFAULT_DOMAIN: String = "PROOT_USERLAND"
        private val WANTED_FEATURES = listOf("EXEC", "PTY", "FILE_IO")

        fun defaultSessionSpec(clientTag: String, info: RuntimeInfoData? = null): SessionSpecData {
            val domain = info?.domains?.firstOrNull { it.id.contains("PROOT", ignoreCase = true) }
                ?: info?.domains?.firstOrNull()
            val features = domain?.features?.filter { it in WANTED_FEATURES }.orEmpty().ifEmpty { WANTED_FEATURES }
            val tag = clientTag
                .map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '-' }
                .joinToString("")
                .take(64)
            return SessionSpecData(
                preferredDomain = domain?.id ?: DEFAULT_DOMAIN,
                allowDomainFallback = true,
                rootfsId = null,
                imageId = null,
                workspaceSizeMb = 512,
                env = emptyMap(),
                mounts = emptyList(),
                maxCpuPercent = 80,
                maxMemoryMb = 2048,
                execTimeoutSec = 1800,
                maxOutputBytes = 1_048_576L,
                maxConcurrentExec = 1,
                requestedFeatures = features,
                clientTag = tag,
            )
        }
    }
}
