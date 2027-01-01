package com.abyss.tools.feature.lantransfer.core

import java.io.File
import java.net.InetAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 最小可行验证 + 回环端到端：真实 TLS 握手、真实 HTTP 收发，全部走 127.0.0.1。
 *
 * 这组测试证明的是「自签名软件身份 + 指纹固定」在标准 JSSE 上成立，
 * 以及协议状态码 / 落盘不变量；与真机 LocalSend 客户端的互通仍需真机回归。
 */
class LsLoopbackTest {

    companion object {
        private val identity: LsIdentity by lazy { LsIdentity.generate() }
        private val loopback: InetAddress get() = InetAddress.getByName("127.0.0.1")
        private const val WAIT_SECONDS = 15L

        /** 测试客户端读超时：比服务端确认超时短，卡住时快速失败而不是干等一分钟。 */
        private const val CLIENT_READ_TIMEOUT_MS = 10_000
    }

    private class RecordingListener : LsServer.Listener {
        val incoming = LinkedBlockingQueue<LsIncomingRequest>()
        val finished = LinkedBlockingQueue<String>()
        val peers = LinkedBlockingQueue<LsPeer>()
        val diagnostics = LinkedBlockingQueue<String>()

        @Volatile
        var sessionEnds: Int = 0

        @Volatile
        var lastEndCancelled: Boolean? = null

        override fun onPeerSeen(peer: LsPeer) {
            peers.add(peer)
        }

        override fun onIncoming(request: LsIncomingRequest) {
            incoming.add(request)
        }

        override fun onFileFinished(sessionId: String, fileId: String, fileName: String, file: File?, error: String?) {
            finished.add("$fileId|${if (file != null) "ok" else "err"}|$error")
        }

        override fun onSessionEnd(sessionId: String, cancelled: Boolean) {
            sessionEnds++
            lastEndCancelled = cancelled
        }

        override fun onDiagnostic(message: String) {
            diagnostics.add(message)
        }
    }

    /** 一台「接收方」：临时接收目录 + 服务端 + 做决定用的线程池。 */
    private class Fixture(
        val dir: File,
        val listener: RecordingListener,
        val server: LsServer,
        val port: Int,
        val pool: ExecutorService,
    ) : AutoCloseable {
        /**
         * 在线程池里发 prepare-upload（该调用会阻塞到接收方做出决定为止），
         * 等请求到达后由 [decide] 处理，返回发送方最终拿到的结果。
         */
        fun prepareAndDecide(
            client: LsClient,
            target: LsPeer,
            files: List<LsFileDto>,
            decide: (LsIncomingRequest) -> Unit,
        ): LsClient.PrepareResult {
            val pending = pool.submit<LsClient.PrepareResult> { client.prepareUpload(target, files) }
            val request = listener.incoming.poll(WAIT_SECONDS, TimeUnit.SECONDS)
            requireNotNull(request) { "等待确认的上传请求没有到达" }
            decide(request)
            return pending.get()
        }

        override fun close() {
            pool.shutdownNow()
            server.close()
            dir.deleteRecursively()
        }
    }

    private fun fixture(decisionTimeoutMs: Long = 60_000L): Fixture {
        val dir = Files.createTempDirectory("ls-inbox").toFile()
        val listener = RecordingListener()
        val server = LsServer(
            LsServer.Config(
                identity = identity,
                alias = "Receiver",
                deviceModel = "UnitTest",
                inbox = LsInbox(dir),
                listener = listener,
                decisionTimeoutMs = decisionTimeoutMs,
            ),
        )
        val port = server.start(loopback, preferredPort = 0, portAttempts = 1)
        return Fixture(dir, listener, server, port, Executors.newCachedThreadPool())
    }

    private fun self() = LsRegisterRequest(alias = "Sender", fingerprint = "SENDER-FP", port = 53317, protocol = "https")

    private fun client() = LsClient(self(), connectTimeoutMs = 4_000, readTimeoutMs = CLIENT_READ_TIMEOUT_MS)

    private fun peer(port: Int, fingerprint: String? = identity.fingerprint) = LsPeer(
        host = "127.0.0.1",
        port = port,
        tls = true,
        alias = "unknown",
        fingerprint = fingerprint,
        source = LsPeerSource.MANUAL,
    )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun openRaw(port: Int, expected: String? = identity.fingerprint): Pair<SSLSocket, LsPinnedTrustManager> {
        val tls = LsTls.clientContext(expected)
        val socket = tls.sslContext.socketFactory.createSocket("127.0.0.1", port) as SSLSocket
        socket.soTimeout = CLIENT_READ_TIMEOUT_MS
        return socket to tls.trustManager
    }

