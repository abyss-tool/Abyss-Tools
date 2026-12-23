package com.abyss.tools.feature.lantransfer

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.OpenableColumns
import com.abyss.tools.core.common.UiState
import com.abyss.tools.feature.lantransfer.core.LsClient
import com.abyss.tools.feature.lantransfer.core.LsDeviceType
import com.abyss.tools.feature.lantransfer.core.LsFileDto
import com.abyss.tools.feature.lantransfer.core.LsIdentity
import com.abyss.tools.feature.lantransfer.core.LsIdentityStore
import com.abyss.tools.feature.lantransfer.core.LsInbox
import com.abyss.tools.feature.lantransfer.core.LsIncomingRequest
import com.abyss.tools.feature.lantransfer.core.LsIpv4
import com.abyss.tools.feature.lantransfer.core.LsLocalAddress
import com.abyss.tools.feature.lantransfer.core.LsLocalNetwork
import com.abyss.tools.feature.lantransfer.core.LsMulticastDiscovery
import com.abyss.tools.feature.lantransfer.core.LsMulticastMessage
import com.abyss.tools.feature.lantransfer.core.LsNames
import com.abyss.tools.feature.lantransfer.core.LsPeer
import com.abyss.tools.feature.lantransfer.core.LsPeerSource
import com.abyss.tools.feature.lantransfer.core.LsProtocol
import com.abyss.tools.feature.lantransfer.core.LsProtocolException
import com.abyss.tools.feature.lantransfer.core.LsRegisterRequest
import com.abyss.tools.feature.lantransfer.core.LsServer
import com.abyss.tools.feature.lantransfer.core.LsTls
import com.abyss.tools.feature.lantransfer.core.toPeer
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 用户经 SAF 选中的文件（Android 层模型，含 content Uri）。 */
data class LanPickedFile(
    val uri: Uri,
    val name: String,
    val size: Long,
    val mime: String,
) {
    fun open(resolver: ContentResolver): InputStream =
        resolver.openInputStream(uri) ?: throw IOException("无法读取文件：$name")
}

/** 本机服务状态：已停止 / 启动中 / 运行（局域网地址 + 端口）/ 启动失败（人话原因）。 */
sealed interface LanServerStatus {
    data object Stopped : LanServerStatus

    data object Starting : LanServerStatus

    data class Running(val host: String, val port: Int) : LanServerStatus {
        val url: String get() = "https://$host:$port"
    }

    data class Failed(val message: String) : LanServerStatus
}

/** 正在等待确认的上传请求。 */
data class LanIncomingView(
    val sessionId: String,
    val sender: LsPeer,
    val files: List<LsIncomingRequest.Entry>,
    val totalBytes: Long,
    val receivedAt: Long,
)

/** 接收进度（当前文件 + 整单计数）。 */
data class LanTransferView(
    val sessionId: String,
    val fileName: String,
    val receivedBytes: Long,
    val totalBytes: Long,
    val finishedFiles: Int,
    val totalFiles: Int,
)

/** 发送流程状态。 */
sealed interface LanSendView {
    data object Idle : LanSendView

    data object Preparing : LanSendView

    data class Uploading(val fileName: String, val sent: Long, val total: Long, val fileIndex: Int, val fileCount: Int) : LanSendView

    data class Done(val sent: Int, val skipped: Int) : LanSendView

    data class Failed(val message: String) : LanSendView

    val busy: Boolean get() = this is Preparing || this is Uploading
}

data class LanTransferState(
    val alias: String = "",
    val server: LanServerStatus = LanServerStatus.Stopped,
    val fingerprint: String = "",
    /** 非致命告警（人话）：多播不可用 / 身份重建 / 对方取消传输等。 */
    val warnings: List<String> = emptyList(),
    val peers: UiState<List<LsPeer>> = UiState.Loading,
    val scanning: Boolean = false,
    /** 子网过大时只探测了邻近主机（如实告知）。 */
    val scanLimited: Boolean = false,
    val incoming: LanIncomingView? = null,
    val transfer: LanTransferView? = null,
    val received: List<File> = emptyList(),
    val send: LanSendView = LanSendView.Idle,
    /** 正在经分享链接对外提供的文件（空 = 分享关闭）。 */
    val shared: List<LanPickedFile> = emptyList(),
)

