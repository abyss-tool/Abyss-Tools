package com.abyss.tools.core.github

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * RFC 7636 PKCE(S256) 与 state 随机数（纯 JVM，零 Android 依赖）。
 *
 * code_verifier = 32 字节 CSPRNG → 43 字符 base64url（无填充），
 * code_challenge = BASE64URL(SHA256(verifier))（无填充）。
 * state = 24 字节 CSPRNG → 32 字符 base64url，用于回调防 CSRF。
 */
object Pkce {

    private val random = SecureRandom()

    /** 创建一次授权码流程所需的完整 PKCE 上下文。 */
    fun create(): OAuthPending {
        val verifier = codeVerifier()
        return OAuthPending(
            state = randomBase64Url(24),
            codeVerifier = verifier,
            codeChallenge = codeChallengeS256(verifier),
        )
    }

    fun codeVerifier(): String = randomBase64Url(32)

    fun codeChallengeS256(verifier: String): String {
        require(verifier.length in 43..128) { "PKCE verifier 长度须在 43..128" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    private fun randomBase64Url(byteCount: Int): String {
        val raw = ByteArray(byteCount)
        random.nextBytes(raw)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
    }
}
