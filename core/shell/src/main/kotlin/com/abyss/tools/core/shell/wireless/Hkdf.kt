package com.abyss.tools.core.shell.wireless

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HKDF（RFC 5869）与 TLS 1.3 的标签派生（RFC 8446 §7.1），纯 JVM。
 *
 * 只用 JDK 自带的 HmacSHA256：Android 与 JVM 行为一致，单测用 RFC 的公开向量核对。
 */
object Hkdf {

    const val HASH_LENGTH: Int = 32

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** salt 为空时按全零处理（RFC 5869 §2.2）。 */
    fun extract(salt: ByteArray, ikm: ByteArray): ByteArray =
        hmacSha256(if (salt.isEmpty()) ByteArray(HASH_LENGTH) else salt, ikm)

    fun expand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..255 * HASH_LENGTH) { "HKDF 长度非法：$length" }
        val out = ByteArray(length)
        var block = ByteArray(0)
        var position = 0
        var counter = 1
        while (position < length) {
            val input = ByteArray(block.size + info.size + 1)
            block.copyInto(input, 0)
            info.copyInto(input, block.size)
            input[input.size - 1] = counter.toByte()
            block = hmacSha256(prk, input)
            val take = minOf(block.size, length - position)
            block.copyInto(out, position, 0, take)
            position += take
            counter++
        }
        return out
    }

    /** HKDF-Expand-Label(Secret, Label, Context, Length)，Label 不带 "tls13 " 前缀。 */
    fun expandLabel(secret: ByteArray, label: String, context: ByteArray, length: Int): ByteArray =
        expandLabel(secret, label.toByteArray(Charsets.US_ASCII), context, length)

    /** 同上，Label 按原始字节给出（可带 NUL 等特殊字节）。 */
    fun expandLabel(secret: ByteArray, label: ByteArray, context: ByteArray, length: Int): ByteArray {
        val prefix = "tls13 ".toByteArray(Charsets.US_ASCII)
        val fullLabel = prefix + label
        require(fullLabel.size in 1..255) { "标签长度非法：${fullLabel.size}" }
        require(context.size in 0..255) { "上下文长度非法：${context.size}" }
        val info = ByteArray(2 + 1 + fullLabel.size + 1 + context.size)
        info[0] = (length ushr 8).toByte()
        info[1] = length.toByte()
        info[2] = fullLabel.size.toByte()
        fullLabel.copyInto(info, 3)
        info[3 + fullLabel.size] = context.size.toByte()
        context.copyInto(info, 4 + fullLabel.size)
        return expand(secret, info, length)
    }

    /** Derive-Secret(Secret, Label, Messages) = HKDF-Expand-Label(Secret, Label, Hash(Messages), 32)。 */
    fun deriveSecret(secret: ByteArray, label: String, transcriptHash: ByteArray): ByteArray =
        expandLabel(secret, label, transcriptHash, HASH_LENGTH)

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun sha256Empty(): ByteArray = sha256(ByteArray(0))
}
