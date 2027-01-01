package com.abyss.tools.core.shell.wireless

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.math.BigInteger
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 密钥、证书、TLS 1.3 客户端（对 JDK 服务端）、ADB 报文（对模拟设备）。 */
class WirelessAdbTest {

    @Test
    fun selfSignedCertificateParsesVerifiesAndRoundTripsAsPem() {
        val key = AdbKey.generate()
        val factory = CertificateFactory.getInstance("X.509")
        val certificate = factory.generateCertificate(ByteArrayInputStream(key.certificateDer)) as X509Certificate
        certificate.verify(key.publicKey)
        assertArrayEquals(key.publicKey.encoded, certificate.publicKey.encoded)
        val fromPem = factory.generateCertificate(ByteArrayInputStream(key.certificatePem)) as X509Certificate
        assertArrayEquals(certificate.encoded, fromPem.encoded)
        assertTrue(certificate.subjectX500Principal.name.contains("AbyssTools"))
    }

    @Test
    fun androidPubkeyEncodingMatchesLayout() {
        val key = AdbKey.generate()
        val encoded = Base64.getDecoder().decode(key.publicKeyString)
        assertEquals(AndroidPubkey.ENCODED_SIZE, encoded.size)
        val buffer = ByteBuffer.wrap(encoded).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, buffer.int)
        val n0inv = buffer.int.toLong() and 0xffffffffL
        val modulusLittle = ByteArray(256).also { buffer.get(it) }
        val rrLittle = ByteArray(256).also { buffer.get(it) }
        assertEquals(65537, buffer.int)
        val modulus = BigInteger(1, modulusLittle.reversedArray())
        assertEquals((key.publicKey as RSAPublicKey).modulus, modulus)
        val modulusLow = BigInteger(1, modulusLittle.sliceArray(0 until 4).reversedArray())
        val two32 = BigInteger.ONE.shiftLeft(32)
        assertEquals(two32.subtract(BigInteger.ONE), BigInteger.valueOf(n0inv).multiply(modulusLow).mod(two32))
        assertEquals(BigInteger.ONE.shiftLeft(4096).mod(modulus), BigInteger(1, rrLittle.reversedArray()))
    }

    /** DL-029 工作包 A · keystore 形态工厂：私钥句柄 + 平台证书 → 身份与证书无损复原。 */
    @Test
    fun fromCertificateEntryRestoresIdentityWithoutRebuildingCertificate() {
        val original = AdbKey.generate()
        val certificate = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(original.certificateDer)) as X509Certificate
        val restored = AdbKey.fromCertificateEntry(original.privateKey, certificate)
        assertEquals("公钥串（Android 编码）应无损复原", original.publicKeyString, restored.publicKeyString)
        assertArrayEquals("证书应原样复用（不重建自签证书）", original.certificateDer, restored.certificateDer)
        assertTrue("私钥应为同一句柄（keystore 形态 = 不可导出句柄）", restored.privateKey === original.privateKey)
    }

    @Test
    fun keyManagerReusesStoredKey() {
        val directory = Files.createTempDirectory("adb-key").toFile()
        try {
            val manager = AdbKeyManager(FileAdbKeyStore(directory))
            val first = manager.current()
            val second = manager.current()
            assertEquals(first.publicKeyString, second.publicKeyString)
            assertTrue(File(directory, FileAdbKeyStore.FILE_NAME).isFile)
            val restored = AdbKey.fromPkcs8(Base64.getDecoder().decode(File(directory, FileAdbKeyStore.FILE_NAME).readBytes()))
            assertEquals(first.publicKeyString, restored.publicKeyString)
            assertNotEquals(first.publicKeyString, AdbKey.generate().publicKeyString)
        } finally {
            directory.deleteRecursively()
        }
    }

    /** 凭据损坏（M7 审查 C1-D 场景）：损坏的密钥文件按「没有密钥」处理并重新生成，不抛到界面。 */
    @Test
    fun corruptKeyFileIsTreatedAsAbsentAndRegenerated() {
        val directory = Files.createTempDirectory("adb-key").toFile()
        try {
            val file = File(directory, FileAdbKeyStore.FILE_NAME)
            file.writeBytes(byteArrayOf(0x30, 0x82.toByte(), 0x01, 0x2b, 0x00, 0x01, 0x02, 0x03)) // 伪 PKCS#8 头 + 垃圾
            val manager = AdbKeyManager(FileAdbKeyStore(directory))
            val fresh = manager.current()
            assertTrue(fresh.publicKeyString.isNotEmpty())
            // 重新生成后落盘的是新密钥（可解析、可与再读回一致）
            val reloaded = AdbKey.fromPkcs8(Base64.getDecoder().decode(file.readBytes()))
            assertEquals(fresh.publicKeyString, reloaded.publicKeyString)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun runTlsInterop(cipherSuite: String?) {
        val serverKey = AdbKey.generate()
        val clientKey = AdbKey.generate()
        val password = "server".toCharArray()
        val certificateFactory = CertificateFactory.getInstance("X.509")

        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(
                "server",
                serverKey.privateKey,
                password,
                arrayOf(certificateFactory.generateCertificate(ByteArrayInputStream(serverKey.certificateDer))),
            )
        }
        // 服务端只信任这位客户端的自签名证书（相当于 adbd 按公钥放行）
        val trustStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setCertificateEntry("client", certificateFactory.generateCertificate(ByteArrayInputStream(clientKey.certificateDer)))
        }
        val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }.keyManagers
        val trustManagers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(trustStore)
        }.trustManagers
        val serverContext = SSLContext.getInstance("TLS").apply { init(keyManagers, trustManagers, null) }

        val serverSocket = serverContext.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        serverSocket.enabledProtocols = arrayOf("TLSv1.3")
        // null = 按 JDK 默认顺序（同时提供 1301 与 1302），用来确认客户端只会协商到 1301
        serverSocket.enabledCipherSuites = cipherSuite?.let { arrayOf(it) } ?: serverSocket.enabledCipherSuites
        serverSocket.needClientAuth = true
        val port = serverSocket.localPort
        val failure = arrayOf<Throwable?>(null)
        val serverThread = Thread {
            runCatching {
                serverSocket.accept().use { peer ->
                    peer.soTimeout = 20_000
                    val input = peer.inputStream
                    val output = peer.outputStream
                    // 「ping!」与「pong!」都是 5 字节：两端按同一长度收发
                    val request = ByteArray(5)
                    var read = 0
                    while (read < 5) {
                        val count = input.read(request, read, 5 - read)
                        if (count < 0) throw IllegalStateException("客户端提前关闭")
                        read += count
                    }
                    output.write(if (String(request, Charsets.US_ASCII) == "ping!") "pong!".toByteArray(Charsets.US_ASCII) else "?????".toByteArray(Charsets.US_ASCII))
                    output.flush()
                }
            }.onFailure { failure[0] = it }
        }
        serverThread.start()

        // 两端的失败都要看到：只报客户端一侧，会看不出服务端拒绝的是哪一步
        var clientFailure: Throwable? = null
        var tls: Tls13Client? = null
        try {
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 20_000
                val client = Tls13Client(
                    input = BufferedInputStream(socket.getInputStream()),
                    output = BufferedOutputStream(socket.getOutputStream()),
                    clientCertificateDer = clientKey.certificateDer,
                    clientPrivateKey = clientKey.privateKey,
                )
                tls = client
                client.handshake()
                assertNotNull(client.peerCertificate())
                val exported = client.exportKeyingMaterial(AdbPairing.EXPORTER_LABEL, ByteArray(0), AdbPairing.EXPORTED_LENGTH)
                assertEquals(AdbPairing.EXPORTED_LENGTH, exported.size)
                assertArrayEquals(exported, client.exportKeyingMaterial(AdbPairing.EXPORTER_LABEL, ByteArray(0), AdbPairing.EXPORTED_LENGTH))
                client.write("ping!".toByteArray(Charsets.US_ASCII))
                val reply = ByteArrayOutputStream()
                while (reply.size() < 5) {
                    reply.write(client.read() ?: break)
                }
                assertEquals("pong!", reply.toString("UTF-8"))
            }
        } catch (t: Throwable) {
            clientFailure = t
        }
        serverThread.join(20_000)
        serverSocket.close()
        val serverFailure = failure[0]
        if (clientFailure != null || serverFailure != null) {
            val trace = tls?.handshakeTrace?.joinToString(" -> ") ?: "（客户端尚未建连）"
            throw AssertionError(
                "TLS 互通失败（服务端套件：${cipherSuite ?: "JDK 默认"}）。客户端：$clientFailure；" +
                    "握手轨迹：$trace；服务端：${describe(serverFailure)}",
                clientFailure ?: serverFailure,
            )
        }
    }

    /** 服务端只开 AES-128-GCM-SHA256（adbd 的配对端口即如此）。 */
    @Test
    fun tls13HandshakeAgainstJdkServerWithAes128() = runTlsInterop("TLS_AES_128_GCM_SHA256")

    /** 服务端按 JDK 默认顺序同时提供 1301 与 1302；客户端只声明 1301，服务端只能选 1301。 */
    @Test
    fun tls13HandshakeWhenServerOffersAes256First() = runTlsInterop(null)

    /** 把异常及其原因链压成一行，服务端的告警原因都在这里。 */
    private fun describe(failure: Throwable?): String {
        if (failure == null) return "无异常"
        val parts = mutableListOf<String>()
        var current: Throwable? = failure
        var depth = 0
        while (current != null && depth < 6) {
            parts += "${current.javaClass.simpleName}: ${current.message}"
            current = current.cause
            depth++
        }
        return parts.joinToString(" <- ")
    }

    /** shell v2 子帧（真实线格式，shell_protocol.h）：[id:1][length:4 LE][data]——r13 根因⑪修正。 */
    private fun shellV2Frame(id: Int, data: ByteArray): ByteArray {
        val frame = ByteArray(5 + data.size)
        frame[0] = id.toByte()
        frame[1] = (data.size and 0xff).toByte()
        frame[2] = ((data.size shr 8) and 0xff).toByte()
        frame[3] = ((data.size shr 16) and 0xff).toByte()
        frame[4] = ((data.size shr 24) and 0xff).toByte()
        data.copyInto(frame, 5)
        return frame
    }

    private fun writePacket(output: BufferedOutputStream, command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command).putInt(arg0).putInt(arg1).putInt(payload.size)
            .putInt(AdbConnection.checksum(payload)).putInt(command.inv()) // magic：与生产 writePacket 同源
        output.write(header.array())
        output.write(payload)
        output.flush()
    }

    private class DevicePacket(val command: Int, val arg0: Int, val arg1: Int, val payload: ByteArray)

    private fun readPacket(input: DataInputStream): DevicePacket {
        val header = ByteArray(24)
        input.readFully(header)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        buffer.int // data_check：与真实 adbd 一致不校验
        val magic = buffer.int
        // 镜像真实 adbd 双重校验（check_header + FdConnection::Read）——生产 writePacket 的 magic/长度回归钉子（复审 P1）
        check(magic == command.inv()) { "假设备读侧：magic 不匹配（command=0x%08x）——生产 writePacket 回归".format(command) }
        check(length in 0..AdbConnection.MAX_PAYLOAD) { "假设备读侧：data_length 越界 $length" }
        val payload = ByteArray(length)
        input.readFully(payload)
        return DevicePacket(command, arg0, arg1, payload)
    }

    @Test
    fun adbFramingAgainstFakeDevice() {
        val server = ServerSocket(0)
        val remoteId = 100
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { socket ->
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                    val output = BufferedOutputStream(socket.getOutputStream())
                    // open() 新语义：设备先发 CNXN（连接通道协议——客户端 CNXN 在前奏已发过）
                    writePacket(output, 0x4e584e43, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::ro.product.name=test;features=shell_v2".toByteArray())
                    val open = readPacket(input)
                    check(String(open.payload, Charsets.UTF_8) == "shell,v2,raw:id") { "OPEN 内容不符" }
                    writePacket(output, 0x59414b4f, remoteId, open.arg0, ByteArray(0))
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellV2Frame(1, "uid=2000(shell)".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellV2Frame(2, "warn".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellV2Frame(3, byteArrayOf(0)))
                    writePacket(output, 0x45534c43, remoteId, open.arg0, ByteArray(0))
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        Socket("127.0.0.1", server.localPort).use { socket ->
            socket.soTimeout = 20_000
            val connection = AdbConnection.open(socket)
            assertTrue(connection.banner.contains("shell_v2"))
            val result = connection.shell("id")
            assertEquals(0, result.exitCode)
            assertEquals("uid=2000(shell)", result.stdout)
            assertEquals("warn", result.stderr)
        }
        device.join(20_000)
        server.close()
        failure[0]?.let { throw AssertionError("模拟设备线程失败", it) }
    }

    /**
     * shell v2 子帧跨 WRTE 重组钉子（复审第三增量 P0/P2）：真实接收端语义 = 流位置
     * （ShellProtocol::Read 仅在无待续数据时读头，续段不重发头）——子帧头与数据段都可能
     * 被 WRTE 边界劈开，单帧 WRTE 也可能拼接多个子帧。此前守卫 `offset > 0` 在「本轮
     * 零完整帧消费且有半帧」时丢弃待重组字节——本测试三条路径直击：
     *  ① 数据段劈开：WRTE1 = 头 + 半段数据（offset==0 有残留——旧守卫丢字节路径）；
     *  ② 子帧头劈开：3 字节 + 2 字节跨两帧 WRTE；
     * ③ 单帧 WRTE 拼接两个完整子帧（stdout + stderr）。
     */
    @Test
    fun shellV2SubframeReassemblyAcrossWrteBoundaries() {
        val server = ServerSocket(0)
        val remoteId = 100
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { socket ->
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                    val output = BufferedOutputStream(socket.getOutputStream())
                    writePacket(output, 0x4e584e43, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::ro.product.name=test;features=shell_v2".toByteArray())
                    val open = readPacket(input)
                    check(String(open.payload, Charsets.UTF_8) == "shell,v2,raw:id") { "OPEN 内容不符" }
                    writePacket(output, 0x59414b4f, remoteId, open.arg0, ByteArray(0))
                    fun wrte(payload: ByteArray) {
                        writePacket(output, 0x45545257, remoteId, open.arg0, payload)
                        check(readPacket(input).command == 0x59414b4f)
                    }
                    // ① 数据段劈开：头完整 + 前 5 字节数据 → 下一帧 WRTE 补余下 12 字节
                    val splitData = shellV2Frame(1, "uid=2000(shell)".toByteArray())
                    wrte(splitData.copyOfRange(0, 5 + 5))
                    wrte(splitData.copyOfRange(5 + 5, splitData.size))
                    // ② 子帧头劈开：头前 3 字节与余 2 字节 + 完整数据分两帧 WRTE
                    val splitHeader = shellV2Frame(1, "gid=2000".toByteArray())
                    wrte(splitHeader.copyOfRange(0, 3))
                    wrte(splitHeader.copyOfRange(3, splitHeader.size))
                    // ③ 单帧 WRTE 拼接两个完整子帧（stdout + stderr）
                    wrte(shellV2Frame(1, "context=u:r:shell".toByteArray()) + shellV2Frame(2, "warn".toByteArray()))
                    wrte(shellV2Frame(3, byteArrayOf(0)))
                    writePacket(output, 0x45534c43, remoteId, open.arg0, ByteArray(0))
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        Socket("127.0.0.1", server.localPort).use { socket ->
            socket.soTimeout = 20_000
            val connection = AdbConnection.open(socket)
            val result = connection.shell("id")
            assertEquals(0, result.exitCode)
            assertEquals("uid=2000(shell)gid=2000context=u:r:shell", result.stdout)
            assertEquals("warn", result.stderr)
        }
        device.join(20_000)
        server.close()
        failure[0]?.let { throw AssertionError("模拟设备线程失败", it) }
    }

    /**
     * DL-029 工作包 A · 连接通道全链往返（JVM）：TLS 1.3 服务端要求客户端证书且只信任
     * 被测客户端的自签名证书（镜像 adbd「只认已配对公钥」语义），之上跑 ADB 报文——
     * 经 [WirelessAdb.shell] 驱动，覆盖 [SingleKeyX509KeyManager] 装配（替换原内存 PKCS12 路径）。
     */
    @Test
    fun connectionChannelShellRoundTripAgainstTlsDevice() {
        val clientKey = AdbKey.generate()
        val outcome = runConnectionChannelRoundTrip(trustedClientKey = clientKey, clientKey = clientKey)

        assertTrue("往返应为 Shell 结果，实际 $outcome", outcome is WirelessAdb.Outcome.Shell)
        outcome as WirelessAdb.Outcome.Shell
        assertEquals(0, outcome.exitCode)
        assertEquals("uid=2000(shell)", outcome.stdout)
        assertEquals("warn", outcome.stderr)
    }

    /**
     * C5「用户撤销授权 / 未配对」在连接通道上的语义回归：设备侧只认已配对公钥——
     * 客户端拿一把不在信任列表里的证书去连，握手必须失败（Outcome.Failed），不得伪装成功。
     */
    @Test
    fun connectionChannelRejectsClientCertificateThatIsNotPaired() {
        val paired = AdbKey.generate() // 设备侧曾配对的公钥
        val stranger = AdbKey.generate() // 撤销后/未配对时客户端手里的钥匙
        val outcome = runConnectionChannelRoundTrip(trustedClientKey = paired, clientKey = stranger)

        assertTrue("未授权客户端必须失败，实际 $outcome", outcome is WirelessAdb.Outcome.Failed)
    }

    /** TLS 1.3 + needClientAuth + 只信任指定证书的「设备」，收完一条 shell 命令后按 fake device 脚本回包。 */
    private fun runConnectionChannelRoundTrip(trustedClientKey: AdbKey, clientKey: AdbKey): WirelessAdb.Outcome {
        val serverKey = AdbKey.generate()
        val password = "server".toCharArray()
        val certificateFactory = CertificateFactory.getInstance("X.509")

        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(
                "server",
                serverKey.privateKey,
                password,
                arrayOf(certificateFactory.generateCertificate(ByteArrayInputStream(serverKey.certificateDer))),
            )
        }
        val trustStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setCertificateEntry("client", certificateFactory.generateCertificate(ByteArrayInputStream(trustedClientKey.certificateDer)))
        }
        val serverContext = SSLContext.getInstance("TLS").apply {
            init(
                KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keyStore, password) }.keyManagers,
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trustStore) }.trustManagers,
                null,
            )
        }
        // 真实协议（r7~r9 取证 + AOSP 源码）：明文 ServerSocket 收 CNXN → 回 STLS →
        // 同连接 server 模式 TLS（客户端工厂 wrap + setUseClientMode(false)）→ TLS 内设备先发 CNXN
        val server = ServerSocket(0)
        val remoteId = 100
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 20_000
                    val plainIn = DataInputStream(BufferedInputStream(raw.getInputStream()))
                    val plainOut = BufferedOutputStream(raw.getOutputStream())
                    val connect = readPacket(plainIn)
                    check(connect.arg1 == AdbConnection.MAX_PAYLOAD) { "前奏 CNXN maxdata 不符" }
                    writePacket(plainOut, 0x534c5453, 0x01000000, 0, ByteArray(0)) // STLS
                    // 真实协议：客户端须回 A_STLS echo（adbd 读线程的停止信号）。
                    // 必须对原始流精确读 24 字节——不能走 BufferedInputStream：echo 之后客户端
                    // 立即发 ClientHello，缓冲流预读会把 TLS 字节吞进缓冲区，wrap 后丢字节
                    // （真 adbd 是 ReadFdExactly 精确读，无预读）。
                    val echoHeader = ByteArray(24)
                    var echoOff = 0
                    while (echoOff < echoHeader.size) {
                        val n = raw.getInputStream().read(echoHeader, echoOff, echoHeader.size - echoOff)
                        check(n > 0) { "A_STLS echo 到来前连接已关闭" }
                        echoOff += n
                    }
                    val echoBuf = ByteBuffer.wrap(echoHeader).order(ByteOrder.LITTLE_ENDIAN)
                    val echoCommand = echoBuf.int
                    val echoArg0 = echoBuf.int
                    echoBuf.int // arg1
                    val echoLen = echoBuf.int
                    echoBuf.int // data_check
                    val echoMagic = echoBuf.int
                    check(echoCommand == 0x534c5453 && echoArg0 == 0x01000000 && echoLen == 0 && echoMagic == echoCommand.inv()) {
                        "前奏 echo 应为 A_STLS(v1)，收到 command=0x%08x".format(echoCommand)
                    }
                    val socket = serverContext.socketFactory.createSocket(raw, "127.0.0.1", raw.port, false) as SSLSocket
                    socket.use {
                        socket.useClientMode = false
                        socket.needClientAuth = true
                        socket.enabledProtocols = arrayOf("TLSv1.3")
                        socket.startHandshake()
                        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                        val output = BufferedOutputStream(socket.getOutputStream())
                        writePacket(output, 0x4e584e43, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::ro.product.name=test;features=shell_v2".toByteArray())
                    val open = readPacket(input)
                    check(String(open.payload, Charsets.UTF_8) == "shell,v2,raw:id") { "OPEN 内容不符" }
                    writePacket(output, 0x59414b4f, remoteId, open.arg0, ByteArray(0))
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellV2Frame(1, "uid=2000(shell)".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellV2Frame(2, "warn".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellV2Frame(3, byteArrayOf(0)))
                    writePacket(output, 0x45534c43, remoteId, open.arg0, ByteArray(0))
                    }
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        val store = object : AdbKeyStore {
            override fun load(): AdbKey? = clientKey
            override fun createNew(): AdbKey = clientKey
            override fun delete() = Unit
        }
        val outcome = WirelessAdb(AdbKeyManager(store)).shell("127.0.0.1", server.localPort, "id", 20_000)
        device.join(20_000)
        server.close()
        if (outcome is WirelessAdb.Outcome.Shell) failure[0]?.let { throw AssertionError("模拟设备线程失败", it) }
        return outcome
    }

    /**
     * DL-029 A · 独立设计审查 F-1：客户端 CertificateVerify 签名实例必须按密钥后端路由——
     * AndroidKeyStore 提供者族不注册通用 "RSASSA-PSS"（AOSP 注册表仅摘要专名
     * "SHA256withRSA/PSS"，参数平台固定）；软件密钥维持通用名 + 显式 PSS 参数。
     */
    @Test
    fun clientSignatureRoutingSeparatesOpaqueAndSoftwareKeys() {
        val softwareKey = AdbKey.generate().privateKey
        // 假「不透明密钥」：getEncoded()==null 是 AndroidKeyStore 不可导出密钥的平台契约
        val opaqueKey = object : java.security.PrivateKey {
            override fun getAlgorithm(): String = softwareKey.algorithm
            override fun getFormat(): String? = softwareKey.format
            override fun getEncoded(): ByteArray? = null
        }
        val client = Tls13Client(
            input = ByteArrayInputStream(ByteArray(0)), // 哑流——只测签名路由，不握手
            output = ByteArrayOutputStream(),
            clientCertificateDer = ByteArray(0),
            clientPrivateKey = softwareKey,
        )

        // 软件密钥：通用 RSASSA-PSS + 显式 salt=摘要长 参数
        val softwareSignature = client.clientSignatureFor(Tls13Client.SIG_RSA_PSS_RSAE_SHA256, softwareKey)
        assertEquals("RSASSA-PSS", softwareSignature.algorithm)
        val params = softwareSignature.parameters?.getParameterSpec(java.security.spec.PSSParameterSpec::class.java)
        assertEquals("SHA-256", params?.digestAlgorithm)
        assertEquals(32, params?.saltLength)

        // 不透明密钥：路由到平台摘要专名（JVM 上无该注册——以异常消息证明路由方向）
        try {
            client.clientSignatureFor(Tls13Client.SIG_RSA_PSS_RSAE_SHA256, opaqueKey)
            throw AssertionError("JVM 上不应存在 AndroidKeyStore 专名提供者")
        } catch (expected: java.security.NoSuchAlgorithmException) {
            assertTrue("应请求平台专名（实际：${expected.message}）", expected.message!!.contains("SHA256withRSA/PSS"))
        }

        // 名称映射逐项钉死（防漂移）
        assertEquals("SHA256withRSA/PSS", client.opaqueKeyPssName(Tls13Client.SIG_RSA_PSS_RSAE_SHA256))
        assertEquals("SHA384withRSA/PSS", client.opaqueKeyPssName(Tls13Client.SIG_RSA_PSS_RSAE_SHA384))
        assertEquals("SHA512withRSA/PSS", client.opaqueKeyPssName(Tls13Client.SIG_RSA_PSS_RSAE_SHA512))

        // PKCS1 专名在两类密钥下同名可用（专名在软件与 AndroidKeyStore 提供者中均已注册）
        assertEquals("SHA256withRSA", client.clientSignatureFor(Tls13Client.SIG_RSA_PKCS1_SHA256, opaqueKey).algorithm)
        assertEquals("SHA256withRSA", client.clientSignatureFor(Tls13Client.SIG_RSA_PKCS1_SHA256, softwareKey).algorithm)
    }

    /** DL-029 A · 审查 F-2：不透明密钥的签名算法协商收敛到授权集（SHA-256 RSA 族），无交集 fail-closed。 */
    @Test
    fun clientSignatureNegotiationConvergesToAuthorizedSetForOpaqueKeys() {
        // 服务端仅提供 SHA-384/512 族：不透明密钥协商失败（fail-closed，授权集无交集）；
        // 软件密钥按「客户端偏好 ∩ 服务端列表」协商到 384（既有行为不变）
        val sha384Only = listOf(Tls13Client.SIG_RSA_PSS_RSAE_SHA384, Tls13Client.SIG_RSA_PKCS1_SHA384)
        assertNull(Tls13Client.negotiateClientSignatureAlgorithm(sha384Only, opaqueKey = true))
        assertEquals(
            Tls13Client.SIG_RSA_PSS_RSAE_SHA384,
            Tls13Client.negotiateClientSignatureAlgorithm(sha384Only, opaqueKey = false),
        )
        // 软件密钥「无交集」时按客户端首选发出（由服务端裁决——既有行为）
        assertEquals(
            Tls13Client.SIG_RSA_PSS_RSAE_SHA256,
            Tls13Client.negotiateClientSignatureAlgorithm(emptyList(), opaqueKey = false),
        )

        // 正常面（真机 adbd 恒提供 SHA-256 RSA 族）：两者都协商到 0x0804
        assertEquals(
            Tls13Client.SIG_RSA_PSS_RSAE_SHA256,
            Tls13Client.negotiateClientSignatureAlgorithm(
                listOf(Tls13Client.SIG_RSA_PSS_RSAE_SHA256, Tls13Client.SIG_RSA_PSS_RSAE_SHA512),
                opaqueKey = true,
            ),
        )
        // 复审 F-J：不透明钥协商集不含 PKCS1（RFC 8446 §4.3.2 禁止 TLS1.3 CV 用 PKCS1）——
        // 服务端仅给 PKCS1-SHA256 → fail-closed（真机 adbd 恒提供 0x0804，正常路径不受影响）
        assertNull(
            Tls13Client.negotiateClientSignatureAlgorithm(listOf(Tls13Client.SIG_RSA_PKCS1_SHA256), opaqueKey = true),
        )
    }

    /**
     * 矩阵红灯修复钉死：服务端 CertificateVerify 验签路由（存量潜伏缺陷——验证路径
     * 曾硬编码通用名 RSASSA-PSS，Android 全版本注册表无此名称，六腿矩阵实证
     * NoSuchAlgorithmException；JVM 因 OpenJDK 注册通用名而长期掩盖）。
     * JVM 钉死回退面：平台专名不存在 → 通用名 + 显式 salt=摘要长 参数（与签名路径
     * 参数一致）；Android 取平台专名的行为由配对通道 androidTest（Conscrypt 严格
     * 校验方）+ 真实 adbd 自连矩阵裁决。
     */
    @Test
    fun serverVerifierRoutingFallsBackToGenericPssNameWithTlsCompliantSaltOnJvm() {
        val softwareKey = AdbKey.generate()
        val client = Tls13Client(
            input = ByteArrayInputStream(ByteArray(0)), // 哑流——只测验签路由，不握手
            output = ByteArrayOutputStream(),
            clientCertificateDer = ByteArray(0),
            clientPrivateKey = softwareKey.privateKey,
        )

        // PSS 验签（JVM）：回退到通用名 + salt=摘要长（TLS 1.3 §4.3.2 语义）
        val pssVerifier = client.signatureVerifier(Tls13Client.SIG_RSA_PSS_RSAE_SHA256)!!
        assertEquals("RSASSA-PSS", pssVerifier.algorithm)
        val params = pssVerifier.parameters?.getParameterSpec(java.security.spec.PSSParameterSpec::class.java)
        assertEquals("SHA-256", params?.digestAlgorithm)
        assertEquals(32, params?.saltLength)
        assertEquals("MGF1", params?.mgfAlgorithm)
        assertEquals("SHA-256", (params?.mgfParameters as? java.security.spec.MGF1ParameterSpec)?.digestAlgorithm)

        // 签名/验签参数一致性（软件密钥签名路径 × 验签路由互证）：能验过、篡改必拒
        val content = "certificate-verify-content".toByteArray()
        val signer = client.clientSignatureFor(Tls13Client.SIG_RSA_PSS_RSAE_SHA256, softwareKey.privateKey)
        signer.initSign(softwareKey.privateKey)
        signer.update(content)
        val signed = signer.sign()
        pssVerifier.initVerify(softwareKey.publicKey)
        pssVerifier.update(content)
        assertTrue("验签路由应能验证签名路径产出的 PSS 签名", pssVerifier.verify(signed))
        pssVerifier.initVerify(softwareKey.publicKey)
        pssVerifier.update(content)
        assertFalse("篡改后的签名必须被拒绝", pssVerifier.verify(signed.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }))

        // PKCS1 验签专名（两类提供者均已注册）
        assertEquals("SHA256withRSA", client.signatureVerifier(Tls13Client.SIG_RSA_PKCS1_SHA256)!!.algorithm)
        assertEquals("SHA512withRSA", client.signatureVerifier(Tls13Client.SIG_RSA_PKCS1_SHA512)!!.algorithm)

        // PSS-PSS（0x0809）走同一 PSS 验签路径（JVM 回退面可用性保持）
        assertNotNull(client.signatureVerifier(Tls13Client.SIG_RSA_PSS_PSS_SHA256))

        // 非受支持算法 fail-closed：返回 null（调用方人话断连），不抛异常
        assertNull(client.signatureVerifier(0x0303))
    }

    @Test
    fun pairingAgainstClosedPortFailsWithReason() {
        val probe = ServerSocket(0)
        val port = probe.localPort
        probe.close()
        val directory = Files.createTempDirectory("adb-key").toFile()
        try {
            val outcome = WirelessAdb(AdbKeyManager(FileAdbKeyStore(directory))).pair("127.0.0.1", port, "123456", 3_000)
            assertTrue(outcome is WirelessAdb.Outcome.Failed)
            assertTrue((outcome as WirelessAdb.Outcome.Failed).reason.isNotBlank())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun checksumIsByteSum() {
        assertEquals(0, AdbConnection.checksum(ByteArray(0)))
        assertEquals(1 + 2 + 255, AdbConnection.checksum(byteArrayOf(1, 2, 255.toByte())))
    }
}
