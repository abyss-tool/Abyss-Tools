package com.abyss.tools.core.privilege.backend.schedule

import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

/**
 * **测试专用** minisign 签名助手（与 `:core:device` 测试源集的 `MinisignTestSigner` 同构——测试源集互不可见，故复制；零生产依赖）。
 *
 * ⚠️ 生成的密钥**仅测试用途**：运行时生成、随测试结束丢弃，与生产信任根
 * `ChannelSignatureVerifier.TRUSTED_KEYS`（meng4117222 正式首签钥）零关系。
 * 用途：在纯 JVM 测试内对任意档案内容构造合法 / 篡改 / 错误公钥 / 未知
 * 签名者 / 公钥轮换过渡期的完整签名矩阵（无生产私钥依赖——私钥永不在库）。
 *
 * 格式与 `MinisignVerifier` 对齐（minisign 0.11）：公钥 / 签名 blob =
 * `0x45 0x64`（"Ed"）+ keyId(8) + 键(32) / 签名(64)，base64 文本。
 */
object TestMinisignSigner {

    private val MAGIC = byteArrayOf(0x45, 0x64)

    data class TestKey(val privateKey: java.security.PrivateKey, val publicKeyText: String)

    /** 生成测试密钥对（Ed25519——JDK 内建，测试环境零依赖）。 */
    fun generate(comment: String = "abyss test key (TEST ONLY)"): TestKey {
        val kp = KeyPairGenerator.getInstance("Ed25519").genKeyPair()
        val keyId = ByteArray(8).also { java.util.Random(42).nextBytes(it) }
        val rawPub = extractRaw32(kp.public)
        val blob = MAGIC + keyId + rawPub
        return TestKey(
            privateKey = kp.private,
            publicKeyText = "untrusted comment: $comment\n" +
                Base64.getEncoder().encodeToString(blob),
        )
    }

    /** 对内容签名 → minisign detached 签名文本（与生产 .minisig 同格式）。 */
    fun sign(key: TestKey, content: ByteArray): String {
        val sig = Signature.getInstance("Ed25519").apply { initSign(key.privateKey) }
            .run { update(content); sign() }
        val blob = MAGIC + keyIdOf(key) + sig
        return "untrusted comment: abyss test signature (TEST ONLY)\n" +
            Base64.getEncoder().encodeToString(blob)
    }

    private fun keyIdOf(key: TestKey): ByteArray {
        val line = key.publicKeyText.lines().last { it.isNotBlank() }
        val blob = Base64.getDecoder().decode(line)
        return blob.sliceArray(2 until 10)
    }

    /** X509 编码的 Ed25519 公钥 → 32 字节原始键（尾部定长截取）。 */
    private fun extractRaw32(publicKey: java.security.PublicKey): ByteArray {
        val encoded = publicKey.encoded
        return encoded.sliceArray(encoded.size - 32 until encoded.size)
    }
}
