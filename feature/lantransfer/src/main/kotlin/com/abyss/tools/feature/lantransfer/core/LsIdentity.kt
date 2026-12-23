package com.abyss.tools.feature.lantransfer.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * 设备身份：RSA-2048 密钥对 + 自签名 X.509 证书。
 *
 * 与上游 LocalSend 同一模型（`packages/core/src/crypto/cert.rs`：软件 RSA
 * 密钥、`CN=…` 无 SAN、指纹 = 证书 DER 的 SHA-256 大写十六进制）。证书由
 * 本文件的极简 DER 编码器直接构造 —— 不依赖 AndroidKeyStore，因为
 * 「AndroidKeyStore 密钥能否用于 SSLServerSocket」无法在无真机的沙箱里做
 * 最小可行验证；纯 JCA 路径则可以由 JVM 单测用真实 TLS 握手完整验证。
 *
 * 代价（如实写进规格）：私钥是软件密钥，落应用私有目录，持有该文件即可
 * 冒充本机身份。局域网互传的身份模型本来就是「指纹人工比对 + 首次信任」。
 */
class LsIdentity(
    val privateKey: PrivateKey,
    val certificate: X509Certificate,
) {
    init {
        require(privateKey.algorithm.equals("RSA", ignoreCase = true)) { "身份私钥必须是 RSA" }
    }

    /** 证书 DER（指纹的输入，也是落盘形态）。 */
    val certificateDer: ByteArray get() = certificate.encoded

    /** 指纹：证书 DER 的 SHA-256，大写十六进制（LocalSend 约定）。 */
    val fingerprint: String by lazy { fingerprintOf(certificateDer) }

    /** 私钥 PKCS#8 DER（落盘形态）。 */
    val privateKeyPkcs8: ByteArray get() = privateKey.encoded

    companion object {
        const val RSA_KEY_BITS = 2048
        const val SERIAL_BITS = 128

        /** 生成全新身份（RSA-2048）。 */
        fun generate(): LsIdentity {
            val generator = KeyPairGenerator.getInstance("RSA")
            generator.initialize(RSA_KEY_BITS, SecureRandom())
            val pair = generator.generateKeyPair()
            return fromKeyPair(pair.private, pair.public)
        }

        /** 由密钥对签发自签名证书（证书主题固定 `CN=Abyss Tools`）。 */
        fun fromKeyPair(privateKey: PrivateKey, publicKey: PublicKey, serial: BigInteger = newSerial()): LsIdentity {
            val certificate = LsSelfSignedCertificate.create(publicKey, privateKey, serial)
            return LsIdentity(privateKey, certificate)
        }

        /**
         * 从落盘字节恢复身份。fail-closed：私钥与证书不匹配、证书过期、
         * 非自签名一律抛 [LsIdentityException]（调用方按「身份损坏」处理）。
         */
        fun fromEncoded(privateKeyPkcs8: ByteArray, certificateDer: ByteArray): LsIdentity {
            try {
                val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(privateKeyPkcs8))
                val cert = parseCertificate(certificateDer)
                cert.checkValidity()
                cert.verify(cert.publicKey)
                // 私钥 ↔ 证书配对断言：用私钥签一段随机数据，再用证书公钥验签。
                val probe = ByteArray(32).also { SecureRandom().nextBytes(it) }
                val signer = Signature.getInstance("SHA256withRSA")
                signer.initSign(key)
                signer.update(probe)
                val verifier = Signature.getInstance("SHA256withRSA")
                verifier.initVerify(cert.publicKey)
                verifier.update(probe)
                if (!verifier.verify(signer.sign())) {
                    throw LsIdentityException("身份私钥与证书不匹配")
                }
                return LsIdentity(key, cert)
            } catch (e: LsIdentityException) {
                throw e
            } catch (e: Exception) {
                throw LsIdentityException("身份文件无法解析：${e.javaClass.simpleName}: ${e.message}", e)
            }
        }

        /** 证书 DER → 指纹（大写十六进制 SHA-256）。 */
        fun fingerprintOf(certificateDer: ByteArray): String =
            hexUpper(MessageDigest.getInstance("SHA-256").digest(certificateDer))

        /** 字节 → 大写十六进制（不依赖 Locale）。 */
        fun hexUpper(bytes: ByteArray): String {
            val digits = "0123456789ABCDEF"
            val out = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                out.append(digits[v ushr 4])
                out.append(digits[v and 0x0F])
            }
            return out.toString()
        }

        /** 证书 → 指纹。 */
        fun fingerprintOf(certificate: X509Certificate): String = fingerprintOf(certificate.encoded)

        fun parseCertificate(der: ByteArray): X509Certificate =
            CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate

        /** 随机正序列号（128 位，最高位置 0 保证非负）。 */
        fun newSerial(): BigInteger {
            val bytes = ByteArray(SERIAL_BITS / 8).also { SecureRandom().nextBytes(it) }
            bytes[0] = (bytes[0].toInt() and 0x7F).toByte()
            return BigInteger(bytes).abs().add(BigInteger.ONE)
        }
    }
}

