package com.abyss.tools.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * GitHub OAuth token 加密落盘（Android Keystore + AES/GCM/NoPadding）。
 *
 * 密钥只在 AndroidKeyStore 内生成且不可导出；每次加密使用随机 12 字节 IV，
 * 密文 = IV || ciphertext || GCM tag，Base64 存入应用私有 SharedPreferences。
 * 解密失败 / Keystore 不可用一律 fail-closed 返回 null（绝不落明文）。
 */
class GitHubTokenStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(token: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        val payload = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, payload, 0, iv.size)
        System.arraycopy(encrypted, 0, payload, iv.size, encrypted.size)
        prefs.edit().putString(KEY_TOKEN, Base64.getEncoder().encodeToString(payload)).apply()
    }

    /** 解密失败如实返回 null（调用方据此解除绑定并要求重新登录）。 */
    fun load(): String? {
        val encoded = prefs.getString(KEY_TOKEN, null) ?: return null
        val payload = try {
            Base64.getDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            // 可选凭据解析失败：坏密文 fail-closed 当未绑定处理，不阻断启动
            return null
        }
        if (payload.size <= IV_BYTES + TAG_BITS / 8) return null
        val iv = payload.copyOfRange(0, IV_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        return try {
            String(cipher.doFinal(payload, IV_BYTES, payload.size - IV_BYTES), Charsets.UTF_8)
        } catch (e: Exception) {
            // 密钥轮换 / 密文损坏：fail-closed 返回 null，绝不猜明文
            null
        }
    }

    fun clear() {
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    private fun secretKey(): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keystore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val PREFS_NAME = "abyss_github_auth"
        const val KEY_TOKEN = "token_ciphertext"
        const val KEY_ALIAS = "abyss-github-oauth-token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
