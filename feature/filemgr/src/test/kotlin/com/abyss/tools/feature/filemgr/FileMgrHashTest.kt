package com.abyss.tools.feature.filemgr

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 摘要引擎契约测试（纯 JVM）：已知向量 + 读取上限诚实拒绝。
 */
class FileMgrHashTest {

    private fun digest(data: ByteArray, algo: HashAlgo, maxBytes: Long = Long.MAX_VALUE): String =
        FileMgrHash.digest(ByteArrayInputStream(data), algo, maxBytes)

    @Test
    fun `abc 的 MD5 与 SHA 系列已知向量`() {
        val abc = "abc".toByteArray()
        assertEquals("900150983cd24fb0d6963f7d28e17f72", digest(abc, HashAlgo.MD5))
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", digest(abc, HashAlgo.SHA1))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", digest(abc, HashAlgo.SHA256))
    }

    @Test
    fun `CRC32 为 8 位大写十六进制`() {
        assertEquals("352441C2", digest("abc".toByteArray(), HashAlgo.CRC32))
        assertEquals("CBF43926", digest("123456789".toByteArray(), HashAlgo.CRC32))
    }

    @Test
    fun `空输入的向量`() {
        val empty = ByteArray(0)
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", digest(empty, HashAlgo.MD5))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", digest(empty, HashAlgo.SHA256))
        assertEquals("00000000", digest(empty, HashAlgo.CRC32))
    }

    @Test
    fun `超过上限如实拒绝且消息说明原因`() {
        val data = ByteArray(100_000) { (it % 251).toByte() }
        for (algo in HashAlgo.entries) {
            val error = assertThrows(IOException::class.java) { digest(data, algo, maxBytes = 99_999) }
            assertTrue("消息应说明超出上限：${error.message}", error.message.orEmpty().contains("文件超出计算上限"))
        }
    }

    @Test
    fun `恰好等于上限可以计算且结果与不设限一致`() {
        val data = ByteArray(70_000) { (it % 7).toByte() }
        for (algo in HashAlgo.entries) {
            assertEquals(digest(data, algo), digest(data, algo, maxBytes = 70_000L))
        }
    }

    @Test
    fun `分块读取跨 64KB 缓冲边界结果不变`() {
        val data = ByteArray(200_000) { it.toByte() }
        assertEquals(digest(data, HashAlgo.SHA256), digest(data, HashAlgo.SHA256, maxBytes = 200_000L))
        assertEquals(digest(data, HashAlgo.CRC32), digest(data, HashAlgo.CRC32, maxBytes = 200_000L))
    }

    @Test
    fun `read 返回 0 不被当成 EOF`() {
        // 个别 provider 会偶发返回 0 字节：必须继续读，不能提前收尾。
        val zeros: InputStream = object : InputStream() {
            var calls = 0
            override fun read(): Int = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                calls++
                return when (calls) {
                    1 -> 0
                    2 -> {
                        "abc".toByteArray().copyInto(b, off)
                        3
                    }
                    else -> -1
                }
            }
        }
        assertEquals("900150983cd24fb0d6963f7d28e17f72", FileMgrHash.digest(zeros, HashAlgo.MD5, 100L))
    }

    @Test
    fun `hex 小写且空数组为空串`() {
        assertEquals("", FileMgrHash.hex(ByteArray(0)))
        assertEquals("00ff10", FileMgrHash.hex(byteArrayOf(0, -1, 16)))
        assertEquals(
            "000102030405060708090a0b0c0d0e0f",
            FileMgrHash.hex(ByteArray(16) { it.toByte() }),
        )
    }

    @Test
    fun `负上限拒绝`() {
        assertThrows(IllegalArgumentException::class.java) { digest("a".toByteArray(), HashAlgo.MD5, maxBytes = -1) }
    }
}
