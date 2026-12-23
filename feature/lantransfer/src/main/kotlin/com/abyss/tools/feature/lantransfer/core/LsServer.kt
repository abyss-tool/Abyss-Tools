package com.abyss.tools.feature.lantransfer.core

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLServerSocket

/**
 * 一次到达的上传请求（prepare-upload），等待接收方确认。
 *
 * 页面只持有这个对象：点「接受」调 [accept]，点「拒绝」调 [reject]；
 * 对端取消 / 超时 / 服务停止时 [isDecided] 变为 true 而页面并未操作过，
 * 页面据此撤下请求卡。
 */
class LsIncomingRequest(
    val sessionId: String,
    val sender: LsPeer,
    val files: List<Entry>,
    private val decision: CompletableFuture<Decision>,
    val receivedAt: Long = System.currentTimeMillis(),
) {
    /** 单个文件：[acceptable] 为 false 表示元数据不合规（名字 / 大小 / 校验和），不能被接收。 */
    data class Entry(val dto: LsFileDto, val acceptable: Boolean, val reason: String?)

    sealed interface Decision {
        data class Accept(val fileIds: Set<String>) : Decision
        data object Decline : Decision
    }

    val totalBytes: Long get() = files.sumOf { it.dto.size }
    val acceptableIds: Set<String> get() = files.filter { it.acceptable }.map { it.dto.id }.toSet()

    val isDecided: Boolean get() = decision.isDone

    /** 接收指定文件（自动剔除不合规的 id）；返回 false 表示请求已结束（对端取消 / 超时）。 */
    fun accept(fileIds: Set<String>): Boolean =
        decision.complete(Decision.Accept(fileIds.intersect(acceptableIds)))

    fun acceptAll(): Boolean = accept(acceptableIds)

    fun reject(): Boolean = decision.complete(Decision.Decline)
}

/**
 * LocalSend Protocol v2.2 服务端（HTTPS，纯 JVM）。
 *
 * 路由（与上游 `packages/core/src/http/server/v2.rs` 对齐的状态码与报文）：
 *  - `POST /api/localsend/v2/register`       → 200 本机信息（发现：对端自述 + 本机应答）
 *  - `GET  /api/localsend/v2/info`           → 200 本机信息
 *  - `POST /api/localsend/v2/prepare-upload` → 200 会话 + 令牌 / 204 无需传输 / 403 拒绝 / 409 正忙
 *  - `POST /api/localsend/v2/upload`         → 200 空体 / 400 长度不符 / 422 校验和不符
 *  - `POST /api/localsend/v2/cancel`         → 200 空体
 *  - `POST /api/localsend/v2/prepare-download` + `GET /api/localsend/v2/download`（分享链接）
 *  - `GET  /`                                → 极简下载页（浏览器打开分享地址用）
 *
 * 安全边界：只绑定调用方指定的局域网地址（不绑 0.0.0.0）；一次只允许一个
 * 上传会话（409）；令牌 + 会话 id + 对端地址三者同时匹配才接受文件体；
 * 接收方显式确认（[LsIncomingRequest.accept]）之前不写任何文件。
 */
class LsServer(private val config: Config) : Closeable {

    data class Config(
        val identity: LsIdentity,
        val alias: String,
        val deviceModel: String?,
        val deviceType: String = LsDeviceType.MOBILE.wire,
        val inbox: LsInbox,
        val listener: Listener,
        /** 等待接收方确认的上限；超时按拒绝处理（不让对端无限等）。 */
        val decisionTimeoutMs: Long = DEFAULT_DECISION_TIMEOUT_MS,
    )

    interface Listener {
        /** 收到其他设备的注册 / 通告（发现来源之一）。 */
        fun onPeerSeen(peer: LsPeer) {}

        /** 新的上传请求，等待用户确认（须立即返回，不阻塞连接线程）。 */
        fun onIncoming(request: LsIncomingRequest) {}

        fun onProgress(sessionId: String, fileId: String, fileName: String, received: Long, total: Long) {}

        fun onFileFinished(sessionId: String, fileId: String, fileName: String, file: File?, error: String?) {}

        /** 会话结束（全部文件终态，或被对端 / 本机取消）。 */
        fun onSessionEnd(sessionId: String, cancelled: Boolean) {}

