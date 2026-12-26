package com.abyss.tools.core.shell

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 流读取守护的逐段回调（执行流水按行实时扇出的数据入口）。 */
class StreamGuardsCallbackTest {

    @Test
    fun `回调拿到的字节与最终文本一致`() {
        val payload = "ab\ncd\nef".toByteArray()
        val seen = ByteArrayOutputStream()
        val result = StreamGuards.readTextCapped(
            ByteArrayInputStream(payload),
            1024,
            onBytes = { chunk, offset, length -> seen.write(chunk, offset, length) },
        )
        assertEquals("ab\ncd\nef", result.text)
        assertEquals(result.text, seen.toString("UTF-8"))
        assertFalse(result.truncated)
    }

    @Test
    fun `被截断丢弃的部分不回调`() {
        val payload = ByteArray(10 * 1024) { 'x'.code.toByte() }
        val calls = AtomicInteger()
        val seen = ByteArrayOutputStream()
        val result = StreamGuards.readTextCapped(
            ByteArrayInputStream(payload),
            4096,
            onBytes = { chunk, offset, length ->
                calls.incrementAndGet()
                seen.write(chunk, offset, length)
            },
        )
        assertTrue(result.truncated)
        assertEquals(4096, result.text.length)
        assertEquals("只回调被保留的 4096 字节", 4096, seen.size())
        assertEquals(1, calls.get())
    }

    @Test
    fun `回调抛异常不影响读取与截断结论`() {
        val payload = "hello world".toByteArray()
        val result = StreamGuards.readTextCapped(
            ByteArrayInputStream(payload),
            1024,
            onBytes = { _, _, _ -> error("监听方炸了") },
        )
        assertEquals("hello world", result.text)
        assertFalse(result.truncated)
    }

    @Test
    fun `不传回调时行为不变`() {
        val payload = "a\nb".toByteArray()
        val result = StreamGuards.readTextCapped(ByteArrayInputStream(payload), 1024, closeStream = false)
        assertEquals("a\nb", result.text)
        assertFalse(result.truncated)
    }
}
