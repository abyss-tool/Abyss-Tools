package com.abyss.tools.core.shell.wireless

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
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
import org.junit.Assert.fail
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

    private fun writePacket(output: BufferedOutputStream, command: Int, arg0: Int, arg1: Int, payload: ByteArray) {
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(command).putInt(arg0).putInt(arg1).putInt(payload.size).putInt(AdbConnection.checksum(payload))
        header.putInt(command.inv()) // 与真实 adbd 一致：magic = command ^ 0xffffffff
        output.write(header.array())
        output.write(payload)
        output.flush()
    }

    @Test
    fun shellV2ReadsLengthFieldAndCoalescedOrSplitPackets() {
        // 与 adbd 同格式的 shell v2 包（id + 4 字节长度 + 数据）：
        // 第一条 stdout 包被拆在两个 ADB 包里；随后一个 ADB 包里并排三条（stdout / stderr / 退出码）
        val stdoutPacket = shellPacket(1, "hello world".toByteArray())
        val splitAt = 7
        val server = ServerSocket(0)
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 20_000
                    val input = DataInputStream(BufferedInputStream(raw.getInputStream()))
                    val output = BufferedOutputStream(raw.getOutputStream())
                    writePacket(output, 0x4e584e43, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::features=shell_v2".toByteArray())
                    val open = readPacket(input)
                    writePacket(output, 0x59414b4f, 100, open.arg0, ByteArray(0))
                    writePacket(output, 0x45545257, 100, open.arg0, stdoutPacket.copyOfRange(0, splitAt))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(
                        output, 0x45545257, 100, open.arg0,
                        stdoutPacket.copyOfRange(splitAt, stdoutPacket.size) +
                            shellPacket(2, "warn".toByteArray()) +
                            shellPacket(3, byteArrayOf(7)),
                    )
                    // 先读完客户端对最后一条 WRTE 的 OKAY 再关闭：带着未读数据关闭会触发 RST，
                    // 客户端可能丢失尚未读走的输出
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45534c43, 100, open.arg0, ByteArray(0))
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        val port = server.localPort
        val result = Socket("127.0.0.1", port).use { AdbConnection.open(it).shell("id") }
        device.join(20_000)
        server.close()
        failure[0]?.let { throw AssertionError("假设备线程失败", it) }
        assertEquals("hello world", result.stdout)
        assertEquals("warn", result.stderr)
        assertEquals(7, result.exitCode)
    }

    /** 与 adbd 同格式的 shell v2 协议包：id(1) + 长度(4, 小端) + 数据。 */
    private fun shellPacket(id: Int, data: ByteArray): ByteArray =
        byteArrayOf(id.toByte()) + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).array() + data

    private class DevicePacket(val command: Int, val arg0: Int, val arg1: Int, val dataCheck: Int, val payload: ByteArray)

    /**
     * 测试侧读包，与生产 [AdbConnection] 及 adbd `check_header` + `FdConnection::Read` 同判据：
     * magic 必须等于 command ^ 0xffffffff；长度越界（含负数）必须在**分配负载之前**拦截。
     */
    private fun readPacket(input: DataInputStream): DevicePacket {
        val header = ByteArray(24)
        input.readFully(header)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        val dataCheck = buffer.int
        val magic = buffer.int
        check(magic == command.inv()) { "包头 magic 非法：command=0x%08x magic=0x%08x".format(command, magic) }
        check(length in 0..AdbConnection.MAX_PAYLOAD) { "负载长度非法：$length（adbd 在分配前拦截）" }
        val payload = ByteArray(length)
        input.readFully(payload)
        return DevicePacket(command, arg0, arg1, dataCheck, payload)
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
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellPacket(1, "uid=2000(shell)".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellPacket(2, "warn".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, remoteId, open.arg0, shellPacket(3, byteArrayOf(0)))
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
    private fun runConnectionChannelRoundTrip(trustedClientKey: AdbKey, clientKey: AdbKey, deviceCnxnMagic: Int? = null): WirelessAdb.Outcome {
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
                    // 前奏阶段不带缓冲读：缓冲流可能把随后的 ClientHello 吞进自己的缓冲区，TLS 层就再也读不到它
                    val plainIn = DataInputStream(raw.getInputStream())
                    val plainOut = BufferedOutputStream(raw.getOutputStream())
                    val connect = readPacket(plainIn)
                    check(connect.arg1 == AdbConnection.MAX_PAYLOAD) { "前奏 CNXN maxdata 不符" }
                    writePacket(plainOut, 0x534c5453, 0x01000000, 0, ByteArray(0)) // STLS
                    // 官方客户端会回一个 STLS，adbd 收到后才开始 TLS 握手（adb.cpp A_STLS 分支）
                    expectStlsEcho(plainIn) // 全字段判据（magic / command / arg0 / arg1 / 空负载 / data_check）通过才开始 TLS
                    val socket = serverContext.socketFactory.createSocket(raw, "127.0.0.1", raw.port, false) as SSLSocket
                    socket.use {
                        socket.useClientMode = false
                        socket.needClientAuth = true
                        socket.enabledProtocols = arrayOf("TLSv1.3")
                        socket.startHandshake()
                        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                        val output = BufferedOutputStream(socket.getOutputStream())
                        if (deviceCnxnMagic == null) {
                            writePacket(output, 0x4e584e43, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::ro.product.name=test;features=shell_v2".toByteArray())
                        } else {
                            // 定向破坏：TLS 内设备 CNXN 的 magic（帧头其余字段保持合法）
                            output.write(rawFrame(0x4e584e43, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::features=shell_v2".toByteArray(), magic = deviceCnxnMagic))
                            output.flush()
                        }
                        val open = readPacket(input)
                        check(String(open.payload, Charsets.UTF_8) == "shell,v2,raw:id") { "OPEN 内容不符" }
                        writePacket(output, 0x59414b4f, remoteId, open.arg0, ByteArray(0))
                        writePacket(output, 0x45545257, remoteId, open.arg0, shellPacket(1, "uid=2000(shell)".toByteArray()))
                        check(readPacket(input).command == 0x59414b4f)
                        writePacket(output, 0x45545257, remoteId, open.arg0, shellPacket(2, "warn".toByteArray()))
                        check(readPacket(input).command == 0x59414b4f)
                        writePacket(output, 0x45545257, remoteId, open.arg0, shellPacket(3, byteArrayOf(0)))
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
    // ── DL-029 合并后协议安全收尾：入站帧严格校验 / STLS 全字段 / 假设备严格判据 ──────
    // AOSP 对照：adb.h（amessage / MAX_PAYLOAD / A_STLS*）、transport.cpp（check_header、
    // FdConnection::Read、send_packet）、adb.cpp（send_tls_request、handle_packet A_STLS 分支）。

    private val A_STLS: Int = 0x534c5453
    private val A_CNXN: Int = 0x4e584e43
    private val A_AUTH: Int = 0x48545541

    /** adb.h `A_STLS_VERSION`：`send_tls_request` 写死的版本，A11 ↔ mainline 同值。 */
    private val A_STLS_VERSION: Int = 0x01000000

    /** 原始 amessage 帧头（字段可任意构造——用于破坏单个字段的负例）。 */
    private fun rawHeader(command: Int, arg0: Int, arg1: Int, length: Int, dataCheck: Int = 0, magic: Int = command.inv()): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putInt(command).putInt(arg0).putInt(arg1).putInt(length).putInt(dataCheck).putInt(magic).array()

    /** 原始 amessage 帧：帧头 + 负载（data_check 默认按 AOSP 字节求和，与 adbd 发出侧一致）。 */
    private fun rawFrame(command: Int, arg0: Int, arg1: Int, payload: ByteArray = ByteArray(0), dataCheck: Int = AdbConnection.checksum(payload), magic: Int = command.inv()): ByteArray =
        rawHeader(command, arg0, arg1, payload.size, dataCheck, magic) + payload

    /** AOSP `send_tls_request` + `send_packet` 发出的 STLS 帧，逐字节。 */
    private fun aospStlsFrame(): ByteArray = rawHeader(A_STLS, A_STLS_VERSION, 0, 0, dataCheck = 0, magic = A_STLS.inv())

    /**
     * 假设备对客户端回送 STLS 的判据——不再只看 command。与 adbd 收到 A_STLS 的真实路径同构并加严：
     * 24 字节帧头 magic 正确（[readPacket]）、command = A_STLS、arg0 = A_STLS_VERSION、arg1 = 0、
     * 空负载、data_check = 0（空负载帧的发出侧不变量）。任一不符即拒绝，不进入 TLS。
     */
    private fun expectStlsEcho(input: DataInputStream) {
        val echo = readPacket(input)
        check(echo.command == A_STLS) { "客户端应回 STLS，实际 0x%08x".format(echo.command) }
        check(echo.arg0 == A_STLS_VERSION) { "客户端 STLS arg0 应为 A_STLS_VERSION 0x%08x，实际 0x%08x".format(A_STLS_VERSION, echo.arg0) }
        check(echo.arg1 == 0) { "客户端 STLS arg1 应为 0，实际 0x%08x".format(echo.arg1) }
        check(echo.payload.isEmpty()) { "客户端 STLS 应为空负载，实际 ${echo.payload.size} 字节" }
        check(echo.dataCheck == 0) { "客户端 STLS data_check 应为 0（空负载帧语义），实际 0x%08x".format(echo.dataCheck) }
    }

    /** 单次前奏探针的服务端观察：收到的客户端 CNXN、设备帧之后客户端发来的全部字节、客户端是否关闭了连接。 */
    private class PreludeObservation(val connect: DevicePacket, val clientBytes: ByteArray, val clientClosed: Boolean)

    /**
     * 前奏探针服务端：像 adbd 一样校验客户端 CNXN，然后发送 [serverFrame]（可任意构造），再观察客户端：
     * 合法 STLS → 应回送 24 字节 STLS 并开始 TLS；非法帧 → 不应回送任何字节并关闭连接。
     */
    private fun runPreludeProbe(
        serverFrame: ByteArray,
        signalEof: Boolean = false,
        windowMs: Int = 3_000,
        clientTimeoutMs: Long = 20_000,
    ): Pair<WirelessAdb.Outcome, PreludeObservation> {
        val server = ServerSocket(0)
        val observation = arrayOf<PreludeObservation?>(null)
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 20_000
                    val plainIn = DataInputStream(raw.getInputStream()) // 无缓冲精确读：不预读后续字节
                    val connect = readPacket(plainIn)
                    check(connect.command == A_CNXN && connect.arg1 == AdbConnection.MAX_PAYLOAD) { "前奏 CNXN 不符：0x%08x".format(connect.command) }
                    raw.getOutputStream().apply { write(serverFrame); flush() }
                    // 截断帧只有在对端关闭（EOF）之后才可判定：用半关闭把「没有更多字节了」告诉客户端
                    if (signalEof) raw.shutdownOutput()
                    // 观察窗口：合法帧时客户端会回送 echo + ClientHello；非法帧时客户端应直接关闭连接
                    raw.soTimeout = windowMs
                    val received = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var closed = false
                    try {
                        while (true) {
                            val count = plainIn.read(buffer)
                            if (count < 0) { closed = true; break }
                            received.write(buffer, 0, count)
                        }
                    } catch (expected: SocketTimeoutException) {
                        // 窗口内既无数据也未关闭：记为未关闭（由调用方判负）
                    }
                    observation[0] = PreludeObservation(connect, received.toByteArray(), closed)
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        val outcome = WirelessAdb(AdbKeyManager(singleKeyStore(AdbKey.generate()))).shell("127.0.0.1", server.localPort, "id", clientTimeoutMs)
        device.join(20_000L + windowMs)
        server.close()
        failure[0]?.let { throw AssertionError("前奏探针服务端失败", it) }
        return outcome to observation[0]!!
    }

    private fun singleKeyStore(key: AdbKey): AdbKeyStore = object : AdbKeyStore {
        override fun load(): AdbKey? = key
        override fun createNew(): AdbKey = key
        override fun delete() = Unit
    }

    private fun failedReason(outcome: WirelessAdb.Outcome): String {
        assertTrue("非法帧必须以 Failed 结束，不得伪装成 Shell 成功，实际 $outcome", outcome is WirelessAdb.Outcome.Failed)
        return (outcome as WirelessAdb.Outcome.Failed).reason
    }

    /** 服务端写入 [frame] 后（可选保持连接），对 [AdbConnection.open] 的结果做断言。 */
    private fun probeOpen(frame: ByteArray, holdOpen: Boolean = false, assertResult: (Result<String>) -> Unit) {
        val server = ServerSocket(0)
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 5_000
                    raw.getOutputStream().apply { write(frame); flush() }
                    if (holdOpen) {
                        // 保持连接直到客户端关闭（reset）或超时——两者都不算服务端失败，由调用方按断言判负
                        try { raw.getInputStream().read() } catch (expected: IOException) { }
                    }
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        val result = runCatching { Socket("127.0.0.1", server.localPort).use { AdbConnection.open(it).banner } }
        device.join(5_000)
        server.close()
        failure[0]?.let { throw AssertionError("探针服务端失败", it) }
        assertResult(result)
    }

    /** 入站帧校验（通过 AdbConnection.open 直接驱动 readPacket）：合法放行，非法各自以明确文案拒绝。 */
    @Test
    fun inboundFramesAreValidatedLikeAdbdCheckHeader() {
        // ① 合法帧（command 与 magic 对应）→ 正常读出 banner
        probeOpen(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::features=shell_v2".toByteArray())) { result ->
            assertEquals("device::features=shell_v2", result.getOrThrow())
        }
        // ② magic 错误 → 帧头非法
        probeOpen(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::x".toByteArray(), magic = 0)) { result ->
            assertTrue("$result", result.exceptionOrNull() is IOException)
            assertTrue(result.exceptionOrNull()!!.message!!.contains("magic 与 command 不匹配"))
        }
        // ③ 24 字节帧头不完整（只给 23 字节）→ 帧头不完整，不得返回空包
        probeOpen(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "device::x".toByteArray()).copyOf(23)) { result ->
            assertTrue("$result", result.exceptionOrNull() is IOException)
            assertTrue(result.exceptionOrNull()!!.message!!.contains("帧头不完整"))
        }
        // ④ length 为负数（线上 0xffffffff）→ 长度非法，按无符号报出
        probeOpen(rawHeader(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, length = -1), holdOpen = true) { result ->
            assertTrue("$result", result.exceptionOrNull() is IOException)
            val message = result.exceptionOrNull()!!.message!!
            assertTrue(message, message.contains("长度非法") && message.contains("4294967295"))
        }
        // ⑤ length 超出 AOSP MAX_PAYLOAD（1 MiB + 1）→ 在读取/分配负载之前拒绝（服务端不发负载也不关闭连接）
        probeOpen(rawHeader(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, length = AdbConnection.MAX_PAYLOAD + 1), holdOpen = true) { result ->
            assertTrue("$result", result.exceptionOrNull() is IOException)
            val message = result.exceptionOrNull()!!.message!!
            assertTrue(message, message.contains("长度非法") && message.contains("1048577"))
        }
        // ⑥ 负载不完整（声明 8 字节只给 3 字节）→ 负载不完整
        probeOpen(rawHeader(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, length = 8) + byteArrayOf(1, 2, 3)) { result ->
            assertTrue("$result", result.exceptionOrNull() is IOException)
            assertTrue(result.exceptionOrNull()!!.message!!.contains("负载不完整"))
        }
        // ⑦ 恰好 MAX_PAYLOAD 的负载仍然放行（上限是 AOSP 值，不得更严）
        probeOpen(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, ByteArray(AdbConnection.MAX_PAYLOAD))) { result ->
            assertEquals(AdbConnection.MAX_PAYLOAD, result.getOrThrow().length)
        }
    }
    /**
     * 服务端 STLS 合法（与 AOSP `send_tls_request` 逐字节一致）→ 客户端回送的 STLS 必须与 AOSP 逐字节一致，
     * 且 **只在回送之后** 才发出 TLS ClientHello；回送后不得再有第三个 STLS、不得重发 CNXN。
     */
    @Test
    fun stlsPreludeEchoesAospConformantStlsAndStartsTlsOnlyAfterEcho() {
        val (outcome, observation) = runPreludeProbe(aospStlsFrame())
        // 客户端的 CNXN：A_CNXN / A_VERSION / MAX_PAYLOAD / 特征串
        assertEquals(A_CNXN, observation.connect.command)
        assertEquals(AdbConnection.VERSION, observation.connect.arg0)
        assertEquals(AdbConnection.MAX_PAYLOAD, observation.connect.arg1)
        assertEquals("host::features=shell_v2,cmd", String(observation.connect.payload, Charsets.US_ASCII))
        // echo：恰好 24 字节，逐字段 = A_STLS / A_STLS_VERSION / 0 / 0 / 0 / command ^ 0xffffffff
        val bytes = observation.clientBytes
        assertTrue("客户端应回送 STLS 并开始 TLS，实际收到 ${bytes.size} 字节", bytes.size > 24)
        assertArrayEquals("客户端 STLS 回送必须与 AOSP send_tls_request 逐字节一致", aospStlsFrame(), bytes.copyOf(24))
        // echo 之后紧随的必须是 TLS 握手记录（0x16）+ ClientHello（0x01）——不是第三个 STLS，也不是重发的 CNXN
        val recordType = bytes[24].toInt() and 0xff
        val handshakeType = bytes[29].toInt() and 0xff
        assertEquals("echo 之后应是 TLS handshake 记录", 0x16, recordType)
        assertEquals("首条握手消息应是 ClientHello", 0x01, handshakeType)
        val recordLength = ((bytes[27].toInt() and 0xff) shl 8) or (bytes[28].toInt() and 0xff)
        val afterClientHello = bytes.size - 24 - 5 - recordLength
        assertTrue("ClientHello 之后只允许 TLS 1.3 兼容模式的 CCS 记录（0x14），不得再出现明文 ADB 帧", afterClientHello == 0 || (afterClientHello == 6 && bytes[24 + 5 + recordLength].toInt() and 0xff == 0x14))
        // 探针不回 ServerHello：客户端的 TLS 握手必须失败 → Failed（不会把只完成了前奏的连接当成可用）
        assertTrue("未完成 TLS 握手不得报成功，实际 $outcome", outcome is WirelessAdb.Outcome.Failed)
    }

    /** 服务端 STLS 任一字段不合法（或帧本身损坏）→ 回送之前拒绝；连接随后关闭，不再发出任何字节。 */
    @Test
    fun stlsPreludeRejectsMalformedServerStlsBeforeEchoing() {
        // 截断帧（帧头不满 / 负载不满）只有在对端关闭后才可判定 → signalEof = true
        val cases = listOf(
            Triple("STLS magic 错误", rawHeader(A_STLS, A_STLS_VERSION, 0, 0, magic = 0), "magic 与 command 不匹配") to false,
            Triple("STLS command 错误（A_AUTH）", rawFrame(A_AUTH, 0, 0), "期望 STLS") to false,
            Triple("STLS 版本不支持", rawHeader(A_STLS, 0, 0, 0), "STLS 版本不支持") to false,
            Triple("STLS arg1 不合法", rawHeader(A_STLS, A_STLS_VERSION, 1, 0), "arg1 应为 0") to false,
            Triple("STLS 非空 payload", rawFrame(A_STLS, A_STLS_VERSION, 0, "junk".toByteArray()), "应为空负载") to false,
            Triple("STLS data_check 不符空负载语义", rawHeader(A_STLS, A_STLS_VERSION, 0, 0, dataCheck = 5), "data_check 应为 0") to false,
            Triple("24 字节帧头不完整", aospStlsFrame().copyOf(23), "帧头不完整") to true,
            Triple("length 为负数", rawHeader(A_STLS, A_STLS_VERSION, 0, -1), "长度非法") to false,
            Triple("length 超出允许范围", rawHeader(A_STLS, A_STLS_VERSION, 0, AdbConnection.MAX_PAYLOAD + 1), "长度非法") to false,
            Triple("payload 不完整", rawHeader(A_STLS, A_STLS_VERSION, 0, 8) + byteArrayOf(1, 2, 3), "负载不完整") to true,
        )
        for ((case, signalEof) in cases) {
            val (name, frame, fragment) = case
            val (outcome, observation) = runPreludeProbe(frame, signalEof)
            val reason = failedReason(outcome)
            assertTrue("$name → 应以「$fragment」拒绝，实际：$reason", reason.contains(fragment))
            assertTrue("$name → 拒绝后不得回送 STLS 或开始 TLS，实际发出 ${observation.clientBytes.size} 字节", observation.clientBytes.isEmpty())
            assertTrue("$name → 拒绝后必须关闭连接", observation.clientClosed)
        }
    }

    /** 假设备严格判据：客户端回送的 STLS 任一字段不合法 → 以对应原因拒绝（合法帧放行作对照）。 */
    @Test
    fun fakeDeviceRejectsClientStlsEchoWithAnyInvalidField() {
        expectStlsEcho(DataInputStream(ByteArrayInputStream(aospStlsFrame()))) // 对照：AOSP 形态必须通过
        val invalid = listOf(
            Triple("magic 错误", rawFrame(A_STLS, A_STLS_VERSION, 0, magic = 0), "magic 非法"),
            Triple("command 错误（A_CNXN）", rawFrame(A_CNXN, A_STLS_VERSION, 0), "客户端应回 STLS"),
            Triple("arg0 版本不符", rawFrame(A_STLS, 0, 0), "arg0 应为 A_STLS_VERSION"),
            Triple("arg1 非零", rawFrame(A_STLS, A_STLS_VERSION, 1), "arg1 应为 0"),
            Triple("负载非空", rawFrame(A_STLS, A_STLS_VERSION, 0, "x".toByteArray()), "应为空负载"),
            Triple("data_check 非零", rawFrame(A_STLS, A_STLS_VERSION, 0, dataCheck = 5), "data_check 应为 0"),
            Triple("帧头截断", aospStlsFrame().copyOf(23), "EOFException"),
        )
        for ((name, bytes, fragment) in invalid) {
            try {
                expectStlsEcho(DataInputStream(ByteArrayInputStream(bytes)))
                fail("$name：假设备不应放行")
            } catch (expected: Exception) {
                assertTrue("$name → $expected", expected.toString().contains(fragment))
            }
        }
    }

    /**
     * 前奏必须精确消费 STLS 帧（24 字节）且**不多读**：设备把多余字节紧随 STLS 一起发出时，
     * 这些字节必须原样留给 TLS 层——TLS 把它们判为非法记录并**立即**失败；若前奏改回缓冲读，
     * 多余字节会被吞进缓冲区，TLS 层等不到任何字节，只能等到读超时。
     * 探针窗口（8s）刻意长于客户端超时（4s）：两种失败形态在此可区分。
     */
    @Test
    fun stlsPreludeReadsExactlyTheStlsFrameAndLeavesFollowingBytesToTls() {
        val marker = "NOT-TLS!".toByteArray(Charsets.US_ASCII)
        val (outcome, observation) = runPreludeProbe(aospStlsFrame() + marker, windowMs = 8_000, clientTimeoutMs = 4_000)
        assertArrayEquals("客户端仍应回送 AOSP 形态的 STLS", aospStlsFrame(), observation.clientBytes.copyOf(24))
        assertTrue("回送之后客户端应开始 TLS（ClientHello 记录）", observation.clientBytes.size > 24 && observation.clientBytes[24] == 0x16.toByte())
        val reason = failedReason(outcome)
        assertTrue("多余字节应交给 TLS 层并立即判为非法记录（不是等到超时），实际：$reason", !reason.contains("超时"))
        assertTrue("客户端应在探针窗口内以失败关闭连接，而不是等到自己的超时", observation.clientClosed)
    }

    /** 版本前向兼容：设备 STLS 的 arg0 高于本客户端已知版本时不得误拒（AOSP host 侧对 arg0 不设上限）。 */
    @Test
    fun stlsPreludeAcceptsServerStlsWithHigherVersionAndEchoesAospVersion() {
        val (outcome, observation) = runPreludeProbe(rawHeader(A_STLS, 0x02000000, 0, 0))
        assertTrue("高版本 STLS 应回送（实际收到 ${observation.clientBytes.size} 字节）", observation.clientBytes.size > 24)
        assertArrayEquals("回送恒为 A_STLS_VERSION 形态", aospStlsFrame(), observation.clientBytes.copyOf(24))
        assertTrue("探针不回 ServerHello，握手必然失败 → Failed（实际 $outcome）", outcome is WirelessAdb.Outcome.Failed)
    }

    /**
     * 客户端不回送 STLS → 假设备必须在 TLS 之前拒绝，绝不无条件进入 TLS 握手：
     *  - 重发了一个合法 CNXN（有合法 magic，但不是 STLS）；
     *  - 直接把 TLS ClientHello 字节当 echo 发出来；
     *  - 什么都不发就关闭连接。
     */
    @Test
    fun fakeDeviceDoesNotEnterTlsWhenClientSkipsStlsEcho() {
        val clientHello = byteArrayOf(0x16, 0x03, 0x01, 0x00, 0x28) + ByteArray(40)
        val skips = listOf(
            "重发 CNXN" to Pair({ raw: Socket -> raw.getOutputStream().apply { write(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray())); flush() } }, "客户端应回 STLS"),
            "直接发 ClientHello" to Pair({ raw: Socket -> raw.getOutputStream().apply { write(clientHello); flush() } }, "magic 非法"),
            "不发任何字节直接关闭" to Pair({ raw: Socket -> raw.shutdownOutput() }, ""),
        )
        for ((name, skip) in skips) {
            val (action, fragment) = skip
            val (enteredTls, failure) = runFakeDevicePrelude { raw ->
                raw.getOutputStream().apply { write(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray())); flush() }
                val stls = ByteArray(24)
                DataInputStream(raw.getInputStream()).readFully(stls)
                assertArrayEquals(aospStlsFrame(), stls) // 设备确实先发了合法 STLS
                action(raw)
                runCatching { raw.getInputStream().read() } // 等假设备拒绝并关闭（残留未读字节时可能是 RST）
            }
            assertFalse("$name → 假设备不得进入 TLS 握手", enteredTls)
            assertTrue("$name → 假设备应拒绝（实际 ${failure?.javaClass?.simpleName}）", failure != null)
            assertTrue("$name → 拒绝原因应含「$fragment」，实际 $failure", failure.toString().contains(fragment))
        }
    }

    /**
     * 假设备前奏驱动器：CNXN 校验 → 发 STLS → [expectStlsEcho] → （通过才）标记进入 TLS。
     * [clientAction] 在原始 socket 上扮演任意客户端。返回（是否进入 TLS、假设备侧失败原因）。
     */
    private fun runFakeDevicePrelude(clientAction: (Socket) -> Unit): Pair<Boolean, Throwable?> {
        val server = ServerSocket(0)
        val enteredTls = arrayOf(false)
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 10_000
                    val plainIn = DataInputStream(raw.getInputStream())
                    val connect = readPacket(plainIn)
                    check(connect.command == A_CNXN) { "前奏 CNXN 不符" }
                    raw.getOutputStream().apply { write(aospStlsFrame()); flush() }
                    expectStlsEcho(plainIn)
                    enteredTls[0] = true // 真实假设备在此处才 createSocket + startHandshake
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        Socket("127.0.0.1", server.localPort).use { raw -> raw.soTimeout = 10_000; clientAction(raw) }
        device.join(10_000)
        server.close()
        return enteredTls[0] to failure[0]
    }

    /** TLS 内设备 CNXN 同样经严格帧校验：magic 错误 → Failed（不得把坏帧当 CNXN 继续、不得报 Shell 成功）。 */
    @Test
    fun connectionChannelRejectsDeviceCnxnWithBadMagicInsideTls() {
        val clientKey = AdbKey.generate()
        val outcome = runConnectionChannelRoundTrip(trustedClientKey = clientKey, clientKey = clientKey, deviceCnxnMagic = 0)

        assertTrue("坏 magic 的设备 CNXN 必须失败，实际 $outcome", outcome is WirelessAdb.Outcome.Failed)
        assertTrue((outcome as WirelessAdb.Outcome.Failed).reason, outcome.reason.contains("magic 与 command 不匹配"))
    }
}