/**
 * 局域网互传仓储（进程级单例，`ARC-003` 手动 DI：feature 模块不反向依赖 :app）。
 *
 * 生命周期纪律：[start] 只在页面可见（ON_START）时被调用，[stop] 在页面不可见
 * （ON_STOP）与页面销毁时被调用 —— 退后台 / 离开页面即停服务、释放多播锁、
 * 撤下待确认请求、中止发送；不使用前台服务。
 *
 * 线程纪律：服务端回调来自服务端线程，统一经 [MutableStateFlow.update] 原子
 * 合并；发送 / 扫描跑在 IO 协程。
 */
class LanTransferRepository private constructor(context: Context) : Closeable {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val identityStore = LsIdentityStore(File(appContext.filesDir, LsIdentityStore.DIR_NAME))
    private val inboxDir: File = (appContext.getExternalFilesDir(null) ?: appContext.filesDir)
        .resolve(INBOX_DIR)
    private val inbox = LsInbox(inboxDir)

    /** 本机身份（服务启动后才有）。 */
    @Volatile
    private var identity: LsIdentity? = null

    /**
     * 生命周期锁：[started] 与 server / multicast 两个字段的读写都在锁内。
     * 启动过程要经过多次 IO 挂起，期间页面可能已经离开 —— 启动线程建好的
     * 服务必须经 [publishServer] 上架，上架时页面已不可见就当场收掉，
     * 绝不留下「页面已经走了却还在监听」的端口。
     */
    private val lifecycleLock = Any()

    private var started = false
    private var server: LsServer? = null
    private var multicast: LsMulticastDiscovery? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var scanJob: Job? = null
    private var announceJob: Job? = null

    @Volatile
    private var pending: LsIncomingRequest? = null

    @Volatile
    private var sendCancelRequested = false

    /** 当前发送会话 id（取消时通知对端作废）。 */
    @Volatile
    private var activeSendSessionId: String? = null

    private val peers = ConcurrentHashMap<String, LsPeer>()
    private val warnings = Collections.synchronizedSet(LinkedHashSet<String>())

    private val _state = MutableStateFlow(
        LanTransferState(alias = prefs.getString(KEY_ALIAS, null) ?: defaultAlias(), received = listInbox()),
    )
    val state: StateFlow<LanTransferState> get() = _state

    private fun isRunning(): Boolean = synchronized(lifecycleLock) { started && server != null }

    /** 把刚起好的服务上架；返回 false = 页面已不可见，调用方须自行收掉它。 */
    private fun publishServer(created: LsServer): Boolean = synchronized(lifecycleLock) {
        if (!started) {
            false
        } else {
            server = created
            true
        }
    }

    /** 把刚起好的多播接收上架；返回 false = 页面已不可见。 */
    private fun publishDiscovery(created: LsMulticastDiscovery): Boolean = synchronized(lifecycleLock) {
        if (!started) {
            false
        } else {
            multicast = created
            true
        }
    }

    /** 页面可见：起服务（幂等；局域网地址变了先停再起）。 */
    fun start() {
        scope.launch {
            val local = withContext(Dispatchers.IO) { LsLocalNetwork.preferred() }
            val current = _state.value.server
            val sameNetwork = isRunning() && local != null &&
                current is LanServerStatus.Running && current.host == local.host
            if (sameNetwork) {
                rescan()
                return@launch
            }
            stop()
            synchronized(lifecycleLock) { started = true }
            _state.update { it.copy(server = LanServerStatus.Starting) }
            startInternal(local)
        }
    }

