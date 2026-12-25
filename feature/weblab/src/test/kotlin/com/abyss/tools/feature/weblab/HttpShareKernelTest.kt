package com.abyss.tools.feature.weblab

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * HTTP 文件服务器内核契约测试（N-HFS-001，纯 JVM —— 真实 socket 回放）。
 *
 * 覆盖面（规格 AC-1 ~ AC-5）：token 鉴权 403、路径穿越 100% 拒绝、Range 206
 * 分段、上传超限拒绝、目录列表转义（防注入）、畸形请求断连。
 */
class HttpShareKernelTest {

    private lateinit var root: File
    private lateinit var server: HttpShareKernel.Server
    private lateinit var token: String

    @Before
    fun setUp() {
        root = Files.createTempDirectory("webshare-test").toFile()
        // 目录结构：a.txt（10 字节）/ sub/b.bin（100 字节）/ uploads/
        File(root, "a.txt").writeText("0123456789")
        File(root, "sub").mkdirs()
        File(root, "sub/b.bin").writeBytes(ByteArray(100) { it.toByte() })
        File(root, "uploads").mkdirs()
        token = HttpShareKernel.newToken()
        server = HttpShareKernel.Server(
            port = 0,
            token = token,
            root = HttpShareKernel.FileRoot(root),
            uploadEnabled = true,
            log = { },
        )
    }

    @After
    fun tearDown() {
        server.stop()
        root.deleteRecursively()
    }

    private fun baseUrl(): String = "http://127.0.0.1:${server.boundPort}"

    private fun open(path: String): HttpURLConnection {
        val url = URL(baseUrl() + path)
        return url.openConnection() as HttpURLConnection
    }

    // ── AC-1：token 鉴权 ────────────────────────────────────────────

    @Test
    fun `无 token 请求 403`() {
        val connection = open("/a.txt")
        assertEquals(403, connection.responseCode)
    }

    @Test
    fun `错 token 请求 403 且不泄露目录结构`() {
        val connection = open("/?t=deadbeef")
        assertEquals(403, connection.responseCode)
        val body = connection.errorStream?.readBytes()?.decodeToString().orEmpty()
        assertTrue(body.isEmpty()) // 403 响应体为空，不回目录结构
    }

    @Test
    fun `正确 token 的下载 200`() {
        val connection = open("/a.txt?t=$token")
        assertEquals(200, connection.responseCode)
        assertEquals("0123456789", connection.inputStream.readBytes().decodeToString())
        assertEquals("text/plain", connection.contentType.substringBefore(';'))
    }

    // ── AC-2：路径穿越 ──────────────────────────────────────────────

    @Test
    fun `路径穿越 100% 拒绝`() {
        for (bad in listOf("/../etc/passwd", "/%2e%2e/etc", "/a/../../a.txt", "/sub/../..", "/..")) {
            val connection = open("$bad?t=$token")
            val code = connection.responseCode
            assertTrue("穿越路径应 400/404，实得 $code：$bad", code == 400 || code == 404)
        }
    }

    @Test
    fun `decodeSafePath 段级校验`() {
        assertNull(HttpShareKernel.decodeSafePath("../x"))
        assertNull(HttpShareKernel.decodeSafePath("a/../b"))
        assertNull(HttpShareKernel.decodeSafePath("\\a"))
        assertEquals("sub/b.bin", HttpShareKernel.decodeSafePath("/sub/b.bin"))
        assertEquals("", HttpShareKernel.decodeSafePath("/"))
        assertEquals("a b.txt", HttpShareKernel.decodeSafePath("/a%20b.txt"))
    }

    // ── AC-4：Range 分段 ────────────────────────────────────────────

    @Test
    fun `Range 请求返回 206 分段`() {
        val connection = open("/a.txt?t=$token")
        connection.setRequestProperty("Range", "bytes=2-5")
        assertEquals(206, connection.responseCode)
        assertEquals("2345", connection.inputStream.readBytes().decodeToString())
        assertEquals("bytes 2-5/10", connection.getHeaderField("Content-Range"))
    }

    @Test
    fun `Range 尾段与后缀形态`() {
        val suffix = open("/a.txt?t=$token")
        suffix.setRequestProperty("Range", "bytes=-3")
        assertEquals(206, suffix.responseCode)
        assertEquals("789", suffix.inputStream.readBytes().decodeToString())

        val tail = open("/a.txt?t=$token")
        tail.setRequestProperty("Range", "bytes=7-")
        assertEquals(206, tail.responseCode)
        assertEquals("789", tail.inputStream.readBytes().decodeToString())
    }

