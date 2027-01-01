package com.abyss.tools.core.shell.wireless

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Calendar
import java.util.TimeZone

/**
 * adb 客户端密钥：RSA-2048，配套一张自签名证书（TLS 1.3 客户端证书），
 * 以及 Android 公钥编码（adb_keys 里保存的就是它的 Base64）。
 *
 * 私钥由 [AdbKeyStore] 注入的存储保管（生产 = AndroidKeyStore 系统安全密钥库，密钥材料
 * 不可导出、不出安全硬件/keystore 守护进程——DL-029 工作包 A）。
 */
class AdbKey(val keyPair: KeyPair, val certificateDer: ByteArray, val certificatePem: ByteArray) {

    val privateKey: PrivateKey get() = keyPair.private
    val publicKey: PublicKey get() = keyPair.public

    /** adb 公钥串：Android 公钥编码的 Base64（设备授权列表保存的内容）。 */
    val publicKeyString: String by lazy { Base64.getEncoder().encodeToString(AndroidPubkey.encode(publicKey)) }

    companion object {
        const val KEY_BITS: Int = 2048
        const val DEFAULT_NAME: String = "AbyssTools"

        fun generate(random: SecureRandom = SecureRandom(), name: String = "AbyssTools"): AdbKey {
            val generator = KeyPairGenerator.getInstance("RSA")
            generator.initialize(KEY_BITS, random)
            return fromKeyPair(generator.generateKeyPair(), name, random)
        }

        fun fromKeyPair(keyPair: KeyPair, name: String = DEFAULT_NAME, random: SecureRandom = SecureRandom()): AdbKey {
            val certificate = X509SelfSigned.build(keyPair, name, random)
            return AdbKey(keyPair, certificate, X509SelfSigned.toPem(certificate))
        }

        /** 从 PKCS#8 私钥恢复（公钥从 RSA 私钥的模数与指数推导）。 */
        fun fromPkcs8(pkcs8: ByteArray, name: String = DEFAULT_NAME, random: SecureRandom = SecureRandom()): AdbKey {
            val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8)) as? java.security.interfaces.RSAPrivateCrtKey
                ?: throw IllegalArgumentException("不是 RSA 私钥")
            val publicKey = KeyFactory.getInstance("RSA")
                .generatePublic(java.security.spec.RSAPublicKeySpec(privateKey.modulus, privateKey.publicExponent))
            return fromKeyPair(KeyPair(publicKey, privateKey), name, random)
        }

        /**
         * 从「私钥句柄 + 既有证书」恢复（AndroidKeyStore 形态，DL-029 工作包 A）：
         * 证书由 keystore 在生成密钥时自签，直接复用（无需再走 [X509SelfSigned]——
         * 平台证书与密钥的绑定关系已建立，TLS 只要求证书可解析、携带匹配公钥）。
         */
        fun fromCertificateEntry(privateKey: PrivateKey, certificate: java.security.cert.X509Certificate): AdbKey =
            AdbKey(
                keyPair = KeyPair(certificate.publicKey, privateKey),
                certificateDer = certificate.encoded,
                certificatePem = X509SelfSigned.toPem(certificate.encoded),
            )
    }
}

/** 密钥落盘/保管位置（宿主注入，避免本包依赖 Android 存储）。 */
interface AdbKeyStore {
    fun load(): AdbKey?

    /**
     * 在本存储内生成一把新密钥并立即生效。生成位置内聚到存储实现是
     * AndroidKeyStore 迁移（DL-029 工作包 A）的必要接口变化：不可导出密钥
     * 只能在安全库内就地生成，「进程内生成再保存」的旧语义对它物理不可行。
     */
    fun createNew(): AdbKey

    /** 删除已保存的密钥（配对撤销——之后必须重新走用户配对流程）。 */
    fun delete()
}