    private suspend fun startInternal(local: LsLocalAddress?) {
        if (local == null) {
            finishStart(LanServerStatus.Failed("未连接局域网：请先连接 Wi-Fi 或以太网"))
            return
        }
        val loaded = withContext(Dispatchers.IO) { identityStore.loadOrCreate() }
        if (!isActive()) return
        loaded.note?.let { addWarning(it) }
        val selfCheck = withContext(Dispatchers.IO) { LsTls.selfCheck(loaded.identity) }
        if (!isActive()) return
        if (selfCheck.isFailure) {
            // 最小可行自检没过就不起服务：宁可如实失败，也不起一个握不上手的端口。
            val reason = selfCheck.exceptionOrNull()?.message ?: "未知原因"
            finishStart(LanServerStatus.Failed("TLS 自检未通过：$reason"))
            return
        }
        identity = loaded.identity
        val created = LsServer(
            LsServer.Config(
                identity = loaded.identity,
                alias = _state.value.alias,
                deviceModel = Build.MODEL,
                deviceType = LsDeviceType.MOBILE.wire,
                inbox = inbox,
                listener = serverListener,
            ),
        )
        val port = try {
            withContext(Dispatchers.IO) { created.start(InetAddress.getByName(local.host)) }
        } catch (e: IOException) {
            finishStart(LanServerStatus.Failed(e.message ?: "无法启动服务"))
            return
        }
        if (!publishServer(created)) {
            withContext(Dispatchers.IO) { created.close() }
            return
        }
        applyShare()
        acquireMulticastLock()
        val discovery = LsMulticastDiscovery(selfInfo(port), multicastListener)
        val discoveryStarted = withContext(Dispatchers.IO) { discovery.start() }
        if (discoveryStarted.isFailure) {
            discovery.close()
            addWarning("多播不可用（${discoveryStarted.exceptionOrNull()?.message ?: "端口被占用"}），已退回逐 IP 探测")
        } else if (!publishDiscovery(discovery)) {
            discovery.close()
            return
        }
        val running = LanServerStatus.Running(local.host, port)
        // 运行态只在页面仍然可见时上架（与 stop() 写入「已停止」互斥）。
        synchronized(lifecycleLock) {
            if (started && server === created) {
                _state.update { it.copy(server = running, fingerprint = loaded.identity.fingerprint) }
            }
        }
        if (!isRunning()) return
        announce()
        scan()
    }

    /** 启动失败的结论：页面已经离开就不覆盖「已停止」。 */
    private fun finishStart(status: LanServerStatus) {
        synchronized(lifecycleLock) {
            if (started) _state.update { it.copy(server = status) }
        }
    }

    private fun isActive(): Boolean = synchronized(lifecycleLock) { started }

    /** 页面不可见 / 离开：停服务、释放多播锁、撤下待确认请求、中止发送。 */
    fun stop() {
        val (oldServer, oldDiscovery) = synchronized(lifecycleLock) {
            started = false
            val s = server
            val d = multicast
            server = null
            multicast = null
            s to d
        }
        scanJob?.cancel()
        announceJob?.cancel()
        cancelSend()
        oldDiscovery?.close()
        releaseMulticastLock()
        oldServer?.close()
        pending = null
        peers.clear()
        warnings.clear()
        _state.update {
            it.copy(
                server = LanServerStatus.Stopped,
                peers = UiState.Loading,
                scanning = false,
                scanLimited = false,
                incoming = null,
                transfer = null,
                warnings = emptyList(),
            )
        }
    }

    override fun close() {
        stop()
        scope.coroutineContext[Job]?.cancel()
    }

    // ── 别名 ────────────────────────────────────────────────────────────

    fun setAlias(raw: String) {
        val alias = raw.trim().take(LsProtocol.MAX_ALIAS_LENGTH).ifEmpty { defaultAlias() }
        prefs.edit().putString(KEY_ALIAS, alias).apply()
        _state.update { it.copy(alias = alias) }
    }

    private fun defaultAlias(): String = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"

    private fun selfInfo(port: Int = runningPort()): LsRegisterRequest {
        return LsRegisterRequest(
            alias = _state.value.alias,
            deviceModel = Build.MODEL,
            deviceType = LsDeviceType.MOBILE.wire,
            fingerprint = identity?.fingerprint ?: "",
            port = port,
            protocol = LsProtocol.PROTOCOL_HTTPS,
            download = _state.value.shared.isNotEmpty(),
        )
    }

    private fun runningPort(): Int =
        (_state.value.server as? LanServerStatus.Running)?.port ?: LsProtocol.DEFAULT_PORT

    private fun addWarning(message: String) {
        if (!warnings.add(message)) return
        _state.update { it.copy(warnings = warnings.toList()) }
    }

    // ── 多播锁 ──────────────────────────────────────────────────────────