        /** 非致命诊断（人话，页面上屏）。 */
        fun onDiagnostic(message: String) {}
    }

    /** 分享链接里的一个文件（下载 API 的数据源）。 */
    class SharedFile(
        val id: String,
        val fileName: String,
        val size: Long,
        val fileType: String,
        val open: () -> InputStream,
    )

    /** 分享集合：用户显式开启才有内容，关闭即空（空集合时下载 API 返回 403）。 */
    class ShareRegistry {
        private var files: List<SharedFile> = emptyList()

        @Synchronized
        fun set(files: List<SharedFile>) {
            this.files = files.toList()
        }

        @Synchronized
        fun clear() {
            files = emptyList()
        }

        @Synchronized
        fun snapshot(): List<SharedFile> = files

        @Synchronized
        fun get(id: String): SharedFile? = files.firstOrNull { it.id == id }

        val isActive: Boolean
            @Synchronized get() = files.isNotEmpty()
    }

    val share = ShareRegistry()

    private class SessionFile(val dto: LsFileDto, val token: String) {
        @Volatile var status: Status = Status.PENDING

        @Volatile var cancelled: Boolean = false

        enum class Status { PENDING, IN_PROGRESS, DONE, FAILED }
    }

    private sealed interface Slot {
        val sessionId: String
        val senderIp: String

        class Pending(
            override val sessionId: String,
            override val senderIp: String,
            val decision: CompletableFuture<LsIncomingRequest.Decision>,
        ) : Slot

        class Active(
            override val sessionId: String,
            override val senderIp: String,
            val files: Map<String, SessionFile>,
        ) : Slot
    }

    private class DownloadSession(val peerIp: String, val createdAt: Long)

    private val lock = Any()
    private val downloadLock = Any()
    private var slot: Slot? = null
    private val downloadSessions = LinkedHashMap<String, DownloadSession>()

    @Volatile
    private var serverSocket: SSLServerSocket? = null

    @Volatile
    private var closed = false

    private var executor: ExecutorService? = null

    /** 实际监听端口（[start] 之前为 -1）。 */
    val boundPort: Int get() = serverSocket?.localPort ?: -1

    val isRunning: Boolean get() = serverSocket?.isBound == true && !closed

    /**
     * 绑定并开始服务。端口从 [preferredPort] 起依次尝试（默认端口被别的
     * LocalSend 实例占用时顺延，实际端口随 register / 通告报文告知对端）。
     * 返回实际端口；全部失败抛 IOException（人话）。
     */
    fun start(bind: InetAddress, preferredPort: Int = LsProtocol.DEFAULT_PORT, portAttempts: Int = 10): Int {
        check(serverSocket == null) { "服务已在运行" }
        val context = LsTls.serverContext(config.identity)
        var lastError: IOException? = null
        for (attempt in 0 until portAttempts.coerceAtLeast(1)) {
            val port = preferredPort + attempt
            if (port > 65535) break
            try {
                val socket = LsTls.openServerSocket(context, port, BACKLOG, bind)
                val pool = Executors.newCachedThreadPool { runnable ->
                    Thread(runnable, "ls-server-conn").apply { isDaemon = true }
                }
                serverSocket = socket
                executor = pool
                Thread({ acceptLoop(socket, pool) }, "ls-server-accept").apply { isDaemon = true }.start()
                // preferredPort = 0 表示临时端口：返回系统实际分配的端口。
                return socket.localPort
            } catch (e: IOException) {
                lastError = e
            }
        }
        throw IOException("无法监听 ${bind.hostAddress}：${lastError?.message ?: "端口被占用"}")
    }

    private fun acceptLoop(socket: SSLServerSocket, pool: ExecutorService) {
        while (!closed) {
            val client: Socket = try {
                socket.accept()
            } catch (e: IOException) {
                if (!closed) config.listener.onDiagnostic("服务监听已中断：${e.message}")
                break
            }
            try {
                pool.execute { handle(client) }
            } catch (e: RejectedExecutionException) {
                // 服务正在关闭：直接断开这条连接。
                client.close()
            }
        }
    }

