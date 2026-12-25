package com.abyss.tools.feature.archivelab

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 压缩包密码库内核（N-PWV-001，§6.4 与解压自动填充成对交付）。
 *
 * 口径（诚实边界，与规格 `N-PWV-001` §4 同源）：
 *  - 库文件 = AndroidKeyStore AES-GCM 加密的 JSON（密钥不出 Keystore，密码
 *    明文不落盘）；Keystore 不可用 → 密码库**整体禁用**（如实提示，绝不退
 *    化成明文存储）；
 *  - 条目按**档案指纹**绑定（SHA-256(头 64KiB ‖ 大小 ‖ 尾 64KiB)）—— 指纹
 *    只是「查找键」不是安全边界（诚实声明，不改名不改内容）；
 *  - fail-closed：坏库文件 / 版本不符 → 拒载入并保留原文件交人工处理，
 *    绝不静默清库；导出加密包与生物识别解锁不做 v1（规格 §9）。
 */
object ArchiveVault {

    /** 库文件名（filesDir/archivelab/ 下）。 */
    const val VAULT_FILE = "vault.bin"

    /** 库格式版本（前缀校验，坏文件拒载）。 */
    private const val VAULT_VERSION = 1

    /** 档案指纹：头尾各 64KiB + 大小（zip 中央目录在尾部 —— 含尾部即覆盖）。 */
    const val FINGERPRINT_CHUNK: Long = 64L * 1024

    /** 一条密码记录（fingerprint 即查找键）。 */
    @Serializable
    data class VaultEntry(
        val fingerprint: String,
        val archiveName: String,
        val password: String,
        val addedAtMs: Long,
    )

    /** 序列化载体（version 前向兼容预留）。 */
    @Serializable
    private data class VaultFile(
        val version: Int,
        val entries: List<VaultEntry>,
    )

    /** 加密抽象（Android 实现走 Keystore；单测用伪造实现）。 */
    interface VaultCrypto {
        fun seal(plain: ByteArray): ByteArray
        fun open(blob: ByteArray): ByteArray
    }

    /** 库会话（内存快照 + 落盘；close 语义由页面生命周期持有）。 */
    class VaultStore(
        private val crypto: VaultCrypto,
        private val file: File,
    ) {
        private val json = Json { ignoreUnknownKeys = true }
        private var entries: MutableList<VaultEntry> = load()

        val size: Int get() = entries.size

        fun findByFingerprint(fingerprint: String): VaultEntry? =
            entries.firstOrNull { it.fingerprint == fingerprint }

        fun upsert(entry: VaultEntry) {
            entries.removeAll { it.fingerprint == entry.fingerprint }
            entries.add(0, entry)
            persist()
        }

        fun delete(fingerprint: String): Boolean {
            val removed = entries.removeAll { it.fingerprint == fingerprint }
            if (removed) persist()
            return removed
        }

        fun clear(): Boolean {
            if (entries.isEmpty()) return false
            entries.clear()
            persist()
            return true
        }

        fun snapshot(): List<VaultEntry> = entries.toList()

        private fun load(): MutableList<VaultEntry> {
            // 空文件 = 全新库（合法）；非空但头不完整 = 损坏拒载（fail-closed）。
            if (!file.isFile || file.length() == 0L) return mutableListOf()
            val blob = file.readBytes()
            if (blob.size <= 5) throw IOException("密码库文件损坏（过短），已拒绝载入")
            val version = ((blob[0].toInt() and 0xff) shl 24) or ((blob[1].toInt() and 0xff) shl 16) or
                ((blob[2].toInt() and 0xff) shl 8) or (blob[3].toInt() and 0xff)
            if (version != VAULT_VERSION) {
                throw IOException("密码库版本不符（$version ≠ $VAULT_VERSION），已拒绝载入并保留原文件")
            }
            val plain = crypto.open(blob.copyOfRange(4, blob.size))
            return json.decodeFromString(VaultFile.serializer(), plain.decodeToString())
                .let { it.entries.toMutableList() }
        }

        private fun persist() {
            val payload = json.encodeToString(
                VaultFile.serializer(),
                VaultFile(version = VAULT_VERSION, entries = entries.toList()),
            ).toByteArray(Charsets.UTF_8)
            val blob = versionBytes() + crypto.seal(payload)
            file.parentFile?.takeIf { !it.isDirectory }?.mkdirs()
            file.writeBytes(blob)
        }

        private fun versionBytes(): ByteArray = byteArrayOf(
            (VAULT_VERSION ushr 24).toByte(),
            (VAULT_VERSION ushr 16).toByte(),
            (VAULT_VERSION ushr 8).toByte(),
            VAULT_VERSION.toByte(),
        )
    }

    /** AndroidKeyStore AES-GCM 加密实现（密钥不出硬件密钥库）。 */
    class KeystoreCrypto : VaultCrypto {
        private val alias = "abyss-archive-vault"

        private fun key(): SecretKey {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            return generator.generateKey()
        }

        override fun seal(plain: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val sealed = cipher.doFinal(plain)
            return iv + sealed
        }

        override fun open(blob: ByteArray): ByteArray {
            require(blob.size > 12) { "密码库密文损坏（过短）" }
            val iv = blob.copyOfRange(0, 12)
            val sealed = blob.copyOfRange(12, blob.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            return cipher.doFinal(sealed)
        }
    }

    /** 创建库会话（Keystore 不可用 → 抛错，页面如实禁用密码库）。 */
    fun openStore(context: Context): VaultStore =
        VaultStore(
            crypto = KeystoreCrypto(),
            file = File(File(context.filesDir, "archivelab"), VAULT_FILE),
        )

    // ── 档案指纹（纯 JVM）──────────────────────────────────────────

    /** 头尾各 64KiB + 大小的 SHA-256（查找键，非安全边界 —— 页面如实声明）。 */
    fun fingerprint(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        java.io.FileInputStream(file).use { input ->
            digest.update(readChunk(input, FINGERPRINT_CHUNK))
            if (file.length() > FINGERPRINT_CHUNK * 2) {
                var skipped = 0L
                val middle = file.length() - FINGERPRINT_CHUNK * 2
                while (skipped < middle) {
                    val n = input.skip(middle - skipped)
                    if (n <= 0) break
                    skipped += n
                }
            }
            digest.update(readChunk(input, FINGERPRINT_CHUNK))
        }
        digest.update(longBytes(file.length()))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readChunk(input: InputStream, chunk: Long): ByteArray {
        val buffer = ByteArray(chunk.toInt())
        var read = 0
        while (read < buffer.size) {
            val n = input.read(buffer, read, buffer.size - read)
            if (n < 0) break
            read += n
        }
        return if (read == buffer.size) buffer else buffer.copyOf(read)
    }

    private fun longBytes(value: Long): ByteArray = ByteArray(8) { i ->
        (value ushr (8 * (7 - i))).toByte()
    }
}