class LsIdentityException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 极简 DER 编码器（只覆盖 X.509 证书用得到的那几种类型）。 */
internal class LsDerWriter {
    private val out = ByteArrayOutputStream()

    fun build(): ByteArray = out.toByteArray()

    /** 写入已经是 DER 的片段（如 SubjectPublicKeyInfo）。 */
    fun raw(bytes: ByteArray) {
        out.write(bytes)
    }

    private fun writeTag(tag: Int, content: ByteArray) {
        out.write(tag)
        val length = content.size
        if (length < 0x80) {
            out.write(length)
        } else {
            var len = length
            var lenBytes = 0
            while (len > 0) {
                lenBytes++
                len = len ushr 8
            }
            out.write(0x80 or lenBytes)
            for (i in lenBytes - 1 downTo 0) {
                out.write((length ushr (8 * i)) and 0xFF)
            }
        }
        out.write(content)
    }

    private inline fun tlv(tag: Int, block: LsDerWriter.() -> Unit) {
        val inner = LsDerWriter().apply(block).build()
        writeTag(tag, inner)
    }

    fun sequence(block: LsDerWriter.() -> Unit) = tlv(0x30, block)
    fun set(block: LsDerWriter.() -> Unit) = tlv(0x31, block)
    fun explicit(tagNo: Int, block: LsDerWriter.() -> Unit) = tlv(0xA0 or tagNo, block)
    fun integer(value: BigInteger) = writeTag(0x02, value.toByteArray())
    fun boolean(value: Boolean) = writeTag(0x01, byteArrayOf(if (value) 0xFF.toByte() else 0x00))
    fun nullValue() = writeTag(0x05, ByteArray(0))
    fun octetString(bytes: ByteArray) = writeTag(0x04, bytes)
    fun bitString(bytes: ByteArray) = writeTag(0x03, byteArrayOf(0x00) + bytes)
    fun utf8String(text: String) = writeTag(0x0C, text.toByteArray(Charsets.UTF_8))
    fun utcTime(text: String) = writeTag(0x17, text.toByteArray(Charsets.US_ASCII))
    fun generalizedTime(text: String) = writeTag(0x18, text.toByteArray(Charsets.US_ASCII))

    /** 上下文标签 [n] 的隐式 OCTET STRING（AuthorityKeyIdentifier 的 keyIdentifier）。 */
    fun implicitOctetString(n: Int, bytes: ByteArray) = writeTag(0x80 or n, bytes)

    fun oid(dotted: String) {
        val arcs = dotted.split('.').map { it.toInt() }
        val bytes = ByteArrayOutputStream()
        bytes.write(40 * arcs[0] + arcs[1])
        for (i in 2 until arcs.size) {
            var value = arcs[i]
            val stack = ArrayDeque<Int>()
            while (value > 0) {
                stack.addFirst(value and 0x7F)
                value = value ushr 7
            }
            if (stack.isEmpty()) stack.addFirst(0)
            while (stack.isNotEmpty()) {
                val b = stack.removeFirst()
                bytes.write(if (stack.isEmpty()) b else b or 0x80)
            }
        }
        writeTag(0x06, bytes.toByteArray())
    }
}