/** 把私钥（PKCS#8 的 Base64）存在指定目录；读取失败按「没有密钥」处理，重新生成。 */
class FileAdbKeyStore(
    private val directory: java.io.File,
    private val random: SecureRandom = SecureRandom(),
) : AdbKeyStore {
    private val file: java.io.File get() = java.io.File(directory, FILE_NAME)

    override fun load(): AdbKey? {
        if (!file.exists()) return null
        return runCatching { AdbKey.fromPkcs8(Base64.getDecoder().decode(file.readBytes())) }.getOrNull() // 理由：私钥文件损坏或无法解析时按「没有可用密钥」处理，由调用方重新生成，不抛到界面
    }

    override fun createNew(): AdbKey {
        val key = AdbKey.generate(random)
        save(key)
        return key
    }

    private fun save(key: AdbKey) {
        check(directory.isDirectory || directory.mkdirs()) { "无法创建密钥目录：$directory" }
        // M7 独立审查 F3：先建空文件并收紧权限，再写内容——消除「写入内容与收紧权限」之间的默认权限窗口
        if (!file.exists()) check(file.createNewFile()) { "无法创建密钥文件：$file" }
        file.setReadable(false, false)
        file.setWritable(false, false)
        file.setExecutable(false, false)
        file.setReadable(true, true)
        file.setWritable(true, true)
        file.writeBytes(Base64.getEncoder().encode(key.privateKey.encoded))
    }

    override fun delete() {
        // DL-029：删除要么成功要么抛——不得静默保留（迁移桥以「删除后仍可读」为失败并重试；
        // 静默 false 会让损坏残留文件的擦除被误判为已收口，旧凭据字节滞留盘上）
        if (file.exists() && !file.delete()) throw java.io.IOException("旧密钥文件删除失败：$file")
    }

    companion object {
        const val FILE_NAME: String = "adbkey.pk8"
    }
}

/** 取出或生成一把密钥；已有就复用（设备授权的是公钥，换密钥等于重新配对）。 */
class AdbKeyManager(private val store: AdbKeyStore) {
    fun current(): AdbKey = store.load() ?: store.createNew()

    /** 删除密钥（撤销配对）：之后必须重新走用户配对流程（新密钥 = 新身份）。 */
    fun clear() {
        store.delete()
    }
}

/**
 * Android 公钥编码（`android_pubkey_encode`，524 字节）：
 * `{ u32 len=64, u32 n0inv, u8 n[256], u8 rr[256], u32 exponent }`，全部小端。
 * adbd 用它比对授权列表里的公钥。
 */
object AndroidPubkey {

    const val ENCODED_SIZE: Int = 524
    private const val MODULUS_BYTES: Int = 256
    private const val PUBLIC_EXPONENT: Long = 65537L

    fun encode(publicKey: PublicKey): ByteArray {
        val factory = KeyFactory.getInstance("RSA")
        val rsa = factory.getKeySpec(publicKey, java.security.spec.RSAPublicKeySpec::class.java)
        val modulus = rsa.modulus
        val bytes = modulus.toByteArray().let { if (it[0] == 0.toByte()) it.sliceArray(1 until it.size) else it }
        require(bytes.size <= MODULUS_BYTES) { "模数过长：${bytes.size}" }
        val exponent = rsa.publicExponent.toLong()
        require(exponent == PUBLIC_EXPONENT) { "只支持公钥指数 65537：$exponent" }

        val out = ByteArrayOutputStream(ENCODED_SIZE)
        val littleModulus = ByteArray(MODULUS_BYTES)
        for (i in bytes.indices) littleModulus[i] = bytes[bytes.size - 1 - i]

        // n0inv = -1 / n[0] mod 2^32
        val nLow = BigInteger(1, littleModulus.sliceArray(0 until 4).reversedArray())
        val two32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = two32.subtract(nLow.modInverse(two32)).mod(two32)

        // rr = 2^(8*256*2) mod n
        val rr = BigInteger.ONE.shiftLeft(MODULUS_BYTES * 16).mod(modulus)

        writeUint32(out, BigInteger.valueOf((MODULUS_BYTES / 4).toLong()))
        writeUint32(out, n0inv)
        out.write(littleModulus)
        out.write(littleEndian(rr, MODULUS_BYTES))
        writeUint32(out, BigInteger.valueOf(PUBLIC_EXPONENT))
        val encoded = out.toByteArray()
        check(encoded.size == ENCODED_SIZE) { "编码长度不符：${encoded.size}" }
        return encoded
    }

