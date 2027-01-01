package com.abyss.tools

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.backend.SecureAdbKeyStore
import com.abyss.tools.core.shell.wireless.AdbKey
import com.abyss.tools.core.shell.wireless.AdbKeyManager
import com.abyss.tools.core.shell.wireless.SingleKeyX509KeyManager
import com.abyss.tools.core.shell.wireless.WirelessAdb
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * DL-029 工作包 A · [SecureAdbKeyStore]（真实 AndroidKeyStore）模拟器验证。
 *
 * **证据口径（A4 三层纪律）**：模拟器 keystore 为**软件 KeyMint**——本类通过 =
 * 「AndroidKeyStore 系统密钥库在该 API 版本可用且签名/TLS 链路成立」，**不是硬件安全模块
 * 验证**（安全等级经 [SecureAdbKeyStore.securityLevelDescription] 如实登记）；真机恒 UNTESTED
 * （真机台账 M7-T9 另行覆盖）。
 *
 * **复审 F-A 教训（在案）**：服务端 KeyManager 必须能应答 server alias——Conscrypt 服务端
 * `configureServerCertificate → setCertificate(null)` 提前返回、不配置证书 → 服务端握手必败。
 * 本类服务端一律走 `KeyManagerFactory`（PKCS12——Conscrypt 在 Android 上的注册面）或
 * 应答 server alias 的专用 KeyManager。
 */
@RunWith(AndroidJUnit4::class)
class SecureAdbKeyStoreEmulatorTest {

    private lateinit var store: SecureAdbKeyStore

    @Before
    fun setUp() {
        store = SecureAdbKeyStore(TEST_ALIAS)
        store.delete() // 每用例从干净状态开始（不碰生产别名）
    }

    @After
    fun tearDown() {
        store.delete()
    }

    @Test
    fun keystoreKeyGeneratesLoadsAndKeepsStableIdentity() {
        val key = store.createNew()
        assertTrue("公钥串应非空", key.publicKeyString.isNotEmpty())
        assertEquals("重复读取应返回同一身份", key.publicKeyString, store.load()?.publicKeyString)
        assertEquals(
            "指数须为 65537（AndroidPubkey 硬要求——生成侧 F4 钉死的互证）",
            65537,
            (key.publicKey as java.security.interfaces.RSAPublicKey).publicExponent.toInt(),
        )
        assertEquals("密钥须为 RSA", "RSA", key.privateKey.algorithm)
    }

    /**
     * 双 padding 签名验证（DL-029 A · 独立设计审查 F-1 修正后口径）：
     *  - PSS：AndroidKeyStore 提供者族不注册通用 "RSASSA-PSS"（AOSP 注册表仅摘要专名）——
     *    对 keystore 密钥必须用平台专名 **"SHA256withRSA/PSS"**（参数由平台固定）；
     *  - PKCS1：专名 "SHA256withRSA" 两类提供者均已注册。
     * keystore PSS 参数的 RFC 8446 合规性（salt=摘要长）由配对通道握手测试（本类）与
     * 真实 adbd 矩阵（WirelessSelfConnectMatrixTest）裁决。
     */
    @Test
    fun keystoreKeySignsWithPlatformPssNameAndPkcs1() {
        val key = store.createNew()
        val content = "certificate-verify-content".toByteArray()

        val pss = java.security.Signature.getInstance("SHA256withRSA/PSS").apply {
            initSign(key.privateKey)
            update(content)
        }
        val pssSignature = pss.sign()
        val pssVerifier = java.security.Signature.getInstance("SHA256withRSA/PSS").apply {
            initVerify(key.publicKey)
            update(content)
        }
        assertTrue("keystore 私钥的平台专名 PSS 签名应可被公钥验证", pssVerifier.verify(pssSignature))

        // 通用名 "RSASSA-PSS" 对不透明密钥必须不可用（F-1 负例——路由进错误提供者时 initSign 拒绝）
        try {
            val misrouted = java.security.Signature.getInstance("RSASSA-PSS").apply {
                initSign(key.privateKey)
                update(content)
                sign()
            }
            throw AssertionError("通用 RSASSA-PSS 不应对 keystore 密钥可用（F-1 假设被证伪，须复核路由）: $misrouted")
        } catch (expected: Exception) {
            assertTrue(
                "预期 InvalidKeyException/NoSuchAlgorithmException 之一（实际 ${expected.javaClass.simpleName}）",
                expected is java.security.InvalidKeyException || expected is java.security.NoSuchAlgorithmException,
            )
        }

        val pkcs1 = java.security.Signature.getInstance("SHA256withRSA").apply {
            initSign(key.privateKey)
            update(content)
        }
        val pkcs1Signature = pkcs1.sign()
        val pkcs1Verifier = java.security.Signature.getInstance("SHA256withRSA").apply {
            initVerify(key.publicKey)
            update(content)
        }
        assertTrue("keystore 私钥的 PKCS1 签名应可被公钥验证", pkcs1Verifier.verify(pkcs1Signature))
    }

