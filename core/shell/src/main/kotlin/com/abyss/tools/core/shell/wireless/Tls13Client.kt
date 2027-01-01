package com.abyss.tools.core.shell.wireless

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PSSParameterSpec
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 只为 adb 无线调试配对准备的最小 TLS 1.3 客户端（RFC 8446）。
 *
 * 为什么自己写：adb 配对把 TLS 导出密钥材料（`SSL_export_keying_material`）拼进
 * 配对密码，而 Java 公开接口拿不到这段材料；本仓不捆绑原生库，所以在应用内
 * 自己完成一次 TLS 1.3 握手，顺便拿到导出材料。握手之后的连接（无线调试的
 * 连接端口）不需要导出材料，照旧用系统 `SSLSocket`。
 *
 * 支持范围：1-RTT、X25519、AES-128-GCM（SHA-256）、服务端要求客户端证书（RSA）。
 * 不校验服务端证书链（与 adb 客户端一致：配对的正确性由配对码的 PAKE 保证），
 * 但会校验服务端的 CertificateVerify 签名与 Finished。
 * 单测用 JDK 自带的 TLS 1.3 服务端做对端核对握手流程，密钥调度用 RFC 8448 向量核对。
 */
class Tls13Client(
    private val input: InputStream,
    private val output: OutputStream,
    private val clientCertificateDer: ByteArray,
    private val clientPrivateKey: PrivateKey,
    private val random: SecureRandom = SecureRandom(),
) : ExportingChannel {

    /** 握手消息的原文流；摘要按需对整段重新计算（MessageDigest.digest() 会复位，不能边算边取）。 */
    private val transcriptBytes = ByteArrayOutputStream()

    private var writeKey: ByteArray? = null
    private var writeIv: ByteArray? = null
    private var readKey: ByteArray? = null
    private var readIv: ByteArray? = null
    private var writeSequence = 0L
    private var readSequence = 0L

    private var exporterMasterSecret: ByteArray? = null
    private var serverCertificateDer: ByteArray? = null
    private var serverSignatureAlgorithms: List<Int> = emptyList()

    /** 已解密但还没被读走的应用数据。 */
    private var pending = ByteArray(0)

    /** 收到的握手消息字节流（可能跨多条记录）。 */
    private val handshakeBuffer = ByteArrayOutputStream()

    /** 握手轨迹（只记消息类型与长度，不记内容）；供测试在失败时说明卡在哪一步。 */
    internal val handshakeTrace: MutableList<String> = mutableListOf()

    var cipherSuite: Int = 0
        private set

    fun handshake() {
        val clientRandom = ByteArray(32).also { random.nextBytes(it) }
        val sessionId = ByteArray(32).also { random.nextBytes(it) }
        val xPrivate = X25519.generatePrivate(random)
        val xPublic = X25519.scalarMult(xPrivate, X25519.basePoint())

        val clientHello = buildClientHello(clientRandom, sessionId, xPublic)
        updateTranscript(clientHello)
        writeRecord(RECORD_HANDSHAKE, clientHello)
        handshakeTrace += "send ClientHello ${clientHello.size}"

        val serverHello = readHandshakeMessage()
        if (typeOf(serverHello) != HANDSHAKE_SERVER_HELLO) {
            throw IOException("TLS 握手失败：期望 ServerHello，实际类型 ${typeOf(serverHello)}")
        }
        val hello = parseServerHello(serverHello)
        if (hello.random.contentEquals(HELLO_RETRY_REQUEST_MAGIC)) {
            throw IOException("TLS 握手失败：服务端要求重新协商，本实现不支持")
        }
        updateTranscript(serverHello)
        // 本实现的密钥调度与摘要全程 SHA-256，只协商 AES-128-GCM-SHA256；其它套件直接拒绝
        if (cipherSuite != CIPHER_AES_128_GCM) {
            throw IOException("TLS 握手失败：服务端选择的密码套件不受支持（0x%04x）".format(cipherSuite))
        }
        handshakeTrace += "recv ServerHello cipher=0x%04x".format(cipherSuite)
        val sharedSecret = X25519.scalarMult(xPrivate, hello.keyShare)

        val earlySecret = Hkdf.extract(ByteArray(0), ByteArray(Hkdf.HASH_LENGTH))
        val derivedSecret = Hkdf.deriveSecret(earlySecret, "derived", Hkdf.sha256Empty())
        val handshakeSecret = Hkdf.extract(derivedSecret, sharedSecret)
        val helloHash = snapshotTranscript()
        val clientHandshakeSecret = Hkdf.deriveSecret(handshakeSecret, "c hs traffic", helloHash)
        val serverHandshakeSecret = Hkdf.deriveSecret(handshakeSecret, "s hs traffic", helloHash)
        installKeys(read = true, secret = serverHandshakeSecret)
        installKeys(read = false, secret = clientHandshakeSecret)

        var sawCertificate = false
        var sawCertificateVerify = false
        var sawCertificateRequest = false
        var serverFinishedHash: ByteArray? = null
        var certificateContext = ByteArray(0)
        while (serverFinishedHash == null) {
            val message = readHandshakeMessage()
            handshakeTrace += "recv ${handshakeName(typeOf(message))} ${message.size}"
            when (typeOf(message)) {
                HANDSHAKE_ENCRYPTED_EXTENSIONS -> updateTranscript(message)
                HANDSHAKE_CERTIFICATE_REQUEST -> {
                    certificateContext = parseCertificateRequest(message)
                    sawCertificateRequest = true
                    updateTranscript(message)
                }
                HANDSHAKE_CERTIFICATE -> {
                    serverCertificateDer = parseCertificate(message)
                    sawCertificate = true
                    updateTranscript(message)
                }
                HANDSHAKE_CERTIFICATE_VERIFY -> {
                    verifyServerCertificateVerify(message)
                    sawCertificateVerify = true
                    updateTranscript(message)
                }
                HANDSHAKE_FINISHED -> {
                    val expected = Hkdf.hmacSha256(finishedKey(serverHandshakeSecret), snapshotTranscript())
                    if (!expected.contentEquals(messageBody(message))) {
                        throw IOException("TLS 握手失败：服务端 Finished 校验不一致")
                    }
                    updateTranscript(message)
                    // 应用层与导出密钥都来自 ClientHello..server Finished 的摘要，须在加入客户端消息前取
                    serverFinishedHash = snapshotTranscript()
                }
                else -> throw IOException("TLS 握手失败：意外的握手消息类型 ${typeOf(message)}")
            }
        }
        if (!sawCertificate) throw IOException("TLS 握手失败：服务端没有发送证书")
        // M7 独立审查 F2：CertificateVerify 是 TLS 1.3 服务端证明身份的唯一手段——缺席即断连，不做「静默放行」
        if (!sawCertificateVerify) throw IOException("TLS 握手失败：服务端没有发送 CertificateVerify")

        if (sawCertificateRequest) {
            val certificate = handshakeMessage(HANDSHAKE_CERTIFICATE, buildClientCertificate(certificateContext))
            updateTranscript(certificate)
            writeRecord(RECORD_HANDSHAKE, certificate)
            handshakeTrace += "send Certificate ${certificate.size}"

            // 消息体必须带上 4 字节握手头（类型 + 长度），握手摘要也按带头的完整消息计算
            val certificateVerify = handshakeMessage(HANDSHAKE_CERTIFICATE_VERIFY, buildClientCertificateVerify())
            updateTranscript(certificateVerify)
            writeRecord(RECORD_HANDSHAKE, certificateVerify)
            handshakeTrace += "send CertificateVerify ${certificateVerify.size}"
        }

        val finishedHash = serverFinishedHash ?: throw IllegalStateException("握手摘要缺失")
        val masterSecret = Hkdf.extract(
            Hkdf.deriveSecret(handshakeSecret, "derived", Hkdf.sha256Empty()),
            ByteArray(Hkdf.HASH_LENGTH),
        )
        val clientApplicationSecret = Hkdf.deriveSecret(masterSecret, "c ap traffic", finishedHash)
        val serverApplicationSecret = Hkdf.deriveSecret(masterSecret, "s ap traffic", finishedHash)
        exporterMasterSecret = Hkdf.deriveSecret(masterSecret, "exp master", finishedHash)

        val finished = handshakeMessage(HANDSHAKE_FINISHED, Hkdf.hmacSha256(finishedKey(clientHandshakeSecret), snapshotTranscript()))
        updateTranscript(finished)
        writeRecord(RECORD_HANDSHAKE, finished)
        handshakeTrace += "send Finished ${finished.size}"

        installKeys(read = true, secret = serverApplicationSecret)
        installKeys(read = false, secret = clientApplicationSecret)
    }

    /**
     * RFC 8446 §7.5：exporter = HKDF-Expand-Label(Derive-Secret(Secret, label, ""), "exporter", Hash(context), L)。
     * label 按原始字节给出（adb 的标签带结尾 NUL）。
     */
    override fun exportKeyingMaterial(label: ByteArray, context: ByteArray, length: Int): ByteArray {
        val secret = exporterMasterSecret ?: throw IllegalStateException("握手尚未完成")
        val derived = Hkdf.expandLabel(secret, label, Hkdf.sha256Empty(), Hkdf.HASH_LENGTH)
        return Hkdf.expandLabel(derived, "exporter".toByteArray(Charsets.US_ASCII), Hkdf.sha256(context), length)
    }

    /** 服务端证书（DER）；握手后可读。 */
    fun peerCertificate(): ByteArray? = serverCertificateDer

    override fun write(data: ByteArray) {
        writeRecord(RECORD_APPLICATION, data)
    }

    /** 读下一段应用数据；对端正常关闭返回 null。 */
    override fun read(): ByteArray? {
        if (pending.isNotEmpty()) {
            val out = pending
            pending = ByteArray(0)
            return out
        }
        while (true) {
            val (type, plaintext) = readRecord()
            when (type) {
                RECORD_APPLICATION -> return plaintext
                RECORD_HANDSHAKE -> Unit // 会话票据、KeyUpdate 等，忽略
                RECORD_ALERT -> {
                    if (plaintext.size >= 2 && (plaintext[1].toInt() and 0xff) == ALERT_CLOSE_NOTIFY) return null
                    throw alert(plaintext)
                }
            }
        }
    }

    // ── 记录层 ──────────────────────────────────────────────────────────

    private fun installKeys(read: Boolean, secret: ByteArray) {
        val key = Hkdf.expandLabel(secret, "key", ByteArray(0), KEY_LENGTH)
        val iv = Hkdf.expandLabel(secret, "iv", ByteArray(0), IV_LENGTH)
        if (read) {
            readKey = key
            readIv = iv
            readSequence = 0L
        } else {
            writeKey = key
            writeIv = iv
            writeSequence = 0L
        }
    }

    private fun writeRecord(type: Int, payload: ByteArray) {
        val key = writeKey
        if (key == null) {
            output.write(recordHeader(type, payload.size))
            output.write(payload)
            output.flush()
            return
        }
        val inner = payload + byteArrayOf(type.toByte())
        val header = recordHeader(RECORD_APPLICATION, inner.size + TAG_LENGTH)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // 前置不变量：installKeys 在任何记录读写之前已写入 iv 与密钥，握手与收发都发生在其后
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce(writeIv!!, writeSequence)))
        cipher.updateAAD(header)
        writeSequence++
        output.write(header)
        output.write(cipher.doFinal(inner))
        output.flush()
    }

    /** 读一条记录：返回（内层类型, 明文）。ChangeCipherSpec 直接跳过；告警转异常。 */
    private fun readRecord(): Pair<Int, ByteArray> {
        while (true) {
            val header = readFully(RECORD_HEADER_LENGTH)
            val type = header[0].toInt() and 0xff
            val length = ((header[3].toInt() and 0xff) shl 8) or (header[4].toInt() and 0xff)
            if (length > MAX_RECORD_LENGTH) throw IOException("TLS 记录长度非法：$length")
            val body = readFully(length)
            if (type == RECORD_CHANGE_CIPHER) continue
            val key = readKey
            if (key == null) {
                if (type == RECORD_ALERT) throw alert(body)
                return type to body
            }
            if (type != RECORD_APPLICATION) throw IOException("TLS 握手失败：意外的记录类型 $type")
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                // 前置不变量：读密钥与读 iv 由同一次 installKeys 写入，readKey 非空时 readIv 必非空
                GCMParameterSpec(128, nonce(readIv!!, readSequence)),
            )
            cipher.updateAAD(header)
            readSequence++
            val inner = try {
                cipher.doFinal(body)
            } catch (e: Exception) {
                throw IOException("TLS 记录解密失败：与对端的密钥不一致或数据已损坏", e)
            }
            var end = inner.size - 1
            while (end >= 0 && inner[end].toInt() == 0) end--
            if (end < 0) throw IOException("TLS 记录内容为空")
            val innerType = inner[end].toInt() and 0xff
            val plaintext = inner.sliceArray(0 until end)
            if (innerType == RECORD_ALERT) throw alert(plaintext)
            return innerType to plaintext
        }
    }

    private fun alert(body: ByteArray): IOException {
        val description = if (body.size >= 2) body[1].toInt() and 0xff else -1
        return IOException("TLS 对端发送告警（代码 $description）")
    }

    private fun readHandshakeMessage(): ByteArray {
        while (true) {
            val current = handshakeBuffer.toByteArray()
            if (current.size >= HANDSHAKE_HEADER_LENGTH) {
                val length = uint24(current, 1)
                if (current.size >= HANDSHAKE_HEADER_LENGTH + length) {
                    val message = current.sliceArray(0 until HANDSHAKE_HEADER_LENGTH + length)
                    handshakeBuffer.reset()
                    handshakeBuffer.write(current, HANDSHAKE_HEADER_LENGTH + length, current.size - HANDSHAKE_HEADER_LENGTH - length)
                    return message
                }
            }
            val (type, plaintext) = readRecord()
            when (type) {
                RECORD_HANDSHAKE -> handshakeBuffer.write(plaintext)
                RECORD_APPLICATION -> pending += plaintext
                else -> Unit
            }
        }
    }

    private fun readFully(length: Int): ByteArray {
        val out = ByteArray(length)
        var position = 0
        while (position < length) {
            val read = input.read(out, position, length - position)
            if (read < 0) throw IOException("TLS 连接被对端关闭")
            position += read
        }
        return out
    }

    private fun recordHeader(type: Int, length: Int): ByteArray =
        byteArrayOf(type.toByte(), 3, 3, (length ushr 8).toByte(), length.toByte())

    private fun nonce(iv: ByteArray, sequence: Long): ByteArray {
        val out = iv.copyOf()
        for (i in 0 until 8) {
            val index = IV_LENGTH - 1 - i
            out[index] = (out[index].toInt() xor ((sequence ushr (8 * i)) and 0xff).toInt()).toByte()
        }
        return out
    }

    // ── 握手消息 ────────────────────────────────────────────────────────

    private fun updateTranscript(message: ByteArray) {
        transcriptBytes.write(message)
    }

    private fun snapshotTranscript(): ByteArray = Hkdf.sha256(transcriptBytes.toByteArray())

    /** RFC 8446 §4.4.4：verify_data 的 HMAC 密钥是流量密钥派生出的 finished_key，而不是流量密钥本身。 */
    private fun finishedKey(handshakeTrafficSecret: ByteArray): ByteArray =
        Hkdf.expandLabel(handshakeTrafficSecret, "finished", ByteArray(0), Hkdf.HASH_LENGTH)

    private fun typeOf(message: ByteArray): Int = message[0].toInt() and 0xff

    private fun handshakeName(type: Int): String = when (type) {
        HANDSHAKE_CLIENT_HELLO -> "ClientHello"
        HANDSHAKE_SERVER_HELLO -> "ServerHello"
        HANDSHAKE_ENCRYPTED_EXTENSIONS -> "EncryptedExtensions"
        HANDSHAKE_CERTIFICATE -> "Certificate"
        HANDSHAKE_CERTIFICATE_REQUEST -> "CertificateRequest"
        HANDSHAKE_CERTIFICATE_VERIFY -> "CertificateVerify"
        HANDSHAKE_FINISHED -> "Finished"
        HANDSHAKE_NEW_SESSION_TICKET -> "NewSessionTicket"
        else -> "type $type"
    }

    private fun messageBody(message: ByteArray): ByteArray = message.sliceArray(HANDSHAKE_HEADER_LENGTH until message.size)

    private fun handshakeMessage(type: Int, body: ByteArray): ByteArray {
        val header = byteArrayOf(type.toByte()) + uint24Bytes(body.size)
        return header + body
    }

    private fun uint24Bytes(value: Int): ByteArray =
        byteArrayOf((value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())

    private fun uint24(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 16) or ((bytes[offset + 1].toInt() and 0xff) shl 8) or (bytes[offset + 2].toInt() and 0xff)

    private fun uint16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    private fun buildClientHello(clientRandom: ByteArray, sessionId: ByteArray, keyShare: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(byteArrayOf(3, 3))
        body.write(clientRandom)
        body.write(sessionId.size)
        body.write(sessionId)
        // 只提供 AES-128-GCM-SHA256：密钥调度全程 SHA-256，不与 SHA-384 套件兼容
        body.write(byteArrayOf(0, 2, 0x13, 0x01))
        body.write(byteArrayOf(1, 0))

        val extensions = ByteArrayOutputStream()
        fun extension(type: Int, data: ByteArray) {
            extensions.write(type ushr 8)
            extensions.write(type and 0xff)
            extensions.write(data.size ushr 8)
            extensions.write(data.size and 0xff)
            extensions.write(data)
        }
        // ClientHello 里 supported_versions 是带 1 字节长度前缀的向量（ServerHello 里才是裸的 2 字节）
        extension(EXT_SUPPORTED_VERSIONS, byteArrayOf(0x02, 0x03, 0x04))
        extension(EXT_SUPPORTED_GROUPS, byteArrayOf(0, 2, 0x00, 0x1d))
        extension(EXT_KEY_SHARE, byteArrayOf(0, 36, 0x00, 0x1d, 0, 32) + keyShare)
        extension(EXT_SIGNATURE_ALGORITHMS, CLIENT_SIGNATURE_ALGORITHMS)
        val extensionBytes = extensions.toByteArray()
        body.write(extensionBytes.size ushr 8)
        body.write(extensionBytes.size and 0xff)
        body.write(extensionBytes)
        return handshakeMessage(HANDSHAKE_CLIENT_HELLO, body.toByteArray())
    }

    private class ServerHello(val random: ByteArray, val keyShare: ByteArray)

    private fun parseServerHello(message: ByteArray): ServerHello {
        val body = messageBody(message)
        if (body.size < 35) throw IOException("TLS 握手失败：ServerHello 过短")
        val random = body.sliceArray(2 until 34)
        var cursor = 34
        val sessionIdLength = body[cursor].toInt() and 0xff
        cursor += 1 + sessionIdLength
        if (body.size < cursor + 3) throw IOException("TLS 握手失败：ServerHello 过短")
        cipherSuite = uint16(body, cursor)
        cursor += 3
        var supportedVersion = false
        var keyShare: ByteArray? = null
        if (body.size >= cursor + 2) {
            val extensionsLength = uint16(body, cursor)
            cursor += 2
            val end = minOf(body.size, cursor + extensionsLength)
            while (cursor + 4 <= end) {
                val type = uint16(body, cursor)
                val length = uint16(body, cursor + 2)
                cursor += 4
                if (cursor + length > end) break
                val data = body.sliceArray(cursor until cursor + length)
                when (type) {
                    EXT_SUPPORTED_VERSIONS -> supportedVersion = data.contentEquals(byteArrayOf(0x03, 0x04))
                    EXT_KEY_SHARE -> if (data.size == 36 && uint16(data, 0) == GROUP_X25519) keyShare = data.sliceArray(4 until 36)
                }
                cursor += length
            }
        }
        if (!supportedVersion) throw IOException("TLS 握手失败：服务端不支持 TLS 1.3")
        return ServerHello(random, keyShare ?: throw IOException("TLS 握手失败：ServerHello 缺少 X25519 key_share"))
    }

    private fun parseCertificateRequest(message: ByteArray): ByteArray {
        val body = messageBody(message)
        if (body.isEmpty()) return ByteArray(0)
        val contextLength = body[0].toInt() and 0xff
        if (body.size < 1 + contextLength) return ByteArray(0)
        val context = body.sliceArray(1 until 1 + contextLength)
        var cursor = 1 + contextLength
        if (body.size < cursor + 2) return context
        val end = minOf(body.size, cursor + 2 + uint16(body, cursor))
        cursor += 2
        while (cursor + 4 <= end) {
            val type = uint16(body, cursor)
            val length = uint16(body, cursor + 2)
            cursor += 4
            if (cursor + length > end) break
            if (type == EXT_SIGNATURE_ALGORITHMS && length >= 2) {
                val listLength = minOf(uint16(body, cursor), length - 2)
                val algorithms = mutableListOf<Int>()
                var position = cursor + 2
                while (position + 2 <= cursor + 2 + listLength) {
                    algorithms += uint16(body, position)
                    position += 2
                }
                serverSignatureAlgorithms = algorithms
            }
            cursor += length
        }
        return context
    }

    private fun parseCertificate(message: ByteArray): ByteArray {
        val body = messageBody(message)
        if (body.isEmpty()) throw IOException("TLS 握手失败：证书消息为空")
        val contextLength = body[0].toInt() and 0xff
        var cursor = 1 + contextLength
        if (body.size < cursor + 6) throw IOException("TLS 握手失败：证书列表为空")
        cursor += 3
        val length = uint24(body, cursor)
        cursor += 3
        if (length == 0 || body.size < cursor + length) throw IOException("TLS 握手失败：证书长度不符")
        return body.sliceArray(cursor until cursor + length)
    }

    private fun verifyServerCertificateVerify(message: ByteArray) {
        val body = messageBody(message)
        if (body.size < 4) throw IOException("TLS 握手失败：CertificateVerify 过短")
        val algorithm = uint16(body, 0)
        val length = uint16(body, 2)
        if (body.size < 4 + length) throw IOException("TLS 握手失败：CertificateVerify 长度不符")
        val signature = body.sliceArray(4 until 4 + length)
        // M7 独立审查 F2：验签不做静默放行——证书未到（乱序）或不认识的签名算法一律断连（fail-closed）
        val certificate = serverCertificateDer ?: throw IOException("TLS 握手失败：CertificateVerify 早于证书到达")
        val verifier = signatureVerifier(algorithm)
            ?: throw IOException("TLS 握手失败：服务端签名算法不受支持（0x%04x）".format(algorithm))
        val publicKey = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certificate))
            .publicKey
        verifier.initVerify(publicKey)
        verifier.update(certificateVerifyContent(SERVER_CERTIFICATE_VERIFY_CONTEXT))
        if (!verifier.verify(signature)) throw IOException("TLS 握手失败：服务端证书签名校验不通过")
    }

    private fun certificateVerifyContent(context: ByteArray): ByteArray =
        ByteArray(64) { 0x20 } + context + byteArrayOf(0) + snapshotTranscript()

    /**
     * RSA 系列签名算法的验签器（本实现只与 RSA 证书的 adbd 互通；其它算法 fail-closed）。
     *
     * DL-029 矩阵红灯修复：验证路径此前一律走通用名 `"RSASSA-PSS"`——该名称在 Android
     * 提供者注册表中不存在（Conscrypt 与 AndroidKeyStore 双提供者逐行核实：API 29～36
     * 注册面仅有摘要专名，且矩阵 API 30～36 六腿实证 `NoSuchAlgorithmException`；复审
     * P3-2：API 26/27 的旧 BC 提供者未核实——但专名未命中即回退通用名，任何版本行为
     * 不劣于修复前）。JVM 既有单测因 OpenJDK 注册通用名而长期掩盖此缺陷，属存量潜伏
     * 缺陷：配对通道在 DL-029 之前从未在 Android 上真实执行过。现按签名路径（F-1）
     * 同构路由：Android 取摘要专名，JVM 回退通用名 + 显式 PSS 参数。验签只需名称
     * 存在——initVerify 用公钥，跨提供者通用，与密钥后端无关。
     */
    internal fun signatureVerifier(algorithm: Int): Signature? {
        val hash = hashOf(algorithm) ?: return null
        return if (isPkcs1(algorithm)) {
            Signature.getInstance(hash.name.replace("-", "") + "withRSA")
        } else {
            pssVerifier(algorithm, hash)
        }
    }

    /** PSS 验签的摘要专名（与 [opaqueKeyPssName] 同一注册表面；PSS-PSS 证书同按摘要取算法）。 */
    private fun pssVerifierName(algorithm: Int): String? = when (algorithm) {
        SIG_RSA_PSS_RSAE_SHA256, SIG_RSA_PSS_PSS_SHA256 -> "SHA256withRSA/PSS"
        SIG_RSA_PSS_RSAE_SHA384 -> "SHA384withRSA/PSS"
        SIG_RSA_PSS_RSAE_SHA512 -> "SHA512withRSA/PSS"
        else -> null
    }

    /** PSS 验签路由：平台专名优先（Android 注册面），JVM 回退通用名 + PSS 参数。 */
    private fun pssVerifier(algorithm: Int, hash: HashName): Signature {
        val platformName = pssVerifierName(algorithm)
        if (platformName != null) {
            try {
                return Signature.getInstance(platformName)
            } catch (expected: java.security.NoSuchAlgorithmException) {
                // 该平台不注册摘要专名（JVM）——通用名回退
            }
        }
        return pssSignature(hash)
    }

    private class HashName(val name: String, val mgf: MGF1ParameterSpec, val digestLength: Int)

    private fun hashOf(algorithm: Int): HashName? = when (algorithm) {
        SIG_RSA_PKCS1_SHA256, SIG_RSA_PSS_RSAE_SHA256, SIG_RSA_PSS_PSS_SHA256 -> HashName("SHA-256", MGF1ParameterSpec.SHA256, 32)
        SIG_RSA_PKCS1_SHA384, SIG_RSA_PSS_RSAE_SHA384 -> HashName("SHA-384", MGF1ParameterSpec.SHA384, 48)
        SIG_RSA_PKCS1_SHA512, SIG_RSA_PSS_RSAE_SHA512 -> HashName("SHA-512", MGF1ParameterSpec.SHA512, 64)
        else -> null
    }

    private fun isPkcs1(algorithm: Int): Boolean =
        algorithm == SIG_RSA_PKCS1_SHA256 || algorithm == SIG_RSA_PKCS1_SHA384 || algorithm == SIG_RSA_PKCS1_SHA512

    private fun pssSignature(hash: HashName): Signature =
        Signature.getInstance("RSASSA-PSS").apply {
            setParameter(PSSParameterSpec(hash.name, "MGF1", hash.mgf, hash.digestLength, 1))
        }

    private fun buildClientCertificate(context: ByteArray): ByteArray {
        val entry = ByteArrayOutputStream()
        entry.write(uint24Bytes(clientCertificateDer.size))
        entry.write(clientCertificateDer)
        entry.write(0)
        entry.write(0)
        val body = ByteArrayOutputStream()
        body.write(context.size)
        body.write(context)
        body.write(uint24Bytes(entry.size()))
        body.write(entry.toByteArray())
        return body.toByteArray()
    }

    private fun buildClientCertificateVerify(): ByteArray {
        // DL-029 A · 独立设计审查 F-2：不透明密钥的协商候选收敛到授权集；无交集 → fail-closed 人话。
        val opaqueKey = clientPrivateKey.encoded == null // AndroidKeyStore 契约：不可导出密钥 getEncoded() 返回 null
        val algorithm = negotiateClientSignatureAlgorithm(serverSignatureAlgorithms, opaqueKey)
            ?: throw IOException("配对通道签名协商失败：服务端不提供本密钥支持的签名算法（SHA-256 RSA 族）")
        val signature = clientSignatureFor(algorithm, clientPrivateKey)
        signature.initSign(clientPrivateKey)
        signature.update(certificateVerifyContent(CLIENT_CERTIFICATE_VERIFY_CONTEXT))
        val signed = signature.sign()
        return byteArrayOf((algorithm ushr 8).toByte(), (algorithm and 0xff).toByte(), (signed.size ushr 8).toByte(), (signed.size and 0xff).toByte()) + signed
    }

    /**
     * 客户端 CertificateVerify 签名实例（DL-029 A · 独立设计审查 F-1）：
     * **按密钥后端路由**——AndroidKeyStore 提供者族不注册通用 `"RSASSA-PSS"`
     * （AOSP 注册表仅有摘要专名 `"SHA256withRSA/PSS"` 等，PSS 参数由平台固定、
     * 应用侧不可经 PSSParameterSpec 调整）；软件密钥维持通用名 + 显式 PSS 参数。
     * keystore PSS 参数的 RFC 8446 合规性（salt = 摘要长）由真实 adbd 矩阵裁决；
     * 红灯时回退面 = rsa_pkcs1_sha256（已授权、专名已注册——但 TLS 1.3 CV 正式上
     * 不接受 PKCS1，故回退仅用于隔离定位，最终裁决以矩阵为准）。
     */
    internal fun clientSignatureFor(algorithm: Int, key: java.security.PrivateKey): Signature {
        val opaqueKey = key.encoded == null
        if (isPkcs1(algorithm)) {
            // PKCS1 专名（SHA256withRSA 等）在软件与 AndroidKeyStore 两类提供者中均已注册
            val hash = hashOf(algorithm) ?: HashName("SHA-256", MGF1ParameterSpec.SHA256, 32)
            return Signature.getInstance(hash.name.replace("-", "") + "withRSA")
        }
        return if (opaqueKey) {
            Signature.getInstance(opaqueKeyPssName(algorithm))
        } else {
            val hash = hashOf(algorithm) ?: HashName("SHA-256", MGF1ParameterSpec.SHA256, 32)
            pssSignature(hash)
        }
    }

    /** AndroidKeyStore 注册表中的 PSS 摘要专名（参数平台固定——不可用 PSSParameterSpec）。 */
    internal fun opaqueKeyPssName(algorithm: Int): String = when (algorithm) {
        SIG_RSA_PSS_RSAE_SHA256 -> "SHA256withRSA/PSS"
        SIG_RSA_PSS_RSAE_SHA384 -> "SHA384withRSA/PSS"
        SIG_RSA_PSS_RSAE_SHA512 -> "SHA512withRSA/PSS"
        else -> throw IOException("不透明密钥不支持的 PSS 算法：0x%04x".format(algorithm))
    }

    companion object {
        const val RECORD_CHANGE_CIPHER: Int = 20
        const val RECORD_ALERT: Int = 21
        const val RECORD_HANDSHAKE: Int = 22
        const val RECORD_APPLICATION: Int = 23

        const val HANDSHAKE_CLIENT_HELLO: Int = 1
        const val HANDSHAKE_SERVER_HELLO: Int = 2
        const val HANDSHAKE_ENCRYPTED_EXTENSIONS: Int = 8
        const val HANDSHAKE_CERTIFICATE: Int = 11
        const val HANDSHAKE_CERTIFICATE_REQUEST: Int = 13
        const val HANDSHAKE_CERTIFICATE_VERIFY: Int = 15
        const val HANDSHAKE_FINISHED: Int = 20
        const val HANDSHAKE_NEW_SESSION_TICKET: Int = 4

        const val EXT_SUPPORTED_GROUPS: Int = 10
        const val EXT_SIGNATURE_ALGORITHMS: Int = 13
        const val EXT_KEY_SHARE: Int = 51
        const val EXT_SUPPORTED_VERSIONS: Int = 43

        const val GROUP_X25519: Int = 0x001d
        const val CIPHER_AES_128_GCM: Int = 0x1301

        const val SIG_RSA_PKCS1_SHA256: Int = 0x0401
        const val SIG_RSA_PKCS1_SHA384: Int = 0x0501
        const val SIG_RSA_PKCS1_SHA512: Int = 0x0601
        const val SIG_RSA_PSS_RSAE_SHA256: Int = 0x0804
        const val SIG_RSA_PSS_RSAE_SHA384: Int = 0x0805
        const val SIG_RSA_PSS_RSAE_SHA512: Int = 0x0806
        const val SIG_RSA_PSS_PSS_SHA256: Int = 0x0809

        /** 客户端证书签名优先选 RSA-PSS SHA-256，其次依次放宽。 */
        val CLIENT_SIGNATURE_PREFERENCE: List<Int> = listOf(
            SIG_RSA_PSS_RSAE_SHA256,
            SIG_RSA_PSS_RSAE_SHA384,
            SIG_RSA_PSS_RSAE_SHA512,
            SIG_RSA_PKCS1_SHA256,
            SIG_RSA_PKCS1_SHA384,
            SIG_RSA_PKCS1_SHA512,
        )

        /**
         * DL-029 A · 审查 F-2 + 复审 F-J：不透明密钥（AndroidKeyStore）的协商候选——
         * 仅 rsa_pss_rsae_sha256：RFC 8446 §4.3.2 不允许 TLS 1.3 CertificateVerify 使用
         * PKCS1，把 rsa_pkcs1_sha256 放进协商集会被违规服务器诱导出不合规 CV 签名
         * （真机 adbd 恒提供 0x0804，正常路径不受影响）；PKCS1 的 padding 授权保留在
         * 生成侧仅用于隔离实验（正式 CV 协商不可达）。
         */
        val OPAQUE_KEY_SIGNATURE_ALGORITHMS: List<Int> = listOf(
            SIG_RSA_PSS_RSAE_SHA256,
        )

        /**
         * 客户端签名算法协商（审查 F-2，纯函数可单测）：
         *  - 不透明密钥：候选 = 授权集；与服务端列表无交集 → 返回 null（调用方 fail-closed 人话）；
         *  - 软件密钥：维持既有行为——无交集时按客户端首选发出（由服务端裁决）。
         */
        fun negotiateClientSignatureAlgorithm(serverList: List<Int>, opaqueKey: Boolean): Int? {
            val candidates = if (opaqueKey) OPAQUE_KEY_SIGNATURE_ALGORITHMS else CLIENT_SIGNATURE_PREFERENCE
            val negotiated = candidates.firstOrNull { it in serverList }
            return negotiated ?: if (opaqueKey) null else candidates.first()
        }

        /** ClientHello 里声明的签名算法（2 字节长度前缀 + 列表）。 */
        val CLIENT_SIGNATURE_ALGORITHMS: ByteArray = byteArrayOf(0, 12, 0x08, 0x04, 0x08, 0x05, 0x08, 0x06, 0x04, 0x01, 0x05, 0x01, 0x06, 0x01)

        const val ALERT_CLOSE_NOTIFY: Int = 0

        private const val TRANSFORMATION: String = "AES/GCM/NoPadding"
        private const val KEY_LENGTH: Int = 16
        private const val TAG_LENGTH: Int = 16
        private const val IV_LENGTH: Int = 12
        private const val RECORD_HEADER_LENGTH: Int = 5
        private const val HANDSHAKE_HEADER_LENGTH: Int = 4
        private const val MAX_RECORD_LENGTH: Int = 1 shl 15

        /** HelloRetryRequest 的固定 Random。 */
        private val HELLO_RETRY_REQUEST_MAGIC: ByteArray = hex("cf21ad74e59a6111be1d8c021e65b891c2a211167abb8c5e079e09e2c8a8339c")

        private val SERVER_CERTIFICATE_VERIFY_CONTEXT: ByteArray =
            "TLS 1.3, server CertificateVerify".toByteArray(Charsets.US_ASCII)
        private val CLIENT_CERTIFICATE_VERIFY_CONTEXT: ByteArray =
            "TLS 1.3, client CertificateVerify".toByteArray(Charsets.US_ASCII)

        fun hex(text: String): ByteArray {
            val clean = text.replace(" ", "")
            val out = ByteArray(clean.length / 2)
            for (i in out.indices) {
                out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }
    }
}