    private fun acquireMulticastLock() {
        val lock = try {
            val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifi == null) {
                addWarning("设备没有 Wi-Fi 服务，已退回逐 IP 探测")
                null
            } else {
                wifi.createMulticastLock(MULTICAST_LOCK_TAG).apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (e: SecurityException) {
            addWarning("未获多播权限（${e.message}），已退回逐 IP 探测")
            null
        }
        multicastLock = lock
    }

    private fun releaseMulticastLock() {
        val lock = multicastLock ?: return
        multicastLock = null
        try {
            if (lock.isHeld) lock.release()
        } catch (e: RuntimeException) {
            // 锁可能已随系统 Wi-Fi 关闭而失效：停服务不因此中断，原因记入告警。
            addWarning("多播锁释放失败：${e.message}")
        }
    }

    // ── 发现 ────────────────────────────────────────────────────────────

    private val multicastListener = object : LsMulticastDiscovery.Listener {
        override fun onAnnouncement(sourceHost: String, message: LsMulticastMessage) {
            val peer = message.toPeer(sourceHost, LsPeerSource.MULTICAST) ?: return
            rememberPeer(peer)
            // 协议约定：收到通告后向对方 POST /register（对端由此发现本机）。
            registerBack(peer)
        }

        override fun onDiagnostic(message: String) {
            addWarning(message)
        }
    }

    private val serverListener = object : LsServer.Listener {
        override fun onPeerSeen(peer: LsPeer) {
            rememberPeer(peer)
        }

        override fun onIncoming(request: LsIncomingRequest) {
            pending = request
            _state.update {
                it.copy(
                    incoming = LanIncomingView(
                        sessionId = request.sessionId,
                        sender = request.sender,
                        files = request.files,
                        totalBytes = request.totalBytes,
                        receivedAt = request.receivedAt,
                    ),
                )
            }
        }

        override fun onProgress(sessionId: String, fileId: String, fileName: String, received: Long, total: Long) {
            _state.update { state ->
                val current = state.transfer?.takeIf { it.sessionId == sessionId }
                state.copy(
                    transfer = LanTransferView(
                        sessionId = sessionId,
                        fileName = fileName,
                        receivedBytes = received,
                        totalBytes = total,
                        finishedFiles = current?.finishedFiles ?: 0,
                        totalFiles = current?.totalFiles ?: 1,
                    ),
                )
            }
        }

        override fun onFileFinished(sessionId: String, fileId: String, fileName: String, file: File?, error: String?) {
            _state.update { state ->
                val current = state.transfer?.takeIf { it.sessionId == sessionId }
                state.copy(
                    received = listInbox(),
                    transfer = if (file != null && current != null) current.copy(finishedFiles = current.finishedFiles + 1) else current,
                    warnings = if (error != null) state.warnings + "$fileName 接收失败：$error" else state.warnings,
                )
            }
        }

        override fun onSessionEnd(sessionId: String, cancelled: Boolean) {
            if (pending?.sessionId == sessionId) pending = null
            if (cancelled) addWarning("对方取消了传输")
            _state.update { state ->
                state.copy(
                    incoming = state.incoming?.takeUnless { it.sessionId == sessionId },
                    transfer = state.transfer?.takeUnless { it.sessionId == sessionId },
                )
            }
        }

        override fun onDiagnostic(message: String) {
            addWarning(message)
        }
    }

    private fun rememberPeer(peer: LsPeer) {
        peers[peer.key] = peer
        publishPeers()
    }

    private fun publishPeers() {
        val sorted = peers.values.sortedWith(compareBy({ it.alias.lowercase(Locale.US) }, { it.key }))
        _state.update { it.copy(peers = UiState.Data(sorted)) }
    }

    private fun registerBack(peer: LsPeer) {
        scope.launch(Dispatchers.IO) {
            runCatching { LsClient(selfInfo(), PROBE_CONNECT_TIMEOUT_MS, PROBE_READ_TIMEOUT_MS).register(peer) }
                .onSuccess { result -> rememberPeer(result.peer) }
                .onFailure { e -> addWarning("回应 ${peer.alias} 的通告失败：${e.message ?: e.javaClass.simpleName}") }
        }
    }

    private fun announce() {
        announceJob?.cancel()
        announceJob = scope.launch {
            for (delayMs in LsMulticastDiscovery.ANNOUNCE_DELAYS_MS) {
                delay(delayMs)
                multicast?.announce()
            }
        }
    }

    /** 重新发现：多播通告 + 逐 IP 探测兜底。 */
    fun rescan() {
        if (!isRunning()) return
        announce()
        scan()
    }

    private fun scan() {
        if (scanJob?.isActive == true) return
        val local = LsLocalNetwork.preferred()
        if (local == null) {
            _state.update { it.copy(peers = UiState.Error("未连接局域网：请先连接 Wi-Fi 或以太网")) }
            return
        }
        _state.update { it.copy(scanning = true, peers = if (it.peers is UiState.Data) it.peers else UiState.Loading) }
        scanJob = scope.launch {
            val own = LsLocalNetwork.localIpv4().map { it.address }.toSet()
            val candidates = local.subnet.candidates(SCAN_LIMIT, own)
            val subnetHosts = (2L shl (32 - local.prefix)) - 2L
            val limited = subnetHosts - own.size > candidates.size
            val failure = runCatching {
                coroutineScope {
                    candidates.chunked(SCAN_PARALLELISM).forEach { chunk ->
                        chunk.map { host -> async(Dispatchers.IO) { probe(LsIpv4.format(host)) } }
                            .awaitAll()
                            .filterNotNull()
                            .forEach { rememberPeer(it) }
                    }
                }
            }.exceptionOrNull()
            if (failure is CancellationException) throw failure
            _state.update { it.copy(scanning = false, scanLimited = limited) }
            failure?.let { addWarning("逐 IP 探测中断：${it.message ?: it.javaClass.simpleName}") }
        }
    }

    private fun probe(host: String): LsPeer? {
        val client = LsClient(selfInfo(), PROBE_CONNECT_TIMEOUT_MS, PROBE_READ_TIMEOUT_MS)
        val target = LsPeer(
            host = host,
            port = LsProtocol.DEFAULT_PORT,
            tls = true,
            alias = "",
            fingerprint = null,
            source = LsPeerSource.SCAN,
        )
        return runCatching { client.register(target).peer }.getOrNull()
    }

    // ── 接收：确认 / 拒绝 ───────────────────────────────────────────────

    /** 接收指定文件（之后的文件体才会落盘）；请求已结束则不做任何事。 */
    fun accept(sessionId: String, fileIds: Set<String>) {
        val request = pending ?: return
        if (request.sessionId != sessionId) return
        if (!request.accept(fileIds)) return
        pending = null
        _state.update { state ->
            state.copy(
                incoming = null,
                transfer = LanTransferView(sessionId, "", 0L, 0L, 0, fileIds.intersect(request.acceptableIds).size),
            )
        }
    }

    fun reject(sessionId: String) {
        val request = pending ?: return
        if (request.sessionId != sessionId) return
        request.reject()
    }

    // ── 文件选择与分享 ──────────────────────────────────────────────────

    /** SAF 多选结果 → 可发送文件；读不出名字 / 大小或名字不合规的文件剔除并返回原因。 */
    fun resolvePicked(uris: List<Uri>): Pair<List<LanPickedFile>, List<String>> {
        val resolver = appContext.contentResolver
        val ok = ArrayList<LanPickedFile>()
        val rejected = ArrayList<String>()
        for (uri in uris) {
            val name = queryDisplayName(resolver, uri) ?: uri.lastPathSegment ?: "file"
            val size = querySize(resolver, uri)
            when {
                size == null || size < 0 -> rejected.add("$name：读不到文件大小")
                size > LsProtocol.MAX_FILE_BYTES -> rejected.add("$name：超过单文件 2GB 上限")
                else -> when (val safe = LsNames.sanitize(name)) {
                    is LsNames.Sanitized.Rejected -> rejected.add("$name：${safe.reason}")
                    is LsNames.Sanitized.Ok -> ok.add(
                        LanPickedFile(uri, safe.value, size, resolver.getType(uri) ?: "application/octet-stream"),
                    )
                }
            }
        }
        return ok to rejected
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun querySize(resolver: ContentResolver, uri: Uri): Long? {
        val fromColumn = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
            }
        }.getOrNull()
        if (fromColumn != null) return fromColumn
        return runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()
    }