    /**
     * 配对通道握手（自实现 TLS 1.3 客户端栈 × Conscrypt 服务端）：keystore 不可导出密钥
     * 完成 ClientHello → 服务端 CertificateRequest → 客户端 Certificate + CertificateVerify
     * （F-1 修正后的平台专名 PSS 签名）→ Finished 全链——由 **Conscrypt/BoringSSL 严格校验方**
     * 裁决 keystore PSS 参数的 TLS 1.3 合规性（salt 语义在 JVM 上无证明力，必须在此验；
     * 最终裁决仍以真实 adbd 矩阵为准）。服务端 KeyManager 经 KeyManagerFactory（复审 F-A）。
     */
    @Test
    fun keystoreKeyCompletesPairingChannelHandshakeAgainstConscryptServer() {
        val clientKey = store.createNew()
        val serverKey = AdbKey.generate()
        val server = tlsServer(serverKey, trustedClientCertificateDer = null, needClientAuth = true)
        val failure = arrayOf<Throwable?>(null)
        val serverThread = Thread {
            runCatching {
                server.accept().use { raw ->
                    val socket = raw as SSLSocket
                    socket.soTimeout = 20_000
                    socket.startHandshake() // 服务端 = 严格校验方：keystore CV 签名不合规即在此抛
                }
            }.onFailure { failure[0] = it }
        }
        serverThread.start()

        java.net.Socket("127.0.0.1", server.localPort).use { tcp ->
            tcp.soTimeout = 20_000
            val client = com.abyss.tools.core.shell.wireless.Tls13Client(
                input = tcp.getInputStream(),
                output = tcp.getOutputStream(),
                clientCertificateDer = clientKey.certificateDer,
                clientPrivateKey = clientKey.privateKey,
            )
            client.handshake() // 全链：ClientHello → CertificateRequest → 客户端 CV（平台专名 PSS）
        }
        serverThread.join(20_000)
        server.close()
        failure[0]?.let { throw AssertionError("Conscrypt 服务端拒绝 keystore 客户端（CV 签名不合规——须复核平台 PSS 参数）", it) }
    }

    /**
     * 关键在机实证（复审 F-B 恢复）：keystore 不可导出私钥完成 **连接通道全链往返**——
     * Conscrypt TLS 1.3 服务端（要求客户端证书、只信任 keystore 自签证书，镜像 adbd
     * 「只认已配对公钥」语义）→ ADB 报文 → [WirelessAdb.shell] 读回 uid=2000。
     * 覆盖 [SingleKeyX509KeyManager] 客户端装配 + keystore 私钥的 TLS RSA-PSS 代理签名
     * （官方背书的 JSSE 内部路径）。
     */
    @Test
    fun keystoreKeyCompletesConnectionChannelTlsRoundTrip() {
        val clientKey = store.createNew()
        val serverKey = AdbKey.generate()
        val outcome = runAdbShellAgainst(serverKey, trustedClientCertificateDer = clientKey.certificateDer, wireless = WirelessAdb(AdbKeyManager(store)))

        assertTrue("keystore 密钥的连接通道往返应为 Shell，实际 $outcome", outcome is WirelessAdb.Outcome.Shell)
        outcome as WirelessAdb.Outcome.Shell
        assertEquals(0, outcome.exitCode)
        assertEquals("uid=2000(shell)", outcome.stdout)
    }

    /** 未配对语义（F-B 恢复）：客户端证书不在信任面 → 握手失败（镜像「系统侧撤销授权」后的连接行为）。 */
    @Test
    fun untrustedClientCertificateIsRejectedOnConnectionChannel() {
        val stranger = SecureAdbKeyStore("$TEST_ALIAS-stranger").apply { delete() }
        try {
            val strangerKey = stranger.createNew()
            val outcome = runAdbShellAgainst(
                AdbKey.generate(),
                trustedClientCertificateDer = AdbKey.generate().certificateDer,
                wireless = WirelessAdb(AdbKeyManager(stranger)),
            )

            assertTrue("未授权客户端必须失败，实际 $outcome", outcome is WirelessAdb.Outcome.Failed)
        } finally {
            stranger.delete()
        }
    }