    override fun close() {
        closed = true
        serverSocket?.close()
        serverSocket = null
        executor?.shutdownNow()
        executor = null
        val ended: String? = synchronized(lock) {
            val current = slot ?: return@synchronized null
            when (current) {
                is Slot.Pending -> current.decision.complete(LsIncomingRequest.Decision.Decline)
                is Slot.Active -> current.files.values.forEach { it.cancelled = true }
            }
            slot = null
            current.sessionId
        }
        if (ended != null) config.listener.onSessionEnd(ended, true)
        synchronized(downloadLock) { downloadSessions.clear() }
    }

    // ── 连接处理 ────────────────────────────────────────────────────────

    private fun handle(socket: Socket) {
        socket.use { s ->
            val output = s.getOutputStream()
            try {
                s.soTimeout = IDLE_TIMEOUT_MS
                s.tcpNoDelay = true
                val input = BufferedInputStream(s.getInputStream(), 16 * 1024)
                val conn = Conn(s, input, output, remoteIp(s))
                val request = LsHttpReader.read(input, LsProtocol.MAX_PREPARE_BODY.toLong())
                if (request.header("expect")?.equals("100-continue", ignoreCase = true) == true) {
                    LsHttpWriter.continue100(output)
                }
                s.soTimeout = TRANSFER_TIMEOUT_MS
                dispatch(request, conn)
            } catch (e: LsHttpException) {
                respondError(output, e.status, e.message ?: "请求非法")
            } catch (e: SocketTimeoutException) {
                // 空闲连接超时 / 传输停滞：关闭连接即可；文件级失败已由 onFileFinished 上报。
            } catch (e: IOException) {
                // 对端中途断开（握手失败 / 主动取消）：没有可回复的对象，
                // 传输中的文件已由 onFileFinished 带原因上报，这里不重复刷屏。
            } catch (e: Exception) {
                respondError(output, 500, "Internal server error")
                config.listener.onDiagnostic("处理请求出错：${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    private fun respondError(output: OutputStream, status: Int, message: String) {
        try {
            LsHttpWriter.error(output, status, message)
        } catch (e: IOException) {
            config.listener.onDiagnostic("错误响应未能送达：${e.javaClass.simpleName}")
        }
    }

    /** 一条已接管的连接：socket + 原始输入 + 输出 + 对端地址。 */
    private class Conn(val socket: Socket, val input: BufferedInputStream, val out: OutputStream, val remote: String)

    private fun dispatch(req: LsHttpRequest, conn: Conn) {
        val out = conn.out
        when (req.path) {
            LsProtocol.PATH_REGISTER -> if (requireMethod(req, "POST", out)) register(req, conn.remote, out)
            LsProtocol.PATH_INFO -> if (requireMethod(req, "GET", out)) info(out)
            LsProtocol.PATH_PREPARE_UPLOAD -> if (requireMethod(req, "POST", out)) prepareUpload(req, conn)
            LsProtocol.PATH_UPLOAD -> if (requireMethod(req, "POST", out)) upload(req, conn.remote, out)
            LsProtocol.PATH_CANCEL -> if (requireMethod(req, "POST", out)) cancel(req, conn.remote, out)
            LsProtocol.PATH_PREPARE_DOWNLOAD -> if (requireMethod(req, "POST", out)) prepareDownload(conn.remote, out)
            LsProtocol.PATH_DOWNLOAD -> if (requireMethod(req, "GET", out)) download(req, conn.remote, out)
            "/", "/index.html" -> if (requireMethod(req, "GET", out)) page(conn.remote, out)
            else -> LsHttpWriter.error(out, 404, "Not found")
        }
    }

    private fun requireMethod(req: LsHttpRequest, method: String, out: OutputStream): Boolean {
        if (req.method == method) return true
        LsHttpWriter.error(out, 405, "Method not allowed")
        return false
    }

    private fun myInfo(): LsInfoResponse = LsInfoResponse(
        alias = config.alias,
        version = LsProtocol.VERSION,
        deviceModel = config.deviceModel,
        deviceType = config.deviceType,
        fingerprint = config.identity.fingerprint,
        download = share.isActive,
    )

    // ── 发现 ────────────────────────────────────────────────────────────

    private fun register(req: LsHttpRequest, remote: String, out: OutputStream) {
        val peer = decodeRegister(req, remote)
        if (peer == null) {
            LsHttpWriter.error(out, 400, "Invalid body")
            return
        }
        config.listener.onPeerSeen(peer)
        LsHttpWriter.json(out, 200, LsProtocol.encode(myInfo()))
    }

    private fun decodeRegister(req: LsHttpRequest, remote: String): LsPeer? {
        val text = req.body.readBounded(LsProtocol.MAX_REGISTER_BODY).toString(StandardCharsets.UTF_8)
        val dto = try {
            LsProtocol.decode<LsRegisterRequest>(text)
        } catch (e: LsProtocolException) {
            return null
        }
        return dto.toPeer(remote, LsPeerSource.REGISTER)
    }

    private fun info(out: OutputStream) {
        LsHttpWriter.json(out, 200, LsProtocol.encode(myInfo()))
    }

    // ── 上传 API（接收）────────────────────────────────────────────────

    private fun prepareUpload(req: LsHttpRequest, conn: Conn) {
        val remote = conn.remote
        val out = conn.out
        val payload = try {
            val text = req.body.readBounded(LsProtocol.MAX_PREPARE_BODY).toString(StandardCharsets.UTF_8)
            LsProtocol.decode<LsPrepareUploadRequest>(text)
        } catch (e: LsProtocolException) {
            LsHttpWriter.error(out, 400, "Invalid body")
            return
        } catch (e: LsHttpException) {
            LsHttpWriter.error(out, e.status, e.message ?: "请求体过大")
            return
        }
        if (payload.files.isEmpty()) {
            LsHttpWriter.error(out, 400, "No files provided")
            return
        }
        if (payload.files.size > LsProtocol.MAX_FILES_PER_SESSION) {
            LsHttpWriter.error(out, 413, "Too many files")
            return
        }
        val sender = payload.info.toPeer(remote, LsPeerSource.REGISTER)
        if (sender == null) {
            LsHttpWriter.error(out, 400, "Invalid body")
            return
        }
        val entries = payload.files.map { (key, dto) -> validateFile(key, dto) }
        val sessionId = UUID.randomUUID().toString()
        val decision = CompletableFuture<LsIncomingRequest.Decision>()
        val busy = synchronized(lock) {
            if (slot != null) {
                true
            } else {
                slot = Slot.Pending(sessionId, remote, decision)
                false
            }
        }
        if (busy) {
            LsHttpWriter.error(out, 409, "Blocked by another session")
            return
        }
        config.listener.onIncoming(LsIncomingRequest(sessionId, sender, entries, decision))

        val verdict: LsIncomingRequest.Decision = when (val awaited = awaitDecision(sessionId, decision, conn)) {
            AwaitOutcome.Disconnected -> return // 连接已断，没有可回复的对象
            AwaitOutcome.TimedOut -> {
                LsHttpWriter.error(out, 403, "Rejected")
                return
            }
            AwaitOutcome.Failed -> {
                LsHttpWriter.error(out, 500, "Internal server error")
                return
            }
            is AwaitOutcome.Decided -> awaited.decision
        }

        when (verdict) {
            LsIncomingRequest.Decision.Decline -> {
                clearSlot(sessionId)
                config.listener.onSessionEnd(sessionId, false)
                LsHttpWriter.error(out, 403, "Rejected")
            }
            is LsIncomingRequest.Decision.Accept -> {
                val acceptable = entries.filter { it.acceptable }.associateBy { it.dto.id }
                val acceptedIds = verdict.fileIds.filter { acceptable.containsKey(it) }.sorted()
                if (acceptedIds.isEmpty()) {
                    clearSlot(sessionId)
                    config.listener.onSessionEnd(sessionId, false)
                    LsHttpWriter.empty(out, 204)
                    return
                }
                val files = acceptedIds.associateWith { id -> SessionFile(acceptable.getValue(id).dto, newToken()) }
                // 待确认槽必须仍是本会话的：对端可能在用户点下「接受」的同一瞬间发来 cancel。
                val activated = synchronized(lock) {
                    val current = slot as? Slot.Pending
                    if (current != null && current.sessionId == sessionId) {
                        slot = Slot.Active(sessionId, remote, files)
                        true
                    } else {
                        false
                    }
                }
                if (!activated) {
                    config.listener.onSessionEnd(sessionId, true)
                    LsHttpWriter.error(out, 403, "Cancelled by sender")
                    return
                }
                LsHttpWriter.json(
                    out,
                    200,
                    LsProtocol.encode(
                        LsPrepareUploadResponse(sessionId = sessionId, files = files.mapValues { it.value.token }),
                    ),
                )
            }
        }
    }

    private sealed interface AwaitOutcome {
        data object Disconnected : AwaitOutcome
        data object TimedOut : AwaitOutcome
        data object Failed : AwaitOutcome
        data class Decided(val decision: LsIncomingRequest.Decision) : AwaitOutcome
    }

    /**
     * 等待接收方确认，同时盯着对端连接。
     *
     * 上游客户端在等待确认时点「取消」不会调 `/cancel`（那时它还不知道会话
     * id），而是直接断开连接 —— 所以这里必须主动探测断连，否则会话槽会一直
     * 被占着（后续请求全部 409），直到确认超时。
     */
    private fun awaitDecision(sessionId: String, decision: CompletableFuture<LsIncomingRequest.Decision>, conn: Conn): AwaitOutcome {
        val previousTimeout = conn.socket.soTimeout
        val deadline = System.currentTimeMillis() + config.decisionTimeoutMs
        try {
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) {
                    concludePending(sessionId, decision, LsIncomingRequest.Decision.Decline, cancelled = false)
                    return AwaitOutcome.TimedOut
                }
                conn.socket.soTimeout = POLL_TIMEOUT_MS.coerceAtMost(remaining).toInt().coerceAtLeast(1)
                try {
                    return AwaitOutcome.Decided(decision.get(POLL_TIMEOUT_MS.coerceAtMost(remaining), TimeUnit.MILLISECONDS))
                } catch (e: TimeoutException) {
                    // 还没决定：看对端是否已经悄悄断开。
                    val disconnected = try {
                        conn.input.read() == -1
                    } catch (e: SocketTimeoutException) {
                        false
                    } catch (e: IOException) {
                        true
                    }
                    if (disconnected) {
                        concludePending(sessionId, decision, LsIncomingRequest.Decision.Decline, cancelled = true)
                        return AwaitOutcome.Disconnected
                    }
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    concludePending(sessionId, decision, LsIncomingRequest.Decision.Decline, cancelled = true)
                    return AwaitOutcome.Failed
                } catch (e: ExecutionException) {
                    clearSlot(sessionId)
                    return AwaitOutcome.Failed
                }
            }
        } finally {
            try {
                conn.socket.soTimeout = previousTimeout
            } catch (e: SocketException) {
                // socket 已关闭：无需恢复超时。
            }
        }
    }

    /** 结束待确认会话并通知页面（只对仍占着槽的同一会话生效）。 */
    private fun concludePending(
        sessionId: String,
        future: CompletableFuture<LsIncomingRequest.Decision>,
        verdict: LsIncomingRequest.Decision,
        cancelled: Boolean,
    ) {
        future.complete(verdict)
        if (clearSlot(sessionId)) config.listener.onSessionEnd(sessionId, cancelled)
    }

    private fun upload(req: LsHttpRequest, remote: String, out: OutputStream) {
        val sessionId = req.query("sessionId")
        val fileId = req.query("fileId")
        val token = req.query("token")
        if (sessionId == null || fileId == null || token == null) {
            LsHttpWriter.error(out, 400, "Missing parameters")
            return
        }
        val file: SessionFile = synchronized(lock) {
            val active = slot as? Slot.Active
                ?: throw LsHttpException(403, "Invalid token or IP address")
            if (active.sessionId != sessionId || active.senderIp != remote) {
                throw LsHttpException(403, "Invalid token or IP address")
            }
            val target = active.files[fileId]
                ?: throw LsHttpException(403, "Invalid token or IP address")
            if (target.token != token || target.status != SessionFile.Status.PENDING) {
                throw LsHttpException(403, "Invalid token or IP address")
            }
            target.status = SessionFile.Status.IN_PROGRESS
            target
        }
        val declared = req.body.declaredLength
        if (declared >= 0 && declared != file.dto.size) {
            finishFile(sessionId, file, null, "文件长度与声明不符")
            LsHttpWriter.error(out, 400, "Content-Length does not match the declared size")
            return
        }
        val result = runCatching {
            config.inbox.receive(
                fileName = file.dto.fileName,
                expectedSize = file.dto.size,
                expectedSha256 = file.dto.sha256,
                source = req.body,
                cancelled = { file.cancelled },
                onProgress = { received, total ->
                    config.listener.onProgress(sessionId, fileId, file.dto.fileName, received, total)
                },
            )
        }
        result.fold(
            onSuccess = { saved ->
                finishFile(sessionId, file, saved, null)
                LsHttpWriter.empty(out, 200)
            },
            onFailure = { error ->
                val reason = error.message ?: "接收失败"
                finishFile(sessionId, file, null, reason)
                val status = when {
                    reason.contains("校验和") -> 422
                    reason.contains("上限") -> 413
                    file.cancelled -> 403
                    else -> 500
                }
                LsHttpWriter.error(out, status, if (status == 500) "Upload failed" else reason)
            },
        )
    }

    private fun finishFile(sessionId: String, file: SessionFile, saved: File?, error: String?) {
        if (file.status != SessionFile.Status.IN_PROGRESS) return
        file.status = if (error == null) SessionFile.Status.DONE else SessionFile.Status.FAILED
        config.listener.onFileFinished(sessionId, file.dto.id, file.dto.fileName, saved, error)
        val finished = synchronized(lock) {
            val active = slot as? Slot.Active ?: return@synchronized false
            if (active.sessionId != sessionId) return@synchronized false
            val allFinal = active.files.values.all {
                it.status == SessionFile.Status.DONE || it.status == SessionFile.Status.FAILED
            }
            if (allFinal) slot = null
            allFinal
        }
        if (finished) config.listener.onSessionEnd(sessionId, false)
    }

    private fun cancel(req: LsHttpRequest, remote: String, out: OutputStream) {
        val sessionId = req.query("sessionId")
        val ended: String? = synchronized(lock) {
            when (val current = slot) {
                // 待确认阶段的取消：发送方此时还不知道会话 id（它在响应里），
                // 同一地址发来的无 id 取消视为撤回正在等待的那一单。
                is Slot.Pending -> if (current.senderIp == remote && (sessionId == null || sessionId == current.sessionId)) {
                    current.decision.complete(LsIncomingRequest.Decision.Decline)
                    slot = null
                    current.sessionId
                } else {
                    null
                }
                is Slot.Active -> if (sessionId != null && sessionId == current.sessionId && current.senderIp == remote) {
                    current.files.values.forEach {
                        it.cancelled = true
                        if (it.status != SessionFile.Status.DONE) it.status = SessionFile.Status.FAILED
                    }
                    slot = null
                    current.sessionId
                } else {
                    null
                }
                null -> null
            }
        }
        if (ended != null) config.listener.onSessionEnd(ended, true)
        LsHttpWriter.empty(out, 200)
    }

    /** 只清掉属于 [sessionId] 的会话槽（防止误清后来的会话）；返回是否真的清掉了。 */
    private fun clearSlot(sessionId: String): Boolean = synchronized(lock) {
        if (slot?.sessionId == sessionId) {
            slot = null
            true
        } else {
            false
        }
    }

    private fun validateFile(key: String, dto: LsFileDto): LsIncomingRequest.Entry {
        val reason: String? = when {
            key != dto.id || dto.id.isBlank() || dto.id.length > LsProtocol.MAX_FILE_ID_LENGTH -> "文件标识非法"
            dto.fileType.length > LsProtocol.MAX_FILE_TYPE_LENGTH -> "文件类型字段非法"
            dto.size < 0 || dto.size > config.inbox.maxFileBytes -> "文件大小超出上限"
            dto.sha256 != null && !isValidSha256(dto.sha256) -> "校验和字段非法"
            else -> when (val name = LsNames.sanitize(dto.fileName)) {
                is LsNames.Sanitized.Rejected -> name.reason
                is LsNames.Sanitized.Ok -> null
            }
        }
        return LsIncomingRequest.Entry(dto, reason == null, reason)
    }

    // ── 下载 API（分享链接）────────────────────────────────────────────

    private fun prepareDownload(remote: String, out: OutputStream) {
        val files = share.snapshot()
        if (files.isEmpty()) {
            LsHttpWriter.error(out, 403, "Rejected")
            return
        }
        val sessionId = registerDownloadSession(remote)
        LsHttpWriter.json(
            out,
            200,
            LsProtocol.encode(
                LsPrepareDownloadResponse(info = myInfo(), sessionId = sessionId, files = files.associate { it.id to it.toDto() }),
            ),
        )
    }

    private fun download(req: LsHttpRequest, remote: String, out: OutputStream) {
        val sessionId = req.query("sessionId")
        val fileId = req.query("fileId")
        if (sessionId == null || fileId == null) {
            LsHttpWriter.error(out, 400, "Missing parameters")
            return
        }
        val session = synchronized(downloadLock) { downloadSessions[sessionId] }
        if (session == null || session.peerIp != remote) {
            LsHttpWriter.error(out, 403, "Invalid session")
            return
        }
        val file = share.get(fileId)
        if (file == null) {
            LsHttpWriter.error(out, 403, "Invalid session")
            return
        }
        val input: InputStream = try {
            file.open()
        } catch (e: Exception) {
            LsHttpWriter.error(out, 500, "Cannot open file")
            config.listener.onDiagnostic("分享文件打不开：${file.fileName}（${e.javaClass.simpleName}）")
            return
        }
        try {
            LsHttpWriter.fileHead(out, file.size, file.fileType, file.fileName)
            input.use { it.copyTo(out, COPY_BUFFER) }
            out.flush()
        } catch (e: IOException) {
            config.listener.onDiagnostic("分享传输中断：${file.fileName}（${e.javaClass.simpleName}）")
        }
    }

    private fun registerDownloadSession(remote: String): String {
        val sessionId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        synchronized(downloadLock) {
            downloadSessions.entries.removeAll { now - it.value.createdAt > DOWNLOAD_SESSION_TTL_MS }
            while (downloadSessions.size >= MAX_DOWNLOAD_SESSIONS) {
                downloadSessions.remove(downloadSessions.keys.first())
            }
            downloadSessions[sessionId] = DownloadSession(remote, now)
        }
        return sessionId
    }

    /** 极简下载页：零 JS，服务端直接渲染会话内的下载链接。 */
    private fun page(remote: String, out: OutputStream) {
        val files = share.snapshot()
        if (files.isEmpty()) {
            LsHttpWriter.html(
                out,
                404,
                "<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\"></head>" +
                    "<body><p>没有正在分享的文件</p></body></html>",
            )
            return
        }
        val sessionId = registerDownloadSession(remote)
        val rows = files.joinToString("") { file ->
            val href = "${LsProtocol.PATH_DOWNLOAD}?sessionId=$sessionId&fileId=${urlEncode(file.id)}"
            "<li><a href=\"$href\">${escapeHtml(file.fileName)}</a> <small>${LsBytes.format(file.size)}</small></li>"
        }
        val html = "<!doctype html><html lang=\"zh\"><head><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>局域网互传</title></head><body><h1>${escapeHtml(config.alias)}</h1>" +
            "<p>可下载的文件</p><ul>$rows</ul></body></html>"
        LsHttpWriter.html(out, 200, html)
    }

    private fun SharedFile.toDto() = LsFileDto(
        id = id,
        fileName = fileName,
        size = size,
        fileType = fileType,
        sha256 = null,
        preview = null,
        metadata = null,
    )

    companion object {
        const val DEFAULT_DECISION_TIMEOUT_MS: Long = 10 * 60_000L
        private const val BACKLOG = 16
        private const val IDLE_TIMEOUT_MS = 20_000
        private const val TRANSFER_TIMEOUT_MS = 60_000
        private const val COPY_BUFFER = 64 * 1024
        private const val MAX_DOWNLOAD_SESSIONS = 16
        private const val DOWNLOAD_SESSION_TTL_MS = 30 * 60_000L
        private const val POLL_TIMEOUT_MS = 300L

        fun newToken(): String = UUID.randomUUID().toString()

        /** 对端地址（IPv4 映射的 IPv6 还原成点分十进制）。 */
        fun remoteIp(socket: Socket): String = normalizeHost(socket.inetAddress?.hostAddress ?: "")

        fun normalizeHost(raw: String): String {
            val lower = raw.lowercase()
            return if (lower.startsWith("::ffff:") && ':' !in lower.substring(7)) lower.substring(7) else raw
        }

        private fun urlEncode(text: String): String = URLEncoder.encode(text, "UTF-8")

        fun escapeHtml(text: String): String = buildString {
            for (ch in text) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
    }
}
