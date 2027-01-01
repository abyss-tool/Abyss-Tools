package com.abyss.tools.feature.archivelab

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 压缩包密码库契约测试（N-PWV-001，纯 JVM；Keystore 不可入 JVM 测试 —— 加密
 * 经伪造实现注入，契约只钉「指纹查找 / upsert / 删除 / fail-closed 载入」）。
 */
class ArchiveVaultTest {

    /** 伪造加密（恒等）—— 只为让 JSON 契约可测，不模拟 Keystore 安全性。 */
    private object IdentityCrypto : ArchiveVault.VaultCrypto {
        override fun seal(plain: ByteArray): ByteArray = plain
        override fun open(blob: ByteArray): ByteArray = blob
    }

    /** 异或伪造（载入解密失败路径：坏库拒载）。 */
    private object ThrowingCrypto : ArchiveVault.VaultCrypto {
        override fun seal(plain: ByteArray): ByteArray = plain
        override fun open(blob: ByteArray): ByteArray = throw java.security.GeneralSecurityException("坏密文")
    }

    private fun tempFile(): File = Files.createTempFile("vault-test", ".bin").toFile()

    private fun entry(fp: String, name: String = "arch.zip", pw: String = "secret") =
        ArchiveVault.VaultEntry(fingerprint = fp, archiveName = name, password = pw, addedAtMs = 123L)

    @Test
    fun `upsert 与指纹查找往返`() {
        val file = tempFile()
        val store = ArchiveVault.VaultStore(IdentityCrypto, file)
        store.upsert(entry("fp-1"))
        store.upsert(entry("fp-2", "b.zip", "pw2"))
        assertEquals(2, store.size)
        assertEquals("secret", store.findByFingerprint("fp-1")?.password)
        assertEquals("pw2", store.findByFingerprint("fp-2")?.password)
        assertNull(store.findByFingerprint("fp-3"))
        // 重开（从磁盘再载入）仍一致
        val reloaded = ArchiveVault.VaultStore(IdentityCrypto, file)
        assertEquals(2, reloaded.size)
        assertEquals("secret", reloaded.findByFingerprint("fp-1")?.password)
    }

    @Test
    fun `同指纹 upsert 覆盖旧条目`() {
        val file = tempFile()
        val store = ArchiveVault.VaultStore(IdentityCrypto, file)
        store.upsert(entry("fp-1", pw = "old"))
        store.upsert(entry("fp-1", pw = "new"))
        assertEquals(1, store.size)
        assertEquals("new", store.findByFingerprint("fp-1")?.password)
    }

    @Test
    fun `删除与清空`() {
        val file = tempFile()
        val store = ArchiveVault.VaultStore(IdentityCrypto, file)
        store.upsert(entry("fp-1"))
        store.upsert(entry("fp-2"))
        assertTrue(store.delete("fp-1"))
        assertFalse(store.delete("fp-1"))
        assertEquals(1, store.size)
        assertTrue(store.clear())
        assertFalse(store.clear())
        assertEquals(0, store.size)
    }

    @Test
    fun `坏库文件拒绝载入（fail-closed 不清库）`() {
        val file = tempFile()
        file.writeBytes(byteArrayOf(0, 0, 0, 1, 9, 9)) // 版本对但内容是垃圾（解密会失败或 JSON 坏）
        try {
            ArchiveVault.VaultStore(ThrowingCrypto, file)
            org.junit.Assert.fail("坏库必须拒载")
        } catch (expected: Exception) {
            // 保留原文件交人工处理
            assertTrue(file.length() > 0)
        }
    }

    @Test
    fun `版本不符拒绝载入`() {
        val file = tempFile()
        file.writeBytes(byteArrayOf(0, 0, 0, 9) + "x-x-x".toByteArray())
        try {
            ArchiveVault.VaultStore(IdentityCrypto, file)
            org.junit.Assert.fail("版本不符必须拒载")
        } catch (expected: java.io.IOException) {
            assertTrue(expected.message!!.contains("版本"))
        }
    }

    @Test
    fun `过短库文件拒绝载入`() {
        val file = tempFile()
        file.writeBytes(byteArrayOf(1))
        try {
            ArchiveVault.VaultStore(IdentityCrypto, file)
            org.junit.Assert.fail("过短文件必须拒载")
        } catch (expected: java.io.IOException) {
            assertTrue(expected.message!!.contains("过短"))
        }
    }

    // ── 档案指纹（头尾 64KiB + 大小）──────────────────────────────

    @Test
    fun `指纹对同一文件稳定、对不同内容不同`() {
        val a = Files.createTempFile("fp-a", ".bin").toFile()
        a.writeBytes(ByteArray(200_000) { it.toByte() })
        val b = Files.createTempFile("fp-b", ".bin").toFile()
        b.writeBytes(ByteArray(200_000) { (it + 1).toByte() })
        val fa = ArchiveVault.fingerprint(a)
        assertEquals(fa, ArchiveVault.fingerprint(a))
        val fb = ArchiveVault.fingerprint(b)
        assertTrue(fa != fb)
        assertTrue(fa.matches(Regex("[0-9a-f]{64}")))
    }

    @Test
    fun `小文件（不足 64KiB）指纹可用且稳定`() {
        val tiny = Files.createTempFile("fp-tiny", ".bin").toFile()
        tiny.writeBytes("小档案".toByteArray())
        val fp = ArchiveVault.fingerprint(tiny)
        assertNotNull(fp)
        assertEquals(fp, ArchiveVault.fingerprint(tiny))
        val other = Files.createTempFile("fp-other", ".bin").toFile()
        other.writeBytes("小档案2".toByteArray())
        assertTrue(fp != ArchiveVault.fingerprint(other))
    }

    @Test
    fun `只改尾部内容指纹即变（zip 中央目录敏感面）`() {
        val base = ByteArray(150_000) { it.toByte() }
        val a = Files.createTempFile("t1", ".bin").toFile()
        a.writeBytes(base)
        val b = Files.createTempFile("t2", ".bin").toFile()
        b.writeBytes(base.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
        assertTrue(ArchiveVault.fingerprint(a) != ArchiveVault.fingerprint(b))
    }
}