/** DER 读取（单字节标签 + 短 / 长长度），仅用于从 SPKI 里取公钥位串。 */
internal data class LsDerTlv(val tag: Int, val contentStart: Int, val contentEnd: Int) {
    companion object {
        fun parse(data: ByteArray, offset: Int): LsDerTlv {
            require(offset + 2 <= data.size) { "DER 截断" }
            val tag = data[offset].toInt() and 0xFF
            val first = data[offset + 1].toInt() and 0xFF
            val length: Int
            var header = 2
            if (first and 0x80 == 0) {
                length = first
            } else {
                val count = first and 0x7F
                require(count in 1..4 && offset + 2 + count <= data.size) { "DER 长度非法" }
                var value = 0
                for (i in 0 until count) value = (value shl 8) or (data[offset + 2 + i].toInt() and 0xFF)
                length = value
                header = 2 + count
            }
            val start = offset + header
            require(start + length <= data.size) { "DER 内容越界" }
            return LsDerTlv(tag, start, start + length)
        }
    }
}

/**
 * 自签名 X.509 v3 证书构造（SHA256withRSA）。
 *
 * 有效期 1975-01-01 ~ 2099-12-31：上游同样用超长有效期（设备时钟漂移不会
 * 让证书「尚未生效」，对端按指纹识别身份，不看有效期长短）。
 */
object LsSelfSignedCertificate {
    const val SUBJECT_CN = "Abyss Tools"

    const val OID_COMMON_NAME = "2.5.4.3"
    const val OID_SHA256_WITH_RSA = "1.2.840.113549.1.1.11"
    const val OID_BASIC_CONSTRAINTS = "2.5.29.19"
    const val OID_SUBJECT_KEY_IDENTIFIER = "2.5.29.14"
    const val OID_AUTHORITY_KEY_IDENTIFIER = "2.5.29.35"

    val NOT_BEFORE: Instant = Instant.parse("1975-01-01T00:00:00Z")
    val NOT_AFTER: Instant = Instant.parse("2099-12-31T23:59:59Z")

    private val UTC: DateTimeFormatter = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'")
    private val GENERALIZED: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss'Z'")

    fun create(
        publicKey: PublicKey,
        privateKey: PrivateKey,
        serial: BigInteger = LsIdentity.newSerial(),
        subjectCn: String = SUBJECT_CN,
        notBefore: Instant = NOT_BEFORE,
        notAfter: Instant = NOT_AFTER,
    ): X509Certificate {
        val spki = publicKey.encoded
        val keyId = MessageDigest.getInstance("SHA-1").digest(subjectPublicKeyBits(spki))

        val tbs = LsDerWriter().apply {
            sequence {
                explicit(0) { integer(BigInteger.valueOf(2)) } // version v3
                integer(serial)
                algorithmIdentifier()
                name(subjectCn) // issuer
                sequence {
                    time(notBefore)
                    time(notAfter)
                }
                name(subjectCn) // subject
                raw(spki)
                explicit(3) {
                    sequence {
                        extension(OID_BASIC_CONSTRAINTS, critical = true) {
                            sequence { boolean(true) } // CA:TRUE（上游 rcgen 默认同款）
                        }
                        extension(OID_SUBJECT_KEY_IDENTIFIER, critical = false) {
                            octetString(keyId)
                        }
                        extension(OID_AUTHORITY_KEY_IDENTIFIER, critical = false) {
                            sequence { implicitOctetString(0, keyId) }
                        }
                    }
                }
            }
        }.build()

        val signer = Signature.getInstance("SHA256withRSA")
        signer.initSign(privateKey)
        signer.update(tbs)
        val signature = signer.sign()

        val cert = LsDerWriter().apply {
            sequence {
                raw(tbs)
                algorithmIdentifier()
                bitString(signature)
            }
        }.build()
        return LsIdentity.parseCertificate(cert)
    }