    /** 撤销与新身份（F-B 恢复）：删除 → 无钥 → 再生成 = 新身份（须重新配对）。 */
    @Test
    fun deleteClearsEntryAndRegenerationCreatesNewIdentity() {
        val first = store.createNew()
        store.delete()
        assertEquals("删除后应按无钥处理", null, store.load())
        val second = store.createNew()
        assertNotEquals("重新生成 = 新身份（须重新配对）", first.publicKeyString, second.publicKeyString)
    }

    /**
     * 安全等级如实登记（F-B 恢复 + 复审 F-M 口径）：API 31+ 应给出具体等级（TEE/STRONGBOX/
     * SOFTWARE）；API 30 平台无公开查询接口 → 如实 UNKNOWN（同样算诚实登记）。
     */
    @Test
    fun securityLevelDescriptionIsReportedHonestly() {
        store.createNew()
        val description = store.securityLevelDescription()
        val specificLevel = description.contains("TRUSTED_ENVIRONMENT") || description.contains("STRONGBOX") ||
            description.contains("SOFTWARE")
        val honestUnknownOnApi30 = android.os.Build.VERSION.SDK_INT < 31 && description.startsWith("UNKNOWN")
        assertTrue(
            "安全等级应如实登记（API 31+ = 具体等级；API 30 = 如实 UNKNOWN）：$description",
            specificLevel || honestUnknownOnApi30,
        )
    }

    // ── 服务端装配（复审 F-A：KeyManagerFactory，镜像 JVM 互通测试写法）──────────

