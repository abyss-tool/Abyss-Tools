package com.abyss.tools.feature.filecrypt

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 文件加密内核（N-ENCR-001，纯 Kotlin —— 可单测）。
 *
 * abyssenc-v1 容器布局（小端）：
 *  - magic 4 字节 "ABYS" + version 1 字节 0x01
 *  - salt 16 字节（PBKDF2WithHmacSHA256 · 210,000 迭代 · 256-bit）
 *  - probeIv 12 字节 + probeCt 33 字节（明文 "abyss-enc-probe-v1" 17B + GCM tag 16B）
 *  - payIv 12 字节 + 载荷密文流（64 KiB 分块流式）+ 载荷 GCM tag 16 字节
 *
 * 失败语义（fail-closed）：
 *  - 魔数 / 版本不符 → 整体拒绝「不是深渊加密容器」；
 *  - **错密码在探针块即拒**（AEADBadTagException → 人话「密码错误或文件已损坏」），
 *    绝不解完整个载荷才知道错；
 *  - 载荷被篡改 → 末尾 tag 校验失败拒绝，半成品文件由调用方丢弃（内核不落盘）；
 *  - 密码不落盘、不进日志（CharSequence 用后清零由调用方负责——内核不持有副本）。
 */
object FileCryptKernel {

    const val MAGIC = "ABYS"
    const val VERSION: Byte = 0x01

    /** OWASP 2023 口径的 PBKDF2 迭代下限。 */
    const val PBKDF2_ITERATIONS = 210_000

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val PROBE_PLAINTEXT = "abyss-enc-probe-v1"
    private const val BUFFER_BYTES = 64 * 1024

    private val secureRandom = SecureRandom()

    // ── 加密 ────────────────────────────────────────────────────────

    /**
     * 流式加密：[input] → [output]（容器头 + 探针块 + 载荷密文 + 末尾 tag）。
     * [onProgress] 收到累计已处理字节数（0 起，至少一次 0）。
     */
    fun encrypt(
        input: InputStream,
        output: OutputStream,
        password: CharSequence,
        onProgress: (Long) -> Unit = {},
    ) {
        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val probeIv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)
        val payIv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)
        val key = deriveKey(password, salt)

        // 头部
        output.write(MAGIC.toByteArray(Charsets.US_ASCII))
        output.write(VERSION.toInt())
        output.write(salt)
        output.write(probeIv)

        // 探针块（独立 GCM 上下文：解密侧用它做「快失败」）
        val probeCipher = Cipher.getInstance("AES/GCM/NoPadding")
        probeCipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, probeIv))
        val probeCt = probeCipher.doFinal(PROBE_PLAINTEXT.toByteArray(Charsets.UTF_8))
        output.write(probeCt)

        // 载荷（同钥异 IV 的独立 GCM 上下文，流式 update + doFinal 收 tag）
        output.write(payIv)
        val payloadCipher = Cipher.getInstance("AES/GCM/NoPadding")
        payloadCipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, payIv))
        onProgress(0)
        val buffer = ByteArray(BUFFER_BYTES)
        var processed = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(payloadCipher.update(buffer, 0, read))
            processed += read
            onProgress(processed)
        }
        output.write(payloadCipher.doFinal())
        output.flush()
    }

    // ── 解密 ────────────────────────────────────────────────────────

    /** 读容器头并校验魔数 / 版本；返回 (salt, probeIv, probeCt, payIv, payload)。 */
    fun readHeader(input: InputStream): ContainerHeader {
        val magic = ByteArray(4)
        readFully(input, magic)
        if (magic.decodeToString() != MAGIC) {
            throw IOException("不是深渊加密容器（abyssenc-v1 魔数不符）")
        }
        val version = input.read()
        if (version != VERSION.toInt()) {
            throw IOException("不支持的容器版本：$version（本工具只认 v1）")
        }
        val salt = ByteArray(SALT_BYTES)
        readFully(input, salt)
        val probeIv = ByteArray(IV_BYTES)
        readFully(input, probeIv)
        val probeCt = ByteArray(PROBE_PLAINTEXT.toByteArray(Charsets.UTF_8).size + 16)
        readFully(input, probeCt)
        val payIv = ByteArray(IV_BYTES)
        readFully(input, payIv)
        return ContainerHeader(salt = salt, probeIv = probeIv, probeCt = probeCt, payIv = payIv)
    }

    /**
     * 流式解密：探针块先验（错密码在此即拒），载荷流式写 [output]，
     * 末尾 tag 校验失败 → IOException（半成品由调用方丢弃）。
     */
    fun decrypt(
        input: InputStream,
        output: OutputStream,
        password: CharSequence,
        onProgress: (Long) -> Unit = {},
    ) {
        val header = readHeader(input)
        val key = deriveKey(password, header.salt)

        // ① 探针快失败
        val probeCipher = Cipher.getInstance("AES/GCM/NoPadding")
        probeCipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, header.probeIv))
        val probe = try {
            probeCipher.doFinal(header.probeCt)
        } catch (error: Exception) {
            throw IOException("密码错误或文件已损坏（探针校验失败）", error)
        }
        if (probe.decodeToString() != PROBE_PLAINTEXT) {
            throw IOException("密码错误或文件已损坏（探针内容不符）")
        }

        // ② 载荷流式解密
        val payloadCipher = Cipher.getInstance("AES/GCM/NoPadding")
        payloadCipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, header.payIv))
        onProgress(0)
        val buffer = ByteArray(BUFFER_BYTES)
        var processed = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(payloadCipher.update(buffer, 0, read))
            processed += read
            onProgress(processed)
        }
        val tail = try {
            payloadCipher.doFinal()
        } catch (error: Exception) {
            throw IOException("文件后半段已损坏（完整性校验失败），输出不可用", error)
        }
        output.write(tail)
        output.flush()
    }

    /** 只验探针（用于「这是不是正确密码」的轻量预检，不解载荷）。 */
    fun verifyPassword(input: InputStream, password: CharSequence): Boolean = try {
        val header = readHeader(input)
        val key = deriveKey(password, header.salt)
        val probeCipher = Cipher.getInstance("AES/GCM/NoPadding")
        probeCipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, header.probeIv))
        probeCipher.doFinal(header.probeCt).decodeToString() == PROBE_PLAINTEXT
    } catch (error: Exception) {
        false
    }

    // ── 内部 ────────────────────────────────────────────────────────

    data class ContainerHeader(
        val salt: ByteArray,
        val probeIv: ByteArray,
        val probeCt: ByteArray,
        val payIv: ByteArray,
    )

    private fun deriveKey(password: CharSequence, salt: ByteArray): SecretKeySpec {
        val chars = CharArray(password.length)
        for (i in chars.indices) chars[i] = password[i]
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val key = factory.generateSecret(spec).encoded
            SecretKeySpec(key, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var read = 0
        while (read < target.size) {
            val n = input.read(target, read, target.size - read)
            if (n < 0) throw IOException("容器头被截断（读取 ${read + 0}/${target.size} 字节时遇 EOF）")
            read += n
        }
    }
}