    private fun LsDerWriter.algorithmIdentifier() {
        sequence {
            oid(OID_SHA256_WITH_RSA)
            nullValue()
        }
    }

    private fun LsDerWriter.name(cn: String) {
        sequence {
            set {
                sequence {
                    oid(OID_COMMON_NAME)
                    utf8String(cn)
                }
            }
        }
    }

    private fun LsDerWriter.extension(oid: String, critical: Boolean, value: LsDerWriter.() -> Unit) {
        sequence {
            oid(oid)
            if (critical) boolean(true)
            val inner = LsDerWriter().apply(value).build()
            octetString(inner)
        }
    }

    /** X.509 Time：2050 年前 UTCTime，其后 GeneralizedTime。 */
    private fun LsDerWriter.time(instant: Instant) {
        val utc = instant.atZone(ZoneOffset.UTC)
        if (utc.year < 2050) {
            utcTime(UTC.format(utc))
        } else {
            generalizedTime(GENERALIZED.format(utc))
        }
    }

    /** 从 SubjectPublicKeyInfo 取出 BIT STRING 内容（去掉标签 / 长度 / 未用位数）。 */
    private fun subjectPublicKeyBits(spki: ByteArray): ByteArray {
        val outer = LsDerTlv.parse(spki, 0)
        val algorithm = LsDerTlv.parse(spki, outer.contentStart)
        val bits = LsDerTlv.parse(spki, algorithm.contentEnd)
        require(bits.tag == 0x03) { "SPKI 公钥位串缺失" }
        return spki.copyOfRange(bits.contentStart + 1, bits.contentEnd)
    }
}

/**
 * 身份持久化（应用私有目录）：私钥 PKCS#8 + 证书 DER 两个文件，
 * 原子写（tmp → rename）。指纹跨会话稳定，对端才能把本机认成同一台设备。
 */
class LsIdentityStore(private val dir: File) {

    data class Loaded(
        val identity: LsIdentity,
        /** 身份是新生成的（首次使用 / 文件损坏后重建）。 */
        val regenerated: Boolean,
        /** 重建原因（人话），无则为 null。 */
        val note: String?,
    )

    private val keyFile: File get() = File(dir, KEY_FILE)
    private val certFile: File get() = File(dir, CERT_FILE)

    fun loadOrCreate(): Loaded {
        if (keyFile.isFile && certFile.isFile) {
            try {
                val identity = LsIdentity.fromEncoded(keyFile.readBytes(), certFile.readBytes())
                return Loaded(identity, regenerated = false, note = null)
            } catch (e: LsIdentityException) {
                // 身份损坏 → 重建并如实告知（指纹会变，对端会把它当新设备）。
                deleteQuietly()
                val identity = LsIdentity.generate()
                save(identity)
                return Loaded(identity, regenerated = true, note = "身份文件损坏，已重新生成（设备指纹已变化）")
            }
        }
        deleteQuietly()
        val identity = LsIdentity.generate()
        save(identity)
        return Loaded(identity, regenerated = true, note = null)
    }

    fun save(identity: LsIdentity) {
        check(dir.isDirectory || dir.mkdirs()) { "无法创建身份目录：$dir" }
        writeAtomic(keyFile, identity.privateKeyPkcs8)
        writeAtomic(certFile, identity.certificateDer)
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            // 个别文件系统不支持覆盖式 rename：先删旧文件再改名。
            if (target.exists() && !target.delete()) throw LsIdentityException("无法替换身份文件：${target.name}")
            if (!tmp.renameTo(target)) throw LsIdentityException("无法写入身份文件：${target.name}")
        }
    }

    private fun deleteQuietly() {
        keyFile.delete()
        certFile.delete()
    }

    companion object {
        const val DIR_NAME = "identity"
        const val KEY_FILE = "identity-key.pk8"
        const val CERT_FILE = "identity-cert.der"
    }
}