    /** 开启 / 更新分享（空列表即关闭）。 */
    fun share(files: List<LanPickedFile>) {
        _state.update { it.copy(shared = files) }
        applyShare()
    }

    fun stopSharing() = share(emptyList())

    private fun applyShare() {
        val current = server ?: return
        val files = _state.value.shared
        if (files.isEmpty()) {
            current.share.clear()
            return
        }
        val resolver = appContext.contentResolver
        current.share.set(
            files.mapIndexed { index, file ->
                LsServer.SharedFile(
                    id = "share-$index",
                    fileName = file.name,
                    size = file.size,
                    fileType = file.mime,
                ) { file.open(resolver) }
            },
        )
    }

    // ── 发送 ────────────────────────────────────────────────────────────

    /** 把选中的文件推送给目标设备（上传 API）。 */
    fun send(target: LsPeer, files: List<LanPickedFile>) {
        if (files.isEmpty() || _state.value.send.busy) return
        sendCancelRequested = false
        activeSendSessionId = null
        _state.update { it.copy(send = LanSendView.Preparing) }
        val resolver = appContext.contentResolver
        scope.launch(Dispatchers.IO) {
            val client = LsClient(selfInfo())
            val dtos = files.mapIndexed { index, file ->
                LsFileDto(id = "f$index", fileName = file.name, size = file.size, fileType = file.mime)
            }
            val outcome = runCatching {
                when (val prepared = client.prepareUpload(target, dtos)) {
                    LsClient.PrepareResult.NothingToTransfer -> LanSendView.Done(sent = 0, skipped = files.size)
                    is LsClient.PrepareResult.Accepted -> {
                        activeSendSessionId = prepared.sessionId
                        var sent = 0
                        var skipped = 0
                        files.forEachIndexed { index, file ->
                            val token = prepared.tokens[dtos[index].id]
                            if (token == null) {
                                // 对端没有给这个文件发令牌 = 它拒收了（名字不合规 / 超限 / 用户只收了一部分）。
                                skipped++
                                return@forEachIndexed
                            }
                            _state.update {
                                it.copy(send = LanSendView.Uploading(file.name, 0L, file.size, index, files.size))
                            }
                            client.upload(target, prepared.sessionId, dtos[index].id, token, file.size, { file.open(resolver) }) { sentBytes, _ ->
                                if (sendCancelRequested) throw IOException("发送已取消")
                                _state.update { current ->
                                    val uploading = current.send as? LanSendView.Uploading ?: return@update current
                                    current.copy(send = uploading.copy(sent = sentBytes))
                                }
                            }
                            sent++
                        }
                        LanSendView.Done(sent, skipped)
                    }
                }
            }.fold(
                onSuccess = { it },
                onFailure = { e ->
                    if (sendCancelRequested || e is CancellationException) LanSendView.Failed("已取消") else LanSendView.Failed(describeSendError(e))
                },
            )
            if (sendCancelRequested) {
                // 尽力通知对端作废会话；通知失败不影响本地结论，只记一条告警。
                val sessionId = activeSendSessionId
                if (sessionId != null) {
                    runCatching { client.cancel(target, sessionId) }
                        .onFailure { addWarning("取消通知未能送达：${it.message ?: it.javaClass.simpleName}") }
                }
            }
            activeSendSessionId = null
            _state.update { it.copy(send = outcome) }
        }
    }