    /** TLS 1.3 服务端：服务器证书由 KeyManagerFactory 提供；needClientAuth 时校验客户端证书。 */
    private fun tlsServer(serverKey: AdbKey, trustedClientCertificateDer: ByteArray?, needClientAuth: Boolean): SSLServerSocket {
        val certificateFactory = CertificateFactory.getInstance("X.509")
        val password = SERVER_PASSWORD.toCharArray()
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(
                "server",
                serverKey.privateKey,
                password,
                arrayOf(certificateFactory.generateCertificate(ByteArrayInputStream(serverKey.certificateDer))),
            )
        }
        val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }.keyManagers
        val trustManagers = if (trustedClientCertificateDer != null) {
            val pinned = certificateFactory.generateCertificate(ByteArrayInputStream(trustedClientCertificateDer)) as X509Certificate
            arrayOf<TrustManager>(PinnedClientTrustManager(pinned))
        } else {
            arrayOf<TrustManager>(AcceptAllTrustManager())
        }
        val context = SSLContext.getInstance("TLS").apply { init(keyManagers, trustManagers, SecureRandom()) }
        val server = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.enabledProtocols = arrayOf("TLSv1.3")
        server.needClientAuth = needClientAuth
        return server
    }

    /**
     * 假设备脚本（r7～r9 修正后的真实连接通道协议）：明文收 CNXN → 回 STLS →
     * 同连接 server 模式 TLS（wrap + setUseClientMode(false)）→ TLS 内先发 CNXN →
     * OPEN/OKAY/WRTE/CLSE 读回 uid=2000。镜像 adbd `handle_new_connection`/`send_tls_request`/
     * `adbd_wifi_secure_connect` 的时序。
     */
    private fun runAdbShellAgainst(serverKey: AdbKey, trustedClientCertificateDer: ByteArray?, wireless: WirelessAdb): WirelessAdb.Outcome {
        val certificateFactory = CertificateFactory.getInstance("X.509")
        val password = SERVER_PASSWORD.toCharArray()
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(
                "server",
                serverKey.privateKey,
                password,
                arrayOf(certificateFactory.generateCertificate(ByteArrayInputStream(serverKey.certificateDer))),
            )
        }
        val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(keyStore, password)
        }.keyManagers
        val trustManagers = if (trustedClientCertificateDer != null) {
            val pinned = certificateFactory.generateCertificate(ByteArrayInputStream(trustedClientCertificateDer)) as X509Certificate
            arrayOf<TrustManager>(PinnedClientTrustManager(pinned))
        } else {
            arrayOf<TrustManager>(AcceptAllTrustManager())
        }
        val serverContext = SSLContext.getInstance("TLS").apply { init(keyManagers, trustManagers, SecureRandom()) }
        val server = ServerSocket(0)
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 20_000
                    val plainIn = DataInputStream(BufferedInputStream(raw.getInputStream()))
                    val plainOut = BufferedOutputStream(raw.getOutputStream())
                    val connect = readPacket(plainIn)
                    check(connect.arg1 == com.abyss.tools.core.shell.wireless.AdbConnection.MAX_PAYLOAD) { "前奏 CNXN maxdata 不符" }
                    writePacket(plainOut, 0x534c5453, 0x01000000, 0, ByteArray(0)) // STLS
                    // 真实协议（adb.cpp handle_packet case A_STLS）：客户端收到 STLS 后先回发
                    // A_STLS echo 才开始 TLS——echo 是 adbd 读线程的停止信号。假设备必须先把
                    // 这 24 字节吃掉再包 TLS，否则 echo 被当成 TLS 握手记录的首字节 → 握手
                    // 即断（connection closed）。必须对原始流精确读：echo 之后客户端立即发
                    // ClientHello，缓冲流预读会吞 TLS 字节（真 adbd 是 ReadFdExactly 无预读）。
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
                        writePacket(output, 0x4e584e43, 0x01000001, com.abyss.tools.core.shell.wireless.AdbConnection.MAX_PAYLOAD, "device::ro.product.name=emu;features=shell_v2".toByteArray())
                    val open = readPacket(input)
                    check(String(open.payload, Charsets.UTF_8) == "shell,v2,raw:id") { "OPEN 内容不符" }
                    writePacket(output, 0x59414b4f, 100, open.arg0, ByteArray(0))
                    // shell v2 子帧真实线格式（shell_protocol.h）：[id:1][length:4 LE][data]
                    // ——直接 [id][data] 会被客户端解析成长度域吞进数据（stdout 前缀多 4 字节
                    // 乱码、exit 帧长度字节被当退出码）。
                    writePacket(output, 0x45545257, 100, open.arg0, shellV2Frame(1, "uid=2000(shell)".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, 100, open.arg0, shellV2Frame(3, byteArrayOf(0)))
                    writePacket(output, 0x45534c43, 100, open.arg0, ByteArray(0))
                    }
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        val port = server.localPort
        val outcome = wireless.shell("127.0.0.1", port, "id", 20_000)
        device.join(20_000)
        server.close()
        if (outcome is WirelessAdb.Outcome.Shell) failure[0]?.let { throw AssertionError("假设备线程失败", it) }
        return outcome
    }

    /** 只信任一张指定证书的 TrustManager（镜像 adbd 的已配对公钥白名单语义——不校验链）。 */
    private class PinnedClientTrustManager(private val pinned: X509Certificate) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
            if (chain.isEmpty() || !MessageDigest.isEqual(chain[0].encoded, pinned.encoded)) {
                throw java.security.cert.CertificateException("客户端证书不在配对白名单")
            }
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    /** 全放行 TrustManager（服务端信任面不设限——客户端 CV 的密码学校验由 TLS 栈承担）。 */
    private class AcceptAllTrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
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
        buffer.int // data_check
        val magic = buffer.int
        check(magic == command.inv()) { "包头 magic 非法：command=0x%08x magic=0x%08x".format(command, magic) }
        val payload = ByteArray(length)
        input.readFully(payload)
        return DevicePacket(command, arg0, arg1, payload)
    }

    /** shell v2 子帧（真实线格式，shell_protocol.h）：[id:1][length:4 LE][data]。 */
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
        header.putInt(command)
        header.putInt(arg0)
        header.putInt(arg1)
        header.putInt(payload.size)
        var sum = 0
        for (byte in payload) sum += byte.toInt() and 0xff
        header.putInt(sum)
        header.putInt(command.inv()) // 与真实 adbd 一致：magic = command ^ 0xffffffff
        output.write(header.array())
        output.write(payload)
        output.flush()
    }

    companion object {
        /** 测试别名——与生产别名隔离，避免触碰真实配对状态（复审 F-13 硬性要求）。 */
        private const val TEST_ALIAS: String = "test-abyss-adb-wireless"
        private const val SERVER_PASSWORD: String = "server"
    }
}
