package com.abyss.tools

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.backend.SecureAdbKeyStore
import com.abyss.tools.core.shell.wireless.AdbKey
import com.abyss.tools.core.shell.wireless.AdbConnection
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
import org.junit.Assert.assertFalse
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

    /**
     * DL-029 合并后协议安全收尾：假设备逐字段验证客户端回送的 STLS——任一字段不合法都必须在
     * TLS 握手之前拒绝（合法 AOSP 形态放行作对照）。
     */
    @Test
    fun fakeDeviceRejectsInvalidClientStlsInsteadOfStartingTls() {
        val valid = rawHeader(A_STLS, A_STLS_VERSION, 0, 0)
        runFakeDevicePrelude { raw ->
            raw.getOutputStream().apply { write(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray())); flush() }
            DataInputStream(raw.getInputStream()).readFully(ByteArray(24))
            raw.getOutputStream().apply { write(valid); flush() }
        }.let { (enteredTls, failure) ->
            assertTrue("合法 STLS 回送应放行到 TLS（实际 $failure）", enteredTls && failure == null)
        }

        val invalid = listOf(
            Triple("magic 错误", rawFrame(A_STLS, A_STLS_VERSION, 0, magic = 0), "magic 非法"),
            Triple("command 错误（A_CNXN）", rawFrame(A_CNXN, A_STLS_VERSION, 0), "客户端应回 STLS"),
            Triple("arg0 版本不符", rawFrame(A_STLS, 0, 0), "arg0 应为 A_STLS_VERSION"),
            Triple("arg1 非零", rawFrame(A_STLS, A_STLS_VERSION, 1), "arg1 应为 0"),
            Triple("负载非空", rawFrame(A_STLS, A_STLS_VERSION, 0, "x".toByteArray()), "应为空负载"),
            Triple("data_check 非零", rawFrame(A_STLS, A_STLS_VERSION, 0, dataCheck = 5), "data_check 应为 0"),
            Triple("帧头截断", valid.copyOf(23), "EOFException"),
        )
        for ((name, echo, fragment) in invalid) {
            val (enteredTls, failure) = runFakeDevicePrelude { raw ->
                raw.getOutputStream().apply { write(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray())); flush() }
                DataInputStream(raw.getInputStream()).readFully(ByteArray(24))
                raw.getOutputStream().apply { write(echo); flush() }
                if (echo.size < 24) raw.shutdownOutput() // 截断帧靠 EOF 判定，不等超时
                runCatching { raw.getInputStream().read() } // 等假设备拒绝并关闭
            }
            assertFalse("$name → 假设备不得进入 TLS 握手", enteredTls)
            assertTrue("$name → 假设备应拒绝（实际 ${failure?.javaClass?.simpleName}）", failure != null)
            assertTrue("$name → 拒绝原因应含「$fragment」，实际 $failure", failure.toString().contains(fragment))
        }
    }

    /** 客户端不回送 STLS（重发 CNXN / 直接发 ClientHello 字节 / 直接关闭）→ 假设备在 TLS 之前拒绝。 */
    @Test
    fun fakeDeviceDoesNotEnterTlsWhenClientSkipsStlsEcho() {
        val clientHello = byteArrayOf(0x16, 0x03, 0x01, 0x00, 0x28) + ByteArray(40)
        val skips = listOf(
            "重发 CNXN" to Pair({ raw: java.net.Socket -> raw.getOutputStream().apply { write(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray())); flush() } }, "客户端应回 STLS"),
            "直接发 ClientHello" to Pair({ raw: java.net.Socket -> raw.getOutputStream().apply { write(clientHello); flush() } }, "magic 非法"),
            "不发任何字节直接关闭" to Pair({ raw: java.net.Socket -> raw.shutdownOutput() }, ""),
        )
        for ((name, skip) in skips) {
            val (action, fragment) = skip
            val (enteredTls, failure) = runFakeDevicePrelude { raw ->
                raw.getOutputStream().apply { write(rawFrame(A_CNXN, AdbConnection.VERSION, AdbConnection.MAX_PAYLOAD, "host::features=shell_v2,cmd".toByteArray())); flush() }
                val stls = ByteArray(24)
                DataInputStream(raw.getInputStream()).readFully(stls)
                assertEquals("设备应先发合法 STLS", rawHeader(A_STLS, A_STLS_VERSION, 0, 0).toList(), stls.toList())
                action(raw)
                runCatching { raw.getInputStream().read() }
            }
            assertFalse("$name → 假设备不得进入 TLS 握手", enteredTls)
            assertTrue("$name → 假设备应拒绝（实际 ${failure?.javaClass?.simpleName}）", failure != null)
            assertTrue("$name → 拒绝原因应含「$fragment」，实际 $failure", failure.toString().contains(fragment))
        }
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
                    // 前奏阶段不能带缓冲读：缓冲流可能把随后的 ClientHello 一起吞进自己的缓冲区，
                    // TLS 层随后从原始 socket 读就再也读不到它，握手互等到超时（快慢设备上时序不同 → 偶发）
                    val plainIn = DataInputStream(raw.getInputStream())
                    val plainOut = BufferedOutputStream(raw.getOutputStream())
                    val connect = readPacket(plainIn)
                    check(connect.command == A_CNXN && connect.arg1 == AdbConnection.MAX_PAYLOAD) { "前奏 CNXN 不符" }
                    writePacket(plainOut, A_STLS, A_STLS_VERSION, 0, ByteArray(0)) // STLS
                    // 与真实 adbd 同序：收到客户端回的 STLS **且全字段合法** 才开始 TLS 握手，否则这 24 字节会被当成 ClientHello
                    expectStlsEcho(plainIn)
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
                    writePacket(output, 0x45545257, 100, open.arg0, shellPacket(1, "uid=2000(shell)".toByteArray()))
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, 100, open.arg0, shellPacket(3, byteArrayOf(0)))
                    // 读完客户端对最后一条 WRTE 的 OKAY 再关闭：带着未读数据关闭会触发 RST，客户端丢掉尚未读走的包
                    check(readPacket(input).command == 0x59414b4f)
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

    private class DevicePacket(val command: Int, val arg0: Int, val arg1: Int, val dataCheck: Int, val payload: ByteArray)

    /**
     * 测试侧读包，与生产 [AdbConnection] 及 adbd `check_header` + `FdConnection::Read` 同判据：
     * magic 必须等于 command ^ 0xffffffff；长度越界（含负数）必须在分配负载之前拦截。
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

    /**
     * 假设备对客户端回送 STLS 的判据——不再只看 command。与 adbd 收到 A_STLS 的真实路径同构并加严：
     * 帧头 magic 正确、command = A_STLS、arg0 = A_STLS_VERSION、arg1 = 0、空负载、data_check = 0
     * （AOSP `send_tls_request` 空负载帧的发出侧不变量）。任一不符即拒绝，不进入 TLS。
     */
    private fun expectStlsEcho(input: DataInputStream) {
        val echo = readPacket(input)
        check(echo.command == A_STLS) { "客户端应回 STLS，实际 0x%08x".format(echo.command) }
        check(echo.arg0 == A_STLS_VERSION) { "客户端 STLS arg0 应为 A_STLS_VERSION 0x%08x，实际 0x%08x".format(A_STLS_VERSION, echo.arg0) }
        check(echo.arg1 == 0) { "客户端 STLS arg1 应为 0，实际 0x%08x".format(echo.arg1) }
        check(echo.payload.isEmpty()) { "客户端 STLS 应为空负载，实际 ${echo.payload.size} 字节" }
        check(echo.dataCheck == 0) { "客户端 STLS data_check 应为 0（空负载帧语义），实际 0x%08x".format(echo.dataCheck) }
    }

    /** 原始 amessage 帧头（字段可任意构造——用于破坏单个字段的负例）。 */
    private fun rawHeader(command: Int, arg0: Int, arg1: Int, length: Int, dataCheck: Int = 0, magic: Int = command.inv()): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putInt(command).putInt(arg0).putInt(arg1).putInt(length).putInt(dataCheck).putInt(magic).array()

    /** 原始 amessage 帧：帧头 + 负载（data_check 默认按 AOSP 字节求和）。 */
    private fun rawFrame(command: Int, arg0: Int, arg1: Int, payload: ByteArray = ByteArray(0), dataCheck: Int = AdbConnection.checksum(payload), magic: Int = command.inv()): ByteArray =
        rawHeader(command, arg0, arg1, payload.size, dataCheck, magic) + payload

    /**
     * 假设备前奏驱动器：CNXN 校验 → 发 STLS（AOSP `send_tls_request` 形态）→ [expectStlsEcho] →
     * 通过才标记「进入 TLS」（真实假设备在此处才 createSocket + startHandshake）。
     * [clientAction] 在原始 socket 上扮演任意客户端。返回（是否进入 TLS、假设备侧失败原因）。
     */
    private fun runFakeDevicePrelude(clientAction: (java.net.Socket) -> Unit): Pair<Boolean, Throwable?> {
        val server = ServerSocket(0)
        val enteredTls = arrayOf(false)
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    raw.soTimeout = 10_000
                    val plainIn = DataInputStream(raw.getInputStream()) // 无缓冲精确读：不预读后续字节
                    val connect = readPacket(plainIn)
                    check(connect.command == A_CNXN && connect.arg1 == AdbConnection.MAX_PAYLOAD) { "前奏 CNXN 不符" }
                    raw.getOutputStream().apply { write(rawHeader(A_STLS, A_STLS_VERSION, 0, 0)); flush() }
                    expectStlsEcho(plainIn)
                    enteredTls[0] = true
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        java.net.Socket("127.0.0.1", server.localPort).use { raw -> raw.soTimeout = 10_000; clientAction(raw) }
        device.join(10_000)
        server.close()
        return enteredTls[0] to failure[0]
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

    /** 与 adbd 同格式的 shell v2 协议包：id(1) + 长度(4, 小端) + 数据。 */
    private fun shellPacket(id: Int, data: ByteArray): ByteArray =
        byteArrayOf(id.toByte()) + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).array() + data

    companion object {
        /** 测试别名——与生产别名隔离，避免触碰真实配对状态（复审 F-13 硬性要求）。 */
        private const val TEST_ALIAS: String = "test-abyss-adb-wireless"
        private const val SERVER_PASSWORD: String = "server"

        /** adb.h：A_CNXN / A_STLS 与 `A_STLS_VERSION`（A11 ↔ mainline 同值）。 */
        private const val A_CNXN: Int = 0x4e584e43
        private const val A_STLS: Int = 0x534c5453
        private const val A_STLS_VERSION: Int = 0x01000000
    }
}