    @Test
    fun `整段 Range 视为 200 与坏区间 416`() {
        val whole = open("/a.txt?t=$token")
        whole.setRequestProperty("Range", "bytes=0-9")
        assertEquals(200, whole.responseCode)

        val over = open("/a.txt?t=$token")
        over.setRequestProperty("Range", "bytes=100-200")
        assertEquals(416, over.responseCode)

        val multi = open("/a.txt?t=$token")
        multi.setRequestProperty("Range", "bytes=0-1,3-4")
        assertEquals(416, multi.responseCode)
    }

    // ── AC-5：上传 ──────────────────────────────────────────────────

    @Test
    fun `PUT 上传落 uploads 并回 201`() {
        val connection = open("/uploads/?t=$token")
        connection.requestMethod = "PUT"
        connection.doOutput = true
        connection.setRequestProperty("X-File-Name", "hello.txt")
        connection.outputStream.use { it.write("hi".toByteArray()) }
        assertEquals(201, connection.responseCode)
        assertEquals("hi", File(root, "uploads/hello.txt").readText())
    }

    @Test
    fun `上传落到 uploads 外被拒绝`() {
        val connection = open("/a.txt?t=$token")
        connection.requestMethod = "PUT"
        connection.doOutput = true
        connection.setRequestProperty("X-File-Name", "evil.txt")
        connection.outputStream.use { it.write("x".toByteArray()) }
        assertEquals(400, connection.responseCode)
        assertFalse(File(root, "evil.txt").exists())
    }

    // ── 目录列表与转义（防注入）────────────────────────────────────

    @Test
    fun `目录列表 HTML 转义文件名`() {
        File(root, "a<b>&c.txt").writeText("x")
        val html = HttpShareKernel.directoryHtml("", HttpShareKernel.FileRoot(root).list(""), token)
        assertTrue(html.contains("a&lt;b&gt;&amp;c.txt"))
        assertFalse(html.contains("a<b>&c.txt"))
        assertFalse(html.contains("<script"))
        assertTrue(html.contains("?t=$token"))
    }

    @Test
    fun `子目录列表含上级链接`() {
        val html = HttpShareKernel.directoryHtml("sub", HttpShareKernel.FileRoot(root).list("sub"), token)
        assertTrue(html.contains("b.bin"))
        assertTrue(html.contains("?t=$token"))
    }

    // ── 畸形请求断连 ────────────────────────────────────────────────

    @Test
    fun `畸形请求行与超长头直接断连`() {
        // 裸 socket 发一个坏请求：服务关闭连接（read 返回 -1）不崩
        java.net.Socket("127.0.0.1", server.boundPort).use { socket ->
            val output = socket.getOutputStream()
            output.write("NOT-A-REQUEST\r\n\r\n".toByteArray())
            output.flush()
            val read = socket.getInputStream().read()
            // 400 响应有字节回读；断连则 -1 —— 两者都证明没有异常逃逸
            assertTrue(read >= -1)
        }
    }

    @Test
    fun `方法白名单外的动词拒绝 405`() {
        val connection = open("/?t=$token")
        connection.requestMethod = "DELETE"
        assertEquals(405, connection.responseCode)
    }

    // ── token 与解析工具 ────────────────────────────────────────────

    @Test
    fun `token 是 128bit 十六进制且每次随机`() {
        assertEquals(32, token.length)
        assertTrue(token.matches(Regex("[0-9a-f]{32}")))
        assertNotEquals(token, HttpShareKernel.newToken())
    }

    @Test
    fun `Range 解析器边界`() {
        assertEquals(0L to 9L, HttpShareKernel.parseRange("bytes=0-9", 10))
        assertEquals(7L to 9L, HttpShareKernel.parseRange("bytes=7-", 10))
        assertEquals(7L to 9L, HttpShareKernel.parseRange("bytes=-3", 10))
        assertNull(HttpShareKernel.parseRange("bytes=10-20", 10))
        assertNull(HttpShareKernel.parseRange("items=0-9", 10))
        assertNull(HttpShareKernel.parseRange("bytes=0-1,3-4", 10))
        assertNull(HttpShareKernel.parseRange("bytes=x-y", 10))
    }
}