    private fun describeSendError(e: Throwable): String = when {
        e is LsClient.HttpError -> e.message ?: "发送失败"
        e is LsClient.UnencryptedPeerException -> e.message ?: "对方未启用加密"
        e is LsProtocolException -> e.message ?: "发送失败"
        e is IOException -> "发送中断：${e.message ?: e.javaClass.simpleName}"
        else -> "发送失败：${e.javaClass.simpleName}: ${e.message ?: ""}"
    }

    /** 用户取消发送：置标志位（上传循环在每个进度回调处自检），随后通知对端作废会话。 */
    fun cancelSend() {
        if (!_state.value.send.busy) return
        sendCancelRequested = true
    }

    private fun listInbox(): List<File> =
        inboxDir.listFiles { file -> file.isFile && !file.name.startsWith(".abyss-") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    companion object {
        private const val PREFS = "lantransfer"
        private const val KEY_ALIAS = "alias"
        private const val INBOX_DIR = "lantransfer"
        private const val MULTICAST_LOCK_TAG = "abyss-lantransfer"

        /** 逐 IP 探测上限（/24 子网全量 253 台）。 */
        const val SCAN_LIMIT = 254
        private const val SCAN_PARALLELISM = 32
        private const val PROBE_CONNECT_TIMEOUT_MS = 1200
        private const val PROBE_READ_TIMEOUT_MS = 2000

        @Volatile
        private var instance: LanTransferRepository? = null

        fun get(context: Context): LanTransferRepository = instance ?: synchronized(this) {
            instance ?: LanTransferRepository(context).also { instance = it }
        }
    }
}