    /** 发一段原始请求并读回全部响应字节（ISO-8859-1 逐字节保真，二进制正文也可比对）。 */
    private fun rawRequest(port: Int, request: String): String {
        val (socket, _) = openRaw(port)
        socket.use {
            it.getOutputStream().write(request.toByteArray(StandardCharsets.ISO_8859_1))
            it.getOutputStream().flush()
            return it.getInputStream().readBytes().toString(StandardCharsets.ISO_8859_1)
        }
    }

    private fun hasReason(error: Throwable, reason: LsCertificateRejectedException.Reason): Boolean {
        var cause: Throwable? = error
        while (cause != null) {
            if (cause is LsCertificateRejectedException && cause.reason == reason) return true
            cause = cause.cause
        }
        return false
    }

    private fun statusOf(response: String): Int = response.split(' ')[1].toInt()

    // ── 最小可行验证：自签名身份能被 TLS 栈出示并被指纹固定 ───────────

    @Test
    fun `TLS 自检：自签名身份可被固定指纹的客户端握手`() {
        LsTls.selfCheck(identity).getOrThrow()
    }

    @Test
    fun `指纹不符时握手被拒绝，首次信任时记录实际指纹`() {
        val server = LsTls.openServerSocket(LsTls.serverContext(identity), 0, 1, loopback)
        try {
            // 两条连接：第一条指纹不符（握手失败），第二条首次信任（握手成功）。
            val acceptor = Thread {
                repeat(2) {
                    try {
                        (server.accept() as SSLSocket).use { it.startHandshake() }
                    } catch (e: Exception) {
                        // 对端拒绝后的握手 / 关闭异常是预期结果
                    }
                }
            }
            acceptor.isDaemon = true
            acceptor.start()

            val (mismatch, _) = openRaw(server.localPort, expected = "00".repeat(32))
            mismatch.use {
                try {
                    it.startHandshake()
                    fail("指纹不符必须握手失败")
                } catch (e: SSLHandshakeException) {
                    assertTrue(hasReason(e, LsCertificateRejectedException.Reason.FINGERPRINT_MISMATCH))
                }
            }

            val (trusting, trust) = openRaw(server.localPort, expected = null)
            trusting.use {
                it.startHandshake()
                assertEquals(identity.fingerprint, trust.seenFingerprint)
            }
        } finally {
            server.close()
        }
    }

    @Test
    fun `客户端拒绝未启用加密的对端`() {
        val plain = LsPeer(
            host = "127.0.0.1",
            port = 1,
            tls = false,
            alias = "Plain",
            fingerprint = "random",
            source = LsPeerSource.SCAN,
        )
        val sender = client()
        for (attempt in listOf({ sender.info(plain) }, { sender.register(plain) })) {
            try {
                attempt()
                fail("未加密对端必须在发起连接之前被拒绝")
            } catch (e: LsClient.UnencryptedPeerException) {
                assertTrue(e.message!!.contains("未启用加密"))
            }
        }
    }

    // ── 上传 API 端到端 ────────────────────────────────────────────────