    private fun writeUint32(out: ByteArrayOutputStream, value: BigInteger) {
        out.write(littleEndian(value, 4))
    }

    private fun littleEndian(value: BigInteger, length: Int): ByteArray {
        val out = ByteArray(length)
        var remaining = value
        var position = 0
        while (remaining.signum() > 0 && position < length) {
            out[position] = remaining.and(BigInteger.valueOf(0xff)).toInt().toByte()
            remaining = remaining.shiftRight(8)
            position++
        }
        return out
    }
}

/** 最小 X.509 v3 自签名证书构造（SHA-256 with RSA），只求能被 TLS 栈与 BoringSSL 解析。 */
object X509SelfSigned {

    private const val CN: String = "AbyssTools"

    fun build(keyPair: KeyPair, name: String = CN, random: SecureRandom = SecureRandom()): ByteArray {
        val serial = ByteArray(16)
        random.nextBytes(serial)
        serial[0] = (serial[0].toInt() and 0x7f).toByte()
        val now = System.currentTimeMillis()
        val notBefore = utcTime(now - DAY_MS)
        val notAfter = utcTime(now + 10L * 365 * DAY_MS)
        val nameBlock = sequence(setOf(sequence(oid("2.5.4.3"), utf8String(name))))
        val tbs = sequence(
            constructed(0, integer(BigInteger.valueOf(2))),
            integer(BigInteger(1, serial)),
            sequence(oid("1.2.840.113549.1.1.11"), nullValue()),
            nameBlock,
            sequence(utcTimeValue(notBefore), utcTimeValue(notAfter)),
            nameBlock,
            keyPair.public.encoded,
        )
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(tbs)
        }.sign()
        return sequence(tbs, sequence(oid("1.2.840.113549.1.1.11"), nullValue()), bitString(signature))
    }

    fun toPem(der: ByteArray): ByteArray =
        ("-----BEGIN CERTIFICATE-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der) + "\n-----END CERTIFICATE-----\n")
            .toByteArray(Charsets.US_ASCII)

    private const val DAY_MS: Long = 86_400_000L

    private fun utcTime(millis: Long): String {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        calendar.timeInMillis = millis
        return "%02d%02d%02d%02d%02d%02dZ".format(
            calendar.get(Calendar.YEAR) % 100,
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
            calendar.get(Calendar.SECOND),
        )
    }

    private fun tag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val length = content.size
        when {
            length < 0x80 -> out.write(length)
            length < 0x100 -> {
                out.write(0x81)
                out.write(length)
            }
            else -> {
                out.write(0x82)
                out.write(length ushr 8)
                out.write(length and 0xff)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun sequence(vararg parts: ByteArray): ByteArray =
        tag(0x30, parts.fold(ByteArrayOutputStream()) { acc, part -> acc.write(part); acc }.toByteArray())

    private fun setOf(vararg parts: ByteArray): ByteArray =
        tag(0x31, parts.fold(ByteArrayOutputStream()) { acc, part -> acc.write(part); acc }.toByteArray())

    private fun constructed(number: Int, content: ByteArray): ByteArray = tag(0xa0 + number, content)

    private fun integer(value: BigInteger): ByteArray = tag(0x02, value.toByteArray().let { if (it[0] < 0) byteArrayOf(0) + it else it })

    private fun oid(dotted: String): ByteArray {
        val parts = dotted.split(".").map { it.toInt() }
        val body = ByteArrayOutputStream()
        body.write(parts[0] * 40 + parts[1])
        for (index in 2 until parts.size) {
            var value = parts[index]
            val encoded = mutableListOf<Int>()
            while (value > 0) {
                encoded.add(0, value and 0x7f)
                value = value ushr 7
            }
            for (i in encoded.indices) body.write(encoded[i] or if (i < encoded.size - 1) 0x80 else 0)
        }
        return tag(0x06, body.toByteArray())
    }

    private fun nullValue(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun utf8String(text: String): ByteArray = tag(0x0c, text.toByteArray(Charsets.UTF_8))

    private fun utcTimeValue(text: String): ByteArray = tag(0x17, text.toByteArray(Charsets.US_ASCII))

    private fun bitString(bytes: ByteArray): ByteArray = tag(0x03, byteArrayOf(0) + bytes)
}
