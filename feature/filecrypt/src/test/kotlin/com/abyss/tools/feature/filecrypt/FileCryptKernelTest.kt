package com.abyss.tools.feature.filecrypt

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 文件加密内核契约测试（N-ENCR-001，纯 JVM）。
 *
 * 覆盖面（规格 AC）：往返一致 / 错密码探针快拒 / 魔数与版本拒绝 / 载荷篡改
 * 末尾 tag 拒 / 空文件 / 容器头结构。
 */
class FileCryptKernelTest {

    private fun encryptBytes(plain: ByteArray, password: String): ByteArray {
        val output = ByteArrayOutputStream()
        FileCryptKernel.encrypt(ByteArrayInputStream(plain), output, password)
        return output.toByteArray()
    }

    private fun decryptBytes(cipher: ByteArray, password: String): ByteArray {
        val output = ByteArrayOutputStream()
        FileCryptKernel.decrypt(ByteArrayInputStream(cipher), output, password)
        return output.toByteArray()
    }

    @Test
    fun `加解密往返一致（含中文与二进制字节）`() {
        val plain = ByteArray(200_000) { (it * 31).toByte() } + "深渊加密中文样本".toByteArray()
        val cipher = encryptBytes(plain, "correct-horse")
        val decrypted = decryptBytes(cipher, "correct-horse")
        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun `容器头是魔数与版本`() {
        val cipher = encryptBytes("hello".toByteArray(), "pw123")
        assertTrue(cipher.size > 4)
        assertEquals("ABYS", cipher.copyOfRange(0, 4).decodeToString())
        org.junit.Assert.assertEquals(FileCryptKernel.VERSION.toLong(), cipher[4].toLong())
    }



    @Test
    fun `错密码在探针块即拒（不依赖载荷内容）`() {
        val cipher = encryptBytes(ByteArray(500_000), "right-password")
        try {
            decryptBytes(cipher, "wrong-password")
            org.junit.Assert.fail("错密码必须被拒绝")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("密码错误"))
        }
    }

    @Test
    fun `verifyPassword 轻量预检双态`() {
        val cipher = encryptBytes("payload".toByteArray(), "pw-abcdef")
        assertTrue(
            ByteArrayInputStream(cipher).use { FileCryptKernel.verifyPassword(it, "pw-abcdef") },
        )
        assertFalse(
            ByteArrayInputStream(cipher).use { FileCryptKernel.verifyPassword(it, "other") },
        )
    }

    @Test
    fun `魔数不符整体拒绝`() {
        try {
            decryptBytes("MZ-not-a-container-with-enough-bytes-padding-padding!".toByteArray(), "pw")
            org.junit.Assert.fail("非容器必须被拒绝")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("不是深渊加密容器"))
        }
    }

    @Test
    fun `版本不符拒绝`() {
        val cipher = encryptBytes("hello".toByteArray(), "pw123")
        cipher[4] = 0x02
        try {
            decryptBytes(cipher, "pw123")
            org.junit.Assert.fail("未知版本必须被拒绝")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("版本"))
        }
    }

    @Test
    fun `载荷篡改末尾 tag 拒绝`() {
        val plain = ByteArray(100_000) { (it % 251).toByte() }
        val cipher = encryptBytes(plain, "pw")
        // 篡改载荷中段的一个密文字节
        val tampered = cipher.copyOf()
        tampered[100] = (tampered[100] + 1).toByte()
        try {
            decryptBytes(tampered, "pw")
            org.junit.Assert.fail("篡改后的载荷必须被完整性校验拒绝")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("完整性校验失败"))
        }
    }

    @Test
    fun `空文件也能加密并往返`() {
        val cipher = encryptBytes(ByteArray(0), "pw-empty")
        val decrypted = decryptBytes(cipher, "pw-empty")
        assertArrayEquals(ByteArray(0), decrypted)
    }

    @Test
    fun `头截断拒绝（容器读不全）`() {
        val cipher = encryptBytes("hello".toByteArray(), "pw")
        try {
            decryptBytes(cipher.copyOfRange(0, 20), "pw")
            org.junit.Assert.fail("截断容器必须被拒绝")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("截断"))
        }
    }

    @Test
    fun `进度回调按递增序列上报`() {
        val progresses = ArrayList<Long>()
        val output = ByteArrayOutputStream()
        FileCryptKernel.encrypt(
            ByteArrayInputStream(ByteArray(150_000)),
            output,
            "pw",
        ) { done -> progresses.add(done) }
        assertTrue(progresses.first() == 0L)
        assertTrue(progresses.zipWithNext().all { (a, b) -> b >= a })
    }
}
