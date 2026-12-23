package com.abyss.tools.feature.lantransfer.core

import java.net.InetAddress
import java.net.Socket
import java.security.Principal
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/**
 * 服务端密钥管理器：只出示唯一的一张自签名证书。
 *
 * 不经 KeyStore / KeyManagerFactory —— 软件私钥直接交给 SSLContext，
 * 少一层「密钥库类型 / 条目格式」的平台差异。
 */
class LsServerKeyManager(identity: LsIdentity) : X509ExtendedKeyManager() {
    private val key = identity.privateKey
    private val chain = arrayOf(identity.certificate)

    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = emptyArray()

    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String? = null

    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?): String? = null

    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String = ALIAS

    override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out Principal>?, engine: SSLEngine?): String = ALIAS

    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf(ALIAS)

    override fun getCertificateChain(alias: String?): Array<X509Certificate> = chain

    override fun getPrivateKey(alias: String?): java.security.PrivateKey? = key

    private companion object {
        const val ALIAS = "abyss-lantransfer"
    }
}

/** TLS 握手阶段的指纹拒绝（原因码供调用方映射人话）。 */
class LsCertificateRejectedException(val reason: Reason, message: String, cause: Throwable? = null) :
    CertificateException(message, cause) {
    enum class Reason { FINGERPRINT_MISMATCH, NOT_SELF_SIGNED, INVALID }
}

/**
 * 客户端信任管理器：指纹固定。
 *
 * 对端用自签名证书，没有可依赖的 CA —— 身份就是「证书 DER 的 SHA-256」。
 * 校验三步（全部通过才放行）：证书在有效期内 → 自签名可验证 →
 * （当 [expectedFingerprint] 非空时）指纹与发现阶段拿到的指纹一致。
 * [expectedFingerprint] 为空是「首次信任」：接受任何合法自签名证书，
 * 由页面把实际看到的指纹 [seenFingerprint] 交给用户核对。
 */
class LsPinnedTrustManager(private val expectedFingerprint: String?) : X509TrustManager {

    /** 最近一次通过校验的对端指纹。 */
    @Volatile
    var seenFingerprint: String? = null
        private set

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
        // 本工具作为服务端不校验客户端证书（LocalSend v2 不要求双向 TLS）。
        throw CertificateException("本实现不签发客户端证书")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        if (chain.isEmpty()) throw LsCertificateRejectedException(LsCertificateRejectedException.Reason.INVALID, "对端证书链为空")
        val leaf = chain[0]
        try {
            leaf.checkValidity()
        } catch (e: CertificateException) {
            throw LsCertificateRejectedException(LsCertificateRejectedException.Reason.INVALID, "对端证书不在有效期内", e)
        }
        try {
            leaf.verify(leaf.publicKey)
        } catch (e: Exception) {
            throw LsCertificateRejectedException(LsCertificateRejectedException.Reason.NOT_SELF_SIGNED, "对端证书不是合法的自签名证书", e)
        }
        val actual = LsIdentity.fingerprintOf(leaf)
        val expected = expectedFingerprint
        if (expected != null && !actual.equals(expected.trim(), ignoreCase = true)) {
            throw LsCertificateRejectedException(
                LsCertificateRejectedException.Reason.FINGERPRINT_MISMATCH,
                "对端证书指纹与它声明的不一致",
            )
        }
        seenFingerprint = actual
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/**
 * TLS 装配（纯 JCA/JSSE，无第三方库）。
 */
object LsTls {

    /**
     * 主机名校验恒真 —— 只能与 [LsPinnedTrustManager] 配套使用：对端证书
     * 没有 SAN（按 IP 互访），身份由指纹承担，主机名不承载语义。
     * 严禁在没有指纹信任管理器的 SSLContext 上单独使用本校验器。
     */
    val FINGERPRINT_ONLY_HOSTNAME_VERIFIER: HostnameVerifier = HostnameVerifier { _, _ -> true }

    fun serverContext(identity: LsIdentity): SSLContext {
        val context = SSLContext.getInstance("TLS")
        context.init(arrayOf(LsServerKeyManager(identity)), null, null)
        return context
    }

    class ClientTls(val sslContext: SSLContext, val trustManager: LsPinnedTrustManager)

    fun clientContext(expectedFingerprint: String?): ClientTls {
        val trustManager = LsPinnedTrustManager(expectedFingerprint)
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf<TrustManager>(trustManager), null)
        return ClientTls(context, trustManager)
    }

    fun openServerSocket(context: SSLContext, port: Int, backlog: Int, bind: InetAddress): SSLServerSocket {
        val socket = context.serverSocketFactory.createServerSocket(port, backlog, bind) as SSLServerSocket
        // 不要求对端出示客户端证书（LocalSend v2 客户端默认不带）。
        socket.needClientAuth = false
        socket.wantClientAuth = false
        return socket
    }

    /**
     * 最小可行自检：用 [identity] 起一个回环 TLS 服务端，再以「固定到本身份
     * 指纹」的客户端完成一次握手。通过 = 当前平台的 TLS 栈能出示这张证书。
     */
    fun selfCheck(identity: LsIdentity, timeoutMs: Long = 15_000): Result<Unit> = runCatching {
        val server = openServerSocket(serverContext(identity), 0, 1, InetAddress.getByName("127.0.0.1"))
        try {
            val port = server.localPort
            val handshakeDone = CountDownLatch(1)
            var serverError: Throwable? = null
            val acceptor = Thread({
                try {
                    val peer = server.accept() as SSLSocket
                    peer.use {
                        it.soTimeout = timeoutMs.toInt()
                        it.startHandshake()
                    }
                } catch (e: Throwable) {
                    serverError = e
                } finally {
                    handshakeDone.countDown()
                }
            }, "ls-tls-selfcheck-server").apply { isDaemon = true }
            acceptor.start()

            val clientTls = clientContext(identity.fingerprint)
            val client = clientTls.sslContext.socketFactory.createSocket("127.0.0.1", port) as SSLSocket
            client.use {
                it.soTimeout = timeoutMs.toInt()
                it.startHandshake()
            }
            if (!handshakeDone.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                throw LsCertificateRejectedException(LsCertificateRejectedException.Reason.INVALID, "TLS 自检超时")
            }
            serverError?.let { throw it }
            check(clientTls.trustManager.seenFingerprint == identity.fingerprint) { "TLS 自检指纹不一致" }
        } finally {
            server.close()
        }
    }
}
