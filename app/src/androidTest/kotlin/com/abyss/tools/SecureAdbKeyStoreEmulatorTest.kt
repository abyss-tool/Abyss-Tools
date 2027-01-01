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
import java.security.spec.PSSParameterSpec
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

    @Test
    fun keystoreKeySignsWithRsaPssAndPkcs1() {
        val key = store.createNew()
        val content = "certificate-verify-content".toByteArray()

        // TLS 1.3 CertificateVerify 主路径：RSASSA-PSS（SHA-256 / salt 32 = 摘要长——keystore 授权约束）
        val pss = java.security.Signature.getInstance("RSASSA-PSS").apply {
            initSign(key.privateKey)
            setParameter(PSSParameterSpec("SHA-256", "MGF1", java.security.spec.MGF1ParameterSpec.SHA256, 32, 1))
            update(content)
        }
        val pssSignature = pss.sign()
        val pssVerifier = java.security.Signature.getInstance("RSASSA-PSS").apply {
            initVerify(key.publicKey)
            setParameter(PSSParameterSpec("SHA-256", "MGF1", java.security.spec.MGF1ParameterSpec.SHA256, 32, 1))
            update(content)
        }
        assertTrue("keystore 私钥的 PSS 签名应可被公钥验证", pssVerifier.verify(pssSignature))

        // 回退路径：SHA256withRSA（PKCS#1 v1.5——自签证书与算法回退所需）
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

    @Test
    fun deleteClearsEntryAndRegenerationCreatesNewIdentity() {
        val first = store.createNew()
        store.delete()
        assertEquals("删除后应按无钥处理", null, store.load())
        val second = store.createNew()
        assertNotEquals("重新生成 = 新身份（须重新配对）", first.publicKeyString, second.publicKeyString)
    }

    @Test
    fun securityLevelDescriptionIsReportedHonestly() {
        store.createNew()
        val description = store.securityLevelDescription()
        assertTrue(
            "安全等级应如实登记（TEE/STRONGBOX/SOFTWARE/HARDWARE 之一）：$description",
            description.contains("TRUSTED_ENVIRONMENT") || description.contains("STRONGBOX") ||
                description.contains("SOFTWARE") || description.contains("HARDWARE"),
        )
    }

    /**
     * 关键在机实证：keystore 不可导出私钥完成 **连接通道全链往返**——
     * Conscrypt TLS 1.3 服务端（要求客户端证书、只信任 keystore 自签证书，镜像 adbd
     * 「只认已配对公钥」语义）→ ADB 报文 → [WirelessAdb.shell] 读回 uid=2000。
     * 覆盖 [SingleKeyX509KeyManager] 装配 + keystore 私钥的 TLS RSA-PSS 代理签名。
     */
    @Test
    fun keystoreKeyCompletesConnectionChannelTlsRoundTrip() {
        val clientKey = store.createNew()
        val serverKey = AdbKey.generate()
        val outcome = runRoundTrip(trustedClientCertificateDer = clientKey.certificateDer, clientStore = store, serverKey = serverKey)

        assertTrue("keystore 密钥的连接通道往返应为 Shell，实际 $outcome", outcome is WirelessAdb.Outcome.Shell)
        outcome as WirelessAdb.Outcome.Shell
        assertEquals(0, outcome.exitCode)
        assertEquals("uid=2000(shell)", outcome.stdout)
    }

    /** 未配对语义：客户端证书不在信任面 → 握手失败（镜像「系统侧撤销授权」后的连接行为）。 */
    @Test
    fun untrustedClientCertificateIsRejectedOnConnectionChannel() {
        val stranger = SecureAdbKeyStore("$TEST_ALIAS-stranger").apply { delete() }
        try {
            val strangerKey = stranger.createNew()
            val outcome = runRoundTrip(
                trustedClientCertificateDer = AdbKey.generate().certificateDer, // 设备只信任另一位
                clientStore = stranger,
                serverKey = AdbKey.generate(),
            )
            assertTrue("未授权客户端必须失败，实际 $outcome", outcome is WirelessAdb.Outcome.Failed)
        } finally {
            stranger.delete()
        }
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
