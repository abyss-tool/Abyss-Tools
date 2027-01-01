package com.abyss.tools

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.abyss.tools.backend.SecureAdbKeyStore
import com.abyss.tools.core.shell.wireless.AdbKey
import com.abyss.tools.core.shell.wireless.SingleKeyX509KeyManager
import com.abyss.tools.core.shell.wireless.WirelessAdb
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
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
 * （真机台账 M7-T 项另行覆盖）。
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
        assertEquals("指数须为 65537（AndroidPubkey 硬要求）", 65537, (key.publicKey as java.security.interfaces.RSAPublicKey).publicExponent.toInt())
    }

    /**
     * 双 padding 签名验证（DL-029 A · 独立设计审查 F-1 修正后口径）：
     *  - PSS：AndroidKeyStore 提供者族不注册通用 "RSASSA-PSS"（AOSP 注册表仅摘要专名）——
     *    对 keystore 密钥必须用平台专名 **"SHA256withRSA/PSS"**（参数由平台固定）；
     *  - PKCS1：专名 "SHA256withRSA" 两类提供者均已注册。
     * keystore PSS 参数的 RFC 8446 合规性（salt=摘要长）由配对通道握手测试与真实 adbd 矩阵裁决。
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
            val wrongProvider = java.security.Signature.getInstance("RSASSA-PSS").apply {
                initSign(key.privateKey)
                update(content)
                sign()
            }
            // 某些运行时若给不透明密钥兜底成功，则说明平台注册面与本仓假设不符——如实登记为红灯
            throw AssertionError("通用 RSASSA-PSS 不应对 keystore 密钥可用（F-1 假设被证伪，须复核路由）: $wrongProvider")
        } catch (expected: Exception) {
            // 预期：InvalidKeyException / NoSuchAlgorithmException 之一（按平台实现而定）
            assertTrue(
                "预期 InvalidKeyException/NoSuchAlgorithmException（实际 ${expected.javaClass.simpleName}）",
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
     * 最终裁决仍以真实 adbd 矩阵为准）。
     */
    @Test
    fun keystoreKeyCompletesPairingChannelHandshakeAgainstConscryptServer() {
        val clientKey = store.createNew()
        val serverKey = AdbKey.generate()
        val certificateFactory = CertificateFactory.getInstance("X.509")
        val serverCertificate = certificateFactory.generateCertificate(ByteArrayInputStream(serverKey.certificateDer)) as X509Certificate

        val context = SSLContext.getInstance("TLS").apply {
            init(
                arrayOf(SingleKeyX509KeyManager("server", serverKey.privateKey, arrayOf(serverCertificate))),
                arrayOf<TrustManager>(AcceptAllTrustManager()),
                SecureRandom(),
            )
        }
        val server = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.enabledProtocols = arrayOf("TLSv1.3")
        server.needClientAuth = true // 触发 CertificateRequest → 客户端必须以 keystore 密钥签名 CV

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
            client.handshake() // 全链：ClientHello → 服务端 CertificateRequest → 客户端 CV（平台专名 PSS）
        }
        serverThread.join(20_000)
        server.close()
        failure[0]?.let { throw AssertionError("Conscrypt 服务端拒绝 keystore 客户端（CV 签名不合规——须复核平台 PSS 参数）", it) }
    }

    /** 全放行 TrustManager（仅测试服务端用——客户端证书由 needClientAuth 的校验路径裁决）。 */
    private class AcceptAllTrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
            // 服务端信任面不设限——CV 签名的密码学校验由 TLS 栈严格路径承担
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    // ── TLS 1.3 假设备（镜像 adbd：needClientAuth + 证书白名单）──────────────────

    private fun runRoundTrip(
        trustedClientCertificateDer: ByteArray,
        clientStore: SecureAdbKeyStore,
        serverKey: AdbKey,
    ): WirelessAdb.Outcome {
        val certificateFactory = CertificateFactory.getInstance("X.509")
        val trustedClient = certificateFactory.generateCertificate(ByteArrayInputStream(trustedClientCertificateDer)) as X509Certificate
        val serverCertificate = certificateFactory.generateCertificate(ByteArrayInputStream(serverKey.certificateDer)) as X509Certificate

        val context = SSLContext.getInstance("TLS").apply {
            init(
                arrayOf(SingleKeyX509KeyManager("server", serverKey.privateKey, arrayOf(serverCertificate))),
                arrayOf<TrustManager>(PinnedClientTrustManager(trustedClient)),
                SecureRandom(),
            )
        }
        val server = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        server.enabledProtocols = arrayOf("TLSv1.3")
        server.needClientAuth = true
        val failure = arrayOf<Throwable?>(null)
        val device = Thread {
            runCatching {
                server.accept().use { raw ->
                    val socket = raw as SSLSocket
                    socket.soTimeout = 20_000
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                    val output = BufferedOutputStream(socket.getOutputStream())
                    val connect = readPacket(input)
                    check(connect.arg1 == com.abyss.tools.core.shell.wireless.AdbConnection.MAX_PAYLOAD)
                    writePacket(output, 0x4e584e43, 0x01000001, com.abyss.tools.core.shell.wireless.AdbConnection.MAX_PAYLOAD, "device::ro.product.name=emu;features=shell_v2".toByteArray())
                    val open = readPacket(input)
                    check(String(open.payload, Charsets.UTF_8) == "shell,v2,raw:id") { "OPEN 内容不符" }
                    writePacket(output, 0x59414b4f, 100, open.arg0, ByteArray(0))
                    writePacket(output, 0x45545257, 100, open.arg0, byteArrayOf(1) + "uid=2000(shell)".toByteArray())
                    check(readPacket(input).command == 0x59414b4f)
                    writePacket(output, 0x45545257, 100, open.arg0, byteArrayOf(3, 0))
                    writePacket(output, 0x45534c43, 100, open.arg0, ByteArray(0))
                }
            }.onFailure { failure[0] = it }
        }
        device.start()
        val wireless = WirelessAdb(com.abyss.tools.core.shell.wireless.AdbKeyManager(clientStore))
        val outcome = wireless.shell("127.0.0.1", server.localPort, "id", 20_000)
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

    private class DevicePacket(val command: Int, val arg0: Int, val arg1: Int, val payload: ByteArray)

    private fun readPacket(input: DataInputStream): DevicePacket {
        val header = ByteArray(24)
        input.readFully(header)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int
        val arg0 = buffer.int
        val arg1 = buffer.int
        val length = buffer.int
        val payload = ByteArray(length)
        input.readFully(payload)
        return DevicePacket(command, arg0, arg1, payload)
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
        output.write(header.array())
        output.write(payload)
        output.flush()
    }

    companion object {
        /** 测试别名——与生产别名隔离，避免触碰真实配对状态。 */
        private const val TEST_ALIAS: String = "test-abyss-adb-wireless"
    }
}