    @Test
    fun `回环端到端：注册、准备上传、上传落盘与校验和`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)

            val registered = sender.register(target)
            assertEquals("Receiver", registered.info.alias)
            assertEquals("2.2", registered.info.version)
            assertEquals(identity.fingerprint, registered.info.fingerprint)
            assertEquals(identity.fingerprint, registered.seenFingerprint)
            assertFalse(registered.info.download)
            val seen = f.listener.peers.poll(WAIT_SECONDS, TimeUnit.SECONDS)
            requireNotNull(seen)
            assertEquals("Sender", seen.alias)
            assertEquals("SENDER-FP", seen.fingerprint)
            assertEquals(53317, seen.port)

            val content = "hello localsend 你好".toByteArray()
            val dto = LsFileDto(id = "f1", fileName = "hello.txt", size = content.size.toLong(), fileType = "text/plain", sha256 = sha256(content))
            val prepared = f.prepareAndDecide(sender, target, listOf(dto)) { request ->
                assertEquals(1, request.files.size)
                assertTrue(request.files.single().acceptable)
                assertEquals("Sender", request.sender.alias)
                assertFalse(request.isDecided)
                assertTrue(request.acceptAll())
                assertTrue(request.isDecided)
            } as LsClient.PrepareResult.Accepted
            assertEquals("f1", prepared.tokens.keys.single())

            var lastSent = 0L
            sender.upload(target, prepared.sessionId, "f1", prepared.tokens.getValue("f1"), content.size.toLong(), { content.inputStream() }) { sent, _ ->
                lastSent = sent
            }
            assertEquals(content.size.toLong(), lastSent)
            assertEquals("f1|ok|null", f.listener.finished.poll(WAIT_SECONDS, TimeUnit.SECONDS))
            val saved = File(f.dir, "hello.txt")
            assertEquals(content.size.toLong(), saved.length())
            assertTrue(saved.readBytes().contentEquals(content))
        }
    }

    @Test
    fun `只接收部分文件时只给被选文件发令牌`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)
            val files = listOf(
                LsFileDto(id = "f1", fileName = "first.bin", size = 3L),
                LsFileDto(id = "f2", fileName = "second.bin", size = 3L),
            )
            val prepared = f.prepareAndDecide(sender, target, files) { request ->
                assertTrue(request.accept(setOf("f1", "f2", "ghost")))
            } as LsClient.PrepareResult.Accepted
            assertEquals(setOf("f1", "f2"), prepared.tokens.keys)
            // 第一单不传了：显式取消，释放会话槽（否则下一单会撞上 409）。
            sender.cancel(target, prepared.sessionId)

            val only = f.prepareAndDecide(sender, target, files) { request ->
                assertTrue(request.accept(setOf("f2")))
            } as LsClient.PrepareResult.Accepted
            assertEquals(setOf("f2"), only.tokens.keys)
            // 没被接收的文件拿不到令牌：借 f2 的令牌上传 f1 被 403。
            val borrowed = rawRequest(
                f.port,
                "POST ${LsProtocol.PATH_UPLOAD}?sessionId=${only.sessionId}&fileId=f1&token=${only.tokens.getValue("f2")} HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\nContent-Length: 3\r\n\r\nabc",
            )
            assertEquals(403, statusOf(borrowed))
            assertTrue(f.dir.listFiles()!!.isEmpty())
        }
    }

    @Test
    fun `校验和不符时拒绝落盘并返回 422`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)
            val content = "actual content".toByteArray()
            val dto = LsFileDto(id = "f1", fileName = "a.bin", size = content.size.toLong(), sha256 = sha256("other content".toByteArray()))
            val prepared = f.prepareAndDecide(sender, target, listOf(dto)) { it.acceptAll() } as LsClient.PrepareResult.Accepted
            try {
                sender.upload(target, prepared.sessionId, "f1", prepared.tokens.getValue("f1"), content.size.toLong(), { content.inputStream() })
                fail("校验和不符必须失败")
            } catch (e: LsClient.HttpError) {
                assertEquals(422, e.statusCode)
                assertTrue(e.message!!.contains("校验和"))
            }
            assertTrue(f.listener.finished.poll(WAIT_SECONDS, TimeUnit.SECONDS)!!.startsWith("f1|err|"))
            assertTrue("临时文件与半截成品都不许留下", f.dir.listFiles()!!.isEmpty())
            assertFalse(f.listener.diagnostics.any { it.contains("处理请求出错") })
        }
    }

    @Test
    fun `拒绝返回 403，等待确认期间另一会话返回 409，对端断连撤回待确认请求`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)
            val dto = LsFileDto(id = "f1", fileName = "a.txt", size = 1L)

            val waiting = f.pool.submit<LsClient.PrepareResult> { sender.prepareUpload(target, listOf(dto)) }
            val request = f.listener.incoming.poll(WAIT_SECONDS, TimeUnit.SECONDS)
            requireNotNull(request)
            // 已有会话在等待确认：另一会话被拒（409）。
            try {
                client().prepareUpload(target, listOf(dto))
                fail("已有待确认会话时必须返回 409")
            } catch (e: LsClient.HttpError) {
                assertEquals(409, e.statusCode)
            }
            // 用户拒绝 → 403。
            assertTrue(request.reject())
            try {
                waiting.get()
                fail("被拒绝的请求必须失败")
            } catch (e: ExecutionException) {
                val cause = e.cause as LsClient.HttpError
                assertEquals(403, cause.statusCode)
                assertTrue(cause.message!!.contains("对方拒绝了接收"))
            }
            assertEquals(1, f.listener.sessionEnds)
            assertEquals(false, f.listener.lastEndCancelled)

            // 对端在等待确认期间直接断开：会话槽被释放，页面收到取消通知。
            val (socket, _) = openRaw(f.port)
            val body = LsProtocol.encode(LsPrepareUploadRequest(self(), mapOf("f1" to dto)))
            val raw = "POST ${LsProtocol.PATH_PREPARE_UPLOAD} HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Type: application/json\r\n" +
                "Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n\r\n$body"
            socket.getOutputStream().write(raw.toByteArray(StandardCharsets.ISO_8859_1))
            socket.getOutputStream().flush()
            val pending = f.listener.incoming.poll(WAIT_SECONDS, TimeUnit.SECONDS)
            requireNotNull(pending)
            socket.close()
            val deadline = System.currentTimeMillis() + WAIT_SECONDS * 1000
            while (f.listener.sessionEnds < 2 && System.currentTimeMillis() < deadline) Thread.sleep(50)
            assertEquals(2, f.listener.sessionEnds)
            assertEquals(true, f.listener.lastEndCancelled)
            assertTrue(pending.isDecided)
            // 槽已释放：新请求可以继续进入等待确认。
            val again = f.pool.submit<LsClient.PrepareResult> { sender.prepareUpload(target, listOf(dto)) }
            f.listener.incoming.poll(WAIT_SECONDS, TimeUnit.SECONDS)!!.reject()
            try {
                again.get()
            } catch (e: ExecutionException) {
                assertEquals(403, (e.cause as LsClient.HttpError).statusCode)
            }
        }
    }

    @Test
    fun `接收方迟迟不确认时按拒绝处理并释放会话槽`() {
        fixture(decisionTimeoutMs = 800L).use { f ->
            val sender = client()
            val target = peer(f.port)
            val dto = LsFileDto(id = "f1", fileName = "slow.txt", size = 1L)
            val started = System.currentTimeMillis()
            try {
                sender.prepareUpload(target, listOf(dto))
                fail("无人确认的请求必须超时失败")
            } catch (e: LsClient.HttpError) {
                assertEquals(403, e.statusCode)
            }
            assertTrue("不应等到客户端读超时", System.currentTimeMillis() - started < CLIENT_READ_TIMEOUT_MS)
            assertEquals(1, f.listener.sessionEnds)
            // 之后的请求照常进入等待确认。
            val next = f.pool.submit<LsClient.PrepareResult> { sender.prepareUpload(target, listOf(dto)) }
            requireNotNull(f.listener.incoming.poll(WAIT_SECONDS, TimeUnit.SECONDS)).reject()
            try {
                next.get()
            } catch (e: ExecutionException) {
                assertEquals(403, (e.cause as LsClient.HttpError).statusCode)
            }
        }
    }

    @Test
    fun `分块上传可落盘，非法文件名不被接受，错误令牌返回 403`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)
            val content = "chunked body".toByteArray()
            val files = listOf(
                LsFileDto(id = "ok", fileName = "data.bin", size = content.size.toLong()),
                LsFileDto(id = "bad", fileName = "../evil.bin", size = 5L),
                LsFileDto(id = "big", fileName = "huge.bin", size = LsProtocol.MAX_FILE_BYTES + 1),
                LsFileDto(id = "badsha", fileName = "s.bin", size = 5L, sha256 = "zz"),
            )
            val prepared = f.prepareAndDecide(sender, target, files) { request ->
                assertEquals(setOf("ok"), request.acceptableIds)
                val reasons = request.files.filter { !it.acceptable }.associate { it.dto.id to it.reason }
                assertTrue(reasons.getValue("bad")!!.contains("路径"))
                assertTrue(reasons.getValue("big")!!.contains("上限"))
                assertTrue(reasons.getValue("badsha")!!.contains("校验和"))
                assertTrue(request.accept(setOf("ok", "bad")))
            } as LsClient.PrepareResult.Accepted
            assertEquals(setOf("ok"), prepared.tokens.keys)

            val token = prepared.tokens.getValue("ok")
            val head = "POST ${LsProtocol.PATH_UPLOAD}?sessionId=${prepared.sessionId}&fileId=ok&token=$token HTTP/1.1\r\n" +
                "Host: 127.0.0.1\r\nTransfer-Encoding: chunked\r\n\r\n"
            val chunks = buildString {
                append(Integer.toHexString(5)).append("\r\n").append(String(content, 0, 5, StandardCharsets.ISO_8859_1)).append("\r\n")
                append(Integer.toHexString(content.size - 5)).append("\r\n").append(String(content, 5, content.size - 5, StandardCharsets.ISO_8859_1)).append("\r\n")
                append("0\r\n\r\n")
            }
            val response = rawRequest(f.port, head + chunks)
            assertEquals(200, statusOf(response))
            assertEquals(String(content, StandardCharsets.ISO_8859_1), File(f.dir, "data.bin").readText(StandardCharsets.ISO_8859_1))

            val wrong = rawRequest(
                f.port,
                "POST ${LsProtocol.PATH_UPLOAD}?sessionId=${prepared.sessionId}&fileId=ok&token=wrong HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\nContent-Length: 0\r\n\r\n",
            )
            assertEquals(403, statusOf(wrong))

            val missing = rawRequest(f.port, "POST ${LsProtocol.PATH_UPLOAD}?sessionId=x HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 0\r\n\r\n")
            assertEquals(400, statusOf(missing))

            val unknownRoute = rawRequest(f.port, "GET /api/localsend/v2/nope HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
            assertEquals(404, statusOf(unknownRoute))

            assertEquals(listOf("data.bin"), f.dir.listFiles()!!.map { it.name })
        }
    }

    @Test
    fun `声明长度与请求体不符的文件被拒绝`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)
            val prepared = f.prepareAndDecide(
                sender,
                target,
                listOf(LsFileDto(id = "f1", fileName = "short.bin", size = 10L)),
            ) { it.acceptAll() } as LsClient.PrepareResult.Accepted
            val response = rawRequest(
                f.port,
                "POST ${LsProtocol.PATH_UPLOAD}?sessionId=${prepared.sessionId}&fileId=f1&token=${prepared.tokens.getValue("f1")} HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\nContent-Length: 4\r\n\r\nabcd",
            )
            assertEquals(400, statusOf(response))
            assertTrue(f.listener.finished.poll(WAIT_SECONDS, TimeUnit.SECONDS)!!.startsWith("f1|err|"))
            assertTrue(f.dir.listFiles()!!.isEmpty())
        }
    }

    @Test
    fun `分享链接：未分享时拒绝，分享后可列出并下载`() {
        fixture().use { f ->
            val sender = client()
            val target = peer(f.port)
            assertEquals("Receiver", sender.info(target).alias)
            val refused = rawRequest(f.port, "POST ${LsProtocol.PATH_PREPARE_DOWNLOAD} HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 0\r\n\r\n")
            assertEquals(403, statusOf(refused))
            assertEquals(404, statusOf(rawRequest(f.port, "GET / HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")))

            val bytes = "shared bytes".toByteArray()
            f.server.share.set(
                listOf(
                    LsServer.SharedFile(id = "s1", fileName = "分享 <1>.txt", size = bytes.size.toLong(), fileType = "text/plain") { bytes.inputStream() },
                    LsServer.SharedFile(id = "s2", fileName = "empty.bin", size = 0L, fileType = "application/octet-stream") { byteArrayOf().inputStream() },
                ),
            )
            assertTrue(sender.info(target).download)
            val listed = rawRequest(f.port, "POST ${LsProtocol.PATH_PREPARE_DOWNLOAD} HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 0\r\n\r\n")
            assertEquals(200, statusOf(listed))
            // rawRequest 按 ISO-8859-1 逐字节读回；JSON 正文是 UTF-8，先还原成字节再按 UTF-8 解码。
            val prepared = LsProtocol.decode<LsPrepareDownloadResponse>(
                listed.substringAfter("\r\n\r\n").toByteArray(StandardCharsets.ISO_8859_1).toString(StandardCharsets.UTF_8),
            )
            assertEquals(setOf("s1", "s2"), prepared.files.keys)
            assertEquals("Receiver", prepared.info.alias)
            assertEquals("分享 <1>.txt", prepared.files.getValue("s1").fileName)

            val sessionId = java.net.URLEncoder.encode(prepared.sessionId, "UTF-8")
            val download = rawRequest(f.port, "GET ${LsProtocol.PATH_DOWNLOAD}?sessionId=$sessionId&fileId=s1 HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
            assertEquals(200, statusOf(download))
            assertTrue(download.contains("Content-Disposition: attachment;"))
            assertTrue(download.substringAfter("\r\n\r\n").toByteArray(StandardCharsets.ISO_8859_1).contentEquals(bytes))

            val wrongSession = rawRequest(f.port, "GET ${LsProtocol.PATH_DOWNLOAD}?sessionId=nope&fileId=s1 HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
            assertEquals(403, statusOf(wrongSession))

            val page = String(rawRequest(f.port, "GET / HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").toByteArray(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8)
            assertEquals(200, statusOf(page))
            assertTrue("文件名必须经过 HTML 转义", page.contains("分享 &lt;1&gt;.txt"))
            assertFalse(page.contains("分享 <1>"))

            f.server.share.clear()
            assertEquals(403, statusOf(rawRequest(f.port, "POST ${LsProtocol.PATH_PREPARE_DOWNLOAD} HTTP/1.1\r\nHost: 127.0.0.1\r\nContent-Length: 0\r\n\r\n")))
        }
    }
}
